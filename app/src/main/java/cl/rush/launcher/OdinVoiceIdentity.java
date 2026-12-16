package cl.rush.launcher;
final class OdinVoiceIdentity {
    static final double THRESHOLD=.60,SHORT_THRESHOLD=.75;
    static boolean shortCommand(String text){String wake=OdinWake.afterWake(text);String cmd=VoiceCommand.parse(wake==null?text:wake);return "pause".equals(cmd)||"play".equals(cmd)||"next".equals(cmd)||"previous".equals(cmd)||"volumeup".equals(cmd)||"volumedown".equals(cmd); }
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
        return speech(samples,11200,25);
    }
    static boolean shortSpeech(float[] samples){return speech(samples,6400,15);}
    private static boolean speech(float[] samples,int minimum,int frames){
        if(samples==null||samples.length<minimum)return false;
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
            if(residual/energy>1e-5&&periodic(samples,p,mean))voiced++;
        }
        return voiced>=frames;
    }
    private static boolean periodic(float[] s,int p,double mean){
        for(int lag=40;lag<=160;lag+=2){double xy=0,xx=0,yy=0;for(int j=p+lag;j<p+320;j+=4){double x=s[j-lag]-mean,y=s[j]-mean;xy+=x*y;xx+=x*x;yy+=y*y;}if(xx>0&&yy>0&&xy/Math.sqrt(xx*yy)>.48)return true;}return false;
    }
}