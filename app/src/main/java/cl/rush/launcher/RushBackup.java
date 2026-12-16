package cl.rush.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Iterator;

/** Schema v1: explicit allowlists, no credentials or executable content. */
final class RushBackup {
    static final int MAX_BYTES=512*1024;
    static final String VEHICLE="Toyota Rush 2021";
    private static final String[] WEB_BOOL={"rush_weather","rush_weather_4154","rush_drive_ui","rush_traffic_enabled_420","rush_home_voice","rush_save_osm_route","rush_nav_avoid_tolls","rush_nav_avoid_motorways","rush_nav_avoid_unpaved","rush_map_3d_4203","rush_os_lite","rush_os_prev3d","rush_voice_read"};
    private final Context context;
    private final SharedPreferences journal;
    RushBackup(Context c){context=c;journal=prefs("rush_backup_journal_v1");}
    private SharedPreferences prefs(String key){return context.getSharedPreferences(key,Context.MODE_PRIVATE);}
    static String str(JSONObject o,String k,int max)throws Exception{
        Object v=o.get(k);if(!(v instanceof String)||((String)v).length()>max)throw new IllegalArgumentException(k);return (String)v;
    }
    static boolean bool(JSONObject o,String k)throws Exception{
        Object v=o.get(k);if(!(v instanceof Boolean))throw new IllegalArgumentException(k);return (Boolean)v;
    }
    static double number(JSONObject o,String k,double lo,double hi)throws Exception{
        Object v=o.get(k);if(!(v instanceof Number))throw new IllegalArgumentException(k);
        double d=((Number)v).doubleValue();if(!Double.isFinite(d)||d<lo||d>hi)throw new IllegalArgumentException(k);return d;
    }
    static int integer(JSONObject o,String k,int lo,int hi)throws Exception{
        double d=number(o,k,lo,hi);if(d!=Math.rint(d))throw new IllegalArgumentException(k);return (int)d;
    }
    private static void choice(JSONObject source,JSONObject dest,String k,String... allowed)throws Exception{
        if(!source.has(k))return;
        String v=str(source,k,40);
        for(String a:allowed)if(a.equals(v)){dest.put(k,v);return;}
        throw new IllegalArgumentException(k);
    }
    static JSONObject web(JSONObject source)throws Exception{
        JSONObject dst=new JSONObject();
        for(String k:WEB_BOOL)choice(source,dst,k,"yes","no");
        choice(source,dst,"rush_theme","auto","dark","light","amoled");
        choice(source,dst,"rush_performance_v1","auto","fluid","economy");
        for(String k:new String[]{"rush_smart_dock_a","rush_smart_dock_b"})choice(source,dst,k,"map","route","obdDashboard","spotify","autokit");
        choice(source,dst,"rush_smart_widget","auto","trip","vehicle","navigation","music");
        choice(source,dst,"rush_traffic_quote_v1","yes","no");
        choice(source,dst,"rush_nav_voice_mode","human","waze","piper","android");
        choice(source,dst,"rush_nav_voice_volume","50","75","100");
        choice(source,dst,"rush_nav_voice_frequency","normal","short");
        choice(source,dst,"rush_nav_voice_duck","yes","no");
        choice(source,dst,"rush_nav_map_theme","auto","day","night");
        choice(source,dst,"rush_safety_speed","yes","no");
        choice(source,dst,"rush_safety_tolerance","0","5","10");
        choice(source,dst,"rush_safety_curve","yes","no");
        choice(source,dst,"rush_safety_rest","0","60","90","120");
        choice(source,dst,"rush_map_style","classic","drive");
        choice(source,dst,"rush_map_provider_420","tomtom","osm");
        choice(source,dst,"rush_ui_style_v1","premium","sport","modern","cockpit","ultra","carbon","hybrid","viking","cockpit2");
        choice(source,dst,"rush_ui_accent_v1","default","blue","teal","amber","red","white");
        if(source.has("rush_user_name"))dst.put("rush_user_name",str(source,"rush_user_name",32));
        if(source.has("rush_vehicle_tank_l")){
            String raw=str(source,"rush_vehicle_tank_l",6);double tank=Double.parseDouble(raw);
            if(!raw.matches("[0-9]{1,3}(?:\\.[0-9])?")||!Double.isFinite(tank)||tank<20||tank>100)throw new IllegalArgumentException("tank");
            dst.put("rush_vehicle_tank_l",raw);
        }
        if(source.has("rush_vehicle_tire_history_v2")){
            String raw=str(source,"rush_vehicle_tire_history_v2",4096);
            dst.put("rush_vehicle_tire_history_v2",tireHistory(new JSONObject(raw)).toString());
        }
        return dst;
    }
    static JSONObject tireHistory(JSONObject source)throws Exception{
        int days=integer(source,"days",7,90);
        JSONArray records=source.getJSONArray("records");
        if(records.length()>24)throw new IllegalArgumentException("tire history");
        java.util.TreeMap<Long,JSONObject> rows=new java.util.TreeMap<>(java.util.Collections.reverseOrder());
        for(int i=0;i<records.length();i++){
            JSONObject row=records.getJSONObject(i),psi=row.getJSONObject("psi"),clean=new JSONObject();
            double stamp=number(row,"at",946684800000d,4102444800000d);
            if(stamp!=Math.rint(stamp)||rows.containsKey((long)stamp))throw new IllegalArgumentException("tire date");
            for(String k:new String[]{"FL","FR","RL","RR"})clean.put(k,number(psi,k,5,100));
            rows.put((long)stamp,new JSONObject().put("at",(long)stamp).put("psi",clean));
        }
        JSONArray out=new JSONArray();for(JSONObject row:rows.values())out.put(row);
        return new JSONObject().put("days",days).put("records",out);
    }
    static JSONObject places(JSONObject source)throws Exception{
        JSONObject dst=new JSONObject();
        for(String k:new String[]{"home","work"})if(source.has(k)){
            JSONObject p=source.getJSONObject(k);
            dst.put(k,new JSONObject().put("lat",number(p,"lat",-90,90)).put("lon",number(p,"lon",-180,180)).put("name","home".equals(k)?"Casa":"Trabajo"));
        }
        return dst;
    }
    static JSONObject ledger(JSONObject source)throws Exception{
        JSONObject dst=new JSONObject().put("price",number(source,"price",0,10000)).put("active",JSONObject.NULL);
        JSONArray trips=source.getJSONArray("trips"),clean=new JSONArray();
        if(trips.length()>365)throw new IllegalArgumentException("trips");
        for(int i=0;i<trips.length();i++){
            JSONObject row=trips.getJSONObject(i),out=new JSONObject();
            double start=number(row,"start",946684800000d,4102444800000d);
            double end=number(row,"end",start,4102444800000d);
            out.put("start",(long)start).put("end",(long)end);
            for(String k:new String[]{"km","fuelKm","liters"})out.put(k,number(row,k,0,100000));
            for(String k:new String[]{"observedSeconds","movingSeconds","fuelSeconds"})out.put(k,number(row,k,0,31536000));
            out.put("maxSpeed",number(row,"maxSpeed",0,250)).put("price",number(row,"price",0,10000));
            out.put("estimated",bool(row,"estimated")).put("direct",bool(row,"direct"));
            String reason=str(row,"reason",100);
            out.put("reason",reason);
            clean.put(out);
        }
        return dst.put("trips",clean);
    }
    static JSONObject can(JSONObject source)throws Exception{
        JSONObject dst=new JSONObject();
        for(String k:new String[]{"low","high","left","right","hazard"}){
            if(!source.has(k))throw new IllegalArgumentException("CAN");
            if(source.isNull(k)){dst.put(k,JSONObject.NULL);continue;}
            JSONObject p=source.getJSONObject(k);String id=str(p,"id",8);
            if(!id.matches("(?i)(?:[0-9a-f]{3}|[0-9a-f]{8})"))throw new IllegalArgumentException("CAN ID");
            int mask=integer(p,"mask",1,128);
            if(Integer.bitCount(mask)!=1)throw new IllegalArgumentException("CAN mask");
            dst.put(k,new JSONObject().put("id",id).put("byte",integer(p,"byte",0,7)).put("mask",mask).put("onBit",integer(p,"onBit",0,1)).put("pulse",bool(p,"pulse")));
        }
        return dst;
    }
    JSONObject snapshot(JSONObject ui,JSONObject can,JSONObject trips,boolean includePlaces)throws Exception{
        SharedPreferences gps=prefs("rush_gps_iphone_direct"),obd=prefs("rush_obd_autoconnect"),start=prefs("rush_startup_v1");
        JSONObject root=new JSONObject().put("schema",1).put("vehicle",VEHICLE).put("createdAt",System.currentTimeMillis()).put("version","7.8.0");
        root.put("web",web(ui)).put("can",can).put("trips",ledger(trips));
        root.put("gps",new JSONObject().put("host",gps.getString("host","192.168.0.100")).put("port",gps.getInt("port",10110)).put("enabled",gps.getBoolean("enabled",false)));
        root.put("obd",new JSONObject().put("mac",obd.getString("paired_elm327","")).put("enabled",obd.getBoolean("enabled",true)));
        root.put("startup",new JSONObject().put("music",start.getBoolean("music",true)).put("projection",start.getBoolean("projection",false)).put("wake",start.getBoolean("wake",false)));
        root.put("guardian",RushGuardian.validated(new JSONObject(prefs("rush_guardian_v1").getString("config","{}"))));
        root.put("offlineMode",prefs("rush_offline_routing_v1").getInt("mode",0)).put("recovery",prefs("rush_recovery_v1").getBoolean("enabled",true));
        if(includePlaces){
            JSONObject p=new JSONObject();
            for(String key:new String[]{"home","work"}){String raw=prefs("rush_voice_places").getString(key,"");if(!raw.isEmpty())p.put(key,new JSONObject(raw));}
            root.put("places",places(p));
        }
        return validate(root);
    }
    static JSONObject validate(JSONObject src)throws Exception{
        if(integer(src,"schema",1,1)!=1||!VEHICLE.equals(str(src,"vehicle",40)))throw new IllegalArgumentException("schema");
        JSONObject out=new JSONObject().put("schema",1).put("vehicle",VEHICLE).put("version",str(src,"version",40)).put("createdAt",(long)number(src,"createdAt",946684800000d,4102444800000d));
        out.put("web",web(src.getJSONObject("web"))).put("can",can(src.getJSONObject("can"))).put("trips",ledger(src.getJSONObject("trips")));
        JSONObject gps=src.getJSONObject("gps"),obd=src.getJSONObject("obd"),start=src.getJSONObject("startup");
        String host=str(gps,"host",253),mac=str(obd,"mac",17);
        if(!host.matches("[A-Za-z0-9][A-Za-z0-9.:-]{0,252}")||!mac.isEmpty()&&!mac.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}"))throw new IllegalArgumentException("connection");
        out.put("gps",new JSONObject().put("host",host).put("port",integer(gps,"port",1,65535)).put("enabled",bool(gps,"enabled")));
        out.put("obd",new JSONObject().put("mac",mac).put("enabled",bool(obd,"enabled")));
        out.put("startup",new JSONObject().put("music",bool(start,"music")).put("projection",bool(start,"projection")).put("wake",bool(start,"wake")));
        out.put("guardian",RushGuardian.validated(src.getJSONObject("guardian"))).put("offlineMode",integer(src,"offlineMode",0,2)).put("recovery",bool(src,"recovery"));
        if(src.has("places"))out.put("places",places(src.getJSONObject("places")));
        return out;
    }
    boolean stage(JSONObject root){return journal.edit().putString("pending",root.toString()).putBoolean("nativeDone",false).commit();}
    JSONObject pending()throws Exception{String s=journal.getString("pending","");return s.isEmpty()?null:validate(new JSONObject(s));}
    boolean nativeDone(){return journal.getBoolean("nativeDone",false);}
    boolean markNativeDone(){return journal.edit().putBoolean("nativeDone",true).commit();}
    String pendingWeb(){try{JSONObject p=pending();return p!=null&&nativeDone()?p.getJSONObject("web").toString():"";}catch(Exception e){return "";}}
    boolean acknowledge(){return nativeDone()&&journal.edit().remove("pending").remove("nativeDone").commit();}
    private static void committed(boolean ok)throws Exception{if(!ok)throw new java.io.IOException("No se pudo guardar");}
    void applyNative(JSONObject p)throws Exception{
        JSONObject gps=p.getJSONObject("gps"),obd=p.getJSONObject("obd"),start=p.getJSONObject("startup");
        committed(prefs("rush_gps_iphone_direct").edit().putString("host",gps.getString("host")).putInt("port",gps.getInt("port")).putBoolean("enabled",gps.getBoolean("enabled")).commit());
        committed(prefs("rush_obd_autoconnect").edit().putString("paired_elm327",obd.getString("mac")).putBoolean("enabled",obd.getBoolean("enabled")).commit());
        committed(prefs("rush_startup_v1").edit().putBoolean("music",start.getBoolean("music")).putBoolean("projection",start.getBoolean("projection")).putBoolean("wake",start.getBoolean("wake")).putBoolean("core421_migrated",true).commit());
        committed(prefs("rush_guardian_v1").edit().putString("config",p.getJSONObject("guardian").toString()).commit());
        committed(prefs("rush_trip_history_v1").edit().putString("ledger",p.getJSONObject("trips").toString()).commit());
        committed(prefs("rush_offline_routing_v1").edit().putInt("mode",p.getInt("offlineMode")).commit());
        committed(prefs("rush_recovery_v1").edit().putBoolean("enabled",p.getBoolean("recovery")).commit());
        if(p.has("places")){
            JSONObject places=p.getJSONObject("places");SharedPreferences.Editor e=prefs("rush_voice_places").edit();
            for(String k:new String[]{"home","work"})if(places.has(k))e.putString(k,places.getJSONObject(k).toString());else e.remove(k);
            committed(e.commit());
        }
    }
}
