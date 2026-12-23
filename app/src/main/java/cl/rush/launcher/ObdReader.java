package cl.rush.launcher;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ELM327 Bluetooth Classic SPP. Mode 01 y servicios de diagnóstico
 * 02/03/07/09/0A de SOLO LECTURA. Nunca borra errores ni escribe ECU.
 * Serial compartido: una única hebra controla CAN, sensores y diagnóstico.
 */
public final class ObdReader {
    public interface Listener {
        void onStatus(String message);
        void onData(JSONObject snapshot);
        void onLightCan(JSONObject info);
        void onDiagnostic(JSONObject info);
    }

    private static final UUID SERIAL_PORT =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final String[] EXTRA = {"04","0B","0F","11","06","07","3C","RV"};
    private static final String[] ALL = {"0D","0C","05","04","0B","0F","11","06","07","3C","10","5E","A6","2F","46"};
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private volatile boolean diagnosticRequested=false;
    private volatile boolean diagnosticInProgress=false;
    private void diagnosisMessage(JSONObject info){
        postCurrent(()->listener.onDiagnostic(info));
    }
    private void diagnosisStatus(String kind,String message){
        JSONObject o=new JSONObject();
        try{o.put("kind",kind);o.put("message",message);
            o.put("at",System.currentTimeMillis());}catch(Exception ignored){}
        diagnosisMessage(o);
    }
    public void requestDiagnosticScan(){
        if(!running){
            diagnosisStatus("error","Conecta el ELM327 antes de escanear.");
            return;
        }
        if(diagnosticRequested||diagnosticInProgress){
            diagnosisStatus("progress","Diagnóstico en curso; evita repetir la solicitud.");
            return;
        }
        diagnosticRequested=true;
        diagnosisStatus("progress",
            "Escaneo solicitado; comprobando velocidad ECU antes de leer fallas…");
    }
    private volatile BluetoothSocket socket;
    private volatile Thread worker;
    private volatile long connectionEpoch;
    private final ThreadLocal<Long> workerEpoch=new ThreadLocal<>();
    private void postCurrent(Runnable task){
        Long token=workerEpoch.get();final long epoch=token==null?connectionEpoch:token;
        ui.post(()->{if(epoch==connectionEpoch)task.run();});
    }
    // Perfiles identificados SOLO mediante calibración de cuatro estados.
    // ELM327 comparte un único canal serial; el worker prioriza CAN y reduce
    // las lecturas de motor, para que cambios de luces no esperen 3-5 s.
    private final java.util.concurrent.ConcurrentHashMap<String,LightCanMonitor.Profile>
        lightProfiles=new java.util.concurrent.ConcurrentHashMap<>();
    private volatile int learnRequest=0;
    private volatile String learnTarget="low",foundTarget="low";
    private volatile boolean canMonitorUnavailable=false;
    private volatile long canRetryAt=0;
    private final LightCanMonitor.Capture[] learning=new LightCanMonitor.Capture[4];
    private volatile java.util.ArrayList<LightCanMonitor.Profile> foundSignals=
            new java.util.ArrayList<>();
    private void lightMessage(JSONObject info){postCurrent(() -> listener.onLightCan(info));}
    private static boolean validTarget(String type) {
        return "low".equals(type)||"high".equals(type)||"left".equals(type)||
            "right".equals(type)||"hazard".equals(type);
    }
    private void reportLight(String kind,String target,String message) {
        JSONObject info=new JSONObject();
        try {
            info.put("kind",kind);
            info.put("target",target);
            info.put("message",message);
            info.put("at",System.currentTimeMillis());
        }catch(Exception ignored){}
        lightMessage(info);
    }
    private void reportLight(String kind,String message){
        reportLight(kind,"low",message);
    }
    public void setLightProfile(LightCanMonitor.Profile value) {
        setLightProfile("low",value);
    }
    public void setLightProfile(String target,LightCanMonitor.Profile profile){
        if(!validTarget(target))return;
        if(profile==null)lightProfiles.remove(target);
        else lightProfiles.put(target,profile);
        canMonitorUnavailable=false;
        reportLight("configured",target,
            profile==null?"CAN sin perfil: "+target:
            "Perfil CAN "+target+" configurado; esperando lectura real");
    }
    public void requestLightCalibration(int step){
        requestLightCalibration("low",step);
    }
    public void requestLightCalibration(String target,int step) {
        if(!validTarget(target)||step<1||step>4||!running) {
            reportLight("error",target,"Conecta ELM327. Calibra con el vehículo detenido.");
            return;
        }
        if(step==1){
            for(int i=0;i<4;i++)learning[i]=null;
            foundSignals=new java.util.ArrayList<>();
            foundTarget=target;
        }else if(!foundTarget.equals(target)||learning[step-2]==null){
            reportLight("error",target,"Registra 4 fases del MISMO circuito en orden OFF/ON/OFF/ON.");
            return;
        }
        learnTarget=target;
        learnRequest=step;
        reportLight("progress",target,"Escuchando CAN "+target+" · fase "+step+"/4");
    }
    public boolean isLightCandidate(String id,int index,int mask,int on){
        return isLightCandidate("low",id,index,mask,on,false);
    }
    public boolean isLightCandidate(String target,String id,int index,int mask,
                                    int on,boolean pulse){
        if(!foundTarget.equals(target))return false;
        for(LightCanMonitor.Profile p:foundSignals)
            if(p.id.equalsIgnoreCase(id)&&p.index==index&&p.mask==mask&&
               p.onBit==on&&p.pulse==pulse)return true;
        return false;
    }
    public boolean hasLightingProfiles(){return !lightProfiles.isEmpty();}
    private static void restoreElmForEngine(OutputStream out,InputStream in){
        try{LightCanMonitor.exchange(out,in,"ATH0",450);}catch(Exception ignored){}
        try{LightCanMonitor.exchange(out,in,"ATS0",450);}catch(Exception ignored){}
    }
    private boolean monitorLights(OutputStream out,InputStream in,
                   Map<String,Double> values,boolean configure,boolean restore){
        int stage=learnRequest;
        String target=learnTarget;
        if(stage!=0)learnRequest=0;
        if(stage==0&&(lightProfiles.isEmpty()||canMonitorUnavailable))return false;
        if(stage!=0) {
            Double vehicleSpeed=values.get("0D");
            if(vehicleSpeed==null||vehicleSpeed>1.5){
                reportLight("error",target,
                    "Calibración cancelada: velocidad OBD no disponible o auto en movimiento.");
                return false;
            }
        }
        try {
            LightCanMonitor.Capture cap=LightCanMonitor.listen(out,in,
                stage!=0?1750:260,configure,restore);
            if(stage!=0) {
                if(cap.messages<6){
                    reportLight("error",target,
                        "Muy pocas tramas CAN. Gateway Toyota/ELM327 podría no exponer "+
                        "esta señal.");
                    return false;
                }
                learning[stage-1]=cap;
                JSONObject result=new JSONObject();
                result.put("kind","phase");result.put("target",target);
                result.put("step",stage);result.put("messages",cap.messages);
                result.put("message","Fase "+stage+"/4 registrada · "+cap.messages+" tramas");
                if(stage==4){
                    boolean pulse="left".equals(target)||"right".equals(target)||
                                  "hazard".equals(target);
                    foundSignals=LightCanMonitor.candidates(learning,pulse);
                    JSONArray candidates=new JSONArray();
                    for(LightCanMonitor.Profile p:foundSignals)candidates.put(p.json());
                    result.put("candidates",candidates);
                    result.put("message",foundSignals.isEmpty()?
                        "No se detectaron señales compatibles; esta red podría no exponer "+
                        target:"Selecciona una señal candidata y verifica la acción real.");
                }
                lightMessage(result);
                return false;
            }
            if(stage!=0){reportLight("unavailable",target,"Calibración: lectura visual suspendida.");return true;}
            JSONObject readings=new JSONObject(),valid=new JSONObject();
            for(java.util.Map.Entry<String,LightCanMonitor.Profile> e:
                    lightProfiles.entrySet()){
                Boolean active=LightCanMonitor.read(e.getValue(),cap);
                valid.put(e.getKey(),active!=null);
                if(active!=null)readings.put(e.getKey(),active);
            }
            JSONObject reading=new JSONObject();
            reading.put("kind","readings");reading.put("sampleElapsedMs",android.os.SystemClock.elapsedRealtime());
            reading.put("values",readings);reading.put("valid",valid);
            reading.put("at",System.currentTimeMillis());
            reading.put("message","CAN rápido · "+cap.messages+" tramas");
            lightMessage(reading);
            return true;
        }catch(Exception ex) {
            canMonitorUnavailable=true;canRetryAt=android.os.SystemClock.elapsedRealtime()+10000;
            reportLight("unavailable","all",
                "Escucha CAN interrumpida: "+shortMessage(ex)+
                ". Revisa si el ELM327 soporta ATMA.");
            return false;
        }
    }

