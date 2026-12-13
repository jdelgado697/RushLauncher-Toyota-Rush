package cl.rush.launcher;
import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

/** Compatibility mixer: no focus request, pause command, SCO or mode change. */
final class OdinMusicMix {
    private final Context context;
    private final AudioManager audio;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean speaking,mutated,closed,userChanged,suppressed;
    private int original,applied;
    private String route="";
    private final Runnable expiry=this::finish;
    OdinMusicMix(Context c){context=c.getApplicationContext();audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);}
    synchronized void hold(){
        if(closed)return;
        handler.removeCallbacks(expiry);handler.postDelayed(expiry,2500);
        if(speaking){
            if(mutated&&audio!=null)try{
                if(!route.equals(OdinAudioDiagnostics.routeFingerprint(audio))||audio.getMode()!=AudioManager.MODE_NORMAL||audio.getStreamVolume(AudioManager.STREAM_MUSIC)!=applied){mutated=false;userChanged=true;}
            }catch(RuntimeException ignored){}
            return;
        }
        speaking=true;userChanged=false;
        if(suppressed||audio==null||OdinVoiceProfile.hiFi(context)||!context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getBoolean("musicDuck",true))return;
        try{
            if(audio.isVolumeFixed()||audio.getMode()!=AudioManager.MODE_NORMAL||!audio.isMusicActive())return;
            route=OdinAudioDiagnostics.routeFingerprint(audio);if(route.isEmpty())return;
            original=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            int min=android.os.Build.VERSION.SDK_INT>=28?audio.getStreamMinVolume(AudioManager.STREAM_MUSIC):0;
            int percent=context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getInt("duckPercent",70);
            applied=OdinVolumePolicy.reduced(original,min,percent);
            if(applied>=original)return;
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,applied,0);
            mutated=audio.getStreamVolume(AudioManager.STREAM_MUSIC)==applied;
        }catch(RuntimeException ignored){}
    }
    private void restore(){
        if(mutated&&audio!=null)try{
            int current=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            if(!userChanged&&audio.getMode()==AudioManager.MODE_NORMAL&&OdinVolumePolicy.restore(original,applied,current,route,OdinAudioDiagnostics.routeFingerprint(audio)))
                audio.setStreamVolume(AudioManager.STREAM_MUSIC,original,0);
        }catch(RuntimeException ignored){}
        mutated=false;
    }
    synchronized void suppressUntilEnd(){restore();suppressed=true;}
    synchronized void finish(){handler.removeCallbacks(expiry);restore();speaking=false;suppressed=false;route="";}
    synchronized void close(){closed=true;finish();}
}