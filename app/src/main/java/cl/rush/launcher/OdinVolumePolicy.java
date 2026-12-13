package cl.rush.launcher;
/** Volume index arithmetic only; never mute or override a user's subsequent adjustment. */
final class OdinVolumePolicy {
    static int reduced(int original,int minimum){
        if(original<=minimum+1)return original;
        return Math.max(minimum+1,Math.min(original-1,Math.round(original*.70f)));
    }
    static boolean restore(int original,int applied,int current){return applied<original&&current==applied;}
}