package cl.rush.launcher;
/** Streaming low-pass FIR decimator; preserves phase and rejects high-frequency aliases. */
final class OdinPcmResampler {
    private static final int TAPS=95;
    private final int factor;
    private final double[] taps=new double[TAPS],history=new double[TAPS];
    private int pos,phase;
    OdinPcmResampler(int factor){
        if(factor<2)throw new IllegalArgumentException("factor");this.factor=factor;
        double fc=.43/factor,total=0;int mid=TAPS/2;
        for(int i=0;i<TAPS;i++){int d=i-mid;double sinc=d==0?2*fc:Math.sin(2*Math.PI*fc*d)/(Math.PI*d);
            taps[i]=sinc*(.42-.5*Math.cos(2*Math.PI*i/(TAPS-1))+.08*Math.cos(4*Math.PI*i/(TAPS-1)));total+=taps[i];}
        for(int i=0;i<TAPS;i++)taps[i]/=total;
    }
    int process(byte[] input,int length,byte[] output){
        if(length<0||length>input.length||(length&1)!=0||(phase+length/2)/factor*2>output.length)throw new IllegalArgumentException("PCM size");
        int out=0;for(int i=0;i<length;i+=2){history[pos]=(short)((input[i]&255)|(input[i+1]<<8));pos=(pos+1)%TAPS;
            if(++phase==factor){phase=0;double sum=0;int j=pos;for(int t=0;t<TAPS;t++){j=(j+TAPS-1)%TAPS;sum+=taps[t]*history[j];}
                int v=(int)Math.max(-32768,Math.min(32767,Math.round(sum)));output[out++]=(byte)v;output[out++]=(byte)(v>>8);}}
        return out;
    }
    void clear(){java.util.Arrays.fill(history,0);pos=phase=0;}
}
