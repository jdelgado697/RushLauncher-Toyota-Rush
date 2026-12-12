package cl.rush.launcher;
import java.util.Locale;
import java.util.regex.*;
final class SearchAddressPolicy{
 static String requestedNumber(String q){Matcher m=Pattern.compile("(?:^|\\s)(\\d{1,6}[a-z]?)(?=\\s|,|$)",Pattern.CASE_INSENSITIVE).matcher(q==null?"":q);return m.find()?m.group(1).toLowerCase(Locale.ROOT):"";}
 static boolean matchesNumber(String q,String n){String v=requestedNumber(q);return !v.isEmpty()&&n!=null&&v.equalsIgnoreCase(n.trim());}
 static String precision(String type,String n){if(n==null||n.trim().isEmpty())return "place";if("Point Address".equals(type))return "address";if("Address Range".equals(type))return "interpolated";return "place";}
}
