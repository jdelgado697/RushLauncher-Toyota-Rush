package cl.rush.launcher;
import java.util.*;
public class OfflinePlaceRankTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] a){
  check("vina del mar".equals(OfflinePlaceRank.normalize("Viña  del-Mar")));
  check(OfflinePlaceRank.match("vina del mar","vina del mar")==0);
  check(OfflinePlaceRank.match("san ped","san pedro de atacama")==1);
  check(OfflinePlaceRank.match("pedro san","san pedro")==2);
  check(OfflinePlaceRank.match("avenida 123","santiago")==-1);
  check(!OfflinePlaceRank.chile(0,0));check(OfflinePlaceRank.chile(-27.1,-109.3));
  OfflinePlaceRank.Top t=new OfflinePlaceRank.Top(5);
  for(int i=0;i<1000;i++)t.offer(new OfflinePlaceRank.Hit("p"+i,-33.0,-70.0,1,2,1000-i));
  t.offer(new OfflinePlaceRank.Hit("exact",-39,-73,3,0,1000));check(t.sorted().size()==5);check("exact".equals(t.sorted().get(0).name));
  check(OfflinePlaceRank.km(-33,-70,-33,-70)==0);
  System.out.println("Offline Pro: accent matching, bounded ranking and Chile coordinates passed");
 }
}
