package cl.rush.launcher;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Allowlisted local diagnostics: no raw URLs, location, account IDs or credentials. Main thread only. */
final class RushRecovery {
    interface Output{void state(JSONObject state);}
    private static final int MAX=200;
    private static final Set<String> WEB=new HashSet<>(Arrays.asList(
        "map_no_tiles","map_partial","map_recovered","map_retry","map_render_error",
        "route_request","route_reroute","route_failed","route_rejected","route_ready","js_error","map_manual"));
    private final SharedPreferences prefs;
    private final Output output;
    private final HashMap<String,Boolean> states=new HashMap<>();
    private final HashMap<String,Long> lastEvents=new HashMap<>();
    private JSONArray log=new JSONArray();
    private long heartbeat=0,started=SystemClock.elapsedRealtime(),lastFlush=0;
    private boolean enabled,dirty=false,writeOk=true;
    private int mapReady=-1,mapTotal=-1;
    RushRecovery(Context c,Output output){
        this.output=output;prefs=c.getSharedPreferences("rush_recovery_v1",Context.MODE_PRIVATE);
        enabled=prefs.getBoolean("enabled",true);
        try{log=new JSONArray(prefs.getString("events","[]"));}catch(Exception ignored){}
        event("session_start",0);
    }
    void event(String code,int metric){
        long now=SystemClock.elapsedRealtime();
        Long last=lastEvents.get(code);
        if(last!=null&&now-last<10000L)return;
        lastEvents.put(code,now);
        try{
            JSONObject item=new JSONObject();item.put("at",System.currentTimeMillis());item.put("code",code);item.put("value",Math.max(-1,Math.min(1000000,metric)));
            JSONArray next=new JSONArray();next.put(item);
            for(int i=0;i<Math.min(log.length(),MAX-1);i++)next.put(log.get(i));
            log=next;dirty=true;if(now-lastFlush>=5000L)flush();
        }catch(Exception ignored){}
    }
    void webEvent(String code,int metric){if(WEB.contains(code))event(code,metric);}
    void beat(int ready,int total){
        heartbeat=SystemClock.elapsedRealtime();
        mapTotal=Math.max(-1,Math.min(256,total));mapReady=Math.max(-1,Math.min(mapTotal,ready));
    }
    void transition(String key,boolean good){
        Boolean previous=states.put(key,good);
        if(previous==null||previous!=good)event(key+(good?"_ok":"_unavailable"),0);
    }
    void health(boolean net,boolean nmeaEnabled,boolean nmeaRecent,boolean obdEnabled,boolean obdRecent,JSONObject device){
        transition("network",net);
        if(nmeaEnabled)transition("nmea",nmeaRecent);else states.remove("nmea");
        if(obdEnabled)transition("obd",obdRecent);else states.remove("obd");
        long now=SystemClock.elapsedRealtime();
        if(now-started>25000)transition("ui",heartbeat>0&&now-heartbeat<20000);
        if(device!=null&&device.has("lowMemory"))transition("memory",!device.optBoolean("lowMemory"));
        if(device!=null&&device.has("storageFreeMiB"))transition("storage",device.optLong("storageFreeMiB")>=256);
        flush();emit();
    }
    void pageReady(){started=SystemClock.elapsedRealtime();heartbeat=0;event("page_ready",0);}
    boolean enabled(){return enabled;}
    void setEnabled(boolean on){enabled=on;writeOk=prefs.edit().putBoolean("enabled",on).commit();event(on?"recovery_enabled":"recovery_disabled",0);emit();}
    void flush(){if(dirty){writeOk=prefs.edit().putString("events",log.toString()).commit();if(writeOk){dirty=false;lastFlush=SystemClock.elapsedRealtime();}}}
    String export(){
        JSONObject o=new JSONObject();try{o.put("schema",1);o.put("version","11.1.10");o.put("exportedAt",System.currentTimeMillis());o.put("events",log);}catch(Exception ignored){}
        return o.toString();
    }
    void clear(){log=new JSONArray();lastEvents.clear();dirty=true;flush();emit();}
    void emit(){
        JSONObject s=new JSONObject();try{
            s.put("enabled",enabled);s.put("count",log.length());s.put("writeOk",writeOk);s.put("mapReady",mapReady);s.put("mapTotal",mapTotal);
            s.put("heartbeatAge",heartbeat>0?(SystemClock.elapsedRealtime()-heartbeat)/1000:JSONObject.NULL);
            JSONArray recent=new JSONArray();for(int i=0;i<Math.min(log.length(),15);i++)recent.put(log.opt(i));s.put("recent",recent);
        }catch(Exception ignored){}output.state(s);
    }
}
