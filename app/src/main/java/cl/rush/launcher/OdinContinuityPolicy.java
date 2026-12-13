package cl.rush.launcher;
/** A foreground lease never grants screen-off or UI actions. */
final class OdinContinuityPolicy {
    static boolean canListen(boolean enabled,boolean alive,boolean interactive,boolean visible,boolean lease){
        return enabled&&alive&&interactive&&(visible||lease);
    }
    static boolean canDispatch(boolean available,boolean navigationSpeaking,boolean visible,String command){
        return available&&!navigationSpeaking&&(visible||backgroundCommand(command));
    }
    static boolean backgroundCommand(String cmd){
        return "play".equals(cmd)||"pause".equals(cmd)||"next".equals(cmd)||"previous".equals(cmd)||"volumeup".equals(cmd)||"volumedown".equals(cmd);
    }
}