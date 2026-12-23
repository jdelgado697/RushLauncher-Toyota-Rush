package cl.rush.launcher;

/** No global media keys or remote-device transfer during ignition. */
final class RushSpotifySessionPolicy {
    static boolean target(String packageName, boolean local){return "com.spotify.music".equals(packageName)&&local;}
    static boolean mayPlay(boolean alreadyPlaying,boolean otherAudio,boolean sent,boolean allowed){return !alreadyPlaying&&!otherAudio&&!sent&&allowed;}
    static boolean confirmed(boolean playing,String first,long before,String next,long after){return playing&&first!=null&&!first.isEmpty()&&next!=null&&!next.isEmpty()&&(!first.equals(next)||after>before);}
    static boolean canRetry(boolean sent,int attempt){return !sent&&attempt<2;}
    static boolean savedNmea(boolean stored,boolean enabled){return stored&&enabled;}
}
