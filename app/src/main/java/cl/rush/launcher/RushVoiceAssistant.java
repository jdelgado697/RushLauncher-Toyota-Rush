package cl.rush.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.*;
import android.speech.*;
import android.speech.tts.*;
import java.util.*;

final class RushVoiceAssistant {
    interface Output{void accept(String value);}
    private final Context context;
    private final Output status,action;
    private boolean activeAtListen;
    private final Handler h=new Handler(Looper.getMainLooper());
    private SpeechRecognizer rec;
    private OdinLocalSpeech localSpeech;
    private boolean bundledFailed;
    private int bundledFailures;
    private final Runnable recoverLocal=this::recoverBundled;
    private void recoverBundled(){bundledFailed=false;if(armed&&!navBlocked)schedule(400);}
    private TextToSpeech tts;
    private boolean armed, listening, talking, local, ttsReady, manual, cloudStarting, navBlocked;
    private int generation, failures, navGeneration;
    private long activeUntil;
    private String pending, lastStatus="";
    private OdinRealtime cloud;
    private final OdinMusicMix musicMix;
    private final Runnable mixPulse=new Runnable(){public void run(){if(talking&&ttsReady){musicMix.hold();h.postDelayed(this,800);}}};
    private final Runnable retry=()->listen(false);
    private final Runnable timeout=()->{if(listening){finishRecognition();schedule(700);}};
    private final Runnable speechDeadline=()->{stopSpeech();schedule(400);};
    RushVoiceAssistant(Context context,Output status,Output action){
        this.context=context;this.status=status;this.action=action;
        musicMix=new OdinMusicMix(context);localSpeech=new OdinLocalSpeech(context);
    }
    private void show(String s){if(!s.equals(lastStatus)){lastStatus=s;status.accept(s);}}
    boolean isListening(){return listening||cloud!=null;}
    private boolean androidLocalAvailable(){try{return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(context);}catch(Exception e){return false;}}
    private boolean localAvailable(){return !bundledFailed;}
    void arm(){
        if(armed)return;
        armed=true;failures=0;bundledFailed=false;bundledFailures=0;
        if(!localAvailable()){show("Odín: reconocimiento local no disponible. Pulsa para hablar.");return;}
        show("Odín atento · espera por nombre local");schedule(500);
    }
    void start(){
        if(cloud!=null){closeCloud();activeUntil=0;}
        stopSpeech();finishRecognition();h.removeCallbacks(recoverLocal);armed=true;failures=0;manual=true;bundledFailed=false;bundledFailures=0;
        activeUntil=SystemClock.elapsedRealtime()+45000;listen(true);
    }
    private void schedule(long delay){
        h.removeCallbacks(retry);
        if(armed&&!navBlocked&&!talking&&cloud==null&&!cloudStarting&&localAvailable())h.postDelayed(retry,delay);
    }
    private void listen(boolean explicit){
        if(!armed||navBlocked||talking||cloud!=null||cloudStarting||listening)return;
        activeAtListen=explicit||SystemClock.elapsedRealtime()<activeUntil;
        if(!bundledFailed){
            final int ticket=++generation;
            boolean wakeOnly=!activeAtListen;
            listening=true;local=true;
            show(wakeOnly?"Odín atento · esperando nombre":"Odín escuchando comando…");
            localSpeech.start(wakeOnly,phrase->{
                if(ticket!=generation)return;finishRecognition();failures=0;bundledFailures=0;
                if(phrase.isEmpty()){if(activeAtListen)status.accept("Resultado: no se reconoció ninguna frase. Habla cerca del micrófono.");schedule(350);return;}
                handle(phrase);
            },diagnostic->{if(ticket==generation)status.accept(diagnostic);},()->{
                if(ticket!=generation)return;finishRecognition();bundledFailed=true;
                show("Odín: micrófono local interrumpido. Recuperación automática.");
                h.removeCallbacks(recoverLocal);h.postDelayed(recoverLocal,Math.min(60000L,3000L*(++bundledFailures)));
                if(explicit)listen(true);
            });
            return;
        }
        local=androidLocalAvailable();
        if(!explicit){show("Odín: motor local incluido no disponible. Pulsa para usar reconocimiento Android; puede interrumpir música.");return;}
        if(!local&&!SpeechRecognizer.isRecognitionAvailable(context)){show("Odín: no hay reconocimiento de voz instalado.");return;}
        final int ticket=++generation;
        try{
            rec=local?SpeechRecognizer.createOnDeviceSpeechRecognizer(context):SpeechRecognizer.createSpeechRecognizer(context);
            rec.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){if(ticket==generation&&explicit)show(local?"Odín escuchando…":"Odín escuchando · proveedor Android puede usar internet");}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){}
                public void onError(int error){
                    if(ticket!=generation)return;finishRecognition();
                    if(error==SpeechRecognizer.ERROR_NO_MATCH||error==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){failures=0;schedule(650);return;}
                    if(++failures<=2&&local){schedule(1800L*failures);return;}
                    show("Odín: motor de voz no disponible ("+error+"). Pulsa el micrófono para reintentar.");
                }
                public void onResults(Bundle b){
                    if(ticket!=generation)return;
                    ArrayList<String> words=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String phrase=words==null||words.isEmpty()?"":words.get(0);
                    finishRecognition();failures=0;handle(phrase);
                }
                public void onPartialResults(Bundle b){}
                public void onEvent(int type,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-CL");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,local);
            listening=true;rec.startListening(i);h.postDelayed(timeout,12000);
        }catch(Exception e){finishRecognition();show("Odín: no se pudo abrir el micrófono.");}
    }
    private void handle(String raw){
        boolean active=activeAtListen||SystemClock.elapsedRealtime()<activeUntil;
        String wake=OdinWake.afterWake(raw);
        if(!active&&wake==null){show("Odín atento · espera por nombre local");schedule(650);return;}
        String phrase=wake==null?raw:wake;
        status.accept("Escuché: "+(raw.length()>160?raw.substring(0,160):raw));
        if(OdinWake.sleep(phrase)){activeUntil=0;manual=false;speak("Aquí estaré cuando me necesites.");return;}
        activeUntil=SystemClock.elapsedRealtime()+45000;
        String command=VoiceCommand.parse(phrase);
        if(!command.isEmpty()){status.accept("Comando: "+command);try{action.accept(command);}catch(RuntimeException e){status.accept("Resultado: no se pudo ejecutar el comando.");}schedule(900);return;}
        SharedPreferences p=context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE);
        String endpoint=p.getString("endpoint",""),token=p.getString("token","");
        if(!endpoint.isEmpty()&&!token.isEmpty()){
            cloudStarting=true;show("Odín conectando conversación IA…");
            cloud=new OdinRealtime(context,endpoint,token,phrase,this::show,action,()->{
                cloud=null;cloudStarting=false;activeUntil=0;
                if(armed&&!navBlocked){schedule(1800);}
            });cloud.start();cloudStarting=false;return;
        }
        if(phrase.trim().isEmpty()){status.accept("Resultado: Odín activado. Di tu comando.");speak("Te escucho.");}
        else{status.accept("Resultado: frase no reconocida como comando. Prueba: baja el volumen, modo noche o abre Spotify.");speak("No entendí el comando. Intenta de nuevo.");}
    }
    void beforeVolumeChange(){h.removeCallbacks(mixPulse);musicMix.finish();if(cloud!=null)cloud.beforeVolumeChange();}
    void read(String text){
        if(cloud!=null){cloud.report(text);return;}
        if(armed&&!navBlocked)speak(text);
    }
    private void speak(String s){
        if(!armed||navBlocked)return;
        if(!context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getBoolean("readReplies",true)){schedule(500);return;}
        finishRecognition();h.removeCallbacks(retry);stopSpeech();talking=true;pending=s;
        show("Odín respondiendo…");
        if(ttsReady){play();return;}
        if(tts!=null){stopSpeech();try{tts.shutdown();}catch(Exception ignored){}tts=null;schedule(500);return;}
        tts=new TextToSpeech(context.getApplicationContext(),result->h.post(()->{
            if(tts==null)return;
            if(result!=TextToSpeech.SUCCESS){stopSpeech();show("Odín: voz local no disponible.");schedule(500);return;}
            try{
                Voice best=null;int score=-1;
                for(Voice v:tts.getVoices()){
                    if(v==null||v.isNetworkConnectionRequired()||!"es".equals(v.getLocale().getLanguage())||v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))continue;
                    int rank=("CL".equals(v.getLocale().getCountry())?100:"MX".equals(v.getLocale().getCountry())?60:20)+v.getQuality()/100;
                    if(rank>score){best=v;score=rank;}
                }
                if(best==null||tts.setVoice(best)!=TextToSpeech.SUCCESS){stopSpeech();show("Odín: instala una voz española local.");schedule(500);return;}
                tts.setPitch(.78f);tts.setSpeechRate(.91f);
                tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                    public void onStart(String id){}
                    public void onDone(String id){h.post(()->{if(id.equals("odin-"+speechSeq)){stopSpeech();schedule(500);}});}
                    public void onError(String id){onDone(id);}
                });
                ttsReady=true;if(talking)play();
            }catch(Exception e){stopSpeech();schedule(500);}
        }));
        h.postDelayed(speechDeadline,12000);
    }
    private int speechSeq;
    private void play(){
        if(!talking||pending==null)return;
        h.removeCallbacks(speechDeadline);
        musicMix.hold();h.removeCallbacks(mixPulse);h.postDelayed(mixPulse,800);
        String s=pending;pending=null;
        if(tts.speak(s,TextToSpeech.QUEUE_FLUSH,null,"odin-"+(++speechSeq))==TextToSpeech.ERROR){stopSpeech();schedule(500);return;}
        h.postDelayed(speechDeadline,20000);
    }
    private void stopSpeech(){
        speechSeq++;talking=false;pending=null;h.removeCallbacks(speechDeadline);
        if(tts!=null)try{tts.stop();}catch(Exception ignored){}
        h.removeCallbacks(mixPulse);musicMix.finish();
    }
    private void finishRecognition(){
        ++generation;listening=false;h.removeCallbacks(timeout);if(localSpeech!=null)localSpeech.cancel();
        SpeechRecognizer old=rec;rec=null;if(old!=null){try{old.cancel();old.destroy();}catch(Exception ignored){}}
    }
    private void closeCloud(){OdinRealtime old=cloud;cloud=null;cloudStarting=false;if(old!=null)old.close();}
    void navigationPriority(){
        if(!armed)return;
        navBlocked=true;++navGeneration;
        h.removeCallbacks(retry);finishRecognition();closeCloud();stopSpeech();activeUntil=0;
        h.removeCallbacks(retry);
    }
    void navigationFinished(){
        if(!navBlocked)return;
        navBlocked=false;
        if(armed)schedule(800);
    }
    void cancel(){h.removeCallbacks(recoverLocal);armed=false;navBlocked=false;manual=false;activeUntil=0;++navGeneration;h.removeCallbacks(retry);finishRecognition();closeCloud();stopSpeech();show("Odín: micrófono cerrado.");}
    void close(){cancel();musicMix.close();h.removeCallbacksAndMessages(null);if(localSpeech!=null){localSpeech.close();localSpeech=null;}if(tts!=null){tts.shutdown();tts=null;}}
}