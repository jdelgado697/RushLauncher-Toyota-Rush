package cl.rush.launcher;
import android.content.Context;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;

/** Official Sherpa-ONNX Android AAR, CPU, one thread, initialized lazily. */
final class OdinSpeakerEngine implements AutoCloseable {
    private SpeakerEmbeddingExtractor extractor;
    float[] embedding(Context c,float[] samples){
        return embedding(c,samples,false);
    }
    float[] embedding(Context c,float[] samples,boolean shortMedia){
        if(!(shortMedia?OdinVoiceIdentity.shortSpeech(samples):OdinVoiceIdentity.enoughSpeech(samples)))return null;
        if(extractor==null)extractor=new SpeakerEmbeddingExtractor(c.getAssets(),new SpeakerEmbeddingExtractorConfig("odin_speaker.onnx",1,false,"cpu"));
        OnlineStream stream=extractor.createStream();
        try{stream.acceptWaveform(samples,16000);stream.inputFinished();if(!extractor.isReady(stream))return null;return OdinVoiceIdentity.normalize(extractor.compute(stream));}
        finally{stream.release();}
    }
    public void close(){if(extractor!=null){extractor.release();extractor=null;}}
}