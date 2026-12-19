package cl.rush.launcher;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;

/** Text evidence only: a registered point is not proof of a building entrance. */
final class SearchAddressPolicy{
 static String norm(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("\\bav\\.?\\b","avenida").replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");}
 static final Pattern NUMBER=Pattern.compile("(?:^|\\s)(\\d{1,6}[a-z]?)(?=\\s|,|$)",Pattern.CASE_INSENSITIVE);
 static final class Parts{
  String number="",street="",locality="";
  Parts(String raw){
   String q=raw==null?"":raw.trim();Matcher m=NUMBER.matcher(q);int start=-1,end=-1;
   while(m.find()){
    String before=norm(q.substring(0,m.start(1))),after=norm(q.substring(m.end(1)));
    // Numbers belonging to date-named streets or road refs are not civic numbers.
    if(before.isEmpty()||before.matches(".*(?:^| )(?:ruta|carretera|calle|avenida|pasaje|pje)$")||after.matches("^de (?:enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)(?: .*|$)"))continue;
    number=m.group(1).toLowerCase(Locale.ROOT);start=m.start(1);end=m.end(1);
   }
   if(start>=0){street=norm(q.substring(0,start));locality=norm(q.substring(end));}
  }
 }
 static String requestedNumber(String q){return new Parts(q).number;}
 static boolean matchesNumber(String q,String n){String v=requestedNumber(q);return !v.isEmpty()&&n!=null&&v.equalsIgnoreCase(n.trim());}
 static String precision(String type,String n){if(n==null||n.trim().isEmpty())return "place";if("Point Address".equals(type))return "address";if("Address Range".equals(type))return "interpolated";return "place";}
 static List<String> words(String s,boolean street){
  List<String> out=new ArrayList<>();
  for(String w:norm(s).split(" ")){
   if(w.isEmpty()||Arrays.asList("de","del","la","las","el","los","en","chile","comuna").contains(w))continue;
   if(street&&Arrays.asList("calle","avenida","pasaje","pje","av","camino").contains(w))continue;
   out.add(w);
  }return out;
 }
 static boolean covers(List<String> a,List<String> b){return !a.isEmpty()&&b.containsAll(a);}
 static boolean typo(String a,String b){
  if(a.equals(b))return true;
  if(Math.min(a.length(),b.length())<5||Math.abs(a.length()-b.length())>1)return false;
  if(a.length()==b.length()){
   int first=-1,last=-1,count=0;
   for(int i=0;i<a.length();i++)if(a.charAt(i)!=b.charAt(i)){if(first<0)first=i;last=i;count++;}
   return count==1||count==2&&last==first+1&&a.charAt(first)==b.charAt(last)&&a.charAt(last)==b.charAt(first);
  }
  String x=a.length()>b.length()?a:b,y=a.length()>b.length()?b:a;
  for(int i=0;i<x.length();i++)if((x.substring(0,i)+x.substring(i+1)).equals(y))return true;
  return false;
 }
 static boolean fuzzyCovers(List<String> a,List<String> b){if(a.isEmpty())return false;for(String w:a){boolean hit=false;for(String v:b)if(typo(w,v)){hit=true;break;}if(!hit)return false;}return true;}
 // 0: full registered text match; 1: interpolation; 2: plausible typo or partial;
 // 3: incomplete or mismatched. Never treat a matching number alone as exact.
 static int rank(String q,String name,String detail,String street,String locality,String number,String precision){
  Parts p=new Parts(q);
  if("street".equals(precision))return covers(words(p.number.isEmpty()?q:p.street,true),words(street+" "+detail,true))?2:3;
  if(!p.number.isEmpty()){
   List<String> wanted=words(p.street,true),actual=words(street,true),place=words(p.locality,false),provided=words(locality,false);
   boolean n=matchesNumber(q,number),s=covers(wanted,actual)&&covers(actual,wanted),l=place.isEmpty()||covers(place,provided);
   if(n&&s&&l){if("address".equals(precision))return 0;if("interpolated".equals(precision))return 1;}
   if(n&&fuzzyCovers(wanted,actual)&&fuzzyCovers(actual,wanted)&&(place.isEmpty()||fuzzyCovers(place,provided)))return 2;
   return 3;
  }
  // For POI names, address text alone does not make an unrelated business relevant.
  List<String> wanted=words(q,false),names=words(name,false),all=words(name+" "+locality,false);
  boolean shared=false;for(String w:wanted)if(names.contains(w)){shared=true;break;}
  if(shared&&covers(wanted,all))return 0;
  if(fuzzyCovers(wanted,all))return 2;
  if(shared&&covers(wanted,words(name+" "+detail+" "+locality,false)))return 2;
  return 3;
 }
}
