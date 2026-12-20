package cl.rush.launcher;

/** Stateful PCM16 little-endian mono to stereo converter; preserves duration across chunks. */
final class OdinStereoPcm {
    static final int SOURCE_RATE=24000;
    private final int rate;
    private int phase,previous,low=-1;
    private boolean initialized;
    OdinStereoPcm(int rate){if(rate<8000||rate>192000)throw new IllegalArgumentException("rate");this.rate=rate;}
    static int preferredRate(String property){
        try{int rate=Integer.parseInt(property);if(rate>=32000&&rate<=192000)return rate;}catch(RuntimeException ignored){}
        return 48000;
    }
    byte[] convert(byte[] input){
        int samples=(input.length+(low>=0?1:0))/2;
        int frames=(int)(((long)samples*rate+phase)/SOURCE_RATE);
        byte[] result=new byte[frames*4];int pos=0;
        for(byte b:input){
            if(low<0){low=b&255;continue;}
            int current=(short)(low|((b&255)<<8));low=-1;
            if(!initialized){previous=current;initialized=true;}
            int at=SOURCE_RATE-phase;
            for(;at<=rate;at+=SOURCE_RATE){
                int value=previous+(int)((long)(current-previous)*at/rate);
                result[pos++]=(byte)value;result[pos++]=(byte)(value>>8);
                result[pos++]=(byte)value;result[pos++]=(byte)(value>>8);
            }
            phase=(phase+rate)%SOURCE_RATE;previous=current;
        }
        if(pos!=result.length)throw new IllegalStateException("PCM frame count");
        return result;
    }
    void reset(){phase=previous=0;low=-1;initialized=false;}
}
