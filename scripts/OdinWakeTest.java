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
        check("baja el volumen".equals(OdinWake.afterWake("Oye O Din, baja el volumen")));
        check("modo noche".equals(OdinWake.afterWake("¡Hola Odín! modo noche")));
        check("favorite".equals(VoiceCommand.parse("Pon mis canciones favoritas")));
        check("health".equals(VoiceCommand.parse("¿Cómo está el motor?")));
        check("night".equals(VoiceCommand.parse("Activa el modo noche")));
        check("volumedown".equals(VoiceCommand.parse("Por favor baja el volumen")));
        check("next".equals(VoiceCommand.parse("Pon la siguiente canción")));
        check("pause".equals(VoiceCommand.parse("Pausa la música")));
        check("openmap".equals(VoiceCommand.parse("Abre el mapa")));
        check("".equals(VoiceCommand.parse("No bajes el volumen")));
        check("".equals(VoiceCommand.parse("No quiero que pauses Spotify")));
        check("".equals(VoiceCommand.parse("Dijo baja el volumen")));
        System.out.println("Odín: política de activación y acciones OK");
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
}