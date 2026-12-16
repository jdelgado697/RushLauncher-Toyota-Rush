package cl.rush.launcher;
final class OdinVerifiedTurn{
    static boolean allowed(boolean profile,boolean isolation,boolean consent,boolean foreground){return profile&&isolation&&consent&&foreground;}
    static boolean readOnly(String command){return "health".equals(command)||"eta".equals(command)||"range".equals(command)||"trip".equals(command)||"nowplaying".equals(command)||"help".equals(command);}
    // Linear interpolation 16 kHz -> 24 kHz PCM16 little endian. Only verified frames.
    static byte[] pcm24(float[] input){
        if(input==null||input.length<11200||input.length>96000)return null;
        for(float v:input)if(!Float.isFinite(v))return null;
        int n=input.length*3/2;byte[] out=new byte[n*2];
        for(int i=0;i<n;i++){int a=i*2/3,b=Math.min(a+1,input.length-1);float frac=(i*2%3)/3f;float v=input[a]*(1-frac)+input[b]*frac;int x=Math.max(-32768,Math.min(32767,Math.round(v*32768f)));out[i*2]=(byte)x;out[i*2+1]=(byte)(x>>8);}
        return out;
    }
}