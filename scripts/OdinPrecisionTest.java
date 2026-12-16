package cl.rush.launcher;
public class OdinPrecisionTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static double rms(byte[] pcm){double sum=0;int count=0;for(int i=200;i+1<pcm.length;i+=2){int v=(short)((pcm[i]&255)|(pcm[i+1]<<8));sum+=(double)v*v;count++;}return Math.sqrt(sum/count);}
    static byte[] sample(int freq){byte[] b=new byte[48000*2];for(int i=0;i<48000;i++){int v=(int)(10000*Math.sin(2*Math.PI*freq*i/48000.0));b[2*i]=(byte)v;b[2*i+1]=(byte)(v>>8);}return b;}
    public static void main(String[] args){
        byte[] low=new byte[32000],high=new byte[32000];OdinPcmResampler r=new OdinPcmResampler(3);
        check(r.process(sample(1000),96000,low)==32000,"length");r.clear();r.process(sample(12000),96000,high);
        check(rms(low)>6500&&rms(high)<rms(low)*.02,"reject alias");
        // Split blocks at a phase boundary that is not a multiple of the factor.
        byte[] raw=sample(1000),a=new byte[32000],b=new byte[32000];r.clear();r.process(raw,raw.length,a);
        r.clear();byte[] part=new byte[32000];int n=r.process(java.util.Arrays.copyOfRange(raw,0,1000),1000,b);
        int m=r.process(java.util.Arrays.copyOfRange(raw,1000,raw.length),raw.length-1000,part);
        System.arraycopy(part,0,b,n,m);check(n+m==a.length&&java.util.Arrays.equals(a,b),"stream continuity");
        float[] dc=new float[16000],tone=new float[16000],voice=new float[16000];java.util.Arrays.fill(dc,.1f);
        for(int i=0;i<tone.length;i++){double t=i/16000.0;tone[i]=(float)(.1*Math.sin(2*Math.PI*440*t));voice[i]=(float)(.08*Math.sin(2*Math.PI*170*t)+.05*Math.sin(2*Math.PI*730*t)+.04*Math.sin(2*Math.PI*1500*t));}
        check(!OdinVoiceIdentity.enoughSpeech(dc),"DC rejected");check(!OdinVoiceIdentity.enoughSpeech(tone),"tone rejected");check(OdinVoiceIdentity.enoughSpeech(voice),"varied signal");
        for(String phrase:new String[]{"dije quiero menos volumen","imagina quiero menos volumen","ejemplo quiero escuchar otro tema","repite quiero menos volumen","la frase quiero menos volumen","me explicas quiero menos volumen","dije dime cómo anda el motor"})check(!OdinBrain.classify(phrase).found(),phrase);
        check("next".equals(VoiceCommand.parse("siguiente canción de Spotify")),"Spotify next");
        check("pause".equals(VoiceCommand.parse("pausa canción de Spotify")),"Spotify pause");
        check("play".equals(VoiceCommand.parse("sigue con música")),"resume");
        check("volumeup".equals(VoiceCommand.parse("un poquito más volumen")),"volume");
        check("nowplaying".equals(VoiceCommand.parse("dime qué canción está sonando")),"track");
        check("health".equals(VoiceCommand.parse("dime cómo está el motor")),"health");
        check(VoiceCommand.parse("no pausa canción de Spotify").isEmpty(),"negation");
        System.out.println("Odin Precision: FIR, activity, grammar and ambiguous intents OK");
    }
}
