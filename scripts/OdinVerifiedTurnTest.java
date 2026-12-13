package cl.rush.launcher;
public class OdinVerifiedTurnTest{
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
  check(OdinVerifiedTurn.allowed(true,true,true,true));
  check(!OdinVerifiedTurn.allowed(false,true,true,true));check(!OdinVerifiedTurn.allowed(true,false,true,true));check(!OdinVerifiedTurn.allowed(true,true,false,true));check(!OdinVerifiedTurn.allowed(true,true,true,false));
  check(OdinVerifiedTurn.readOnly("health")&&OdinVerifiedTurn.readOnly("eta")&&!OdinVerifiedTurn.readOnly("volumeup")&&!OdinVerifiedTurn.readOnly("destination:loncoche"));
  float[] f=new float[16000];java.util.Arrays.fill(f,.5f);byte[] b=OdinVerifiedTurn.pcm24(f);check(b.length==48000&&b[0]==0&&b[1]==64);
  f[0]=Float.NaN;check(OdinVerifiedTurn.pcm24(f)==null);check(OdinVerifiedTurn.pcm24(new float[10])==null);
  System.out.println("Verified turn policy and PCM resampling OK");
 }
}