package cl.rush.launcher;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.io.IOException;

/** Keep input in the media-compatible route. Prefer 48 kHz then downsample in memory. */
final class OdinMediaMic implements AutoCloseable {
    final AudioRecord record;
    final int factor;
    private final byte[] raw;
    private final OdinPcmResampler resampler;
    private boolean preferredRequested,preferredAccepted;
    static final class RouteFailure extends IOException{RouteFailure(){super("Hi-Fi route unavailable");}}
    static boolean musicActive(Context c){try{AudioManager a=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);return a!=null&&a.isMusicActive();}catch(RuntimeException e){return false;}}
    static boolean musicPriority(Context c){return OdinVoiceProfile.hiFi(c)&&c.getSharedPreferences("rush_odin",Context.MODE_PRIVATE).getBoolean("musicPriority",true);}
    static boolean callMode(AudioManager audio){return audio!=null&&(audio.getMode()!=AudioManager.MODE_NORMAL||audio.isBluetoothScoOn());}
    private static boolean compatibleInput(AudioDeviceInfo route){if(route==null)return false;int t=route.getType();return t==AudioDeviceInfo.TYPE_BUILTIN_MIC||t==AudioDeviceInfo.TYPE_USB_DEVICE||t==AudioDeviceInfo.TYPE_USB_HEADSET||t==AudioDeviceInfo.TYPE_WIRED_HEADSET;}
    void checkRoute(Context context)throws RouteFailure{
        if(!OdinVoiceProfile.hiFi(context))return;
        AudioManager audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        AudioDeviceInfo route=record.getRoutedDevice();
        // Never deliberately continue recording over the Bluetooth call route.
        boolean music=musicActive(context);
        if(callMode(audio)||(route!=null&&!compatibleInput(route))||(route==null&&music)||!OdinHiFiPolicy.captureRateAllowed(true,music,record.getSampleRate()))throw new RouteFailure();
    }
    String diagnostic(){return OdinAudioDiagnostics.microphone(record)+(preferredRequested?(preferredAccepted?" · preferencia integrada aceptada":" · preferencia integrada rechazada"):" · entrada integrada no anunciada");}
    private OdinMediaMic(AudioRecord r,int factor,int outputSize){this.record=r;this.factor=factor;this.raw=factor==1?null:new byte[outputSize*factor];this.resampler=factor==1?null:new OdinPcmResampler(factor);}
    static OdinMediaMic open(Context context,int targetRate,int outputSize) throws IOException{return openRecording(context,targetRate,outputSize,()->true);}
    static OdinMediaMic openRecording(Context context,int targetRate,int outputSize,java.util.function.BooleanSupplier allowed) throws IOException{
        return openRecording(context,targetRate,outputSize,allowed,false);
    }
    static OdinMediaMic openRecording(Context context,int targetRate,int outputSize,java.util.function.BooleanSupplier allowed,boolean preferNative) throws IOException{
        if(OdinVoiceProfile.hiFi(context)&&callMode((AudioManager)context.getSystemService(Context.AUDIO_SERVICE)))throw new RouteFailure();
        boolean hiFi=OdinVoiceProfile.hiFi(context);
        for(int rate:targetRate==48000?new int[]{48000}:(OdinHiFiPolicy.preferTargetRate(hiFi,preferNative)?new int[]{targetRate,48000}:new int[]{48000,targetRate})){
            if(!OdinHiFiPolicy.captureRateAllowed(hiFi,musicActive(context),rate))throw new RouteFailure();
            if(!allowed.getAsBoolean())throw new IOException("capture cancelled");
            if(rate%targetRate!=0)continue;
            int minimum=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(minimum<=0)continue;
            AudioRecord r=null;
            try{
                int factor=rate/targetRate;
                r=new AudioRecord(MediaRecorder.AudioSource.MIC,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(minimum,outputSize*factor*2));
                if(r.getState()!=AudioRecord.STATE_INITIALIZED){r.release();continue;}
                AudioManager audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
                OdinMediaMic mic=new OdinMediaMic(r,factor,outputSize);
                if(audio!=null){
                    for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_INPUTS)){
                        if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){mic.preferredRequested=true;mic.preferredAccepted=r.setPreferredDevice(d);break;}
                    }
                }
                if(!allowed.getAsBoolean()){mic.close();throw new IOException("capture cancelled");}
                r.startRecording();
                // A preferred input is not proof of the actual route. Allow routing to settle before verification; do not feed samples from an unknown route while music is active.
                if(hiFi){for(int wait=0;wait<10&&r.getRoutedDevice()==null&&allowed.getAsBoolean();wait++){if(callMode(audio))break;android.os.SystemClock.sleep(20);}}
                if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING){mic.close();continue;}
                try{mic.checkRoute(context);}catch(RouteFailure failure){mic.close();throw failure;}
                if(!allowed.getAsBoolean()){mic.close();throw new IOException("capture cancelled");}
                return mic;
            }catch(RuntimeException e){if(r!=null){try{r.stop();}catch(RuntimeException ignored){}try{r.release();}catch(RuntimeException ignored){}}}
        }
        if(hiFi&&musicActive(context))throw new RouteFailure();
        throw new IOException("No hay micrófono multimedia compatible");
    }
    boolean clientSilenced(){
        if(android.os.Build.VERSION.SDK_INT<29)return false;
        try{android.media.AudioRecordingConfiguration config=record.getActiveRecordingConfiguration();return config!=null&&config.isClientSilenced();}catch(RuntimeException e){return false;}
    }
    int read(byte[] output){
        if(factor==1)return record.read(output,0,output.length,AudioRecord.READ_BLOCKING);
        int need=output.length*factor,at=0;
        while(at<need){int n=record.read(raw,at,need-at,AudioRecord.READ_BLOCKING);if(n<=0)return n;at+=n;}
        return resampler.process(raw,at,output);
    }
    public void close(){if(raw!=null)java.util.Arrays.fill(raw,(byte)0);if(resampler!=null)resampler.clear();try{record.stop();}catch(RuntimeException ignored){}try{record.release();}catch(RuntimeException ignored){}}
}