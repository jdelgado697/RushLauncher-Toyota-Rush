package cl.rush.launcher;
import java.text.Normalizer;
import java.util.*;

/** Bounded ranker for named OSM settlements; not an address geocoder. */
final class OfflinePlaceRank {
 static String normalize(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();}
 static int match(String needle,String name){
  if(needle.length()<3||name.isEmpty())return -1;
  if(name.equals(needle))return 0;
  if(name.startsWith(needle))return 1;
  String[] words=needle.split(" "),names=name.split(" ");
  boolean all=true;
  for(String w:words){boolean found=false;for(String n:names)if(n.equals(w)||(w.length()>=3&&n.startsWith(w))){found=true;break;}if(!found){all=false;break;}}
  if(all)return 2;
  return name.contains(needle)?3:-1;
 }
 static boolean chile(double lat,double lon){return Double.isFinite(lat)&&Double.isFinite(lon)&&lat>=-56.5&&lat<=-17&&lon>=-110&&lon<=-66;}
 static double km(double a,double b,double c,double d){double x=Math.toRadians(c-a),y=Math.toRadians(d-b),v=Math.sin(x/2)*Math.sin(x/2)+Math.cos(Math.toRadians(a))*Math.cos(Math.toRadians(c))*Math.sin(y/2)*Math.sin(y/2);return 12742*Math.asin(Math.sqrt(Math.max(0,Math.min(1,v))));}
 static final class Hit {
  final String name;final double lat,lon,km;final int kind,rank;
  Hit(String n,double a,double b,int k,int r,double dist){name=n;lat=a;lon=b;kind=k;rank=r;km=dist;}
 }
 static final Comparator<Hit> ORDER=Comparator.comparingInt((Hit x)->x.rank).thenComparingDouble(x->Math.max(0,x.kind)*30+x.km).thenComparing(x->x.name).thenComparingDouble(x->x.lat).thenComparingDouble(x->x.lon);
 static final class Top{
  final int cap;final PriorityQueue<Hit> queue=new PriorityQueue<>(ORDER.reversed());
  Top(int n){cap=Math.max(1,Math.min(10,n));}
  void offer(Hit x){
   if(x==null||!chile(x.lat,x.lon)||!Double.isFinite(x.km)||x.km<0||x.rank<0)return;
   for(Hit old:queue)if(old.name.equals(x.name)&&km(old.lat,old.lon,x.lat,x.lon)<.03)return;
   if(queue.size()<cap)queue.offer(x);else if(ORDER.compare(x,queue.peek())<0){queue.poll();queue.offer(x);}
  }
  List<Hit> sorted(){List<Hit> out=new ArrayList<>(queue);out.sort(ORDER);return out;}
 }
}
