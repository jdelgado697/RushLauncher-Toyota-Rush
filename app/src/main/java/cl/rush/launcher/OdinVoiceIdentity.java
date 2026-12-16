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
        int voiced=0;
        for(int p=0;p+320<=samples.length;p+=320){
            double mean=0;for(int j=p;j<p+320;j++){if(!Float.isFinite(samples[j]))return false;mean+=samples[j];}mean/=320;
            double energy=0,xy=0,xx=0;
            for(int j=p;j<p+320;j++){double y=samples[j]-mean;energy+=y*y;
                if(j>=p+2){double x=samples[j-1]-mean,z=samples[j-2]-mean;xy+=x*(y+z);xx+=x*x;}}
            if(Math.sqrt(energy/320)<=.009||xx<=1e-12)continue;
            // A single stable frequency obeys y[n]+y[n-2]=2*cos(w)*y[n-1].
            // Reject nearly perfect recurrence; this is a heuristic, not biometric liveness.
            double k=xy/xx,residual=0;
            for(int j=p+2;j<p+320;j++){double e=(samples[j]-mean)+(samples[j-2]-mean)-k*(samples[j-1]-mean);residual+=e*e;}
            if(residual/energy>1e-5)voiced++;
        }
        return voiced>=25;
    }
}