package cl.rush.launcher;

/** One dispatch per boot and per action. Pure policy, no hardware dependencies. */
final class RushMediaStartup {
    private int boot=Integer.MIN_VALUE;
    private boolean music,projection;
    synchronized void restore(int next,int musicBoot,int projectionBoot){
        if(boot!=next){boot=next;music=false;projection=false;}
        if(next>=0){music|=musicBoot==next;projection|=projectionBoot==next;}
    }
    synchronized boolean done(String action){return "music".equals(action)?music:"projection".equals(action)&&projection;}
    synchronized boolean claim(String action){
        if("music".equals(action)&&!music){music=true;return true;}
        if("projection".equals(action)&&!projection){projection=true;return true;}
        return false;
    }
    static boolean resumeDeferred(boolean deferred,boolean foreground,boolean pageReady,boolean interactive,boolean musicEnabled,boolean projectionPending){
        return deferred&&foreground&&pageReady&&interactive&&musicEnabled&&!projectionPending;
    }
    static boolean mayRetryLocal(boolean used,boolean musicEnabled,boolean commandSent){return !used&&musicEnabled&&!commandSent;}
    static boolean shouldOpenSpotify(boolean enabled,boolean foreground,boolean installed,boolean playing,boolean projectionPending){
        return enabled&&foreground&&installed&&!playing&&!projectionPending;
    }
    static String playbackDecision(boolean playing,String active,String target){
        if(!playing)return "start";
        return target!=null&&!target.isEmpty()&&target.equals(active)?"target":"other";
    }
}
