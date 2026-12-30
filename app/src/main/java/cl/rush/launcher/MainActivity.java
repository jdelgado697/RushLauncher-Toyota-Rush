package cl.rush.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.util.LruCache;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.media.AudioAttributes;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.bluetooth.BluetoothAdapter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.widget.Toast;
import android.speech.tts.TextToSpeech;

import com.google.android.gms.security.ProviderInstaller;

import org.json.JSONObject;
import org.json.JSONArray;

import java.util.List;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;
import java.net.HttpURLConnection;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.nio.charset.StandardCharsets;

/**
 * Rush Launcher: interfaz local sobre Android WebView en TBox Lite S.
 * No modifica firmware Toyota ni controla la camara o la radio FM original.
 */
public class MainActivity extends Activity implements LocationListener {

    private static final int LOCATION_REQUEST_CODE = 1101;
    private static final int BLUETOOTH_REQUEST_CODE = 1102;
    private static final int TOMTOM_IMPORT_REQUEST = 7194;
    private ObdReader obdReader;
    private ExternalNmeaGps externalNmea;
    private boolean navBackgroundRequested=false,navBackgroundDeferred=false;
    private boolean navBackgroundConfirmed=false;
    private final Runnable navLeaseTimeout=this::expireNavigationLease;
    private void expireNavigationLease(){
        if(navBackgroundRequested&&!navBackgroundConfirmed){
            navBackgroundRequested=false;RushNavigationService.stop(this);
            if(!startupForeground)pauseNavigationSensors();
            backgroundNavState("Android no confirmó continuidad GPS. Vuelve a Rush para reintentar.");
        }
    }
    private volatile boolean activityClosing=false;
    private void backgroundNavState(String text){javascript("if(window.rushBackgroundNavState)window.rushBackgroundNavState("+JSONObject.quote(text)+");");}
    private void setNavigationSessionActive(boolean active){
        if(!active){mainHandler.removeCallbacks(navLeaseTimeout);navBackgroundConfirmed=false;navBackgroundDeferred=false;navBackgroundRequested=false;RushNavigationService.stop(this);if(!startupForeground)pauseNavigationSensors();backgroundNavState("GPS en segundo plano detenido.");return;}
        if(navBackgroundRequested)return;
        if(activityClosing||isFinishing()||isDestroyed())return;
        if(!startupForeground){navBackgroundDeferred=true;backgroundNavState("Continuidad GPS pendiente hasta volver a Rush.");return;}
        navBackgroundDeferred=false;
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){backgroundNavState("Permiso de ubicación requerido para continuidad GPS.");return;}
        navBackgroundRequested=true;navBackgroundConfirmed=false;
        try{RushNavigationService.start(this);mainHandler.removeCallbacks(navLeaseTimeout);mainHandler.postDelayed(navLeaseTimeout,8000L);startGps();connectSavedNmea();backgroundNavState("Iniciando continuidad GPS…");}
        catch(Exception e){mainHandler.removeCallbacks(navLeaseTimeout);navBackgroundRequested=false;RushNavigationService.stop(this);backgroundNavState("Android no permitió GPS en segundo plano.");}
    }
    boolean navigationSessionRequested(){return navBackgroundRequested&&!isFinishing()&&!isDestroyed();}
    void navigationServiceStarted(){if(navBackgroundRequested){navBackgroundConfirmed=true;mainHandler.removeCallbacks(navLeaseTimeout);backgroundNavState("Servicio GPS activo · guiado sujeto a WebView y Android.");}}
    void navigationServiceStopped(){mainHandler.removeCallbacks(navLeaseTimeout);navBackgroundConfirmed=false;navBackgroundDeferred=false;navBackgroundRequested=false;if(!startupForeground)pauseNavigationSensors();backgroundNavState("Continuidad GPS detenida por Android o usuario.");}
    private void pauseNavigationSensors(){
        if(locationManager!=null){try{locationManager.removeUpdates(this);}catch(SecurityException ignored){}}
        gpsRegistered=false;stopGpsWatchdog();if(externalNmea!=null)externalNmea.disconnect();stopNavigationSpeechInternal();
    }
    private RushUpdater rushUpdater;
    private RushGuardian guardian;
    private RushTripHistory tripHistory;
    private RushRecovery recovery;
    private RushBackup smartBackup;
    private static final int SMART_EXPORT=5203,SMART_IMPORT=5204;
    private String smartExportPending;
    private JSONObject smartImportPending;
    private String smartBackupStatus="Sin restauración pendiente.";
    private RushOfflineRouter offlineRouter;
    private int offlineRoutingMode(){return getSharedPreferences("rush_offline_routing_v1",MODE_PRIVATE).getInt("mode",0);}
    private boolean canRouteOffline(){return offlineRoutingMode()>0&&offlineRouter!=null&&offlineRouter.installed();}
    private boolean localRouteRequired(){return offlineRoutingMode()==2||!navInternet();}
    private boolean tryLocalRoute(double aLat,double aLon,double bLat,double bLon,int heading,boolean tolls,boolean motorways,boolean unpaved,boolean forHome,int requestId){
        if(!canRouteOffline())return false;
        routeProgressFor(forHome,"BRouter: calculando sobre datos viales descargados…",requestId);
        try{routeReply(forHome,offlineRouter.route(aLat,aLon,bLat,bLon,heading,tolls,motorways,unpaved),requestId);}
        catch(Exception e){routeReply(forHome,navError("BRouter no encontró una ruta válida. Revisa el perfil car-vario y los segmentos de todo el trayecto; espera o prueba otro destino."),requestId);}
        return true;
    }
    private final RecoveryGate nmeaRecovery=new RecoveryGate(30000L,60000L,3);
    private final RecoveryGate obdRecovery=new RecoveryGate(15000L,60000L,3);
    private static final int RECOVERY_EXPORT=5202;
    private static final int NAV_DIAGNOSTIC_EXPORT=5296;
    private static final int HUMAN_VOICE_IMPORT=5297,WAZE_VOICE_IMPORT=5298;
    private static final int RUSH_MODEL_IMPORT=5299;
    private RushVehicleImport rushModelStore;
    private volatile boolean rushModelBusy;
    private synchronized RushVehicleImport rushModelStore(){
        if(rushModelStore==null)rushModelStore=new RushVehicleImport(getFilesDir());
        return rushModelStore;
    }
    private RushModernViewer rushModernViewer;
    private String modelRevision(){return rushModelStore().info();}
    private String modelChunk(String revision,int offset){
        if(!voiceStopped()||!odinForeground()||revision==null||!revision.equals(modelRevision()))return "";
        return rushModelStore().chunk(revision,offset);
    }
    private void openRushModernModel(boolean spin){
        if(!odinForeground()||!voiceStopped()){rushModelStatus("Estaciona con una lectura reciente de velocidad.");return;}
        if(rushModernViewer==null)rushModernViewer=new RushModernViewer(this,()->odinForeground()&&voiceStopped());
        rushModernViewer.show(spin);
    }
    private void closeRushModernModel(){if(rushModernViewer!=null)rushModernViewer.close();}
    private void rushModelStatus(String value){
        javascript("if(window.rushModelChanged)window.rushModelChanged("+JSONObject.quote(value)+");");
    }
    private void pickRushModel(){
        if(!odinForeground()||!voiceStopped()||rushModelBusy){rushModelStatus("Estaciona con una lectura reciente de velocidad.");return;}
        new android.app.AlertDialog.Builder(this).setTitle("Importar vehículo 3D")
            .setMessage("Selecciona un GLB de tu vehículo o un modelo que tengas autorización para usar. Se guarda localmente, sin enviar el archivo a internet. Los materiales de luces importados no representan estados CAN.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Seleccionar GLB",(d,w)->{
            if(!odinForeground()||!voiceStopped()||rushModelBusy)return;
            try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");startActivityForResult(i,RUSH_MODEL_IMPORT);}
            catch(Exception e){rushModelStatus("Selector de archivos no disponible.");}
        }).show();
    }
    private void receiveRushModel(android.net.Uri uri){
        if(rushModelBusy)return;
        rushModelBusy=true; rushModelStatus("Validando GLB…");
        new Thread(()->{
            String status;
            try(InputStream in=getContentResolver().openInputStream(uri)){
                byte[] data=RushVehicleImport.read(in);RushVehicleImport.validate(data);
                if(activityClosing)throw new IOException("Importación cancelada");
                rushModelStore().save(data);status="Vehículo importado. Disponible al detenerte.";
            }catch(Exception e){
                status="No se importó el modelo. GLB 2.0 autónomo, máximo 12 MB, 150.000 triángulos y texturas PNG/JPEG hasta 2048 px; sin Draco ni KTX2.";
            }finally{rushModelBusy=false;}
            rushModelStatus(status);
        },"rush-model-import").start();
    }

    private boolean wazeImportBusy=false;
    private File wazeRoot(){return new File(getFilesDir(),"rush-waze-voice");}
    private String wazeId(){return getSharedPreferences("rush_waze_voice_v1",MODE_PRIVATE).getString("active","");}
    private boolean wazeReady(){return RushWazePack.ready(wazeRoot(),wazeId());}
    private boolean wazeEarlyReady(){return wazeReady()&&RushWazePack.clip(wazeRoot(),wazeId(),"200meters.mp3")!=null&&RushWazePack.clip(wazeRoot(),wazeId(),"400meters.mp3")!=null;}
    private boolean wazeEarlyEnabled(){return wazeEarlyReady()&&wazeId().equals(getSharedPreferences("rush_waze_voice_v1",MODE_PRIVATE).getString("early_pack",""));}
    private void wazeEarlyState(){javascript("if(window.rushWazeEarlyState)window.rushWazeEarlyState("+wazeEarlyEnabled()+","+wazeEarlyReady()+");");}
    private void setWazeEarly(boolean enabled){if(!voiceStopped()||(enabled&&!wazeEarlyReady())){wazeEarlyState();return;}getSharedPreferences("rush_waze_voice_v1",MODE_PRIVATE).edit().putString("early_pack",enabled?wazeId():"").apply();wazeEarlyState();}
    private boolean navVoiceFresh(){long now=android.os.SystemClock.elapsedRealtime(),last=Math.max(lastFixReceivedMs,lastExternalNmeaFixMs);return !isFinishing()&&!isDestroyed()&&(startupForeground||navBackgroundRequested)&&last>0&&now>=last&&now-last<10000L;}
    private void speakWazeEarly(String type,String modifier,double meters){if(!"waze".equals(navVoiceMode)||!wazeEarlyEnabled()||!navVoiceFresh())return;String action=RushWazePack.action(type,modifier),prefix=RushWazePack.distance(meters);if(action==null||prefix==null||"arrive".equals(type)||"depart".equals(type)||RushWazePack.clip(wazeRoot(),wazeId(),action)==null)return;stopNavigationSpeechInternal();final long at=android.os.SystemClock.elapsedRealtime();offlineNavigationVoice().playWazeSequence(prefix,action,()->navVoiceFresh()&&android.os.SystemClock.elapsedRealtime()-at<=5000L);}
    private void previewWazeEarly(boolean far){if(!voiceStopped()||!wazeEarlyReady())return;stopNavigationSpeechInternal();RushOfflineVoice voice=offlineNavigationVoice();voice.setWazePack(true,wazeRoot(),wazeId());voice.playWazeSequence(far?"400meters.mp3":"200meters.mp3",far?"TurnLeft.mp3":"TurnRight.mp3",()->voiceStopped());}
    private void wazeStatus(String text){javascript("if(window.rushWazeVoiceState)window.rushWazeVoiceState("+JSONObject.quote(text)+","+wazeReady()+");");}
    private void selectWazePack(String key){
        if(!voiceStopped()||wazeImportBusy)return;
        String uuid=RushWazePack.catalog(key);if(uuid==null&&!"local".equals(key))return;
        new android.app.AlertDialog.Builder(this).setTitle("Importar audio de Waze").setMessage("Usa solo audio que tengas autorización para utilizar fuera de Waze. No se redistribuye en el APK. Verifica idioma, distancias y giros antes de conducir. Algunos enlaces dejaron de funcionar.").setNegativeButton("Cancelar",null).setPositiveButton("Tengo autorización",(d,w)->{if(!voiceStopped()||wazeImportBusy)return;if(uuid!=null){receiveWazePack(null,uuid);return;}try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");startActivityForResult(i,WAZE_VOICE_IMPORT);}catch(Exception e){wazeStatus("Selector de archivos no disponible");}}).show();
    }
    private void receiveWazePack(Uri uri,String uuid){
        if(!voiceStopped()||wazeImportBusy)return;wazeImportBusy=true;wazeStatus("Descargando o validando paquete…");
        humanVoiceExecutor.execute(()->{String id=null;HttpURLConnection connection=null;try{
            InputStream input;if(uuid!=null){connection=(HttpURLConnection)new URL("https://voice-prompts-ipv6.waze.com/"+uuid+".tar.gz").openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(10000);connection.setReadTimeout(10000);if(connection.getResponseCode()!=200||connection.getContentLengthLong()>RushWazePack.MAX)throw new IOException("Servidor Waze no entregó el paquete");input=connection.getInputStream();}else input=getContentResolver().openInputStream(uri);
            try(InputStream in=input){id=RushWazePack.extract(in,wazeRoot());}
            File dir=RushHumanVoicePack.folder(wazeRoot(),id);for(File f:dir.listFiles()){android.media.MediaMetadataRetriever mm=new android.media.MediaMetadataRetriever();try{mm.setDataSource(f.getAbsolutePath());String duration=mm.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);long ms=Long.parseLong(duration);if(ms<150||ms>10000)throw new IOException("Duración MP3 inválida");}finally{try{mm.release();}catch(Exception ignored){}}}
        }catch(Exception e){RushHumanVoicePack.remove(RushHumanVoicePack.folder(wazeRoot(),id));runUi(()->{wazeImportBusy=false;wazeStatus("No se pudo importar: enlace no disponible o audio incompatible. Prueba un archivo local autorizado.");});return;}finally{if(connection!=null)connection.disconnect();}
        final String next=id;runUi(()->{wazeImportBusy=false;if(isDestroyed()||!voiceStopped()){RushHumanVoicePack.remove(RushHumanVoicePack.folder(wazeRoot(),next));return;}String old=wazeId();stopNavigationSpeechInternal();if(!getSharedPreferences("rush_waze_voice_v1",MODE_PRIVATE).edit().putString("active",next).commit()){RushHumanVoicePack.remove(RushHumanVoicePack.folder(wazeRoot(),next));wazeStatus("No se pudo guardar el paquete");return;}RushHumanVoicePack.remove(RushHumanVoicePack.folder(wazeRoot(),old));wazeStatus("Paquete instalado localmente. Elige Waze MP3 y prueba cada giro antes de usarlo.");wazeEarlyState();});});
    }
    private boolean humanImportBusy=false;
    private final ExecutorService humanVoiceExecutor=Executors.newSingleThreadExecutor();
    private File humanVoiceRoot(){return new File(getFilesDir(),"rush-human-voice");}
    private String humanVoiceId(){return getSharedPreferences("rush_human_voice_v1",MODE_PRIVATE).getString("active","");}
    private boolean humanVoiceReady(){return RushHumanVoicePack.ready(humanVoiceRoot(),humanVoiceId());}
    private void reportHumanVoice(String status){javascript("if(window.rushHumanVoiceState)window.rushHumanVoiceState("+JSONObject.quote(status)+","+humanVoiceReady()+");");}
    private void openHumanVoiceImport(){
        if(humanImportBusy||!voiceStopped()){message("Estaciona con velocidad confirmada para importar voz.");return;}
        new android.app.AlertDialog.Builder(this).setTitle("Importar locuciones humanas").setMessage("Usa grabaciones reales de una persona que haya autorizado su uso. El ZIP debe contener los 57 WAV del guion Rush; no se comprueba la autenticidad de la voz automáticamente.").setNegativeButton("Cancelar",null).setPositiveButton("Tengo autorización",(d,w)->{if(!voiceStopped()||humanImportBusy)return;try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/zip");startActivityForResult(i,HUMAN_VOICE_IMPORT);}catch(Exception e){message("Selector ZIP no disponible.");}}).show();
    }
    private void importHumanVoice(android.net.Uri uri){
        if(humanImportBusy||!voiceStopped())return;humanImportBusy=true;reportHumanVoice("Validando 57 locuciones…");
        humanVoiceExecutor.execute(()->{String id=null;try(java.io.InputStream in=getContentResolver().openInputStream(uri)){id=RushHumanVoicePack.extract(in,humanVoiceRoot());}catch(Exception e){final String error=e instanceof IOException?e.getMessage():"No se pudo leer el ZIP";runUi(()->{humanImportBusy=false;reportHumanVoice("Importación rechazada: "+error);});return;}
        final String next=id;runUi(()->{humanImportBusy=false;if(isDestroyed()||!voiceStopped()){RushHumanVoicePack.remove(RushHumanVoicePack.folder(humanVoiceRoot(),next));reportHumanVoice("Importación cancelada: vuelve a intentar estacionado.");return;}
        String old=humanVoiceId();stopNavigationSpeechInternal();if(!getSharedPreferences("rush_human_voice_v1",MODE_PRIVATE).edit().putString("active",next).commit()){RushHumanVoicePack.remove(RushHumanVoicePack.folder(humanVoiceRoot(),next));reportHumanVoice("No se pudo activar el paquete.");return;}
        RushHumanVoicePack.remove(RushHumanVoicePack.folder(humanVoiceRoot(),old));reportHumanVoice("57 locuciones instaladas. Selecciona Voz humana y prueba el audio.");});});
    }
    private String navDiagnosticPending;
    private String recoveryExportPending;
    private RushVoiceAssistant voiceAssistant;
    private static final int VOICE_PERMISSION_REQUEST=1103, ODIN_NOTIFICATION_PERMISSION=1109;
    private boolean odinLeaseRequested,odinLeaseActive;
    private final Runnable odinLeaseTimeout=this::expireOdinLease;
    private void expireOdinLease(){if(odinLeaseRequested&&!odinLeaseActive){stopOdinLease();if(!odinForeground()&&voiceAssistant!=null)voiceAssistant.cancel();voiceState("Odín: el servicio no confirmó inicio; vuelve a Rush para reintentar.");}}
    private boolean odinBackgroundEnabled(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("background",false);}
    private boolean odinInteractive(){android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);return pm==null||pm.isInteractive();}
    private boolean odinAlive(){return pageLoaded&&!activityClosing&&!isFinishing()&&!isDestroyed();}
    private boolean odinAvailable(){return OdinContinuityPolicy.canListen(odinEnabled(),odinAlive(),odinInteractive(),startupForeground,odinLeaseActive)&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    boolean odinContinuityRequested(){return odinLeaseRequested&&odinBackgroundEnabled()&&odinEnabled()&&odinAlive()&&odinInteractive()&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    private void odinContinuityState(){javascript("if(window.rushOdinContinuity)window.rushOdinContinuity("+odinBackgroundEnabled()+","+odinLeaseActive+");");}
    private void requestOdinLease(){
        if(odinLeaseRequested||!odinForeground()||!odinBackgroundEnabled()||!odinEnabled()||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return;
        if(!OdinContinuityService.notificationAllowed(this)){voiceState("Odín: permite notificaciones para escuchar en segundo plano.");odinContinuityState();return;}
        odinLeaseRequested=true;
        try{OdinContinuityService.start(this);mainHandler.removeCallbacks(odinLeaseTimeout);mainHandler.postDelayed(odinLeaseTimeout,8000);}catch(RuntimeException e){odinLeaseRequested=false;voiceState("Odín: Android no permitió la continuidad del micrófono.");}
    }
    private void stopOdinLease(){mainHandler.removeCallbacks(odinLeaseTimeout);odinLeaseRequested=false;odinLeaseActive=false;OdinContinuityService.stop(this);odinContinuityState();}
    void odinContinuityStarted(){
        if(!odinContinuityRequested()){stopOdinLease();return;}
        odinLeaseActive=true;mainHandler.removeCallbacks(odinLeaseTimeout);odinContinuityState();if(!navSpeechPriority&&odinAvailable()){RushVoiceAssistant assistant=odin();assistant.backgroundMode(!startupForeground);assistant.arm();}
    }
    void odinContinuityEnded(boolean userStop){
        mainHandler.removeCallbacks(odinLeaseTimeout);odinLeaseRequested=false;odinLeaseActive=false;
        if(userStop||!odinForeground()){voiceConfirmationEpoch++;cancelOdinSpotify();}
        if(userStop)getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("enabled",false).putBoolean("background",false).apply();
        if(userStop||!odinForeground()||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){if(voiceAssistant!=null)voiceAssistant.cancel();}
        odinContinuityState();voiceState(userStop?"Odín detenido desde la notificación.":"Odín: continuidad detenida por Android.");
    }
    private void setOdinBackground(boolean enabled){
        if(!enabled){getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("background",false).apply();stopOdinLease();if(!odinForeground()&&voiceAssistant!=null)voiceAssistant.cancel();return;}
        if(!odinForeground()){odinContinuityState();return;}
        getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("background",true).putBoolean("enabled",true).apply();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},ODIN_NOTIFICATION_PERMISSION);odinContinuityState();return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},VOICE_PERMISSION_REQUEST);odinContinuityState();return;}
        armOdin();odinContinuityState();
    }
    private volatile long voiceGpsAt=0,voiceObdAt=0;
    private volatile double voiceGpsSpeed=Double.NaN,voiceObdSpeed=Double.NaN;
    private void voiceGps(Double speed){voiceGpsAt(speed,android.os.SystemClock.elapsedRealtime());}
    private void voiceGpsAt(Double speed,long at){
        long now=android.os.SystemClock.elapsedRealtime();voiceGpsSpeed=speed==null?Double.NaN:speed;voiceGpsAt=at>0&&at<=now?at:0;
    }
    private boolean voiceStopped(){
        long now=android.os.SystemClock.elapsedRealtime();
        boolean gps=GpsPrecision.recentSample(voiceGpsAt,now,6000)&&Double.isFinite(voiceGpsSpeed);
        boolean obd=GpsPrecision.recentSample(voiceObdAt,now,12000)&&Double.isFinite(voiceObdSpeed);
        return (gps||obd)&&(!gps||voiceGpsSpeed>=0&&voiceGpsSpeed<=1)&&(!obd||voiceObdSpeed>=0&&voiceObdSpeed<=1);
    }
    private void voiceState(String message){
        javascript("if(window.rushVoiceStatus)window.rushVoiceStatus("+JSONObject.quote(message)+");");
    }
    private void voiceFeedback(String message){voiceState("Resultado: "+message);if(voiceAssistant!=null&&odinAvailable())voiceAssistant.read(message);}
    private int voiceConfirmationEpoch,voiceTurnEpoch;
    private void voiceFeedbackAsync(int turn,String message){if(turn!=voiceTurnEpoch||!odinAvailable())return;voiceState("Resultado: "+message);if(voiceAssistant!=null)voiceAssistant.readAsync(message); }
    private void cancelOdinSpotify(){voiceTurnEpoch++;if(spotifyLocal!=null)spotifyLocal.cancelVoice();if(spotifyConnect!=null)spotifyConnect.cancelVoice();}
    private void voiceAction(String action){
        if(!odinAvailable()||navSpeechPriority){voiceState("Etapa: ejecución bloqueada · "+(navSpeechPriority?"prioridad GPS":"permiso, pantalla o continuidad"));voiceState("Resultado: Odín no está disponible para ejecutar en este momento.");return;}
        cancelOdinSpotify();final int turn=voiceTurnEpoch;
        if(action!=null&&action.startsWith("brain:")){
            String proposed=action.substring(6);
            if(!OdinBrain.isMedia(proposed)||!startupForeground||!voiceStopped()){voiceFeedback("Para una orden inferida, usa el comando exacto o estaciona para confirmar.");return;}
            if(voiceAssistant!=null)voiceAssistant.holdConfirmation();
            final int confirmation=++voiceConfirmationEpoch;final long expires=android.os.SystemClock.elapsedRealtime()+10000L;
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Odín Brain · confirmar").setMessage("Entendí que quieres "+OdinBrain.label(proposed)+". ¿Es correcto?").setNegativeButton("Cancelar",(d,w)->resumeOdinConfirmation()).setPositiveButton("Confirmar",(d,w)->{if(confirmation==voiceConfirmationEpoch&&android.os.SystemClock.elapsedRealtime()<expires&&odinForeground()&&odinAvailable()&&voiceStopped()&&!navSpeechPriority){voiceAction(proposed);}else voiceState("Resultado: confirmación vencida o cancelada; repite la orden.");resumeOdinConfirmation();}).setOnCancelListener(d->resumeOdinConfirmation()).create();dialog.show();mainHandler.postDelayed(()->{if(dialog.isShowing()){dialog.cancel();voiceState("Resultado: confirmación vencida; repite la orden.");}},10000L);return;
        }
        if(!OdinContinuityPolicy.canDispatch(true,navSpeechPriority,startupForeground,action)){voiceFeedback("Vuelve a Rush para esta acción.");return;}
        if(!startupForeground&&("play".equals(action)||"pause".equals(action)||"next".equals(action)||"previous".equals(action))){mediaKey(action);voiceState("Resultado: orden enviada al reproductor activo de Android.");return;}
        if(VoiceCommand.requiresStop(action)&&!voiceStopped()){voiceFeedback("Estaciona y espera una lectura reciente de velocidad antes de esta acción.");return;}
        voiceState("Etapa: orden autorizada · "+action);
        switch(action){
            case "volumeup":case "volumedown":
                if(voiceAssistant!=null)voiceAssistant.beforeVolumeChange();
                AudioManager a=(AudioManager)getSystemService(AUDIO_SERVICE);
                if(a==null){voiceFeedback("No hay control de volumen multimedia disponible.");return;}
                int before=a.getStreamVolume(AudioManager.STREAM_MUSIC);
                a.adjustStreamVolume(AudioManager.STREAM_MUSIC,"volumeup".equals(action)?AudioManager.ADJUST_RAISE:AudioManager.ADJUST_LOWER,0);
                int after=a.getStreamVolume(AudioManager.STREAM_MUSIC);
                voiceFeedback(before!=after?"Volumen multimedia ajustado.":"El nivel de volumen no cambió; comprueba el límite o el control del equipo.");return;
            case "connectaccept":{RushConnectInbox.Item item=rushConnectInbox.peek(rushConnectNow());if(item==null)voiceFeedback("No hay destino recibido.");else acceptRushConnect(item.id,true);return;}
            case "openspotify":voiceState("Resultado: abriendo Spotify.");launchPackage("com.spotify.music","Spotify");return;
            case "openautokit":launchAutoKit();return;
            case "favorite": cancelPendingStartupMusic();if(localSpotifyEnabled()){localSpotify().voiceStart(msg->voiceFeedbackAsync(turn,msg));return;}if(spotifyConnect==null||!spotifyConnect.voiceTargetConfigured()){voiceFeedback("Vincula Spotify y selecciona tu dispositivo en Smart Start para reproducir favoritas.");return;}spotifyConnect.voiceFavorite();voiceState("Resultado: solicitando favoritas a Spotify.");return;
            case "next":case "previous":case "pause":case "play":
                cancelPendingStartupMusic();if(localSpotifyEnabled()){voiceState("Resultado: enviando comando a Spotify Local.");localSpotify().voiceCommand(action,msg->voiceFeedbackAsync(turn,msg));return;}if(spotifyConnect!=null&&spotifyConnect.voiceTargetConfigured()){voiceState("Resultado: solicitando comando a Spotify.");spotifyConnect.voiceCommand(action);}else{mediaKey(action);voiceState("Resultado: comando multimedia enviado al reproductor activo de Android.");}return;
            default:javascript("if(window.rushVoiceAction)window.rushVoiceAction("+JSONObject.quote(action)+","+JSONObject.quote(voiceAssistant==null?"":voiceAssistant.cloudCallToken())+");");
        }
    }
    private void resumeOdinConfirmation(){voiceConfirmationEpoch++;if(voiceAssistant!=null)voiceAssistant.releaseConfirmation();if(odinForeground()&&odinEnabled())armOdin();}
    private boolean odinEnabled(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("enabled",true);}
    private boolean odinForeground(){return startupForeground&&odinAlive()&&odinInteractive();}
    private RushVoiceAssistant odin(){
        if(voiceAssistant==null)voiceAssistant=new RushVoiceAssistant(this,this::voiceState,this::voiceAction,()->odinForeground()&&odinAvailable()&&!navSpeechPriority);
        return voiceAssistant;
    }
    private void armOdin(){
        if(!odinForeground()||!odinEnabled()||navSpeechPriority)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){voiceState("Odín: pulsa el micrófono una vez para conceder permiso.");return;}
        requestOdinLease();odin().arm();odinContinuityState();
    }
    private void configureOdin(){
        if(!voiceStopped()){voiceState("Estaciona para configurar Odín.");return;}
        android.content.SharedPreferences p=getSharedPreferences("rush_odin",MODE_PRIVATE);
        android.widget.LinearLayout form=new android.widget.LinearLayout(this);form.setOrientation(android.widget.LinearLayout.VERTICAL);form.setPadding(24,12,24,12);
        android.widget.EditText url=new android.widget.EditText(this);url.setSingleLine(true);url.setHint("https://servidor.example/session");url.setText(p.getString("endpoint",""));form.addView(url);
        android.widget.EditText token=new android.widget.EditText(this);token.setSingleLine(true);token.setHint("Token de acceso del servidor");token.setInputType(129);token.setText(p.getString("token",""));form.addView(token);
        new android.app.AlertDialog.Builder(this).setTitle("Odín · conversación en línea").setMessage("Configura un servidor HTTPS de sesiones. No pegues tu clave OpenAI aquí. Solo se permite conversación IA protegida con Voice ID y VoxLock. Deja ambos campos vacíos para usar solo comandos locales.").setView(form).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,w)->{
            if(!voiceStopped())return;
            String endpoint=url.getText().toString().trim(),secret=token.getText().toString().trim();
            if(!endpoint.isEmpty()&&(!endpoint.startsWith("https://")||secret.isEmpty())){voiceState("Necesitas HTTPS y token de acceso.");return;}
            boolean changed=!endpoint.equals(p.getString("endpoint",""))||!(endpoint.isEmpty()?"":secret).equals(p.getString("token",""));
            p.edit().putString("endpoint",endpoint).putString("token",endpoint.isEmpty()?"":secret).apply();if(changed&&voiceAssistant!=null)voiceAssistant.credentialsChanged();
            if(voiceAssistant!=null)voiceAssistant.refreshPolicy();armOdin();voiceState(endpoint.isEmpty()?"IA protegida: servidor no configurado; órdenes locales disponibles.":"IA protegida: servidor guardado; se conserva la referencia VoxLock si estaba activa.");
        }).show();
    }
    private void startVoiceAssistant(){
        if(!startupForeground||isFinishing()||isDestroyed())return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},VOICE_PERMISSION_REQUEST);return;
        }
        if(navSpeechPriority){voiceState("Odín: espera la indicación de navegación.");return;}
        getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("enabled",true).apply();
        requestOdinLease();odin().start();odinContinuityState();
    }
    private android.hardware.SensorManager cabinSensors;
    private android.hardware.Sensor cabinSensor;
    private boolean cabinRegistered=false;
    private final android.hardware.SensorEventListener cabinListener=new android.hardware.SensorEventListener(){
        @Override public void onAccuracyChanged(android.hardware.Sensor sensor,int accuracy){}
        @Override public void onSensorChanged(android.hardware.SensorEvent event){
            if(event.values.length==0)return;
            float c=event.values[0];
            if(Float.isFinite(c)&&c>=-50&&c<=90)
                javascript("if(window.rushCabinTemperature)window.rushCabinTemperature("+c+",true);");
        }
    };
    private void startCabinSensor(){
        if(cabinRegistered)return;
        cabinSensors=(android.hardware.SensorManager)getSystemService(SENSOR_SERVICE);
        cabinSensor=cabinSensors==null?null:cabinSensors.getDefaultSensor(android.hardware.Sensor.TYPE_AMBIENT_TEMPERATURE);
        javascript("if(window.rushCabinTemperature)window.rushCabinTemperature(null,"+(cabinSensor!=null)+");");
        if(cabinSensor!=null){
            cabinRegistered=cabinSensors.registerListener(cabinListener,cabinSensor,android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
            if(!cabinRegistered)javascript("if(window.rushCabinTemperature)window.rushCabinTemperature(null,false);");
        }
    }
    private void stopCabinSensor(){
        if(cabinSensors!=null&&cabinRegistered)cabinSensors.unregisterListener(cabinListener);
        cabinRegistered=false;
    }
    private final BuildingData3D buildingData3D = new BuildingData3D();
    private OfflineChileTiles offlineChile;
    private OfflineDestinationIndex offlineDestinations;
    private static final String NMEA_PREFS = "rush_gps_iphone_direct";
    private static final String NMEA_HOST = "host";
    private static final String NMEA_PORT = "port";
    private static final String NMEA_ENABLED = "enabled";
    private final GpsPrecision gpsPrecision=new GpsPrecision();
    private volatile boolean nmeaFixRecentlyReceived = false;
    private volatile String precisionReason="Esperando posición";
    private volatile String precisionSource="Ninguno";
    private volatile long precisionReportAt=0L;
    private void precisionReport(String source,GpsPrecision.Decision d){
        precisionReason=d.reason;precisionSource=source;
        long now=android.os.SystemClock.elapsedRealtime();if(now-precisionReportAt<1000L)return;precisionReportAt=now;
        try{JSONObject p=new JSONObject();p.put("source",source);p.put("reason",d.reason);p.put("accepted",gpsPrecision.accepted());p.put("rejected",gpsPrecision.rejected());p.put("valid",d.accepted);javascript("if(window.rushGpsPrecisionState)window.rushGpsPrecisionState("+p.toString()+");");}catch(Exception ignored){}
    }
    private volatile long lastExternalNmeaFixMs = 0L;
    private long externalNmeaFixCounter = 0L;

    private SharedPreferences nmeaSettings() {
        return getSharedPreferences(NMEA_PREFS,MODE_PRIVATE);
    }

    private void nmeaInfoToWeb(String status) {
        JSONObject payload=new JSONObject();
        try {
            payload.put("status",status);
            payload.put("host",nmeaSettings().getString(NMEA_HOST,"192.168.0.100"));
            payload.put("port",nmeaSettings().getInt(NMEA_PORT,10110));
            payload.put("enabled",nmeaSettings().getBoolean(NMEA_ENABLED,false));
            payload.put("fixes",externalNmeaFixCounter);
            payload.put("recent",nmeaSettings().getBoolean(NMEA_ENABLED,false)
                && lastExternalNmeaFixMs>0L &&
                android.os.SystemClock.elapsedRealtime()-lastExternalNmeaFixMs<10000L);
        }catch(Exception ignored){}
        javascript("if(window.rushExternalNmeaState)window.rushExternalNmeaState("+payload.toString()+");");
    }

    private void connectSavedNmea() {
        if(externalNmea==null || !RushSpotifySessionPolicy.savedNmea(nmeaSettings().contains(NMEA_HOST),nmeaSettings().getBoolean(NMEA_ENABLED,false)))return;
        externalNmea.connect(nmeaSettings().getString(NMEA_HOST,"192.168.0.100"),
             nmeaSettings().getInt(NMEA_PORT,10110));
    }

    private void acceptExternalNmea(double lat,double lon,Double speed,Double heading) {
        if(!nmeaSettings().getBoolean(NMEA_ENABLED,false))return;
        long now=android.os.SystemClock.elapsedRealtime();
        GpsPrecision.Decision decision=gpsPrecision.offer(new GpsPrecision.Fix("iPhone NMEA",lat,lon,Double.NaN,speed==null?Double.NaN:speed,now));
        precisionReport("iPhone NMEA",decision);
        if(!decision.accepted){Double observed=speed!=null&&Double.isFinite(speed)&&speed>1?speed:null;voiceGps(observed);if(rushUpdater!=null)rushUpdater.speedAt(false,observed,now);return;}
        lastExternalNmeaFixMs=now;
        nmeaFixRecentlyReceived=true;
        externalNmeaFixCounter++;
        voiceGps(speed);
        if(tripHistory!=null)mainHandler.post(()->{if(tripHistory!=null)tripHistory.speed(speed,"NMEA",now);});
        if(rushUpdater!=null)rushUpdater.speed(false,speed);
        // RMC no publica precisión: null, NUNCA ±0 m.
        String s=speed!=null&&Double.isFinite(speed)?String.valueOf(speed):"null";
        String h=heading!=null&&Double.isFinite(heading)?String.valueOf(heading):"null";
        String js="if(window.RushExternalGps){window.RushExternalGps.active=true;window.RushExternalGps.recent=true;window.RushExternalGps.hasFix=true;}"
             +"window.rushGpsData("+s+","+h+");"
             +"window.rushPosition("+lat+","+lon+",null,'iPhone NMEA');"
             +"if(window.rushGpsFixMeta)window.rushGpsFixMeta('iPhone NMEA',"
             +externalNmeaFixCounter+","+(heading!=null?"true":"false")+");"
             +"if(window.rushNavDiagnosticGps)window.rushNavDiagnosticGps('iPhone NMEA',null,"+gpsPrecision.accepted()+","+gpsPrecision.rejected()+");";
        javascript(js);
        if(externalNmeaFixCounter%8==1)nmeaInfoToWeb("GPS iPhone activo · lecturas "+externalNmeaFixCounter);
    }

    private static final String OBD_PREFS = "rush_obd_autoconnect";
    private static final String OBD_MAC = "paired_elm327";
    private static final String OBD_AUTOMATIC = "enabled";
    private static final String LIGHT_CAN_ID="rush_light_can_id";
    private static final String LIGHT_CAN_BYTE="rush_light_can_byte";
    private static final String LIGHT_CAN_MASK="rush_light_can_mask";
    private static final String LIGHT_CAN_ON="rush_light_can_on";
    private boolean obdPermissionRequested = false;
    private boolean obdInForeground = false;
    private final Runnable obdAutoPoll = new Runnable() {
        @Override public void run() {
            if (!obdInForeground || isFinishing()) return;
            autoConnectObd();
            // Reintentos moderados, nunca un bucle Bluetooth continuo.
            if (obdInForeground && !isFinishing()) scheduleObdAuto(false);
        }
    };
    private SpotifyConnectClient spotifyConnect;
    private RushSpotifyLocal spotifyLocal;
    private RushSpotifySession spotifySession;
    private boolean sessionAccessRequested;
    private boolean startupNativeTried;
    private RushSpotifyLocal localSpotify(){if(spotifyLocal==null)spotifyLocal=new RushSpotifyLocal(this,spotifyConnect,msg->{spotifyConnect.reportAutomaticStartup(msg);voiceState("Resultado: "+msg);sendStartupSettings();},data->javascript("if(window.rushSpotifyLocalPlayback)window.rushSpotifyLocalPlayback("+data.toString()+");"));spotifyLocal.foreground(startupForeground);return spotifyLocal;}
    private boolean localSpotifyEnabled(){return startupPrefs().getBoolean("spotifyLocal",false);}
    private static boolean startupRanInProcess=false;
    private static final RushMediaStartup mediaStartup=new RushMediaStartup();
    private int startupBoot=-1;
    private boolean bootRead=false;
    private boolean startupForeground=false;
    private boolean startupInterrupted=false;
    private String startupOpenStatus="Pendiente";
    private boolean startupWakeDeferred,startupLocalRetryUsed,pendingSystemHome;
    private static final int RUSH_HOME_ROLE_REQUEST=5205;
    private long lastScreenOff=0L;
    private volatile long lastCoreObd=0L,lastCoreCan=0L;
    private volatile String coreObdStatus="Sin conexión",coreNmeaStatus="Sin conexión";
    private boolean coreReceiverRegistered=false;
    private final Runnable startupProjection=this::runStartupProjection;
    private void runStartupProjection(){
        if(!startupForeground||startupInterrupted||isFinishing()||isDestroyed())return;
        if(navSpeechPriority||(voiceAssistant!=null&&voiceAssistant.isUserTurnActive())){mainHandler.postDelayed(startupProjection,2500L);return;}
        if(startupPrefs().getBoolean("projection",false)&&claimStartup("projection"))launchAutoKit();
    }
    private final Runnable startupMusic=this::runStartupMusic;
    private void runStartupMusic(){
        if(!startupForeground||!pageLoaded||!odinInteractive()||isFinishing()||isDestroyed())return;
        if(!startupPrefs().getBoolean("music",true)||spotifyConnect==null||(!startupWakeDeferred&&mediaStartup.done("music")))return;
        if(navSpeechPriority||(voiceAssistant!=null&&voiceAssistant.isUserTurnActive())){
            mainHandler.removeCallbacks(startupMusic);
            mainHandler.postDelayed(startupMusic,2500L);
            return;
        }
        boolean wake=startupWakeDeferred;startupWakeDeferred=false;
        if(wake){if(!mediaStartup.done("music"))claimStartup("music");startSpotifyAutomatically(true);}
        else if(claimStartup("music"))startSpotifyAutomatically(false);
    }
    private boolean spotifyInstalled(){
        try{return getPackageManager().getLaunchIntentForPackage("com.spotify.music")!=null;}catch(RuntimeException e){return false;}
    }
    private boolean startupAudioActive(){
        try{
            AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
            long age=System.currentTimeMillis()-spotifyPositionReceivedAt;
            return (am!=null&&am.isMusicActive())||(!localSpotifyEnabled()&&Boolean.TRUE.equals(spotifyPlaying)&&age>=0&&age<15000);
        }catch(RuntimeException e){return false;}
    }
    private void startSpotifyAutomatically(boolean wake){
        if(spotifyConnect==null||!startupForeground||!odinInteractive()||isFinishing()||isDestroyed()||!startupPrefs().getBoolean("music",true))return;
        if(!spotifyInstalled()){startupOpenStatus="Spotify oficial no instalado";sendStartupSettings();return;}
        if(startupAudioActive()){startupOpenStatus="Audio activo: se conserva la reproducción";sendStartupSettings();if(spotifySession!=null)spotifySession.refresh();if(localSpotifyEnabled())localSpotify().refreshMetadata();return;}
        if(startupPrefs().getBoolean("projection",false)&&!mediaStartup.done("projection")&&!startupInterrupted){startupWakeDeferred=true;startupOpenStatus="AutoKit tiene prioridad; Spotify pendiente";sendStartupSettings();return;}
        // No Activity launch at ignition; only Spotify's own service or authorized SDK.
        if(startupPrefs().getBoolean("openSpotify",true)&&spotifySession!=null&&!startupNativeTried){
            startupNativeTried=true;
            spotifySession.start(()->startupForeground&&pageLoaded&&odinInteractive()&&!isFinishing()&&!isDestroyed()&&startupPrefs().getBoolean("music",true)&&!navSpeechPriority&&(voiceAssistant==null||!voiceAssistant.isUserTurnActive()),this::startupAudioActive,
                msg->{startupOpenStatus=msg;sendStartupSettings();},handled->{if(!handled)startAuthorizedSpotify(wake);});return;
        }
        startAuthorizedSpotify(wake);
    }
    private void startAuthorizedSpotify(boolean wake){
        if(!startupForeground||!odinInteractive()||isFinishing()||isDestroyed()||!startupPrefs().getBoolean("music",true))return;
        if(navSpeechPriority||(voiceAssistant!=null&&voiceAssistant.isUserTurnActive())){startupWakeDeferred=true;mainHandler.removeCallbacks(startupMusic);mainHandler.postDelayed(startupMusic,2500L);return;}
        if(startupAudioActive()){startupOpenStatus="Audio activo: no se cambia la canción";sendStartupSettings();return;}
        if(localSpotifyEnabled()){
            startupOpenStatus="Spotify Local: conexión en segundo plano";sendStartupSettings();
            localSpotify().startAutomatic(()->false,startupPrefs().getBoolean("spotifyTransferLocal",false),startupPrefs().getString("spotifyFallback",""),this::retryLocalStartup);
        }else if(spotifyConnect.voiceTargetConfigured()){
            startupOpenStatus="Spotify Connect: destino guardado";sendStartupSettings();spotifyConnect.playAutomaticStartup(wake);
        }else{
            startupOpenStatus="Spotify no ofrece sesión local. Autoriza acceso multimedia o Spotify Local una vez en Smart Start.";sendStartupSettings();
            if(!startupLocalRetryUsed)retryLocalStartup();
        }
    }
    private void retryLocalStartup(){
        if(!RushMediaStartup.mayRetryLocal(startupLocalRetryUsed,startupPrefs().getBoolean("music",true),false)||!odinInteractive()||isFinishing()||isDestroyed())return;
        startupLocalRetryUsed=true;startupNativeTried=false;startupWakeDeferred=true;startupOpenStatus="Spotify: segundo intento local pendiente";sendStartupSettings();
        if(startupForeground){mainHandler.removeCallbacks(startupMusic);mainHandler.postDelayed(startupMusic,12000L);}
    }
    private SharedPreferences startupPrefs(){return getSharedPreferences("rush_startup_v1",MODE_PRIVATE);}
    private void sendStartupSettings(){
        JSONObject o=new JSONObject();try{
            o.put("projection",startupPrefs().getBoolean("projection",false));
            o.put("music",startupPrefs().getBoolean("music",true));
            o.put("wake",startupPrefs().getBoolean("wake",true));
            o.put("homeSelected",isDefaultHome());o.put("spotifyInstalled",spotifyInstalled());o.put("spotifyTransferLocal",startupPrefs().getBoolean("spotifyTransferLocal",false));o.put("spotifyFallback",startupPrefs().getString("spotifyFallback",""));o.put("openSpotify",startupPrefs().getBoolean("openSpotify",true));o.put("openStatus",startupOpenStatus);o.put("spotifyLocal",localSpotifyEnabled());
            try{android.content.pm.PackageInfo p=getPackageManager().getPackageInfo(getPackageName(),android.content.pm.PackageManager.GET_SIGNATURES);byte[] hash=java.security.MessageDigest.getInstance("SHA-1").digest(p.signatures[0].toByteArray());StringBuilder sb=new StringBuilder();for(byte x:hash){if(sb.length()>0)sb.append(":");sb.append(String.format(java.util.Locale.ROOT,"%02X",x&255));}o.put("spotifySha1",sb.toString());o.put("spotifyPackage",getPackageName());}catch(Exception ignored){}
            o.put("mediaAccess",spotifySession!=null&&spotifySession.permission());o.put("musicDispatched",mediaStartup.done("music"));o.put("projectionDispatched",mediaStartup.done("projection"));
        }catch(Exception ignored){}
        javascript("if(window.rushStartupSettings)window.rushStartupSettings("+o.toString()+");if(window.rushSpotifyLocalMode)window.rushSpotifyLocalMode("+localSpotifyEnabled()+");");
        if(spotifyConnect!=null)spotifyConnect.startupUiReady();
    }
    private void loadStartupBoot(){
        if(bootRead)return;bootRead=true;
        startupBoot=Settings.Global.getInt(getContentResolver(),"boot_count",-1);
        // Older releases marked the whole boot before dispatch. Respect that marker once on upgrade.
        SharedPreferences prefs=startupPrefs();
        if(!prefs.getBoolean("media85_migrated",false)){
            SharedPreferences.Editor e=prefs.edit().putBoolean("media85_migrated",true);
            if(startupBoot>=0&&prefs.getInt("last_boot",-2)==startupBoot)e.putInt("music_boot",startupBoot).putInt("projection_boot",startupBoot);
            e.commit();
        }
        mediaStartup.restore(startupBoot,prefs.getInt("music_boot",-2),prefs.getInt("projection_boot",-2));
    }
    private boolean claimStartup(String action){
        loadStartupBoot();
        if(!mediaStartup.claim(action))return false;
        if(startupBoot>=0&&!startupPrefs().edit().putInt(action+"_boot",startupBoot).putInt("last_boot",startupBoot).commit())return false;
        sendStartupSettings();return true;
    }
    private void scheduleVehicleStartup(){
        if(!startupForeground||!pageLoaded||!fastBoot.released()||isFinishing()||isDestroyed())return;
        Intent incoming=getIntent();if(incoming!=null&&incoming.getData()!=null)return;
        loadStartupBoot();startupRanInProcess=true;
        // Deferred wake requests go through the same voice-priority gate as cold startup.
        // Only actual dispatch consumes the boot slot. Pausing before dispatch permits foreground rescheduling.
        mainHandler.removeCallbacks(startupMusic);mainHandler.removeCallbacks(startupProjection);
        if(startupPrefs().getBoolean("music",true)&&(startupWakeDeferred||!mediaStartup.done("music")))mainHandler.postDelayed(startupMusic,3500L);
        if(!startupInterrupted&&startupPrefs().getBoolean("projection",false)&&!mediaStartup.done("projection"))mainHandler.postDelayed(startupProjection,15000L);
    }
    private void cancelPendingStartupMusic(){
        startupWakeDeferred=false;mainHandler.removeCallbacks(startupMusic);loadStartupBoot();if(!mediaStartup.done("music"))claimStartup("music");
        if(spotifySession!=null)spotifySession.cancel();if(spotifyConnect!=null)spotifyConnect.cancelStartup();if(spotifyLocal!=null)spotifyLocal.cancelPlayback();
    }
    private void resumeDeferredMusic(){
        if(RushMediaStartup.resumeDeferred(startupWakeDeferred,startupForeground,pageLoaded,odinInteractive(),startupPrefs().getBoolean("music",true),startupPrefs().getBoolean("projection",false)&&!mediaStartup.done("projection")&&!startupInterrupted)){
            mainHandler.removeCallbacks(startupMusic);mainHandler.postDelayed(startupMusic,500L);
        }
    }
    @Override public void onUserInteraction(){
        super.onUserInteraction();boolean first=!startupInterrupted;startupInterrupted=true;mainHandler.removeCallbacks(startupProjection);
        if(first)resumeDeferredMusic();
    }
    private final BroadcastReceiver coreScreenReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            long now=android.os.SystemClock.elapsedRealtime();
            if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())){
                stopRushConnect();lastScreenOff=now;voiceConfirmationEpoch++;cancelOdinSpotify();stopOdinLease();if(voiceAssistant!=null)voiceAssistant.cancel();mainHandler.removeCallbacks(startupMusic);mainHandler.removeCallbacks(startupProjection);
                if(spotifySession!=null)spotifySession.cancel();if(spotifyConnect!=null)spotifyConnect.cancelStartup();if(spotifyLocal!=null)spotifyLocal.cancelPlayback();startupWakeDeferred=false;
            }else if(Intent.ACTION_SCREEN_ON.equals(intent.getAction())){
                long gap=lastScreenOff==0?0:now-lastScreenOff;lastScreenOff=0;
                if(!pageLoaded)return;
                if(startupForeground&&fastBoot.released()){connectSavedNmea();scheduleObdAuto(true);sendCoreHealth();armOdin();}
                if(gap>=15000L&&startupRanInProcess&&startupPrefs().getBoolean("wake",true)
                    &&startupPrefs().getBoolean("music",true)&&spotifyConnect!=null){
                    startupLocalRetryUsed=false;startupNativeTried=false;startupWakeDeferred=true;if(startupForeground)scheduleVehicleStartup();
                }else if(startupForeground)scheduleVehicleStartup();
            }
        }
    };
    private final Runnable coreTick=new Runnable(){
        @Override public void run(){
            if(!startupForeground||isFinishing()||isDestroyed())return;
            recoveryTick();
            if(spotifySession!=null)spotifySession.refresh();
            if(spotifyArtwork!=null&&spotifyCover.isEmpty()&&!SpotifyArtworkFetcher.spotifyWebAddress(spotifyTrackUri).isEmpty()&&android.os.SystemClock.elapsedRealtime()-spotifyCoverAsked>=30000L){spotifyCoverAsked=android.os.SystemClock.elapsedRealtime();spotifyArtwork.lookup(spotifyTrackUri);}
            if(nmeaSettings().getBoolean(NMEA_ENABLED,false)&&externalNmea!=null&&!externalNmea.isActive())connectSavedNmea();
            sendCoreHealth();if(guardian!=null)guardian.tick();if(tripHistory!=null)tripHistory.tick();sendFastBootState();if(rushConnectEnabled()){ensureRushConnect();sendRushConnectState();}
            mainHandler.postDelayed(this,5000L);
        }
    };
    private void recoveryTick(){
        if(recovery==null)return;
        long now=android.os.SystemClock.elapsedRealtime();
        boolean nmeaOn=nmeaSettings().getBoolean(NMEA_ENABLED,false),obdOn=obdSettings().getBoolean(OBD_AUTOMATIC,true);
        boolean nmeaRecent=lastExternalNmeaFixMs>0&&now-lastExternalNmeaFixMs<15000L;
        boolean obdRecent=lastCoreObd>0&&now-lastCoreObd<20000L;
        if(recovery.enabled()&&nmeaOn&&externalNmea!=null){
            if(nmeaRecovery.update(now,!nmeaRecent&&!externalNmea.isActive())){
                recovery.event("nmea_reconnect",nmeaRecovery.attempts());
                externalNmea.disconnect();connectSavedNmea();
            }
        }else nmeaRecovery.reset();
        // Never interrupt an active ELM session: it may be scanning or calibrating CAN.
        if(recovery.enabled()&&obdOn&&obdReader!=null){
            if(obdRecovery.update(now,!obdReader.isActive())){
                recovery.event("obd_reconnect",obdRecovery.attempts());scheduleObdAuto(true);
            }
        }else obdRecovery.reset();
        recovery.health(navInternet(),nmeaOn,nmeaRecent,obdOn,obdRecent,osDeviceHealth);
    }
    private void startCoreWatchdog(){mainHandler.removeCallbacks(coreTick);mainHandler.post(coreTick);}
    private long lastOsDeviceAt=0L,lastOsCpuAt=0L,lastOsCpuMs=0L,osSampleId=0L;
    private long trimAt=0L;
    private void applyMemoryTrim(){trimAt=android.os.SystemClock.elapsedRealtime();if(offlineChile!=null)offlineChile.setMemoryPressure(true);lastOsDeviceAt=0;if(startupForeground&&pageLoaded)sendCoreHealth();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(level==android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW||level==android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL||level>=android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND){applyMemoryTrim();}}
    @Override public void onLowMemory(){super.onLowMemory();applyMemoryTrim();}
    private JSONObject osDeviceHealth=new JSONObject();
    private void sendCoreHealth(){
        long now=android.os.SystemClock.elapsedRealtime();
        JSONObject o=new JSONObject();
        try{
            ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            NetworkCapabilities caps=cm==null||cm.getActiveNetwork()==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());
            o.put("network",caps==null?"Sin red activa":(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":"Red activa")+
                (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?" · internet validado":" · internet sin validar"));
            o.put("gps",nmeaSettings().getBoolean(NMEA_ENABLED,false)?
                (lastExternalNmeaFixMs>0&&now-lastExternalNmeaFixMs<10000L?"NMEA activo · posición reciente":coreNmeaStatus+" · sin posición reciente"):
                (lastFixReceivedMs>0&&now-lastFixReceivedMs<10000L?"GPS Android · posición reciente":"GPS Android / Connector · sin posición reciente"));
            o.put("obd",lastCoreObd>0&&now-lastCoreObd<20000L&&obdReader!=null&&obdReader.isActive()?"Datos ECU recientes":coreObdStatus+" · sin datos recientes");
            int profiles=0;for(String t:LIGHT_TARGETS)if(loadLightCanProfile(t)!=null)profiles++;
            o.put("can",profiles+"/5 perfiles guardados"+(lastCoreCan>0&&now-lastCoreCan<8000L?" · lectura reciente":" · sin lectura reciente"));
            o.put("spotify",spotifyConnect==null?"Sin sesión":spotifyConnect.startupHealth());
            o.put("projection","Android Auto de la radio: gestionado por firmware; Rush no puede verificar el enlace");
            // Structured readiness is independent of localized status labels.
            JSONObject readiness=new JSONObject();
            readiness.put("internet",caps==null?false:caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
            boolean nmea=nmeaSettings().getBoolean(NMEA_ENABLED,false);
            long gpsAt=nmea?lastExternalNmeaFixMs:lastNavigationFixAtMs;
            boolean guidanceSource=nmea||"GPS".equals(lastNavigationFixSource);
            readiness.put("gpsSource",nmea?"NMEA iPhone":"Red".equals(lastNavigationFixSource)?"Red / Wi-Fi (sin guía)":"Android / Connector");
            readiness.put("gpsAgeMs",gpsAt>0&&now>=gpsAt?now-gpsAt:JSONObject.NULL);
            readiness.put("wifi",caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
            readiness.put("defaultHome",isDefaultHome());
            readiness.put("gps",guidanceSource&&GpsPrecision.recentSample(gpsAt,now,10000L));
            readiness.put("microphonePermission",checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED);
            readiness.put("odinEnabled",odinEnabled());
            readiness.put("odinListening",voiceAssistant!=null&&voiceAssistant.isListening());
            readiness.put("odinPhase",voiceAssistant==null?"idle":voiceAssistant.phase());
            readiness.put("odinIsolationReady",voiceAssistant!=null&&voiceAssistant.isolationReady());
            readiness.put("voiceIdEnabled",OdinVoiceProfile.enabled(this));
            readiness.put("voiceHiFi",OdinVoiceProfile.hiFi(this));
            readiness.put("spotifyLocalEnabled",localSpotifyEnabled());
            readiness.put("spotifyLocalConnected",spotifyLocal!=null&&spotifyLocal.ready());
            readiness.put("ecu",lastCoreObd>0&&now>=lastCoreObd&&now-lastCoreObd<20000L&&obdReader!=null&&obdReader.isActive());
            readiness.put("canProfiles",profiles);
            readiness.put("canRecent",lastCoreCan>0&&now>=lastCoreCan&&now-lastCoreCan<8000L);
            readiness.put("mapIncluded",offlineChile!=null&&offlineChile.available());
            readiness.put("mapReady",offlineChile!=null&&offlineChile.ready());
            readiness.put("routerInstalled",offlineRouter!=null&&offlineRouter.installed());
            readiness.put("routerMode",offlineRoutingMode());
            readiness.put("projectionVerified",JSONObject.NULL);
            o.put("readiness",readiness);
            if(lastOsDeviceAt==0||now-lastOsDeviceAt>=30000L){
                JSONObject device=new JSONObject();
                device.put("sampleId",++osSampleId);
                long cpu=android.os.Process.getElapsedCpuTime();
                if(lastOsCpuAt==0){lastOsCpuAt=now;lastOsCpuMs=cpu;}
                else if(now-lastOsCpuAt>=5000L&&cpu>=lastOsCpuMs){device.put("processCpuPct",100.0*(cpu-lastOsCpuMs)/(now-lastOsCpuAt));lastOsCpuAt=now;lastOsCpuMs=cpu;}
                Runtime runtime=Runtime.getRuntime();device.put("javaHeapMiB",(runtime.totalMemory()-runtime.freeMemory())/1048576L);
                int thermal=-1;if(Build.VERSION.SDK_INT>=29){try{android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);if(pm!=null)thermal=pm.getCurrentThermalStatus();}catch(Exception ignored){}}
                device.put("thermalStatus",thermal);
                boolean trimmed=trimAt>0&&now>=trimAt&&now-trimAt<90000L;
                device.put("memoryTrim",trimmed);
                boolean pressure=thermal>=3||trimmed;
                android.app.ActivityManager am=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
                if(am!=null){
                    android.app.ActivityManager.MemoryInfo mem=new android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(mem);
                    device.put("ramAvailableMiB",mem.availMem/1048576L);
                    device.put("ramTotalMiB",mem.totalMem/1048576L);
                    device.put("lowMemory",mem.lowMemory);pressure=pressure||mem.lowMemory||mem.availMem<384L*1048576L;
                }
                if(offlineChile!=null){offlineChile.setMemoryPressure(pressure);device.put("rasterCacheMiB",offlineChile.cacheMiB());device.put("rasterCacheLimitMiB",offlineChile.cacheLimitMiB());}
                android.os.StatFs storage=new android.os.StatFs(getFilesDir().getAbsolutePath());
                device.put("storageFreeMiB",storage.getAvailableBytes()/1048576L);
                device.put("storageTotalMiB",storage.getTotalBytes()/1048576L);
                osDeviceHealth=device;lastOsDeviceAt=now;
            }
            o.put("device",osDeviceHealth);
            o.put("deviceAgeMs",lastOsDeviceAt>0&&now>=lastOsDeviceAt?now-lastOsDeviceAt:JSONObject.NULL);
        }catch(Exception ignored){}
        javascript("if(window.rushCoreHealth)window.rushCoreHealth("+o.toString()+");");
    }
    private SpotifyArtworkFetcher spotifyArtwork;
    private TextToSpeech navSpeech;
    private RushOfflineVoice offlineVoice;
    private boolean navSpeechReady = false;
    private final AudioManager.OnAudioFocusChangeListener navAudioFocusListener = change -> { if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)runUi(()->stopNavigationSpeechInternal()); };
    private String navVoiceMode="human",activeUtterance=null;
    private boolean navVoiceDuck=true,navSpeechLocal=false;
    private float navVoiceVolume=1f;
    private long navSpeechSequence=0L,navSpeechInitGeneration=0L;
    private Runnable navSpeechDeadline=null;
    private String navFallbackType=null,navFallbackModifier=null;private double navFallbackMeters=0;
    private boolean navFocusHeld = false;
    private boolean navSpeechPriority=false;
    private String pendingNavSpeech = null;
    private WebView webView;
    private LocationManager locationManager;
    private boolean gpsRequested = false; // Solicitud manual del usuario.
    private boolean mapGpsActive = false; // GPS temporal del MAPA 2D.
    private boolean weatherGpsActive = false; // Ubicación opt-in del clima.
    // Filtros de antigüedad y prioridad GPS para no alternar con red imprecisa.
    private long lastFixElapsedNs = 0L;
    private long lastNavigationFixAtMs=0L;
    private String lastNavigationFixSource="";
    private long lastGpsFixNs = 0L;
    private long lastNetworkFixNs = 0L;
    private long lastAccurateGpsNs = 0L;
    private long lastFixReceivedMs = 0L;
    private long gpsRegisteredMs = 0L;
    private long lastGpsRestartMs = 0L;
    private int gpsFixCounter = 0;
    private int gpsRawCounter = 0;
    private long gpsRawReceivedMs = 0L;
    private String lastGpsProvider = "Ninguno";
    private String gpsRejectReason = "";
    // No suponer que el receptor avanza si Android devuelve siempre la misma posición.
    private boolean gpsTrackingEnabled() {
        return gpsRequested || mapGpsActive || weatherGpsActive || navBackgroundRequested;
    }
    private void sendGpsDiagnostics(long ageMs) {
        JSONObject info = new JSONObject();
        try {
            info.put("ageSeconds",Math.max(0,ageMs/1000L));
            info.put("rawCount",gpsRawCounter);
            info.put("acceptedCount",gpsFixCounter);
            info.put("provider",lastGpsProvider);
            info.put("rejectReason",gpsRejectReason);
            info.put("registered",gpsRegistered);
            info.put("precisionReason",precisionReason);info.put("precisionSource",precisionSource);info.put("precisionAccepted",gpsPrecision.accepted());info.put("precisionRejected",gpsPrecision.rejected());
        }catch(Exception ignored){}
        javascript("if(window.rushGpsDiagnostics)window.rushGpsDiagnostics("+info.toString()+");");
    }
    private boolean gpsRegistered = false;
    private boolean gpsWatchdogRunning = false;
    private final Runnable gpsWatchdog = new Runnable() {
        @Override public void run() {
            if(!gpsTrackingEnabled() || isFinishing() || isDestroyed()) {
                gpsWatchdogRunning=false;return;
            }
            long now=android.os.SystemClock.elapsedRealtime();
            // Después de reactivar el receptor, conceder una ventana nueva
            // de adquisición de señal; no usar el timestamp viejo del viaje previo.
            if(nmeaSettings().getBoolean(NMEA_ENABLED,false)&&lastExternalNmeaFixMs>0L&&now-lastExternalNmeaFixMs<10000L){
                mainHandler.postDelayed(this,4000L);return;
            }
            long latest=Math.max(lastFixReceivedMs,gpsRegisteredMs);
            long age=latest>0L?Math.max(0L,now-latest):0L;
            sendGpsDiagnostics(age);
            if(age>=10000L) {
                sendGpsStatus("SIN GPS NUEVO · "+(age/1000L)+" s · "
                    +lastGpsProvider+" · "+gpsFixCounter+" lecturas");
                boolean granted=Build.VERSION.SDK_INT<Build.VERSION_CODES.M
                    || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                      ==PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                      ==PackageManager.PERMISSION_GRANTED;
                if(granted && age>=17000L && now-lastGpsRestartMs>=30000L){
                    lastGpsRestartMs=now;
                    gpsRegistered=false;
                    // Reinscribir en GNSS+red sin alterar la última posición dibujada.
                    startGps();
                }
            }
            mainHandler.postDelayed(this,4000L);
        }
    };
    private void startGpsWatchdog() {
        if(!gpsTrackingEnabled() || gpsWatchdogRunning)return;
        gpsWatchdogRunning=true;
        mainHandler.postDelayed(gpsWatchdog,4000L);
    }
    private void stopGpsWatchdog(){
        gpsWatchdogRunning=false;
        mainHandler.removeCallbacks(gpsWatchdog);
    }
    private boolean pageLoaded = false;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService weatherExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService navigationExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService trafficQuoteExecutor = Executors.newSingleThreadExecutor();
    private volatile long lastTrafficQuoteAt=0L;
    private volatile boolean tlsProviderChecked = false;
    private volatile String tlsProviderStatus = "Sin comprobar";
    private final ExecutorService suggestionsExecutor = Executors.newSingleThreadExecutor();
    // Keep the home search independent of route requests and the other map.
    // At most two active lookups and one waiting; rapid typing replaces queued work.
    private final java.util.concurrent.ThreadPoolExecutor homeSearchExecutor =
        new java.util.concurrent.ThreadPoolExecutor(2,2,0L,java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.ArrayBlockingQueue<>(1),new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    private final java.util.concurrent.ThreadPoolExecutor homeLocalSearchExecutor =
        new java.util.concurrent.ThreadPoolExecutor(2,2,0L,java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.ArrayBlockingQueue<>(1),new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    private final Object homeSearchRateLock=new Object();
    private long nextHomeSearchAt=0L;
    private volatile int latestHomeSuggestionRequest=0;
    private final Object homeSearchDeliveryLock=new Object();
    private int homeSearchRevision=0;
    private String homeSearchDelivery="";
    private boolean homeSearchCurrent(int id){return id>0&&id==latestHomeSuggestionRequest&&!activityClosing;}
    private void cancelHomeSearch(int id){synchronized(homeSearchDeliveryLock){if(latestHomeSuggestionRequest==id){latestHomeSuggestionRequest=0;homeSearchDelivery="";}}}
    private String pollHomeSearch(int id){synchronized(homeSearchDeliveryLock){return homeSearchCurrent(id)?homeSearchDelivery:"";}}
    private boolean reserveHomeSearch(int id)throws InterruptedException{
        final long at;
        synchronized(homeSearchRateLock){long now=android.os.SystemClock.elapsedRealtime();at=Math.max(now,nextHomeSearchAt);nextHomeSearchAt=at+1300L;}
        long delay=at-android.os.SystemClock.elapsedRealtime();if(delay>0)Thread.sleep(delay);
        return homeSearchCurrent(id);
    }
    private volatile int latestSuggestionRequest = 0;
    private volatile long lastSuggestionFetchAt = 0L;
    private volatile long lastRouteRequest = 0L;
    private volatile long lastSearchRequest = 0L;
    // Iconos del PackageManager, sin descargas ni archivos externos.
    private final ExecutorService iconExecutor = Executors.newSingleThreadExecutor();
    private final LruCache<String, String> appIconCache = new LruCache<>(128);
    private volatile long lastWeatherRequest = 0L;
    private volatile double lastWeatherLat = 999.0;
    private volatile double lastWeatherLon = 999.0;
    private volatile String lastWeatherPayload = "";
    // Spotify ofrece emisiones opt-in sin acceso a notificaciones ni datos privados.
    private static final String SPOTIFY_METADATA = "com.spotify.music.metadatachanged";
    private static final String SPOTIFY_PLAYBACK = "com.spotify.music.playbackstatechanged";
    private String spotifyTrack = "";
    private String spotifyArtist = "";
    private String spotifyAlbum = "";
    private String spotifyTrackUri = "";
    private String spotifyCover = "";
    private long spotifyCoverAsked=0L;
    private long spotifyDurationMs = 0;
    private long spotifyPositionMs = 0;
    private long spotifyPositionReceivedAt = 0;
    private Boolean spotifyPlaying = null;
    private boolean spotifyReceiverRegistered = false;

    private final BroadcastReceiver spotifyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            long eventTime = intent.getLongExtra("timeSent", 0);
            if (eventTime != 0 && Math.abs(System.currentTimeMillis() - eventTime) > 120000L) {
                // Evitar mostrar notificaciones pegajosas antiguas como reproducción actual.
                return;
            }
            String action = intent.getAction();
            if (SPOTIFY_METADATA.equals(action)) {
                spotifyTrack = intent.getStringExtra("track") == null ? "" : intent.getStringExtra("track");
                spotifyArtist = intent.getStringExtra("artist") == null ? "" : intent.getStringExtra("artist");
                spotifyAlbum = intent.getStringExtra("album") == null ? "" : intent.getStringExtra("album");
                String incomingUri = intent.getStringExtra("id");
                if (incomingUri == null) incomingUri = "";
                if (!incomingUri.equals(spotifyTrackUri)) {
                    spotifyTrackUri = incomingUri;
                    spotifyCover = "";
                    spotifyCoverAsked=android.os.SystemClock.elapsedRealtime();
                    if (spotifyArtwork != null) spotifyArtwork.lookup(spotifyTrackUri);
                }
                // Spotify documenta length en segundos (Integer).
                spotifyDurationMs = Math.max(0, intent.getIntExtra("length", 0)) * 1000L;
                spotifyPositionMs = 0L;
                spotifyPositionReceivedAt = System.currentTimeMillis();
            } else if (SPOTIFY_PLAYBACK.equals(action)) {
                spotifyPlaying = intent.getBooleanExtra("playing", false);
                spotifyPositionMs = Math.max(0L, intent.getIntExtra("playbackPosition", 0));
                spotifyPositionReceivedAt = System.currentTimeMillis();
            } else return;
            sendSpotifyState();
        }
    };

    private void registerSpotifyReceiver() {
        if (spotifyReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(SPOTIFY_METADATA);
            filter.addAction(SPOTIFY_PLAYBACK);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(spotifyReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(spotifyReceiver, filter);
            }
            spotifyReceiverRegistered = true;
        } catch (RuntimeException ignored) {
            spotifyReceiverRegistered = false;
        }
    }

    private void sendSpotifyState() {
        JSONObject payload = new JSONObject();
        try {
            payload.put("track", spotifyTrack);
            payload.put("artist", spotifyArtist);
            payload.put("album", spotifyAlbum);
            payload.put("trackUri", spotifyTrackUri);
            payload.put("cover", spotifyCover);
            payload.put("playing", spotifyPlaying == null ? JSONObject.NULL : spotifyPlaying.booleanValue());
            payload.put("hasData", !spotifyTrack.isEmpty() || spotifyPlaying != null);
            payload.put("app", "Spotify");
            payload.put("source", "broadcast");
            payload.put("package", "com.spotify.music");
            payload.put("duration", spotifyDurationMs);
            payload.put("position", spotifyPositionMs);
            payload.put("updatedAt", spotifyPositionReceivedAt);
        } catch (Exception ignored) { }
        javascript("window.rushSpotifyState(" + payload.toString() + ");");
    }

    // Rush Connect is opt-in and foreground-only. The token never enters WebView or logs.
    private final RushConnectInbox rushConnectInbox=new RushConnectInbox();
    private final Object rushConnectLock=new Object();
    private int rushConnectEpoch;
    private RushConnectServer rushConnectServer;
    private String rushConnectApplying="",rushConnectMessage="";
    private android.app.Dialog rushConnectPairDialog;
    private SharedPreferences rushConnectPrefs(){return getSharedPreferences("rush_connect_v1",MODE_PRIVATE);}
    private boolean rushConnectEnabled(){return rushConnectPrefs().getBoolean("enabled",false);}
    private long rushConnectNow(){return android.os.SystemClock.elapsedRealtime();}
    private boolean rushConnectForeground(){return startupForeground&&pageLoaded&&!activityClosing&&!isFinishing()&&odinInteractive();}
    private String rushConnectToken(){
        String token=rushConnectPrefs().getString("token","");
        if(token.matches("[0-9a-f]{64}"))return token;
        byte[] key=new byte[32];new java.security.SecureRandom().nextBytes(key);
        StringBuilder b=new StringBuilder();for(byte v:key)b.append(String.format(Locale.ROOT,"%02x",v&255));
        token=b.toString();rushConnectPrefs().edit().putString("token",token).apply();return token;
    }
    private static final class RushConnectAddress{
        final java.net.InetAddress ip;final int prefix;
        RushConnectAddress(java.net.InetAddress a,int p){ip=a;prefix=p;}
    }
    private static boolean rushConnectPrivate(java.net.InetAddress address,int prefix){
        return address!=null&&RushConnectDestination.privateIPv4(address.getAddress())&&prefix>=8&&prefix<=30;
    }
    private RushConnectAddress rushConnectAddress(){
        // Prefer Android's connected Wi-Fi network; tethered interfaces may not be in getAllNetworks.
        try{
            ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            if(cm!=null)for(android.net.Network network:cm.getAllNetworks()){
                NetworkCapabilities caps=cm.getNetworkCapabilities(network);
                if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))continue;
                android.net.LinkProperties props=cm.getLinkProperties(network);if(props==null)continue;
                for(android.net.LinkAddress address:props.getLinkAddresses())if(rushConnectPrivate(address.getAddress(),address.getPrefixLength()))return new RushConnectAddress(address.getAddress(),address.getPrefixLength());
            }
        }catch(Exception ignored){}
        try{
            java.util.Enumeration<java.net.NetworkInterface> it=java.net.NetworkInterface.getNetworkInterfaces();
            while(it!=null&&it.hasMoreElements()){
                java.net.NetworkInterface ni=it.nextElement();String name=ni.getName();
                if(!ni.isUp()||ni.isLoopback()||!name.matches("(?i)(?:wlan|wifi|ap|swlan|p2p|eth|softap).*"))continue;
                for(java.net.InterfaceAddress address:ni.getInterfaceAddresses())if(rushConnectPrivate(address.getAddress(),address.getNetworkPrefixLength()))return new RushConnectAddress(address.getAddress(),address.getNetworkPrefixLength());
            }
        }catch(Exception ignored){}
        return null;
    }
    private void stopRushConnect(){
        synchronized(rushConnectLock){
            ++rushConnectEpoch;
            if(rushConnectServer!=null){rushConnectServer.close();rushConnectServer=null;}
        }
        if(rushConnectPairDialog!=null){rushConnectPairDialog.dismiss();rushConnectPairDialog=null;}
    }
    private void ensureRushConnect(){
        if(!rushConnectEnabled()||!rushConnectForeground()||!fastBoot.released()){
            if(rushConnectServer!=null)stopRushConnect();return;
        }
        RushConnectAddress addr=rushConnectAddress();
        if(addr==null){if(rushConnectServer!=null)stopRushConnect();return;}
        if(rushConnectServer!=null&&addr.ip.getHostAddress().equals(rushConnectServer.ip)&&addr.prefix==rushConnectServer.prefix)return;
        stopRushConnect();
        try{
            String html;
            try(InputStream in=getAssets().open("rush_connect_phone.html");ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];for(int n;(n=in.read(b))!=-1;)out.write(b,0,n);html=out.toString("UTF-8");
            }
            final int epoch;
            synchronized(rushConnectLock){
                epoch=++rushConnectEpoch;
                rushConnectServer=new RushConnectServer(addr.ip,addr.prefix,rushConnectToken(),html,d->{
                    synchronized(rushConnectLock){
                        if(epoch!=rushConnectEpoch||activityClosing)return false;
                        if(rushConnectInbox.offer(d,rushConnectNow())==null)return false;
                    }
                    runUi(()->{rushConnectMessage="Destino recibido. Confirma estacionado.";sendRushConnectState();});
                    return true;
                });
                rushConnectServer.start();
            }
        }catch(Exception ignored){rushConnectMessage="No se pudo abrir Rush Connect. Reintenta.";}
    }
    private JSONArray rushConnectHistory(){
        try{return new JSONArray(rushConnectPrefs().getString("history","[]"));}catch(Exception ignored){return new JSONArray();}
    }
    private JSONObject rushConnectPayload(RushConnectInbox.Item item){
        JSONObject data=new JSONObject();try{
            RushConnectDestination d=item.destination;data.put("id",item.id);data.put("label",d.label);data.put("source",d.source);data.put("coordinates",d.coordinates());
            if(d.coordinates()){data.put("lat",d.lat);data.put("lon",d.lon);}
        }catch(Exception ignored){}return data;
    }
    private void sendRushConnectState(){
        if(!pageLoaded)return;
        JSONObject state=new JSONObject();try{
            boolean enabled=rushConnectEnabled();RushConnectServer server=rushConnectServer;
            state.put("enabled",enabled);state.put("ready",server!=null&&server.ready());
            state.put("address",server!=null&&server.ready()?server.base():"");
            state.put("status",!enabled?"Desactivado.":server==null?"Sin red Wi-Fi privada disponible.":server.ready()?"Listo para recibir destinos.":server.error().isEmpty()?"Preparando receptor local…":server.error());
            state.put("message",rushConnectMessage);state.put("history",rushConnectHistory());
            RushConnectInbox.Item item=rushConnectInbox.peek(rushConnectNow());if(item!=null)state.put("pending",rushConnectPayload(item));else state.put("pending",JSONObject.NULL);
        }catch(Exception ignored){}
        javascript("if(window.rushConnectState)window.rushConnectState("+state.toString()+");");
    }
    private void setRushConnect(boolean enabled){
        if(!rushConnectForeground()||!voiceStopped()){message("Estaciona con lectura de velocidad reciente.");sendRushConnectState();return;}
        if(!enabled){
            stopRushConnect();rushConnectInbox.clear();rushConnectApplying="";
            rushConnectPrefs().edit().putBoolean("enabled",false).remove("token").apply();rushConnectMessage="Teléfono desvinculado.";
        }else{rushConnectPrefs().edit().putBoolean("enabled",true).apply();rushConnectMessage="";ensureRushConnect();}
        sendRushConnectState();
    }
    private void pairRushConnect(){
        if(!rushConnectForeground()||!voiceStopped()){message("Estaciona con lectura reciente para vincular.");return;}
        ensureRushConnect();RushConnectServer server=rushConnectServer;
        if(server==null||!server.ready()){sendRushConnectState();message("Activa Rush Connect y conecta el iPhone a la misma red. Reintenta.");return;}
        try{
            String url=server.base()+"/#"+server.token;
            com.google.zxing.common.BitMatrix bits=new com.google.zxing.qrcode.QRCodeWriter().encode(url,com.google.zxing.BarcodeFormat.QR_CODE,256,256);
            int[] pixels=new int[256*256];for(int y=0;y<256;y++)for(int x=0;x<256;x++)pixels[y*256+x]=bits.get(x,y)?0xff000000:0xffffffff;
            Bitmap bitmap=Bitmap.createBitmap(pixels,256,256,Bitmap.Config.ARGB_8888);
            android.widget.LinearLayout form=new android.widget.LinearLayout(this);form.setOrientation(android.widget.LinearLayout.VERTICAL);form.setPadding(18,6,18,10);form.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            android.widget.TextView hint=new android.widget.TextView(this);hint.setText("Escanea con la cámara del iPhone en la misma red privada. La página incluye los pasos de Atajos. No compartas el QR.");form.addView(hint);
            android.widget.ImageView image=new android.widget.ImageView(this);image.setImageBitmap(bitmap);
            int size=(int)(174*getResources().getDisplayMetrics().density);form.addView(image,new android.widget.LinearLayout.LayoutParams(size,size));
            android.widget.TextView manual=new android.widget.TextView(this);manual.setText(server.base()+" · HTTP local sin cifrado");form.addView(manual);
            android.widget.ScrollView scroll=new android.widget.ScrollView(this);scroll.addView(form);
            if(rushConnectPairDialog!=null)rushConnectPairDialog.dismiss();
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Rush Connect · vincular iPhone").setView(scroll)
                .setNegativeButton("Cerrar",null).setPositiveButton("Desvincular",(d,w)->setRushConnect(false)).create();
            rushConnectPairDialog=dialog;dialog.show();
            if(dialog.getWindow()!=null)dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }catch(Exception e){message("No se pudo generar el QR. Reintenta.");}
    }
    private void showRushConnectInbox(){
        if(!rushConnectForeground()||!voiceStopped()){message("Destino pendiente. Estaciona para confirmar.");return;}
        RushConnectInbox.Item item=rushConnectInbox.peek(rushConnectNow());
        if(item==null){message("No hay destino pendiente.");sendRushConnectState();return;}
        RushConnectDestination dest=item.destination;
        String detail=dest.label+"\n"+dest.source+(dest.coordinates()?String.format(Locale.ROOT,"\n%.6f, %.6f",dest.lat,dest.lon):"\nSe abrirá la búsqueda para elegir el lugar.");
        new android.app.AlertDialog.Builder(this).setTitle("Destino recibido del teléfono").setMessage(detail)
            .setNeutralButton("Más tarde",null)
            .setNegativeButton("Descartar",(d,w)->{if(rushConnectForeground()&&voiceStopped()){rushConnectInbox.take(item.id,rushConnectNow());rushConnectMessage="Destino descartado.";sendRushConnectState();}})
            .setPositiveButton(dest.coordinates()?"Preparar ruta":"Buscar",(d,w)->acceptRushConnect(item.id,false)).show();
    }
    private void acceptRushConnect(String id,boolean voice){
        if(!rushConnectForeground()||!voiceStopped()){if(voice)voiceFeedback("Estaciona para confirmar el destino.");else message("Estaciona para confirmar el destino.");return;}
        RushConnectInbox.Item item=rushConnectInbox.peek(rushConnectNow());
        if(item==null||!item.id.equals(id)||!rushConnectApplying.isEmpty()){if(voice)voiceFeedback("No hay un destino pendiente disponible.");sendRushConnectState();return;}
        rushConnectApplying=id;
        final WebView view=webView;
        if(view==null){rushConnectApplying="";return;}
        try{
            view.evaluateJavascript("(function(){return !!(window.RushHomeNavigation&&window.RushHomeNavigation.acceptShared&&window.RushHomeNavigation.acceptShared("+rushConnectPayload(item).toString()+"));})()",result->{
                if(!id.equals(rushConnectApplying))return;
                rushConnectApplying="";
                if("true".equals(result)&&rushConnectInbox.take(id,rushConnectNow())!=null){
                    try{
                        JSONArray old=rushConnectHistory(),next=new JSONArray();
                        JSONObject record=new JSONObject();record.put("label",item.destination.label);record.put("source",item.destination.source);record.put("at",System.currentTimeMillis());next.put(record);
                        for(int i=0;i<Math.min(7,old.length());i++)next.put(old.get(i));
                        rushConnectPrefs().edit().putString("history",next.toString()).apply();
                    }catch(Exception ignored){}
                    rushConnectMessage=item.destination.coordinates()?"Destino entregado al navegador; espera confirmación de ruta.":"Búsqueda enviada. Selecciona la coincidencia correcta.";
                    if(voice)voiceFeedback(item.destination.coordinates()?"Destino recibido. Espera el cálculo de ruta.":"Selecciona el resultado de búsqueda.");
                }else{
                    rushConnectMessage="No se pudo entregar. Se mantiene el destino pendiente y la ruta anterior.";
                    if(voice)voiceFeedback("No se pudo entregar el destino. Reintenta estacionado con GPS reciente.");
                }
                sendRushConnectState();
            });
            mainHandler.postDelayed(()->{if(id.equals(rushConnectApplying)){rushConnectApplying="";rushConnectMessage="Entrega sin confirmación. Reintenta.";sendRushConnectState();}},5000L);
        }catch(RuntimeException ex){rushConnectApplying="";sendRushConnectState();}
    }

    // Fast Boot: the first WebView frame wins over optional I/O and service startup.
    private final RushFastBootPolicy fastBoot=new RushFastBootPolicy();
    private boolean fastBootServices=false,fastBootWarmStarted=false,fastBootVisualRequested=false;
    private final Runnable fastBootFallback=()->releaseFastBoot(false);
    private final Runnable fastBootExtras=()->{
        if(!fastBootServices||!startupForeground||activityClosing||!pageLoaded)return;
        startCoreWatchdog();
        if(rushConnectEnabled())ensureRushConnect();sendRushConnectState();
        if(guardian!=null)guardian.tick();if(tripHistory!=null)tripHistory.tick();
        armOdin();
        if(localSpotifyEnabled()&&mediaStartup.done("music"))localSpotify().refreshMetadata();
        if(!fastBootWarmStarted){
            fastBootWarmStarted=true;
            final OfflineDestinationIndex destinations=offlineDestinations;
            final OfflineChileTiles tiles=offlineChile;
            new Thread(()->{
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                // Serial preparation avoids two large asset copies competing with rendering.
                if(!activityClosing&&destinations!=null)destinations.warmUp();
                if(!activityClosing&&tiles!=null)tiles.warmUp();
                runUi(()->{if(startupForeground&&pageLoaded)sendFastBootState();});
            },"rush-offline-fastboot").start();
        }
        sendFastBootState();
    };
    private void sendFastBootState(){
        JSONObject state=new JSONObject();
        try{
            state.put("pageMs",fastBoot.pageMs());
            state.put("visualMs",fastBoot.visualMs());
            state.put("visualConfirmed",fastBoot.visualConfirmed());
            state.put("services",fastBootServices);
            state.put("destinations",offlineDestinations!=null&&offlineDestinations.ready());
            state.put("map",offlineChile!=null&&offlineChile.ready());
        }catch(Exception ignored){}
        javascript("if(window.rushFastBootState)window.rushFastBootState("+state.toString()+");");
    }
    private void releaseFastBoot(boolean visual){
        if(activityClosing||!pageLoaded||webView==null)return;
        fastBoot.release(android.os.SystemClock.elapsedRealtime(),visual);
        mainHandler.removeCallbacks(fastBootFallback);
        activateFastBootServices();
        sendFastBootState();
    }
    private void activateFastBootServices(){
        if(!fastBoot.released()||fastBootServices||!startupForeground||!pageLoaded||activityClosing)return;
        fastBootServices=true;
        startCabinSensor();
        if(rushUpdater!=null)rushUpdater.resume();
        obdInForeground=true;
        scheduleObdAuto(true);
        connectSavedNmea();
        if(spotifySession!=null)spotifySession.foreground(true);
        if(spotifyConnect!=null){spotifyConnect.resume();spotifyConnect.uiReady();}
        sendSpotifyState();sendDockIcons();sendHomeState();sendObdAutoState();sendLightCanProfiles();
        sendStartupSettings();scheduleVehicleStartup();
        nmeaInfoToWeb(nmeaSettings().getBoolean(NMEA_ENABLED,false)?"GPS Metrics · conexión automática":"GPS iPhone no configurado o desactivado");
        mainHandler.removeCallbacks(fastBootExtras);
        mainHandler.postDelayed(fastBootExtras,RushFastBootPolicy.EXTRAS_MS);
    }
    private void firstPageReady(WebView view){
        fastBoot.pageReady(android.os.SystemClock.elapsedRealtime());
        if(fastBoot.released()){activateFastBootServices();sendFastBootState();return;}
        if(fastBootVisualRequested)return;
        fastBootVisualRequested=true;
        mainHandler.postDelayed(fastBootFallback,RushFastBootPolicy.VISUAL_TIMEOUT_MS);
        try{
            view.postVisualStateCallback(1L,new WebView.VisualStateCallback(){
                @Override public void onComplete(long requestId){
                    if(view==webView&&pageLoaded&&!activityClosing)releaseFastBoot(true);
                }
            });
        }catch(RuntimeException ignored){/* timeout also releases services */}
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        fastBoot.begin(android.os.SystemClock.elapsedRealtime());
        super.onCreate(savedInstanceState);
        pendingSystemHome=getIntent()!=null&&getIntent().hasCategory(Intent.CATEGORY_HOME);
        smartBackup=new RushBackup(this);
        applySmartBackupAtStart();
        // Enable previously configured devices on this requested upgrade; future explicit disconnects are preserved.
        if(!startupPrefs().getBoolean("ignition1134_migrated",false)){
            obdSettings().edit().putBoolean(OBD_AUTOMATIC,true).commit();
            if(nmeaSettings().contains(NMEA_HOST)&&ExternalNmeaGps.validLocalIpv4(nmeaSettings().getString(NMEA_HOST,"")))nmeaSettings().edit().putBoolean(NMEA_ENABLED,true).commit();
            startupPrefs().edit().putBoolean("music",true).putBoolean("openSpotify",true).putBoolean("wake",true).remove("music_boot").remove("spotify_open_boot").putBoolean("ignition1134_migrated",true).commit();
        }
        offlineRouter=new RushOfflineRouter(this);
        recovery=new RushRecovery(this,payload->javascript("if(window.rushRecoveryState)window.rushRecoveryState("+payload.toString()+");"));
        // Migration for the owner's Android Auto host mode: no extra AutoKit launch.
        if(!startupPrefs().getBoolean("core421_migrated",false))startupPrefs().edit().putBoolean("projection",false).putBoolean("core421_migrated",true).commit();
        IntentFilter screenFilter=new IntentFilter(Intent.ACTION_SCREEN_OFF);screenFilter.addAction(Intent.ACTION_SCREEN_ON);
        try{if(Build.VERSION.SDK_INT>=33)registerReceiver(coreScreenReceiver,screenFilter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(coreScreenReceiver,screenFilter);coreReceiverRegistered=true;}catch(Exception ignored){}
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        spotifyArtwork = new SpotifyArtworkFetcher((uri, coverUrl) -> {
            // Evita que una respuesta de otra canción sustituya la imagen actual.
            if (uri != null && uri.equals(spotifyTrackUri)) {
                spotifyCover = coverUrl;
                sendSpotifyState();
            }
        });
        registerSpotifyReceiver();
        spotifySession=new RushSpotifySession(this,data->javascript("if(window.rushSpotifySessionState)window.rushSpotifySessionState("+data.toString()+");"));
        spotifyConnect = new SpotifyConnectClient(this, new SpotifyConnectClient.Callback() {
            @Override public void event(String expression) {
                javascript(expression);
            }
            @Override public void openBrowser(Uri uri) {
                try {
                    Intent browser = new Intent(Intent.ACTION_VIEW, uri);
                    browser.addCategory(Intent.CATEGORY_BROWSABLE);
                    startActivity(browser);
                } catch (Exception error) {
                    message("No hay navegador compatible para autorizar Spotify.");
                }
            }
        });
        if (spotifyConnect.handles(getIntent().getData())) {
            spotifyConnect.handleRedirect(getIntent());getIntent().setData(null);
        }
        externalNmea = new ExternalNmeaGps(new ExternalNmeaGps.Listener() {
            @Override public void onStatus(String status) {
                coreNmeaStatus=status;nmeaInfoToWeb(status);
            }
            @Override public void onFix(double lat,double lon,Double kmh,Double bearing) {
                acceptExternalNmea(lat,lon,kmh,bearing);
            }
        });
        tripHistory=new RushTripHistory(this,payload->javascript("if(window.rushTripHistoryState)window.rushTripHistoryState("+payload.toString()+");"));
        guardian=new RushGuardian(this,payload->javascript("if(window.rushGuardianState)window.rushGuardianState("+payload.toString()+");"),()->guardianBeep());
        obdReader = new ObdReader(new ObdReader.Listener() {
            @Override public void onStatus(String status) {
                coreObdStatus=status;
                javascript("window.rushObdStatus(" + JSONObject.quote(status) + ");");
            }
            @Override public void onData(JSONObject snapshot) {
                voiceObdSpeed=snapshot.optDouble("speed",Double.NaN);voiceObdAt=snapshot.optLong("speedSampleElapsedMs",0);
                if(guardian!=null)guardian.accept(snapshot);
                if(tripHistory!=null)tripHistory.obd(snapshot);
                if(!snapshot.isNull("speed")||!snapshot.isNull("rpm")||!snapshot.isNull("coolant"))lastCoreObd=android.os.SystemClock.elapsedRealtime();else if(snapshot.length()==0)lastCoreObd=0;
                if(rushUpdater!=null)rushUpdater.speedAt(true,snapshot.isNull("speed")?null:snapshot.optDouble("speed",Double.NaN),voiceObdAt);
                javascript("window.rushObdData(" + snapshot.toString() + ");");
            }
            @Override public void onLightCan(JSONObject info) {
                if("readings".equals(info.optString("kind"))){long now=android.os.SystemClock.elapsedRealtime(),sample=info.optLong("sampleElapsedMs",0);if(sample<=0||now<sample||now-sample>1200)return;JSONObject v=info.optJSONObject("valid");if(v!=null)for(String t:LIGHT_TARGETS)if(v.optBoolean(t))lastCoreCan=sample;}
                else if("offline".equals(info.optString("kind")))lastCoreCan=0;
                javascript("if(window.rushLightCanEvent)window.rushLightCanEvent("+
                    info.toString()+");");
            }
            @Override public void onDiagnostic(JSONObject info) {
                if(guardian!=null)guardian.scan(info);
                javascript("if(window.rushDiagnosticEvent)window.rushDiagnosticEvent("+
                    info.toString()+");");
            }
        });
        restoreLightProfiles();
        // Base nacional de calles: se descomprime una sola vez en segundo plano.
        offlineChile=new OfflineChileTiles(this);
        offlineDestinations=new OfflineDestinationIndex(this);
        // Databases are prepared serially only after the visual startup gate.
        rushUpdater=new RushUpdater(this, payload -> javascript("if(window.rushUpdateState)window.rushUpdateState("+payload.toString()+");"));
        webView = new WebView(this);
        webView.setBackgroundColor(0xFFE9EDF4);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkImage(false);
        // Identificación de la app y caché estándar para los mosaicos OSM.
        settings.setUserAgentString(settings.getUserAgentString()
                + " RushLauncher/4.20.12 (+https://github.com/jdelgado697/RushLauncher-Toyota-Rush)");
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        webView.addJavascriptInterface(new RushBridge(), "Rush");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view,
                    WebResourceRequest request) {
                if(request==null||request.getUrl()==null)return null;
                if("rush-offline.local".equals(request.getUrl().getHost())&&
                    offlineChile!=null)
                    return OfflineChileTiles.intercept(
                        request.getUrl().toString(),offlineChile);
                return null;
            }
            @Override
            public void onPageFinished(WebView view, String url) {
                pageLoaded = true;
                if(recovery!=null)recovery.pageReady();
                dispatchExternalNavigation();
                // Essential GPS remains requested by the dashboard; optional services wait
                // until WebView confirms the visual state, with a bounded fallback.
                firstPageReady(view);
            }
            @Override
            public boolean onRenderProcessGone(WebView view,android.webkit.RenderProcessGoneDetail detail){
                stopRushConnect();
                if(spotifySession!=null)spotifySession.cancel();
                if(recovery!=null)recovery.event("renderer_gone",detail.didCrash()?1:0);
                pageLoaded=false;fastBootServices=false;mainHandler.removeCallbacks(fastBootExtras);mainHandler.removeCallbacks(fastBootFallback);voiceConfirmationEpoch++;cancelOdinSpotify();stopOdinLease();if(voiceAssistant!=null)voiceAssistant.cancel();mainHandler.removeCallbacks(coreTick);mainHandler.removeCallbacks(startupMusic);mainHandler.removeCallbacks(startupProjection);
                setNavigationSessionActive(false);pauseNavigationSensors();if(rushUpdater!=null)rushUpdater.pause();if(spotifyConnect!=null){spotifyConnect.cancelStartup();spotifyConnect.pause();}
                // Renderer is unusable. Do not reload the active route silently.
                if(view==webView){
                    android.widget.LinearLayout safe=new android.widget.LinearLayout(MainActivity.this);
                    safe.setOrientation(android.widget.LinearLayout.VERTICAL);safe.setGravity(android.view.Gravity.CENTER);
                    safe.setPadding(24,24,24,24);safe.setBackgroundColor(0xff102235);
                    android.widget.TextView label=new android.widget.TextView(MainActivity.this);
                    label.setTextColor(0xffffffff);label.setTextSize(18);
                    label.setText("Rush: proceso gráfico detenido. Usa el tablero original. Reabre Rush cuando estés estacionado; la ruta activa puede perderse.");
                    safe.addView(label);
                    android.widget.Button reopen=new android.widget.Button(MainActivity.this);reopen.setText("Reabrir Rush estando estacionado");
                    safe.addView(reopen);
                    setContentView(safe);
                    webView=null;view.destroy();
                    reopen.setOnClickListener(v->new android.app.AlertDialog.Builder(MainActivity.this)
                        .setMessage("¿Estás estacionado? Se reiniciará la interfaz y la ruta activa puede perderse.")
                        .setNegativeButton("Cancelar",null).setPositiveButton("Reabrir",(dialog,which)->{
                            if(recovery!=null)recovery.event("renderer_manual_reopen",0);
                            recreate();
                        }).show());
                }else{view.destroy();}
                return true;
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !url.startsWith("file:///android_asset/");
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    private void runUi(Runnable task) {
        if(!activityClosing)mainHandler.post(()->{if(!activityClosing&&!isDestroyed())task.run();});
    }

    private void javascript(String expression) {
        runUi(() -> {
            if (webView != null && pageLoaded && !activityClosing) {
                try{webView.evaluateJavascript(expression, null);}catch(IllegalStateException ignored){}
            }
        });
    }

    private void sendGpsStatus(String value) {
        javascript("window.rushGpsStatus(" + JSONObject.quote(value) + ");");
    }

    private void message(String value) {
        Toast.makeText(this, value, Toast.LENGTH_SHORT).show();
    }

    private void launchPackage(String packageName, String displayName) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(packageName);
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(intent);
                return;
            } catch (Exception ignored) {
                // El fabricante puede restringir actividades de aplicaciones externas.
            }
        }
        message(displayName + " no esta disponible en este Android Box");
    }

    private void launchAutoKit() {
        String[] candidates = {
                "cn.manstep.phonemirrorBox",
                "cn.manstep.phonemirrorBox2",
                "com.carlinkit.autokit",
                "com.zjinnova.zlink",
                "com.suding.speedplay"
        };
        for (String pkg : candidates) {
            Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent != null) {
                try {
                    startActivity(intent);
                    return;
                } catch (Exception ignored) { }
            }
        }
        Intent query = new Intent(Intent.ACTION_MAIN);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        List<android.content.pm.ResolveInfo> apps =
                getPackageManager().queryIntentActivities(query, 0);
        for (android.content.pm.ResolveInfo app : apps) {
            CharSequence label = app.loadLabel(getPackageManager());
            String name = label == null ? "" : label.toString().toLowerCase();
            if (name.contains("autokit") || name.contains("zlink")) {
                Intent intent = new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_LAUNCHER);
                intent.setClassName(app.activityInfo.packageName, app.activityInfo.name);
                try {
                    startActivity(intent);
                    return;
                } catch (Exception ignored) { }
            }
        }
        message("No se encontro AutoKit. Regresa al inicio del TBox para abrirlo.");
    }

    /**
     * Lista únicamente apps con pantalla de inicio (MAIN/LAUNCHER).
     * Sin QUERY_ALL_PACKAGES ni acceso a datos sensibles.
     */
    private List<android.content.pm.ResolveInfo> launcherApps() {
        Intent query = new Intent(Intent.ACTION_MAIN);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        return getPackageManager().queryIntentActivities(query, 0);
    }

    private static final String[] AUTOKIT_PACKAGES = {
            "cn.manstep.phonemirrorBox",
            "cn.manstep.phonemirrorBox2",
            "com.carlinkit.autokit",
            "com.zjinnova.zlink",
            "com.suding.speedplay"
    };
    private static final String[] MAP_PACKAGES = {
            "com.google.android.apps.maps",
            "com.google.android.apps.mapslite",
            "app.organicmaps",
            "net.osmand",
            "com.here.app.maps"
    };

    /** Devuelve un ícono real del launcher, no un logo inventado. */
    private String pngIcon(android.content.pm.ResolveInfo info) {
        if (info == null || info.activityInfo == null) return "";
        String key = info.activityInfo.packageName + "/" + info.activityInfo.name;
        String cached = appIconCache.get(key);
        if (cached != null) return cached;
        String data = "";
        try {
            Drawable drawable = info.loadIcon(getPackageManager());
            if (drawable != null) {
                // 64×64 evita enviar bitmaps gigantes al WebView 800×480.
                Bitmap bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bmp);
                drawable.setBounds(0, 0, 64, 64);
                drawable.draw(canvas);
                ByteArrayOutputStream encoded = new ByteArrayOutputStream();
                if (bmp.compress(Bitmap.CompressFormat.PNG, 90, encoded)) {
                    data = "data:image/png;base64," +
                            Base64.encodeToString(encoded.toByteArray(), Base64.NO_WRAP);
                }
                bmp.recycle();
            }
        } catch (Exception ignored) { }
        appIconCache.put(key, data);
        return data;
    }

    private android.content.pm.ResolveInfo findLauncherApp(
            List<android.content.pm.ResolveInfo> apps, String name) {
        for (android.content.pm.ResolveInfo info : apps) {
            if (info.activityInfo != null && name.equals(info.activityInfo.packageName)) {
                return info;
            }
        }
        return null;
    }

    private android.content.pm.ResolveInfo firstLauncherApp(
            List<android.content.pm.ResolveInfo> apps, String[] packages) {
        for (String pkg : packages) {
            android.content.pm.ResolveInfo candidate = findLauncherApp(apps, pkg);
            if (candidate != null) return candidate;
        }
        return null;
    }

    private android.content.pm.ResolveInfo findAutoKit(
            List<android.content.pm.ResolveInfo> apps) {
        android.content.pm.ResolveInfo preferred = firstLauncherApp(apps, AUTOKIT_PACKAGES);
        if (preferred != null) return preferred;
        for (android.content.pm.ResolveInfo app : apps) {
            if (app.activityInfo == null) continue;
            CharSequence title = app.loadLabel(getPackageManager());
            String label = title == null ? "" :
                    title.toString().toLowerCase(java.util.Locale.ROOT);
            if (label.contains("autokit") || label.contains("zlink")) return app;
        }
        return null;
    }

    private JSONObject describeApp(android.content.pm.ResolveInfo info) throws Exception {
        JSONObject result = new JSONObject();
        String name = String.valueOf(info.loadLabel(getPackageManager()));
        result.put("name", name.trim().isEmpty() ? info.activityInfo.packageName : name);
        result.put("package", info.activityInfo.packageName);
        String image = pngIcon(info);
        if (!image.isEmpty()) result.put("icon", image);
        return result;
    }

    /**
     * Actualiza los íconos del dock desde el dispositivo; si la app no existe
     * no se suministra un logo, por lo que queda el símbolo neutral del botón.
     */
    private void sendDockIcons() {
        iconExecutor.execute(() -> {
            JSONArray dock = new JSONArray();
            try {
                List<android.content.pm.ResolveInfo> apps = launcherApps();
                android.content.pm.ResolveInfo[] choices = {
                        firstLauncherApp(apps, MAP_PACKAGES),
                        findLauncherApp(apps, "com.spotify.music"),
                        findAutoKit(apps)
                };
                String[] actions = {"route", "spotify", "autokit"};
                for (int n = 0; n < choices.length; n++) {
                    if (choices[n] == null) continue;
                    JSONObject item = describeApp(choices[n]);
                    item.put("action", actions[n]);
                    dock.put(item);
                }
            } catch (Exception ignored) { }
            javascript("window.rushDockApps(" + dock.toString() + ");");
        });
    }

    private void sendInstalledApps() {
        iconExecutor.execute(() -> {
            JSONArray result = new JSONArray();
            try {
                List<android.content.pm.ResolveInfo> apps = launcherApps();
                java.util.Collections.sort(apps, (a, b) -> {
                    String first = String.valueOf(a.loadLabel(getPackageManager()));
                    String second = String.valueOf(b.loadLabel(getPackageManager()));
                    return first.compareToIgnoreCase(second);
                });
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (android.content.pm.ResolveInfo info : apps) {
                    if (info.activityInfo == null) continue;
                    String pkg = info.activityInfo.packageName;
                    if (pkg == null || pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                    result.put(describeApp(info));
                }
            } catch (Exception ignored) { }
            javascript("window.rushInstalledApps(" + result.toString() + ");");
        });
    }

    private void openInstalledApp(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        // Comprobar que el paquete aparece entre los lanzadores accesibles.
        for (android.content.pm.ResolveInfo app : launcherApps()) {
            if (app.activityInfo == null || !pkg.equals(app.activityInfo.packageName)) continue;
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setClassName(app.activityInfo.packageName, app.activityInfo.name);
            try {
                startActivity(intent);
                return;
            } catch (Exception e) {
                break;
            }
        }
        message("No se pudo abrir la aplicación seleccionada");
    }

    /**
     * Navegación sin depender de Waze.
     * Google Maps instalado -> navegador instalado -> sitio Maps mediante ACTION_VIEW.
     * Los servicios web de rutas requieren internet.
     */
    private static final String SPOTIFY_PLAYLIST_ID = "6jaGMO7U1463pu2nSX2V6v";

    /** Abrir la playlist del usuario en Spotify oficial, o en navegador si no está. */
    private void openSpotifyPlaylist() {
        try {
            Intent nativeSpotify = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("spotify:playlist:" + SPOTIFY_PLAYLIST_ID));
            nativeSpotify.setPackage("com.spotify.music");
            startActivity(nativeSpotify);
            return;
        } catch (Exception ignored) {
            // Algunos Android Box no exponen este intent.
        }
        try {
            Intent webSpotify = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://open.spotify.com/playlist/" + SPOTIFY_PLAYLIST_ID));
            webSpotify.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(webSpotify);
        } catch (Exception error) {
            message("No se encontró Spotify ni navegador compatible en el TBox");
        }
    }

    private void openSpotifyWeb() {
        try {
            Intent site = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://open.spotify.com/"));
            site.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(site);
            message("Spotify no está instalado. Abriendo versión web; el control externo puede no funcionar.");
        } catch (Exception ex) {
            message("Spotify no está disponible. Comprueba las apps instaladas.");
        }
    }

    // 4.20.1: mapa ligero dentro del WebView principal, sin arrancar MapLibre GL.
    // Es compatible con los accesos del dock y con Rush.navigate(destino).
    private void openMaps(String destination) {
        String place = destination == null ? "" : destination.trim();
        if (place.length() > 140) place = place.substring(0, 140);
        javascript("if(window.rushOpenEmbeddedMap)window.rushOpenEmbeddedMap("
                + JSONObject.quote(place) + ");");
    }

    private void openRoute(String action) {
        switch (action) {
            case "spotifyPlaylist":
                openSpotifyPlaylist();
                break;
            case "spotify":
                Intent installedSpotify = getPackageManager().getLaunchIntentForPackage("com.spotify.music");
                if (installedSpotify != null) {
                    try { startActivity(installedSpotify); }
                    catch (Exception ex) { openSpotifyWeb(); }
                } else openSpotifyWeb();
                break;
            case "maps":
            case "waze":
                openMaps("");
                break;
            case "youtube":
                launchPackage("com.google.android.youtube", "YouTube");
                break;
            case "netflix":
                launchPackage("com.netflix.mediaclient", "Netflix");
                break;
            case "phone":
            case "autokit":
                launchAutoKit();
                break;
            case "bluetoothSettings":
                openBluetoothSettings();
                break;
            case "settings":
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Exception ex) {
                    message("No se pueden abrir los ajustes de Android");
                }
                break;
            case "radio":
                message("La radio FM se utiliza desde la pantalla original Toyota");
                break;
            case "enableHome":
                enableHomeOption();
                break;
            case "exit":
                exitToOriginalHome();
                break;
            default:
                message("Accion no disponible: " + action);
        }
    }

    private void setHomeOption(boolean enabled) {
        getPackageManager().setComponentEnabledSetting(
                new ComponentName(this, "cl.rush.launcher.obd415.HomeAlias"),
                enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
    }

    private boolean isDefaultHome() {
        try {
            if(Build.VERSION.SDK_INT>=29){
                android.app.role.RoleManager roles=getSystemService(android.app.role.RoleManager.class);
                if(roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)&&roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME))return true;
            }
        }catch(RuntimeException ignored){}
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo resolved =
                    getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return resolved != null && resolved.activityInfo != null
                    && getPackageName().equals(resolved.activityInfo.packageName);
        } catch (Exception ignored) { return false; }
    }

    private void sendHomeState() {
        boolean available = false;
        try {
            int enabled = getPackageManager().getComponentEnabledSetting(
                new ComponentName(this, "cl.rush.launcher.obd415.HomeAlias"));
            available = enabled == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } catch (Exception ignored) { }
        javascript("if(window.rushHomeState)window.rushHomeState({available:" + available
                + ",selected:" + isDefaultHome() + "});");
    }

    private void enableHomeOption() {
        try {
            setHomeOption(true);
            sendHomeState();
            if(isDefaultHome()){sendStartupSettings();message("Rush ya es la pantalla de inicio de Android.");return;}
            if(Build.VERSION.SDK_INT>=29){
                try{
                    android.app.role.RoleManager roles=getSystemService(android.app.role.RoleManager.class);
                    if(roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)){
                        startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME),RUSH_HOME_ROLE_REQUEST);return;
                    }
                }catch(RuntimeException ignored){}
            }
            // Android muestra la elección si el firmware soporta apps HOME.
            try {
                startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            } catch (Exception ignored) {
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(home);
            }
        } catch (Exception ex) {
            message("El firmware del TBox no ofrece la selección de inicio. No se modificó el sistema Toyota.");
        }
    }


    private void dispatchExternalNavigation() {
        Intent incoming = getIntent();
        if (!pageLoaded||incoming==null||(!pendingSystemHome&&!incoming.hasExtra("rush_open_apps")))return;
        boolean openApps=incoming.getBooleanExtra("rush_open_apps",false);
        pendingSystemHome=false;incoming.removeExtra("rush_open_apps");
        javascript("if(window.rushExternalNav)window.rushExternalNav("
                + (openApps ? "'apps'" : "'home'") + ");");
    }

    private void exitToOriginalHome() {
        // Deshabilitamos el alias HOME para que no se vuelva a abrir Rush al salir.
        try { setHomeOption(false); } catch (Exception ignored) { }
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        } catch (Exception ignored) { }
        finish();
    }

    @SuppressWarnings("MissingPermission")
    private boolean bluetoothAvailable() {
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {"android.permission.BLUETOOTH_CONNECT"},
                    BLUETOOTH_REQUEST_CODE);
            javascript("window.rushObdStatus('Autoriza dispositivos cercanos para OBD-II');");
            return false;
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            javascript("window.rushObdStatus('Activa Bluetooth y vincula un ELM327 desde Ajustes');");
            return false;
        }
        return true;
    }

    private SharedPreferences obdSettings() {
        return getSharedPreferences(OBD_PREFS, MODE_PRIVATE);
    }
    private static boolean validLightTarget(String target){
        return "low".equals(target)||"high".equals(target)||
            "left".equals(target)||"right".equals(target)||"hazard".equals(target);
    }
    private LightCanMonitor.Profile loadLightCanProfile(){
        return loadLightCanProfile("low");
    }
    private static final String[] LIGHT_TARGETS={"low","high","left","right","hazard"};
    private android.util.AtomicFile lightProfileFile(){
        return new android.util.AtomicFile(new java.io.File(getFilesDir(),"rush_can_profiles_v1.json"));
    }
    private LightCanMonitor.Profile parseStoredLight(JSONObject p){
        if(p==null)return null;
        String id=p.optString("id","");
        int index=p.optInt("byte",-1),mask=p.optInt("mask",0),on=p.optInt("onBit",-1);
        if(!id.matches("(?i)(?:[0-9a-f]{3}|[0-9a-f]{8})")||index<0||index>7||
           Integer.bitCount(mask)!=1||mask>128||on<0||on>1)return null;
        return new LightCanMonitor.Profile(id,index,mask,on,p.optBoolean("pulse",false));
    }
    private JSONObject readLightProfiles(){
        try{
            JSONObject root=new JSONObject(new String(lightProfileFile().readFully(),StandardCharsets.UTF_8));
            if(root.optInt("schema")!=1)return null;
            JSONObject all=root.optJSONObject("profiles");
            if(all==null)return null;
            for(String t:LIGHT_TARGETS)
                if(!all.has(t)||(!all.isNull(t)&&parseStoredLight(all.optJSONObject(t))==null))return null;
            return all;
        }catch(Exception e){return null;}
    }
    private boolean writeLightProfiles(JSONObject profiles){
        android.util.AtomicFile file=lightProfileFile();
        java.io.FileOutputStream out=null;
        try{
            JSONObject root=new JSONObject();root.put("schema",1);root.put("profiles",profiles);
            out=file.startWrite();out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();out.getFD().sync();file.finishWrite(out);out=null;
            JSONObject stored=readLightProfiles();
            if(stored==null)return false;
            for(String t:LIGHT_TARGETS)
                if(!stored.get(t).toString().equals(profiles.get(t).toString()))return false;
            return true;
        }catch(Exception e){if(out!=null)file.failWrite(out);return false;}
    }
    private LightCanMonitor.Profile loadLightCanProfile(String target){
        if(!validLightTarget(target))return null;
        JSONObject durable=readLightProfiles();
        if(durable!=null)return parseStoredLight(durable.optJSONObject(target));
        return loadLegacyLightProfile(target);
    }
    private LightCanMonitor.Profile loadLegacyLightProfile(String target){
        if(!validLightTarget(target))return null;
        SharedPreferences pref=obdSettings();
        String suffix="_"+target;
        String id=pref.getString(LIGHT_CAN_ID+suffix,
            "low".equals(target)?pref.getString(LIGHT_CAN_ID,""):"");
        int index=pref.getInt(LIGHT_CAN_BYTE+suffix,
            "low".equals(target)?pref.getInt(LIGHT_CAN_BYTE,-1):-1);
        int mask=pref.getInt(LIGHT_CAN_MASK+suffix,
            "low".equals(target)?pref.getInt(LIGHT_CAN_MASK,0):0);
        int on=pref.getInt(LIGHT_CAN_ON+suffix,
            "low".equals(target)?pref.getInt(LIGHT_CAN_ON,-1):-1);
        boolean pulse=pref.getBoolean("rush_light_can_pulse"+suffix,
            "left".equals(target)||"right".equals(target)||"hazard".equals(target));
        if(!id.matches("(?i)(?:[0-9a-f]{3}|[0-9a-f]{8})")||
           index<0||index>7||Integer.bitCount(mask)!=1||
           mask>128||on<0||on>1)return null;
        return new LightCanMonitor.Profile(id,index,mask,on,pulse);
    }
    private void sendLightCanProfile(){
        LightCanMonitor.Profile p=loadLightCanProfile();
        javascript("if(window.rushLightCanProfile)window.rushLightCanProfile("+
            (p!=null?p.json().toString():"null")+");");
        sendLightCanProfiles();
    }
    private void sendLightCanProfiles(){
        JSONObject all=new JSONObject();
        for(String signal:new String[]{"low","high","left","right","hazard"}){
            LightCanMonitor.Profile p=loadLightCanProfile(signal);
            try{all.put(signal,p==null?JSONObject.NULL:p.json());}catch(Exception ignored){}
        }
        javascript("if(window.rushLightCanProfiles)window.rushLightCanProfiles("+
            all.toString()+");");
    }
    private void saveLightCanProfile(LightCanMonitor.Profile profile){
        saveLightCanProfile("low",profile);
    }
    private void saveLightCanProfile(String target,LightCanMonitor.Profile profile){
        if(!validLightTarget(target))return;
        String suffix="_"+target;
        JSONObject all=readLightProfiles();
        if(all==null){
            all=new JSONObject();
            try{for(String t:LIGHT_TARGETS){
                LightCanMonitor.Profile old=loadLegacyLightProfile(t);
                all.put(t,old==null?JSONObject.NULL:old.json());
            }}catch(Exception e){reportLightSave(target,false,"No se pudo leer la calibración previa.");return;}
        }
        try{all.put(target,profile==null?JSONObject.NULL:profile.json());}
        catch(Exception e){reportLightSave(target,false,"Perfil no válido.");return;}
        if(!writeLightProfiles(all)){
            reportLightSave(target,false,"No se pudo confirmar el guardado permanente. No apagues el equipo; reintenta.");
            sendLightCanProfiles();return;
        }
        SharedPreferences.Editor edit=obdSettings().edit();
        if(profile==null){
            edit.remove(LIGHT_CAN_ID+suffix).remove(LIGHT_CAN_BYTE+suffix)
                .remove(LIGHT_CAN_MASK+suffix).remove(LIGHT_CAN_ON+suffix)
                .remove("rush_light_can_pulse"+suffix);
            if("low".equals(target))
                edit.remove(LIGHT_CAN_ID).remove(LIGHT_CAN_BYTE)
                    .remove(LIGHT_CAN_MASK).remove(LIGHT_CAN_ON);
        }else {
            edit.putString(LIGHT_CAN_ID+suffix,profile.id)
                .putInt(LIGHT_CAN_BYTE+suffix,profile.index)
                .putInt(LIGHT_CAN_MASK+suffix,profile.mask)
                .putInt(LIGHT_CAN_ON+suffix,profile.onBit)
                .putBoolean("rush_light_can_pulse"+suffix,profile.pulse);
        }
        boolean mirror=edit.commit();
        if(obdReader!=null)obdReader.setLightProfile(target,profile);
        sendLightCanProfiles();
        reportLightSave(target,true,profile==null?"Perfil eliminado del almacenamiento permanente":
            "Perfil guardado y verificado en almacenamiento permanente"+(mirror?"":" · copia secundaria no disponible"));
    }
    private void reportLightSave(String target,boolean ok,String msg){
        javascript("if(window.rushLightSaveResult)window.rushLightSaveResult("+
            JSONObject.quote(target)+","+ok+","+JSONObject.quote(msg)+");");
    }
    private void restoreLightProfiles(){
        if(obdReader==null)return;
        JSONObject all=readLightProfiles();
        if(all==null){
            all=new JSONObject();
            try{for(String t:LIGHT_TARGETS){
                LightCanMonitor.Profile p=loadLegacyLightProfile(t);
                all.put(t,p==null?JSONObject.NULL:p.json());
            }
            // Persist existing valid profiles before first use, never invent missing signals.
            boolean has=false;for(String t:LIGHT_TARGETS)has|=!all.isNull(t);
            if(has)writeLightProfiles(all);
            }catch(Exception ignored){}
        }
        for(String t:LIGHT_TARGETS)obdReader.setLightProfile(t,loadLightCanProfile(t));
        sendLightCanProfiles();
    }

    private void sendObdAutoState() {
        boolean enabled = obdSettings().getBoolean(OBD_AUTOMATIC, true);
        String remembered = obdSettings().getString(OBD_MAC, "");
        javascript("if(window.rushObdAutoState)window.rushObdAutoState("
                + enabled + "," + JSONObject.quote(remembered) + ");");
    }

    private void scheduleObdAuto(boolean soon) {
        mainHandler.removeCallbacks(obdAutoPoll);
        if (!obdInForeground || !obdSettings().getBoolean(OBD_AUTOMATIC, true))
            return;
        mainHandler.postDelayed(obdAutoPoll, soon ? 350L : 5000L);
    }

    /**
     * Conexión read-only SPP: recuerda MAC escogida por el usuario y verifica
     * que sigue vinculada. Si no hay preferencia, solo selecciona un ÚNICO
     * ELM327 reconocible. Nunca intenta conectar a teléfonos/audio u otros.
     */
    private void autoConnectObd() {
        if (obdReader == null || obdReader.isActive() || !obdInForeground
                || !obdSettings().getBoolean(OBD_AUTOMATIC, true)) return;
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                    != PackageManager.PERMISSION_GRANTED) {
            if (!obdPermissionRequested) {
                obdPermissionRequested = true;
                requestPermissions(new String[] {"android.permission.BLUETOOTH_CONNECT"},
                        BLUETOOTH_REQUEST_CODE);
            }
            javascript("window.rushObdStatus('Concede permiso Bluetooth para conexión automática');");
            return;
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            javascript("window.rushObdStatus('Bluetooth desactivado: activa Bluetooth Android');");
            return;
        }
        String remembered = obdSettings().getString(OBD_MAC, "");
        String selected = "";
        boolean foundRemembered = false;
        int recognized = 0;
        try {
            JSONArray bonded = obdReader.pairedDevices();
            for (int i=0; i<bonded.length(); i++) {
                JSONObject item = bonded.optJSONObject(i);
                if(item==null)continue;
                String mac = item.optString("address","");
                String label = item.optString("name","").toLowerCase(Locale.ROOT);
                if (!android.bluetooth.BluetoothAdapter.checkBluetoothAddress(mac)) continue;
                if (!remembered.isEmpty() && remembered.equalsIgnoreCase(mac)) {
                    selected = mac;
                    foundRemembered = true;
                    break;
                }
                // Adaptadores clásicos: no incluir cualquier periférico cercano.
                if(label.contains("elm327") || label.contains("obd")
                    || label.contains("vgate") || label.contains("vlink")
                    || label.contains("veepeak") || label.contains("konnwei")
                    || label.contains("icar")) {
                    selected = mac;
                    recognized++;
                }
            }
        } catch (SecurityException ignored) {
            javascript("window.rushObdStatus('No se pudieron leer dispositivos Bluetooth vinculados');");
            return;
        }
        if (selected.isEmpty() || (!remembered.isEmpty() && !foundRemembered)
                || (remembered.isEmpty() && recognized != 1)) {
            javascript("window.rushObdStatus('OBD automático: elige tu ELM327 una vez en Conexión');");
            return;
        }
        javascript("window.rushObdStatus('Conectando ELM327 automáticamente…');");
        if(remembered.isEmpty())obdSettings().edit().putString(OBD_MAC,selected).apply();
        obdReader.connect(selected);
    }

    private void showPairedObd() {
        if (!bluetoothAvailable()) return;
        try {
            javascript("window.rushObdDevices("
                    + obdReader.pairedDevices().toString() + ");");
        } catch (SecurityException ignored) {
            javascript("window.rushObdStatus('Bluetooth sin permisos');");
        }
    }

    private void openBluetoothSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (Exception ex) {
            message("Abre Bluetooth desde Ajustes Android");
        }
    }

    private void mediaKey(String command) {
        cancelPendingStartupMusic();
        int code;
        switch (command) {
            case "play": code = KeyEvent.KEYCODE_MEDIA_PLAY; break;
            case "pause": code = KeyEvent.KEYCODE_MEDIA_PAUSE; break;
            case "previous": code = KeyEvent.KEYCODE_MEDIA_PREVIOUS; break;
            case "next": code = KeyEvent.KEYCODE_MEDIA_NEXT; break;
            case "toggle":
                code = spotifyPlaying == null ? KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                        : (spotifyPlaying ? KeyEvent.KEYCODE_MEDIA_PAUSE : KeyEvent.KEYCODE_MEDIA_PLAY);
                break;
            default: return;
        }
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audio == null) {
            message("El sistema Android no permite controlar la música");
            return;
        }
        try {
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        } catch (RuntimeException ex) {
            message("Abre Spotify e inicia la reproducción desde allí");
        }
    }

    /**
     * Clima únicamente a petición del usuario. Se comparte la ubicación
     * aproximada con Open-Meteo (HTTPS), sin registrarla en el dispositivo.
     * Se reutiliza el resultado durante 15 minutos cerca de la misma posición.
     */
    private void fetchWeather(double lat, double lon) {
        if (!Double.isFinite(lat) || !Double.isFinite(lon)
                || Math.abs(lat) > 90 || Math.abs(lon) > 180) {
            javascript("window.rushWeather({ok:false,message:'Ubicación inválida'});");
            return;
        }
        if (!lastWeatherPayload.isEmpty()
                && System.currentTimeMillis() - lastWeatherRequest < 900000L
                && Math.abs(lat - lastWeatherLat) < .07
                && Math.abs(lon - lastWeatherLon) < .07) {
            javascript("window.rushWeather(" + lastWeatherPayload + ");");
            return;
        }
        weatherExecutor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String endpoint = "https://api.open-meteo.com/v1/forecast"
                        + "?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=temperature_2m_max,temperature_2m_min"
                        + "&forecast_days=1&timezone=auto";
                connection = (HttpURLConnection) new URL(endpoint).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(6500);
                connection.setReadTimeout(6500);
                connection.setUseCaches(true);
                if (connection.getResponseCode() != 200) {
                    throw new java.io.IOException("HTTP " + connection.getResponseCode());
                }
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                try (InputStream input = connection.getInputStream()) {
                    byte[] buffer = new byte[2048];
                    int count;
                    while ((count = input.read(buffer)) >= 0) {
                        output.write(buffer, 0, count);
                        if (output.size() > 65536) throw new java.io.IOException("Respuesta demasiado grande");
                    }
                }
                JSONObject data = new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
                JSONObject result = new JSONObject();
                result.put("ok", true);
                result.put("current", data.getJSONObject("current"));
                result.put("daily", data.getJSONObject("daily"));
                String payload = result.toString();
                lastWeatherPayload = payload;
                lastWeatherRequest = System.currentTimeMillis();
                lastWeatherLat = lat;
                lastWeatherLon = lon;
                javascript("window.rushWeather(" + payload + ");");
            } catch (Exception e) {
                javascript("window.rushWeather({ok:false,message:'Clima no disponible. Comprueba internet y GPS'});");
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }


    // Photon admite sugerencias mientras se escribe; Nominatim solo búsqueda
    // explícita, tal como exige la política del servidor público de Nominatim.
    // Los dos servicios pueden limitar solicitudes; no ofrecen SLA.
    private static final String RUSH_NAV_UA =
            "RushLauncher/11.3.2 (+https://github.com/jdelgado697/RushLauncher-Toyota-Rush)";
    private static boolean validCoord(double lat, double lon) {
        return Double.isFinite(lat) && Double.isFinite(lon)
                && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
    }
    private static String getNavText(String url, int maxBytes) throws Exception {
        return getNavText(url,maxBytes,8500,10000);
    }
    // Los servidores públicos de demostración pueden tener latencias distintas.
    private static String getNavText(String url,int maxBytes,int connectMs,int readMs)
            throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("GET");
            c.setRequestProperty("User-Agent", RUSH_NAV_UA);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Accept-Language", "es");
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setUseCaches(true);
            if(c.getResponseCode()!=200)
                throw new java.io.IOException("Servidor HTTP " + c.getResponseCode());
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){
                byte[] buffer=new byte[4096];int count;
                while((count=in.read(buffer))!=-1){
                    output.write(buffer,0,count);
                    if(output.size()>maxBytes)
                        throw new java.io.IOException("Respuesta de navegación demasiado grande");
                }
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }finally{if(c!=null)c.disconnect();}
    }
    private void navReply(String method, JSONObject value) {
        javascript("if(window."+method+")window."+method+"("+value.toString()+");");
    }
    private void navReplyWithRequest(String callback,JSONObject result,int requestId) {
        try{if(requestId>0)result.put("requestId",requestId);}catch(Exception ignored){}
        navReply(callback,result);
    }
    private static JSONObject navError(String message) {
        JSONObject result=new JSONObject();
        try{result.put("ok",false);result.put("message",message);}catch(Exception ignored){}
        return result;
    }
    // Photon está diseñado para autocompletado. Prioriza Chile por COUNTRYCODE
    // y luego un área local en torno al GPS del TBox. Si no encuentra nada
    // cerca, amplía una sola vez al país, sin sugerir otros países.
    private static JSONArray photonFeatures(String q, boolean local,
                                             double lat, double lon) throws Exception {
        String url = HomeSearchPolicy.photonUrl(q);
        if(local){
            // Caja aprox. 100 km a lo largo de la latitud y 100–150 km
            // de longitud; se usa solo para priorizar resultados cercanos.
            double west=Math.max(-180,lon-1.2),east=Math.min(180,lon+1.2);
            double south=Math.max(-90,lat-.85),north=Math.min(90,lat+.85);
            url += String.format(Locale.US,"&bbox=%.5f,%.5f,%.5f,%.5f",
                    west,south,east,north);
            url += String.format(Locale.US,
                    "&lat=%.6f&lon=%.6f&zoom=12&location_bias_scale=0.8",
                    lat,lon);
        } else if(validCoord(lat,lon) && !(lat==0&&lon==0)){
            url += String.format(Locale.US,
                    "&lat=%.6f&lon=%.6f&zoom=11&location_bias_scale=0.7",
                    lat,lon);
        }
        JSONObject root=new JSONObject(getNavText(url,160000,2500,4000));
        JSONArray features=root.optJSONArray("features");
        if(features==null)throw new java.io.IOException("Photon sin resultados válidos");
        return features;
    }
    private static JSONArray suggestionsFromFeatures(JSONArray features,int limit)
            throws Exception {
        JSONArray rows=new JSONArray();
        for(int i=0;i<features.length() && rows.length()<limit;i++){
            JSONObject item=features.optJSONObject(i);
            if(item==null)continue;
            JSONObject props=item.optJSONObject("properties");
            JSONObject geometry=item.optJSONObject("geometry");
            if(props==null||geometry==null)continue;
            String cc=props.optString("countrycode","").toLowerCase(Locale.ROOT);
            // Se descartan países extranjeros incluso si el proveedor
            // llegara a omitir/aplicar incorrectamente el filtro.
            if(cc.length()>0 && !"cl".equals(cc))continue;
            JSONArray coords=geometry.optJSONArray("coordinates");
            if(coords==null||coords.length()<2)continue;
            double lon=coords.optDouble(0,Double.NaN);
            double lat=coords.optDouble(1,Double.NaN);
            if(!OfflinePlaceRank.chile(lat,lon))continue;
            String name=props.optString("name","").trim();
            if(name.length()==0)name=props.optString("street","").trim();
            if(name.length()==0)name=props.optString("city","").trim();
            if(name.length()==0)continue;
            StringBuilder address=new StringBuilder();
            for(String key:new String[]{"housenumber","street","district","city","county","state"}){
                String piece=props.optString(key,"").trim();
                if(piece.length()==0||piece.equalsIgnoreCase(name))continue;
                if(address.length()+piece.length()>110)continue;
                if(address.length()>0)address.append(", ");
                address.append(piece);
            }
            JSONObject row=new JSONObject();
            row.put("lat",lat);row.put("lon",lon);
            String number=props.optString("housenumber","").trim();
            String street=props.optString("street","").trim();
            if(!number.isEmpty()&&!street.isEmpty()&&(name.equals(street)||name.equals(number)))name=street+" "+number;
            row.put("name",name);row.put("detail",address.length()>0?address.toString()+", Chile":"Chile");
            row.put("houseNumber",number);row.put("street",street);
            row.put("locality",props.optString("city","")+" "+props.optString("district","")+" "+props.optString("county","")+" "+props.optString("state",""));
            row.put("source","Photon / OSM");row.put("precision",number.isEmpty()?"place":"address");
            rows.put(row);
        }
        return rows;
    }
    // Como los servidores públicos pueden ser lentos, se muestran
    // inmediatamente los destinos recientes y un indicador de búsqueda.
    // Se limita el envío en segundo plano a 1 búsqueda cada 1.2 segundos.
    private void suggestNavigationDestination(String query, double biasLat,
                                              double biasLon, int requestId) {
        if(query==null||query.trim().length()<3||query.length()>100||requestId<=0)return;
        latestSuggestionRequest=requestId;
        final String q=query.trim();
        final boolean near=validCoord(biasLat,biasLon)&&!(biasLat==0&&biasLon==0)
                && biasLat >= -56.5 && biasLat <= -17 && biasLon >= -76 && biasLon <= -66;
        suggestionsExecutor.execute(()->{
            if(requestId!=latestSuggestionRequest)return;
            try{
                long delay=1200L-(android.os.SystemClock.elapsedRealtime()-lastSuggestionFetchAt);
                if(delay>0)Thread.sleep(delay);
                if(requestId!=latestSuggestionRequest)return;
                lastSuggestionFetchAt=android.os.SystemClock.elapsedRealtime();
                JSONArray nearby=photonFeatures(q,near,biasLat,biasLon);
                JSONArray rows=suggestionsFromFeatures(nearby,5);
                if(rows.length()==0 && near && requestId==latestSuggestionRequest) {
                    // Búsquedas de ciudades de otra región siguen funcionando.
                    rows=suggestionsFromFeatures(
                            photonFeatures(q,false,biasLat,biasLon),5);
                }
                if(requestId!=latestSuggestionRequest)return;
                JSONObject answer=new JSONObject();
                answer.put("ok",true);answer.put("requestId",requestId);
                answer.put("query",q);answer.put("items",rows);
                navReply("rushNavSuggest",answer);
            }catch(InterruptedException error){
                Thread.currentThread().interrupt();
            }catch(Exception error){
                if(requestId!=latestSuggestionRequest)return;
                JSONObject failure=navError(
                        "La búsqueda de Chile no respondió. Intenta Buscar.");
                try{failure.put("requestId",requestId);failure.put("query",q);}
                catch(Exception ignored){}
                navReply("rushNavSuggest",failure);
            }
        });
    }
    private boolean navInternet(){
        try{ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            NetworkCapabilities caps=cm==null||cm.getActiveNetwork()==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());
            return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        }catch(Exception e){return false;}
    }
    private void offlinePlaceReply(String callback,String q,double lat,double lon,int requestId){
        JSONObject result=new JSONObject();
        try{JSONArray items=offlineChile==null?new JSONArray():offlineChile.searchPlaces(q,lat,lon);
            if(offlineDestinations!=null)items=mergeSearchRows(offlineDestinations.search(q,lat,lon,()->!activityClosing),items,q);
            boolean ready=(offlineChile!=null&&offlineChile.ready())||(offlineDestinations!=null&&offlineDestinations.ready());
            result.put("ok",ready);result.put("offline",true);result.put("query",q);result.put("items",items);
            result.put("message",!ready?"Base de Chile todavía no disponible; comprueba espacio y estado del mapa.":items.length()==0?"Sin coincidencias en poblaciones offline; direcciones requieren internet.":"Poblaciones del mapa local; no son direcciones exactas.");
        }catch(Exception ignored){}
        navReplyWithRequest(callback,result,requestId);
    }
    // Unified embedded-map search. Public Nominatim only on explicit search,
    // never for typeahead. TomTom results are not added to the query cache.
    private static JSONArray tomtomPlaceSearch(String q,double lat,double lon,String key,boolean predictive) throws Exception{
        String url="https://api.tomtom.com/search/2/search/"+URLEncoder.encode(q,"UTF-8").replace("+","%20")+".json?key="+URLEncoder.encode(key,"UTF-8")
            +"&countrySet=CL&limit=10&language=es-ES&typeahead="+predictive;
        if(OfflinePlaceRank.chile(lat,lon))url+=String.format(Locale.US,"&lat=%.6f&lon=%.6f",lat,lon);
        JSONArray hits=new JSONObject(getNavText(url,180000,2500,4000)).optJSONArray("results"),out=new JSONArray();
        if(hits==null)throw new java.io.IOException("TomTom sin resultados válidos");
        for(int i=0;i<hits.length()&&i<10;i++){
            JSONObject h=hits.optJSONObject(i);if(h==null)continue;
            JSONObject a=h.optJSONObject("address"),pos=h.optJSONObject("position"),poi=h.optJSONObject("poi");
            if(a==null||pos==null||!"CL".equalsIgnoreCase(a.optString("countryCode")))continue;
            double y=pos.optDouble("lat",Double.NaN),x=pos.optDouble("lon",Double.NaN);
            if(!validCoord(y,x))continue;
            String type=h.optString("type"),street=a.optString("streetName",""),number=a.optString("streetNumber",""),address=a.optString("freeformAddress","");
            String name=poi==null?address:poi.optString("name",address);
            if(name.trim().isEmpty())name=street;
            if(name.trim().isEmpty())continue;
            JSONObject row=new JSONObject();row.put("lat",y);row.put("lon",x);row.put("name",name);row.put("detail",address.isEmpty()?a.optString("municipality","Chile"):address);
            row.put("houseNumber",number);row.put("street",street);row.put("source","TomTom");
            row.put("locality",a.optString("municipality","")+" "+a.optString("municipalitySubdivision","")+" "+a.optString("localName","")+" "+a.optString("countrySecondarySubdivision","")+" "+a.optString("countrySubdivision",""));
            row.put("precision",SearchAddressPolicy.precision(type,number));
            out.put(row);
        }
        return out;
    }
    private static JSONArray explicitOsmSearch(String q,double lat,double lon) throws Exception{
        String url="https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&addressdetails=1&countrycodes=cl&q="+URLEncoder.encode(q,"UTF-8");
        if(OfflinePlaceRank.chile(lat,lon))url+=String.format(Locale.US,"&viewbox=%.5f,%.5f,%.5f,%.5f",lon-.75,lat+.6,lon+.75,lat-.6);
        JSONArray hits=new JSONArray(getNavText(url,180000,2500,4000)),out=new JSONArray();
        for(int i=0;i<hits.length()&&i<8;i++){
            JSONObject h=hits.optJSONObject(i);if(h==null)continue;
            JSONObject a=h.optJSONObject("address");if(a==null||!"cl".equalsIgnoreCase(a.optString("country_code")))continue;
            double y=h.optDouble("lat",Double.NaN),x=h.optDouble("lon",Double.NaN);if(!validCoord(y,x))continue;
            String number=a.optString("house_number",""),street=a.optString("road",a.optString("pedestrian","")),address=h.optString("display_name","");
            String name=h.optString("name","");if(name.isEmpty())name=!street.isEmpty()?street+(number.isEmpty()?"":" "+number):address;
            if(name.isEmpty())continue;
            JSONObject row=new JSONObject();row.put("lat",y);row.put("lon",x);row.put("name",name);row.put("detail",address);
            row.put("houseNumber",number);row.put("street",street);row.put("source","Nominatim / OSM");
            row.put("locality",a.optString("city","")+" "+a.optString("town","")+" "+a.optString("village","")+" "+a.optString("municipality","")+" "+a.optString("county","")+" "+a.optString("state",""));row.put("precision",number.isEmpty()?"place":"address");out.put(row);
        }
        return out;
    }
    private static int searchRank(JSONObject r,String q){
        return SearchAddressPolicy.rank(q,r.optString("name"),r.optString("detail"),r.optString("street"),r.optString("locality"),r.optString("houseNumber"),r.optString("precision"));
    }
    private static boolean usefulSearch(JSONArray rows,String q){
        if(rows==null)return false;
        for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null&&searchRank(r,q)==0)return true;}
        return false;
    }
    private static JSONArray mergeSearchRows(JSONArray a,JSONArray b,String q){
        java.util.ArrayList<JSONObject> list=new java.util.ArrayList<>();
        for(JSONArray rows:new JSONArray[]{a,b})if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null)list.add(r);}
        list.sort((x,y)->Integer.compare(searchRank(x,q),searchRank(y,q)));
        JSONArray out=new JSONArray();
        for(JSONObject r:list){if(out.length()>=15)break;out.put(r);}
        return out;
    }
    private volatile long lastFullHomeSearch=0;
    private void homeSearchReply(String callback,String q,int requestId,JSONArray items,boolean offline,boolean partial,String message){
        if(!homeSearchCurrent(requestId))return;
        try{
            JSONObject answer=new JSONObject();answer.put("query",q);answer.put("ok",items.length()>0);
            answer.put("items",items);answer.put("offline",offline);answer.put("partial",partial);answer.put("message",message);
            synchronized(homeSearchDeliveryLock){if(!homeSearchCurrent(requestId))return;answer.put("requestId",requestId);answer.put("revision",++homeSearchRevision);homeSearchDelivery=answer.toString();}
            navReplyWithRequest(callback,answer,requestId);
        }catch(Exception e){navReplyWithRequest(callback,navError("No se pudo preparar la respuesta de búsqueda."),requestId);}
    }
    // Publish each independent lane as soon as it completes. Both results are
    // cumulative; network failures cannot block local search or erase it.
    private final class HomeLookup {
        final String query,callback;final int id;
        JSONArray local=new JSONArray(),online=new JSONArray();
        boolean localDone,onlineDone,responded;String issue="";
        HomeLookup(String q,String cb,int i){query=q;callback=cb;id=i;}
        synchronized void localResult(JSONArray rows,boolean done){local=rows;localDone=done;publish();}
        synchronized void onlineResult(JSONArray rows,boolean done,boolean answered,String failure){online=rows;onlineDone=done;responded=answered;issue=failure;publish();}
        private void publish(){
            if(!homeSearchCurrent(id))return;
            boolean partial=!(localDone&&onlineDone);
            JSONArray all=mergeSearchRows(online,local,query);
            boolean offline=online.length()==0&&local.length()>0;
            String message;
            if(partial)message=localDone?"Buscando con proveedores online…":"Buscando en el índice de Chile…";
            else if(all.length()>0)message=offline?"Resultados del mapa offline · verifica los puntos aproximados":"Selecciona un destino";
            else if(responded)message="Sin coincidencias. Prueba la calle, comercio o comuna completos.";
            else message="Servicios sin respuesta ("+(issue.isEmpty()?"conexión":issue)+"). "+(offlineDestinations!=null&&offlineDestinations.ready()?"Sin coincidencias en el índice offline.":"Índice offline no disponible: comprueba almacenamiento y vuelve a intentar.");
            homeSearchReply(callback,query,id,all,offline,partial,message);
        }
    }
    private static String searchIssue(Exception e){
        if(e instanceof javax.net.ssl.SSLException)return "TLS / fecha del equipo";
        if(e instanceof java.net.UnknownHostException)return "DNS / internet";
        if(e instanceof java.net.SocketTimeoutException)return "tiempo de espera";
        if(e instanceof java.net.ConnectException)return "conexión";
        String m=e.getMessage();
        if(m!=null&&m.matches("Servidor HTTP [0-9]{3}"))return m;
        return "servicio no disponible";
    }
    private void searchHomePro(String query,double lat,double lon,String key,int requestId,boolean predictive){
        final String q=query==null?"":query.trim(),callback=predictive?"rushHomeSuggest":"rushHomeSearch",safeKey=key!=null&&key.matches("[A-Za-z0-9_-]{12,128}")?key:"";
        if(requestId<=0||activityClosing)return;
        synchronized(homeSearchDeliveryLock){latestHomeSuggestionRequest=requestId;homeSearchRevision=0;homeSearchDelivery="";}
        if(!HomeSearchPolicy.valid(q)){homeSearchReply(callback,q,requestId,new JSONArray(),false,false,"Escribe entre 3 y 100 caracteres.");return;}
        HomeLookup lookup=new HomeLookup(q,callback,requestId);
        homeLocalSearchExecutor.execute(()->{
            if(!homeSearchCurrent(requestId))return;
            JSONArray local=new JSONArray();
            try{
                if(offlineDestinations!=null){
                    local=offlineDestinations.search(q,lat,lon,()->homeSearchCurrent(requestId));
                    if(local.length()>0)lookup.localResult(local,false);
                }
                if(homeSearchCurrent(requestId)&&offlineChile!=null)
                    local=mergeSearchRows(local,offlineChile.searchPlaces(q,lat,lon,()->homeSearchCurrent(requestId)),q);
            }catch(Exception ignored){}
            lookup.localResult(local,true);
        });
        homeSearchExecutor.execute(()->{
            if(!homeSearchCurrent(requestId))return;
            JSONArray online=new JSONArray();boolean responded=false;String issue="";
            try{
                // Do not infer HTTPS reachability from Android network capabilities.
                // USB/hotspot/Carlinkit networks can report misleading status.
                if(!reserveHomeSearch(requestId))return;
                if(!safeKey.isEmpty()){
                    try{online=tomtomPlaceSearch(q,lat,lon,safeKey,predictive);responded=true;}catch(Exception e){issue=searchIssue(e);}
                    if(online.length()>0)lookup.onlineResult(online,false,responded,issue);
                }
                if(!homeSearchCurrent(requestId))return;
                if(!usefulSearch(online,q)){
                    try{online=mergeSearchRows(online,suggestionsFromFeatures(photonFeatures(q,false,lat,lon),10),q);responded=true;}
                    catch(Exception e){issue=searchIssue(e);}
                    if(online.length()>0)lookup.onlineResult(online,false,responded,issue);
                }
                if(!homeSearchCurrent(requestId))return;
                // Public Nominatim exclusively for user-submitted searches.
                if(!predictive&&!usefulSearch(online,q)){
                    boolean permitted;
                    synchronized(homeSearchRateLock){long now=android.os.SystemClock.elapsedRealtime();permitted=lastFullHomeSearch==0||now-lastFullHomeSearch>=1500;if(permitted)lastFullHomeSearch=now;}
                    if(permitted&&homeSearchCurrent(requestId)){
                        try{online=mergeSearchRows(online,explicitOsmSearch(q,lat,lon),q);responded=true;}
                        catch(Exception e){issue=searchIssue(e);}
                    }
                }
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception e){issue=searchIssue(e);}
            finally{lookup.onlineResult(online,true,responded,issue);}
        });
    }
    private void suggestHomeNavigationDestination(String query,double lat,double lon,int requestId){
        searchHomePro(query,lat,lon,"",requestId,true);
    }
    private void searchNavigationDestination(String query) {
        searchNavigationDestination(query,0,0);
    }
    private void searchNavigationDestination(String query,double focusLat,double focusLon) {
        searchNavigationDestination(query,focusLat,focusLon,"rushNavSearch",0);
    }
    private void searchNavigationDestination(String query,double focusLat,double focusLon,
                                              String callback,int requestId) {
        if(query==null || query.trim().length()<3 || query.length()>140){
            navReplyWithRequest(callback,navError("Escribe una dirección o lugar."),requestId);
            return;
        }
        long now=System.currentTimeMillis();
        if(now-lastSearchRequest<1800L){
            navReplyWithRequest(callback,navError("Espera un momento antes de buscar de nuevo."),requestId);
            return;
        }
        lastSearchRequest=now;
        final String q=query.trim();
        final boolean near=validCoord(focusLat,focusLon)
                && focusLat>=-56.5 && focusLat<=-17
                && focusLon>=-76 && focusLon<=-66;
        navigationExecutor.execute(()->{
            
            try{
                String url="https://nominatim.openstreetmap.org/search"
                        +"?format=jsonv2&limit=6&addressdetails=0&countrycodes=cl&q="
                        +URLEncoder.encode(q,"UTF-8");
                if(near)url+=String.format(Locale.US,
                        "&viewbox=%.5f,%.5f,%.5f,%.5f",
                        focusLon-.75,focusLat+.6,focusLon+.75,focusLat-.6);
                JSONArray response=new JSONArray(getNavText(url,160000));
                JSONArray items=new JSONArray();
                for(int i=0;i<Math.min(6,response.length());i++){
                    JSONObject hit=response.getJSONObject(i);
                    double lat=Double.parseDouble(hit.getString("lat"));
                    double lon=Double.parseDouble(hit.getString("lon"));
                    if(!validCoord(lat,lon))continue;
                    JSONObject row=new JSONObject();
                    row.put("lat",lat);row.put("lon",lon);
                    row.put("name",hit.optString("display_name","Destino"));
                    items.put(row);
                }
                if(items.length()==0){offlinePlaceReply(callback,q,focusLat,focusLon,requestId);return;}
                JSONObject result=new JSONObject();
                result.put("ok",true);result.put("items",items);
                navReplyWithRequest(callback,result,requestId);
            }catch(Exception ignored){
                offlinePlaceReply(callback,q,focusLat,focusLon,requestId);
            }
        });
    }
    // Los servidores de OSRM y Valhalla son demostrativos, sin SLA.
    // Ambas APIs devuelven JSON OSRM, Valhalla con format=osrm.
    // Servidor FOSSGIS público para uso ligero a petición del usuario.
    private static JSONObject retrieveFossgisRoute(double aLat,double aLon,double bLat,
                                                    double bLon,int heading) throws Exception {
        String coords=String.format(Locale.US,"%.6f,%.6f;%.6f,%.6f",
                aLon,aLat,bLon,bLat);
        String url="https://routing.openstreetmap.de/routed-car/route/v1/driving/"
                +coords+"?overview=full&geometries=geojson&steps=true"+(heading>=0?"&bearings="+heading+",60;":"");
        return new JSONObject(getNavText(url,900000,4800,7000));
    }
    private static JSONObject retrieveOsrmRoute(double aLat,double aLon,double bLat,
                                                 double bLon,int heading) throws Exception {
        String coords=String.format(Locale.US,"%.6f,%.6f;%.6f,%.6f",
                aLon,aLat,bLon,bLat);
        String url="https://router.project-osrm.org/route/v1/driving/"
                +coords+"?overview=full&geometries=geojson&steps=true"+(heading>=0?"&bearings="+heading+",60;":"");
        return new JSONObject(getNavText(url,900000,4500,7000));
    }
    private static JSONObject retrieveValhallaRoute(double aLat,double aLon,double bLat,
                                                    double bLon,int heading) throws Exception {
        JSONArray locations=new JSONArray();
        JSONObject start=new JSONObject();start.put("lat",aLat);start.put("lon",aLon);
        if(heading>=0){start.put("heading",heading);start.put("heading_tolerance",60);}
        JSONObject dest=new JSONObject();dest.put("lat",bLat);dest.put("lon",bLon);
        locations.put(start);locations.put(dest);
        JSONObject request=new JSONObject();
        request.put("locations",locations);
        request.put("costing","auto");
        request.put("format","osrm");
        request.put("shape_format","geojson");
        request.put("directions_type","instructions");
        request.put("language","es-ES");
        request.put("units","kilometers");
        String url="https://valhalla1.openstreetmap.de/route?json="
                +URLEncoder.encode(request.toString(),"UTF-8");
        return new JSONObject(getNavText(url,700000,6500,10000));
    }

    /**
     * Rush 4.20.11: TomTom Routing V1 ofrece rutas alternativas,
     * indicaciones localizadas y ETA que incluye tráfico. No son datos de
     * Waze ni reportes comunitarios de usuarios Waze.
     * La clave viaja solo por HTTPS, nunca se escribe en logs o en un APK.
     */
    private static JSONObject retrieveTomTomTrafficRoute(double aLat,double aLon,
            double bLat,double bLon,String apiKey,boolean avoidTolls,
            boolean avoidMotorways,boolean avoidUnpaved,int heading) throws Exception {
        if(apiKey==null||!apiKey.matches("[A-Za-z0-9_-]{12,128}"))
            throw new IllegalArgumentException("Clave TomTom no configurada");
        String pts=String.format(Locale.US,"%.6f,%.6f:%.6f,%.6f",
                aLat,aLon,bLat,bLon);
        StringBuilder url=new StringBuilder("https://api.tomtom.com/routing/1/calculateRoute/")
            .append(pts).append("/json?key=").append(
                URLEncoder.encode(apiKey,"UTF-8"))
            .append("&traffic=true&travelMode=car&routeType=fastest")
            .append("&maxAlternatives=2&alternativeType=anyRoute")
            .append("&routeRepresentation=polyline")
            .append("&computeTravelTimeFor=all")
            .append("&instructionsType=text&language=es-ES")
            .append("&sectionType=traffic&sectionType=tollRoad&sectionType=speedLimit");
        if(heading>=0&&heading<360)url.append("&vehicleHeading=").append(heading);
        if(avoidTolls)url.append("&avoid=tollRoads");
        if(avoidMotorways)url.append("&avoid=motorways");
        if(avoidUnpaved)url.append("&avoid=unpavedRoads");
        return new JSONObject(getNavText(url.toString(),2400000,6500,12000));
    }

    private static JSONObject normalizeTomTomRouteItem(JSONObject tt,int number)
            throws Exception {
        JSONObject summary=tt.optJSONObject("summary");
        if(summary==null)throw new java.io.IOException("TomTom sin resumen de ruta");
        double meters=summary.optDouble("lengthInMeters",0);
        double seconds=summary.optDouble("travelTimeInSeconds",0);
        if(!Double.isFinite(meters)||!Double.isFinite(seconds)||
                meters<=0||seconds<=0)
            throw new java.io.IOException("TomTom distancia o ETA no válida");

        JSONArray all=new JSONArray(),legs=tt.optJSONArray("legs");
        if(legs==null||legs.length()==0)
            throw new java.io.IOException("TomTom sin geometría vial");
        // Polilínea real de los tramos; conservar extremos y usar un máximo
        // ~1400 puntos por ruta para el WebView del TBox 4 GB.
        int total=0;
        for(int k=0;k<legs.length();k++){
            JSONArray p=legs.optJSONObject(k).optJSONArray("points");
            if(p!=null)total+=p.length();
        }
        int stride=Math.max(1,(int)Math.ceil(total/1400.0));
        int index=0;
        JSONArray lastPoint=null;
        for(int k=0;k<legs.length();k++){
            JSONArray p=legs.optJSONObject(k).optJSONArray("points");
            if(p==null)continue;
            for(int i=0;i<p.length();i++){
                JSONObject point=p.optJSONObject(i);
                if(point==null)continue;
                double lat=point.optDouble("latitude",Double.NaN);
                double lon=point.optDouble("longitude",Double.NaN);
                if(!validCoord(lat,lon))continue;
                JSONArray pair=new JSONArray();pair.put(lon);pair.put(lat);
                if(index%stride==0)all.put(pair);
                index++;lastPoint=pair;
            }
        }
        if(lastPoint!=null)all.put(lastPoint);
        if(all.length()<2)
            throw new java.io.IOException("TomTom devolvió geometría insuficiente");

        JSONObject normalized=new JSONObject();
        normalized.put("ok",true);normalized.put("provider","TomTom Traffic");
        normalized.put("meters",meters);normalized.put("seconds",seconds);
        normalized.put("geometry",all);
        normalized.put("traffic",true);
        normalized.put("trafficDelaySeconds",
            Math.max(0,summary.optInt("trafficDelayInSeconds",0)));
        normalized.put("arrivalTime",summary.optString("arrivalTime",""));
        normalized.put("noTrafficSeconds",
            summary.optDouble("noTrafficTravelTimeInSeconds",seconds));
        normalized.put("routeIndex",number);
        // Section indices refer to original route points; never apply them to a decimated geometry.
        JSONArray limits=new JSONArray(),sections=tt.optJSONArray("sections");
        if(legs.length()==1&&stride==1&&index==total&&sections!=null){
            for(int j=0;j<sections.length()&&limits.length()<2000;j++){
                JSONObject s=sections.optJSONObject(j);if(s==null||!"SPEED_LIMIT".equals(s.optString("sectionType")))continue;
                int a=s.optInt("startPointIndex",-1),b=s.optInt("endPointIndex",-1),v=s.optInt("maxSpeedLimitInKmh",-1);
                if(a>=0&&b>a&&b<total&&v>=5&&v<=160)limits.put(new JSONObject().put("start",a).put("end",b).put("kmh",v));
            }
        }
        normalized.put("speedLimits",limits);
        JSONArray trafficSections=new JSONArray();
        // Keep indices only when the geometry is unchanged; never project decimated indices.
        if(legs.length()==1&&stride==1&&index==total&&sections!=null){
            for(int j=0;j<sections.length()&&trafficSections.length()<500;j++){
                JSONObject s=sections.optJSONObject(j);if(s==null||!"TRAFFIC".equals(s.optString("sectionType")))continue;
                int a=s.optInt("startPointIndex",-1),b=s.optInt("endPointIndex",-1);String category=s.optString("simpleCategory","");
                if(a<0||b<=a||b>=total||!category.matches("JAM|ROAD_WORK|ROAD_CLOSURE|OTHER"))continue;
                JSONObject item=new JSONObject().put("start",a).put("end",b).put("category",category);
                Object delay=s.opt("delayInSeconds");if(delay instanceof Number){double v=((Number)delay).doubleValue();if(Double.isFinite(v)&&v>=0&&v<=86400)item.put("delay",v);}
                trafficSections.put(item);
            }
        }
        normalized.put("trafficSections",trafficSections);

        JSONArray steps=new JSONArray();
        JSONObject guidance=tt.optJSONObject("guidance");
        JSONArray instructions=guidance!=null?guidance.optJSONArray("instructions"):null;
        if(instructions!=null)for(int i=0;i<instructions.length()&&steps.length()<140;i++){
            JSONObject instr=instructions.optJSONObject(i);
            if(instr==null)continue;
            JSONObject point=instr.optJSONObject("point");
            if(point==null)continue;
            double lat=point.optDouble("latitude",Double.NaN);
            double lon=point.optDouble("longitude",Double.NaN);
            if(!validCoord(lat,lon))continue;
            String maneuver=instr.optString("maneuver","").toUpperCase(Locale.US);
            JSONObject step=new JSONObject();
            step.put("lat",lat);step.put("lon",lon);
            String type=maneuver.contains("ROUNDABOUT")?"roundabout":
                maneuver.contains("ARRIVE")?"arrive":
                maneuver.contains("DEPART")?"depart":
                maneuver.contains("U_TURN")||maneuver.contains("UTURN")?"uturn":
                maneuver.equals("TAKE_EXIT")||maneuver.startsWith("MOTORWAY_EXIT_")?"off ramp":
                maneuver.startsWith("ENTER_")||maneuver.equals("ENTRANCE_RAMP")?"on ramp":
                maneuver.startsWith("KEEP_")||maneuver.startsWith("BEAR_")?"fork":maneuver.equals("STRAIGHT")||maneuver.equals("FOLLOW")?"continue":"turn";
            String modifier=maneuver.contains("LEFT")?"left":
                maneuver.contains("RIGHT")?"right":"straight";
            if(type.equals("fork")&&!modifier.equals("straight"))modifier="slight "+modifier;
            step.put("type",type);step.put("modifier",modifier);
            if(type.equals("roundabout")){int exit=instr.optInt("roundaboutExitNumber",0);if(exit>=1&&exit<=20)step.put("exit",exit);}
            if(type.equals("off ramp")){String exit=instr.optString("exitNumber","").trim();if(exit.matches("[0-9A-Za-z, -]{1,24}"))step.put("highwayExit",exit);}
            step.put("road",instr.optString("street",""));
            step.put("text",instr.optString("message",""));
            step.put("meters",instr.optDouble("routeOffsetInMeters",0));
            double offset=instr.optDouble("routeOffsetInMeters",Double.NaN),elapsed=instr.optDouble("travelTimeInSeconds",Double.NaN);
            if(Double.isFinite(offset)&&offset>=0)step.put("routeOffsetMeters",offset);
            if(Double.isFinite(elapsed)&&elapsed>=0)step.put("elapsedSeconds",elapsed);
            steps.put(step);
        }
        normalized.put("steps",steps);
        return normalized;
    }

    private static JSONObject normalizedTomTomRoutes(JSONObject response) throws Exception {
        JSONArray routes=response.optJSONArray("routes");
        if(routes==null||routes.length()==0)
            throw new java.io.IOException("TomTom no encontró rutas");
        JSONArray found=new JSONArray();
        for(int i=0;i<routes.length()&&found.length()<3;i++){
            try{found.put(normalizeTomTomRouteItem(routes.getJSONObject(i),i));}
            catch(Exception ignored){if(i==0)throw ignored;}
        }
        if(found.length()==0)throw new java.io.IOException("TomTom sin ruta legible");
        JSONObject primary=found.getJSONObject(0);
        JSONArray alternatives=new JSONArray();
        for(int i=1;i<found.length();i++)alternatives.put(found.getJSONObject(i));
        primary.put("alternatives",alternatives);
        primary.put("optionsCount",found.length());
        return primary;
    }

    private static JSONObject normalizedRoute(JSONObject root,String provider) throws Exception {
        String code=root.optString("code","Ok");
        if(!"Ok".equalsIgnoreCase(code)) {
            throw new java.io.IOException("SIN_RUTA:"+code);
        }
        JSONArray routes=root.optJSONArray("routes");
        if(routes==null||routes.length()==0)throw new java.io.IOException("SIN_RUTA:Sin opciones");
        JSONObject route=routes.getJSONObject(0);
        JSONObject geometry=route.optJSONObject("geometry");
        if(geometry==null)throw new java.io.IOException("FORMATO_RUTA:Sin geometría GeoJSON");
        JSONArray raw=geometry.optJSONArray("coordinates");
        if(raw==null||raw.length()<2)
            throw new java.io.IOException("FORMATO_RUTA:Geometría insuficiente");
        double meters=route.optDouble("distance",0),seconds=route.optDouble("duration",0);
        if(!Double.isFinite(meters)||!Double.isFinite(seconds)||meters<=0||seconds<=0)
            throw new java.io.IOException("FORMATO_RUTA:Distancia o tiempo inválido");
        JSONArray coordsSafe=new JSONArray();
        int jump=Math.max(1,(int)Math.ceil(raw.length()/1600.0));
        for(int i=0;i<raw.length();i+=jump){
            JSONArray pt=raw.optJSONArray(i);
            if(pt!=null&&pt.length()>=2&&validCoord(pt.optDouble(1,Double.NaN),
                    pt.optDouble(0,Double.NaN)))coordsSafe.put(pt);
        }
        if((raw.length()-1)%jump!=0) {
            JSONArray last=raw.optJSONArray(raw.length()-1);
            if(last!=null&&last.length()>=2)coordsSafe.put(last);
        }
        JSONObject result=new JSONObject();
        result.put("ok",true);result.put("provider",provider);
        result.put("meters",meters);result.put("seconds",seconds);
        result.put("geometry",coordsSafe);
        JSONArray out=new JSONArray();
        JSONArray legs=route.optJSONArray("legs");
        if(legs!=null)for(int j=0;j<legs.length();j++){
            JSONArray steps=legs.getJSONObject(j).optJSONArray("steps");
            if(steps==null)continue;
            for(int k=0;k<steps.length()&&out.length()<140;k++){
                JSONObject step=steps.getJSONObject(k),turn=step.optJSONObject("maneuver");
                if(turn==null)continue;
                JSONArray at=turn.optJSONArray("location");
                if(at==null||at.length()<2)continue;
                JSONObject item=new JSONObject();
                item.put("lat",at.optDouble(1));item.put("lon",at.optDouble(0));
                item.put("type",turn.optString("type","turn"));
                item.put("modifier",turn.optString("modifier","straight"));
                item.put("road",step.optString("name",""));
                item.put("meters",step.optDouble("distance",0));
                int exit=turn.optInt("exit",0);if(exit>=1&&exit<=20)item.put("exit",exit);
                // OSRM first intersection is the maneuver itself; never use lanes from a later intersection.
                JSONArray intersections=step.optJSONArray("intersections");JSONObject first=intersections==null?null:intersections.optJSONObject(0);
                JSONArray lanes=first==null?null:first.optJSONArray("lanes");
                if(lanes!=null&&lanes.length()>0&&lanes.length()<=10){JSONArray safe=new JSONArray();boolean good=true;
                    for(int li=0;li<lanes.length();li++){JSONObject lane=lanes.optJSONObject(li);JSONArray dirs=lane==null?null:lane.optJSONArray("indications");
                        if(lane==null||!(lane.opt("valid") instanceof Boolean)||dirs==null||dirs.length()<1||dirs.length()>5){good=false;break;}
                        JSONArray clean=new JSONArray();for(int di=0;di<dirs.length();di++){String direction=dirs.optString(di,"");if(!direction.matches("left|right|straight|slight left|slight right|sharp left|sharp right|uturn")){good=false;break;}clean.put(direction);}
                        if(!good)break;safe.put(new JSONObject().put("valid",lane.optBoolean("valid")).put("indications",clean));}
                    if(good)item.put("lanes",safe);
                }
                double duration=step.optDouble("duration",Double.NaN);
                if(Double.isFinite(duration)&&duration>=0)item.put("durationSeconds",duration);
                out.put(item);
            }
        }
        result.put("steps",out);
        return result;
    }
    private static String navigationFailure(Exception e) {
        Throwable cause=e;
        boolean ssl=false;
        String diagnostic="";
        while(cause!=null){
            if(cause instanceof java.security.cert.CertificateExpiredException)
                return "certificado caducado o reloj Android incorrecto";
            if(cause instanceof java.security.cert.CertificateNotYetValidException)
                return "certificado aún no válido; revisa fecha y hora de Android";
            if(cause instanceof java.security.cert.CertPathValidatorException)
                return "cadena de confianza de certificado no válida ("+
                        briefCause(cause)+")";
            if(cause instanceof javax.net.ssl.SSLPeerUnverifiedException)
                return "certificado del servidor no verificable ("+briefCause(cause)+")";
            if(cause instanceof javax.net.ssl.SSLHandshakeException ||
               cause instanceof javax.net.ssl.SSLProtocolException ||
               cause instanceof javax.net.ssl.SSLException){
                ssl=true; diagnostic=briefCause(cause);
            }
            if(cause instanceof java.net.SocketTimeoutException)
                return "tiempo de espera agotado";
            if(cause instanceof java.net.UnknownHostException)
                return "falló DNS o no se encontró el servidor";
            if(cause instanceof java.net.ConnectException)
                return "conexión rechazada";
            cause=cause.getCause();
        }
        if(ssl)return "HTTPS/TLS: "+diagnostic;
        String msg=e.getMessage();
        if(msg!=null){
            if(msg.startsWith("SIN_RUTA:"))return "sin ruta vial entre los puntos";
            if(msg.startsWith("FORMATO_RUTA:"))return "respuesta de ruta no válida";
            if(msg.startsWith("Servidor HTTP ")){
                String status=msg.substring("Servidor HTTP ".length()).trim();
                return "servidor HTTP "+status.replaceAll("[^0-9]","");
            }
        }
        return "no se recibió respuesta utilizable ("+e.getClass().getSimpleName()+")";
    }
    private static String briefCause(Throwable cause) {
        if(cause==null)return "desconocido";
        String m=cause.getMessage();
        if(m==null||m.trim().isEmpty())return cause.getClass().getSimpleName();
        m=m.replaceAll("[\\r\\n\\t]"," ").trim();
        return m.length()>120?m.substring(0,120):m;
    }
    /**
     * Actualiza el proveedor TLS con Google Play Services (si está presente).
     * Corre únicamente sobre el hilo del executor de navegación.
     * No elimina verificación de certificados ni instala CA personalizada.
     */
    private void ensureModernTlsProvider() {
        if(tlsProviderChecked)return;
        tlsProviderChecked=true;
        try{
            ProviderInstaller.installIfNeeded(getApplicationContext());
            tlsProviderStatus="Proveedor TLS de Google verificado";
        }catch(com.google.android.gms.common.GooglePlayServicesRepairableException repairable){
            tlsProviderStatus="Google Play Services necesita actualización (código "+
                    repairable.getConnectionStatusCode()+")";
        }catch(com.google.android.gms.common.GooglePlayServicesNotAvailableException unavailable){
            tlsProviderStatus="Proveedor TLS de Google no disponible (código "+
                    unavailable.errorCode+")";
        }catch(Exception e){
            tlsProviderStatus="No se pudo actualizar TLS ("+e.getClass().getSimpleName()+")";
        }
    }
    private void routeProgress(String msg){
        JSONObject progress=new JSONObject();
        try{progress.put("message",msg);}catch(Exception ignored){}
        navReply("rushNavRouteProgress",progress);
    }
    private void routeReply(boolean forHome,JSONObject data,int requestId) {
        navReplyWithRequest(forHome?"rushHomeRoute":"rushNavRoute",data,requestId);
    }
    private void routeProgressFor(boolean forHome,String message,int requestId) {
        JSONObject info=new JSONObject();
        try{info.put("message",message);}catch(Exception ignored){}
        navReplyWithRequest(forHome?"rushHomeRouteProgress":"rushNavRouteProgress",info,requestId);
    }
    private void fetchNavigationRoute(double aLat,double aLon,double bLat,double bLon) {
        fetchNavigationRoute(aLat,aLon,bLat,bLon,false,0);
    }
    private void fetchNavigationRoute(double aLat,double aLon,double bLat,double bLon,
                                      boolean forHome,int requestId) {fetchNavigationRoute(aLat,aLon,bLat,bLon,forHome,requestId,-1);}
    private void fetchNavigationRoute(double aLat,double aLon,double bLat,double bLon,
                                      boolean forHome,int requestId,int heading) {
        fetchNavigationRoute(aLat,aLon,bLat,bLon,forHome,requestId,heading,false,false,false);
    }
    private void fetchNavigationRoute(double aLat,double aLon,double bLat,double bLon,boolean forHome,int requestId,int heading,boolean tolls,boolean motorways,boolean unpaved){
        if(!validCoord(aLat,aLon)||!validCoord(bLat,bLon)){
            routeReply(forHome,navError("Ubicación o destino no válidos."),requestId);return;
        }
        long now=System.currentTimeMillis();
        if(now-lastRouteRequest<3000L){
            routeReply(forHome,navError("Espera unos segundos antes de calcular otra ruta."),requestId);return;
        }
        lastRouteRequest=now;
        navigationExecutor.execute(()->{
            if(localRouteRequired()){
                if(!tryLocalRoute(aLat,aLon,bLat,bLon,heading,tolls,motorways,unpaved,forHome,requestId))routeReply(forHome,navError("Sin motor local habilitado. Instala BRouter, descarga segmentos y activa el modo offline."),requestId);return;
            }
            routeProgressFor(forHome,"Comprobando proveedor de seguridad HTTPS…",requestId);
            ensureModernTlsProvider();
            routeProgressFor(forHome,tlsProviderStatus+" · calculando ruta con FOSSGIS…",requestId);
            String fossgisError="";
            try{
                JSONObject answer=normalizedRoute(
                        retrieveFossgisRoute(aLat,aLon,bLat,bLon,heading),"OSRM FOSSGIS");
                routeReply(forHome,answer,requestId);return;
            }catch(Exception e){fossgisError=navigationFailure(e);}
            routeProgressFor(forHome,"FOSSGIS no respondió ("+fossgisError+"). Probando OSRM…",requestId);
            String osrmError="";
            try{
                JSONObject answer=normalizedRoute(
                        retrieveOsrmRoute(aLat,aLon,bLat,bLon,heading),"OSRM alternativo");
                routeReply(forHome,answer,requestId);return;
            }catch(Exception e){osrmError=navigationFailure(e);}
            routeProgressFor(forHome,"OSRM no respondió ("+osrmError+"). Probando Valhalla…",requestId);
            String valhallaError="";
            try{
                JSONObject answer=normalizedRoute(
                        retrieveValhallaRoute(aLat,aLon,bLat,bLon,heading),"Valhalla");
                routeReply(forHome,answer,requestId);return;
            }catch(Exception e){valhallaError=navigationFailure(e);}
            boolean https=fossgisError.contains("HTTPS")&&
                    osrmError.contains("HTTPS")&&valhallaError.contains("HTTPS");
            String message;
            if(https){
                message="Conexión HTTPS fallida en los tres motores. "
                    +tlsProviderStatus+". Detalle: FOSSGIS ("+fossgisError
                    +"), OSRM ("+osrmError+"), Valhalla ("+valhallaError
                    +"). Verifica fecha y hora automáticas y Google Play Services. "
                    +"No desactives la seguridad SSL.";
            }else if(fossgisError.contains("sin ruta vial")&&
                     osrmError.contains("sin ruta vial")&&
                     valhallaError.contains("sin ruta vial")){
                message="Ningún motor encontró un recorrido en automóvil. Comprueba "
                    +"si ambos puntos están sobre calles accesibles.";
            }else{
                message="Sin ruta: FOSSGIS ("+fossgisError+"), OSRM ("
                        +osrmError+"), Valhalla ("+valhallaError+"). "
                        +tlsProviderStatus+". Comprueba internet, certificados y GPS.";
            }
            if(!tryLocalRoute(aLat,aLon,bLat,bLon,heading,tolls,motorways,unpaved,forHome,requestId))routeReply(forHome,navError(message),requestId);
        });
    }

    private void fetchAdvancedHomeRoute(double aLat,double aLon,
            double bLat,double bLon,String key,boolean tolls,boolean motorways,
            boolean unpaved,int requestId){fetchAdvancedHomeRoute(aLat,aLon,bLat,bLon,key,tolls,motorways,unpaved,requestId,-1);}
    private void fetchAdvancedHomeRoute(double aLat,double aLon,double bLat,double bLon,String key,boolean tolls,boolean motorways,boolean unpaved,int requestId,int heading){
        if(!validCoord(aLat,aLon)||!validCoord(bLat,bLon)){
            routeReply(true,navError("Origen o destino no válidos."),requestId);return;
        }
        if(key==null||!key.matches("[A-Za-z0-9_-]{12,128}")){
            fetchNavigationRoute(aLat,aLon,bLat,bLon,true,requestId,heading,tolls,motorways,unpaved);
            return;
        }
        long now=System.currentTimeMillis();
        if(now-lastRouteRequest<3000L){
            routeReply(true,navError("Espera antes de pedir una nueva ruta."),requestId);
            return;
        }
        lastRouteRequest=now;
        navigationExecutor.execute(()->{
            if(localRouteRequired()){
                if(!tryLocalRoute(aLat,aLon,bLat,bLon,heading,tolls,motorways,unpaved,true,requestId))routeReply(true,navError("Sin motor local habilitado. Instala BRouter y descarga segmentos."),requestId);return;
            }
            routeProgressFor(true,"TomTom: buscando rutas alternativas con tráfico…",requestId);
            ensureModernTlsProvider();
            String tomTomError="";
            try {
                JSONObject selected=normalizedTomTomRoutes(
                    retrieveTomTomTrafficRoute(aLat,aLon,bLat,bLon,key,tolls,
                        motorways,unpaved,heading));
                routeReply(true,selected,requestId);
                return;
            }catch(Exception ex){
                // Jamás incluir API key en mensajes de error al WebView.
                tomTomError=ex.getClass().getSimpleName();
            }
            routeProgressFor(true,
                "TomTom no disponible ("+tomTomError+
                "). Intentando ruta básica OSRM sin tráfico en ETA…",requestId);
            try{
                JSONObject selected=normalizedRoute(
                    retrieveFossgisRoute(aLat,aLon,bLat,bLon,heading),"OSRM FOSSGIS");
                selected.put("traffic",false);
                selected.put("warning","Respaldo OSRM: sin tráfico en ETA"+
                    ((tolls||motorways||unpaved)?" ni restricciones viales TomTom":""));
                routeReply(true,selected,requestId);return;
            }catch(Exception ignored){}
            try{
                JSONObject selected=normalizedRoute(
                    retrieveOsrmRoute(aLat,aLon,bLat,bLon,heading),"OSRM alternativo");
                selected.put("traffic",false);
                selected.put("warning","Respaldo OSRM: sin tráfico en ETA"+
                    ((tolls||motorways||unpaved)?" ni restricciones viales TomTom":""));
                routeReply(true,selected,requestId);return;
            }catch(Exception ignored){}
            if(tryLocalRoute(aLat,aLon,bLat,bLon,heading,tolls,motorways,unpaved,true,requestId))return;
            routeReply(true,navError(
                "No se pudo calcular: TomTom y OSRM sin respuesta. "+
                "Revisa internet y tu clave TomTom."),requestId);
        });
    }

    // Voz 4.20.5: audio multimedia, test de ruta y diagnóstico TTS/audio separado.
    private void acquireNavigationAudioFocus(){
        voiceConfirmationEpoch++;cancelOdinSpotify();
        navSpeechPriority=true;
        if(voiceAssistant!=null)voiceAssistant.navigationPriority();
        if(!navVoiceDuck||navFocusHeld)return;
        AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(audio==null)return;
        try{
            int result=audio.requestAudioFocus(navAudioFocusListener,
                AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            navFocusHeld=result==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }catch(Exception ignored){}
    }
    private void releaseNavigationAudioFocus(){
        navSpeechPriority=false;
        if(navFocusHeld){navFocusHeld=false;AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);if(audio!=null)try{audio.abandonAudioFocus(navAudioFocusListener);}catch(Exception ignored){}}
        if(voiceAssistant!=null)voiceAssistant.navigationFinished();
        if(odinAvailable()){if(startupForeground)armOdin();else if(odinLeaseActive){RushVoiceAssistant assistant=odin();assistant.backgroundMode(true);assistant.arm();}}
    }
    private void diagnoseNavigationAudio() {
        AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(audio==null){
            reportAudioDiagnostic("error","Android no informa AudioManager.");
            return;
        }
        int volume=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int maximum=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        String engine="Sin inicializar";
        try{
            if(navSpeech!=null){
                String selected=navSpeech.getDefaultEngine();
                int count=navSpeech.getEngines().size();
                engine=(selected==null?"sin predeterminado":selected)+
                  " ("+count+" motores)";
            }else{
                int count=getPackageManager().queryIntentServices(
                    new Intent("android.intent.action.TTS_SERVICE"),0).size();
                engine=count+" motores detectados";
            }
        }catch(Exception ignored){engine="No se pudo consultar el motor";}
        String msg="Multimedia "+volume+"/"+maximum+
            (volume==0?" (SILENCIO)":"")+
            " · TTS: "+engine+
            " · Motor listo: "+(navSpeechReady?"sí":"no")+" · Voz Rush offline incluida";
        reportAudioDiagnostic(volume==0?"error":"diag",msg);
    }
    private void reportAudioDiagnostic(String state,String message){
        javascript("if(window.rushAudioDiagnostics)window.rushAudioDiagnostics("+
            JSONObject.quote(state)+","+JSONObject.quote(message)+");");
    }
    private void testNavigationTone(){
        AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(audio==null){reportAudioDiagnostic("error","Android no tiene salida AudioManager");return;}
        int vol=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int maximum=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if(vol<=0){
            reportAudioDiagnostic("error","Volumen multimedia Android 0/"+maximum+
               ". Sube volumen de medios del TBox y prueba otra vez.");
            return;
        }
        try{
            final ToneGenerator tone=new ToneGenerator(AudioManager.STREAM_MUSIC,95);
            if(tone.startTone(ToneGenerator.TONE_PROP_BEEP,650)){
                reportAudioDiagnostic("diag","Tono enviado al audio multimedia ("+
                    vol+"/"+maximum+"). ¿Lo escuchaste por la radio?");
            }else{
                reportAudioDiagnostic("error","Android rechazó el tono de prueba.");
            }
            mainHandler.postDelayed(() -> tone.release(),950L);
        }catch(Exception exception){
            reportAudioDiagnostic("error",
               "No se pudo iniciar la prueba de sonido: "+exception.getClass().getSimpleName());
        }
    }

    // Voz de navegacion 4.20.4: usar el mismo canal multimedia del TBox.
    // Diagnostico visible: no confundir un boton "Voz si" con audio real.
    private void reportNavigationSpeech(String state,String message) {
        javascript("if(window.rushTtsStatus)window.rushTtsStatus("+
            JSONObject.quote(state)+","+JSONObject.quote(message)+");");
    }

    private RushOfflineVoice offlineNavigationVoice(){
        if(offlineVoice==null)offlineVoice=new RushOfflineVoice(this,
            ()->acquireNavigationAudioFocus(),()->releaseNavigationAudioFocus(),
            (state,text)->reportNavigationSpeech(state,text));
        offlineVoice.setVolume(navVoiceVolume);
        offlineVoice.setHumanPack("human".equals(navVoiceMode),humanVoiceRoot(),humanVoiceId());
        offlineVoice.setWazePack("waze".equals(navVoiceMode),wazeRoot(),wazeId());
        return offlineVoice;
    }
    private void speakNavigationInternal(String message) {
        if(message==null||message.trim().isEmpty())return;
        stopNavigationSpeechInternal();offlineNavigationVoice().playLegacy(message);
    }
    private void speakNavigationManeuver(String type,String modifier,double meters){
        stopNavigationSpeechInternal();offlineNavigationVoice().playManeuver(type,modifier,meters);
    }
    private void configureNavigationVoiceInternal(String mode,int volume,boolean duck){
        if(!"human".equals(mode)&&!"waze".equals(mode)&&!"piper".equals(mode)&&!"android".equals(mode))return;
        if(volume!=50&&volume!=75&&volume!=100)return;
        if(!mode.equals(navVoiceMode)||navVoiceDuck!=duck||navVoiceVolume!=volume/100f)stopNavigationSpeechInternal();
        navVoiceMode=mode;navVoiceVolume=volume/100f;navVoiceDuck=duck;
        if("android".equals(mode)&&navSpeech==null)prepareAndroidSpeech(null);
    }
    private void speakRushProInternal(String type,String modifier,double meters,String phrase){
        if(!Double.isFinite(meters)||meters<0||phrase==null||phrase.trim().isEmpty())return;
        if(!startupForeground){long now=android.os.SystemClock.elapsedRealtime(),last=Math.max(lastFixReceivedMs,lastExternalNmeaFixMs);if(!navBackgroundRequested||last<=0||now-last>=10000L)return;}
        stopNavigationSpeechInternal();
        if("android".equals(navVoiceMode)&&navSpeechReady&&navSpeechLocal){
            navFallbackType=type;navFallbackModifier=modifier;navFallbackMeters=meters;
            playNavigationSpeech(phrase.substring(0,Math.min(190,phrase.length())));
        }else {offlineNavigationVoice().playManeuver(type,modifier,meters);if("android".equals(navVoiceMode)&&navSpeech==null)prepareAndroidSpeech(null);}
    }
    private void finishAndroidSpeech(String id,boolean failed){
        if(id==null||!id.equals(activeUtterance))return;
        activeUtterance=null;if(navSpeechDeadline!=null){mainHandler.removeCallbacks(navSpeechDeadline);navSpeechDeadline=null;}
        releaseNavigationAudioFocus();
        if(failed){reportNavigationSpeech("error","Voz Android interrumpida; respaldo Piper en próximos avisos.");navSpeechLocal=false;}
        navFallbackType=null;navFallbackModifier=null;
    }
    // Optional platform TTS test, separate from the default embedded voice.
    private void speakAndroidSpeechInternal(String message) {
        if(message==null||message.trim().isEmpty())return;
        final String phrase=message.length()>220?message.substring(0,220):message;
        prepareAndroidSpeech(phrase);
    }
    private void prepareAndroidSpeech(String phrase){
        if(navSpeech==null) {
            pendingNavSpeech=phrase;
            navSpeechReady=false;
            reportNavigationSpeech("loading","Inicializando síntesis de voz Android…");
            final long init=++navSpeechInitGeneration;
            navSpeech=new TextToSpeech(getApplicationContext(),status -> mainHandler.post(()->{
                if(init!=navSpeechInitGeneration||isDestroyed())return;
                if(status!=TextToSpeech.SUCCESS||navSpeech==null) {
                    navSpeechReady=false;
                    pendingNavSpeech=null;
                    reportNavigationSpeech("error","No hay motor de voz Android disponible. Abre Ajustes de voz.");
                    return;
                }
                try {
                    // Spotify ya sale por STREAM_MUSIC. Usar el mismo canal
                    // impide que la voz quede en un stream silencioso del TBox.
                    navSpeech.setAudioAttributes(new AudioAttributes.Builder()
                        .setLegacyStreamType(AudioManager.STREAM_MUSIC).build());
                    navSpeech.setSpeechRate(.96f);
                    navSpeech.setPitch(1f);
                    int lang=navSpeech.setLanguage(new Locale("es","CL"));
                    if(lang==TextToSpeech.LANG_MISSING_DATA||lang==TextToSpeech.LANG_NOT_SUPPORTED)
                        lang=navSpeech.setLanguage(new Locale("es","ES"));
                    if(lang==TextToSpeech.LANG_MISSING_DATA||lang==TextToSpeech.LANG_NOT_SUPPORTED)
                        lang=navSpeech.setLanguage(new Locale("es"));
                    navSpeechReady=lang!=TextToSpeech.LANG_MISSING_DATA
                        &&lang!=TextToSpeech.LANG_NOT_SUPPORTED;
                    navSpeechLocal=false;
                    if(navSpeechReady){try{
                        android.speech.tts.Voice best=null;int score=-1;
                        for(android.speech.tts.Voice v:navSpeech.getVoices()){
                            if(v==null||v.isNetworkConnectionRequired()||!"es".equals(v.getLocale().getLanguage())||v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))continue;
                            int rank=("CL".equals(v.getLocale().getCountry())?100:"MX".equals(v.getLocale().getCountry())||"US".equals(v.getLocale().getCountry())?70:30)+v.getQuality()/100;
                            if(rank>score){score=rank;best=v;}
                        }
                        if(best!=null)navSpeechLocal=navSpeech.setVoice(best)==TextToSpeech.SUCCESS;
                    }catch(Exception ignored){navSpeechLocal=false;}}
                    if(!navSpeechReady){
                        reportNavigationSpeech("error",
                            "No hay voz española instalada. Instala datos de voz en Ajustes Android.");
                        pendingNavSpeech=null;
                        return;
                    }
                    navSpeech.setOnUtteranceProgressListener(
                        new android.speech.tts.UtteranceProgressListener(){
                            @Override public void onStart(String id) {
                                reportNavigationSpeech("speaking",
                                    "Motor de voz activo. Si no se oye, revisa volumen multimedia.");
                            }
                            @Override public void onDone(String id) {runUi(()->finishAndroidSpeech(id,false));}
                            @Override public void onError(String id) {runUi(()->finishAndroidSpeech(id,true));}
                        });
                    reportNavigationSpeech("ready",navSpeechLocal?"Voz española local Android lista":"Sin voz española local confirmada · navegación usa Piper");
                    if(pendingNavSpeech!=null){
                        String first=pendingNavSpeech;
                        pendingNavSpeech=null;
                        playNavigationSpeech(first);
                    }
                }catch(Exception exception){
                    navSpeechReady=false;
                    pendingNavSpeech=null;
                    reportNavigationSpeech("error",
                        "Error al iniciar la voz. Revisa motor TTS y volumen multimedia.");
                }
            }));
            return;
        }
        if(navSpeechReady&&phrase!=null) {
            playNavigationSpeech(phrase);
        }else {
            pendingNavSpeech=phrase;
            reportNavigationSpeech("error",
                "Motor de voz no preparado. Revisa los ajustes de voz Android.");
        }
    }

    private void playNavigationSpeech(String phrase){
        if(navSpeech==null||!navSpeechReady)return;
        acquireNavigationAudioFocus();
        final String id="rush-turn-"+(++navSpeechSequence);activeUtterance=id;
        Bundle params=new Bundle();params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,navVoiceVolume);
        if(navSpeechDeadline!=null)mainHandler.removeCallbacks(navSpeechDeadline);
        navSpeechDeadline=()->{if(id.equals(activeUtterance)){finishAndroidSpeech(id,true);if(navSpeech!=null)navSpeech.stop();}};mainHandler.postDelayed(navSpeechDeadline,12000L);
        int result=navSpeech.speak(phrase,TextToSpeech.QUEUE_FLUSH,params,id);
        if(result==TextToSpeech.ERROR){
            String fallback=navFallbackType,modifier=navFallbackModifier;double meters=navFallbackMeters;
            finishAndroidSpeech(id,true);
            if(fallback!=null)offlineNavigationVoice().playManeuver(fallback,modifier,meters);
            reportNavigationSpeech("error",
                "El motor TTS rechazó el audio. Comprueba ajustes de voz.");
        }
    }

    private void stopNavigationSpeechInternal() {
        pendingNavSpeech=null;activeUtterance=null;navFallbackType=null;navFallbackModifier=null;
        if(navSpeechDeadline!=null){mainHandler.removeCallbacks(navSpeechDeadline);navSpeechDeadline=null;}
        if(offlineVoice!=null)offlineVoice.stop();
        if(navSpeech!=null)navSpeech.stop();
        releaseNavigationAudioFocus();
    }

    private void startGps() {
        boolean fine = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean coarse = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (!fine && !coarse) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                }, LOCATION_REQUEST_CODE);
            }
            sendGpsStatus("Permiso de ubicación requerido");
            return;
        }
        if(gpsRegistered) {
            startGpsWatchdog();
            return; // No borrar lecturas al entrar al clima, Spotify o Mapa.
        }
        locationManager=(LocationManager)getSystemService(LOCATION_SERVICE);
        if(locationManager==null){
            sendGpsStatus("Proveedor GPS Android no disponible");return;
        }
        boolean started=false;
        try {
            locationManager.removeUpdates(this);
            // minDistance=0, para no congelar el mapa si la precisión GNSS
            // del TBox impide alcanzar el umbral de 2 metros de la 4.14.
            if(fine&&locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)){
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER,
                        700L,0f,this,Looper.getMainLooper());
                started=true;
            }
            if((fine||coarse)&&locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)){
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,
                        1600L,0f,this,Looper.getMainLooper());
                started=true;
            }
            gpsRegistered=started;
            gpsRegisteredMs=android.os.SystemClock.elapsedRealtime();
            // Una posición antigua no debe sustituir una actual.
            Location recent=null;
            if(fine&&locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)){
                recent=locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            }
            if(recent==null&&locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)){
                recent=locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            }
            if(recent!=null&&System.currentTimeMillis()-recent.getTime()<12000L
                    &&recent.getTime()<=System.currentTimeMillis()+3000L
                    &&(!recent.hasAccuracy()||recent.getAccuracy()<250f)){
                onLocationChanged(recent);
            }
        }catch(SecurityException ex){
            gpsRegistered=false;
            sendGpsStatus("Permiso ubicación rechazado");
        }catch(IllegalArgumentException ex){
            gpsRegistered=false;
            sendGpsStatus("Proveedor GPS incompatible");
        }
        if(started)sendGpsStatus("Esperando siguiente lectura GPS…");
        else sendGpsStatus("GPS y red no disponibles en Android");
        // Siempre supervisar el GPS del Inicio, no solo el mapa secundario.
        startGpsWatchdog();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if(requestCode==ODIN_NOTIFICATION_PERMISSION){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED&&startupForeground)setOdinBackground(true);else{getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("background",false).apply();odinContinuityState();voiceState("Odín: continuidad desactivada sin permiso de notificaciones.");}return;}
        if(requestCode==VOICE_PERMISSION_REQUEST){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED&&startupForeground)startVoiceAssistant();else{getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("background",false).apply();odinContinuityState();voiceState("Permiso de micrófono no concedido. Usa los botones normales.");}return;}
        if (requestCode == BLUETOOTH_REQUEST_CODE) {
            boolean granted = results.length > 0
                    && results[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) { showPairedObd(); scheduleObdAuto(true); }
            else javascript("window.rushObdStatus('Permiso Bluetooth denegado');");
            return;
        }
        if (requestCode == LOCATION_REQUEST_CODE) {
            boolean granted = false;
            for (int result : results) {
                if (result == PackageManager.PERMISSION_GRANTED) granted = true;
            }
            if (granted && (gpsRequested || mapGpsActive || weatherGpsActive)) startGps();
            else sendGpsStatus("GPS sin permiso");
        }
    }

    @Override
    public void onLocationChanged(Location location) {
        if(location==null)return;
        // Si NMEA externo entrega posición reciente, evitar saltar a la
        // localización Wi-Fi estática del TBox sin receptor GNSS.
        if(nmeaSettings().getBoolean(NMEA_ENABLED,false)
            && lastExternalNmeaFixMs>0L &&
            android.os.SystemClock.elapsedRealtime()-lastExternalNmeaFixMs<10000L)return;
        gpsRawCounter++;
        gpsRawReceivedMs=android.os.SystemClock.elapsedRealtime();
        lastGpsProvider=LocationManager.GPS_PROVIDER.equals(location.getProvider())
                ? "GPS" : LocationManager.NETWORK_PROVIDER.equals(location.getProvider())
                ? "Red" : String.valueOf(location.getProvider());
        long fixNs=location.getElapsedRealtimeNanos();
        long nowNs=android.os.SystemClock.elapsedRealtimeNanos();
        if(fixNs<=0L||fixNs>nowNs+1000000000L||
                nowNs-fixNs>8000000000L) {
            gpsRejectReason="Lectura GPS antigua o sin fecha válida";
            return;
        }
        boolean satellite=LocationManager.GPS_PROVIDER.equals(location.getProvider());
        boolean network=LocationManager.NETWORK_PROVIDER.equals(location.getProvider());
        if(!satellite&&!network){
            gpsRejectReason="Proveedor no reconocido: "+lastGpsProvider;
            return;
        }
        if(satellite){
            if(fixNs<=lastGpsFixNs){
                gpsRejectReason="GNSS repite exactamente la misma lectura";
                return;
            }
            lastGpsFixNs=fixNs;
            // Mark accurate GNSS only after the position filter accepts it.
        }else{
            if(fixNs<=lastNetworkFixNs){
                gpsRejectReason="Red repite una lectura anterior";
                return;
            }
            lastNetworkFixNs=fixNs;
            // No dejar que una posición Wi-Fi menos precisa desplace la
            // última lectura satelital reciente.
            if(lastAccurateGpsNs>0&&nowNs-lastAccurateGpsNs<6500000000L){
                gpsRejectReason="Priorizando satélites recientes";
                return;
            }
        }
        // Se acepta un fix del satélite aunque llegue después de un fix
        // de red con timestamp posterior. Antes se descartaba silenciosamente.
        if(!satellite&&fixNs<=lastFixElapsedNs){
            gpsRejectReason="Red con timestamp anterior al GPS";
            return;
        }
        String source=satellite?"GPS":"Red";
        GpsPrecision.Decision decision=gpsPrecision.offer(new GpsPrecision.Fix(source,location.getLatitude(),location.getLongitude(),location.hasAccuracy()?location.getAccuracy():Double.NaN,location.hasSpeed()?location.getSpeed()*3.6:Double.NaN,fixNs/1000000L));
        precisionReport(source,decision);
        if(!decision.accepted){gpsRejectReason=decision.reason;if(satellite){Double observed=location.hasSpeed()&&location.getSpeed()*3.6>1?(double)location.getSpeed()*3.6:null;voiceGpsAt(observed,fixNs/1000000L);if(rushUpdater!=null)rushUpdater.speedAt(false,observed,fixNs/1000000L);}return;}
        if(satellite&&location.hasAccuracy()&&location.getAccuracy()>=0&&location.getAccuracy()<=100f)lastAccurateGpsNs=fixNs;
        lastFixElapsedNs=Math.max(lastFixElapsedNs,fixNs);
        lastFixReceivedMs=android.os.SystemClock.elapsedRealtime();
        lastNavigationFixAtMs=fixNs/1000000L;lastNavigationFixSource=source;
        gpsFixCounter++;
        gpsRejectReason="";
        if(satellite)voiceGpsAt(location.hasSpeed()?(double)location.getSpeed()*3.6:null,fixNs/1000000L);
        if(tripHistory!=null&&satellite&&location.hasSpeed()&&nowNs-fixNs<=5000000000L)tripHistory.speed((double)location.getSpeed()*3.6,"GPS",fixNs/1000000L);
        if(rushUpdater!=null&&satellite)rushUpdater.speedAt(false,location.hasSpeed()?Math.max(0.0,location.getSpeed()*3.6):null,fixNs/1000000L);
        String speed=satellite&&location.hasSpeed()?
                String.valueOf(Math.max(0,location.getSpeed()*3.6f)):"null";
        String heading=satellite&&location.hasBearing()?
                String.valueOf(location.getBearing()):"null";
        float acc=location.hasAccuracy()?location.getAccuracy():-1f;
        // Un paquete JS por lectura aceptada, con proveedor y número de fix.
        String provider=satellite?"GPS":"Red";
        javascript("window.rushGpsData("+speed+","+heading+");"
                +"window.rushPosition("+location.getLatitude()+","
                +location.getLongitude()+","+acc+","+JSONObject.quote(provider)+");"
                +"if(window.rushGpsFixMeta)window.rushGpsFixMeta("
                +JSONObject.quote(provider)+","+gpsFixCounter+","+
                (location.hasBearing()?"true":"false")+");"
                +"if(window.rushNavDiagnosticGps)window.rushNavDiagnosticGps("+JSONObject.quote(provider)+","+Math.max(0L,(nowNs-fixNs)/1000000L)+","+gpsPrecision.accepted()+","+gpsPrecision.rejected()+");");
    }

    @Override public void onProviderEnabled(String provider) { sendGpsStatus("Buscando señal GPS…"); }
    @Override public void onProviderDisabled(String provider) { sendGpsStatus("GPS desactivado"); }
    @Override @SuppressWarnings("deprecation")
    public void onStatusChanged(String provider, int status, Bundle extras) {
        // Android anteriores a 10 requieren este metodo.
    }

    @Override
    protected void onPause() {
        stopRushConnect();closeRushModernModel();
        voiceConfirmationEpoch++;cancelOdinSpotify();
        if(recovery!=null)recovery.flush();nmeaRecovery.reset();obdRecovery.reset();
        if(voiceAssistant!=null){if(odinLeaseActive&&odinInteractive())voiceAssistant.backgroundMode(true);else if(odinInteractive()&&odinEnabled())voiceAssistant.suspendForeground();else voiceAssistant.cancel();}
        if(tripHistory!=null)tripHistory.checkpoint();
        startupForeground=false;fastBootServices=false;mainHandler.removeCallbacks(fastBootExtras);mainHandler.removeCallbacks(startupProjection);mainHandler.removeCallbacks(startupMusic);mainHandler.removeCallbacks(coreTick);
        if(rushUpdater!=null)rushUpdater.pause();
        stopCabinSensor();
        obdInForeground = false;
        mainHandler.removeCallbacks(obdAutoPoll);
        if(spotifySession!=null){if(spotifySession.pendingBeforeCommand()){startupWakeDeferred=true;startupNativeTried=false;}spotifySession.foreground(false);}
        if(spotifyLocal!=null)spotifyLocal.foreground(false);
        if (spotifyConnect != null) spotifyConnect.pause();
        super.onPause();
        if(!navBackgroundRequested)pauseNavigationSensors();
    }

    @Override
    protected void onResume() {
        super.onResume();
        startupForeground=true;
        if(sessionAccessRequested){sessionAccessRequested=false;if(spotifySession!=null&&spotifySession.permission()){startupNativeTried=false;startupLocalRetryUsed=false;startupWakeDeferred=true;}}
        if(voiceAssistant!=null)voiceAssistant.backgroundMode(false);
        if(spotifyLocal!=null)spotifyLocal.foreground(true);
        odinContinuityState();
        if(pageLoaded){
            if(navBackgroundDeferred)setNavigationSessionActive(true);
            if (gpsTrackingEnabled()) startGps();
            if(fastBoot.released())restoreLightProfiles();
            dispatchExternalNavigation();
            activateFastBootServices();
            sendFastBootState();
        }
    }

    @Override
    protected void onDestroy() {
        stopRushConnect();rushConnectInbox.clear();closeRushModernModel();
        activityClosing=true;navBackgroundDeferred=false;pageLoaded=false;voiceConfirmationEpoch++;cancelOdinSpotify();stopOdinLease();
        mainHandler.removeCallbacksAndMessages(null);
        navBackgroundRequested=false;RushNavigationService.stop(this);
        if(offlineRouter!=null){offlineRouter.close();offlineRouter=null;}
        if(recovery!=null)recovery.flush();
        if(voiceAssistant!=null){voiceAssistant.close();voiceAssistant=null;}
        if(tripHistory!=null){tripHistory.checkpoint();tripHistory=null;}
        mainHandler.removeCallbacks(coreTick);mainHandler.removeCallbacks(startupMusic);mainHandler.removeCallbacks(startupProjection);
        if(coreReceiverRegistered){try{unregisterReceiver(coreScreenReceiver);}catch(Exception ignored){}coreReceiverRegistered=false;}
        if(rushUpdater!=null)rushUpdater.close();
        stopCabinSensor();
        obdInForeground = false;
        mainHandler.removeCallbacks(obdAutoPoll);
        stopGpsWatchdog();
        if(externalNmea!=null)externalNmea.disconnect();
        buildingData3D.shutdown();
        if(offlineChile!=null)offlineChile.close();
        if(offlineDestinations!=null)offlineDestinations.close();
        if(locationManager!=null){
            try{locationManager.removeUpdates(this);}catch(SecurityException ignored){}
        }
        stopNavigationSpeechInternal();
        if(navSpeech!=null){++navSpeechInitGeneration;navSpeech.shutdown();navSpeech=null;}
        if(spotifySession!=null)spotifySession.close();
        if (spotifyArtwork != null) spotifyArtwork.shutdown();
        if(spotifyLocal!=null)spotifyLocal.close();
        if (spotifyConnect != null) spotifyConnect.destroy();
        if (spotifyReceiverRegistered) {
            try { unregisterReceiver(spotifyReceiver); } catch (RuntimeException ignored) { }
            spotifyReceiverRegistered = false;
        }
        humanVoiceExecutor.shutdownNow();
        weatherExecutor.shutdownNow();
        navigationExecutor.shutdownNow();
        trafficQuoteExecutor.shutdownNow();
        suggestionsExecutor.shutdownNow();
        latestHomeSuggestionRequest=0;homeSearchExecutor.shutdownNow();homeLocalSearchExecutor.shutdownNow();
        iconExecutor.shutdownNow();
        if (obdReader != null) obdReader.disconnect();
        if (webView != null) {
            webView.removeJavascriptInterface("Rush");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pendingSystemHome=intent!=null&&intent.hasCategory(Intent.CATEGORY_HOME);
        if (spotifyConnect != null&&spotifyConnect.handles(intent.getData())){spotifyConnect.handleRedirect(intent);intent.setData(null);}
        dispatchExternalNavigation();
    }

    @Override
    public void onBackPressed() {
        if (pageLoaded && webView != null) {
            webView.evaluateJavascript(
                    "window.rushHandleBack?window.rushHandleBack():false",
                    result -> {
                        if (!"true".equals(result) && !isDefaultHome()) moveTaskToBack(true);
                    });
        } else if (!isDefaultHome()) {
            moveTaskToBack(true);
        }
    }

    // Archivo de diagnóstico mediante selector de archivos Android: no requiere
    // permiso de almacenamiento ni guarda en servidores. Sólo al tocar Exportar.
    private void applySmartBackupAtStart(){
        try{
            JSONObject p=smartBackup.pending();if(p==null)return;
            if(!smartBackup.nativeDone()){
                if(!writeLightProfiles(p.getJSONObject("can")))throw new java.io.IOException("CAN");
                smartBackup.applyNative(p);
                if(!smartBackup.markNativeDone())throw new java.io.IOException("journal");
            }
            smartBackupStatus="Restauración nativa aplicada; esperando preferencias de pantalla.";
        }catch(Exception e){smartBackupStatus="Restauración incompleta. Conserva el archivo original y vuelve a importar estando estacionado.";}
    }
    private void smartExport(String raw,boolean locations){
        if(!voiceStopped()){message("Estaciona con una lectura reciente de velocidad.");return;}
        try{
            if(raw==null||raw.length()>16000||tripHistory==null)throw new IllegalArgumentException();
            JSONObject all=new JSONObject();for(String k:LIGHT_TARGETS){LightCanMonitor.Profile p=loadLightCanProfile(k);all.put(k,p==null?JSONObject.NULL:p.json());}
            smartExportPending=smartBackup.snapshot(new JSONObject(raw),all,tripHistory.backupLedger(),locations).toString(2);
            if(smartExportPending.getBytes(StandardCharsets.UTF_8).length>RushBackup.MAX_BYTES)throw new java.io.IOException();
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"Rush-Backup-"+java.time.LocalDate.now()+".json");startActivityForResult(i,SMART_EXPORT);
        }catch(Exception e){smartExportPending=null;message("No se pudo preparar el respaldo. Revisa las configuraciones y el historial.");}
    }
    private void smartImport(){
        if(!voiceStopped()){message("Estaciona con una lectura reciente de velocidad.");return;}
        try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");startActivityForResult(i,SMART_IMPORT);}catch(Exception e){message("Selector de archivos no disponible.");}
    }
    private void handleSmartBackup(int requestCode,int resultCode,Intent data){
        if(requestCode==SMART_EXPORT){
            String content=smartExportPending;smartExportPending=null;
            if(resultCode!=RESULT_OK||data==null||data.getData()==null||content==null)return;
            try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
                if(out==null)throw new java.io.IOException();out.write(content.getBytes(StandardCharsets.UTF_8));out.flush();message("Respaldo Smart Backup guardado.");
            }catch(Exception e){message("No se pudo guardar el respaldo.");}return;
        }
        if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
        try(InputStream in=getContentResolver().openInputStream(data.getData())){
            if(in==null)throw new java.io.IOException();ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[4096];int len;
            while((len=in.read(buf))!=-1){if(bytes.size()+len>RushBackup.MAX_BYTES)throw new java.io.IOException();bytes.write(buf,0,len);}
            smartImportPending=RushBackup.validate(new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8)));
            smartBackupStatus="Archivo válido: "+smartImportPending.getJSONObject("trips").getJSONArray("trips").length()+" viajes finalizados, CAN y ajustes. "+(smartImportPending.getJSONObject("web").has("rush_vehicle_tire_history_v2")?"Incluye historial manual de neumáticos. ":"Conserva historial de neumáticos actual. ")+(smartImportPending.has("places")?"Incluye Casa/Trabajo.":"No incluye destinos personales.")+" Pulsa Aplicar restauración con GPS/OBD reciente.";
            javascript("if(window.rushBackupStatus)window.rushBackupStatus("+JSONObject.quote(smartBackupStatus)+");");
        }catch(Exception e){smartImportPending=null;smartBackupStatus="Archivo inválido, incompatible o superior a 512 KiB. No se modificaron los datos.";message(smartBackupStatus);}
    }
    private void confirmSmartRestore(){
        if(smartImportPending==null){message("Selecciona un respaldo válido primero.");return;}
        if(!voiceStopped()){message("Estaciona y espera velocidad reciente.");return;}
        JSONObject selected=smartImportPending;
        new android.app.AlertDialog.Builder(this).setTitle("Restaurar respaldo del mismo vehículo")
            .setMessage("Se reemplazarán los perfiles CAN, ajustes, viajes finalizados y, si se incluye, el historial manual de neumáticos. El viaje activo y la ruta en memoria pueden perderse. Solo usa un archivo de confianza de este Toyota Rush. Guarda primero un respaldo actual. Se reabrirá Rush. ¿Confirmas estacionado?")
            .setNegativeButton("Cancelar",null).setPositiveButton("Restaurar",(dialog,which)->{
                if(!voiceStopped()){message("Lectura de velocidad antigua. Reintenta estacionado.");return;}
                if(!smartBackup.stage(selected)){message("No se pudo guardar la restauración pendiente.");return;}
                smartImportPending=null;recreate();
            }).show();
    }
    private static final int CORE_EXPORT=5198,CORE_IMPORT=5199;
    private String coreBackupPending;
    private void exportCoreProfiles(){
        try{
            JSONObject all=new JSONObject();
            for(String t:LIGHT_TARGETS){LightCanMonitor.Profile p=loadLightCanProfile(t);all.put(t,p==null?JSONObject.NULL:p.json());}
            JSONObject root=new JSONObject();root.put("schema",1);root.put("vehicle","Toyota Rush 2021");root.put("profiles",all);
            coreBackupPending=root.toString(2);
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"Rush-CAN-backup.json");
            startActivityForResult(i,CORE_EXPORT);
        }catch(Exception e){coreBackupPending=null;message("No se pudo abrir el selector de archivos.");}
    }
    private void importCoreProfiles(){
        try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");startActivityForResult(i,CORE_IMPORT);}
        catch(Exception e){message("Selector de archivos no disponible.");}
    }
    private void handleCoreBackup(int requestCode,int resultCode,Intent data){
        if(resultCode!=RESULT_OK||data==null||data.getData()==null){coreBackupPending=null;return;}
        if(requestCode==CORE_EXPORT){
            String content=coreBackupPending;coreBackupPending=null;
            if(content==null)return;
            try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){
                if(out==null)throw new java.io.IOException();out.write(content.getBytes(StandardCharsets.UTF_8));out.flush();message("Respaldo de perfiles CAN guardado.");
            }catch(Exception e){message("No se pudo guardar el respaldo CAN.");}
            return;
        }
        try(InputStream in=getContentResolver().openInputStream(data.getData())){
            if(in==null)throw new java.io.IOException();ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            byte[] buf=new byte[1024];int len;while((len=in.read(buf))!=-1){if(bytes.size()+len>16384)throw new java.io.IOException();bytes.write(buf,0,len);}
            JSONObject root=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));JSONObject all=root.optJSONObject("profiles");
            if(root.optInt("schema")!=1||!"Toyota Rush 2021".equals(root.optString("vehicle"))||all==null)throw new IllegalArgumentException();
            for(String t:LIGHT_TARGETS)if(!all.has(t)||(!all.isNull(t)&&parseStoredLight(all.optJSONObject(t))==null))throw new IllegalArgumentException();
            new android.app.AlertDialog.Builder(this).setTitle("Restaurar calibración CAN")
                .setMessage("Solo restaura un respaldo de este mismo vehículo. Reemplaza los cinco perfiles. Confirma estacionado y verifica las luces reales después.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Restaurar",(dialog,which)->{
                    if(!writeLightProfiles(all)){message("No se pudo confirmar la escritura del respaldo.");return;}
                    for(String t:LIGHT_TARGETS)saveLightCanProfile(t,parseStoredLight(all.optJSONObject(t)));
                    restoreLightProfiles();sendCoreHealth();message("Respaldo CAN restaurado. Verifica ON/OFF de cada circuito.");
                }).show();
        }catch(Exception e){message("Respaldo CAN inválido o ilegible.");}
    }
    private static final int TRIP_EXPORT=5201;
    private String tripCsvPending;
    private void exportTripHistory(){
        if(tripHistory==null)return;
        String csv=tripHistory.csv();
        if(csv==null){message("No hay viajes finalizados para exportar.");return;}
        tripCsvPending=csv;
        try{
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("text/csv");
            intent.putExtra(Intent.EXTRA_TITLE,"Rush-Trip-"+java.time.LocalDate.now()+".csv");
            startActivityForResult(intent,TRIP_EXPORT);
        }catch(Exception e){tripCsvPending=null;message("Selector de archivos no disponible.");}
    }
    private static final int DIAGNOSTIC_CSV_REQUEST=5197;
    private String diagnosticCsvPending=null;
    private void startDiagnosticCsvExport(String content){
        if(content==null||content.length()<30||content.length()>250000){
            message("El informe CSV está vacío o supera el tamaño permitido.");
            return;
        }
        diagnosticCsvPending=content;
        try{
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("text/csv");
            String date=new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm",
                Locale.US).format(new java.util.Date());
            intent.putExtra(Intent.EXTRA_TITLE,"Rush-Diagnostic-"+date+".csv");
            startActivityForResult(intent,DIAGNOSTIC_CSV_REQUEST);
        }catch(Exception ex){
            diagnosticCsvPending=null;
            message("No hay selector de archivos para guardar el diagnóstico.");
        }
    }
    @Override
    protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==RUSH_MODEL_IMPORT){if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null)receiveRushModel(data.getData());else rushModelStatus("Importación cancelada.");return;}
        if(requestCode==RUSH_HOME_ROLE_REQUEST){sendHomeState();sendStartupSettings();return;}
        if(requestCode==SMART_EXPORT||requestCode==SMART_IMPORT){handleSmartBackup(requestCode,resultCode,data);return;}
        if(requestCode==WAZE_VOICE_IMPORT){if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null)receiveWazePack(data.getData(),null);return;}
        if(requestCode==HUMAN_VOICE_IMPORT){if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null)importHumanVoice(data.getData());return;}
        if(requestCode==NAV_DIAGNOSTIC_EXPORT){
            String report=navDiagnosticPending;navDiagnosticPending=null;
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null&&report!=null){
                try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new java.io.IOException();out.write(report.getBytes(StandardCharsets.UTF_8));out.flush();message("Diagnóstico de navegación exportado.");}catch(Exception e){message("No se pudo exportar diagnóstico de navegación.");}
            }return;
        }
        if(requestCode==RECOVERY_EXPORT){
            String report=recoveryExportPending;recoveryExportPending=null;
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null&&report!=null){
                try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){
                    if(out==null)throw new java.io.IOException();out.write(report.getBytes(StandardCharsets.UTF_8));out.flush();message("Registro Recovery exportado.");
                }catch(Exception ex){message("No se pudo exportar el registro.");}
            }
            return;
        }
        if(requestCode==TRIP_EXPORT){
            String csv=tripCsvPending;tripCsvPending=null;
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null&&csv!=null){
                try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){
                    if(out==null)throw new java.io.IOException();out.write(csv.getBytes(StandardCharsets.UTF_8));out.flush();
                    message("Historial Rush Trip exportado.");
                }catch(Exception e){message("No se pudo exportar el historial.");}
            }
            return;
        }
        if(requestCode==CORE_EXPORT||requestCode==CORE_IMPORT){handleCoreBackup(requestCode,resultCode,data);return;}
        if(requestCode==TOMTOM_IMPORT_REQUEST){
            if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
            try(InputStream input=getContentResolver().openInputStream(data.getData())){
                if(input==null)throw new java.io.IOException("Archivo no disponible");
                ByteArrayOutputStream buffer=new ByteArrayOutputStream();
                byte[] chunk=new byte[512]; int n;
                while((n=input.read(chunk))!=-1){
                    if(buffer.size()+n>4096)throw new java.io.IOException("Archivo demasiado grande");
                    buffer.write(chunk,0,n);
                }
                JSONObject config=new JSONObject(new String(buffer.toByteArray(),StandardCharsets.UTF_8));
                String key=config.optString("tomtomKey","");
                if(!key.matches("[A-Za-z0-9_-]{12,128}"))throw new IllegalArgumentException("Clave inválida");
                javascript("if(window.rushImportTomtom)window.rushImportTomtom("+JSONObject.quote(key)+");");
            }catch(Exception e){message("No se pudo importar la configuración TomTom.");}
            return;
        }
        if(requestCode!=DIAGNOSTIC_CSV_REQUEST)return;
        String csv=diagnosticCsvPending;
        diagnosticCsvPending=null;
        if(resultCode!=RESULT_OK||data==null||data.getData()==null||csv==null){
            return;
        }
        try(java.io.OutputStream output=getContentResolver()
                .openOutputStream(data.getData())){
            if(output==null)throw new java.io.IOException("Destino no escribible");
            output.write(csv.getBytes(StandardCharsets.UTF_8));
            output.flush();
            message("Informe Rush Diagnostic guardado en CSV.");
        }catch(Exception e){
            message("No se pudo guardar el informe CSV: "+e.getClass().getSimpleName());
        }
    }

    private void guardianBeep(){
        if(!startupForeground||isFinishing()||isDestroyed())return;
        AudioManager a=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(a==null||a.getStreamVolume(AudioManager.STREAM_MUSIC)==0)return;
        try{ToneGenerator tone=new ToneGenerator(AudioManager.STREAM_MUSIC,55);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP,220);
            mainHandler.postDelayed(()->tone.release(),500);
        }catch(Exception ignored){}
    }
    private void exportNavigationDiagnostic(String raw){
        if(!voiceStopped()){message("Estaciona con velocidad confirmada para exportar.");return;}
        if(raw==null||raw.length()>8192||navDiagnosticPending!=null)return;
        try{
            JSONObject source=new JSONObject(raw),out=new JSONObject();out.put("schema",1);out.put("version","11.1.11");
            String fields="full visual stalls renderErrors tileErrors invalidTiles tileRetries localTiles onlineTiles coverageSamples partialSamples emptySamples lastReady lastTotal gpsAccepted gpsRejected gpsFixes gpsGaps routeRequests reroutes routeSuccess routeFailed routeRejected routeStale routeTimeout routeCancelled sessionSeconds";
            for(String field:fields.split(" ")){Object v=source.opt(field);if(v instanceof Number){double n=((Number)v).doubleValue();if(Double.isFinite(n)&&n>=-1&&n<=1000000000&&n==Math.rint(n))out.put(field,(long)n);}}
            for(String prefix:new String[]{"queue","render","gpsInterval","androidAge","nmeaInterval","routeTime"})for(String suffix:new String[]{"N","MeanMs","P95UpperMs","MaxMs"}){String key=prefix+suffix;Object v=source.opt(key);if(v instanceof Number){double n=((Number)v).doubleValue();if(Double.isFinite(n)&&n>=-1&&n<=1000000000&&n==Math.rint(n))out.put(key,(long)n);}}
            navDiagnosticPending=out.toString(2);Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"Rush-Navigation-Diagnostic-"+java.time.LocalDate.now()+".json");startActivityForResult(i,NAV_DIAGNOSTIC_EXPORT);
        }catch(Exception e){navDiagnosticPending=null;message("No se pudo preparar diagnóstico de navegación.");}
    }
    private void exportRecovery(){
        if(recovery==null)return;
        recoveryExportPending=recovery.export();
        try{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE,"Rush-Recovery-"+java.time.LocalDate.now()+".json");startActivityForResult(i,RECOVERY_EXPORT);
        }catch(Exception ex){recoveryExportPending=null;message("Selector de archivos no disponible.");}
    }
    private final class RushBridge {
        @JavascriptInterface public void setRushConnectEnabled(boolean enabled){runUi(()->setRushConnect(enabled));}
        @JavascriptInterface public void rushConnectPair(){runUi(()->pairRushConnect());}
        @JavascriptInterface public void rushConnectOpenInbox(){runUi(()->showRushConnectInbox());}
        @JavascriptInterface public void rushConnectRefresh(){runUi(()->{if(rushConnectForeground()&&voiceStopped()){if(rushConnectServer!=null&&!rushConnectServer.ready())stopRushConnect();ensureRushConnect();}sendRushConnectState();});}
        @JavascriptInterface public void rushConnectClearHistory(){runUi(()->{if(rushConnectForeground()&&voiceStopped()){rushConnectPrefs().edit().remove("history").apply();sendRushConnectState();}});}
        @JavascriptInterface public void backupExport(String ui,boolean locations){runUi(()->smartExport(ui,locations));}
        @JavascriptInterface public void backupImport(){runUi(()->smartImport());}
        @JavascriptInterface public void backupApply(){runUi(()->confirmSmartRestore());}
        @JavascriptInterface public String backupStatus(){return smartBackupStatus;}
        @JavascriptInterface public String backupPendingWeb(){return smartBackup==null?"":smartBackup.pendingWeb();}
        @JavascriptInterface public boolean backupWebApplied(){
            if(smartBackup==null||!smartBackup.acknowledge())return false;
            smartBackupStatus="Restauración finalizada. Comprueba GPS, emparejamiento ELM y luces CAN. Reautoriza Spotify y configura TomTom si faltan.";return true;
        }
        @JavascriptInterface public int offlineRouteMode(){return offlineRoutingMode();}
        @JavascriptInterface public boolean offlineRouteAvailable(){return canRouteOffline();}
        @JavascriptInterface public boolean offlineRouterInstalled(){return offlineRouter!=null&&offlineRouter.installed();}
        @JavascriptInterface public String offlineRouterStatus(){return offlineRouter==null?"Motor local no disponible":offlineRouter.status();}
        @JavascriptInterface public void offlineRouteModeSet(int mode){runUi(()->{if(mode>=0&&mode<=2&&voiceStopped())getSharedPreferences("rush_offline_routing_v1",MODE_PRIVATE).edit().putInt("mode",mode).commit();});}
        @JavascriptInterface public void offlineRouterOpen(){runUi(()->{
            if(!voiceStopped()){message("Estaciona con lectura reciente de velocidad.");return;}
            Intent i=getPackageManager().getLaunchIntentForPackage(RushOfflineRouter.PACKAGE);
            if(i==null){message("Instala BRouter desde su fuente oficial.");return;}
            try{startActivity(i);}catch(Exception e){message("No se pudo abrir BRouter.");}
        });}
        @JavascriptInterface public void recoveryHeartbeat(int ready,int total){runUi(()->{if(recovery!=null)recovery.beat(ready,total);});}
        @JavascriptInterface public void recoveryEvent(String code,int metric){runUi(()->{if(recovery!=null)recovery.webEvent(code,metric);});}
        @JavascriptInterface public void recoveryRefresh(){runUi(()->{if(recovery!=null)recovery.emit();});}
        @JavascriptInterface public void recoveryEnable(boolean on){runUi(()->{if(recovery!=null)recovery.setEnabled(on);});}
        @JavascriptInterface public void recoveryExport(){runUi(()->exportRecovery());}
        @JavascriptInterface public void exportNavigationDiagnostic(String raw){runUi(()->MainActivity.this.exportNavigationDiagnostic(raw));}
        @JavascriptInterface public void recoveryClear(){runUi(()->{if(recovery!=null)recovery.clear();});}
        @JavascriptInterface public void recoverySpotify(){runUi(()->{if(recovery!=null)recovery.event("spotify_check",0);if(spotifyConnect!=null)spotifyConnect.refreshPlayback(true);});}
        @JavascriptInterface public void voiceListen(){runUi(()->startVoiceAssistant());}
        @JavascriptInterface public void voiceCancel(){runUi(()->{voiceConfirmationEpoch++;cancelOdinSpotify();getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("enabled",false).putBoolean("background",false).apply();stopOdinLease();if(voiceAssistant!=null)voiceAssistant.cancel();voiceState("Odín desactivado. Pulsa el micrófono para reactivar.");});}
        @JavascriptInterface public void odinPrepareIsolation(){runUi(()->{
            if(!odinForeground()||!voiceStopped()||navSpeechPriority||!OdinVoiceProfile.enabled(MainActivity.this)||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){voiceState("Aislamiento: requiere Voice ID activo, micrófono y vehículo estacionado.");return;}
            new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Preparar aislamiento VoxLock").setMessage("Pausa Spotify manualmente. Habla durante seis segundos cuando se indique. Se compara con tu perfil cifrado; una referencia temporal se conserva solo en memoria durante esta sesión. No se guarda ninguna grabación. Al apagar pantalla o detener Odín hay que preparar nuevamente.").setNegativeButton("Cancelar",null).setPositiveButton("Preparar",(d,w)->{if(!odinForeground()||!voiceStopped()||navSpeechPriority||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return;getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("enabled",true).apply();requestOdinLease();odin().prepareIsolation(()->odinForeground()&&voiceStopped()&&!navSpeechPriority&&OdinVoiceProfile.enabled(MainActivity.this));}).show();
        });}
        @JavascriptInterface public void odinStopIsolation(){runUi(()->{if(!odinForeground()||!voiceStopped()){voiceState("Aislamiento: estaciona para cambiar el filtro.");return;}if(voiceAssistant!=null)voiceAssistant.stopIsolation();});}
        @JavascriptInterface public boolean odinVoiceIdEnabled(){return OdinVoiceProfile.enabled(MainActivity.this);}
        @JavascriptInterface public boolean odinVoiceIdExists(){return OdinVoiceProfile.exists(MainActivity.this);}
        @JavascriptInterface public boolean odinMusicPriority(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("musicPriority",true);}
        @JavascriptInterface public void odinSetMusicPriority(boolean enabled){runUi(()->{getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("musicPriority",enabled).apply();if(voiceAssistant!=null)voiceAssistant.refreshPolicy();voiceState(enabled?"Audio: prioridad musical activa; escucha automática suspendida durante reproducción.":"Audio: escucha simultánea seleccionada; depende de la ruta del dispositivo.");});}
        @JavascriptInterface public boolean odinHiFi(){return OdinVoiceProfile.hiFi(MainActivity.this);}
        @JavascriptInterface public void odinSetHiFi(boolean enabled){runUi(()->{getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("hiFi",enabled).apply();if(voiceAssistant!=null){voiceAssistant.beforeVolumeChange();voiceAssistant.refreshPolicy();}voiceState(enabled?"Audio: Hi-Fi · sin reducción multimedia ni fallback Android.":"Audio: mezcla compatible seleccionada.");});}
        @JavascriptInterface public void odinEnrollVoiceId(){runUi(()->{
            if(!odinForeground()||!voiceStopped()||navSpeechPriority||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){voiceState("Perfil vocal: estaciona con velocidad reciente y concede micrófono.");return;}
            new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Registrar mi voz").setMessage("Detén la música manualmente. Tras confirmar, habla durante seis segundos con tu voz natural. Se guarda solo un perfil biométrico cifrado en este equipo; nunca la grabación. Puedes desactivarlo o borrarlo. Las órdenes locales verifican tu voz; la conversación IA requiere activar el modo protegido y preparar VoxLock. No es autenticación infalible.").setNegativeButton("Cancelar",null).setPositiveButton("Registrar mi voz",(d,w)->{if(!odinForeground()||!voiceStopped()||navSpeechPriority)return;getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("enabled",true).apply();odin().enrollProfile(()->odinForeground()&&voiceStopped()&&!navSpeechPriority);}).show();
        });}
        @JavascriptInterface public void odinSetVoiceId(boolean enabled){runUi(()->{if(!odinForeground()||!voiceStopped()){voiceState("Perfil vocal: estaciona para cambiar la opción.");return;}boolean ok=OdinVoiceProfile.setEnabled(MainActivity.this,enabled);if(voiceAssistant!=null)voiceAssistant.refreshPolicy();voiceState(ok?(enabled?"Perfil vocal: verificación activada.":"Perfil vocal: verificación desactivada."):"Perfil vocal: registra una muestra válida primero.");});}
        @JavascriptInterface public void odinEraseVoiceId(){runUi(()->{if(!odinForeground()||!voiceStopped()){voiceState("Perfil vocal: estaciona para borrar.");return;}new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Borrar perfil vocal").setMessage("Se elimina el perfil local y se desactiva la verificación de hablante.").setNegativeButton("Cancelar",null).setPositiveButton("Borrar",(d,w)->{if(!odinForeground()||!voiceStopped())return;boolean ok=OdinVoiceProfile.erase(MainActivity.this);if(voiceAssistant!=null)voiceAssistant.refreshPolicy();voiceState(ok?"Perfil vocal: eliminado.":"Perfil vocal: no se pudo borrar completamente.");}).show();});}
        @JavascriptInterface public boolean odinBackground(){return odinBackgroundEnabled();}
        @JavascriptInterface public boolean odinBackgroundActive(){return odinLeaseActive;}
        @JavascriptInterface public void odinSetBackground(boolean enabled){runUi(()->setOdinBackground(enabled));}
        @JavascriptInterface public void odinConfigure(){runUi(()->configureOdin());}
        @JavascriptInterface public boolean odinProtectedCloud(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("protectedCloud",false);}
        @JavascriptInterface public void odinSetProtectedCloud(boolean enabled){runUi(()->{if(!odinForeground()||!voiceStopped()){voiceState("IA protegida: estaciona para configurar.");javascript("if(window.rushSyncProtectedCloud)window.rushSyncProtectedCloud();");return;}if(!enabled){getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("protectedCloud",false).apply();if(voiceAssistant!=null)voiceAssistant.refreshPolicy();voiceState("IA protegida: desactivada.");return;}new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Conversación IA protegida").setMessage("Solo se enviarán a OpenAI turnos de audio filtrados y verificados localmente. Requiere internet, servidor HTTPS de sesiones, perfil vocal y VoxLock preparados. La verificación no garantiza que no quede música u otra voz residual. OpenAI procesa el audio recibido; Rush no almacena grabaciones. Se escucha después de terminar la respuesta.").setNegativeButton("Cancelar",(d,w)->javascript("if(window.rushSyncProtectedCloud)window.rushSyncProtectedCloud();")).setOnCancelListener(d->javascript("if(window.rushSyncProtectedCloud)window.rushSyncProtectedCloud();")).setPositiveButton("Activar",(d,w)->{if(odinForeground()&&voiceStopped()){getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("protectedCloud",true).apply();if(voiceAssistant!=null)voiceAssistant.refreshPolicy();voiceState("IA protegida: habilitada; prepara VoiceLock y configura servidor.");}javascript("if(window.rushSyncProtectedCloud)window.rushSyncProtectedCloud();");}).show();});}
        @JavascriptInterface public boolean odinBrainEnabled(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("brainEnabled",true);}
        @JavascriptInterface public void odinSetBrain(boolean enabled){runUi(()->{if(!odinForeground()||!voiceStopped()){voiceState("Brain: estaciona para configurar.");javascript("if(window.rushSyncBrain)window.rushSyncBrain();");return;}getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("brainEnabled",enabled).apply();voiceState(enabled?"Brain: clasificador local activado.":"Brain: clasificador local desactivado.");});}
        @JavascriptInterface public String odinBrainPreview(String phrase){if(!odinForeground()||!voiceStopped())return "Estaciona con velocidad reciente para probar.";OdinBrain.Match m=OdinBrain.classify(phrase);String exact=VoiceCommand.parse(phrase);if(!exact.isEmpty())return "Comando exacto: "+exact;if(!m.found())return "Sin intención suficientemente clara.";return OdinBrain.label(m.action)+" · similitud "+Math.round(m.score*100)+"%"+(m.readOnly?" · consulta":" · requiere confirmación");}
        @JavascriptInterface public boolean odinStrictWake(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("strictWake",false);}
        @JavascriptInterface public int odinWindowSeconds(){return OdinVoiceQuality.windowSeconds(getSharedPreferences("rush_odin",MODE_PRIVATE).getInt("windowSeconds",45));}
        @JavascriptInterface public void odinSetVoicePolicy(boolean strict,int seconds){runUi(()->{getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("strictWake",strict).putInt("windowSeconds",OdinVoiceQuality.windowSeconds(seconds)).apply();if(voiceAssistant!=null)voiceAssistant.refreshPolicy();voiceState(strict?"Odín: requiere nombre en cada orden local y turno de IA.":"Odín: conversación local activa por "+(OdinVoiceProfile.enabled(MainActivity.this)?15:OdinVoiceQuality.windowSeconds(seconds))+" segundos.");});}
        @JavascriptInterface public boolean odinReadReplies(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("readReplies",true);}
        @JavascriptInterface public void odinSetReadReplies(boolean enabled){getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("readReplies",enabled).apply();}
        @JavascriptInterface public int odinDuckPercent(){return OdinVolumePolicy.percent(getSharedPreferences("rush_odin",MODE_PRIVATE).getInt("duckPercent",70));}
        @JavascriptInterface public void odinSetDuckPercent(int percent){runUi(()->{if(voiceAssistant!=null)voiceAssistant.beforeVolumeChange();getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putInt("duckPercent",OdinVolumePolicy.percent(percent)).apply();voiceState("Audio: nivel durante respuesta "+OdinVolumePolicy.percent(percent)+"% del índice multimedia.");});}
        @JavascriptInterface public void odinAudioDiagnosis(){runUi(()->voiceState(OdinAudioDiagnostics.snapshot(MainActivity.this)));}
        @JavascriptInterface public boolean odinMusicDuck(){return getSharedPreferences("rush_odin",MODE_PRIVATE).getBoolean("musicDuck",true);}
        @JavascriptInterface public void odinSetMusicDuck(boolean enabled){runUi(()->{
            getSharedPreferences("rush_odin",MODE_PRIVATE).edit().putBoolean("musicDuck",enabled).apply();
            if(!enabled&&voiceAssistant!=null)voiceAssistant.beforeVolumeChange();
            voiceState(enabled?"Odín: reducción temporal sin pausa.":"Odín: mezcla sin reducción de volumen.");
        });}
        @JavascriptInterface public void setNavigationSessionActive(boolean active){runUi(()->MainActivity.this.setNavigationSessionActive(active));}
        @JavascriptInterface public boolean voiceIsStopped(){return voiceStopped();}
        @JavascriptInterface public String rushModelInfo(){return modelRevision();}
        @JavascriptInterface public String rushModelChunk(String revision,int offset){
            return modelChunk(revision,offset);
        }
        @JavascriptInterface public void rushPickModel(){runUi(()->pickRushModel());}
        @JavascriptInterface public void rushOpenModernModel(boolean spin){runUi(()->openRushModernModel(spin));}
        @JavascriptInterface public void rushRemoveModel(){runUi(()->{
            if(!odinForeground()||!voiceStopped()||rushModelBusy)return;
            new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Restablecer Toyota Rush 3D").setMessage("Se eliminará solo el modelo importado y volverá la fotografía local del Toyota Rush. El visor moderno en línea seguirá disponible.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{
                    if(odinForeground()&&voiceStopped()&&!rushModelBusy){rushModelStore().erase();rushModelStatus("Foto del Toyota Rush restaurada.");}
                }).show();
        });}
        // Fixed, original local asset. No arbitrary path or network exposure to WebView.
        @JavascriptInterface public String rushVehicle3DModel(){return "";}

        @JavascriptInterface public void voiceReadFor(String token,String text){runUi(()->{if(odinForeground()&&token!=null&&!token.isEmpty()&&text!=null&&!text.isEmpty()&&text.length()<=280&&voiceAssistant!=null)voiceAssistant.readFor(token,text);});}
        @JavascriptInterface public boolean voiceSpotifyCurrent(int ticket){return spotifyConnect!=null&&spotifyConnect.voiceResultCurrent(ticket);}
        @JavascriptInterface public void voiceReadAsync(String text){runUi(()->{if(odinAvailable()&&text!=null&&!text.isEmpty()&&text.length()<=280&&voiceAssistant!=null)voiceAssistant.readAsync(text);});}
        @JavascriptInterface public void voiceRead(String text){runUi(()->{
            if(odinForeground()&&text!=null&&!text.isEmpty()&&text.length()<=280&&voiceAssistant!=null)voiceAssistant.read(text);
        });}
        @JavascriptInterface public void voiceSavePlace(String type,double lat,double lon){
            runUi(()->{
                if(!voiceStopped()||!validCoord(lat,lon)||!("home".equals(type)||"work".equals(type))){voiceState("No se pudo guardar: estaciona con GPS reciente.");return;}
                try{JSONObject place=new JSONObject();place.put("lat",lat);place.put("lon",lon);place.put("name","home".equals(type)?"Casa":"Trabajo");
                    boolean ok=getSharedPreferences("rush_voice_places",MODE_PRIVATE).edit().putString(type,place.toString()).commit();
                    voiceState(ok?"Destino guardado.":"No se pudo guardar destino.");
                }catch(Exception ignored){}
            });
        }
        @JavascriptInterface public String voicePlace(String type){
            if(!("home".equals(type)||"work".equals(type)))return "";
            return getSharedPreferences("rush_voice_places",MODE_PRIVATE).getString(type,"");
        }
        @JavascriptInterface public void tripHistoryRefresh(){runUi(()->{if(tripHistory!=null)tripHistory.tick();});}
        @JavascriptInterface public void tripHistoryPrice(double price){runUi(()->{if(tripHistory!=null)tripHistory.setPrice(price);});}
        @JavascriptInterface public void tripHistoryFinish(){runUi(()->{if(tripHistory!=null)tripHistory.finishManual();});}
        @JavascriptInterface public void tripHistoryExport(){runUi(()->exportTripHistory());}
        @JavascriptInterface public void guardianRefresh(){runUi(()->{if(guardian!=null)guardian.tick();});}
        @JavascriptInterface public void guardianSave(String config){runUi(()->{if(guardian!=null)guardian.save(config);});}
        @JavascriptInterface public void exportCoreCan(){runUi(()->exportCoreProfiles());}
        @JavascriptInterface public void importCoreCan(){runUi(()->importCoreProfiles());}
        @JavascriptInterface public void refreshCockpitHealth(){runUi(()->{if(startupForeground&&pageLoaded)sendCoreHealth();});}
        @JavascriptInterface public void refreshCoreHealth(){runUi(()->{connectSavedNmea();scheduleObdAuto(true);sendCoreHealth();});}
        @JavascriptInterface public void setStartupOption(String name,boolean enabled){
            runUi(()->{if("projection".equals(name)||"music".equals(name)||"wake".equals(name)||"openSpotify".equals(name)||"spotifyTransferLocal".equals(name)){
                startupPrefs().edit().putBoolean(name,enabled).commit();if("projection".equals(name)&&!enabled){mainHandler.removeCallbacks(startupProjection);resumeDeferredMusic();}if("music".equals(name)&&enabled&&startupForeground)scheduleVehicleStartup();if("music".equals(name)&&!enabled){startupWakeDeferred=false;mainHandler.removeCallbacks(startupMusic);if(spotifyConnect!=null)spotifyConnect.cancelStartup();if(spotifyLocal!=null)spotifyLocal.cancelPlayback();if(spotifySession!=null)spotifySession.cancel();}sendStartupSettings();
            }});
        }
        @JavascriptInterface public void setSpotifyFallback(String value){runUi(()->{if(!startupForeground||!voiceStopped()){spotifyConnect.reportAutomaticStartup("Estaciona para configurar la playlist de respaldo.");sendStartupSettings();return;}String uri=RushSpotifyBootPolicy.fallback(value);if(value!=null&&!value.trim().isEmpty()&&uri.isEmpty()){spotifyConnect.reportAutomaticStartup("Enlace inválido. Copia el enlace Spotify de playlist, álbum o canción.");return;}startupPrefs().edit().putString("spotifyFallback",uri).apply();sendStartupSettings();spotifyConnect.reportAutomaticStartup(uri.isEmpty()?"Respaldo eliminado.":"Respaldo Spotify guardado.");});}
        @JavascriptInterface public void requestSpotifySessionAccess(){runUi(()->{if(!startupForeground||!voiceStopped()){message("Estaciona para autorizar el acceso multimedia.");return;}try{sessionAccessRequested=true;startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(RuntimeException e){sessionAccessRequested=false;message("Ajuste de acceso multimedia no disponible");}});}
        @JavascriptInterface public void listStartupSpotify(){runUi(()->spotifyConnect.listStartupDevices());}
        @JavascriptInterface public void selectStartupSpotify(String id){runUi(()->spotifyConnect.selectStartupDevice(id));}
        @JavascriptInterface public void testStartupSpotify(){runUi(()->{cancelPendingStartupMusic();if(localSpotifyEnabled())localSpotify().start(false);else spotifyConnect.playRandomTopAtStart();});}
        @JavascriptInterface public void authorizeSpotifyLocal(){runUi(()->{if(!startupForeground||!voiceStopped()){spotifyConnect.reportAutomaticStartup("Estaciona con lectura de velocidad reciente para autorizar.");return;}mainHandler.removeCallbacks(startupMusic);spotifyConnect.cancelStartup();localSpotify().authorize(()->{if(startupForeground&&pageLoaded&&odinInteractive()&&startupPrefs().getBoolean("music",true)&&!mediaStartup.done("music"))scheduleVehicleStartup();});});}
        @JavascriptInterface public void disableSpotifyLocal(){runUi(()->{localSpotify().disable();sendStartupSettings();});}
        @JavascriptInterface public void testSpotifyAutoOpen(){runUi(()->{
            if(!startupForeground||!voiceStopped()){startupOpenStatus="Estaciona y espera una lectura de velocidad para probar";sendStartupSettings();return;}
            cancelPendingStartupMusic();startupNativeTried=false;startupLocalRetryUsed=false;startSpotifyAutomatically(false);
        });}
        @JavascriptInterface public void checkRushUpdate(){runUi(()->{if(rushUpdater!=null)rushUpdater.check(true);});}
        @JavascriptInterface public void setRushAutoUpdate(boolean enabled){runUi(()->{if(rushUpdater!=null)rushUpdater.auto(enabled);});}
        @JavascriptInterface public void downloadRushUpdate(){runUi(()->{if(rushUpdater!=null)rushUpdater.download();});}
        @JavascriptInterface public void installRushUpdate(){runUi(()->{if(rushUpdater!=null)rushUpdater.install();});}
        @JavascriptInterface public void importTomtomConfig(){
            runUi(() -> {
                try{
                    Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    pick.addCategory(Intent.CATEGORY_OPENABLE);
                    pick.setType("*/*");
                    startActivityForResult(pick,TOMTOM_IMPORT_REQUEST);
                }catch(Exception e){message("No hay selector de archivos. Guarda la clave manualmente.");}
            });
        }
        @JavascriptInterface public void ready() {
            runUi(() -> {
                if(!fastBoot.released())return;
                sendSpotifyState();
                sendDockIcons();
                if (spotifyConnect != null) spotifyConnect.uiReady();
                sendObdAutoState();
                sendFastBootState();
            });
        }
        @JavascriptInterface public void spotifyClientId(String clientId) {
            runUi(() -> {String id=clientId==null?"":clientId.trim();if(id.matches("[A-Za-z0-9]{32}")&&!id.equals(spotifyConnect.localClientId())){if(spotifyLocal!=null)spotifyLocal.disable();startupPrefs().edit().putBoolean("spotifyLocal",false).apply();}spotifyConnect.configure(clientId);sendStartupSettings();});
        }
        @JavascriptInterface public void spotifyConnect() {
            runUi(() -> spotifyConnect.connect());
        }
        @JavascriptInterface public void spotifyDisconnect() {
            runUi(() -> {if(spotifyLocal!=null)spotifyLocal.disable();startupPrefs().edit().putBoolean("spotifyLocal",false).apply();spotifyConnect.disconnect();sendStartupSettings();});
        }
        @JavascriptInterface public void spotifyRefresh() {
            runUi(() -> {if(localSpotifyEnabled())localSpotify().refreshMetadata();else spotifyConnect.refreshPlayback(true);});
        }
        @JavascriptInterface public void spotifyControl(String command) {
            runUi(() -> {cancelPendingStartupMusic();if(localSpotifyEnabled())localSpotify().command(command);else if(spotifySession==null||!spotifySession.command(command))spotifyConnect.command(command);});
        }
        @JavascriptInterface public void spotifySeek(long milliseconds) {
            runUi(() -> {cancelPendingStartupMusic();if(localSpotifyEnabled())localSpotify().seek(milliseconds);else spotifyConnect.seek(milliseconds);});
        }
        @JavascriptInterface public void spotifyDevelopers() {
            runUi(() -> {
                try {
                    Intent browser = new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://developer.spotify.com/dashboard"));
                    startActivity(browser);
                } catch (Exception ex) {
                    message("No hay navegador para abrir Spotify for Developers");
                }
            });
        }
        @JavascriptInterface public void listApps() {
            runUi(() -> sendInstalledApps());
        }
        @JavascriptInterface public void launchApp(String packageName) {
            runUi(() -> openInstalledApp(packageName));
        }
        @JavascriptInterface public void open(String action) {
            runUi(() -> openRoute(action));
        }
        @JavascriptInterface public void media(String action) {
            runUi(() -> {cancelPendingStartupMusic();if(localSpotifyEnabled())localSpotify().command(action);else if(spotifySession==null||!spotifySession.command(action))mediaKey(action);});
        }
        @JavascriptInterface public void navigate(String destination) {
            runUi(() -> openMaps(destination));
        }
        @JavascriptInterface public void connectIphoneGps(String address,int port) {
            runUi(() -> {
                if(!ExternalNmeaGps.validLocalIpv4(address)||port<1024||port>65535) {
                    nmeaInfoToWeb("IP inválida: debe ser IPv4 de red Wi-Fi privada");
                    return;
                }
                if(externalNmea!=null)externalNmea.disconnect();
                lastExternalNmeaFixMs=0L;voiceGps(null);if(rushUpdater!=null)rushUpdater.speed(false,null);
                nmeaSettings().edit().putString(NMEA_HOST,address)
                    .putInt(NMEA_PORT,port).putBoolean(NMEA_ENABLED,true).commit();
                externalNmeaFixCounter=0;
                nmeaFixRecentlyReceived=false;
                connectSavedNmea();
                nmeaInfoToWeb("Conectando a GPS Metrics…"); // Compatible con GPS2IP por NMEA TCP.
            });
        }
        @JavascriptInterface public void disconnectIphoneGps() {
            runUi(() -> {
                nmeaSettings().edit().putBoolean(NMEA_ENABLED,false).commit();
                if(externalNmea!=null)externalNmea.disconnect();
                lastExternalNmeaFixMs=0L;voiceGps(null);if(rushUpdater!=null)rushUpdater.speed(false,null);
                nmeaFixRecentlyReceived=false;
                nmeaInfoToWeb("GPS del iPhone desactivado");
            });
        }
        @JavascriptInterface public void getIphoneGpsSettings() {
            runUi(() -> nmeaInfoToWeb(nmeaSettings().getBoolean(NMEA_ENABLED,false) ?
                (externalNmea!=null&&externalNmea.isActive()?coreNmeaStatus:"Configurado · conexión automática pendiente") : "GPS iPhone no conectado"));
        }
        // Edificios reales de OpenStreetMap, sin WebGL ni CORS en file://.
        // La consulta se ejecuta en un executor independiente del navegador.
        @JavascriptInterface public void fetch3dBuildings(double lat,double lon,int radius,int requestId) {
            buildingData3D.request(lat,lon,radius,requestId,(id,result) ->
                javascript("if(window.rush3dBuildings)window.rush3dBuildings("+id+
                    ","+result.toString()+");"));
        }
        @JavascriptInterface public boolean offlineMapAvailable(){
            return offlineChile!=null&&offlineChile.available();
        }
        @JavascriptInterface public boolean offlineMapReady(){
            return offlineChile!=null&&offlineChile.ready();
        }
        @JavascriptInterface public boolean hasValidatedInternet(){
            try {
                ConnectivityManager cm=(ConnectivityManager)
                    getSystemService(CONNECTIVITY_SERVICE);
                if(cm==null)return false;
                if(Build.VERSION.SDK_INT>=23){
                    android.net.Network n=cm.getActiveNetwork();
                    NetworkCapabilities caps=n!=null?cm.getNetworkCapabilities(n):null;
                    return caps!=null &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                }
                NetworkInfo info=cm.getActiveNetworkInfo();
                return info!=null&&info.isConnected();
            }catch(Exception ex){return false;}
        }
        @JavascriptInterface public void askGps() {
            runUi(() -> { gpsRequested = true; startGps(); });
        }
        @JavascriptInterface public void restartHomeGps() {
            runUi(() -> {
                gpsRequested=true;
                if(locationManager!=null) {
                    try{locationManager.removeUpdates(MainActivity.this);}
                    catch(SecurityException ignored){}
                }
                gpsRegistered=false;
                gpsRegisteredMs=android.os.SystemClock.elapsedRealtime();
                lastGpsRestartMs=gpsRegisteredMs;
                sendGpsStatus("Reiniciando GPS del Inicio…");
                startGps();
            });
        }
        @JavascriptInterface public void startWeatherGps() {
            runUi(() -> { weatherGpsActive = true; startGps(); });
        }
        @JavascriptInterface public void stopWeatherGps() {
            runUi(() -> {
                weatherGpsActive = false;
                if (!gpsTrackingEnabled() && locationManager != null) {
                    try { locationManager.removeUpdates(MainActivity.this); }
                    catch (SecurityException ignored) { }
                    gpsRegistered=false;
                }
            });
        }
        @JavascriptInterface public void startMapGps() {
            runUi(() -> { mapGpsActive=true; startGps(); });
        }
        @JavascriptInterface public void restartMapGps() {
            runUi(() -> {
                if(!mapGpsActive)return;
                if(locationManager!=null){
                    try{locationManager.removeUpdates(MainActivity.this);}
                    catch(SecurityException ignored){}
                }
                gpsRegistered=false;
                lastGpsRestartMs=android.os.SystemClock.elapsedRealtime();
                sendGpsStatus("Reactivando recepción GPS…");
                startGps();
            });
        }
        @JavascriptInterface public void stopMapGps() {
            runUi(() -> {
                mapGpsActive=false;
                if(!gpsTrackingEnabled())stopGpsWatchdog();
                if(!gpsTrackingEnabled()&&locationManager!=null) {
                    try{locationManager.removeUpdates(MainActivity.this);}
                    catch(SecurityException ignored){}
                    gpsRegistered=false;
                }
            });
        }
        @JavascriptInterface public void searchNav(String text) {
            searchNavigationDestination(text);
        }
        @JavascriptInterface public void searchNavNear(String text,double lat,double lon) {
            searchNavigationDestination(text,lat,lon);
        }
        @JavascriptInterface public void suggestNav(String text, double biasLat,
                                                     double biasLon, int requestId) {
            suggestNavigationDestination(text,biasLat,biasLon,requestId);
        }
        @JavascriptInterface public void speakNavigation(String message) {
            runUi(() -> speakNavigationInternal(message));
        }
        @JavascriptInterface public void speakRushManeuver(String type,String modifier,double meters){
            runUi(()->speakNavigationManeuver(type,modifier,meters));
        }
        @JavascriptInterface public void importWazeVoicePack(String key){runUi(()->selectWazePack(key));}
        @JavascriptInterface public boolean wazeVoicePackReady(){return wazeReady();}
        @JavascriptInterface public void refreshWazeEarly(){runUi(()->wazeEarlyState());}
        @JavascriptInterface public void setWazeEarly(boolean enabled){runUi(()->MainActivity.this.setWazeEarly(enabled));}
        @JavascriptInterface public void previewWazeEarly(boolean far){runUi(()->MainActivity.this.previewWazeEarly(far));}
        @JavascriptInterface public void speakWazeEarly(String type,String modifier,double meters){runUi(()->MainActivity.this.speakWazeEarly(type,modifier,meters));}
        @JavascriptInterface public void previewWazeVoice(String name){runUi(()->{if(!voiceStopped()||!wazeReady()||!RushWazePack.ALLOWED.contains(name))return;stopNavigationSpeechInternal();RushOfflineVoice voice=offlineNavigationVoice();voice.setWazePack(true,wazeRoot(),wazeId());voice.playWaze(name);});}
        @JavascriptInterface public void importHumanVoicePack(){runUi(()->openHumanVoiceImport());}
        @JavascriptInterface public boolean humanVoicePackReady(){return humanVoiceReady();}
        @JavascriptInterface public void configureNavigationVoice(String mode,int volume,boolean duck){runUi(()->configureNavigationVoiceInternal(mode,volume,duck));}
        @JavascriptInterface public void speakRushPro(String type,String modifier,double meters,String phrase){runUi(()->speakRushProInternal(type,modifier,meters,phrase));}
        @JavascriptInterface public void testNavigationVoicePro(){runUi(()->{if(!voiceStopped())return;stopNavigationSpeechInternal();if("android".equals(navVoiceMode)&&navSpeechReady&&navSpeechLocal)playNavigationSpeech("Prueba de voz de Rush. En doscientos metros, gira a la derecha hacia Avenida Colón.");else offlineNavigationVoice().playLegacy("prueba de voz");});}
        @JavascriptInterface public void testAndroidTts(){
            runUi(()->{stopNavigationSpeechInternal();
                if(!voiceStopped())return;
                if(navSpeech!=null){++navSpeechInitGeneration;navSpeech.shutdown();navSpeech=null;navSpeechReady=false;navSpeechLocal=false;}
                speakAndroidSpeechInternal("Prueba de voz Android.");
            });
        }
        @JavascriptInterface public void testAudioBeep(){
            runUi(() -> testNavigationTone());
        }
        @JavascriptInterface public void diagnoseAudio(){
            runUi(() -> diagnoseNavigationAudio());
        }
        @JavascriptInterface public void openTtsSettings() {
            runUi(() -> {
                try {
                    startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
                } catch(Exception missing) {
                    try {startActivity(new Intent(Settings.ACTION_SETTINGS));}
                    catch(Exception ignored) {message("No se pueden abrir los ajustes de voz.");}
                }
            });
        }
        @JavascriptInterface public void stopNavigationSpeech() {
            runUi(() -> stopNavigationSpeechInternal());
        }
        @JavascriptInterface public void routeNav(double lat1,double lon1,double lat2,double lon2) {
            fetchNavigationRoute(lat1,lon1,lat2,lon2);
        }
        @JavascriptInterface public String pollHomeSearch(int requestId){return MainActivity.this.pollHomeSearch(requestId);}
        @JavascriptInterface public String installedRushVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}
        @JavascriptInterface public void cancelHomeSearch(int requestId){MainActivity.this.cancelHomeSearch(requestId);}
        @JavascriptInterface public void searchHomePro(String query,double lat,double lon,String key,int requestId,boolean predictive) {
            MainActivity.this.searchHomePro(query,lat,lon,key,requestId,predictive);
        }
        @JavascriptInterface public void suggestHomeNav(String query,double lat,double lon,int requestId) {
            suggestHomeNavigationDestination(query,lat,lon,requestId);
        }
        @JavascriptInterface public void searchHomeNav(String query,double lat,double lon,int requestId) {
            MainActivity.this.searchHomePro(query,lat,lon,"",requestId,false);
        }
        @JavascriptInterface public void routeHomeNav(double aLat,double aLon,
                        double bLat,double bLon,int requestId) {
            if(requestId>0)fetchNavigationRoute(aLat,aLon,bLat,bLon,true,requestId);
        }
        @JavascriptInterface public void routeHomeNavAdvanced(double aLat,double aLon,
                double bLat,double bLon,String apiKey,boolean avoidTolls,
                boolean avoidMotorways,boolean avoidUnpaved,int requestId){
            if(requestId>0)fetchAdvancedHomeRoute(aLat,aLon,bLat,bLon,
                apiKey,avoidTolls,avoidMotorways,avoidUnpaved,requestId);
        }
        @JavascriptInterface public synchronized void quoteHomeTraffic(double aLat,double aLon,double bLat,double bLon,String key,boolean tolls,boolean motorways,boolean unpaved,int requestId,int heading){
            long now=android.os.SystemClock.elapsedRealtime();
            if(requestId<=0||heading < -1||heading>=360||!validCoord(aLat,aLon)||!validCoord(bLat,bLon)||key==null||!key.matches("[A-Za-z0-9_-]{12,128}")||localRouteRequired()||(lastTrafficQuoteAt>0&&now-lastTrafficQuoteAt<300000L)){
                navReplyWithRequest("rushHomeTrafficQuote",navError("Consulta no disponible o limitada."),requestId);return;
            }
            lastTrafficQuoteAt=now;
            trafficQuoteExecutor.execute(()->{
                try{
                    JSONObject quote=normalizedTomTomRoutes(retrieveTomTomTrafficRoute(aLat,aLon,bLat,bLon,key,tolls,motorways,unpaved,heading));
                    navReplyWithRequest("rushHomeTrafficQuote",quote,requestId);
                }catch(Exception ignored){navReplyWithRequest("rushHomeTrafficQuote",navError("Tráfico no actualizado."),requestId);}
            });
        }
        @JavascriptInterface public void routeHomeDirected(double aLat,double aLon,double bLat,double bLon,String key,boolean tolls,boolean motorways,boolean unpaved,int requestId,int heading){
            if(requestId>0&&heading>=-1&&heading<360)fetchAdvancedHomeRoute(aLat,aLon,bLat,bLon,key,tolls,motorways,unpaved,requestId,heading);
        }
        @JavascriptInterface public void openWazeDestination(double lat,double lon) {
            runUi(()->{
                if(!validCoord(lat,lon)){
                    message("Elige un destino antes de abrir Waze.");return;
                }
                try {
                    Intent installed=getPackageManager()
                        .getLaunchIntentForPackage("com.waze");
                    if(installed==null){
                        message("Waze no está instalado en el Carlinkit. "+
                            "Úsalo en tu iPhone mediante CarPlay si está disponible.");
                        return;
                    }
                    String location=String.format(Locale.US,"%.6f,%.6f",lat,lon);
                    Intent navigate=new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://waze.com/ul?ll="+location+
                            "&navigate=yes&utm_source=rush_launcher"));
                    navigate.setPackage("com.waze");
                    startActivity(navigate);
                }catch(Exception ex){
                    message("No fue posible abrir Waze: "+ex.getClass().getSimpleName());
                }
            });
        }
        @JavascriptInterface public void getWeather(double latitude, double longitude) {
            runUi(() -> fetchWeather(latitude, longitude));
        }
        @JavascriptInterface public void calibrateObdLights(int step){
            runUi(() -> {
                if(!bluetoothAvailable()||obdReader==null)return;
                obdReader.requestLightCalibration(step);
            });
        }
        @JavascriptInterface public void selectObdLightsSignal(
                String id,int index,int mask,int whenOn){
            runUi(() -> {
                if(obdReader==null||
                   !obdReader.isLightCandidate(id,index,mask,whenOn)){
                    JSONObject error=new JSONObject();
                    try{
                        error.put("kind","error");
                        error.put("message","Calibra OFF/ON/OFF/ON antes de seleccionar la señal.");
                    }catch(Exception ignored){}
                    javascript("if(window.rushLightCanEvent)window.rushLightCanEvent("+
                        error.toString()+");");
                    return;
                }
                saveLightCanProfile(new LightCanMonitor.Profile(id,index,mask,whenOn));
            });
        }
        @JavascriptInterface public void clearObdLightsSignal(){
            runUi(() -> saveLightCanProfile(null));
        }
        @JavascriptInterface public void getObdLightsSignal(){
            runUi(() -> sendLightCanProfile());
        }
        @JavascriptInterface public void calibrateObdSignal(String target,int step){
            runUi(() -> {
                if(!validLightTarget(target)||!bluetoothAvailable()||obdReader==null)
                    return;
                obdReader.requestLightCalibration(target,step);
            });
        }
        @JavascriptInterface public void selectObdSignal(String target,String id,
                    int index,int mask,int whenOn,boolean pulse){
            runUi(() -> {
                if(!validLightTarget(target)||obdReader==null||
                    !obdReader.isLightCandidate(target,id,index,mask,whenOn,pulse)){
                    JSONObject error=new JSONObject();
                    try{
                        error.put("kind","error");error.put("target",target);
                        error.put("message","Registra las cuatro fases y elige una señal CAN válida.");
                    }catch(Exception ignored){}
                    javascript("if(window.rushLightCanEvent)window.rushLightCanEvent("+
                        error.toString()+");");
                    return;
                }
                saveLightCanProfile(target,
                    new LightCanMonitor.Profile(id,index,mask,whenOn,pulse));
            });
        }
        @JavascriptInterface public void clearObdSignal(String target){
            runUi(() -> saveLightCanProfile(target,null));
        }
        @JavascriptInterface public void getObdSignals(){
            runUi(() -> sendLightCanProfiles());
        }
        @JavascriptInterface public void scanRushObdDiagnostics(){
            runUi(()->{
                if(obdReader==null || !bluetoothAvailable()){
                    javascript("if(window.rushDiagnosticEvent)window.rushDiagnosticEvent("+
                        "{\"kind\":\"error\",\"message\":\"Conecta el ELM327 primero\"});");
                    return;
                }
                obdReader.requestDiagnosticScan();
            });
        }
        @JavascriptInterface public void saveRushDiagnosticCsv(String content){
            runUi(()->startDiagnosticCsvExport(content));
        }
        @JavascriptInterface public void requestObdDevices() {
            runUi(() -> showPairedObd());
        }
        @JavascriptInterface public void connectObd(String mac) {
            runUi(() -> {
                if (!bluetoothAvailable() || !BluetoothAdapter.checkBluetoothAddress(mac)) return;
                obdSettings().edit().putString(OBD_MAC,mac)
                        .putBoolean(OBD_AUTOMATIC,true).commit();
                obdReader.connect(mac);
                sendObdAutoState();
            });
        }
        @JavascriptInterface public void disconnectObd() {
            runUi(() -> {
                obdSettings().edit().putBoolean(OBD_AUTOMATIC,false).commit();
                mainHandler.removeCallbacks(obdAutoPoll);
                obdReader.disconnect();
                sendObdAutoState();
            });
        }
        @JavascriptInterface public void setObdAutoConnect(boolean enabled) {
            runUi(() -> {
                obdSettings().edit().putBoolean(OBD_AUTOMATIC, enabled).commit();
                sendObdAutoState();
                if (enabled) scheduleObdAuto(true);
                else mainHandler.removeCallbacks(obdAutoPoll);
            });
        }
        @JavascriptInterface public void bluetoothSettings() {
            runUi(() -> openBluetoothSettings());
        }
    }
}
