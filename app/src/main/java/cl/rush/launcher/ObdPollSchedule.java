package cl.rush.launcher;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
final class ObdPollSchedule {
 private static final String[] TASKS={"0D","0C","05","5E","10","RV","01","2F","46","A6"};
 private static final long[] PERIOD={3500,5000,8000,7000,10000,10000,30000,30000,30000,30000};
 private final Map<String,Long> done=new HashMap<>();
 private long directRetryAt=0,firstAt=-1;
 void reset(){done.clear();directRetryAt=0;firstAt=-1;}
 void completed(String pid,long now){done.put(pid,now);}
 void fuelResult(String pid,boolean valid,long now){if("5E".equals(pid))directRetryAt=valid?0:now+30000;}
 String next(long now,Set<String> supported,boolean known){
  if(firstAt<0||now<firstAt)firstAt=now;
  String best=null;double score=-1;
  for(int i=0;i<TASKS.length;i++){
   String pid=TASKS[i];
   if(!"RV".equals(pid)&&known&&!supported.contains(pid))continue;
   if("A6".equals(pid)&&!known)continue;
   if("5E".equals(pid)&&now<directRetryAt)continue;
   if("10".equals(pid)&&known&&supported.contains("5E")&&directRetryAt==0)continue;
   Long last=done.get(pid);if(last!=null&&now<last)continue;
   double due=last==null?1.0+Math.max(0,now-firstAt)/(double)PERIOD[i]:(now-last)/(double)PERIOD[i];
   if(due<1)continue;
   double value=(i<2?3.0:i==2?1.5:1.0)*due;
   if(value>score){score=value;best=pid;}
  }
  return best;
 }
 static boolean fresh(Double at,long now,long ttl){return at!=null&&Double.isFinite(at)&&at>0&&now>=at&&now-at<=ttl;}
}
