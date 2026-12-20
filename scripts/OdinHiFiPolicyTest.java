package cl.rush.launcher;
public class OdinHiFiPolicyTest {
    private static int n;
    private static void check(boolean b,String label){n++;if(!b)throw new AssertionError(label);}
    public static void main(String[] args){
        check(OdinHiFiPolicy.waitForMusic(true,true,false,true),"default prioritizes music");
        check(!OdinHiFiPolicy.waitForMusic(true,true,false,false),"resumes after music");
        check(!OdinHiFiPolicy.waitForMusic(true,false,false,true),"opt-in simultaneous listening");
        check(OdinHiFiPolicy.waitForMusic(true,false,true,true),"bad route stops even simultaneous");
        check(!OdinHiFiPolicy.waitForMusic(false,true,true,true),"compatibility mode");
        check(OdinHiFiPolicy.captureRateAllowed(true,true,48000),"48k during music");
        check(!OdinHiFiPolicy.captureRateAllowed(true,true,16000),"no 16k while playing");
        check(OdinHiFiPolicy.captureRateAllowed(true,false,16000),"16k fallback only without playback");
        check(OdinHiFiPolicy.captureRateAllowed(false,true,16000),"compatibility permits native input");
        check(!OdinHiFiPolicy.preferTargetRate(true,true),"Hi-Fi retries 48k first");
        check(OdinHiFiPolicy.preferTargetRate(false,true),"compatibility retry");
        System.out.println("Odin Hi-Fi policy: "+n+" checks passed.");
    }
}
