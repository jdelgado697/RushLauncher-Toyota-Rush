package cl.rush.launcher;
import java.util.*;
final class OfflineDestinationQuery {
    static String match(String q){
        if(!HomeSearchPolicy.valid(q))return "";
        List<String> terms=new ArrayList<>();
        for(String word:SearchAddressPolicy.norm(q).split(" ")){
            if(word.isEmpty()||Arrays.asList("de","del","la","las","el","los","en","chile","comuna","calle","avenida","pasaje","pje").contains(word))continue;
            if(!word.matches("[a-z0-9]+"))continue;
            terms.add(word.matches("[0-9]+[a-z]?")?word:word+"*");
            if(terms.size()>=10)break;
        }
        return String.join(" ",terms);
    }
    static String sql(boolean near){
        return "SELECT d.lat,d.lon,d.name,d.street,d.number,d.locality,d.near_city,d.precision FROM destination_terms JOIN destinations d ON d.id=destination_terms.docid WHERE destination_terms MATCH ? ORDER BY CASE WHEN d.normalized=? THEN 0 WHEN d.normalized LIKE ? THEN 1 ELSE 2 END,"+
            (near?"((d.lat-?)*(d.lat-?)+(d.lon-?)*(d.lon-?)*0.65),":"")+"d.id LIMIT 15";
    }
}
