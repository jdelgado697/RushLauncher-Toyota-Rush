package cl.rush.launcher;
public class OdinVoiceIdentityTest{
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(OdinVoiceIdentity.accepts(new float[]{1,2},new float[]{2,4}));
        check(!OdinVoiceIdentity.accepts(new float[]{1,0},new float[]{0,1}));
        check(OdinVoiceIdentity.combine(new float[]{1,0},new float[]{-1,0})==null);
        check(!OdinVoiceIdentity.accepts(null,new float[]{1,0}));
        check(!OdinVoiceIdentity.accepts(new float[]{Float.NaN,1},new float[]{1,0}));
        OdinVoiceWindow w=new OdinVoiceWindow();byte[] b=new byte[3200];for(int i=0;i<b.length;i+=2){double t=i/2.0/16000;int v=(int)(2500*Math.sin(2*Math.PI*170*t)+1700*Math.sin(2*Math.PI*730*t)+1200*Math.sin(2*Math.PI*1500*t));b[i]=(byte)v;b[i+1]=(byte)(v>>8);}
        for(int i=0;i<30;i++)w.append(b,b.length);
        float[] x=w.slice(.3,1.5);check(x!=null&&OdinVoiceIdentity.enoughSpeech(x));
        check(w.slice(0,.1)==null);check(w.slice(3,4)==null);
        for(int i=0;i<150;i++)w.append(b,b.length);check(w.slice(.3,1.5)==null);check(w.slice(15,16)!=null);check(w.slice(8,16)==null);w.clear();check(w.slice(0,1)==null);
        System.out.println("Voice ID similarity and bounded PCM window OK");
    }
}