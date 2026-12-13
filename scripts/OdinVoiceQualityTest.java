package cl.rush.launcher;
public class OdinVoiceQualityTest{
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(OdinVoiceQuality.accepts("Odín baja volumen",new double[]{.91,.81,.9},true));
        check(!OdinVoiceQuality.accepts("Odín baja volumen",new double[]{.4,.95,.95},true));
        check(!OdinVoiceQuality.accepts("baja volumen",new double[]{.99,.99},true));
        check(OdinVoiceQuality.accepts("baja volumen",new double[]{.8,.8},false));
        check(!OdinVoiceQuality.accepts("baja volumen",new double[]{.9,.1},false));
        check(!OdinVoiceQuality.accepts("Odín",new double[]{Double.NaN},true));
        check(!OdinVoiceQuality.accepts("Odín baja volumen",new double[]{.9},true));
        check(OdinVoiceQuality.windowSeconds(12)==45&&OdinVoiceQuality.windowSeconds(15)==15&&OdinVoiceQuality.windowSeconds(30)==30);
        System.out.println("Odin confidence and local window policy OK");
    }
}