package cl.rush.launcher;
import java.text.Normalizer;
import java.util.Locale;
final class OdinWake {
    static String normalize(String raw){
        return raw==null?"":Normalizer.normalize(raw,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9 ]"," ").replaceAll("\\s+"," ").trim();
    }
    static String afterWake(String raw){
        String s=normalize(raw);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(?:(?:oye|hola|ok|hey|escucha) )?(?:odin|o din|oh din)(?: |$)").matcher(s);
        return m.find()?s.substring(m.end()).trim():null;
    }
    static boolean sleep(String raw){
        String s=normalize(raw);
        return s.equals("descansa")||s.equals("hasta luego")||s.equals("cierra la conversacion")||s.equals("silencio")||s.equals("adios");
    }
}