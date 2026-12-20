package cl.rush.launcher;

/** Pure decisions shared by automatic listening and capture. Music playback is never paused. */
final class OdinHiFiPolicy {
    static boolean waitForMusic(boolean hiFi,boolean priority,boolean routeBlocked,boolean musicActive){
        return hiFi&&musicActive&&(priority||routeBlocked);
    }
    static boolean captureRateAllowed(boolean hiFi,boolean musicActive,int rate){
        return !hiFi||!musicActive||rate==48000;
    }
    static boolean preferTargetRate(boolean hiFi,boolean requested){return !hiFi&&requested;}
}
