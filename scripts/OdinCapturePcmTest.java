package cl.rush.launcher;
public class OdinCapturePcmTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  byte[] p={0,(byte)128,(byte)255,127,0,0,0,64};
  float[] f=OdinCapturePcm.decode(p,p.length);check(f.length==4&&f[0]==-1f&&f[2]==0f&&f[3]==.5f);
  check(java.util.Arrays.equals(p,OdinCapturePcm.encode(f)));
  check(OdinCapturePcm.validReference(new float[]{1,0},new float[]{1,0},new float[]{.9f,.1f}));
  check(!OdinCapturePcm.validReference(new float[]{1,0},new float[]{1,0},new float[]{0,1}));
  check(!OdinCapturePcm.validReference(null,new float[]{1,0},new float[]{1,0}));
  System.out.println("Capture PCM and reference verification OK");
 }
}