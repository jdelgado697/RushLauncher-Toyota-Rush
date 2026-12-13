package cl.rush.launcher;
final class OdinVoiceIdentity {
    static final double THRESHOLD=.60;
    static float[] normalize(float[] a){
        if(a==null||a.length<2||a.length>4096)return null;
        double sum=0;for(float x:a){if(!Float.isFinite(x))return null;sum+=(double)x*x;}
        if(sum<1e-12)return null;float[] r=new float[a.length];double norm=Math.sqrt(sum);
        for(int i=0;i<a.length;i++)r[i]=(float)(a[i]/norm);return r;
    }
    static double similarity(float[] a,float[] b){
        float[] x=normalize(a),y=normalize(b);if(x==null||y==null||x.length!=y.length)return -1;
        double sum=0;for(int i=0;i<x.length;i++)sum+=(double)x[i]*y[i];return Math.max(-1,Math.min(1,sum));
    }
    static float[] combine(float[] a,float[] b){
        if(similarity(a,b)<.50)return null;
        float[] x=normalize(a),y=normalize(b);for(int i=0;i<x.length;i++)x[i]+=y[i];return normalize(x);
    }
    static boolean accepts(float[] a,float[] b){return similarity(a,b)>=THRESHOLD;}
    static boolean enoughSpeech(float[] samples){
        if(samples==null||samples.length<11200)return false;
        int voiced=0;for(int p=0;p+320<=samples.length;p+=320){double sum=0;for(int j=p;j<p+320;j++)sum+=(double)samples[j]*samples[j];if(Math.sqrt(sum/320)>.009)voiced++;}
        return voiced>=25;
    }
}