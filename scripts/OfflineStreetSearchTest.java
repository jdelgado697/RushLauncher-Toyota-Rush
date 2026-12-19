package cl.rush.launcher;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
public class OfflineStreetSearchTest{
 static int count;
 static void c(boolean test,String label){count++;if(!test)throw new AssertionError(label);}
 static byte[] line(double... xy){ByteBuffer b=ByteBuffer.allocate(xy.length*4).order(ByteOrder.LITTLE_ENDIAN);for(double v:xy)b.putInt((int)Math.round(v*1e6));return b.array();}
 public static void main(String[] args){
  OfflineStreetSearch.Query q=new OfflineStreetSearch.Query("Manuel Bulnes 271 Loncoche");
  c(q.stem.equals("manuel bulnes")&&q.city.equals("loncoche"),"number and municipality parsing");
  c(new OfflineStreetSearch.Query("21 de Mayo").stem.equals("21 de mayo"),"date street name");
  c(SearchAddressPolicy.requestedNumber("Avenida 21 de Mayo").isEmpty(),"not house number");
  c(SearchAddressPolicy.requestedNumber("Ruta 5").isEmpty(),"road ref");
  c(SearchAddressPolicy.requestedNumber("21 de Mayo 123 Temuco").equals("123"),"numbered date street");
  c(OfflineStreetSearch.suffix("manuel bulnes loncoche","Loncoche").equals("manuel bulnes"),"city suffix");
  c(OfflineStreetSearch.suffix("loncoche","Loncoche").isEmpty(),"town only");
  c(OfflineStreetSearch.suffix("calle temuco","Temuco").isEmpty(),"generic prefix is not a street");
  c(OfflineStreetSearch.match("Manuél Bulnes","Calle Manuel Bulnes")==0,"accent and type");
  c(OfflineStreetSearch.match("Manuel Bul","Manuel Bulnes")==1,"predictive prefix");
  c(OfflineStreetSearch.match("Bulnes Temuco","Manuel Bulnes")==-1,"no unrelated city");
  c(OfflineStreetSearch.match("calle","Calle Manuel Bulnes")==-1,"generic");
  c(OfflineStreetSearch.match("ruta 5","Ruta 5")==0,"route number");
  c(OfflineStreetSearch.match("21 de Mayo","Avenida 21 de Mayo")==0,"date match");
  c(SearchAddressPolicy.rank("Manuel Bulnes 271 Loncoche","Manuel Bulnes","Tramo cerca de Loncoche","Manuel Bulnes","","","street")==2,"street not exact address");
  c(SearchAddressPolicy.rank("Manuel Bulnes 271 Loncoche","Manuel Bulnes","","Manuel Bulnes","Loncoche","271","address")==0,"exact beats approximation");
  double lat=-39.37,lon=-72.63;
  OfflineStreetSearch.Point p=OfflineStreetSearch.nearest(line(-72.64,-39.37,-72.62,-39.37),lat,lon);
  c(p!=null&&p.km<.0001&&Math.abs(p.lon-lon)<.000001,"project on actual road");
  p=OfflineStreetSearch.nearest(line(-72.64,-39.375,-72.64,-39.365),lat,lon);
  c(p!=null&&p.km>.8&&p.km<1&&Math.abs(p.lon+72.64)<.000001,"not bbox center");
  c(OfflineStreetSearch.nearest(new byte[10],lat,lon)==null,"invalid geometry");
  c(OfflineStreetSearch.nearest(line(0,0,1,1),lat,lon)==null,"outside Chile");
  c(OfflineStreetSearch.nearest(line(-72.63,-39.37,-72.63,-39.37),lat,lon).km<.00001,"degenerate segment");
  double[] bbox=OfflineStreetSearch.bounds(lat,lon,8);
  c(bbox[0]>lon&&bbox[1]<lon&&bbox[2]>lat&&bbox[3]<lat,"bounded spatial query");
  OfflineStreetSearch.Candidates cs=new OfflineStreetSearch.Candidates();
  for(int i=0;i<90;i++)cs.add(new OfflineStreetSearch.Candidate(i,"road",1,90-i));
  cs.add(new OfflineStreetSearch.Candidate(100,"Exact",0,8));
  cs.add(new OfflineStreetSearch.Candidate(100,"Exact",0,8));
  c(cs.hasExact()&&cs.sorted().size()==48&&cs.sorted().get(0).id==100,"bounded priority and dedup");
  System.out.println("Offline street search: "+count+" regression checks passed");
 }
}
