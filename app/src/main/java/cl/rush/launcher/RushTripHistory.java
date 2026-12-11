package cl.rush.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;

/** Local aggregate history; no location coordinates or uploads. Main thread only. */
final class RushTripHistory {
    interface Output {void state(JSONObject data);}
    private static final long STOP_MS=180000L,GAP_MS=90000L;
    private static final int MAX_TRIPS=365;
    private final SharedPreferences prefs;
    private final Output output;
    private final TripAccumulator distance=new TripAccumulator(),fuel=new TripAccumulator(),fuelDistance=new TripAccumulator();
    private JSONArray trips=new JSONArray();
    private JSONObject current=null;
    private double price=0,speed=Double.NaN;
    private long lastSpeedAt=0,lastGpsAt=0,lastMovingAt=0,lastPersist=0,lastFuelAt=0,firstMotion=0,priorSpeedAt=0;
    private String lastFuelKind="",status="";
    private boolean dirty=false;
    RushTripHistory(Context c,Output output){
        this.output=output;prefs=c.getSharedPreferences("rush_trip_history_v1",Context.MODE_PRIVATE);
        try{
            JSONObject saved=new JSONObject(prefs.getString("ledger","{}"));
            price=saved.optDouble("price",0);
            if(!Double.isFinite(price)||price<0||price>10000)price=0;
            JSONArray list=saved.optJSONArray("trips");if(list!=null)trips=list;
            current=saved.optJSONObject("active");
            if(current!=null)archive("Interrumpido / recuperado");
        }catch(Exception e){current=null;status="No se pudo recuperar el historial previo.";}
    }
    private static boolean valid(Double n){return n!=null&&Double.isFinite(n)&&n>=0&&n<=250;}
    private static double num(JSONObject o,String k){return o.optDouble(k,0);}
    private static void put(JSONObject o,String k,Object v){try{o.put(k,v);}catch(Exception ignored){}}
    private static void add(JSONObject o,String k,double v){if(v>0&&Double.isFinite(v))put(o,k,num(o,k)+v);}
    private void start(long at){
        current=new JSONObject();long wall=System.currentTimeMillis();
        put(current,"start",wall);put(current,"end",wall);
        for(String k:new String[]{"km","liters","fuelKm","observedSeconds","movingSeconds","fuelSeconds","maxSpeed"})put(current,k,0);
        put(current,"price",price);put(current,"estimated",false);put(current,"direct",false);
        lastMovingAt=at;priorSpeedAt=0;lastFuelAt=0;lastFuelKind="";distance.reset();fuel.reset();fuelDistance.reset();
        dirty=true;checkpoint();
    }
    void speed(Double v,String src,long at){
        long now=SystemClock.elapsedRealtime();
        if(!valid(v)||at<=0||at>now+1000||now-at>15000)return;
        if("ECU".equals(src)&&lastGpsAt>0&&now-lastGpsAt<=5000L)return;
        if(!"ECU".equals(src))lastGpsAt=at;
        if(at<=lastSpeedAt)return;
        if(current!=null&&lastSpeedAt>0&&at-lastSpeedAt>=GAP_MS)archive("Sin señal / fin de sesión");
        if(current!=null&&lastMovingAt>0&&at-lastMovingAt>=STOP_MS&&v>3)archive("Fin por inactividad");
        double previous=speed;long oldAt=lastSpeedAt;
        speed=v;lastSpeedAt=at;
        if(current==null){
            if(v>3){if(firstMotion>0&&at-firstMotion<=15000L)start(at);else firstMotion=at;}
            else firstMotion=0;
        }
        if(current==null)return;
        if(v>3)lastMovingAt=at;
        long maxGap="ECU".equals(src)?20000L:6000L;
        add(current,"km",distance.add(at,v,src,maxGap));
        if(priorSpeedAt>0&&oldAt>0&&at-oldAt<=maxGap){
            double dt=(at-oldAt)/1000.0;add(current,"observedSeconds",dt);
            if(previous>3&&v>3)add(current,"movingSeconds",dt);
        }
        priorSpeedAt=at;put(current,"maxSpeed",Math.max(num(current,"maxSpeed"),v));put(current,"end",System.currentTimeMillis());dirty=true;
        if(v<=3&&lastMovingAt>0&&at-lastMovingAt>=STOP_MS)archive("Fin por inactividad");
        maybeCheckpoint(now);
    }
    void obd(JSONObject frame){
        if(frame==null||frame.length()==0){fuel.reset();fuelDistance.reset();lastFuelAt=0;return;}
        long now=SystemClock.elapsedRealtime();double ecu=frame.optDouble("speed",Double.NaN);
        speed(valid(ecu)?ecu:null,"ECU",frame.optLong("speedSampleElapsedMs",0));
        if(current==null)return;
        double age=frame.optDouble("fuelAgeMs",Double.NaN);
        if(!Double.isFinite(age)||age<0||age>15000){fuel.reset();fuelDistance.reset();lastFuelAt=0;return;}
        long at=now-(long)age;
        if(at<=lastFuelAt||lastFuelAt>0&&at-lastFuelAt<1000)return;
        double rate=frame.optDouble("fuelRate",Double.NaN);String kind="ECU";
        if(!Double.isFinite(rate)||rate<0||rate>150){
            double maf=frame.optDouble("maf",Double.NaN),rpm=frame.optDouble("rpm",Double.NaN);
            rate=Double.isFinite(maf)&&maf>=0&&maf<=200&&rpm>0?maf*3600.0/(14.7*745.0):Double.NaN;kind="MAF";
        }
        Double sv=valid(ecu)?Double.valueOf(ecu):valid(speed)&&now-lastSpeedAt<=6000?Double.valueOf(speed):null;
        if(!Double.isFinite(rate)||sv==null){fuel.reset();fuelDistance.reset();lastFuelAt=0;return;}
        double liters=fuel.add(at,rate,kind,20000L),km=fuelDistance.add(at,sv,kind,20000L);
        if(lastFuelAt>0&&at-lastFuelAt<=20000L&&kind.equals(lastFuelKind))add(current,"fuelSeconds",(at-lastFuelAt)/1000.0);
        add(current,"liters",liters);add(current,"fuelKm",km);
        if(liters>0)put(current,"MAF".equals(kind)?"estimated":"direct",true);
        lastFuelAt=at;lastFuelKind=kind;dirty=true;maybeCheckpoint(now);
    }
    private void archive(String reason){
        if(current==null)return;
        if(num(current,"km")>=0.05||num(current,"observedSeconds")>=30){
            put(current,"reason",reason);JSONArray next=new JSONArray();next.put(current);
            for(int i=0;i<Math.min(trips.length(),MAX_TRIPS-1);i++)next.put(trips.opt(i));
            trips=next;status="Viaje guardado: "+reason;
        }
        current=null;firstMotion=0;priorSpeedAt=0;lastFuelAt=0;lastFuelKind="";
        distance.reset();fuel.reset();fuelDistance.reset();dirty=true;checkpoint();
    }
    void finishManual(){
        long now=SystemClock.elapsedRealtime();
        if(!valid(speed)||now-lastSpeedAt>15000||speed>1){status="Finaliza solo con velocidad reciente de 0–1 km/h.";emit();return;}
        if(current==null){status="No hay viaje activo.";emit();return;}
        archive("Cierre manual");emit();
    }
    void setPrice(double value){
        if(!Double.isFinite(value)||value<0||value>10000){status="Precio inválido (0 a 10.000 CLP/L).";emit();return;}
        price=value;dirty=true;status="Precio para próximos viajes.";checkpoint();emit();
    }
    JSONObject backupLedger(){
        JSONObject o=new JSONObject();put(o,"price",price);put(o,"trips",trips);put(o,"active",JSONObject.NULL);return o;
    }
    void checkpoint(){
        if(!dirty)return;
        JSONObject state=new JSONObject();put(state,"price",price);put(state,"trips",trips);put(state,"active",current==null?JSONObject.NULL:current);
        if(prefs.edit().putString("ledger",state.toString()).commit()){lastPersist=SystemClock.elapsedRealtime();dirty=false;}
        else status="Error de almacenamiento: historial no confirmado.";
    }
    private void maybeCheckpoint(long now){if(dirty&&now-lastPersist>=15000L)checkpoint();}
    void tick(){
        long now=SystemClock.elapsedRealtime();
        if(current!=null&&lastSpeedAt>0&&now-lastSpeedAt>=GAP_MS)archive("Sin señal / fin de sesión");
        maybeCheckpoint(now);emit();
    }
    private JSONObject summary(LocalDate from){
        double km=0,l=0,fkm=0,seconds=0,cost=0,priced=0,coverage=0;int count=0;boolean estimated=false;
        for(int i=0;i<trips.length();i++){
            JSONObject t=trips.optJSONObject(i);if(t==null||t.optLong("start",0)<=0)continue;
            LocalDate date=Instant.ofEpochMilli(t.optLong("start")).atZone(ZoneId.systemDefault()).toLocalDate();
            if(date.isBefore(from)||date.isAfter(LocalDate.now()))continue;
            count++;km+=num(t,"km");l+=num(t,"liters");fkm+=num(t,"fuelKm");seconds+=num(t,"observedSeconds");coverage+=num(t,"fuelSeconds");
            if(num(t,"price")>0){cost+=num(t,"price")*num(t,"liters");priced+=num(t,"liters");}estimated|=t.optBoolean("estimated");
        }
        JSONObject o=new JSONObject();put(o,"count",count);put(o,"km",km);put(o,"liters",l);put(o,"fuelKm",fkm);
        put(o,"observedSeconds",seconds);put(o,"fuelSeconds",coverage);put(o,"cost",cost);put(o,"pricedLiters",priced);put(o,"estimated",estimated);return o;
    }
    private void emit(){
        JSONObject o=new JSONObject();put(o,"active",current==null?JSONObject.NULL:current);put(o,"price",price);put(o,"status",status);put(o,"count",trips.length());
        JSONArray recent=new JSONArray();for(int i=0;i<Math.min(trips.length(),30);i++)recent.put(trips.opt(i));put(o,"recent",recent);
        LocalDate today=LocalDate.now();put(o,"week",summary(today.minusDays(6)));put(o,"month",summary(today.withDayOfMonth(1)));output.state(o);
    }
    private static String decimal(double v){return String.format(Locale.US,"%.3f",v).replace('.',',');}
    private static String date(long at){return Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime().toString();}
    String csv(){
        if(trips.length()==0)return null;
        StringBuilder b=new StringBuilder("\uFEFFInicio;Fin;Km registrados;Litros registrados;Km con combustible;Segundos observados;Segundos movimiento;Segundos combustible;Km/h max observados;CLP/L;Costo parcial CLP;Origen combustible;Motivo cierre\r\n");
        for(int i=trips.length()-1;i>=0;i--){
            JSONObject t=trips.optJSONObject(i);if(t==null)continue;
            b.append(date(t.optLong("start"))).append(';').append(date(t.optLong("end"))).append(';');
            for(String k:new String[]{"km","liters","fuelKm","observedSeconds","movingSeconds","fuelSeconds","maxSpeed"})b.append(decimal(num(t,k))).append(';');
            double p=num(t,"price");b.append(p>0?decimal(p):"").append(';');b.append(p>0&&num(t,"fuelSeconds")>0?decimal(p*num(t,"liters")):"").append(';');
            b.append(t.optBoolean("estimated")?"Incluye MAF estimado":t.optBoolean("direct")?"PID 5E":"Sin consumo").append(';').append(t.optString("reason","")).append("\r\n");
        }
        return b.toString();
    }
}
