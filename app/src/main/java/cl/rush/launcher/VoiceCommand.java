package cl.rush.launcher;
import java.text.Normalizer;
import java.util.Locale;
final class VoiceCommand {
    static String parse(String raw){
        if(raw==null||raw.length()>160)return "";
        String s=Normalizer.normalize(raw,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9 ]"," ").replaceAll("\\s+"," ").trim();
        String original=s;
        s=s.replaceFirst("^(?:(?:oye|hola|ok|hey|escucha) )?(?:rush|odin|o din|oh din)\\s+","").replaceFirst("^(?:(?:por favor|puedes|podrias|quiero que|necesito que|me puedes|me podrias|te pido que|quisiera que)\\s+){1,3}","").replaceFirst("\\s+por favor$","").trim();
        boolean requested=original.matches(".*\\b(?:quiero que|necesito que|te pido que|quisiera que) .*");
        if(!requested&&s.matches("^(?:subas|aumentes|bajes|reduzcas|abras|inicies|cambies|vuelvas|pauses|detengas|reanudes|continues|pongas|reproduzcas) .*"))return "";
        if(s.matches("(?:pon|ponme|deja) (?:la )?(?:spotify|musica|reproduccion) en pausa"))return "pause";
        if(s.matches("(?:dime |decir |decirme )?que cancion (?:suena|esta sonando|estoy escuchando)"))return "nowplaying";
        if(s.matches("(?:me digas |dime |decirme )?(?:el )?estado del (?:motor|vehiculo)"))return "health";
        if(s.matches("(?:avanza|pasa) a la siguiente cancion(?: de spotify)?"))return "next";
        if(s.matches("(?:continua|reanuda) (?:la )?musica en spotify"))return "play";
        if(s.matches("(?:sube|baja) (?:un (?:poco|poquito) )?(?:el )?volumen de spotify"))return s.startsWith("sube")?"volumeup":"volumedown";
        // Match whole phrases rather than unsafe substring guesses.
        if(s.matches(".*\\b(?:no|nunca|jamas|tampoco)\\b.*")&&!s.startsWith("llevame ")&&!s.startsWith("busca destino "))return "";
        if(s.matches("(?:pon|ponme|reproduce|coloca|colocame) (?:mi musica favorita|mis favoritas|mis canciones favoritas|mis temas favoritos|una cancion favorita|las canciones que mas escucho|mis canciones mas escuchadas)(?: en spotify)?"))return "favorite";
        if(s.matches("(?:(?:pon|ponme|pasa|cambia|salta) (?:a )?(?:la )?)?(?:siguiente(?: cancion| tema)?|proxima cancion|proximo tema|otra cancion)(?: (?:de|en) spotify)?"))return "next";
        if(s.matches("(?:(?:pon|ponme|vuelve|regresa) (?:a )?(?:la )?)?(?:cancion anterior|anterior|tema anterior)(?: (?:de|en) spotify)?"))return "previous";
        if(s.matches("(?:pausa|pausar|deten|para|parar) (?:la )?(?:musica|spotify|cancion|reproduccion)(?: de spotify)?"))return "pause";
        if(s.matches("(?:sigue con (?:la )?musica)"))return "play";
        if(s.matches("(?:continua|continuar|reanuda|reanudar|reproduce|reproducir|pon|ponme) (?:la )?(?:musica|spotify|cancion|reproduccion)"))return "play";
        if(s.matches("(?:sube|subeme|subas|subir|subele|aumenta|aumentes|aumentar|incrementa) (?:un (?:poco|poquito) )?(?:(?:el|al|la) )?(?:volumen|sonido|musica)(?: un (?:poco|poquito))?"))return "volumeup";
        if(s.matches("(?:baja|bajame|bajes|bajar|bajale|reduce|reduzcas|reducir|disminuye) (?:un (?:poco|poquito) )?(?:(?:el|al|la) )?(?:volumen|sonido|musica)(?: un (?:poco|poquito))?"))return "volumedown";
        if(s.matches("(?:abre|abras|abrir|inicia|inicies|iniciar|activa) (?:spotify|espotifai|espoti|spoty|spotifai)"))return "openspotify";
        if(s.matches("(?:abre|abrir|muestra|mostrar) (?:el )?(?:mapa|navegador|gps)"))return "openmap";
        if(s.matches("(?:(?:activa|activar|pon|cambia a|coloca) (?:el )?)?(?:modo noche|modo nocturno|tema oscuro)"))return "night";
        if(s.matches("(?:(?:activa|activar|pon|cambia a|coloca) (?:el )?)?(?:modo dia|modo diurno|tema claro)"))return "day";
        if(s.matches("(?:(?:dime )?como esta (?:el |mi )?(?:motor|vehiculo|auto)|como va (?:el |mi )?motor|(?:cual es )?la temperatura del motor|temperatura del motor|revisa (?:el )?motor)"))return "health";
        if(s.matches("(?:cuanto tiempo falta(?: para llegar)?|cuando llegamos|a que hora llegamos)"))return "eta";
        if(s.matches("(?:busca|buscar|encuentra) (?:una |la )?(?:bencinera|gasolinera|estacion de servicio)(?: cercana| mas cercana)?"))return "fuelstop";
        if(s.matches("(?:cancela|cancelar|finaliza|termina) (?:la )?(?:ruta|navegacion)"))return "cancelroute";
        if(s.matches("(?:que sabes hacer|comandos|prueba de voz|estas ahi|me escuchas)"))return "help";
        if(s.matches("(?:cuanta bencina (?:me )?queda|cuantos kilometros (?:me quedan|puedo recorrer)|cuanto combustible me queda)"))return "range";
        if(s.matches("(?:como va el consumo|consumo de bencina|cuanto he recorrido)"))return "trip";
        if(s.matches("(?:pon|activa|cambia a) (?:el )?modo automatico"))return "auto";
        if(s.matches("(?:cambia|cambiame|salta|saltate) (?:esta |la )?(?:cancion|tema)"))return "next";
        if(s.matches("(?:pon|ponme|coloca|colocame) (?:una |algo de |la )?musica(?: en spotify)?"))return "play";
        if(s.matches("(?:deten|para|pausa|pausame) (?:esta |la )?musica"))return "pause";
        // Explicit paraphrases: still whole-phrase matching, no fuzzy actuation.
        if(s.matches("(?:cambia|cambies|cambiar|saltate|salta|saltar) (?:a )?(?:la )?(?:siguiente cancion|cancion siguiente|siguiente tema|tema siguiente)"))return "next";
        if(s.matches("(?:vuelve|vuelvas|volver|regresa|regresar) (?:a )?(?:la |el )?(?:cancion anterior|tema anterior)"))return "previous";
        if(s.matches("(?:pausa|pauses|pausar|deten|detengas|detener) (?:la )?(?:musica|reproduccion|spotify)(?: de spotify)?"))return "pause";
        if(s.matches("(?:reanuda|reanudes|reanudar|continua|continues|continuar) (?:la )?(?:musica|reproduccion|spotify)(?: de spotify)?"))return "play";
        if(s.matches("(?:pon|pongas|poner|reproduce|reproduzcas|reproducir) (?:una |alguna )?(?:de )?(?:mis favoritas|mis canciones favoritas|las canciones que mas escucho)(?: en spotify)?"))return "favorite";
        if(s.matches("(?:(?:activa|activar|pon|ponme|cambia a|coloca) (?:el )?)?(?:modo amoled|tema amoled)"))return "amoled";
        if(s.matches("(?:(?:(?:dime|me puedes decir|puedes decir|podrias decir) )?que cancion (?:esta sonando|estoy escuchando)|(?:dime )?que musica esta sonando)"))return "nowplaying";
        // Explicit, bounded paraphrases; never match a fragment of a conditional or compound order.
        if(s.matches("(?:pon|ponme|reproduce|vuelve a|regresa a) (?:la |el )?(?:cancion|tema) que sonaba antes"))return "previous";
        if(s.matches("(?:vuelve|regresa) al tema que sonaba antes"))return "previous";
        if(s.matches("(?:revisa si (?:el|mi) motor esta bien|dime si hay avisos del motor|quiero saber si el auto tiene alertas)"))return "health";
        if(s.matches("un (?:poco|poquito) mas (?:de )?volumen"))return "volumeup";
        if(s.matches("un (?:poco|poquito) menos (?:de )?volumen"))return "volumedown";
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
            case "acepta destino recibido":case "aceptar destino recibido":case "confirma destino recibido":return "connectaccept";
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
                if(query.matches(".*\\b(?:no al|no a|y (?:pausa|pon|reproduce|sube|baja|cancela|abre|llevame|busca)|(?:luego|despues|pero) (?:pausa|pon|reproduce|sube|baja|cancela|abre|llevame|busca)).*"))return "";
                return query.length()>=3&&query.length()<=100?"destination:"+query:"";
        }
    }
    static boolean requiresStop(String action){
        return action!=null&&action.startsWith("destination:")||"home".equals(action)||"work".equals(action)||"fuelstop".equals(action)||"cancelroute".equals(action)||"connectaccept".equals(action);
    }
}
