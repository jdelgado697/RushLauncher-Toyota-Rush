package cl.rush.launcher;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.io.IOException;

/** Keep input in the media-compatible route. Prefer 48 kHz then downsample in memory. */
final class OdinMediaMic implements AutoCloseable {
    final AudioRecord record;
    final int factor;
    private final byte[] raw;
    private OdinMediaMic(AudioRecord r,int factor,int outputSize){this.record=r;this.factor=factor;this.raw=factor==1?null:new byte[outputSize*factor];}
    static OdinMediaMic open(Context context,int targetRate,int outputSize) throws IOException{
        for(int rate:new int[]{48000,targetRate}){
            if(rate%targetRate!=0)continue;
            int minimum=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(minimum<=0)continue;
            AudioRecord r=null;
            try{
                int factor=rate/targetRate;
                r=new AudioRecord(MediaRecorder.AudioSource.MIC,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(minimum,outputSize*factor*2));
                if(r.getState()!=AudioRecord.STATE_INITIALIZED){r.release();continue;}
                AudioManager audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
                if(audio!=null){
                    for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_INPUTS)){
                        if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){r.setPreferredDevice(d);break;}
                    }
                }
                return new OdinMediaMic(r,factor,outputSize);
            }catch(RuntimeException e){if(r!=null)try{r.release();}catch(RuntimeException ignored){}}
        }
        throw new IOException("No hay micrófono multimedia compatible");
    }
    int read(byte[] output){
        if(factor==1)return record.read(output,0,output.length,AudioRecord.READ_BLOCKING);
        int need=output.length*factor,at=0;
        while(at<need){int n=record.read(raw,at,need-at,AudioRecord.READ_BLOCKING);if(n<=0)return n;at+=n;}
        int out=0;
        for(int i=0;i+factor*2<=at;i+=factor*2){
            int sum=0;for(int j=0;j<factor;j++){int p=i+j*2;sum+=(short)((raw[p]&255)|(raw[p+1]<<8));}
            int v=sum/factor;output[out++]=(byte)v;output[out++]=(byte)(v>>8);
        }
        return out;
    }
    public void close(){try{record.stop();}catch(RuntimeException ignored){}try{record.release();}catch(RuntimeException ignored){}}
}