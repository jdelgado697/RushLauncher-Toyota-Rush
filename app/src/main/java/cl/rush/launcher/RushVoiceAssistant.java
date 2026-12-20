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
    private final java.util.function.BooleanSupplier foregroundAllowed;
    private boolean activeAtListen,explicitCapture;
    private boolean musicPriorityWait(){return OdinHiFiPolicy.waitForMusic(OdinVoiceProfile.hiFi(context),OdinMediaMic.musicPriority(context),localSpeech.routeBlocked(),OdinMediaMic.musicActive(context));}
    private void waitForMusic(){activeUntil=0;show("Odín: música prioritaria · pulsa para hablar o espera a que termine Spotify.");schedule(2500);}
    private final Handler h=new Handler(Looper.getMainLooper());
    private SpeechRecognizer rec;
    private OdinLocalSpeech localSpeech;
    private boolean bundledFailed;
    private int bundledFailures;
    private long lastCaptureProgress;
    private final Runnable captureWatchdog=this::checkCapture;
    private void checkCapture(){
        if(!armed||!listening||rec!=null)return;
        if(!explicitCapture&&musicPriorityWait()){finishRecognition();waitForMusic();return;}
        long now=SystemClock.elapsedRealtime();
        if(now-lastCaptureProgress>=(localSpeech.modelReady()?8000:35000)){finishRecognition();bundledFailure(false,"Odín: captura sin respuesta. Recuperando micrófono.");return;}
        h.postDelayed(captureWatchdog,OdinMediaMic.musicPriority(context)?500:2000);
    }
    private void bundledFailure(boolean explicit,String message){
        bundledFailed=true;h.removeCallbacks(recoverLocal);
        if(localSpeech.isolationBlocked()){
            activeUntil=0;show("Odín: VoxLock requiere preparar o detener aislamiento en Ajustes.");
            status.accept("Aislamiento: referencia no disponible · micro cerrado; Voice ID no se omite.");return;
        }
        if(localSpeech.routeBlocked()&&musicPriorityWait()){bundledFailed=false;waitForMusic();return;}
        show(message);h.postDelayed(recoverLocal,Math.min(60000L,3000L*(++bundledFailures)));if(explicit)listen(true);
    }
    private boolean background,enrolling,isolationEnrollment;
    private final Runnable enrollmentTimeout=this::enrollmentExpired;
    private void enrollmentExpired(){if(enrolling){enrolling=false;finishRecognition();if(isolationEnrollment)localSpeech.blockIsolation();show("Perfil vocal: registro agotó tiempo.");schedule(500);}}
    void prepareIsolation(java.util.function.BooleanSupplier allowed){
        if(enrolling||!OdinVoiceProfile.enabled(context))return;finishRecognition();closeCloud();stopSpeech();h.removeCallbacks(retry);h.removeCallbacks(recoverLocal);bundledFailed=false;armed=true;enrolling=true;isolationEnrollment=true;activeUntil=0;
        show("Aislamiento: preparando VoxLock; habla cuando aparezca el aviso.");h.postDelayed(enrollmentTimeout,60000);
        localSpeech.enroll(true,vec->{
            if(!enrolling){if(vec!=null)java.util.Arrays.fill(vec,0);return;}
            enrolling=false;h.removeCallbacks(enrollmentTimeout);boolean ok=vec!=null&&allowed.getAsBoolean();if(vec!=null)java.util.Arrays.fill(vec,0);if(!ok)localSpeech.blockIsolation();
            show(ok?"Aislamiento: referencia verificada en RAM. VoxLock listo.":"Aislamiento: no preparado; registra en silencio con tu voz.");if(localSpeech.isolationBlocked())bundledFailure(false,"");else schedule(500);
        },this::show);
    }
    void stopIsolation(){cancelEnrollment();finishRecognition();closeCloud();localSpeech.clearIsolation();bundledFailed=false;h.removeCallbacks(recoverLocal);show("Aislamiento: detenido; Voice ID sigue según configuración.");schedule(500);}
    void enrollProfile(java.util.function.BooleanSupplier allowed){
        if(enrolling)return;finishRecognition();closeCloud();stopSpeech();h.removeCallbacks(retry);h.removeCallbacks(recoverLocal);bundledFailed=false;armed=true;enrolling=true;isolationEnrollment=false;activeUntil=0;
        show("Perfil vocal: preparando registro local…");h.postDelayed(enrollmentTimeout,30000);
        localSpeech.enroll(vec->{
            if(!enrolling){if(vec!=null)java.util.Arrays.fill(vec,0);return;}
            enrolling=false;h.removeCallbacks(enrollmentTimeout);boolean ok=vec!=null&&allowed.getAsBoolean()&&OdinVoiceProfile.save(context,vec);if(vec!=null)java.util.Arrays.fill(vec,0);
            if(ok&&localSpeech.isolationReady())localSpeech.blockIsolation();
            show(ok?"Perfil vocal: registrado y activado.":"Perfil vocal: no registrado; prueba nuevamente en silencio.");schedule(500);
        },this::show);
    }
    private void cancelEnrollment(){if(enrolling){enrolling=false;h.removeCallbacks(enrollmentTimeout);finishRecognition();if(isolationEnrollment)localSpeech.blockIsolation();}}
    boolean isSpeaking(){return talking||cloud!=null||enrolling||confirming;}
    boolean isUserTurnActive(){return isSpeaking()||cloudStarting||(listening&&activeAtListen)||(!strictWake()&&activeUntil>SystemClock.elapsedRealtime());}
    void backgroundMode(boolean value){if(background==value)return;background=value;cancelEnrollment();finishRecognition();activeUntil=0;if(value){closeCloud();stopSpeech();}if(armed&&!navBlocked)schedule(400);}
    private boolean strictWake(){return background||context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getBoolean("strictWake",false);}
    private long windowMillis(){return OdinCommandSession.duration(OdinVoiceProfile.enabled(context),OdinVoiceQuality.windowSeconds(context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getInt("windowSeconds",45)));}
    private int ttsGeneration;
    private final Runnable recoverLocal=this::recoverBundled;
    private void recoverBundled(){if(localSpeech.isolationBlocked())return;bundledFailed=false;if(armed&&!navBlocked)schedule(400);}
    private TextToSpeech tts;
    private boolean armed, listening, talking, local, ttsReady, manual, cloudStarting, navBlocked, confirming;
    void holdConfirmation(){confirming=true;h.removeCallbacks(retry);finishRecognition();closeCloud();stopSpeech();activeUntil=0;h.removeCallbacks(retry);}
    void releaseConfirmation(){confirming=false;if(armed&&!navBlocked)schedule(500);}
    private int generation, failures, navGeneration;
    private long activeUntil,cloudRetryUntil;
    private String pending, lastStatus="";
    private OdinRealtime cloud;
    private final OdinMusicMix musicMix;
    private final Runnable mixPulse=new Runnable(){public void run(){if(talking&&ttsReady){musicMix.hold();h.postDelayed(this,800);}}};
    private final Runnable retry=()->listen(false);
    private final Runnable timeout=()->{if(listening){finishRecognition();schedule(700);}};
    private final Runnable speechDeadline=this::speechExpired;
    private void speechExpired(){if(!ttsReady){resetTts("Odín: voz local no respondió.");}else{stopSpeech();schedule(400);}}
    private void resetTts(String reason){stopSpeech();ttsReady=false;ttsGeneration++;TextToSpeech old=tts;tts=null;if(old!=null)try{old.shutdown();}catch(Exception ignored){}show(reason);schedule(500);}
    RushVoiceAssistant(Context context,Output status,Output action,java.util.function.BooleanSupplier foregroundAllowed){
        this.context=context;this.status=status;this.action=action;this.foregroundAllowed=foregroundAllowed;
        musicMix=new OdinMusicMix(context);localSpeech=new OdinLocalSpeech(context);
    }
    private void show(String s){if(!s.equals(lastStatus)){lastStatus=s;status.accept(s);}}
    private boolean fallbackCapturing;
    boolean isListening(){return localSpeech!=null&&localSpeech.isCapturing()||fallbackCapturing;}
    String phase(){if(localSpeech!=null&&localSpeech.isolationBlocked())return "blocked";if(enrolling)return "enrolling";if(confirming)return "confirming";if(navBlocked)return "navigation";if(talking)return "speaking";if(cloud!=null)return cloud.phase();if(isListening())return "listening";if(listening||cloudStarting)return "starting";if(bundledFailed)return "recovering";return armed?"waiting":"idle";}
    boolean isolationReady(){return localSpeech!=null&&localSpeech.isolationReady();}
    private final Runnable expireIsolation=this::expirePausedIsolation;
    private void expirePausedIsolation(){if(!armed&&localSpeech!=null){if(localSpeech.isolationReady())localSpeech.blockIsolation();status.accept("Aislamiento: pausa prolongada; prepara nuevamente.");}}
    void suspendForeground(){
        // No capture without the foreground service. Keep only the existing RAM
        // reference briefly while switching applications; screen-off/cancel wipes it.
        confirming=false;cancelEnrollment();h.removeCallbacks(recoverLocal);h.removeCallbacks(retry);
        armed=false;manual=false;navBlocked=false;activeUntil=0;finishRecognition();closeCloud();stopSpeech();
        h.removeCallbacks(expireIsolation);h.postDelayed(expireIsolation,60000);
        show("Odín: micrófono cerrado fuera de Rush."); 
    }
    private boolean androidLocalAvailable(){try{return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(context);}catch(Exception e){return false;}}
    private boolean localAvailable(){return !bundledFailed;}
    void arm(){
        h.removeCallbacks(expireIsolation);
        if(armed){if(!listening&&!talking&&cloud==null&&!enrolling&&!confirming)schedule(400);return;}
        armed=true;failures=0;bundledFailed=false;bundledFailures=0;
        if(!localAvailable()){show("Odín: reconocimiento local no disponible. Pulsa para hablar.");return;}
        show("Odín atento · espera por nombre local");schedule(500);
    }
    void start(){
        h.removeCallbacks(expireIsolation);confirming=false;cancelEnrollment();
        if(cloud!=null){closeCloud();activeUntil=0;}
        stopSpeech();finishRecognition();h.removeCallbacks(recoverLocal);localSpeech.clearRouteBlock();armed=true;failures=0;manual=true;bundledFailed=false;bundledFailures=0;
        activeUntil=SystemClock.elapsedRealtime()+windowMillis();listen(true);
    }
    private void schedule(long delay){
        h.removeCallbacks(retry);
        if(armed&&!confirming&&!enrolling&&!navBlocked&&!talking&&cloud==null&&!cloudStarting&&localAvailable())h.postDelayed(retry,delay);
    }
    private void listen(boolean explicit){
        if(!armed||confirming||enrolling||navBlocked||talking||cloud!=null||cloudStarting||listening)return;
        if(localSpeech.isolationBlocked()){bundledFailure(false,"");return;}
        if(!explicit&&musicPriorityWait()){waitForMusic();return;}
        if(!OdinMediaMic.musicActive(context))localSpeech.clearRouteBlock();
        explicitCapture=explicit;
        activeAtListen=OdinCommandSession.active(explicit,background,strictWake(),SystemClock.elapsedRealtime(),activeUntil);
        if(!bundledFailed){
            final int ticket=++generation;
            boolean wakeOnly=!activeAtListen;
            listening=true;local=true;lastCaptureProgress=SystemClock.elapsedRealtime();h.removeCallbacks(captureWatchdog);h.postDelayed(captureWatchdog,OdinMediaMic.musicPriority(context)?500:2000);
            show(wakeOnly?"Odín atento · esperando nombre":"Odín escuchando comando…");
            long expires=activeAtListen&&!explicit?activeUntil:0L;
            final boolean[] firstMeter={true};
            localSpeech.start(wakeOnly,expires,phrase->{
                if(ticket!=generation)return;finishRecognition();failures=0;bundledFailures=0;
                if(OdinCommandSession.SHORT_WAKE.equals(phrase)){
                    // The name alone was too short for identity: no command, no cloud
                    // and no TTS. Only a subsequent fully verified turn can dispatch.
                    activeUntil=!strictWake()&&foregroundAllowed.getAsBoolean()?SystemClock.elapsedRealtime()+8000L:0;
                    status.accept("Etapa: nombre breve sin verificar · di una frase completa");
                    show(activeUntil>0?"Odín: di tu instrucción completa; todavía debes verificar tu voz.":"Odín: di Odín y la orden juntos.");schedule(100);return;
                }
                if(phrase.isEmpty()){if(activeAtListen){
                    if(OdinCommandSession.retryWindow(true,background,strictWake(),SystemClock.elapsedRealtime(),activeUntil)){status.accept("Etapa: esperando otra instrucción dentro de la ventana");schedule(100);return;}
                    activeUntil=0;status.accept("Resultado: no se aceptó una instrucción. Revisa la etapa de diagnóstico y di Odín de nuevo.");}schedule(350);return;}
                handle(phrase);
            },diagnostic->{if(ticket==generation){lastCaptureProgress=SystemClock.elapsedRealtime();if(explicit&&firstMeter[0]&&diagnostic.startsWith("Micrófono: ")){firstMeter[0]=false;activeUntil=lastCaptureProgress+windowMillis();}status.accept(diagnostic);}},()->{
                if(ticket!=generation)return;finishRecognition();bundledFailure(explicit,"Odín: micrófono local interrumpido. Recuperación automática.");
            });
            return;
        }
        local=androidLocalAvailable();
        if(!explicit||background||OdinVoiceProfile.enabled(context)||OdinVoiceProfile.hiFi(context)){show("Odín: motor local no disponible; no se usará reconocimiento alternativo con Hi-Fi o Voice ID.");status.accept("Etapa: motor local no disponible · revisa aislamiento o permiso");return;}
        if(!local&&!SpeechRecognizer.isRecognitionAvailable(context)){show("Odín: no hay reconocimiento de voz instalado.");return;}
        final int ticket=++generation;
        try{
            rec=local?SpeechRecognizer.createOnDeviceSpeechRecognizer(context):SpeechRecognizer.createSpeechRecognizer(context);
            rec.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){if(ticket==generation)fallbackCapturing=true;if(ticket==generation&&explicit)show(local?"Odín escuchando…":"Odín escuchando · proveedor Android puede usar internet");}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){if(ticket==generation)fallbackCapturing=false;}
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
    private boolean cloudForeground(){return armed&&!background&&!navBlocked&&!confirming&&!enrolling&&foregroundAllowed.getAsBoolean();}
    private boolean protectedCloudAllowed(){SharedPreferences p=context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE);return OdinCloudPolicy.allowed(p.getBoolean("protectedCloud",false),OdinVoiceProfile.enabled(context),localSpeech!=null&&localSpeech.isolationReady(),cloudForeground(),endpointReady(p));}
    private boolean endpointReady(SharedPreferences p){return p.getString("endpoint","").startsWith("https://")&&!p.getString("token","").trim().isEmpty();}
    private String cloudBlocker(SharedPreferences p){return OdinCloudPolicy.blocker(p.getBoolean("protectedCloud",false),OdinVoiceProfile.enabled(context),localSpeech!=null&&localSpeech.isolationReady(),cloudForeground(),endpointReady(p));}
    private void handle(String raw){
        boolean active=activeAtListen;
        String wake=OdinWake.afterWake(raw);
        if(!active&&wake==null){show("Odín atento · espera por nombre local");schedule(650);return;}
        String phrase=wake==null?raw:wake;
        status.accept("Escuché: "+(raw.length()>160?raw.substring(0,160):raw));
        if(OdinCommandSession.localWakeOnly(wake)){
            activeUntil=SystemClock.elapsedRealtime()+windowMillis();
            status.accept("Etapa: nombre aceptado · "+(strictWake()?"repite Odín con la orden":"esperando tu instrucción verificada"));
            status.accept("Resultado: "+(strictWake()?"Di Odín y la orden juntos.":"Di tu comando después del aviso."));
            speak(strictWake()?"Di Odín y tu comando.":"Te escucho.");return;
        }
        if(OdinWake.sleep(phrase)){activeUntil=0;manual=false;speak("Aquí estaré cuando me necesites.");return;}
        activeUntil=SystemClock.elapsedRealtime()+windowMillis();
        String command=VoiceCommand.parse(phrase);
        if(!command.isEmpty()){status.accept("Etapa: instrucción reconocida · enviando al launcher");status.accept("Comando: "+command);try{action.accept(command);}catch(RuntimeException e){status.accept("Resultado: no se pudo ejecutar el comando.");}schedule(900);return;}
        SharedPreferences p=context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE);
        if(!background&&p.getBoolean("brainEnabled",true)){
            OdinBrain.Match inferred=OdinBrain.classify(phrase);
            if(inferred.found()){
                status.accept("Brain: "+OdinBrain.label(inferred.action)+" · similitud "+Math.round(inferred.score*100)+"%"+(inferred.readOnly?" · consulta":" · confirmar estacionado"));
                status.accept("Etapa: intención interpretada · "+(inferred.readOnly?"consulta":"confirmación requerida"));
                status.accept("Comando: "+inferred.action+" (Brain)");
                try{action.accept(inferred.readOnly?inferred.action:"brain:"+inferred.action);}catch(RuntimeException e){status.accept("Resultado: no se pudo procesar intención.");}
                schedule(900);return;
            }
        }
        String endpoint=p.getString("endpoint",""),token=p.getString("token","");
        boolean protectedSession=protectedCloudAllowed()&&SystemClock.elapsedRealtime()>=cloudRetryUntil;
        if(protectedSession){
            cloudStarting=true;show("Odín conectando conversación IA…");
            cloud=new OdinRealtime(context,endpoint,token,phrase,this::show,action,()->{
                cloud=null;cloudStarting=false;activeUntil=0;
                if(armed&&!navBlocked){schedule(1800);}
            },localSpeech,this::protectedCloudAllowed,this::strictWake,delay->cloudRetryUntil=SystemClock.elapsedRealtime()+delay,this::dispatchCloudLocal);cloud.start();cloudStarting=false;return;
        }
        if(phrase.trim().isEmpty()){status.accept("Resultado: Odín activado. Di tu comando.");speak("Te escucho.");}
        else{String reason=SystemClock.elapsedRealtime()<cloudRetryUntil?"reintento IA temporalmente aplazado":cloudBlocker(p);status.accept("IA protegida: "+reason);status.accept("Resultado: frase no reconocida como comando local. "+reason);speak("No reconocí una instrucción local. Prueba con una orden corta, como siguiente canción o baja el volumen.");}
    }
    void refreshPolicy(){localSpeech.clearRouteBlock();confirming=false;cancelEnrollment();finishRecognition();if(!OdinVoiceProfile.enabled(context)&&localSpeech!=null)localSpeech.clearIsolation();if(!localSpeech.isolationBlocked()){bundledFailed=false;bundledFailures=0;h.removeCallbacks(recoverLocal);}closeCloud();stopSpeech();activeUntil=0;if(armed)schedule(400);}
    void beforeVolumeChange(){musicMix.suppressUntilEnd();if(cloud!=null)cloud.beforeVolumeChange();}
    private void dispatchCloudLocal(String cmd){
        if(!strictWake()&&foregroundAllowed.getAsBoolean())activeUntil=SystemClock.elapsedRealtime()+windowMillis();
        action.accept(cmd);schedule(900);
    }
    String cloudCallToken(){return cloud==null?"":cloud.callToken();}
    void readFor(String token,String text){if(cloud!=null)cloud.report(token,text);}
    void credentialsChanged(){cloudRetryUntil=0;}
    void readAsync(String text){if(!armed||navBlocked||isSpeaking()||cloudStarting||(listening&&activeAtListen))return;read(text);}
    void read(String text){
        if(cloud!=null)return;
        if(armed&&!navBlocked)speak(text);
    }
    private void speak(String s){
        if(!armed||navBlocked)return;
        if(!context.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getBoolean("readReplies",true)){schedule(500);return;}
        finishRecognition();h.removeCallbacks(retry);stopSpeech();talking=true;pending=s;
        show("Odín respondiendo…");
        if(ttsReady&&tts!=null){play();return;}
        if(tts!=null){h.postDelayed(speechDeadline,12000);return;}
        final int ticket=++ttsGeneration;
        tts=new TextToSpeech(context.getApplicationContext(),result->h.post(()->{
            if(tts==null||ticket!=ttsGeneration)return;
            if(result!=TextToSpeech.SUCCESS){resetTts("Odín: voz local no disponible.");return;}
            try{
                Voice best=null;int score=-1;
                for(Voice v:tts.getVoices()){
                    if(v==null||v.isNetworkConnectionRequired()||!"es".equals(v.getLocale().getLanguage())||v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))continue;
                    int rank=("CL".equals(v.getLocale().getCountry())?100:"MX".equals(v.getLocale().getCountry())?60:20)+v.getQuality()/100;
                    if(rank>score){best=v;score=rank;}
                }
                if(best==null||tts.setVoice(best)!=TextToSpeech.SUCCESS){resetTts("Odín: instala una voz española local.");return;}
                tts.setPitch(.78f);tts.setSpeechRate(.91f);
                tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                    public void onStart(String id){}
                    public void onDone(String id){h.post(()->{if(id.equals("odin-"+speechSeq)){stopSpeech();schedule(500);}});}
                    public void onError(String id){h.post(()->{if(id.equals("odin-"+speechSeq)){stopSpeech();status.accept("Odín: no pudo reproducir la respuesta; consúltala en pantalla.");schedule(500);}});}
                });
                ttsReady=true;if(talking)play();
            }catch(Exception e){resetTts("Odín: error de voz local.");}
        }));
        h.postDelayed(speechDeadline,12000);
    }
    private int speechSeq;
    private void play(){
        if(!talking||pending==null)return;
        h.removeCallbacks(speechDeadline);
        musicMix.hold();h.removeCallbacks(mixPulse);h.postDelayed(mixPulse,800);
        String s=pending;pending=null;
        if(tts.speak(s,TextToSpeech.QUEUE_FLUSH,null,"odin-"+(++speechSeq))==TextToSpeech.ERROR){stopSpeech();status.accept("Odín: no pudo reproducir la respuesta; consúltala en pantalla.");schedule(500);return;}
        h.postDelayed(speechDeadline,20000);
    }
    private void stopSpeech(){
        if(talking&&activeUntil>0&&!strictWake())activeUntil=SystemClock.elapsedRealtime()+windowMillis();
        speechSeq++;talking=false;pending=null;h.removeCallbacks(speechDeadline);
        if(tts!=null)try{tts.stop();}catch(Exception ignored){}
        h.removeCallbacks(mixPulse);musicMix.finish();
    }
    private void finishRecognition(){
        ++generation;listening=false;fallbackCapturing=false;h.removeCallbacks(timeout);h.removeCallbacks(captureWatchdog);if(localSpeech!=null)localSpeech.cancel();
        SpeechRecognizer old=rec;rec=null;if(old!=null){try{old.cancel();old.destroy();}catch(Exception ignored){}}
    }
    private void closeCloud(){OdinRealtime old=cloud;cloud=null;cloudStarting=false;if(old!=null)old.close();}
    void navigationPriority(){
        cancelEnrollment();if(!armed)return;
        navBlocked=true;++navGeneration;
        h.removeCallbacks(retry);finishRecognition();closeCloud();stopSpeech();activeUntil=0;
        h.removeCallbacks(retry);
    }
    void navigationFinished(){
        if(!navBlocked)return;
        navBlocked=false;
        if(armed)schedule(800);
    }
    void cancel(){h.removeCallbacks(expireIsolation);confirming=false;cancelEnrollment();h.removeCallbacks(recoverLocal);armed=false;navBlocked=false;manual=false;activeUntil=0;++navGeneration;h.removeCallbacks(retry);finishRecognition();if(localSpeech!=null)localSpeech.clearIsolation();closeCloud();stopSpeech();show("Odín: micrófono cerrado.");}
    void close(){cancel();musicMix.close();h.removeCallbacksAndMessages(null);if(localSpeech!=null){localSpeech.close();localSpeech=null;}if(tts!=null){tts.shutdown();tts=null;}}
}