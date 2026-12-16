package cl.rush.launcher;
/** PCM memory only: twelve seconds of history, at most six seconds per utterance, addressed by absolute ASR sample position. */
final class OdinVoiceWindow {
    private final float[] buf=new float[192000];private long total;
    void append(byte[] pcm,int length){for(int i=0;i+1<length;i+=2){buf[(int)(total%buf.length)]=(short)((pcm[i]&255)|(pcm[i+1]<<8))/32768f;total++;}}
    float[] slice(double start,double end){return slice(start,end,11200);}
    float[] sliceShort(double start,double end){return slice(start,end,6400);}
    private float[] slice(double start,double end,int minimum){
        if(!Double.isFinite(start)||!Double.isFinite(end)||start<0||end<=start)return null;
        long a=Math.max(0,(long)Math.floor((start-.10)*16000)),b=Math.min(total,(long)Math.ceil((end+.10)*16000));
        if(a<Math.max(0,total-buf.length)||b-a<minimum||b-a>96000||end*16000>total+1)return null;
        float[] out=new float[(int)(b-a)];for(int i=0;i<out.length;i++)out[i]=buf[(int)((a+i)%buf.length)];return out;
    }
    void clear(){java.util.Arrays.fill(buf,0);total=0;}
}