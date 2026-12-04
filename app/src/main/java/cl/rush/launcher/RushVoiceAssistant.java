package cl.rush.launcher;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;

final class RushVoiceAssistant {
    interface Output{void accept(String value);}
    private final Context context;
    private final Output status,action;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private int generation;
    private boolean listening;
    private final Runnable timeout=this::onTimeout;
    private void onTimeout(){if(listening){cancel();status.accept("No se reconoció un comando. Pulsa el micrófono para reintentar.");}}
    RushVoiceAssistant(Context context,Output status,Output action){this.context=context;this.status=status;this.action=action;}
    boolean isListening(){return listening;}
    void start(){
        if(listening){cancel();return;}
        if(!SpeechRecognizer.isRecognitionAvailable(context)){status.accept("No hay motor de reconocimiento de voz Android instalado.");return;}
        int ticket=++generation;
        try{
            recognizer=SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){if(ticket==generation)status.accept("Escuchando… di un comando.");}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){if(ticket==generation)status.accept("Reconociendo comando…");}
                public void onError(int error){if(ticket!=generation)return;finish();status.accept("Reconocimiento no disponible (código "+error+"). Comprueba micrófono, motor Android e internet.");}
                public void onResults(Bundle b){
                    if(ticket!=generation)return;
                    ArrayList<String> words=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    // Only use first recognized phrase; no guessing from alternatives.
                    String cmd=words==null||words.isEmpty()?"":VoiceCommand.parse(words.get(0));
                    finish();
                    if(cmd.isEmpty()){status.accept("Comando no reconocido. Consulta los comandos admitidos.");return;}
                    action.accept(cmd);
                }
                public void onPartialResults(Bundle b){}
                public void onEvent(int type,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-CL");
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            listening=true;status.accept("Activando micrófono…");recognizer.startListening(i);handler.postDelayed(timeout,12000);
        }catch(Exception e){finish();status.accept("No se pudo iniciar el reconocimiento de voz.");}
    }
    private void finish(){
        ++generation;listening=false;handler.removeCallbacks(timeout);
        SpeechRecognizer old=recognizer;recognizer=null;
        if(old!=null){try{old.destroy();}catch(Exception ignored){}}
    }
    void cancel(){boolean was=listening;finish();if(was)status.accept("Micrófono cerrado.");}
    void close(){finish();}
}
