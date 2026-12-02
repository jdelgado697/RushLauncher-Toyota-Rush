package cl.rush.launcher;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Calibrador CAN pasivo; no conoce ni inventa un PID de luces de Toyota.
 * Escucha brevemente ATMA del ELM327 y compara OFF/ON/OFF/ON con el
 * vehículo DETENIDO. No manda mensajes CAN de control ni peticiones UDS.
 * Algunos gateways no exponen luces en OBD2: entonces no habrá candidatos.
 */
final class LightCanMonitor {
    static final class Profile {
        final String id;
        final int index;
        final int mask;
        final int onBit;
        final boolean pulse;
        Profile(String frameId,int byteIndex,int bitMask,int valueWhenOn) {
            this(frameId,byteIndex,bitMask,valueWhenOn,false);
        }
        Profile(String frameId,int byteIndex,int bitMask,int valueWhenOn,
                boolean blinking) {
            id=frameId.toUpperCase(Locale.US);
            index=byteIndex;mask=bitMask;onBit=valueWhenOn;
            pulse=blinking;
        }
        JSONObject json(){
            JSONObject result=new JSONObject();
            try {
                result.put("id",id);result.put("byte",index);
                result.put("mask",mask);result.put("onBit",onBit);
                result.put("pulse",pulse);
            } catch(Exception ignored){}
            return result;
        }
    }

    static final class Stats {
        int count=0;
        int[] and=new int[8],or=new int[8],last=new int[8],samples=new int[8];
        Stats(){for(int i=0;i<8;i++)and[i]=255;}
        void add(int[] bytes){
            count++;
            for(int i=0;i<Math.min(8,bytes.length);i++){
                and[i]&=bytes[i];or[i]|=bytes[i];last[i]=bytes[i];samples[i]++;
            }
        }
        boolean stableBit(int index,int bit) {
            return stableBit(index,bit,4);
        }
        boolean stableBit(int index,int bit,int minimum){
            return index>=0&&index<8&&samples[index]>=minimum&&(and[index]&bit)==(or[index]&bit);
        }
        int value(int index,int bit){return (and[index]&bit)!=0?1:0;}
    }

    static final class Capture {
        final Map<String,Stats> frames=new HashMap<>();
        int messages=0;
        void add(String frameId,int[] bytes){
            if(bytes.length<1 || bytes.length>8)return;
            Stats s=frames.get(frameId);
            if(s==null){s=new Stats();frames.put(frameId,s);}
            s.add(bytes);messages++;
        }
    }

    static Capture listen(OutputStream out,InputStream in,long ms) throws Exception {
        return listen(out,in,ms,true,true);
    }
    // Modo rápido: inicializar encabezados una vez, leer CAN con ventanas
    // cortas y restaurar ATH0/ATS0 solo cuando toque consultar ECU.
    // El puerto SPP se usa desde UN único worker, sin carreras de lectura.
    static Capture listen(OutputStream out,InputStream in,long ms,
                          boolean configure,boolean restore) throws Exception {
        Capture result=new Capture();
        if(configure){
            String protocol=exchange(out,in,"ATDPN",650)
                .replaceAll("[^A-Z0-9]","");
            if(!protocol.matches(".*[A]?[6789].*"))
                throw new IllegalStateException("ELM327 no usa CAN (ATDPN="+protocol+")");
            exchange(out,in,"ATH1",650);
            exchange(out,in,"ATS1",650);
        }
        StringBuilder raw=new StringBuilder(48000);
        boolean promptSeen=false;
        try{
            while(in.available()>0)in.read();
            out.write("ATMA\r".getBytes(StandardCharsets.US_ASCII));
            out.flush();
            long deadline=System.currentTimeMillis()+ms;
            while(System.currentTimeMillis()<deadline&&raw.length()<115000){
                int avail=in.available();
                if(avail>0){
                    int c=in.read();
                    if(c<0)break;
                    if(c=='>'){promptSeen=true;break;} // monitor sin soporte / buffer lleno
                    raw.append((char)c);
                }else Thread.sleep(10);
            }
            // ATMA en modo continuo: CR lo interrumpe antes de otra consulta.
            if(!promptSeen){
                out.write('\r');out.flush();
                long stop=System.currentTimeMillis()+450;
                while(System.currentTimeMillis()<stop){
                    if(in.available()>0){if(in.read()=='>'){promptSeen=true;break;}}
                    else Thread.sleep(10);
                }
            }
            if(!promptSeen)throw new java.io.IOException("ELM327 no confirmó fin de escucha CAN");
        }finally{
            if(restore){
                try{exchange(out,in,"ATH0",450);}catch(Exception ignored){}
                try{exchange(out,in,"ATS0",450);}catch(Exception ignored){}
            }
        }
        for(String line:raw.toString().toUpperCase(Locale.US).split("[\\r\\n]+")){
            String trimmed=line.trim();
            if(trimmed.startsWith("ATMA") || trimmed.contains("BUFFER FULL") ||
                trimmed.contains("STOPPED") || trimmed.contains("SEARCHING"))continue;
            String[] parts=trimmed.split("\\s+");
            if(parts.length<3)continue;
            String id=parts[0];
            if(!(id.matches("[0-9A-F]{3}")||id.matches("[0-9A-F]{8}")))continue;
            // Evitar confundir respuestas diagnósticas del motor con señales
            // broadcast y excluir las identificaciones UDS/OBD comunes.
            if(id.length()==3){
                int arb=Integer.parseInt(id,16);
                if(arb>=0x7E0&&arb<=0x7EF)continue;
            }
            int[] bytes=new int[Math.min(8,parts.length-1)];
            int n=0;
            for(int i=1;i<parts.length&&n<8;i++){
                if(!parts[i].matches("[0-9A-F]{2}"))break;
                bytes[n++]=Integer.parseInt(parts[i],16);
            }
            if(n<2)continue;
            int[] value=new int[n];
            System.arraycopy(bytes,0,value,0,n);
            result.add(id,value);
        }
        return result;
    }

