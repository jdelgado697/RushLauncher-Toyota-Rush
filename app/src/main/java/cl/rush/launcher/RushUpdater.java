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
    private boolean active=false,closed=false,checking=false,verifying=false,ready=false,auto;
    private long lastCheck=-600000,job=-1,gpsAt,ecuAt;
    private Double gpsSpeed,ecuSpeed;
    private JSONObject candidate;
    private String message="Rush Update Center listo";
    private int percent=0;
    private AlertDialog dialog;
    private final Runnable pulse=new Runnable(){public void run(){
        if(!active||closed)return;
        if(job>=0)poll();else if(auto&&!checking&&SystemClock.elapsedRealtime()-lastCheck>=300000)check(false);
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
        if(candidate==null||candidate.optLong("versionCode")<=installed){
            if(job>=0)try{manager.remove(job);}catch(Exception ignored){}
            job=-1;candidate=null;persist();
        }
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private boolean stable(){return PACKAGE.equals(activity.getPackageName());}
    void resume(){
        if(closed)return;active=true;ui.removeCallbacks(pulse);ui.postDelayed(pulse,2500);emit();
        if(auto&&candidate!=null&&job<0&&!checking&&candidate.optLong("versionCode")>installed)download();
    }
    void pause(){active=false;ui.removeCallbacks(pulse);if(dialog!=null){dialog.dismiss();dialog=null;}}
    void close(){pause();closed=true;worker.shutdownNow();}
    void speed(boolean ecu,Double kmh){
        ui.post(()->{
            long now=SystemClock.elapsedRealtime();
            Double v=kmh!=null&&Double.isFinite(kmh)&&kmh>=0&&kmh<300?kmh:null;
            if(ecu){ecuSpeed=v;ecuAt=v==null?0:now;}
            else{gpsSpeed=v;gpsAt=v==null?0:now;}
        });
    }
    private boolean stopped(){
        long now=SystemClock.elapsedRealtime();
        boolean e=ecuAt>0&&now-ecuAt<12000&&ecuSpeed!=null;
        boolean g=gpsAt>0&&now-gpsAt<6000&&gpsSpeed!=null;
        return (e||g)&&(!e||ecuSpeed<=1.0)&&(!g||gpsSpeed<=1.0);
    }
    void auto(boolean on){auto=on;prefs.edit().putBoolean("auto",on).apply();emit();if(on)check(true);}
    void check(boolean manual){
        if(closed||checking||job>=0)return;
        if(!stable()){message="Edición de prueba: configura la firma permanente para recibir OTA.";emit();return;}
        checking=true;lastCheck=SystemClock.elapsedRealtime();message="Consultando GitHub…";emit();
        worker.execute(()->{
            JSONObject found=null;String error=null;
            try{
                JSONArray releases=new JSONArray(read(API,3_000_000));
                for(int i=0;i<releases.length();i++){
                    JSONObject release=releases.optJSONObject(i);
                    if(release==null||release.optBoolean("draft")||release.optBoolean("prerelease"))continue;
                    String tag=release.optString("tag_name");
                    if(!tag.matches("v[0-9]+\\.[0-9]+\\.[0-9]+-ota"))continue;
                    JSONArray assets=release.optJSONArray("assets");if(assets==null)continue;
                    for(int j=0;j<assets.length();j++){
                        JSONObject a=assets.optJSONObject(j);if(a==null||!"rush-ota.json".equals(a.optString("name")))continue;
                        String url=a.optString("browser_download_url");
                        if(!url.equals(ROOT+tag+"/rush-ota.json"))continue;
                        JSONObject m=new JSONObject(read(url,20000));
                        if(valid(m)&&m.optString("apkUrl").startsWith(ROOT+tag+"/")&&m.optLong("versionCode")>installed
                          &&(found==null||m.optLong("versionCode")>found.optLong("versionCode")))found=m;
                    }
                }
            }catch(Exception e){error="No se pudo consultar GitHub; se reintentará al iniciar o en 5 min.";}
            final JSONObject result=found;final String problem=error;
            ui.post(()->{
                checking=false;if(closed)return;
                if(problem!=null){message=problem;emit();return;}
                candidate=result;persist();
                message=candidate==null?"Rush Launcher está actualizado.":"Nueva versión "+candidate.optString("versionName")+" disponible";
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
        File base=activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if(base==null||candidate==null)return null;
        return new File(base,"rush-updates/rush-"+candidate.optLong("versionCode")+".apk");
    }
    void download(){
        if(!stable()||closed||candidate==null||job>=0||checking||!valid(candidate))return;
        try{
            File f=file();if(f==null)throw new IOException("Storage");
            if(!f.getParentFile().exists()&&!f.getParentFile().mkdirs())throw new IOException("Directory");
            if(f.getUsableSpace()<candidate.optLong("size")+100L*1024*1024)throw new IOException("Space");
            if(f.exists()&&!f.delete())throw new IOException("Old file");
            DownloadManager.Request r=new DownloadManager.Request(Uri.parse(candidate.optString("apkUrl")));
            r.setTitle("Rush Launcher "+candidate.optString("versionName"));
            r.setDescription("Actualización OTA verificada antes de instalar");
            r.setMimeType("application/vnd.android.package-archive");
            r.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI);
            r.setAllowedOverRoaming(false);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalFilesDir(activity,Environment.DIRECTORY_DOWNLOADS,"rush-updates/"+f.getName());
            job=manager.enqueue(r);percent=0;ready=false;message="Descargando por Wi-Fi…";persist();emit();
        }catch(Exception e){message="No se pudo iniciar la descarga; comprueba espacio y Wi-Fi.";emit();}
    }
    private void persist(){
        prefs.edit().putString("candidate",candidate==null?"{}":candidate.toString()).putLong("job",job).apply();
    }
    private void poll(){
        if(verifying||ready){emit();return;}
        try(Cursor c=manager.query(new DownloadManager.Query().setFilterById(job))){
            if(c==null||!c.moveToFirst()){fail("Descarga no disponible. Busca otra vez.");return;}
            int status=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            percent=total>0?(int)Math.min(100,Math.max(0,100.0*done/total)):0;
            if(status==DownloadManager.STATUS_SUCCESSFUL){verify();return;}
            if(status==DownloadManager.STATUS_FAILED){fail("Descarga fallida. Busca la actualización para reintentar.");return;}
            message=status==DownloadManager.STATUS_PAUSED||status==DownloadManager.STATUS_PENDING?"Esperando Wi-Fi / descarga reanudable":"Descargando "+percent+" %";emit();
        }catch(Exception e){fail("No se pudo consultar la descarga.");}
    }
    private void fail(String why){
        if(job>=0)try{manager.remove(job);}catch(Exception ignored){}
        job=-1;ready=false;verifying=false;candidate=null;percent=0;lastCheck=SystemClock.elapsedRealtime();message=why;persist();emit();
    }
    private void verify(){
        verifying=true;message="Verificando integridad y firma…";emit();
        final File f=file();final JSONObject m=candidate;
        worker.execute(()->{
            boolean ok=false;
            try{
                if(f==null||m==null||f.length()!=m.optLong("size"))throw new IOException("Size");
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();md.update(b,0,n);}}
                StringBuilder hex=new StringBuilder();for(byte x:md.digest())hex.append(String.format(java.util.Locale.US,"%02x",x&255));
                if(!hex.toString().equalsIgnoreCase(m.optString("sha256")))throw new IOException("Hash");
                PackageManager pm=activity.getPackageManager();
                int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
                PackageInfo apk=pm.getPackageArchiveInfo(f.getAbsolutePath(),flags),current=pm.getPackageInfo(activity.getPackageName(),flags);
                if(apk==null||!activity.getPackageName().equals(apk.packageName)||version(apk)!=m.optLong("versionCode")||version(apk)<=installed)throw new IOException("Package");
                Signature[] a=signatures(apk),b=signatures(current);
                ok=a!=null&&b!=null&&a.length>0&&b.length>0&&new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b)));
            }catch(Exception ignored){}
            final boolean verified=ok;
            ui.post(()->{if(closed)return;verifying=false;if(!verified){fail("APK rechazada: tamaño, hash, versión o firma incorrecta.");return;}ready=true;percent=100;message="Actualización verificada. Instala con el vehículo estacionado.";emit();});
        });
    }
    @SuppressWarnings("deprecation")
    private static Signature[] signatures(PackageInfo p){
        if(Build.VERSION.SDK_INT>=28)return p.signingInfo==null?null:p.signingInfo.getApkContentsSigners();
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
            o.put("downloading",job>=0);o.put("canDownload",candidate!=null&&job<0&&!checking);
            o.put("canInstall",ready);o.put("version",installed);o.put("stable",stable());listener.state(o);
        }catch(Exception ignored){}
    }
}
