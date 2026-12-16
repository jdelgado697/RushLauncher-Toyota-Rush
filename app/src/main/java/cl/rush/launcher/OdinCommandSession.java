package cl.rush.launcher;
/** Wake context grants listening, never speaker identity or permission to dispatch. */
final class OdinCommandSession {
    static boolean active(boolean explicit,boolean background,boolean strict,long now,long until){
        return !background&&(explicit||(!strict&&now<until));
    }
    static long duration(boolean verifiedOwner,int configuredSeconds){
        return 1000L*(verifiedOwner?Math.min(15,configuredSeconds):configuredSeconds);
    }
    static long captureDeadline(long now,long expires){return expires>0?Math.min(now+15000L,expires):now+15000L;}
    // Keep bounded 15-second ASR captures, but retry within the actual command window.
    static boolean retryWindow(boolean active,boolean background,boolean strict,long now,long until){
        return active&&!background&&!strict&&now+350L<until;
    }
    static boolean followupAllowed(boolean strict,String wake){return !strict||wake!=null;}
    static final String SHORT_WAKE="\u0001odin-short-wake";
    static boolean shortWakeHint(boolean wakeOnly,String wake){return wakeOnly&&localWakeOnly(wake);}
    static boolean localWakeOnly(String wake){return wake!=null&&wake.trim().isEmpty();}
}