package cl.rush.launcher;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import java.util.Locale;
import java.io.File;
import java.io.FileInputStream;
import java.text.Normalizer;

/** Embedded Spanish navigation prompts. All calls occur on the Activity UI thread. */
final class RushOfflineVoice {
    interface Report {void send(String state,String text);}
    private final Context context;
    private final Runnable acquire, release;
    private final Report report;
    private MediaPlayer player;
    private int generation;
    private float volume=1f;
    private boolean wazeOnly=false;private File wazeRoot;private String wazeId;
    void setWazePack(boolean enabled,File root,String id){wazeOnly=enabled;wazeRoot=root;wazeId=id;}
    private boolean humanOnly=false;private File humanRoot;private String humanId;
    void setHumanPack(boolean enabled,File root,String id){humanOnly=enabled;humanRoot=root;humanId=id;}
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable deadline;
    void setVolume(float v){volume=Math.max(0f,Math.min(1f,v));}
    RushOfflineVoice(Context context,Runnable acquire,Runnable release,Report report){
        this.context=context;this.acquire=acquire;this.release=release;this.report=report;
    }
    private static String norm(String s){
        return Normalizer.normalize(s==null?"":s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
            .replaceAll("\\p{M}","");
    }
    void playManeuver(String type,String modifier,double distance){
        String t=norm(type),m=norm(modifier),action;
        if(wazeOnly){String clip=RushWazePack.action(t,m);if(clip==null)return;if(t.equals("depart")||t.equals("arrive"))return;if(!Double.isFinite(distance)||distance<0||distance>85)return;playWaze(clip);return;}
        if(t.equals("arrive"))action="approach";
        else if(t.equals("depart"))action="start";
        else if(t.equals("roundabout")||t.equals("rotary")||t.equals("roundabout turn"))action="roundabout";
        else if(t.contains("exit roundabout")||t.contains("exit rotary"))action="follow";
        else if(t.equals("off ramp")||t.equals("on ramp")||t.equals("exit")||t.equals("merge"))action="follow";
        else if(t.equals("fork")&&m.contains("left"))action="keep_left";
        else if(t.equals("fork")&&m.contains("right"))action="keep_right";
        else if(t.equals("uturn")||m.contains("uturn")||m.contains("u-turn"))action="uturn";
        else if(m.contains("left"))action=m.contains("slight")?"keep_left":"left";
        else if(m.contains("right"))action=m.contains("slight")?"keep_right":"right";
        else if(m.equals("straight"))action="straight";
        else action="follow";
        if(action.equals("start")){play("start");return;}
        String timing=!Double.isFinite(distance)||distance<0?"soon":
            distance<=85?"soon":distance<=150?"d100":distance<=250?"d200":distance<=350?"d300":distance<=450?"d400":"d500";
        play(timing+"_"+action);
    }
    void playLegacy(String phrase){
        String p=norm(phrase);
        if(wazeOnly){if(p.contains("prueba de voz"))playWaze("TurnRight.mp3");else if(p.contains("llegaste")||p.startsWith("llegada al destino"))playWaze("Arrive.mp3");else if(p.contains("ruta calculada"))playWaze("StartDrive1.mp3");return;}
        if(p.contains("prueba de voz")){play("test");return;}
        if(p.contains("ruta calculada")||p.startsWith("inicia el recorrido")){play("start");return;}
        if(p.contains("llegaste")||p.startsWith("llegada al destino")){play("arrived");return;}
        // Legacy callers may provide free-form text. Never infer a turn from a street name.
        play("soon_follow");
    }
    void playWaze(String name){File local=RushWazePack.clip(wazeRoot,wazeId,name);playFile(null,local);}
    void play(String key){playFile(key,humanOnly?RushHumanVoicePack.clip(humanRoot,humanId,key):null);}
    void playWazeSequence(String prefix,String action,java.util.function.BooleanSupplier valid){
        File first=RushWazePack.clip(wazeRoot,wazeId,prefix),second=RushWazePack.clip(wazeRoot,wazeId,action);
        if(first==null||second==null||valid==null||!valid.getAsBoolean()){report.send("error","Secuencia Waze no disponible.");return;}
        playFile(null,first,second,valid);
    }
    private void playFile(String key,File local){playFile(key,local,null,null);}
    private void playFile(String key,File local,File next,java.util.function.BooleanSupplier valid){
        stop();playPart(key,local,next,valid,generation);
    }
    private void playPart(String key,File local,File next,java.util.function.BooleanSupplier valid,int token){
        if((humanOnly||wazeOnly)&&local==null){report.send("error","Voz humana no instalada o clip ausente. Importa el paquete; sin respaldo sintético.");return;}
        try{
            MediaPlayer p=new MediaPlayer();player=p;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            if(humanOnly||wazeOnly){try(FileInputStream in=new FileInputStream(local)){p.setDataSource(in.getFD());}}
            else try(AssetFileDescriptor afd=context.getAssets().openFd("rush_voice/rushvoice_"+key+".wav")){p.setDataSource(afd.getFileDescriptor(),afd.getStartOffset(),afd.getLength());}
            p.setOnPreparedListener(mp->{if(token!=generation||player!=mp)return;try{if(valid!=null&&!valid.getAsBoolean()){stop();return;}if(next!=null&&mp.getDuration()>3000){stop();report.send("error","Clip de distancia demasiado largo para guiado anticipado.");return;}acquire.run();mp.setVolume(volume,volume);mp.start();report.send("speaking",(humanOnly||wazeOnly)?"Rush Voice · audio local":"Rush Voice offline · audio enviado a multimedia");}catch(Exception e){stop();report.send("error","No se pudo reproducir voz offline.");}});
            p.setOnCompletionListener(mp->{if(token==generation&&player==mp){if(next!=null&&valid!=null&&valid.getAsBoolean()){if(deadline!=null){handler.removeCallbacks(deadline);deadline=null;}player=null;try{mp.release();}catch(Exception ignored){}playPart(null,next,null,valid,token);return;}stop();report.send("ready",(humanOnly||wazeOnly)?"Rush Voice local lista · sin síntesis":"Rush Voice offline lista · sin TTS Android");}});
            p.setOnErrorListener((mp,what,extra)->{if(token==generation&&player==mp){stop();report.send("error","Error de audio Rush: "+what+"/"+extra);}return true;});
            report.send("loading","Preparando voz española offline…");
            deadline=()->{if(token==generation&&player==p){stop();report.send("error","Tiempo de reproducción offline agotado.");}};handler.postDelayed(deadline,12000L);
            p.prepareAsync();
        }catch(Exception e){stop();report.send("error","No se pudo abrir audio Rush: "+e.getClass().getSimpleName());}
    }
    void stop(){
        generation++;
        if(deadline!=null){handler.removeCallbacks(deadline);deadline=null;}
        MediaPlayer old=player;player=null;
        if(old!=null){try{old.release();}catch(Exception ignored){}}
        release.run();
    }
}
