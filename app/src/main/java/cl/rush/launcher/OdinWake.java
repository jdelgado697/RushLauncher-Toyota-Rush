package cl.rush.launcher;
import java.text.Normalizer;
import java.util.Locale;
final class OdinWake {
    static String afterWake(String raw){
        if(raw==null)return null;
        String s=raw.trim();
        String norm=Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(?:oye\\s+|hola\\s+)?odin(?:[\\s,.:!?]+|$)").matcher(norm);
        if(!m.find())return null;
        // Indexes correspond for the precomposed Spanish wake words.
        return s.substring(Math.min(m.end(),s.length())).trim();
    }
    static boolean sleep(String raw){
        if(raw==null)return false;
        String s=Normalizer.normalize(raw,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^a-z ]"," ").trim().replaceAll("\\s+"," ");
        return s.equals("descansa")||s.equals("hasta luego")||s.equals("cierra la conversacion")||s.equals("silencio");
    }
}