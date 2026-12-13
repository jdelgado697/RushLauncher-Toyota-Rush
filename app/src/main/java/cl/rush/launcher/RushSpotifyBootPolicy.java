package cl.rush.launcher;
/** Start only on the configured output. No media-key fallback to arbitrary players. */
final class RushSpotifyBootPolicy {
    static boolean playing(boolean paused,String uri){return !paused&&uri!=null&&uri.matches("spotify:(track|episode):[A-Za-z0-9]{22}");}
    static boolean progress(String prior,long before,String current,long after){
        return current!=null&&prior!=null&&(!current.equals(prior)||after>before);
    }
    static String fallback(String value){
        if(value==null)return "";String v=value.trim();
        if(v.matches("spotify:(playlist|track|album):[A-Za-z0-9]{22}"))return v;
        if(v.matches("https://open\\.spotify\\.com/(playlist|track|album)/[A-Za-z0-9]{22}(\\?[^#\\s]*)?")){
            String path=v.substring("https://open.spotify.com/".length()).split("\\?",2)[0];return "spotify:"+path.replace('/',':');
        }
        return "";
    }
    static boolean mayOpen(boolean foreground,boolean allowed,boolean navigation,boolean alreadyOpened){return foreground&&allowed&&!navigation&&!alreadyOpened;}
}