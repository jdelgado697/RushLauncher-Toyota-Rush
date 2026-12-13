package cl.rush.launcher;
/** Volume index arithmetic only; never mute or override a user's subsequent adjustment. */
final class OdinVolumePolicy {
    static int percent(int value){return value==85||value==70||value==50?value:70;}
    static int reduced(int original,int minimum){return reduced(original,minimum,70);}
    static int reduced(int original,int minimum,int percent){
        if(original<=minimum+1)return original;
        return Math.max(minimum+1,Math.min(original-1,Math.round(original*percent(percent)/100f)));
    }
    static boolean restore(int original,int applied,int current){return applied<original&&current==applied;}
    static boolean restore(int original,int applied,int current,String oldRoute,String currentRoute){
        return oldRoute!=null&&!oldRoute.isEmpty()&&oldRoute.equals(currentRoute)&&restore(original,applied,current);
    }
}