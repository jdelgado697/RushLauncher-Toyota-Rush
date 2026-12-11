package cl.rush.launcher;
/** A sustained signal must contain two independent samples; missing samples reset the rule. */
final class GuardianRule {
    private final long hold,maxGap;
    private long first=-1,last=-1;
    private int count;
    private boolean active;
    GuardianRule(long hold,long maxGap){this.hold=hold;this.maxGap=maxGap;}
    boolean observe(long at,boolean trigger,boolean clear){
        if(at<=last)return false;
        if(last>=0&&at-last>maxGap)reset();
        last=at;
        if(clear){first=-1;count=0;active=false;return false;}
        if(active)return false;
        if(!trigger){first=-1;count=0;return false;}
        if(first<0)first=at;
        count++;
        if(count>=2&&at-first>=hold){active=true;return true;}
        return false;
    }
    static long validSample(long at,long now,long ttl){return at>0&&now>=at&&now-at<=ttl?at:0;}
    boolean active(){return active;}
    void reset(){first=-1;last=-1;count=0;active=false;}
}
