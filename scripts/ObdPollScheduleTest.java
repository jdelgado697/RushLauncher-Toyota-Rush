package cl.rush.launcher;
import java.util.*;
public class ObdPollScheduleTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
  ObdPollSchedule s=new ObdPollSchedule();Set<String> p=new HashSet<>(Arrays.asList("0D","0C","05","5E","10","01","2F"));
  check("0D".equals(s.next(1000,p,true)));s.completed("0D",1000);check("0C".equals(s.next(1000,p,true)));s.completed("0C",1000);check("05".equals(s.next(1000,p,true)));
  for(String k:new String[]{"05","5E","RV","01","2F"})s.completed(k,1000);
  check(s.next(2000,p,true)==null);check("0D".equals(s.next(4600,p,true)));
  check(!ObdPollSchedule.fresh(1000.0,999,8000));check(ObdPollSchedule.fresh(1000.0,9000,8000));check(!ObdPollSchedule.fresh(1000.0,9001,8000));check(!ObdPollSchedule.fresh(null,9000,8000));
  s.reset();check("RV".equals(s.next(1000,Collections.emptySet(),true)));
  System.out.println("Vehicle Pro: priority, supported PIDs, deadlines and sample freshness passed");
 }
}