    static ArrayList<Profile> candidates(Capture[] four){
        return candidates(four,false);
    }
    static ArrayList<Profile> candidates(Capture[] four,boolean pulse){
        ArrayList<Profile> candidates=new ArrayList<>();
        if(four.length!=4)return candidates;
        for(Capture capture:four)if(capture==null)return candidates;
        Set<String> ids=new HashSet<>(four[0].frames.keySet());
        for(int s=1;s<4;s++)ids.retainAll(four[s].frames.keySet());
        for(String id:ids){
            Stats[] z=new Stats[4];
            for(int s=0;s<4;s++)z[s]=four[s].frames.get(id);
            for(int i=0;i<8;i++){
                for(int mask=1;mask<256;mask*=2){
                    if(!z[0].stableBit(i,mask)||!z[2].stableBit(i,mask))continue;
                    int off=z[0].value(i,mask);
                    if(z[2].value(i,mask)!=off)continue;
                    int on=1-off;
                    if(pulse){
                        // Intermitentes: OFF fijo, ON debe contener cambios
                        // observables dentro de ambas capturas. No podemos
                        // exigir bit estable mientras realmente parpadea.
                        if(z[1].samples[i]<4||z[3].samples[i]<4)continue;
                        boolean change1=(z[1].or[i]&mask)!=(z[1].and[i]&mask);
                        boolean change3=(z[3].or[i]&mask)!=(z[3].and[i]&mask);
                        if(!change1||!change3)continue;
                    }else {
                        if(!z[1].stableBit(i,mask)||!z[3].stableBit(i,mask)||
                            z[1].value(i,mask)!=on||z[3].value(i,mask)!=on)
                            continue;
                    }
                    candidates.add(new Profile(id,i,mask,on,pulse));
                }
            }
        }
        candidates.sort(Comparator.comparing((Profile p)->p.id)
                .thenComparingInt(p->p.index).thenComparingInt(p->p.mask));
        if(candidates.size()>32)
            return new ArrayList<>(candidates.subList(0,32));
        return candidates;
    }

    static Boolean read(Profile profile,Capture capture) {
        if(profile==null||capture==null)return null;
        Stats stats=capture.frames.get(profile.id);
        if(stats==null||profile.index<0||profile.index>=8||stats.samples[profile.index]<1)return null;
        if(profile.pulse){
            // El registro ON se permite inestable: la propia luz parpadea.
            // El último bit de la ventana es la fase vista en el bus.
            return ((stats.last[profile.index]&profile.mask)!=0)==
                   (profile.onBit==1);
        }
        // Calibration still requires four samples. A short live window needs two matching samples.
        if(!stats.stableBit(profile.index,profile.mask,2))return null;
        return stats.value(profile.index,profile.mask)==profile.onBit;
    }

    static String exchange(OutputStream out,InputStream in,String cmd,long timeout)
            throws Exception {
        while(in.available()>0)in.read();
        out.write((cmd+"\r").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        StringBuilder response=new StringBuilder();
        long end=System.currentTimeMillis()+timeout;
        while(System.currentTimeMillis()<end){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            if(in.available()>0) {
                int c=in.read();
                if(c<0)break;
                if(c=='>')break;
                if(response.length()<8192)response.append((char)c);
            } else Thread.sleep(12);
        }
        return response.toString().toUpperCase(Locale.US);
    }
}
