package cl.rush.launcher;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONObject;
import org.json.JSONArray;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import java.io.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** One microphone owner, on-device only. Neither PCM nor text is written to files. */
final class OdinLocalSpeech {
    interface Result {void accept(String text);}
    private static final int RATE=16000;
    private static final String MODEL="vosk-model-small-es-0.42";
    private final Context context;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicInteger generation=new AtomicInteger();
    private volatile AudioRecord recorder;
    private volatile boolean closed;
    private volatile Model model;
    boolean modelReady(){return model!=null;}
    private boolean preferNative;
    private volatile boolean routeBlocked;
    boolean routeBlocked(){return routeBlocked;}
    void clearRouteBlock(){routeBlocked=false;}
    private final OdinSpeakerEngine speaker=new OdinSpeakerEngine();
    private final OdinVoxLock isolation=new OdinVoxLock();
    private volatile boolean isolationRequired;
    private volatile boolean capturing;
    boolean isCapturing(){return capturing;}
    boolean isolationBlocked(){return isolationRequired&&!isolationReady;}
    private void invalidateIsolation(){isolationReady=false;isolation.close();}
    private static final class FilterFailure extends IOException {
        FilterFailure(Throwable cause){super("VoxLock",cause);}
    }
    private volatile boolean isolationReady;
    boolean isolationReady(){return isolationReady;}
    interface VerifiedResult{void accept(String phrase,byte[] pcm24);}
    void startProtected(VerifiedResult result,Result diagnostic,Runnable failed){
        if(closed||!isolationReady||!OdinVoiceProfile.enabled(context)){failed.run();return;}
        cancel();int ticket=generation.get();worker.execute(()->capture(ticket,false,0L,null,diagnostic,failed,result));
    }
    private byte[] verifiedPcm(String raw,OdinVoiceWindow history){
        float[] samples=null;try{JSONArray words=new JSONObject(raw).getJSONArray("result");samples=history.slice(words.getJSONObject(0).getDouble("start"),words.getJSONObject(words.length()-1).getDouble("end"));return OdinVerifiedTurn.pcm24(samples);}catch(Exception e){return null;}finally{if(samples!=null)java.util.Arrays.fill(samples,0);}
    }
    private final AtomicInteger isolationEpoch=new AtomicInteger();
    private void resetIsolation(boolean required){int ticket=isolationEpoch.incrementAndGet();isolationRequired=required;isolationReady=false;if(!closed)worker.execute(()->{if(ticket==isolationEpoch.get()){isolationRequired=required;isolationReady=false;isolation.close();}});}
    void clearIsolation(){resetIsolation(false);}
    void blockIsolation(){resetIsolation(true);}
    interface EnrollmentResult{void accept(float[] value);}
    void enroll(EnrollmentResult result,Result diagnostic){enroll(false,result,diagnostic);}
    void enroll(boolean prepareIsolation,EnrollmentResult result,Result diagnostic){
        if(closed)return;cancel();if(prepareIsolation)blockIsolation();int ticket=generation.get();worker.execute(()->captureEnrollment(ticket,prepareIsolation,result,diagnostic));
    }
    private void captureEnrollment(int ticket,boolean prepareIsolation,EnrollmentResult result,Result diagnostic){
        OdinMediaMic mic=null;AudioRecord r=null;float[] first=new float[48000],second=new float[48000],answer=null;byte[] pcm=new byte[3200];
        try{
            if(closed||ticket!=generation.get())return;
            mic=OdinMediaMic.openRecording(context,RATE,3200,()->!closed&&ticket==generation.get(),preferNative);r=mic.record;recorder=r;if(closed||ticket!=generation.get())return;
            mic.checkRoute(context);capturing=true;
            h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept("Perfil vocal: habla durante seis segundos, sin música ni pasajeros hablando.");});
            int at=0;while(at<96000&&!closed&&ticket==generation.get()){
                mic.checkRoute(context);int n=mic.read(pcm);mic.checkRoute(context);if(n<=0||mic.clientSilenced()){if(mic.factor>1)preferNative=true;throw new IOException("capture");}
                for(int i=0;i+1<n&&at<96000;i+=2){float value=(short)((pcm[i]&255)|(pcm[i+1]<<8))/32768f;if(at<48000)first[at]=value;else second[at-48000]=value;at++;}
            }
            if(at==96000&&!closed&&ticket==generation.get()){
                mic.close();mic=null;recorder=null;capturing=false;float[] a=null,b=null,owner=null;
                try{a=speaker.embedding(context,first);b=speaker.embedding(context,second);
                    if(prepareIsolation){
                        isolationReady=false;isolation.close();isolationRequired=true;owner=OdinVoiceProfile.load(context);
                        if(OdinVoiceProfile.enabled(context)&&OdinCapturePcm.validReference(owner,a,b)){
                            isolation.prepare(context,first);if(!closed&&ticket==generation.get()){isolationRequired=true;isolationReady=true;answer=OdinVoiceIdentity.combine(a,b);}else isolation.close();
                        }
                    }else{answer=OdinVoiceIdentity.combine(a,b);}
                }finally{if(a!=null)java.util.Arrays.fill(a,0);if(b!=null)java.util.Arrays.fill(b,0);if(owner!=null)java.util.Arrays.fill(owner,0);}
            }
        }catch(Exception|LinkageError ignored){}
        finally{capturing=false;if(recorder==r)recorder=null;if(mic!=null)mic.close();java.util.Arrays.fill(first,0);java.util.Arrays.fill(second,0);java.util.Arrays.fill(pcm,(byte)0);}
        final float[] value=answer;h.post(()->{if(!closed&&ticket==generation.get())result.accept(value);else if(value!=null)java.util.Arrays.fill(value,0);});
    }
    private String verified(String raw,boolean wakeOnly,Result diagnostic,OdinVoiceWindow history,boolean allowShort){
        String text=accepted(raw,wakeOnly,diagnostic);if(text.isEmpty())return text;
        if(!OdinVoiceProfile.enabled(context)){diagnostic.accept("Etapa: reconocimiento aceptado · Voice ID desactivado");return text;}
        float[] audio=null,reference=null,candidate=null;
        try{
            JSONArray words=new JSONObject(raw).getJSONArray("result");if(words.length()==0){diagnostic.accept("Etapa: faltan tiempos de reconocimiento");return "";}
            audio=history.slice(words.getJSONObject(0).getDouble("start"),words.getJSONObject(words.length()-1).getDouble("end"));
            boolean shortMedia=false;
            if(allowShort&&OdinVoiceIdentity.shortCommand(text)&&!OdinVoiceIdentity.enoughSpeech(audio)){if(audio!=null)java.util.Arrays.fill(audio,0);audio=history.sliceShort(words.getJSONObject(0).getDouble("start"),words.getJSONObject(words.length()-1).getDouble("end"));shortMedia=OdinVoiceIdentity.shortSpeech(audio);}
            if(audio==null){diagnostic.accept("Etapa: frase demasiado corta, larga o fuera del búfer · di Odín y una instrucción completa");return OdinCommandSession.shortWakeHint(wakeOnly,OdinWake.afterWake(text))?OdinCommandSession.SHORT_WAKE:"";}
            if(!shortMedia&&!OdinVoiceIdentity.enoughSpeech(audio)){diagnostic.accept("Etapa: voz insuficiente tras filtrado · habla cerca del micrófono");return OdinCommandSession.shortWakeHint(wakeOnly,OdinWake.afterWake(text))?OdinCommandSession.SHORT_WAKE:"";}
            reference=OdinVoiceProfile.load(context);if(reference==null){diagnostic.accept("Etapa: perfil cifrado no disponible · vuelve a registrar tu voz");return "";}
            candidate=speaker.embedding(context,audio,shortMedia);if(candidate==null){diagnostic.accept("Etapa: modelo no obtuvo huella vocal · repite frase completa");return "";}
            double score=OdinVoiceIdentity.similarity(reference,candidate);boolean ok=score>=(shortMedia?OdinVoiceIdentity.SHORT_THRESHOLD:OdinVoiceIdentity.THRESHOLD);
            if(ok){
                String instruction=OdinWake.afterWake(text);
                if(instruction!=null&&!instruction.isEmpty()){
                    int commandWords=instruction.split(" ").length,first=words.length()-commandWords;
                    float[] segment=null,commandVoice=null;
                    try{if(first>0&&first<words.length()){
                        segment=history.slice(words.getJSONObject(first).getDouble("start"),words.getJSONObject(words.length()-1).getDouble("end"));
                        if(OdinVoiceIdentity.enoughSpeech(segment)){commandVoice=speaker.embedding(context,segment);if(!OdinVoiceIdentity.accepts(reference,commandVoice)){diagnostic.accept("Etapa: voz de la instrucción no coincide con el perfil");return "";}}
                        else if(allowShort&&OdinVoiceIdentity.shortCommand(text)){if(segment!=null)java.util.Arrays.fill(segment,0);segment=history.sliceShort(words.getJSONObject(first).getDouble("start"),words.getJSONObject(words.length()-1).getDouble("end"));commandVoice=speaker.embedding(context,segment,true);if(OdinVoiceIdentity.similarity(reference,commandVoice)<OdinVoiceIdentity.SHORT_THRESHOLD){diagnostic.accept("Etapa: voz de la instrucción breve no verificada · repite la orden completa");return "";}}
                    }}finally{if(segment!=null)java.util.Arrays.fill(segment,0);if(commandVoice!=null)java.util.Arrays.fill(commandVoice,0);}
                }
            }
            diagnostic.accept("Perfil vocal: "+(ok?"voz aceptada":"voz rechazada")+(score<0?"":" · similitud "+Math.round(score*100)+"% (mínimo "+(shortMedia?75:60)+"%)"));
            diagnostic.accept(ok?"Etapa: propietario verificado":"Etapa: identidad no coincide · prueba en silencio; si persiste registra nuevamente");return ok?text:"";
        }catch(Exception|LinkageError e){diagnostic.accept("Perfil vocal: verificación no disponible; orden bloqueada.");return "";}
        finally{if(audio!=null)java.util.Arrays.fill(audio,0);if(reference!=null)java.util.Arrays.fill(reference,0);if(candidate!=null)java.util.Arrays.fill(candidate,0);}
    }
    private static String accepted(String raw,boolean wakeOnly,Result diagnostic){
        try{
            JSONObject result=new JSONObject(raw);String text=result.optString("text","").trim();if(text.isEmpty())return "";
            if(wakeOnly&&OdinWake.afterWake(text)==null){diagnostic.accept("Etapa: voz detectada · falta palabra Odín");return "";}
            diagnostic.accept("Transcripción: "+(text.length()>160?text.substring(0,160):text));
            JSONArray words=result.optJSONArray("result");if(words==null)return "";
            double[] conf=new double[words.length()];double sum=0;
            for(int i=0;i<conf.length;i++){JSONObject word=words.optJSONObject(i);if(word==null)return "";conf[i]=word.optDouble("conf",Double.NaN);sum+=conf[i];}
            boolean ok=OdinVoiceQuality.accepts(text,conf,wakeOnly);
            diagnostic.accept("Confianza: "+(conf.length==0||!Double.isFinite(sum)?"sin datos":Math.round(sum/conf.length*100)+"%")+" · "+(ok?"aceptada":"rechazada"));
            if(!ok)diagnostic.accept("Etapa: confianza del reconocimiento insuficiente · repite despacio");
            return ok?text:"";
        }catch(Exception e){return "";}
    }
    OdinLocalSpeech(Context c){context=c.getApplicationContext();}
    void start(boolean wakeOnly,long expires,Result result,Result diagnostic,Runnable failed){
        if(closed)return;
        cancel();int ticket=generation.get();
        worker.execute(()->capture(ticket,wakeOnly,expires,result,diagnostic,failed,null));
    }
    private void capture(int ticket,boolean wakeOnly,long expires,Result result,Result diagnostic,Runnable failed,VerifiedResult protectedResult){
        String phrase="";boolean error=false;byte[] acceptedAudio=null;
        AudioRecord r=null;OdinMediaMic mic=null;OdinVoiceWindow history=new OdinVoiceWindow();byte[] pcm=new byte[3200];
        try{
            if(closed||ticket!=generation.get())return;
            boolean filtering=isolationRequired;
            if(protectedResult!=null&&(!filtering||!isolationReady||!OdinVoiceProfile.enabled(context)))throw new IOException("protected capture unavailable");
            if(filtering&&(!isolationReady||!isolation.ready())){h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept("Etapa: VoxLock perdió referencia · pulsa Preparar aislamiento o Detener aislamiento para usar solo Voice ID.");});throw new IOException("VoxLock requires preparation");}
            if(filtering)try{isolation.reset();}catch(RuntimeException|LinkageError ex){throw new FilterFailure(ex);}
            if(model==null){
                LibVosk.setLogLevel(LogLevel.WARNINGS);
                model=new Model(prepareModel().getAbsolutePath());
            }
            if(closed||ticket!=generation.get())return;
            mic=OdinMediaMic.openRecording(context,RATE,3200,()->!closed&&ticket==generation.get(),preferNative);r=mic.record;
            recorder=r;
            if(closed||ticket!=generation.get())return;
            try(Recognizer decoder=new Recognizer(model,RATE)){
                decoder.setWords(true);
                Result safeDiagnostic=msg->h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept(msg);});
                mic.checkRoute(context);capturing=true;
                safeDiagnostic.accept(filtering?"Aislamiento: VoxLock activo · micrófono filtrado":"Aislamiento: sin referencia de esta sesión · verificación vocal normal");
                long deadline=OdinCommandSession.captureDeadline(SystemClock.elapsedRealtime(),expires), nextMeter=0;
                OdinMicHealth health=new OdinMicHealth();
                while(!closed&&ticket==generation.get()&&(wakeOnly||SystemClock.elapsedRealtime()<deadline)){
                    mic.checkRoute(context);int n=mic.read(pcm);mic.checkRoute(context);
                    if(n<=0||mic.clientSilenced()){if(ticket!=generation.get()||closed)break;if(mic.factor>1)preferNative=true;safeDiagnostic.accept("Micrófono: captura interrumpida o silenciada por Android; reintentando.");throw new IOException("audio");}
                    if(health.silent(pcm,n)){safeDiagnostic.accept("Micrófono: señal digital en cero; revisa permisos o ruta de entrada.");if(mic.factor>1)preferNative=true;throw new IOException("silent input");}
                    if(!wakeOnly&&SystemClock.elapsedRealtime()>=deadline)break;
                    
                    long now=SystemClock.elapsedRealtime();
                    if(now>=nextMeter){
                        nextMeter=now+1000;mic.checkRoute(context);double sum=0;int samples=n/2;
                        for(int j=0;j+1<n;j+=2){int v=(short)((pcm[j]&255)|(pcm[j+1]<<8));sum+=(double)v*v;}
                        int level=(int)Math.min(100,Math.sqrt(sum/Math.max(1,samples))*100/3500);
                        String meter="Micrófono: "+level+"% · "+(wakeOnly?"esperando Odín":"comando activo");
                        String input=mic.diagnostic();safeDiagnostic.accept(input);safeDiagnostic.accept(OdinAudioDiagnostics.snapshot(context));
                        h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept(meter);});
                    }
                    byte[] processed;try{processed=filtering?isolation.process(pcm,n):pcm;}catch(Exception|LinkageError ex){throw new FilterFailure(ex);}int count=filtering?processed.length:n;
                    if(filtering&&now+1000==nextMeter){double sum=0;for(int j=0;j+1<count;j+=2){int v=(short)((processed[j]&255)|(processed[j+1]<<8));sum+=(double)v*v;}safeDiagnostic.accept("Micrófono filtrado: "+(int)Math.min(100,Math.sqrt(sum/Math.max(1,count/2))*100/3500)+"%");}
                    try{
                        if(count==0)continue;
                        if(OdinVoiceProfile.enabled(context))history.append(processed,count);
                        if(decoder.acceptWaveForm(processed,count)){
                            String raw=decoder.getResult();String text=verified(raw,wakeOnly,safeDiagnostic,history,protectedResult==null);
                            if(!text.isEmpty()){
                                if(protectedResult!=null){if(!isolationReady||!OdinVoiceProfile.enabled(context))throw new IOException("profile revoked");acceptedAudio=verifiedPcm(raw,history);if(acceptedAudio==null)continue;}
                                phrase=text;break;
                            }
                        }
                    }finally{if(filtering)java.util.Arrays.fill(processed,(byte)0);}
                }
                if(!wakeOnly&&phrase.isEmpty()&&!closed&&ticket==generation.get()){
                    String raw=null;
                    if(filtering&&isolation.canFlush()){byte[] tail=null;try{tail=isolation.flush();if(tail.length>0){if(OdinVoiceProfile.enabled(context))history.append(tail,tail.length);if(decoder.acceptWaveForm(tail,tail.length))raw=decoder.getResult();}}catch(Exception|LinkageError ex){throw new FilterFailure(ex);}finally{if(tail!=null)java.util.Arrays.fill(tail,(byte)0);}}
                    if(raw==null)raw=decoder.getFinalResult();phrase=verified(raw,false,safeDiagnostic,history,protectedResult==null);
                    if(protectedResult!=null&&!phrase.isEmpty()){if(!isolationReady||!OdinVoiceProfile.enabled(context))throw new IOException("profile revoked");acceptedAudio=verifiedPcm(raw,history);if(acceptedAudio==null)phrase="";}
                }
                java.util.Arrays.fill(pcm,(byte)0);
            }
        }catch(Exception|LinkageError e){
            // AudioRecord.stop() during a normal cancellation can interrupt a blocking read.
            // A superseded capture must not revoke the next session or its verified reference.
            if(!closed&&ticket==generation.get()){
                error=true;
                if(isolationRequired&&(e instanceof FilterFailure||!isolation.ready())){
                    invalidateIsolation();h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept("Aislamiento: error de VoxLock; vuelve a preparar o detén aislamiento. No se envía audio sin filtrar.");});
                }else if(e instanceof OdinMediaMic.RouteFailure){routeBlocked=true;h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept("Audio: Hi-Fi bloqueó entrada no verificada o frecuencia incompatible con música.");});}
            }
        }
        finally{
            capturing=false;if(recorder==r)recorder=null;
            if(mic!=null)mic.close();history.clear();java.util.Arrays.fill(pcm,(byte)0);
        }
        if(closed||ticket!=generation.get()){if(acceptedAudio!=null)java.util.Arrays.fill(acceptedAudio,(byte)0);return;}
        final String value=phrase;final boolean fail=error;final byte[] audio=acceptedAudio;
        h.post(()->{try{if(!closed&&ticket==generation.get()){if(fail)failed.run();else if(protectedResult!=null)protectedResult.accept(value,audio);else result.accept(value);}}finally{if(audio!=null)java.util.Arrays.fill(audio,(byte)0);}});
    }
    private File prepareModel() throws IOException{
        File base=new File(context.getFilesDir(),"odin-model");
        if(!base.isDirectory()&&!base.mkdirs())throw new IOException("model directory");
        File target=new File(base,MODEL);
        if(new File(target,".ready").isFile()&&new File(target,"am/final.mdl").isFile())return target;
        File temp=new File(base,MODEL+".part");
        delete(temp);
        if(!temp.mkdirs())throw new IOException("model temp");
        long total=0;int entries=0;
        try(ZipInputStream zin=new ZipInputStream(context.getAssets().open("odin_es.zip"))){
            byte[] buffer=new byte[32768];ZipEntry e;
            while((e=zin.getNextEntry())!=null){
                if(++entries>2000)throw new IOException("too many entries");
                String name=e.getName();
                if(!name.startsWith(MODEL+"/")){zin.closeEntry();continue;}
                String relative=name.substring(MODEL.length()+1);
                if(relative.isEmpty()){zin.closeEntry();continue;}
                File file=new File(temp,relative);
                if(!file.getCanonicalPath().startsWith(temp.getCanonicalPath()+File.separator))throw new IOException("zip traversal");
                if(e.isDirectory()){if(!file.isDirectory()&&!file.mkdirs())throw new IOException("model dir");}
                else{
                    File dir=file.getParentFile();
                    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("model dir");
                    try(OutputStream out=new FileOutputStream(file)){int n;while((n=zin.read(buffer))!=-1){total+=n;if(total>200L*1024*1024)throw new IOException("model too large");out.write(buffer,0,n);}}
                }
                zin.closeEntry();
            }
        }catch(IOException e){delete(temp);throw e;}
        if(!new File(temp,"am/final.mdl").isFile()||!new File(temp,"conf/model.conf").isFile()){delete(temp);throw new IOException("invalid model");}
        if(!new File(temp,".ready").createNewFile())throw new IOException("ready");
        delete(target);
        if(!temp.renameTo(target))throw new IOException("model move");
        return target;
    }
    private static void delete(File f){if(f.isDirectory()){File[] files=f.listFiles();if(files!=null)for(File child:files)delete(child);}if(f.exists())f.delete();}
    void cancel(){
        generation.incrementAndGet();capturing=false;
        AudioRecord r=recorder;
        if(r!=null)try{r.stop();}catch(Exception ignored){}
    }
    void close(){closed=true;cancel();h.removeCallbacksAndMessages(null);worker.execute(()->{if(model!=null){model.close();model=null;}speaker.close();isolation.close();});worker.shutdown();}
}