package cl.rush.launcher;
/** The filter works on the capture channel only. */
final class OdinCapturePcm{
    static float[] decode(byte[] pcm,int length){
        if(pcm==null||length<0||length>pcm.length||(length&1)!=0)throw new IllegalArgumentException("PCM");
        float[] a=new float[length/2];for(int i=0;i<a.length;i++)a[i]=(short)((pcm[i*2]&255)|(pcm[i*2+1]<<8))/32768f;return a;
    }
    static byte[] encode(float[] a){
        if(a==null||a.length>32000)throw new IllegalArgumentException("PCM output");
        byte[] p=new byte[a.length*2];
        for(int i=0;i<a.length;i++){
            if(!Float.isFinite(a[i]))throw new IllegalArgumentException("PCM nonfinite");
            int v=Math.max(-32768,Math.min(32767,Math.round(a[i]*32768f)));p[i*2]=(byte)v;p[i*2+1]=(byte)(v>>8);
        }
        return p;
    }
    static boolean validReference(float[] owner,float[] first,float[] second){
        return OdinVoiceIdentity.accepts(owner,first)&&OdinVoiceIdentity.accepts(owner,second)&&OdinVoiceIdentity.combine(first,second)!=null;
    }
}