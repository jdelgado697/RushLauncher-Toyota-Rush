package cl.rush.launcher;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Single serial ECU task per CAN interruption; monotonic, no Android dependencies. */
final class ObdPollSchedule {
    private static final String[] TASKS={"0D","0C","05","5E","10","RV","01","2F","46","A6"};
    private static final long[] PERIOD={3500,5000,8000,7000,10000,10000,30000,30000,30000,30000};
    private final Map<String,Long> done=new HashMap<>();
    void reset(){done.clear();}
    void completed(String pid,long now){done.put(pid,now);}
    String next(long now,Set<String> supported,boolean known){
        String best=null;double score=-1;
        for(int i=0;i<TASKS.length;i++){
            String pid=TASKS[i];
            if(!"RV".equals(pid)&&known&&!supported.contains(pid))continue;
            if("A6".equals(pid)&&!known)continue;
            // If direct fuel is advertised, avoid alternating it with MAF.
            if("10".equals(pid)&&known&&supported.contains("5E"))continue;
            Long last=done.get(pid);
            if(last==null)return pid;
            if(now<last)continue;
            double due=(now-last)/(double)PERIOD[i];
            if(due>=1&&due>score){score=due;best=pid;}
        }
        return best;
    }
    static boolean fresh(Double at,long now,long ttl){return at!=null&&Double.isFinite(at)&&at>0&&now>=at&&now-at<=ttl;}
}
