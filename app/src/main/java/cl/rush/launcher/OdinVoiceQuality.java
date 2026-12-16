package cl.rush.launcher;

/** Heuristic confidence gate; not a probability of speaker identity or intent. */
final class OdinVoiceQuality {
    static boolean accepts(String text,double[] confidence,boolean wakeOnly){
        if(text==null||confidence==null)return false;
        String normalized=OdinWake.normalize(text);
        if(normalized.isEmpty())return false;
        String[] words=normalized.split(" ");
        if(words.length!=confidence.length)return false;
        String rest=OdinWake.afterWake(normalized);
        if(wakeOnly&&rest==null)return false;
        int wakeCount=rest==null?0:words.length-(rest.isEmpty()?0:rest.split(" ").length);
        double sum=0,commandSum=0;
        for(int i=0;i<confidence.length;i++){
            double c=confidence[i];
            if(!Double.isFinite(c)||c<0||c>1)return false;
            if(i<wakeCount&&c<.60)return false;
            if(i>=wakeCount){if(c<.55)return false;commandSum+=c;}
            sum+=c;
        }
        int commands=confidence.length-wakeCount;return sum/confidence.length>=(wakeOnly?.65:.60)&&(commands==0||commandSum/commands>=.60);
    }
    static int windowSeconds(int value){return value==15||value==30||value==45?value:45;}
}