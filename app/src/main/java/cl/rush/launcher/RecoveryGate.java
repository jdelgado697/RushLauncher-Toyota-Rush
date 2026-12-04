package cl.rush.launcher;
final class RecoveryGate {
    private final long grace,cooldown;
    private final int limit;
    private long badSince=-1,lastAttempt=-1,goodSince=-1;
    private int attempts;
    RecoveryGate(long grace,long cooldown,int limit){this.grace=grace;this.cooldown=cooldown;this.limit=limit;}
    boolean update(long now,boolean bad){
        if(!bad){
            badSince=-1;
            if(goodSince<0)goodSince=now;
            if(now-goodSince>=cooldown){attempts=0;lastAttempt=-1;}
            return false;
        }
        goodSince=-1;
        if(badSince<0)badSince=now;
        if(now-badSince<grace||attempts>=limit||lastAttempt>=0&&now-lastAttempt<cooldown)return false;
        lastAttempt=now;attempts++;return true;
    }
    int attempts(){return attempts;}
    void reset(){badSince=-1;lastAttempt=-1;goodSince=-1;attempts=0;}
}
