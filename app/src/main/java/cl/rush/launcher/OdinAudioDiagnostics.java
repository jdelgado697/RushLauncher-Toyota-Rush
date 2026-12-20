package cl.rush.launcher;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Reports connected endpoints, not the actual Spotify codec or active stream route. */
final class OdinAudioDiagnostics {
    static String routeFingerprint(AudioManager audio){
        if(audio==null)return "";
        try{
            List<String> ids=new ArrayList<>();
            for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS))ids.add(d.getType()+":"+d.getId());
            Collections.sort(ids);// Connected endpoints do not reveal which stream is active. Do not adjust a shared volume when the route is ambiguous.
            return ids.size()!=1?"":ids.get(0);
        }catch(RuntimeException e){return "";}
    }
    static String type(int t){
        switch(t){
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:return "Altavoz integrado";
            case AudioDeviceInfo.TYPE_BUILTIN_MIC:return "Micrófono integrado";
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:return "Bluetooth A2DP";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:return "Bluetooth SCO (llamada)";
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:case AudioDeviceInfo.TYPE_WIRED_HEADSET:return "Cable";
            case AudioDeviceInfo.TYPE_USB_DEVICE:case AudioDeviceInfo.TYPE_USB_HEADSET:return "USB";
            case AudioDeviceInfo.TYPE_HDMI:return "HDMI";
            default:return "Tipo Android "+t;
        }
    }
    static String snapshot(Context c){
        AudioManager a=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        if(a==null)return "Audio: servicio no disponible";
        try{
            List<String> devices=new ArrayList<>();
            for(AudioDeviceInfo d:a.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){String t=type(d.getType());if(!devices.contains(t))devices.add(t);}
            String mode=a.getMode()==AudioManager.MODE_NORMAL?"normal":a.getMode()==AudioManager.MODE_IN_COMMUNICATION?"comunicación":a.getMode()==AudioManager.MODE_IN_CALL?"llamada":"modo "+a.getMode();
            return "Audio: modo "+mode+" · volumen "+a.getStreamVolume(AudioManager.STREAM_MUSIC)+"/"+a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)+" · música activa: "+(a.isMusicActive()?"sí":"no")+" · SCO: "+(a.isBluetoothScoOn()?"sí":"no")+" · frecuencia multimedia óptima: "+a.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)+" Hz · salidas disponibles: "+String.join(", ",devices);
        }catch(RuntimeException e){return "Audio: diagnóstico no disponible";}
    }
    static String playback(AudioTrack p){
        try{AudioDeviceInfo d=p.getRoutedDevice();return "Audio: salida Odín "+(d==null?"no confirmada":type(d.getType()))+" · "+p.getSampleRate()+" Hz · "+p.getChannelCount()+" canales";}
        catch(RuntimeException e){return "Audio: salida Odín no confirmada";}
    }
    static String microphone(AudioRecord r){
        try{AudioDeviceInfo d=r.getRoutedDevice();return "Entrada: "+(d==null?"ruta no confirmada":type(d.getType()))+" · "+r.getSampleRate()+" Hz";}
        catch(RuntimeException e){return "Entrada: ruta no disponible";}
    }
}