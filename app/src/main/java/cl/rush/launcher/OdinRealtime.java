package cl.rush.launcher;

import android.content.Context;
import android.media.*;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.*;
import android.util.Base64;
import okhttp3.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

final class OdinRealtime {
    private static final MediaType JSON=MediaType.get("application/json; charset=utf-8");
    private static final int RATE=24000;
    private final Context context;
    private final String endpoint,token,initial;
    private final RushVoiceAssistant.Output status,action;
    private final Runnable ended;
    private final java.util.function.LongConsumer cooldown;
    private final RushVoiceAssistant.Output localAction;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).build();
    private final OdinMusicMix musicMix;
    private final OdinLocalSpeech protectedMic;
    private final java.util.function.BooleanSupplier protectedAllowed,strictWake;
    String phase(){if(!streaming)return "connecting";if(protectedMic!=null&&protectedMic.isCapturing())return "listening";if(responseActive||writerBusy||!output.isEmpty()||playbackPending())return "speaking";return pendingCall!=null?"dispatch":"waiting";}
    private boolean turnCapturing;
    private boolean playbackPending(){AudioTrack p=player;try{return p!=null&&protectedWritten>Integer.toUnsignedLong(p.getPlaybackHeadPosition());}catch(RuntimeException e){return false;}}
    private volatile long protectedWritten,lastDelta;
    private volatile boolean writerBusy;
    private final Runnable turnTick=this::checkProtectedTurn;
    private boolean protectedMode(){return protectedMic!=null;}
    private boolean allowed(){return !protectedMode()||protectedAllowed.getAsBoolean();}
    private volatile OdinMediaMic mediaMic;
    private static final class AudioChunk{final int epoch;final byte[] bytes;AudioChunk(int e,byte[] b){epoch=e;bytes=b;}}
    private final ArrayBlockingQueue<AudioChunk> output=new ArrayBlockingQueue<>(100);
    private final Object playbackLock=new Object();
    private volatile WebSocket ws;
    private volatile AudioRecord recorder;
    private volatile AudioTrack player;
    private int playbackRate=48000;
    private OdinStereoPcm stereo;
    private volatile boolean closed,streaming;
    private volatile String outputItem;
    private volatile long outputStart,outputFrames;
    private volatile String activeResponseId="",blockedResponseId="";
    private volatile boolean responseActive;private boolean followupRequested;private volatile long responseProgress;private long turnProgress;
    private volatile AcousticEchoCanceler aec;
    private volatile NoiseSuppressor ns;
    private final AtomicInteger epoch=new AtomicInteger();
    private String pendingCall;
    private final Runnable callTimeout=()->{if(pendingCall!=null)completeCall("No hay una lectura confirmada disponible.");};
    private final Runnable idle=()->close();
    private final Runnable handshakeDeadline=()->{if(!closed&&!streaming)fail("Odín: la sesión IA no confirmó conexión. Comandos locales disponibles.");};

    OdinRealtime(Context c,String endpoint,String token,String initial,RushVoiceAssistant.Output status,RushVoiceAssistant.Output action,Runnable ended,OdinLocalSpeech mic,java.util.function.BooleanSupplier allowed,java.util.function.BooleanSupplier strict,java.util.function.LongConsumer cooldown,RushVoiceAssistant.Output localAction){
        context=c;this.endpoint=endpoint;this.token=token;this.initial=initial;this.status=status;this.action=action;this.ended=ended;protectedMic=java.util.Objects.requireNonNull(mic);protectedAllowed=allowed;strictWake=strict;this.cooldown=cooldown;this.localAction=localAction;
        musicMix=new OdinMusicMix(c);
    }
    private static JSONObject obj(Object... kv){JSONObject j=new JSONObject();try{for(int i=0;i<kv.length;i+=2)j.put((String)kv[i],kv[i+1]);}catch(JSONException e){throw new IllegalArgumentException(e);}return j;}
    void start(){
        h.postDelayed(idle,90000);
        h.postDelayed(handshakeDeadline,30000);
        new Thread(()->{
            try{
                Request req=new Request.Builder().url(endpoint).header("Authorization","Bearer "+token).post(RequestBody.create("{}",JSON)).build();
                String secret;
                try(Response r=http.newBuilder().readTimeout(15,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build().newCall(req).execute()){
                    if(!r.isSuccessful()){
                        int code=r.code();long delay=code==429?60000L:code==401||code==403?120000L:15000L;
                        if(code==429)try{delay=Math.max(delay,Math.min(300000L,Long.parseLong(r.header("Retry-After","60"))*1000L));}catch(NumberFormatException ignored){}
                        final long retry=delay;final String reason=code==429?"límite temporal del servidor":code==401||code==403?"credenciales rechazadas":code==503?"servicio no configurado o temporalmente no disponible":"servidor HTTP "+code;
                        h.post(()->{if(!closed){cooldown.accept(retry);fail("IA protegida: "+reason+". Comandos locales disponibles.");}});return;
                    }
                    if(r.body()==null)throw new IllegalStateException();
                    secret=new JSONObject(r.body().string()).getString("value");
                }
                if(closed)return;
                Request connect=new Request.Builder().url("wss://api.openai.com/v1/realtime?model=gpt-realtime").header("Authorization","Bearer "+secret).build();
                WebSocket created=http.newWebSocket(connect,new WebSocketListener(){
                    @Override public void onOpen(WebSocket w,Response r){
                        if(closed){w.cancel();return;}ws=w;
                        JSONObject tool=obj("type","function","name","rush_action","description","Solicita un comando autorizado de RushLauncher en español. Nunca confirma que se haya ejecutado.","parameters",obj("type","object","properties",obj("phrase",obj("type","string")),"required",new JSONArray().put("phrase"),"additionalProperties",false));
                        JSONObject format=obj("type","audio/pcm","rate",RATE);
                        JSONObject session=obj("type","realtime","instructions","Eres Odín, copiloto amable de Toyota Rush. Habla español de Chile con voz masculina profunda, respuestas breves y naturales. No inventes datos del vehículo, clima, tráfico, ubicación ni ejecución de acciones. Para acciones usa rush_action con una frase corta; respeta confirmaciones de pantalla y vehículo estacionado. Si se despide, invita a cerrar la sesión. No controles hardware crítico.","output_modalities",new JSONArray().put("audio"),"audio",obj("input",obj("format",format,"noise_reduction",protectedMode()?JSONObject.NULL:obj("type","near_field"),"turn_detection",protectedMode()?JSONObject.NULL:obj("type","server_vad","threshold",0.65,"prefix_padding_ms",300,"silence_duration_ms",650,"create_response",true,"interrupt_response",true)),"output",obj("format",format,"voice","cedar")),"tools",new JSONArray().put(tool),"tool_choice","auto");
                        send(obj("type","session.update","session",session));
                    }
                    @Override public void onMessage(WebSocket w,String text){if(!closed)event(text);}
                    @Override public void onClosing(WebSocket w,int code,String reason){w.close(code,null);h.post(()->{if(!closed){cooldown.accept(10000L);fail("IA protegida: conexión cerrada; comandos locales disponibles.");}});}
                    @Override public void onFailure(WebSocket w,Throwable t,Response r){int code=r==null?0:r.code();long delay=code==429?60000L:code==401||code==403?120000L:10000L;if(code==429&&r!=null)try{delay=Math.max(delay,Math.min(300000L,Long.parseLong(r.header("Retry-After","60"))*1000L));}catch(NumberFormatException ignored){}final long retry=delay;h.post(()->{if(!closed){cooldown.accept(retry);fail("Odín: conexión IA no disponible; reintento temporalmente aplazado.");}}); }
                    @Override public void onClosed(WebSocket w,int code,String reason){h.post(OdinRealtime.this::close);}
                });
                ws=created;if(closed)created.cancel();
            }catch(Exception e){h.post(()->{if(!closed){cooldown.accept(10000L);fail("Odín: servidor de sesiones no disponible. Comandos locales activos.");}});}
        },"odin-connect").start();
    }
    private boolean send(JSONObject j){WebSocket w=ws;if(closed||w==null)return false;boolean ok=w.send(j.toString());if(!ok)h.post(()->fail("IA protegida: no se pudo enviar una operación."));return ok;}
    private void event(String raw){
        try{
            JSONObject e=new JSONObject(raw);String type=e.optString("type");
            switch(type){
                case "session.updated":h.post(()->{if(closed||streaming)return;if(!allowed()){close();return;}try{startAudio();h.removeCallbacks(handshakeDeadline);status.accept(protectedMode()?"IA protegida: conversación por turnos verificados":"Odín · conversación IA activa");String phrase=initial.trim().isEmpty()?"Hola Odín":initial;if(!send(obj("type","conversation.item.create","item",obj("type","message","role","user","content",new JSONArray().put(obj("type","input_text","text",phrase)))))||!send(obj("type","response.create"))){fail("IA protegida: no se pudo iniciar respuesta.");return;}responseActive=true;responseProgress=SystemClock.elapsedRealtime();if(protectedMode())h.postDelayed(turnTick,300);}catch(Exception ex){fail("Odín: no se pudo abrir audio dúplex.");}});break;
                case "response.created":activeResponseId=e.optJSONObject("response")==null?"":e.optJSONObject("response").optString("id");h.post(()->{responseActive=true;responseProgress=SystemClock.elapsedRealtime();});break;
                case "response.done":{JSONObject response=e.optJSONObject("response");String finish=response==null?"":response.optString("status");h.post(()->{responseActive=false;if(protectedMode()&&("failed".equals(finish)||"incomplete".equals(finish)||"cancelled".equals(finish))){fail("Odín: respuesta IA interrumpida; comandos locales disponibles.");return;}maybeFollowup();});break;}
                case "input_audio_buffer.speech_started":if(protectedMode())break;blockedResponseId=activeResponseId;h.post(()->{if(!closed){interrupt();h.removeCallbacks(idle);h.postDelayed(idle,90000);status.accept("Odín escuchando…");}});break;
                case "response.output_audio.delta":
                    if(!streaming||closed||(!blockedResponseId.isEmpty()&&blockedResponseId.equals(e.optString("response_id"))))break;
                    String item=e.optString("item_id");
                    if(!item.equals(outputItem)){outputItem=item;AudioTrack p=player;outputStart=p==null?0:Integer.toUnsignedLong(p.getPlaybackHeadPosition());outputFrames=0;h.post(()->{if(!closed)status.accept("Odín respondiendo…");});}
                    byte[] pcm=Base64.decode(e.getString("delta"),Base64.DEFAULT);outputFrames+=pcm.length/2;lastDelta=SystemClock.elapsedRealtime();responseProgress=lastDelta;
                    if(!output.offer(new AudioChunk(epoch.get(),pcm)))h.post(()->fail("Odín: audio saturado. Reinicia la conversación."));
                    break;
                case "response.function_call_arguments.done":
                    h.post(()->function(e));break;
                case "error":h.post(()->fail("Odín: la sesión IA rechazó una operación."));break;
            }
        }catch(Exception e){h.post(()->fail("Odín: respuesta IA no válida."));}
    }
    private void function(JSONObject e){
        if(closed)return;if(!allowed()){close();return;}
        String id=e.optString("call_id");
        if(id.isEmpty())return;
        if(pendingCall!=null){sendOutput(id,"Hay una consulta pendiente.");return;}
        String phrase="";
        try{phrase=new JSONObject(e.optString("arguments")).optString("phrase");}catch(Exception ignored){}
        if(!"rush_action".equals(e.optString("name"))){sendOutput(id,"Función no autorizada.");return;}
        if(OdinWake.sleep(phrase)){sendOutput(id,"Cerrando sesión.");h.postDelayed(this::close,900);return;}
        String cmd=VoiceCommand.parse(phrase);
        if(cmd.isEmpty()){sendOutput(id,"Comando no admitido por el launcher.");return;}
        if(protectedMode()&&!OdinVerifiedTurn.readOnly(cmd)){sendOutput(id,"La IA protegida solo consulta datos. Para acciones, di el comando local exacto en el siguiente turno.");return;}
        if(OdinVerifiedTurn.readOnly(cmd)){
            pendingCall=id;h.postDelayed(callTimeout,3500);action.accept(cmd);
        }else{action.accept(cmd);sendOutput(id,"Solicitud enviada al launcher. La ejecución no está confirmada; puede exigir vehículo estacionado o selección en pantalla.");}
    }
    String callToken(){return closed||pendingCall==null?"":pendingCall;}
    boolean report(String id,String value){if(closed||pendingCall==null||!pendingCall.equals(id))return false;completeCall(value);return true;}
    private void completeCall(String value){String id=pendingCall;pendingCall=null;h.removeCallbacks(callTimeout);if(id!=null)sendOutput(id,value);}
    private void sendOutput(String id,String value){if(!send(obj("type","conversation.item.create","item",obj("type","function_call_output","call_id",id,"output",value)))){fail("IA protegida: no se pudo devolver consulta.");return;}followupRequested=true;maybeFollowup();}
    private void maybeFollowup(){if(!closed&&followupRequested&&!responseActive&&pendingCall==null){followupRequested=false;if(!send(obj("type","response.create"))){fail("IA protegida: no se pudo solicitar respuesta.");return;}responseActive=true;responseProgress=SystemClock.elapsedRealtime();}}
    /** Called with playbackLock held. No AudioTrack exists during connection or mic capture. */
    private AudioTrack openPlayer(){
        AudioManager audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        if(OdinVoiceProfile.hiFi(context)&&OdinMediaMic.callMode(audio))throw new IllegalStateException("call route");
        int rate=OdinStereoPcm.preferredRate(audio==null?null:audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE));
        int out=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
        if(out<=0&&rate!=48000){rate=48000;out=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);}
        if(out<=0)throw new IllegalStateException("stereo unavailable");
        AudioTrack track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(Math.max(out,rate*4/10)).setTransferMode(AudioTrack.MODE_STREAM).build();
        try{
            if(track.getState()!=AudioTrack.STATE_INITIALIZED)throw new IllegalStateException("stereo not initialized");
            playbackRate=rate;stereo=new OdinStereoPcm(rate);protectedWritten=0;track.play();player=track;return track;
        }catch(RuntimeException e){try{track.release();}catch(RuntimeException ignored){}throw e;}
    }
    private void releasePlayer(){
        AudioTrack p=player;player=null;protectedWritten=0;
        if(stereo!=null){stereo.reset();stereo=null;}
        if(p!=null){
            try{p.pause();p.flush();}catch(RuntimeException ignored){}
            try{p.release();}catch(RuntimeException ignored){}
        }
    }
    private void startAudio() throws java.io.IOException {
        streaming=true;
        new Thread(()->{
            int stamp=epoch.get();boolean reported=false;
            try{
                while(!closed){
                    AudioChunk chunk;byte[] bytes=null;
                    synchronized(playbackLock){
                        if(closed)break;
                        int now=epoch.get();if(now!=stamp){stamp=now;releasePlayer();reported=false;}
                        chunk=output.poll();writerBusy=chunk!=null;
                        if(chunk!=null&&chunk.epoch==stamp){
                            if(player==null){openPlayer();reported=false;}
                            bytes=stereo.convert(chunk.bytes);
                        }else if(chunk==null){
                            if(playbackPending()){
                                if(!responseActive&&SystemClock.elapsedRealtime()-lastDelta>8000)throw new IllegalStateException("playback drain timeout");
                                musicMix.hold();
                            }
                            else{
                                musicMix.finish();
                                if(player!=null&&SystemClock.elapsedRealtime()-lastDelta>(responseActive?1500:350)){releasePlayer();reported=false;}
                            }
                        }
                    }
                    if(bytes==null){writerBusy=false;Thread.sleep(20);continue;}
                    int at=0;long lastWrite=SystemClock.elapsedRealtime();
                    try{
                        while(!closed&&stamp==epoch.get()&&at<bytes.length){
                            int n;String diagnostic=null;
                            synchronized(playbackLock){
                                AudioTrack p=player;
                                if(closed||stamp!=epoch.get()||p==null)break;
                                if(OdinVoiceProfile.hiFi(context)){
                                    AudioDeviceInfo route=p.getRoutedDevice();
                                    AudioManager audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
                                    if(OdinMediaMic.callMode(audio)||(route!=null&&route.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_SCO))throw new IllegalStateException("call route");
                                }
                                musicMix.hold();n=p.write(bytes,at,Math.min(3840,bytes.length-at),AudioTrack.WRITE_NON_BLOCKING);
                                if(n>0){if(n%4!=0)throw new IllegalStateException("unaligned stereo frame");protectedWritten+=n/4;if(!reported&&p.getRoutedDevice()!=null){reported=true;diagnostic=OdinAudioDiagnostics.playback(p);}}
                            }
                            if(diagnostic!=null){final String message=diagnostic;h.post(()->{if(!closed)status.accept(message);});}
                            if(n<0)throw new IllegalStateException("audio write");
                            if(n==0){if(SystemClock.elapsedRealtime()-lastWrite>5000)throw new IllegalStateException("playback write timeout");Thread.sleep(10);continue;}
                            at+=n;lastWrite=SystemClock.elapsedRealtime();
                        }
                    }finally{java.util.Arrays.fill(bytes,(byte)0);java.util.Arrays.fill(chunk.bytes,(byte)0);}
                    writerBusy=false;
                }
            }catch(Exception e){if(!closed)h.post(()->fail("Odín: reproducción multimedia interrumpida."));}
            finally{synchronized(playbackLock){releasePlayer();writerBusy=false;}musicMix.finish();}
        },"odin-speaker").start();
    }
    private boolean playbackIdle(){synchronized(playbackLock){return !writerBusy&&output.isEmpty()&&player==null&&SystemClock.elapsedRealtime()-lastDelta>650;}}
    private void checkProtectedTurn(){
        if(closed||!protectedMode())return;
        if(!allowed()){fail("IA protegida: perfil, aislamiento o permiso dejaron de estar activos.");return;}
        long now=SystemClock.elapsedRealtime();if(responseActive&&now-responseProgress>25000){cooldown.accept(10000L);fail("IA protegida: respuesta sin progreso; comandos locales disponibles.");return;}
        if(turnCapturing&&OdinMediaMic.musicPriority(context)&&OdinMediaMic.musicActive(context)){status.accept("Odín: música prioritaria · captura cerrada.");close();return;}
        if(turnCapturing&&now-turnProgress>8000){fail("IA protegida: captura local sin respuesta.");return;}
        if(streaming&&!turnCapturing&&!responseActive&&!followupRequested&&pendingCall==null&&playbackIdle()){
            if(OdinMediaMic.musicPriority(context)&&OdinMediaMic.musicActive(context)){status.accept("Odín: música prioritaria · conversación en espera manual.");close();return;}
            turnCapturing=true;turnProgress=now;status.accept("IA protegida: escuchando turno local");
            protectedMic.startProtected((phrase,audio)->{
                turnCapturing=false;if(closed)return;if(!allowed()){close();return;}
                if(phrase.isEmpty()||audio==null){status.accept("IA protegida: sin turno vocal verificado");return;}
                h.removeCallbacks(idle);h.postDelayed(idle,90000);
                String wake=OdinWake.afterWake(phrase);
                if(!OdinCommandSession.followupAllowed(strictWake.getAsBoolean(),wake)){status.accept("Etapa: falta nombre Odín en modo estricto · turno no enviado");return;}
                String instruction=wake==null?phrase:wake;
                if(instruction.isEmpty()){status.accept("Etapa: nombre aceptado · di Odín y la instrucción");return;}
                if(OdinWake.sleep(instruction)){close();return;}
                String cmd=VoiceCommand.parse(instruction);
                if(!cmd.isEmpty()&&!OdinVerifiedTurn.readOnly(cmd)){status.accept("Comando: "+cmd);
                    // End cloud before local dispatch: asynchronous replies can use local
                    // TTS rather than disappearing or entering an unrelated tool result.
                    close();try{localAction.accept(cmd);}catch(RuntimeException e){status.accept("Resultado: no se pudo ejecutar comando local.");}return;}
                if(!send(obj("type","input_audio_buffer.clear"))){fail("IA protegida: no se pudo iniciar envío.");return;}
                for(int at=0;at<audio.length;at+=9600){byte[] chunk=java.util.Arrays.copyOfRange(audio,at,Math.min(audio.length,at+9600));try{if(!allowed()||!send(obj("type","input_audio_buffer.append","audio",Base64.encodeToString(chunk,Base64.NO_WRAP)))){fail("IA protegida: envío interrumpido.");return;}}finally{java.util.Arrays.fill(chunk,(byte)0);}}
                if(!send(obj("type","input_audio_buffer.commit"))||!send(obj("type","response.create"))){fail("IA protegida: envío no confirmado.");return;}responseActive=true;responseProgress=SystemClock.elapsedRealtime();status.accept("IA protegida: turno verificado enviado");
            },msg->{if(!closed){turnProgress=SystemClock.elapsedRealtime();status.accept(msg);}},()->fail("IA protegida: captura aislada no disponible."));
        }
        if(!closed)h.postDelayed(turnTick,300);
    }
    private void interrupt(){
        synchronized(playbackLock){epoch.incrementAndGet();output.clear();musicMix.finish();AudioTrack p=player;String id=outputItem;outputItem=null;
        if(p!=null)try{
            long frames=Math.max(0,Integer.toUnsignedLong(p.getPlaybackHeadPosition())-outputStart);
            long sourceFrames=frames*RATE/playbackRate;
            if(id!=null&&sourceFrames<outputFrames)send(obj("type","conversation.item.truncate","item_id",id,"content_index",0,"audio_end_ms",Math.min(sourceFrames,outputFrames)*1000/RATE));
        }catch(Exception ignored){}
        releasePlayer();
        }
    }
    void beforeVolumeChange(){musicMix.suppressUntilEnd();}
    private void fail(String msg){if(closed)return;status.accept(msg);close();}
    void close(){
        if(closed)return;closed=true;streaming=false;if(protectedMic!=null)protectedMic.cancel();h.removeCallbacksAndMessages(null);output.clear();epoch.incrementAndGet();
        WebSocket w=ws;ws=null;if(w!=null)w.cancel();
        OdinMediaMic r=mediaMic;mediaMic=null;recorder=null;if(r!=null)r.close();
        synchronized(playbackLock){releasePlayer();}
        if(aec!=null)aec.release();if(ns!=null)ns.release();musicMix.close();
        http.dispatcher().cancelAll();http.connectionPool().evictAll();ended.run();
    }
}