package cl.rush.launcher;
import android.content.Context;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import java.io.*;
import java.security.MessageDigest;
import java.util.Arrays;

/** Sherpa-ONNX v2.0.4 C API. Owner PCM is passed directly in RAM; no voice files. */
public final class OdinVoxLock implements AutoCloseable {
    @Structure.FieldOrder({"model"})
    public static class Gtcrn extends Structure {public String model="";}
    @Structure.FieldOrder({"model","attenuation_limit_db"})
    public static class Dpdf extends Structure {public String model="";public float attenuation_limit_db=0;}
    @Structure.FieldOrder({"enroll_model","chunk_model","voice_sample"})
    public static class Vox extends Structure {public String enroll_model="",chunk_model="",voice_sample="";}
    @Structure.FieldOrder({"gtcrn","num_threads","debug","provider","dpdfnet","voxlock"})
    public static class Models extends Structure {
        public Gtcrn gtcrn=new Gtcrn();public int num_threads=1,debug=0;public String provider="cpu";
        public Dpdf dpdfnet=new Dpdf();public Vox voxlock=new Vox();
    }
    @Structure.FieldOrder({"model"})
    public static class Config extends Structure {public Models model=new Models();}
    @Structure.FieldOrder({"samples","n","sample_rate"})
    public static class Denoised extends Structure {
        public Pointer samples;public int n,sample_rate;
        public Denoised(Pointer p){super(p);read();}
    }
    public interface Api extends Library{
        Pointer SherpaOnnxCreateOnlineSpeechDenoiser(Config config);
        void SherpaOnnxDestroyOnlineSpeechDenoiser(Pointer p);
        int SherpaOnnxOnlineSpeechDenoiserSetVoiceSample(Pointer p,float[] samples,int n,int rate);
        Pointer SherpaOnnxOnlineSpeechDenoiserRun(Pointer p,float[] samples,int n,int rate);
        int SherpaOnnxOnlineSpeechDenoiserGetSampleRate(Pointer p);
        void SherpaOnnxOnlineSpeechDenoiserReset(Pointer p);
        Pointer SherpaOnnxOnlineSpeechDenoiserFlush(Pointer p);
        void SherpaOnnxDestroyDenoisedAudio(Pointer p);
    }
    private Api api;private Pointer handle;private int inputSamples;private boolean dirty;
    private static final String ENROLL="voxlock_enroll.onnx",CHUNK="voxlock_chunk_int8_full.onnx";
    private static final String ENROLL_HASH="850ed19ec52ff80421e4746b0028647f36ffba4997ab776b5180c49bd948f41e";
    private static final String CHUNK_HASH="b7f4bd6127efc38334501ed2aabfcc53418510ada2267f069b98dd313b96a3e5";
    private static String digest(File f)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[65536];
        try(InputStream in=new FileInputStream(f)){int n;while((n=in.read(buf))!=-1)md.update(buf,0,n);}
        StringBuilder s=new StringBuilder();for(byte b:md.digest())s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();
    }
    private static File model(Context c,String name,String hash,long size)throws Exception{
        File dir=new File(c.getFilesDir(),"odin-voxlock-models-v2");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("model dir");
        File f=new File(dir,name);if(f.isFile()&&f.length()==size&&hash.equals(digest(f)))return f;
        File tmp=new File(dir,name+".part");try{
            try(InputStream in=c.getAssets().open(name);OutputStream out=new FileOutputStream(tmp)){byte[] buf=new byte[65536];long total=0;int n;while((n=in.read(buf))!=-1){total+=n;if(total>size)throw new IOException("model size");out.write(buf,0,n);}if(total!=size)throw new IOException("model size");}
            if(!hash.equals(digest(tmp)))throw new IOException("model integrity");if(f.exists()&&!f.delete())throw new IOException("replace model");if(!tmp.renameTo(f))throw new IOException("model move");return f;
        }finally{if(tmp.exists())tmp.delete();}
    }
    boolean ready(){return handle!=null;}
    void prepare(Context c,float[] verifiedReference)throws Exception{
        close();if(verifiedReference==null||verifiedReference.length!=48000)throw new IOException("reference");
        File enroll=model(c,ENROLL,ENROLL_HASH,21024406),chunk=model(c,CHUNK,CHUNK_HASH,53918863);
        api=Native.load("sherpa-onnx-c-api",Api.class);
        Config config=new Config();config.model.voxlock.enroll_model=enroll.getAbsolutePath();config.model.voxlock.chunk_model=chunk.getAbsolutePath();
        handle=api.SherpaOnnxCreateOnlineSpeechDenoiser(config);
        if(handle==null)throw new IOException("VoxLock init");
        try{if(api.SherpaOnnxOnlineSpeechDenoiserGetSampleRate(handle)!=16000||api.SherpaOnnxOnlineSpeechDenoiserSetVoiceSample(handle,verifiedReference,verifiedReference.length,16000)!=0)throw new IOException("VoxLock reference");}
        catch(Exception|LinkageError e){close();throw e;}
    }
    void reset(){if(handle!=null&&dirty){api.SherpaOnnxOnlineSpeechDenoiserReset(handle);dirty=false;inputSamples=0;}}
    boolean canFlush(){return handle!=null&&dirty&&inputSamples>=16000;}
    byte[] flush()throws IOException{if(!canFlush())return new byte[0];Pointer p=null;try{p=api.SherpaOnnxOnlineSpeechDenoiserFlush(handle);byte[] out=decode(p);dirty=false;inputSamples=0;return out;}finally{if(p!=null)api.SherpaOnnxDestroyDenoisedAudio(p);}}
    private byte[] decode(Pointer p)throws IOException{if(p==null)return new byte[0];Denoised d=new Denoised(p);if(d.sample_rate!=16000||d.n<0||d.n>32000||(d.n>0&&d.samples==null))throw new IOException("VoxLock output");if(d.n==0)return new byte[0];float[] output=d.samples.getFloatArray(0,d.n);try{return OdinCapturePcm.encode(output);}finally{Arrays.fill(output,0);}}
    byte[] process(byte[] pcm,int n)throws IOException{
        if(handle==null)throw new IOException("VoxLock not prepared");
        float[] input=OdinCapturePcm.decode(pcm,n),output=null;Pointer p=null;
        try{
            dirty=true;inputSamples=Math.min(16000,inputSamples+input.length);p=api.SherpaOnnxOnlineSpeechDenoiserRun(handle,input,input.length,16000);
            return decode(p);
        }finally{if(p!=null)api.SherpaOnnxDestroyDenoisedAudio(p);Arrays.fill(input,0);if(output!=null)Arrays.fill(output,0);}
    }
    public void close(){Pointer p=handle;handle=null;dirty=false;inputSamples=0;if(p!=null&&api!=null)try{api.SherpaOnnxDestroyOnlineSpeechDenoiser(p);}catch(RuntimeException|LinkageError ignored){}api=null;}
}