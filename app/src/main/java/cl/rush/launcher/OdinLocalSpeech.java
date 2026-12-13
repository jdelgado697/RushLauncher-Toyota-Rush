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
    private Model model;
    private static String accepted(String raw,boolean wakeOnly,Result diagnostic){
        try{
            JSONObject result=new JSONObject(raw);String text=result.optString("text","").trim();if(text.isEmpty())return "";
            if(wakeOnly&&OdinWake.afterWake(text)==null)return "";
            JSONArray words=result.optJSONArray("result");if(words==null)return "";
            double[] conf=new double[words.length()];double sum=0;
            for(int i=0;i<conf.length;i++){JSONObject word=words.optJSONObject(i);if(word==null)return "";conf[i]=word.optDouble("conf",Double.NaN);sum+=conf[i];}
            boolean ok=OdinVoiceQuality.accepts(text,conf,wakeOnly);
            diagnostic.accept("Confianza: "+(conf.length==0||!Double.isFinite(sum)?"sin datos":Math.round(sum/conf.length*100)+"%")+" · "+(ok?"aceptada":"rechazada"));
            return ok?text:"";
        }catch(Exception e){return "";}
    }
    OdinLocalSpeech(Context c){context=c.getApplicationContext();}
    void start(boolean wakeOnly,Result result,Result diagnostic,Runnable failed){
        if(closed)return;
        cancel();int ticket=generation.get();
        worker.execute(()->capture(ticket,wakeOnly,result,diagnostic,failed));
    }
    private void capture(int ticket,boolean wakeOnly,Result result,Result diagnostic,Runnable failed){
        String phrase="";boolean error=false;
        AudioRecord r=null;OdinMediaMic mic=null;
        try{
            if(closed||ticket!=generation.get())return;
            if(model==null){
                LibVosk.setLogLevel(LogLevel.WARNINGS);
                model=new Model(prepareModel().getAbsolutePath());
            }
            if(closed||ticket!=generation.get())return;
            mic=OdinMediaMic.open(context,RATE,3200);r=mic.record;
            recorder=r;
            if(closed||ticket!=generation.get())return;
            try(Recognizer decoder=new Recognizer(model,RATE)){
                decoder.setWords(true);
                Result safeDiagnostic=msg->h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept(msg);});
                r.startRecording();
                if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("microphone");
                byte[] pcm=new byte[3200];
                long deadline=SystemClock.elapsedRealtime()+15000L, nextMeter=0;
                while(!closed&&ticket==generation.get()&&(wakeOnly||SystemClock.elapsedRealtime()<deadline)){
                    int n=mic.read(pcm);
                    if(n<=0){if(ticket!=generation.get()||closed)break;throw new IOException("audio");}
                    long now=SystemClock.elapsedRealtime();
                    if(now>=nextMeter){
                        nextMeter=now+1000;double sum=0;int samples=n/2;
                        for(int j=0;j+1<n;j+=2){int v=(short)((pcm[j]&255)|(pcm[j+1]<<8));sum+=(double)v*v;}
                        int level=(int)Math.min(100,Math.sqrt(sum/Math.max(1,samples))*100/3500);
                        String meter="Micrófono: "+level+"% · "+(wakeOnly?"esperando Odín":"comando activo");
                        String input=OdinAudioDiagnostics.microphone(r);safeDiagnostic.accept(input);
                        h.post(()->{if(!closed&&ticket==generation.get())diagnostic.accept(meter);});
                    }
                    if(decoder.acceptWaveForm(pcm,n)){
                        String text=accepted(decoder.getResult(),wakeOnly,safeDiagnostic);
                        if(!text.isEmpty()){phrase=text;break;}
                    }
                }
                if(!wakeOnly&&phrase.isEmpty()&&!closed&&ticket==generation.get())
                    phrase=accepted(decoder.getFinalResult(),false,safeDiagnostic);
            }
        }catch(Exception|LinkageError e){error=true;}
        finally{
            if(recorder==r)recorder=null;
            if(mic!=null)mic.close();
        }
        if(closed||ticket!=generation.get())return;
        final String value=phrase;final boolean fail=error;
        h.post(()->{if(!closed&&ticket==generation.get()){if(fail)failed.run();else result.accept(value);}});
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
        generation.incrementAndGet();
        AudioRecord r=recorder;
        if(r!=null)try{r.stop();}catch(Exception ignored){}
    }
    void close(){closed=true;cancel();h.removeCallbacksAndMessages(null);worker.execute(()->{if(model!=null){model.close();model=null;}});worker.shutdown();}
}