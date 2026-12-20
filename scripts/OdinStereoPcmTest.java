package cl.rush.launcher;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
public class OdinStereoPcmTest {
    private static int n;
    private static void check(boolean ok,String label){n++;if(!ok)throw new AssertionError(label);}
    private static byte[] pcm(int... values){byte[] b=new byte[values.length*2];for(int i=0;i<values.length;i++){b[2*i]=(byte)values[i];b[2*i+1]=(byte)(values[i]>>8);}return b;}
    private static short value(byte[] b,int i){return (short)((b[i]&255)|(b[i+1]<<8));}
    private static void channels(byte[] b){check(b.length%4==0,"complete stereo frames");for(int i=0;i<b.length;i+=4)if(value(b,i)!=value(b,i+2))throw new AssertionError("channels differ");}
    public static void main(String[] args){
        OdinStereoPcm converter=new OdinStereoPcm(48000);
        byte[] up=converter.convert(pcm(1000,3000,-1000));
        check(up.length==24,"24k to 48k exactly");
        check(value(up,0)==1000&&value(up,4)==1000&&value(up,8)==2000&&value(up,12)==3000&&value(up,16)==1000&&value(up,20)==-1000,"linear interpolation");channels(up);
        int[] rates={32000,44100,48000,88200,96000,192000};
        byte[] source=new byte[48000];new java.util.Random(42).nextBytes(source);
        for(int rate:rates){
            byte[] whole=new OdinStereoPcm(rate).convert(source);
            check(whole.length==rate*4,"one second at "+rate);channels(whole);
            OdinStereoPcm fragmented=new OdinStereoPcm(rate);ByteArrayOutputStream joined=new ByteArrayOutputStream();
            for(int at=0;at<source.length;at+=317){byte[] part=fragmented.convert(Arrays.copyOfRange(source,at,Math.min(source.length,at+317)));joined.write(part,0,part.length);}
            check(Arrays.equals(whole,joined.toByteArray()),"arbitrary packet split "+rate);
            fragmented.reset();check(Arrays.equals(whole,fragmented.convert(source)),"reset "+rate);
        }
        check(new OdinStereoPcm(48000).convert(new byte[0]).length==0,"empty");
        OdinStereoPcm odd=new OdinStereoPcm(44100);check(odd.convert(new byte[]{1}).length==0,"partial sample held");odd.reset();check(odd.convert(new byte[]{2}).length==0,"reset removes incomplete sample");
        check(OdinStereoPcm.preferredRate("44100")==44100&&OdinStereoPcm.preferredRate("48000")==48000,"native clock");
        check(OdinStereoPcm.preferredRate("8000")==48000&&OdinStereoPcm.preferredRate(null)==48000&&OdinStereoPcm.preferredRate("invalid")==48000,"invalid output property fallback");
        System.out.println("Odin stereo PCM: "+n+" checks passed.");
    }
}