    public ObdReader(Listener listener) { this.listener=listener; }
    /** Conexión Bluetooth o lectura en curso; evita múltiples RFCOMM simultáneos. */
    public boolean isActive() { return running; }
    private void status(String msg) { postCurrent(() -> listener.onStatus(msg)); }
    private void data(JSONObject snapshot) { postCurrent(() -> listener.onData(snapshot)); }

    @SuppressWarnings("MissingPermission")
    public JSONArray pairedDevices() {
        JSONArray result = new JSONArray();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) return result;
        Set<BluetoothDevice> paired = adapter.getBondedDevices();
        if (paired == null) return result;
        for (BluetoothDevice device : paired) {
            JSONObject d = new JSONObject();
            try {
                d.put("name", device.getName() == null ? "OBD Bluetooth" : device.getName());
                d.put("address", device.getAddress());
                result.put(d);
            } catch (Exception ignored) { }
        }
        return result;
    }

    @SuppressWarnings("MissingPermission")
    public synchronized void connect(String macAddress) {
        disconnect();
        if (macAddress == null || !BluetoothAdapter.checkBluetoothAddress(macAddress)) {
            status("Direccion Bluetooth no valida"); return;
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            status("Bluetooth desactivado en Android"); return;
        }
        running=true;
        final long epoch=connectionEpoch;
        worker = new Thread(() -> {
            workerEpoch.set(epoch);
            BluetoothSocket local = null;
            try {
                status("Conectando ELM327...");
                BluetoothDevice device = adapter.getRemoteDevice(macAddress);
                local = device.createRfcommSocketToServiceRecord(SERIAL_PORT);
                synchronized(ObdReader.this){
                    if(!running||Thread.currentThread()!=worker||epoch!=connectionEpoch)return;
                    socket=local;
                }
                // RFCOMM connect can block indefinitely on some TBox firmware.
                final BluetoothSocket connectingSocket=local;
                final Runnable connectTimeout=()->{synchronized(ObdReader.this){if(running&&epoch==connectionEpoch&&socket==connectingSocket)closeSocket(connectingSocket);}};
                ui.postDelayed(connectTimeout,12000L);
                try{local.connect();}finally{ui.removeCallbacks(connectTimeout);}
                InputStream in = local.getInputStream();
                OutputStream out = local.getOutputStream();
                send(out,in,"ATZ",3500);
                send(out,in,"ATE0",2000);
                send(out,in,"ATL0",2000);
                send(out,in,"ATS0",2000);
                send(out,in,"ATH0",2000);
                String protocol=send(out,in,"ATSP0",4000);
                if (protocol.contains("ERROR")) throw new IllegalStateException("ELM327 no responde");
                send(out,in,"ATAT1",1600);
                send(out,in,"ATST32",1600);
                Set<String> supported = new HashSet<>();
                boolean known = readSupport(out,in,"00",supported);
                // El bloque 0120 solo es válido si la ECU indica continuidad en 20.
                if (known && supported.contains("20")) {
                    boolean next = readSupport(out,in,"20",supported);
                    if (!next) known=false;
                }
                // Extender detección únicamente cuando la ECU anuncia el siguiente bloque.
                if(known)for(String block:new String[]{"40","60","80","A0"}){
                    if(!supported.contains(block))break;
                    if(!readSupport(out,in,block,supported)){known=false;break;}
                }
                Map<String,Double> values=new HashMap<>();
                FuelPoll fuelPoll=new FuelPoll();
                VehiclePoll vehiclePoll=new VehiclePoll();
                GuardianPoll guardianPoll=new GuardianPoll();
                canMonitorUnavailable=false;
                status(known ? "OBD-II conectado · sensores detectados" :
                        "OBD-II conectado · sondeo de sensores");
                int cycle=0;
                ObdPollSchedule schedule=new ObdPollSchedule();
                long lastEnginePoll=0;
                boolean monitorConfigured=false;
                while(running && Thread.currentThread()==worker) {
                    if(diagnosticRequested){
                        diagnosticRequested=false;
                        diagnosticInProgress=true;
                        if(monitorConfigured){
                            restoreElmForEngine(out,in);
                            monitorConfigured=false;
                        }
                        try{
                            Double kmh=readPid(out,in,"0D",1200);
                            if(kmh==null){
                                diagnosisStatus("error",
                                    "La ECU no confirma velocidad 0 km/h. "+
                                    "Activa el contacto y conecta OBD con el auto detenido.");
                            }else if(kmh>1.0){
                                diagnosisStatus("error",
                                    "Por seguridad, escanea solo estacionado (ECU: "+
                                     Math.round(kmh)+" km/h).");
                            }else {
                                diagnosisStatus("progress",
                                    "Vehículo detenido · leyendo parámetros de diagnóstico…");
                                final InputStream diagnosticIn=in;
                                final OutputStream diagnosticOut=out;
                                JSONObject report=RushObdDiagnostics.scan(
                                    (cmd,timeout)->send(diagnosticOut,diagnosticIn,cmd,timeout),
                                    message->diagnosisStatus("progress",message));
                                diagnosisMessage(report);
                            }
                        }catch(InterruptedException interruption){
                            diagnosisStatus("error","Escaneo interrumpido.");
                            Thread.currentThread().interrupt();
                        }catch(Exception ex){
                            diagnosisStatus("error",
                                "Escaneo incompleto: "+shortMessage(ex)+
                                ". Comprueba ELM327 y conexión.");
                        }finally{
                            diagnosticInProgress=false;
                            monitorConfigured=false;
                            lastEnginePoll=0;schedule.reset();
                        }
                        continue;
                    }
                    // Calibración: el vehículo debe estar DETENIDO y tener
                    // lectura fresca de velocidad desde ECU, no solo GPS.
                    if(learnRequest!=0) {
                        if(monitorConfigured){
                            restoreElmForEngine(out,in);monitorConfigured=false;
                        }
                        Double stationary=readPid(out,in,"0D",1000);
                        recordPid(values,"0D",stationary);
                        monitorLights(out,in,values,true,true);
                        continue;
                    }
                    if(canMonitorUnavailable&&android.os.SystemClock.elapsedRealtime()>=canRetryAt){canMonitorUnavailable=false;monitorConfigured=false;}
                    boolean fastLights=hasLightingProfiles()&&!canMonitorUnavailable;
                    if(fastLights){
                        // One ECU command per slot, then return to passive CAN.
                        long now=android.os.SystemClock.elapsedRealtime();
                        String task=schedule.next(now,supported,known);
                        if(task!=null&&(lastEnginePoll==0||now-lastEnginePoll>=900)){
                            if(monitorConfigured){restoreElmForEngine(out,in);monitorConfigured=false;}
                            pollFast(task,out,in,values);
                            lastEnginePoll=android.os.SystemClock.elapsedRealtime();
                            schedule.completed(task,lastEnginePoll);
                            if("5E".equals(task))schedule.fuelResult(task,values.containsKey("5E"),lastEnginePoll);
                            data(snapshot(values,supported,known));
                        }
                        monitorConfigured=monitorLights(out,in,values,
                            !monitorConfigured,false);
                        if(!monitorConfigured)restoreElmForEngine(out,in);
                        cycle++;
                        Thread.sleep(30);
                        continue;
                    }
                    if(monitorConfigured){
                        restoreElmForEngine(out,in);monitorConfigured=false;
                    }
                    // Sin perfiles CAN calibrados: conservar tablero OBD.
                    for(String pid:new String[]{"0D","0C","05"}){
                        if(!running||Thread.currentThread()!=worker)break;
                        if(known&&!supported.contains(pid)){
                            recordPid(values,pid,null);continue;
                        }
                        Double v=readPid(out,in,pid,1500);
                        recordPid(values,pid,v);
                    }
                    String extra=EXTRA[cycle%EXTRA.length];
                    if(running&&Thread.currentThread()==worker){
                        if(!"RV".equals(extra)&&(!known||supported.contains(extra))){
                            Double v=readPid(out,in,extra,1500);
                            if(v==null)values.remove(extra);else values.put(extra,v);
                        }
                        guardianPoll.poll(out,in,values,supported,known);
                        fuelPoll.poll(out,in,values,supported,known);
                        vehiclePoll.poll(out,in,values,supported,known);
                            data(snapshot(values,supported,known));
                    }
                    cycle++;
                    Thread.sleep(220);
                }
            } catch(Exception ex) {
                if(running && Thread.currentThread()==worker)
                    status("OBD no disponible: "+shortMessage(ex));
            } finally {
                closeSocket(local);
                synchronized(ObdReader.this){
                    if(socket==local)socket=null;
                    if(Thread.currentThread()==worker){running=false;worker=null;data(new JSONObject());reportLight("offline","OBD sin conexión: lecturas no disponibles.");}
                }
                workerEpoch.remove();
            }
        },"Rush-OBD-ReadOnly");
        worker.start();
    }

    public synchronized void disconnect() {
        ++connectionEpoch;
        diagnosticRequested=false;
        diagnosticInProgress=false;
        running=false;
        Thread previous=worker;
        worker=null;
        closeSocket(socket);
        socket=null;
        if(previous!=null)previous.interrupt();
        status("OBD desconectado");
        data(new JSONObject());
        reportLight("offline","OBD desconectado: sin estado real de los faros.");
    }

    private static void recordPid(Map<String,Double> values,String pid,Double value){
        if(value==null){values.remove(pid);values.remove(pid+"At");}
        else{values.put(pid,value);values.put(pid+"At",(double)android.os.SystemClock.elapsedRealtime());}
    }
    private static void pollFast(String task,OutputStream out,InputStream in,Map<String,Double> values)throws Exception{
        if("RV".equals(task)){Double v=readVoltage(send(out,in,"ATRV",900));if(v==null){values.remove("RV");values.remove("rvAt");}else{values.put("RV",v);values.put("rvAt",(double)android.os.SystemClock.elapsedRealtime());}return;}
        if("01".equals(task)){int[] a=responseBytes(send(out,in,"0101",1100),"01",4);if(a==null){values.remove("mil");values.remove("milCount");values.remove("milAt");}else{values.put("mil",(a[0]&128)!=0?1.0:0.0);values.put("milCount",(double)(a[0]&127));values.put("milAt",(double)android.os.SystemClock.elapsedRealtime());}return;}
        Double v=readPid(out,in,task,900);
        if("5E".equals(task)||"10".equals(task)){
            // Keep the last valid direct sample until it expires; never mix it with MAF.
            if(v!=null){values.remove("5E");values.remove("10");values.put(task,v);values.put("fuelAt",(double)System.currentTimeMillis());values.put("fuelElapsed",(double)android.os.SystemClock.elapsedRealtime());}
            else if(values.containsKey(task)){values.remove(task);values.remove("fuelAt");values.remove("fuelElapsed");}
            return;
        }
        recordPid(values,task,v);
        if("A6".equals(task)){if(v==null)values.remove("odoAt");else values.put("odoAt",values.get("A6At"));}
    }
    private static JSONObject snapshot(Map<String,Double> values,Set<String> supported,
                                       boolean known) {
        JSONObject obj=new JSONObject();
        String[] keys={"speed","rpm","coolant","engineLoad","map","iat",
                "throttle","stft1","ltft1","catalyst","voltage","fuelRate","maf","odometer","fuelSampleAt"};
        String[] pids={"0D","0C","05","04","0B","0F","11","06","07","3C","RV","5E","10","A6","fuelAt"};
        try{
            long now=android.os.SystemClock.elapsedRealtime();
            for(int i=0;i<keys.length;i++) {
                Double value=values.get(pids[i]);
                if(i<3&&!ObdPollSchedule.fresh(values.get(pids[i]+"At"),now,i==2?15000:8000))value=null;
                obj.put(keys[i],value==null?JSONObject.NULL:value);
            }
            obj.put("speedSampleElapsedMs",obj.isNull("speed")?JSONObject.NULL:values.get("0DAt"));
            obj.put("rpmSampleElapsedMs",obj.isNull("rpm")?JSONObject.NULL:values.get("0CAt"));
            obj.put("coolantSampleElapsedMs",obj.isNull("coolant")?JSONObject.NULL:values.get("05At"));
            obj.put("coolantAgeMs",obj.isNull("coolant")?JSONObject.NULL:now-values.get("05At"));
            obj.put("fuelLevelPct",values.containsKey("2F")?values.get("2F"):JSONObject.NULL);
            obj.put("ambientC",values.containsKey("46")?values.get("46"):JSONObject.NULL);
            obj.put("fuelLevelAgeMs",values.containsKey("2FAt")?now-values.get("2FAt"):JSONObject.NULL);
            obj.put("ambientAgeMs",values.containsKey("46At")?now-values.get("46At"):JSONObject.NULL);
            obj.put("fuelAgeMs",values.containsKey("fuelElapsed")?now-values.get("fuelElapsed"):JSONObject.NULL);
            obj.put("voltageAgeMs",values.containsKey("rvAt")?now-values.get("rvAt"):JSONObject.NULL);
            obj.put("milAgeMs",values.containsKey("milAt")?now-values.get("milAt"):JSONObject.NULL);
            obj.put("milOn",values.containsKey("mil")?values.get("mil")>0:JSONObject.NULL);
            obj.put("milCount",values.containsKey("milCount")?values.get("milCount").intValue():JSONObject.NULL);
            obj.put("odometerAgeMs",values.containsKey("odoAt")?now-values.get("odoAt"):JSONObject.NULL);
            JSONArray detected=new JSONArray();
            for(String pid: ALL) if(supported.contains(pid))detected.put(pid);
            obj.put("supported",detected);
            obj.put("supportedKnown",known);
            obj.put("updatedAt",System.currentTimeMillis());
        }catch(Exception ignored){ }
        return obj;
    }

    // Guardian shares the existing read-only serial worker. No second ELM session.
    private static final class GuardianPoll {
        long lastVoltage=-10000L,lastMil=-30000L;
        void poll(OutputStream out,InputStream in,Map<String,Double> values,
                  Set<String> supported,boolean known)throws Exception{
            long now=android.os.SystemClock.elapsedRealtime();
            if(now-lastVoltage>=10000L){
                lastVoltage=now;
                Double voltage=readVoltage(send(out,in,"ATRV",900));
                if(voltage==null){values.remove("RV");values.remove("rvAt");}
                else{values.put("RV",voltage);values.put("rvAt",(double)android.os.SystemClock.elapsedRealtime());}
            }
            if(now-lastMil>=30000L&&(!known||supported.contains("01"))){
                lastMil=now;
                int[] a=responseBytes(send(out,in,"0101",1100),"01",4);
                if(a==null){values.remove("mil");values.remove("milCount");values.remove("milAt");}
                else{values.put("mil",(a[0]&128)!=0?1.0:0.0);values.put("milCount",(double)(a[0]&127));values.put("milAt",(double)android.os.SystemClock.elapsedRealtime());}
            }
        }
    }

    // Vehicle Pro: at most one extra read per 15 s; skip known unsupported PIDs.
    private static final class VehiclePoll {
        long last=-15000L;int next=0;
        void poll(OutputStream out,InputStream in,Map<String,Double> values,Set<String> supported,boolean known)throws Exception{
            long now=android.os.SystemClock.elapsedRealtime();if(now-last<15000L)return;last=now;
            String[] pids={"2F","46"};
            for(int i=0;i<2;i++){
                String pid=pids[next++%2];if(known&&!supported.contains(pid)){values.remove(pid);values.remove(pid+"At");continue;}
                Double value=readPid(out,in,pid,850);
                if(value==null){values.remove(pid);values.remove(pid+"At");}else{values.put(pid,value);values.put(pid+"At",(double)android.os.SystemClock.elapsedRealtime());}
                break;
            }
        }
    }

    // Poll fuel on the existing serial worker. Never launch a second ELM session.
    private static final class FuelPoll {
        long lastFuel=0,lastOdo=0,failedDirectUntil=0,failedMafUntil=0;
        void poll(OutputStream out,InputStream in,Map<String,Double> values,
                  Set<String> supported,boolean known) throws Exception {
            long now=System.currentTimeMillis();
            if(now-lastFuel>=1400){
                lastFuel=now;
                Double rate=null,maf=null;
                if((!known||supported.contains("5E"))&&now>=failedDirectUntil){
                    rate=readPid(out,in,"5E",850);
                    if(rate==null)failedDirectUntil=now+30000;
                }
                if(rate==null&&(!known||supported.contains("10"))&&now>=failedMafUntil){
                    maf=readPid(out,in,"10",850);
                    if(maf==null)failedMafUntil=now+30000;
                }
                values.remove("5E");values.remove("10");values.remove("fuelAt");values.remove("fuelElapsed");
                if(rate!=null){values.put("5E",rate);values.put("fuelAt",(double)System.currentTimeMillis());}
                else if(maf!=null){values.put("10",maf);values.put("fuelAt",(double)System.currentTimeMillis());}
                if(rate!=null||maf!=null)values.put("fuelElapsed",(double)android.os.SystemClock.elapsedRealtime());
            }
            if(now-lastOdo>=30000 && (known&&supported.contains("A6"))){
                lastOdo=now;
                Double odo=readPid(out,in,"A6",850);
                if(odo==null){values.remove("A6");values.remove("odoAt");}else{values.put("A6",odo);values.put("odoAt",(double)android.os.SystemClock.elapsedRealtime());}
            }
        }
    }

    // Mode 01 support bitmap: first response "41 XX A B C D".
    private static boolean readSupport(OutputStream out,InputStream in,String block,
                                       Set<String> detected) throws Exception {
        String answer=send(out,in,"01"+block,2200);
        int[] bytes=responseBytes(answer,block,4);
        if(bytes==null)return false;
        long mask=((long)bytes[0]<<24)|((long)bytes[1]<<16)|
                ((long)bytes[2]<<8)|bytes[3];
        int base=Integer.parseInt(block,16);
        for(int bit=0;bit<32;bit++)
            if((mask & (1L << (31-bit)))!=0)
                detected.add(String.format(Locale.US,"%02X",base+bit+1));
        return true;
    }

    private static Double readPid(OutputStream out,InputStream in,String pid,long timeout)
            throws Exception {
        String response=send(out,in,"01"+pid,timeout);
        int n="A6".equals(pid)?4:("0C".equals(pid)||"3C".equals(pid)||"10".equals(pid)||"5E".equals(pid))?2:1;
        int[] a=responseBytes(response,pid,n);
        if(a==null)return null;
        switch(pid){
            case "0D": return (double)a[0];
            case "0C": return (a[0]*256.0+a[1])/4.0;
            case "05": case "0F": case "46": return (double)(a[0]-40);
            case "04": case "11": case "2F": return a[0]*100.0/255.0;
            case "0B": return (double)a[0];
            case "06": case "07": return (a[0]-128.0)*100.0/128.0;
            case "3C": return (a[0]*256.0+a[1])/10.0-40.0;
            case "10": return (a[0]*256.0+a[1])/100.0;
            case "5E": return (a[0]*256.0+a[1])/20.0;
            case "A6": return (a[0]*16777216.0+a[1]*65536.0+a[2]*256.0+a[3])/10.0;
            default: return null;
        }
    }

    // Ignora ecos, prefijos de CAN y respuestas NO DATA; nunca inventa números.
    private static int[] responseBytes(String response,String pid,int required) {
        if(response==null)return null;
        String compact=response.toUpperCase(Locale.US).replaceAll("[^0-9A-F]","");
        String header="41"+pid;
        int idx=compact.indexOf(header);
        if(idx<0 || compact.length()<idx+header.length()+required*2)return null;
        int[] bytes=new int[required];
        try{
            for(int j=0;j<required;j++) {
                int p=idx+header.length()+j*2;
                bytes[j]=Integer.parseInt(compact.substring(p,p+2),16);
            }
            return bytes;
        }catch(Exception ex){return null;}
    }

    private static Double readVoltage(String response) {
        if(response==null)return null;
        Matcher m=Pattern.compile("(\\d{1,2}(?:\\.\\d{1,2})?)\\s*V",
                Pattern.CASE_INSENSITIVE).matcher(response);
        if(!m.find())return null;
        try{
            double v=Double.parseDouble(m.group(1));
            return v>=0 && v<=30 ? v:null;
        }catch(Exception ignored){return null;}
    }
    private static String shortMessage(Exception ex) {
        String msg=ex.getMessage();
        if(msg==null||msg.trim().isEmpty())return ex.getClass().getSimpleName();
        return msg.length()>90?msg.substring(0,90):msg;
    }
    private static void closeSocket(BluetoothSocket s) {
        if(s!=null)try{s.close();}catch(Exception ignored){}
    }
    private static String send(OutputStream out,InputStream in,String command,long timeout)
            throws Exception {
        while(in.available()>0)in.read();
        out.write((command+"\r").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        long end=System.currentTimeMillis()+timeout;
        StringBuilder response=new StringBuilder();
        while(System.currentTimeMillis()<end) {
            if(Thread.currentThread().isInterrupted())
                throw new InterruptedException("Lectura interrumpida");
            int available=in.available();
            if(available>0) {
                int c=in.read();
                if(c<0)throw new IllegalStateException("OBD cerro conexion");
                if(c=='>')return response.toString().toUpperCase(Locale.US);
                if(response.length()<1024)response.append((char)c);
            } else Thread.sleep(25);
        }
        return response.toString().toUpperCase(Locale.US);
    }
}
