package cl.rush.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Only accepts stable releases from the project's fixed repository and the installed certificate. */
final class RushUpdater {
    private static final String REPO="jdelgado697/RushLauncher-Toyota-Rush";
    private static final String ROOT="https://github.com/"+REPO+"/releases/download/";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases?per_page=20";
    private static final String PACKAGE="cl.rush.launcher.ota";
    private static final long MAX=650L*1024*1024;
    private final Activity activity;
    private final SharedPreferences prefs;
    private final DownloadManager manager;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    interface Listener {void state(JSONObject data);}
    private final Listener listener;
    private final long installed;
    private volatile boolean active=false,closed=false;
    private boolean checking=false,verifying=false,ready=false,auto,directRunning=false;
    private static final long DIRECT=-2L;
    private long directRetryAt=0;
    private long lastCheck=-600000,job=-1,gpsAt,ecuAt;
    private Double gpsSpeed,ecuSpeed;
    private JSONObject candidate;
    private String message="Rush Update Center listo";
    private int percent=0;
    private AlertDialog dialog;
    private final Runnable pulse=new Runnable(){public void run(){
        if(!active||closed)return;
        if(job==DIRECT){if(!directRunning&&!verifying&&!ready&&SystemClock.elapsedRealtime()>=directRetryAt)startDirect();else emit();}
        else if(job>=0)poll();else if(auto&&!checking&&SystemClock.elapsedRealtime()-lastCheck>=300000)check(false);
        ui.postDelayed(this,3000);
    }};
    RushUpdater(Activity a,Listener l){
        activity=a;listener=l;manager=(DownloadManager)a.getSystemService(Context.DOWNLOAD_SERVICE);
        prefs=a.getSharedPreferences("rush_ota",Context.MODE_PRIVATE);
        auto=prefs.getBoolean("auto",true);
        long code=0;try{code=version(a.getPackageManager().getPackageInfo(a.getPackageName(),0));}catch(Exception ignored){}
        installed=code;
        try{candidate=new JSONObject(prefs.getString("candidate","{}"));if(!valid(candidate))candidate=null;}catch(Exception ignored){}
        job=prefs.getLong("job",-1);
        if(job>=0){try{manager.remove(job);}catch(Exception ignored){}job=DIRECT;}
        if(candidate==null||candidate.optLong("versionCode")<=installed){
            if(job>=0)try{manager.remove(job);}catch(Exception ignored){}
            File old=file();if(old!=null&&old.isFile())old.delete();
            job=-1;candidate=null;persist();
        }
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private boolean stable(){return PACKAGE.equals(activity.getPackageName());}
    void resume(){
        if(closed)return;active=true;ui.removeCallbacks(pulse);ui.postDelayed(pulse,2500);emit();
        if(auto&&candidate!=null&&job==-1&&!checking&&candidate.optLong("versionCode")>installed)download();
    }
    void pause(){active=false;ui.removeCallbacks(pulse);if(dialog!=null){dialog.dismiss();dialog=null;}}
    void close(){pause();closed=true;worker.shutdownNow();}
    void speed(boolean ecu,Double kmh){speedAt(ecu,kmh,SystemClock.elapsedRealtime());}
    void speedAt(boolean ecu,Double kmh,long at){
        ui.post(()->{
            long now=SystemClock.elapsedRealtime();
            Double v=kmh!=null&&Double.isFinite(kmh)&&kmh>=0&&kmh<300?kmh:null;
            if(ecu){ecuSpeed=v;ecuAt=v==null||at<=0||at>now?0:at;}
            else{gpsSpeed=v;gpsAt=v==null||at<=0||at>now?0:at;}
        });
    }
    private boolean stopped(){
        long now=SystemClock.elapsedRealtime();
        boolean e=GpsPrecision.recentSample(ecuAt,now,12000)&&ecuSpeed!=null;
        boolean g=GpsPrecision.recentSample(gpsAt,now,6000)&&gpsSpeed!=null;
        return (e||g)&&(!e||ecuSpeed<=1.0)&&(!g||gpsSpeed<=1.0);
    }
    void auto(boolean on){auto=on;prefs.edit().putBoolean("auto",on).apply();emit();if(on)check(true);}
    void check(boolean manual){
        if(closed||checking||job!=-1)return;
        if(!stable()){message="Edición de prueba: configura la firma permanente para recibir OTA.";emit();return;}
        checking=true;lastCheck=SystemClock.elapsedRealtime();message="Consultando GitHub…";emit();
        worker.execute(()->{
            JSONObject found=null;String error=null;int manifestErrors=0;
            try{
                JSONArray releases=new JSONArray(read(API,3_000_000));
                java.util.ArrayList<String> tags=new java.util.ArrayList<>();
                java.util.HashMap<String,String> manifests=new java.util.HashMap<>();
                for(int i=0;i<releases.length();i++){
                    JSONObject release=releases.optJSONObject(i);
                    if(release==null||release.optBoolean("draft")||release.optBoolean("prerelease"))continue;
                    String tag=release.optString("tag_name");
                    if(!RushReleasePolicy.validTag(tag))continue;
                    JSONArray assets=release.optJSONArray("assets");if(assets==null)continue;
                    for(int j=0;j<assets.length();j++){
                        JSONObject a=assets.optJSONObject(j);if(a==null||!"rush-ota.json".equals(a.optString("name")))continue;
                        String url=a.optString("browser_download_url");
                        if(!url.equals(ROOT+tag+"/rush-ota.json"))continue;
                        if(!manifests.containsKey(tag)){tags.add(tag);manifests.put(tag,url);}
                    }
                }
                tags.sort((a,b)->RushReleasePolicy.compare(b,a));
                String currentVersion="";try{currentVersion=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;}catch(Exception ignored){}
                // The installed APK uses the -RushOTA suffix; tags do not.
                currentVersion=currentVersion==null?"":currentVersion.replaceFirst("-RushOTA$","");
                int queries=0;
                for(String tag:tags){
                    if(closed||Thread.currentThread().isInterrupted())return;
                    if(RushReleasePolicy.validTag("v"+currentVersion+"-ota")&&RushReleasePolicy.compare(tag,"v"+currentVersion+"-ota")<=0)continue;
                    if(queries++>=5){manifestErrors++;break;}
                    try{
                        JSONObject m=new JSONObject(read(manifests.get(tag),20000));
                        if(!valid(m)||!m.optString("apkUrl").startsWith(ROOT+tag+"/")){manifestErrors++;continue;}
                        if(m.optLong("versionCode")>installed&&(found==null||m.optLong("versionCode")>found.optLong("versionCode")))found=m;
                    }catch(Exception e){manifestErrors++;}
                    // Descending semantic version, all later tags are older. Never let one
                    // inaccessible historical manifest invalidate a confirmed newer release.
                    if(found!=null)break;
                }
            }catch(Exception e){error="No se pudo consultar GitHub; se reintentará al iniciar o en 5 min.";}
            final JSONObject result=found;final String problem=error;final boolean incomplete=manifestErrors>0;
            ui.post(()->{
                checking=false;if(closed)return;
                if(problem!=null){message=problem;emit();return;}
                if(result==null&&incomplete){message="Consulta OTA parcial; no se pudo confirmar una versión nueva. Se conserva la anterior.";emit();return;}
                candidate=result;persist();
                message=candidate==null?"Rush Launcher está actualizado.":"Nueva versión "+candidate.optString("versionName")+" disponible"+(incomplete?" · consulta parcial":"");
                emit();if(auto&&candidate!=null&&active)download();
            });
        });
    }
    private boolean valid(JSONObject m){
        if(m==null||!PACKAGE.equals(m.optString("packageName")))return false;
        long code=m.optLong("versionCode",0),size=m.optLong("size",0);
        String ver=m.optString("versionName"),sha=m.optString("sha256"),url=m.optString("apkUrl");
        return code>0&&size>0&&size<=MAX&&ver.matches("[0-9]+\\.[0-9]+\\.[0-9]+")&&sha.matches("[a-fA-F0-9]{64}")
            &&url.equals(ROOT+"v"+ver+"-ota/RushLauncher-"+ver+"-OTA-Chile-Offline.apk");
    }
    private static String read(String address,int max)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent","RushLauncher-OTA");c.setRequestProperty("Accept","application/json");
        try{
            if(c.getResponseCode()!=200||!"https".equals(c.getURL().getProtocol()))throw new IOException("HTTP");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("Too large");out.write(b,0,n);}
                return new String(out.toByteArray(),StandardCharsets.UTF_8);
            }
        }finally{c.disconnect();}
    }
    private File file(){
        File base=activity.getFilesDir();
        if(base==null||candidate==null)return null;
        return new File(base,"rush-updates/rush-"+candidate.optLong("versionCode")+".apk");
    }
    void download(){
        if(!stable()||closed||candidate==null||job!=-1||checking||!valid(candidate))return;
        // Use private internal storage and HTTPS directly; avoid OEM DownloadManager paths.
        switchDirect();
    }
    private boolean spaceAvailable(File f,long total){
        File dir=f.getParentFile();
        if(dir==null||!dir.isDirectory())return false;
        long remaining=Math.max(0,total-(f.isFile()?f.length():0));
        long available=new android.os.StatFs(dir.getAbsolutePath()).getAvailableBytes();
        return available>=remaining+100L*1024*1024;
    }
    private boolean wifi(){
        try{
            android.net.ConnectivityManager cm=(android.net.ConnectivityManager)activity.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network n=cm==null?null:cm.getActiveNetwork();
            android.net.NetworkCapabilities caps=n==null?null:cm.getNetworkCapabilities(n);
            return caps!=null&&caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        }catch(Exception e){return false;}
    }
    private void switchDirect(){
        if(job>=0)try{manager.remove(job);}catch(Exception ignored){}
        job=DIRECT;ready=false;verifying=false;percent=0;directRetryAt=0;persist();emit();
        if(active)startDirect();
    }
    private void startDirect(){
        if(!active||closed||directRunning||job!=DIRECT||candidate==null||ready||verifying)return;
        if(!wifi()){message="Esperando red Wi-Fi para descargar actualización.";directRetryAt=SystemClock.elapsedRealtime()+10000;emit();return;}
        final File f=file();final JSONObject m=candidate;
        if(f==null){message="Almacenamiento Android no disponible.";directRetryAt=SystemClock.elapsedRealtime()+30000;emit();return;}
        try{
            if(!f.getParentFile().exists()&&!f.getParentFile().mkdirs())throw new IOException("Directory");
            if(!spaceAvailable(f,m.optLong("size"))){message="Espacio insuficiente para continuar la descarga.";directRetryAt=SystemClock.elapsedRealtime()+30000;emit();return;}
        }catch(Exception e){message="Error de almacenamiento: "+e.getClass().getSimpleName();directRetryAt=SystemClock.elapsedRealtime()+30000;emit();return;}
        directRunning=true;message="Descarga HTTPS directa por Wi-Fi…";emit();
        worker.execute(()->{
            String problem=null;boolean done=false;
            HttpURLConnection conn=null;
            try{
                long total=m.optLong("size");
                long offset=f.exists()?f.length():0;
                if(offset>total){if(!f.delete())throw new IOException("Old file");offset=0;}
                if(offset==total){done=true;}
                else{
                    URL url=new URL(m.optString("apkUrl"));
                    for(int redirects=0;;redirects++){
                        if(!"https".equalsIgnoreCase(url.getProtocol())||redirects>6)throw new IOException("HTTPS redirect");
                        conn=(HttpURLConnection)url.openConnection();
                        conn.setConnectTimeout(12000);conn.setReadTimeout(20000);conn.setInstanceFollowRedirects(false);
                        conn.setRequestProperty("User-Agent","RushLauncher-OTA");
                        conn.setRequestProperty("Accept-Encoding","identity");
                        if(offset>0)conn.setRequestProperty("Range","bytes="+offset+"-");
                        int status=conn.getResponseCode();
                        if(status>=300&&status<400){
                            String next=conn.getHeaderField("Location");
                            conn.disconnect();conn=null;
                            if(next==null)throw new IOException("Missing redirect");
                            url=new URL(url,next);continue;
                        }
                        if(status==206){
                            String range=conn.getHeaderField("Content-Range");
                            if(offset<=0||range==null||!range.startsWith("bytes "+offset+"-")||!range.endsWith("/"+total))throw new IOException("Invalid range");
                        }else if(status==200){offset=0;}
                        else throw new IOException("HTTP "+status);
                        break;
                    }
                    long last=0;
                    try(InputStream in=new BufferedInputStream(conn.getInputStream());OutputStream out=new BufferedOutputStream(new FileOutputStream(f,offset>0))){
                        byte[] buf=new byte[65536];int n;long received=offset;
                        while((n=in.read(buf))!=-1){
                            if(closed||!active||Thread.currentThread().isInterrupted()||!wifi())throw new InterruptedIOException("Pausa Wi-Fi");
                            if(received+n>total)throw new IOException("Unexpected length");
                            out.write(buf,0,n);received+=n;
                            long now=SystemClock.elapsedRealtime();
                            if(now-last>=700){last=now;final int p=(int)(100.0*received/total);ui.post(()->{if(job==DIRECT&&!closed){percent=p;message="Descargando por HTTPS "+p+" %";emit();}});}
                        }
                    }
                    done=f.length()==total;
                    if(!done)throw new IOException("Incomplete transfer");
                }
            }catch(Exception e){problem=e instanceof InterruptedIOException?"Descarga pausada; se reanudará con Wi-Fi.":"Descarga interrumpida ("+e.getClass().getSimpleName()+"); reintento automático.";}
            finally{if(conn!=null)conn.disconnect();}
            final boolean complete=done;final String error=problem;
            ui.post(()->{
                directRunning=false;if(closed||job!=DIRECT)return;
                if(complete){percent=100;verify();}
                else{message=error;directRetryAt=SystemClock.elapsedRealtime()+15000;emit();}
            });
        });
    }
    private void persist(){
        prefs.edit().putString("candidate",candidate==null?"{}":candidate.toString()).putLong("job",job).apply();
    }
    private void poll(){
        if(verifying||ready){emit();return;}
        try(Cursor c=manager.query(new DownloadManager.Query().setFilterById(job))){
            if(c==null||!c.moveToFirst()){switchDirect();return;}
            int status=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            percent=total>0?(int)Math.min(100,Math.max(0,100.0*done/total)):0;
            if(status==DownloadManager.STATUS_SUCCESSFUL){verify();return;}
            if(status==DownloadManager.STATUS_FAILED){switchDirect();return;}
            message=status==DownloadManager.STATUS_PAUSED||status==DownloadManager.STATUS_PENDING?"Esperando Wi-Fi / descarga reanudable":"Descargando "+percent+" %";emit();
        }catch(Exception e){switchDirect();}
    }
    private void fail(String why){
        if(job>=0)try{manager.remove(job);}catch(Exception ignored){}
        File rejected=file();if(rejected!=null&&rejected.isFile())rejected.delete();
        job=-1;ready=false;verifying=false;candidate=null;percent=0;lastCheck=SystemClock.elapsedRealtime();message=why;persist();emit();
    }
    private void verify(){
        verifying=true;message="Verificando integridad y firma…";emit();
        final File f=file();final JSONObject m=candidate;
        worker.execute(()->{
            boolean ok=false;String issue="desconocido";String stage="archivo";
            try{
                if(f==null||m==null||!f.isFile())throw new IOException("Archivo no encontrado");
                if(f.length()!=m.optLong("size"))throw new IOException("Tamaño "+f.length()+" / "+m.optLong("size")+" bytes");
                stage="SHA-256";
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();md.update(b,0,n);}}
                StringBuilder hex=new StringBuilder();for(byte x:md.digest())hex.append(String.format(java.util.Locale.US,"%02x",x&255));
                if(!hex.toString().equalsIgnoreCase(m.optString("sha256")))throw new IOException("Huella SHA-256 distinta del manifiesto");
                stage="paquete y versión";
                PackageManager pm=activity.getPackageManager();
                int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
                PackageInfo apk=pm.getPackageArchiveInfo(f.getAbsolutePath(),flags),current=pm.getPackageInfo(activity.getPackageName(),flags);
                // A few OEM PackageManagers return null for modern signing metadata.
                // Retry the legacy API only when modern metadata is unavailable.
                if(apk==null||signatures(apk)==null||signatures(current)==null){
                    apk=pm.getPackageArchiveInfo(f.getAbsolutePath(),PackageManager.GET_SIGNATURES);
                    current=pm.getPackageInfo(activity.getPackageName(),PackageManager.GET_SIGNATURES);
                }
                if(apk==null)throw new IOException("Android no pudo analizar APK");
                if(!activity.getPackageName().equals(apk.packageName))throw new IOException("Paquete distinto: "+apk.packageName);
                if(version(apk)!=m.optLong("versionCode")||version(apk)<=installed)throw new IOException("Versión APK "+version(apk)+", esperada "+m.optLong("versionCode")+", instalada "+installed);
                stage="certificado";
                Signature[] a=signatures(apk),b=signatures(current);
                if(a==null||b==null||a.length==0||b.length==0)throw new IOException("Android no devolvió certificados");
                if(!new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))throw new IOException("Certificado distinto de la aplicación instalada");
                ok=true;
            }catch(Exception e){issue=stage+": "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
            final boolean verified=ok;final String reason=issue;
            ui.post(()->{if(closed)return;verifying=false;if(!verified){fail("APK rechazada · "+reason);return;}ready=true;percent=100;message="SHA-256, paquete, versión y certificado verificados. Instala estacionado.";emit();});
        });
    }
    @SuppressWarnings("deprecation")
    private static Signature[] signatures(PackageInfo p){
        if(p==null)return null;
        if(Build.VERSION.SDK_INT>=28&&p.signingInfo!=null){Signature[] modern=p.signingInfo.getApkContentsSigners();if(modern!=null&&modern.length>0)return modern;}
        return p.signatures;
    }
    void install(){
        if(!active||!ready||closed||dialog!=null)return;
        if(!stopped()){message="Instala solo estacionado, con velocidad GPS u OBD reciente de 0 km/h.";emit();return;}
        dialog=new AlertDialog.Builder(activity).setTitle("Instalar actualización Rush")
            .setMessage("Confirma que el vehículo está estacionado. Android puede solicitar permiso de instalación y reiniciar Rush.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Estoy estacionado",(d,w)->{
                if(!stopped()||!active)return;
                try{
                    if(!activity.getPackageManager().canRequestPackageInstalls()){
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));
                        message="Autoriza instalar desde Rush y vuelve a pulsar Instalar.";emit();return;
                    }
                    File f=file();if(f==null||!f.exists()){fail("APK ya no disponible");return;}
                    Uri uri=FileProvider.getUriForFile(activity,activity.getPackageName()+".rushupdates",f);
                    Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    activity.startActivity(i);
                }catch(Exception ex){message="Android no abrió el instalador. Revisa permisos.";emit();}
            }).create();
        dialog.setOnDismissListener(d->dialog=null);dialog.show();
    }
    private void emit(){
        if(closed)return;
        try{
            JSONObject o=new JSONObject();o.put("message",message);o.put("auto",auto);o.put("progress",percent);
            o.put("downloading",job!=-1);o.put("canDownload",candidate!=null&&job==-1&&!checking);
            o.put("canInstall",ready);o.put("version",installed);o.put("stable",stable());listener.state(o);
        }catch(Exception ignored){}
    }
}
