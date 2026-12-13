package cl.rush.launcher;
import java.text.Normalizer;
import java.util.Locale;
final class VoiceCommand {
    static String parse(String raw){
        if(raw==null||raw.length()>160)return "";
        String s=Normalizer.normalize(raw,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9 ]"," ").replaceAll("\\s+"," ").trim();
        s=s.replaceFirst("^rush\\s+","");
        switch(s){
            case "pon mis favoritas":case "reproduce mis favoritas":case "musica aleatoria":return "favorite";
            case "siguiente cancion":case "siguiente":return "next";
            case "cancion anterior":case "anterior":return "previous";
            case "pausa musica":case "pausa spotify":case "pausa":return "pause";
            case "continua musica":case "reanuda spotify":case "reproduce musica":return "play";
            case "llevame a casa":case "ir a casa":return "home";
            case "llevame al trabajo":case "ir al trabajo":return "work";
            case "busca una bencinera":case "busca bencinera":case "busca una estacion de servicio":return "fuelstop";
            case "cancela ruta":case "finaliza ruta":return "cancelroute";
            case "estado del vehiculo":case "estado del motor":return "health";
            case "cuanto falta":case "cuanto falta para llegar":case "hora de llegada":return "eta";
            case "cuanto combustible queda":case "autonomia":return "range";
            case "consumo de combustible":case "rendimiento":case "estado del viaje":return "trip";
            case "activa modo noche":case "modo noche":return "night";
            case "activa modo dia":case "modo dia":return "day";
            case "modo automatico":return "auto";
            case "sube el volumen":case "sube volumen":case "aumenta el volumen":return "volumeup";
            case "baja el volumen":case "baja volumen":case "reduce el volumen":return "volumedown";
            case "abre spotify":return "openspotify";
            case "abre android auto":case "abre autokit":return "openautokit";
            case "ayuda":case "que puedes hacer":return "help";
            default:
                String query="";
                if(s.startsWith("busca destino "))query=s.substring("busca destino ".length());
                else if(s.startsWith("llevame a "))query=s.substring("llevame a ".length());
                else if(s.startsWith("llevame al "))query=s.substring("llevame al ".length());
                return query.length()>=3&&query.length()<=100?"destination:"+query:"";
        }
    }
    static boolean requiresStop(String action){
        return action!=null&&action.startsWith("destination:")||"home".equals(action)||"work".equals(action)||"fuelstop".equals(action)||"cancelroute".equals(action);
    }
}
