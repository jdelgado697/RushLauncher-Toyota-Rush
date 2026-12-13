package cl.rush.launcher;
public class OdinVoiceIdentityTest{
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(OdinVoiceIdentity.accepts(new float[]{1,2},new float[]{2,4}));
        check(!OdinVoiceIdentity.accepts(new float[]{1,0},new float[]{0,1}));
        check(OdinVoiceIdentity.combine(new float[]{1,0},new float[]{-1,0})==null);
        check(!OdinVoiceIdentity.accepts(null,new float[]{1,0}));
        check(!OdinVoiceIdentity.accepts(new float[]{Float.NaN,1},new float[]{1,0}));
        OdinVoiceWindow w=new OdinVoiceWindow();byte[] b=new byte[3200];for(int i=0;i<b.length;i+=2)b[i+1]=16;
        for(int i=0;i<30;i++)w.append(b,b.length);
        float[] x=w.slice(.3,1.5);check(x!=null&&OdinVoiceIdentity.enoughSpeech(x));
        check(w.slice(0,.1)==null);check(w.slice(3,4)==null);
        for(int i=0;i<150;i++)w.append(b,b.length);check(w.slice(.3,1.5)==null);check(w.slice(15,16)!=null);check(w.slice(8,16)==null);w.clear();check(w.slice(0,1)==null);
        System.out.println("Voice ID similarity and bounded PCM window OK");
    }
}