package cl.rush.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Base64;
import btools.routingapp.IBRouterService;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPInputStream;

/** Local Android IPC to the installed BRouter engine. No HTTP route requests here. */
final class RushOfflineRouter {
    static final String PACKAGE="btools.routingapp";
    private final Context context;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy=new AtomicBoolean();
    private volatile String status="Sin cálculo local";
    RushOfflineRouter(Context c){context=c.getApplicationContext();}
    boolean installed(){
        try{return context.getPackageManager().getApplicationInfo(PACKAGE,0).enabled;}
        catch(Exception e){return false;}
    }
    String status(){return status;}
    void close(){worker.shutdownNow();}
    JSONObject route(double aLat,double aLon,double bLat,double bLon,int heading,boolean tolls,boolean motorways,boolean unpaved) throws Exception{
        if(!installed())throw new IllegalStateException("BRouter no instalado");
        if(!busy.compareAndSet(false,true))throw new IllegalStateException("Motor local ocupado");
        status="Calculando ruta local…";
        Future<JSONObject> task;
        try{task=worker.submit(()->{
            try{return calculate(aLat,aLon,bLat,bLon,heading,tolls,motorways,unpaved);}
            finally{busy.set(false);}
        });}catch(Exception e){busy.set(false);throw e;}
        try{JSONObject result=task.get(55,TimeUnit.SECONDS);status="Último cálculo local correcto; cobertura de otros trayectos no comprobada";return result;}
        catch(TimeoutException e){status="Tiempo de cálculo local agotado";task.cancel(true);throw new IllegalStateException("Tiempo de cálculo local agotado");}
        catch(InterruptedException e){task.cancel(true);Thread.currentThread().interrupt();throw e;}
        catch(ExecutionException e){status="Cálculo local fallido: revisa segmentos y perfil";Throwable cause=e.getCause();if(cause instanceof Exception)throw (Exception)cause;throw new IllegalStateException("Motor local sin respuesta");}
    }
    private JSONObject calculate(double aLat,double aLon,double bLat,double bLon,int heading,boolean tolls,boolean motorways,boolean unpaved) throws Exception{
        CountDownLatch ready=new CountDownLatch(1);
        AtomicReference<IBRouterService> service=new AtomicReference<>();
        ServiceConnection conn=new ServiceConnection(){
            public void onServiceConnected(ComponentName name,IBinder binder){service.set(IBRouterService.Stub.asInterface(binder));ready.countDown();}
            public void onServiceDisconnected(ComponentName name){service.set(null);ready.countDown();}
            public void onNullBinding(ComponentName name){ready.countDown();}
            public void onBindingDied(ComponentName name){service.set(null);ready.countDown();}
        };
        Intent intent=new Intent().setClassName(PACKAGE,PACKAGE+".BRouterService");
        boolean bound=context.bindService(intent,conn,Context.BIND_AUTO_CREATE);
        if(!bound)throw new IllegalStateException("Servicio BRouter no disponible");
        try{
            if(!ready.await(6,TimeUnit.SECONDS)||service.get()==null)throw new IllegalStateException("No se pudo conectar con BRouter");
            Bundle args=new Bundle();
            args.putString("lonlats",aLon+","+aLat+"|"+bLon+","+bLat);
            args.putString("profile","car-vario");
            args.putString("trackFormat","json");args.putString("timode","3");
            args.putString("maxRunningTime","40");args.putString("acceptCompressedResult","true");
            args.putString("extraParams","avoid_toll="+(tolls?"1":"0")+"&avoid_motorways="+(motorways?"1":"0")+"&avoid_unpaved="+(unpaved?"1":"0")+"&add_beeline=0&use_offroad=0");
            if(heading>=0&&heading<360)args.putString("heading",Integer.toString(heading));
            IBRouterService current=service.get();if(current==null)throw new IllegalStateException("Servicio BRouter desconectado");
            String raw=current.getTrackFromParams(args);
            return normalize(unpack(raw),aLat,aLon,bLat,bLon);
        }finally{try{context.unbindService(conn);}catch(Exception ignored){}}
    }
    private static String unpack(String raw) throws Exception{
        if(raw==null||raw.length()>8000000)throw new IllegalArgumentException("Respuesta local vacía o demasiado grande");
        if(raw.trim().startsWith("{"))return raw;
        if(raw.length()<16||!raw.matches("[A-Za-z0-9+/=\\s]+"))throw new IllegalArgumentException("BRouter sin ruta: revisa segmentos y perfil car-vario");
        byte[] bytes=Base64.decode(raw,Base64.DEFAULT);
        if(bytes.length<5||bytes[0]!='z'||bytes[1]!='6'||bytes[2]!='4')throw new IllegalArgumentException("Respuesta BRouter no reconocida");
        try(GZIPInputStream in=new GZIPInputStream(new ByteArrayInputStream(bytes,3,bytes.length-3));ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int len;
            while((len=in.read(buf))!=-1){if(out.size()+len>8000000)throw new IllegalArgumentException("Ruta local demasiado grande");out.write(buf,0,len);}
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }
    static double distance(double lat,double lon,double bLat,double bLon){
        double dlat=Math.toRadians(bLat-lat),dlon=Math.toRadians(bLon-lon);
        double h=Math.sin(dlat/2)*Math.sin(dlat/2)+Math.cos(Math.toRadians(lat))*Math.cos(Math.toRadians(bLat))*Math.sin(dlon/2)*Math.sin(dlon/2);
        return 12742000*Math.asin(Math.sqrt(Math.min(1,h)));
    }
    private static boolean valid(double lat,double lon){return Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180;}
    static JSONObject normalize(String raw,double aLat,double aLon,double bLat,double bLon) throws Exception{
        JSONObject root=new JSONObject(raw);
        JSONArray features=root.getJSONArray("features");
        JSONObject feature=features.getJSONObject(0),geo=feature.getJSONObject("geometry"),props=feature.getJSONObject("properties");
        if(!"FeatureCollection".equals(root.optString("type"))||!"LineString".equals(geo.optString("type"))||!props.optString("creator").startsWith("BRouter"))throw new IllegalArgumentException("Formato de ruta no válido");
        JSONArray source=geo.getJSONArray("coordinates"),coords=new JSONArray(),steps=new JSONArray();
        int count=source.length();
        if(count<2||count>40000)throw new IllegalArgumentException("Cantidad de puntos fuera de rango");
        double meters=props.optDouble("track-length",Double.NaN),seconds=props.optDouble("total-time",Double.NaN);
        if(!Double.isFinite(meters)||meters<=0||!Double.isFinite(seconds)||seconds<=0)throw new IllegalArgumentException("Ruta sin distancia o duración válidas");
        double sum=0,lat=0,lon=0;
        for(int i=0;i<count;i++){
            JSONArray c=source.getJSONArray(i);double x=c.getDouble(0),y=c.getDouble(1);
            if(!valid(y,x))throw new IllegalArgumentException("Geometría local inválida");
            if(i>0)sum+=distance(lat,lon,y,x);
            if(i==0&&distance(aLat,aLon,y,x)>120||i==count-1&&distance(bLat,bLon,y,x)>120)throw new IllegalArgumentException("Origen o destino demasiado lejos de la red vial");
            coords.put(new JSONArray().put(x).put(y));lat=y;lon=x;
        }
        if(sum<1||Math.abs(sum-meters)>Math.max(150,meters*.20))throw new IllegalArgumentException("Distancia local incoherente");
        JSONArray hints=props.optJSONArray("voicehints");int last=-1;
        // BRouter FormatJson uses command IDs defined by Formatter#getJsonCommandIndex.
        if(hints!=null){
            if(hints.length()>3000)throw new IllegalArgumentException("Demasiadas maniobras");
            for(int i=0;i<hints.length();i++){
                JSONArray hint=hints.getJSONArray(i);int idx=hint.getInt(0),cmd=hint.getInt(1);
                if(idx<0||idx>=count||idx<last)throw new IllegalArgumentException("Maniobra local inválida");
                last=idx;
                if(cmd==1)continue; // straight / continue: no turn announcement
                String[] action=OfflineManeuver.decode(cmd);
                if(action==null)throw new IllegalArgumentException("Maniobra local no compatible");
                if(idx==count-1)continue;
                JSONArray c=coords.getJSONArray(idx);
                steps.put(new JSONObject().put("lat",c.getDouble(1)).put("lon",c.getDouble(0)).put("type",action[0]).put("modifier",action[1]).put("text",action[2]).put("road",""));
            }
        }
        steps.put(new JSONObject().put("lat",lat).put("lon",lon).put("type","arrive").put("modifier","straight").put("text","Llegaste a tu destino"));
        JSONObject result=new JSONObject();
        result.put("ok",true).put("provider","BRouter offline").put("offline",true).put("traffic",false).put("meters",meters).put("seconds",seconds).put("geometry",coords).put("steps",steps);
        result.put("warning","BRouter local · sin tráfico actual; restricciones según cartografía descargada. "+(hints==null||hints.length()==0?"Sin maniobras del motor; sigue la línea del mapa.":""));
        return result;
    }
}
