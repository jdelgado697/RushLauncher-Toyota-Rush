package cl.rush.launcher;
import java.util.Random;
public class OdinReliabilityTest{
 static int n;
 static void check(boolean ok,String label){n++;if(!ok)throw new AssertionError(label);}
 static float[] voice(int len){float[] a=new float[len];for(int i=0;i<len;i++){double t=i/16000d;a[i]=(float)(.08*Math.sin(2*Math.PI*170*t)+.05*Math.sin(2*Math.PI*730*t)+.04*Math.sin(2*Math.PI*1500*t));}return a;}
 public static void main(String[] args){
   for(int seed=0;seed<20;seed++){Random r=new Random(seed);float[] noise=new float[16000];for(int i=0;i<noise.length;i++)noise[i]=(r.nextFloat()*2-1)*.1f;check(!OdinVoiceIdentity.enoughSpeech(noise),"noise "+seed);}
   check(OdinVoiceIdentity.shortSpeech(voice(8000))&&!OdinVoiceIdentity.enoughSpeech(voice(8000)),"short verified speech");
   check(!OdinVoiceIdentity.shortSpeech(voice(4800)),"too short");
   check(OdinVoiceIdentity.shortCommand("Odín pausa")&&!OdinVoiceIdentity.shortCommand("Odín llévame a casa")&&!OdinVoiceIdentity.shortCommand("Odín ayuda"),"short media only");
   check(OdinVoiceIdentity.SHORT_THRESHOLD>OdinVoiceIdentity.THRESHOLD,"stricter identity");
   OdinVoiceWindow w=new OdinVoiceWindow();byte[] b=new byte[3200];for(int i=0;i<10;i++)w.append(b,b.length);
   check(w.slice(.1,1.15)==null,"missing timeline");
   check(w.sliceShort(.1,.5)!=null&&w.slice(.1,.5)==null,"short bounded clip");
   check(!OdinVoiceQuality.accepts("Odín pausa",new double[]{.99,.35},true),"wake confidence cannot mask command");
   check(!OdinVoiceQuality.accepts("pausa",new double[]{.58},false),"weak active command");
   String[][] commands={{"me puedes decir qué canción está sonando","nowplaying"},{"puedes decirme qué canción está sonando","nowplaying"},{"qué canción suena","nowplaying"},{"pon Spotify en pausa","pause"},{"pon la música en pausa","pause"},{"sube un poco el volumen de Spotify","volumeup"},{"avanza a la siguiente canción","next"},{"continúa la música en Spotify","play"},{"necesito que me digas el estado del motor","health"},{"llévame a casa no al trabajo",""},{"llévame a casa y pausa Spotify",""},{"busca destino hospital y pausa Spotify",""},{"bajes volumen",""},{"pauses Spotify",""}};
   for(String[] row:commands)check(VoiceCommand.parse(row[0]).equals(row[1]),row[0]);
   check(!OdinBrain.classify("mi amigo quiere escuchar otro tema").found(),"third party");
   check(OdinVerifiedTurn.readOnly("nowplaying")&&OdinVerifiedTurn.readOnly("help"),"safe queries");
   OdinMicHealth mic=new OdinMicHealth();for(int i=0;i<29;i++)check(!mic.silent(b,b.length),"before 3s");check(mic.silent(b,b.length),"3s zeros");b[0]=1;check(!mic.silent(b,b.length),"signal recovers");
   System.out.println("Odin 11.2.3 Reliability: "+n+" regression checks passed");
 }
}
