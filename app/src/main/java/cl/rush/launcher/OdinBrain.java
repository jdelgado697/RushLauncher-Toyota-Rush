package cl.rush.launcher;

import java.text.Normalizer;
import java.util.*;

/** Compact supervised nearest-example intent classifier. No generative model or remote calls. */
final class OdinBrain {
    private static final String[][] TRAIN={
        {"health","revisa si el motor esta bien","dime como anda el motor","como anda mi motor","esta bien la temperatura del refrigerante","revisa temperatura refrigerante","dame un diagnostico del motor","quiero saber si el auto tiene alertas","dime si hay avisos del motor"},
        {"range","dime cuanta autonomia tengo","hasta donde puedo llegar con la bencina","cuanto me alcanza la bencina","para cuantos kilometros alcanza el combustible","dime cuanto combustible me queda","cuanta autonomia tiene el auto"},
        {"eta","cuanto nos falta para llegar","dime cuando llegaremos","en cuanto tiempo llegamos al destino","dime la hora estimada de llegada","cuantos minutos faltan para llegar","dime cuanto queda de viaje hasta el destino"},
        {"trip","dime cuanto hemos recorrido","cuantos kilometros llevamos recorridos","como ha estado el rendimiento de combustible","dime el consumo del viaje","dame el resumen del viaje","cuanta bencina hemos gastado"},
        {"next","cambia la cancion por otra","quiero escuchar otro tema","pasemos al siguiente tema","salta esta cancion","cambia el tema que esta sonando"},
        {"previous","vuelve al tema que sonaba antes","quiero escuchar la cancion anterior","regresa a la cancion pasada"},
        {"pause","deja de tocar la musica","detiene lo que esta sonando","quiero que pares la reproduccion","deja en pausa la musica"},
        {"play","sigue tocando la musica","quiero seguir escuchando musica","continua lo que estaba sonando","vuelve a poner la musica"},
        {"favorite","pon algo de lo que siempre escucho","quiero escuchar mis temas preferidos","elige una de mis canciones favoritas","pon una cancion de las que mas escucho"},
        {"volumedown","el sonido esta demasiado fuerte","quiero menos volumen","bajale un poco al sonido","reduce el nivel de la musica"},
        {"volumeup","el sonido esta demasiado bajo","quiero mas volumen","subele un poco al sonido","aumenta el nivel de la musica"}
    };
    private static final Set<String> STOP=new HashSet<>(Arrays.asList("a","al","de","del","el","la","las","los","lo","un","una","mi","mis","me","se","que","en","con","por","favor","puedes","podrias","dime","quiero","esta","este","esto","esa","ese","tengo","tiene","hemos","nos","para"));
    static final class Match {
        final String action;final double score;final boolean readOnly;
        Match(String a,double s){action=a;score=s;readOnly=isReadOnly(a);}
        boolean found(){return !action.isEmpty();}
    }
    private static final Match NONE=new Match("",0);
    private static String normalize(String text){
        if(text==null||text.length()>160)return "";
        return Normalizer.normalize(text,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]"," ").replaceAll("\\s+"," ").trim();
    }
    static boolean isReadOnly(String action){return "health".equals(action)||"range".equals(action)||"eta".equals(action)||"trip".equals(action);}
    static boolean isMedia(String action){return "next".equals(action)||"previous".equals(action)||"pause".equals(action)||"play".equals(action)||"favorite".equals(action)||"volumedown".equals(action)||"volumeup".equals(action);}
    static String label(String action){
        switch(action==null?"":action){
            case "health":return "consultar estado del motor";case "range":return "consultar autonomía";case "eta":return "consultar llegada";case "trip":return "consultar resumen del viaje";
            case "next":return "siguiente canción";case "previous":return "canción anterior";case "pause":return "pausar música";case "play":return "reanudar música";
            case "favorite":return "reproducir favoritas";case "volumedown":return "bajar volumen";case "volumeup":return "subir volumen";default:return "";
        }
    }
    private static Set<String> features(String text){
        Set<String> result=new HashSet<>();String last="";
        for(String word:text.split(" ")){
            if(word.isEmpty()||STOP.contains(word))continue;
            result.add(word);if(!last.isEmpty())result.add(last+"_"+word);last=word;
        }
        return result;
    }
    private static double cosine(Set<String> a,Set<String> b){
        if(a.isEmpty()||b.isEmpty())return 0;int overlap=0;for(String x:a)if(b.contains(x))overlap++;
        return overlap/Math.sqrt((double)a.size()*b.size());
    }
    static Match classify(String raw){
        String s=normalize(raw);
        // Exact safe training examples can include "si" as an indirect question or
        // "antes" as a song reference. Do not weaken the general inference guard.
        if(s.equals("revisa si el motor esta bien")||s.equals("quiero saber si el auto tiene alertas")||s.equals("dime si hay avisos del motor"))return new Match("health",1);
        if(s.equals("vuelve al tema que sonaba antes"))return new Match("previous",1);
        // Do not infer compound, negated, conditional, quoted or safety-sensitive instructions.
        if(s.isEmpty()||s.matches(".*\\b(no|nunca|jamas|tampoco|si|pero|aunque|luego|despues|antes|excepto|y|o|freno|acelera|acelerar|volante|conduce|conducir|puerta|luces|faros|borra|elimina|ignora|instrucciones|dije|decir|dice|dicho|imagina|imaginemos|repite|repetir|ejemplo|frase|explicas|explica|supongamos|supone|hipoteticamente|quiere|amigo|amiga|pregunto|pregunta|preguntan|comentario|comenta|citando)\\b.*"))return NONE;
        Set<String> q=features(s);if(q.size()<3)return NONE;
        String best="";double top=0,second=0;
        for(String[] row:TRAIN){
            double score=0;for(int i=1;i<row.length;i++)score=Math.max(score,cosine(q,features(normalize(row[i]))));
            if(score>top){second=top;top=score;best=row[0];}else second=Math.max(second,score);
        }
        if(top<.70||top-second<.20)return NONE;
        return new Match(best,top);
    }
}