package cl.rush.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/** Read-only preventive monitoring, independent of OEM warning lamps. UI thread only. */
final class RushGuardian {
    interface Output {void state(JSONObject data);}
    static final String[] SERVICES={"oil","filters","tires","inspection"};
    private final SharedPreferences prefs;
    private final Output output;
    private final Runnable beep;
    private JSONObject config,scan=new JSONObject();
    private JSONArray history=new JSONArray();
    private long lastFrame=0L,voltageAt=0L,milAt=0L,odoAt=0L,tempAt=0L,rpmAt=0L;
    private double temp=Double.NaN,rpm=Double.NaN,voltage=Double.NaN,odo=Double.NaN;
    private Boolean mil=null;
    private int milCount=-1;
    private long lastVoltageEvaluated=-1L,lastMilEvaluated=-1L;
    private final GuardianRule hot=new GuardianRule(10000,20000);
    private final GuardianRule chargeLow=new GuardianRule(10000,25000);
    private final GuardianRule chargeHigh=new GuardianRule(10000,25000);
    private final GuardianRule parkedLow=new GuardianRule(10000,25000);
    private String status="";
    RushGuardian(Context context,Output output,Runnable beep){
        this.output=output;this.beep=beep;
        prefs=context.getSharedPreferences("rush_guardian_v1",Context.MODE_PRIVATE);
        config=defaults();
        try{config=validated(new JSONObject(prefs.getString("config","{}")));}catch(Exception ignored){}
        try{history=new JSONArray(prefs.getString("history","[]"));}catch(Exception ignored){}
        try{scan=new JSONObject(prefs.getString("scan","{}"));}catch(Exception ignored){}
    }
    private static JSONObject defaults(){
        JSONObject o=new JSONObject();
        try{o.put("tempWarn",105);o.put("lowVolt",12.2);o.put("highVolt",15.2);o.put("beep",false);
            o.put("mileage",JSONObject.NULL);JSONObject services=new JSONObject();
            for(String id:SERVICES)services.put(id,new JSONObject());
            o.put("services",services);
        }catch(Exception ignored){}return o;
    }
    private static double bound(JSONObject o,String k,double lo,double hi,double fallback)throws Exception{
        if(!o.has(k)||o.isNull(k))return fallback;
        double v=o.getDouble(k);if(!Double.isFinite(v)||v<lo||v>hi)throw new IllegalArgumentException(k);return v;
    }
    static JSONObject validated(JSONObject raw)throws Exception{
        JSONObject o=defaults();
        o.put("tempWarn",bound(raw,"tempWarn",95,115,105));
        o.put("lowVolt",bound(raw,"lowVolt",11.5,13.0,12.2));
        o.put("highVolt",bound(raw,"highVolt",14.8,16.0,15.2));
        o.put("beep",raw.optBoolean("beep",false));
        if(raw.has("mileage")&&!raw.isNull("mileage"))o.put("mileage",bound(raw,"mileage",0,1500000,0));
        JSONObject src=raw.optJSONObject("services"),dst=o.getJSONObject("services");
        for(String id:SERVICES){
            JSONObject in=src==null?null:src.optJSONObject(id);if(in==null)continue;
            JSONObject item=new JSONObject();
            if(!in.isNull("lastKm"))item.put("lastKm",bound(in,"lastKm",0,1500000,0));
            if(!in.isNull("intervalKm"))item.put("intervalKm",bound(in,"intervalKm",1,200000,0));
            if(!in.isNull("intervalDays"))item.put("intervalDays",(int)bound(in,"intervalDays",1,3650,0));
            String date=in.optString("lastDate","");
            if(!date.isEmpty()){
                LocalDate parsed=LocalDate.parse(date);
                if(parsed.isAfter(LocalDate.now())||parsed.isBefore(LocalDate.of(1990,1,1)))throw new IllegalArgumentException("date");
                item.put("lastDate",parsed.toString());
            }
            dst.put(id,item);
        }
        return o;
    }
    void save(String raw){
        try{
            if(raw==null||raw.length()>12000)throw new IllegalArgumentException();
            JSONObject newConfig=validated(new JSONObject(raw));
            if(!prefs.edit().putString("config",newConfig.toString()).commit())throw new java.io.IOException();
            config=newConfig;hot.reset();chargeLow.reset();chargeHigh.reset();parkedLow.reset();lastVoltageEvaluated=-1;
            status="Configuración Guardian guardada.";
        }catch(Exception e){status="No se pudo guardar. Revisa los valores e intervalos.";}
        tick();
    }
    private static double val(JSONObject o,String key,double lo,double hi){
        double v=o.optDouble(key,Double.NaN);return Double.isFinite(v)&&v>=lo&&v<=hi?v:Double.NaN;
    }
    private static long sampleTime(JSONObject o,String key,long now,long max){
        double age=o.optDouble(key,Double.NaN);
        return Double.isFinite(age)&&age>=0&&age<=max?now-(long)age:0L;
    }
    void accept(JSONObject frame){
        long now=SystemClock.elapsedRealtime();
        if(frame==null||frame.length()==0){lastFrame=0;voltageAt=milAt=odoAt=tempAt=rpmAt=0;hot.reset();chargeLow.reset();chargeHigh.reset();parkedLow.reset();tick();return;}
        lastFrame=now;
        temp=val(frame,"coolant",-40,180);rpm=val(frame,"rpm",0,10000);
        tempAt=GuardianRule.validSample(frame.optLong("coolantSampleElapsedMs",0),now,15000);
        rpmAt=GuardianRule.validSample(frame.optLong("rpmSampleElapsedMs",0),now,8000);
        voltage=val(frame,"voltage",6,20);voltageAt=sampleTime(frame,"voltageAgeMs",now,25000);
        odo=val(frame,"odometer",0,1500000);odoAt=sampleTime(frame,"odometerAgeMs",now,60000);
        milAt=sampleTime(frame,"milAgeMs",now,60000);
        mil=frame.isNull("milOn")?null:frame.optBoolean("milOn");
        milCount=frame.optInt("milCount",-1);
        boolean newHot=tempAt>0&&Double.isFinite(temp)&&hot.observe(tempAt,temp>=config.optDouble("tempWarn",105),temp<config.optDouble("tempWarn",105)-3);
        if(newHot)record("temperature","Refrigerante alto: "+fmt(temp)+" °C");
        if(tempAt<=0||!Double.isFinite(temp))hot.reset();
        if(voltageAt>0&&Math.abs(voltageAt-lastVoltageEvaluated)>1000&&Double.isFinite(voltage)&&Double.isFinite(rpm)&&rpmAt>0&&Math.abs(voltageAt-rpmAt)<=8000){
            lastVoltageEvaluated=voltageAt;
            boolean running=rpm>=450,stopped=rpm==0;
            if(!running){chargeLow.reset();chargeHigh.reset();}
            else{
                if(chargeLow.observe(voltageAt,voltage<config.optDouble("lowVolt",12.2),voltage>=config.optDouble("lowVolt",12.2)+0.3))record("chargeLow","Voltaje ELM bajo con motor en marcha: "+fmt(voltage)+" V");
                if(chargeHigh.observe(voltageAt,voltage>config.optDouble("highVolt",15.2),voltage<=config.optDouble("highVolt",15.2)-0.3))record("chargeHigh","Voltaje ELM alto con motor en marcha: "+fmt(voltage)+" V");
            }
            if(!stopped)parkedLow.reset();
            else if(parkedLow.observe(voltageAt,voltage<11.8,voltage>=12.1))record("parkedLow","Voltaje ELM bajo con motor detenido: "+fmt(voltage)+" V");
        }
        if(milAt>0&&Math.abs(milAt-lastMilEvaluated)>1000&&mil!=null){
            lastMilEvaluated=milAt;
            if(mil&&!prefs.getBoolean("mil_recorded",false)){record("mil","ECU informa testigo MIL encendido");prefs.edit().putBoolean("mil_recorded",true).commit();}
            else if(!mil&&prefs.getBoolean("mil_recorded",false))prefs.edit().putBoolean("mil_recorded",false).commit();
        }
        tick();
    }
    private static String fmt(double n){return String.format(Locale.US,"%.1f",n);}
    private void record(String kind,String text){
        try{
            JSONObject item=new JSONObject();item.put("at",System.currentTimeMillis());item.put("kind",kind);item.put("text",text);
            JSONArray next=new JSONArray();next.put(item);
            for(int i=0;i<Math.min(history.length(),29);i++)next.put(history.get(i));
            history=next;
            if(!prefs.edit().putString("history",history.toString()).commit())status="No se pudo guardar el último aviso.";
            if(config.optBoolean("beep"))beep.run();
        }catch(Exception ignored){}
    }
    void scan(JSONObject data){
        if(data==null||!"result".equals(data.optString("kind")))return;
        try{
            JSONObject result=new JSONObject();result.put("at",data.optLong("timestamp",System.currentTimeMillis()));
            for(String key:new String[]{"confirmed","pending","permanent"}){
                JSONObject part=data.optJSONObject(key);
                result.put(key,part!=null&&part.optBoolean("supported")?
                    (part.optJSONArray("codes")==null?part.optInt("count",0):part.optJSONArray("codes").length()):JSONObject.NULL);
            }
            if(prefs.edit().putString("scan",result.toString()).commit())scan=result;
        }catch(Exception ignored){}tick();
    }
    private JSONObject serviceState(String id){
        JSONObject r=new JSONObject();
        try{
            JSONObject item=config.getJSONObject("services").getJSONObject(id);
            double current=config.optDouble("mileage",Double.NaN);
            double last=item.optDouble("lastKm",Double.NaN),interval=item.optDouble("intervalKm",Double.NaN);
            boolean byKm=Double.isFinite(current)&&Double.isFinite(last)&&Double.isFinite(interval)&&current>=last;
            double remain=byKm?last+interval-current:Double.NaN;
            String lastDate=item.optString("lastDate","");
            int days=item.optInt("intervalDays",0);boolean byDate=!lastDate.isEmpty()&&days>0;
            long remainingDays=byDate?ChronoUnit.DAYS.between(LocalDate.now(),LocalDate.parse(lastDate).plusDays(days)):0;
            if(byKm)r.put("km",remain);if(byDate)r.put("days",remainingDays);
            r.put("state",(byKm&&remain<=0)||(byDate&&remainingDays<=0)?"Vencida":
                (byKm&&remain<=500)||(byDate&&remainingDays<=30)?"Próxima":byKm||byDate?"Según intervalo":"Sin datos suficientes");
        }catch(Exception ignored){}return r;
    }
    void tick(){
        long now=SystemClock.elapsedRealtime();
        boolean fresh=lastFrame>0&&now-lastFrame<=20000;
        boolean vFresh=fresh&&voltageAt>0&&now-voltageAt<=25000&&Double.isFinite(voltage);
        boolean mFresh=fresh&&milAt>0&&now-milAt<=60000&&mil!=null;
        boolean oFresh=fresh&&odoAt>0&&now-odoAt<=60000&&Double.isFinite(odo);
        boolean tFresh=fresh&&GuardianRule.validSample(tempAt,now,15000)>0&&Double.isFinite(temp);
        boolean rFresh=fresh&&GuardianRule.validSample(rpmAt,now,8000)>0&&Double.isFinite(rpm);
        if(!tFresh)hot.reset();
        if(!vFresh||!rFresh){chargeLow.reset();chargeHigh.reset();parkedLow.reset();}
        JSONObject o=new JSONObject();
        try{
            o.put("temperature",tFresh?temp:JSONObject.NULL);
            o.put("voltage",vFresh?voltage:JSONObject.NULL);
            o.put("rpm",rFresh?rpm:JSONObject.NULL);
            o.put("ecuOdometer",oFresh?odo:JSONObject.NULL);
            o.put("mil",mFresh?mil:JSONObject.NULL);o.put("milCount",mFresh&&milCount>=0?milCount:JSONObject.NULL);
            JSONArray alerts=new JSONArray();
            if(hot.active())alerts.put("Temperatura elevada: sigue las indicaciones del tablero original. Si hay aviso de sobrecalentamiento, detente en un lugar seguro.");
            if(chargeLow.active())alerts.put("Voltaje ELM bajo con motor en marcha. Revisa el sistema de carga.");
            if(chargeHigh.active())alerts.put("Voltaje ELM alto con motor en marcha. Revisa el sistema de carga.");
            if(parkedLow.active())alerts.put("Voltaje ELM bajo con motor detenido. Comprueba batería y conexiones.");
            if(mFresh&&mil)alerts.put("Testigo MIL informado por ECU. Escanea códigos con el vehículo estacionado.");
            o.put("alerts",alerts);o.put("fresh",fresh);o.put("history",history);o.put("scan",scan);o.put("config",config);o.put("status",status);
            JSONObject services=new JSONObject();for(String id:SERVICES)services.put(id,serviceState(id));o.put("services",services);
        }catch(Exception ignored){}
        output.state(o);
    }
}
