package cl.rush.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.media.MediaBrowserService;
import android.util.Base64;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;

/** Local, package-scoped Android media controls. Notification access is optional;
 * no notification content is read. MediaBrowser never launches a Spotify activity. */
final class RushSpotifySession {
    private static final String PACKAGE="com.spotify.music";
    private final Activity activity;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Consumer<JSONObject> metadata;
    private MediaBrowser browser;
    private MediaController browserController;
    private boolean pending,sent,closed,foreground,observe;
    private int generation;
    private long deadline;
    private String first="";
    private long firstPosition;
    private BooleanSupplier allowed,otherAudio;
    private Consumer<Boolean> completion;
    private Consumer<String> status;
    private String artworkKey="",artwork="";
    private final Runnable tick=this::step;
    RushSpotifySession(Activity a,Consumer<JSONObject> metadata){activity=a;this.metadata=metadata;}
    boolean permission(){
        try{return androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.getPackageName());}
        catch(RuntimeException e){return false;}
    }
    private boolean local(MediaController c){
        try{return c!=null&&c.getPlaybackInfo()!=null&&RushSpotifySessionPolicy.target(c.getPackageName(),c.getPlaybackInfo().getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL);}
        catch(RuntimeException e){return false;}
    }
    private MediaController controller(){
        try{
            if(permission()){
                MediaSessionManager m=(MediaSessionManager)activity.getSystemService(Context.MEDIA_SESSION_SERVICE);
                if(m!=null)for(MediaController c:m.getActiveSessions(new ComponentName(activity,MediaAccessListener.class)))if(local(c))return c;
            }
        }catch(RuntimeException ignored){}
        return local(browserController)?browserController:null;
    }
    private void releaseBrowser(){generation++;MediaBrowser b=browser;browser=null;browserController=null;if(b!=null)try{b.disconnect();}catch(RuntimeException ignored){}}
    private void connectBrowser(){
        if(browser!=null||closed)return;
        try{
            Intent intent=new Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(PACKAGE);
            for(ResolveInfo r:activity.getPackageManager().queryIntentServices(intent,0)){
                if(r.serviceInfo==null||!r.serviceInfo.exported||!PACKAGE.equals(r.serviceInfo.packageName))continue;
                final int ticket=generation;
                MediaBrowser.ConnectionCallback callback=new MediaBrowser.ConnectionCallback(){
                    @Override public void onConnected(){
                        if(ticket!=generation||browser==null||closed)return;
                        try{browserController=new MediaController(activity,browser.getSessionToken());}catch(RuntimeException ignored){}
                        if(pending){h.removeCallbacks(tick);h.post(tick);}else refresh();
                    }
                    @Override public void onConnectionFailed(){if(ticket==generation)releaseBrowser();}
                    @Override public void onConnectionSuspended(){if(ticket==generation)releaseBrowser();}
                };
                browser=new MediaBrowser(activity,new ComponentName(PACKAGE,r.serviceInfo.name),callback,null);
                browser.connect();return;
            }
        }catch(RuntimeException ignored){releaseBrowser();}
    }
    static String bitmapData(Bitmap image){
        if(image==null||image.getWidth()<1||image.getHeight()<1)return "";
        try{
            float ratio=Math.min(1f,240f/Math.max(image.getWidth(),image.getHeight()));
            Bitmap small=ratio<1?Bitmap.createScaledBitmap(image,Math.max(1,Math.round(image.getWidth()*ratio)),Math.max(1,Math.round(image.getHeight()*ratio)),true):image;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG,78,out);
            if(small!=image)small.recycle();
            return out.size()>0&&out.size()<=180000?"data:image/jpeg;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP):"";
        }catch(RuntimeException|OutOfMemoryError e){return "";}
    }
    private String key(MediaMetadata m){if(m==null)return "";String id=m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        if(id!=null&&!id.isEmpty())return id;
        String title=m.getString(MediaMetadata.METADATA_KEY_TITLE);return title==null||title.isEmpty()?"":title+"\n"+m.getString(MediaMetadata.METADATA_KEY_ARTIST)+"\n"+m.getString(MediaMetadata.METADATA_KEY_ALBUM);}
    private static boolean playing(PlaybackState state){return state!=null&&state.getState()==PlaybackState.STATE_PLAYING;}
    private void publish(MediaController c){
        if(!foreground||!observe||!local(c))return;
        try{
            MediaMetadata m=c.getMetadata();PlaybackState s=c.getPlaybackState();String id=key(m);
            if(m==null||id.isEmpty())return;
            if(!id.equals(artworkKey)){artworkKey=id;artwork="";}
            if(artwork.isEmpty()){
                Bitmap bitmap=m.getBitmap(MediaMetadata.METADATA_KEY_ART);if(bitmap==null)bitmap=m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);if(bitmap==null)bitmap=m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                artwork=bitmapData(bitmap);
            }
            JSONObject data=new JSONObject();data.put("hasData",true);data.put("source","session");data.put("app","Spotify");data.put("package",PACKAGE);data.put("track",m.getString(MediaMetadata.METADATA_KEY_TITLE));data.put("artist",m.getString(MediaMetadata.METADATA_KEY_ARTIST));data.put("album",m.getString(MediaMetadata.METADATA_KEY_ALBUM));
            String uri=m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);data.put("trackUri",uri==null?"":uri);data.put("cover",artwork);
            data.put("duration",m.getLong(MediaMetadata.METADATA_KEY_DURATION));data.put("position",s==null?0:Math.max(0,s.getPosition()));data.put("playing",s==null?JSONObject.NULL:playing(s));data.put("updatedAt",System.currentTimeMillis());
            metadata.accept(data);
        }catch(Exception ignored){}
    }
    void foreground(boolean value){foreground=value;if(!value){cancel();releaseBrowser();}else refresh();}
    void refresh(){if(closed||!foreground)return;observe=true;MediaController c=controller();if(c!=null)publish(c);}
    void start(BooleanSupplier allowed,BooleanSupplier otherAudio,Consumer<String> status,Consumer<Boolean> completion){
        if(closed||!foreground||pending)return;
        this.allowed=allowed;this.otherAudio=otherAudio;this.status=status;this.completion=completion;pending=true;sent=false;first="";firstPosition=0;deadline=SystemClock.elapsedRealtime()+18000;
        status.accept("Spotify: conectando reproductor Android en segundo plano…");h.removeCallbacks(tick);h.post(tick);
    }
    private void finish(boolean handled,String message){Consumer<Boolean> done=completion;Consumer<String> report=status;pending=false;completion=null;status=null;allowed=null;otherAudio=null;h.removeCallbacks(tick);
        if(report!=null)report.accept(message);if(done!=null)done.accept(handled);}
    private void step(){
        if(!pending||closed||!foreground)return;
        if(allowed==null||!allowed.getAsBoolean()){finish(sent,"Spotify: arranque diferido por audio prioritario.");return;}
        if(SystemClock.elapsedRealtime()>=deadline){finish(sent,sent?"Spotify: orden enviada, avance aún no confirmado.":"Spotify: no hay sesión local disponible.");return;}
        try{
            MediaController c=controller();
            if(c==null){connectBrowser();}
            else{
                observe=true;publish(c);
                PlaybackState s=c.getPlaybackState();String id=key(c.getMetadata());long position=s==null?0:s.getPosition();
                if(playing(s)){
                    if(RushSpotifySessionPolicy.confirmed(true,first,firstPosition,id,position)){finish(true,"Spotify: reproducción local confirmada.");return;}
                    if(first.isEmpty()){first=id;firstPosition=position;}
                }else if(s!=null&&RushSpotifySessionPolicy.mayPlay(false,otherAudio!=null&&otherAudio.getAsBoolean(),sent,(s.getActions()&(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PLAY_PAUSE))!=0)){
                    sent=true;first="";c.getTransportControls().play();status.accept("Spotify: reanudando canción en segundo plano.");
                }
            }
        }catch(RuntimeException ignored){}
        h.postDelayed(tick,2000);
    }
    boolean command(String action){
        MediaController c=controller();if(!local(c))return false;
        try{PlaybackState state=c.getPlaybackState();MediaController.TransportControls t=c.getTransportControls();
            switch(action){case "play":t.play();break;case "pause":t.pause();break;case "toggle":if(playing(state))t.pause();else t.play();break;case "next":t.skipToNext();break;case "previous":t.skipToPrevious();break;default:return false;}return true;
        }catch(RuntimeException e){return false;}
    }
    boolean pendingBeforeCommand(){return pending&&!sent;}
    void cancel(){pending=false;completion=null;status=null;allowed=null;h.removeCallbacks(tick);}
    void close(){closed=true;generation++;cancel();releaseBrowser();}
}
