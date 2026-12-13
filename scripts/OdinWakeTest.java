package cl.rush.launcher;
public class OdinWakeTest {
    public static void main(String[] args){
        check("".equals(OdinWake.afterWake("Odín")));
        check("sube volumen".equals(OdinWake.afterWake("Oye Odín, sube volumen")));
        check(OdinWake.afterWake("Jardín") == null);
        check(OdinWake.afterWake("Me gusta Odín") == null);
        check(OdinWake.afterWake("odinario") == null);
        check(OdinWake.sleep("Cierra la conversación"));
        check(!OdinWake.sleep("No cierres la conversación"));
        check("volumeup".equals(VoiceCommand.parse("sube el volumen")));
        check("openspotify".equals(VoiceCommand.parse("abre Spotify")));
        check(VoiceCommand.requiresStop("destination:loncoche"));
        System.out.println("Odín: política de activación y acciones OK");
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
}