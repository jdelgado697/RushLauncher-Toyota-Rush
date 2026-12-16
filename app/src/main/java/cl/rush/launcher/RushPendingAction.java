package cl.rush.launcher;
/** Latest explicit intention supersedes pending autoplay. Never repeat a dispatched command. */
final class RushPendingAction<T>{
    private T action;private long deadline;private int attempts;private boolean automatic;
    boolean offer(T value,boolean auto,long now){
        return offer(value,auto,now,auto?90000L:45000L);
    }
    boolean offer(T value,boolean auto,long now,long ttl){
        if(value==null||ttl<=0)return false;
        if(action!=null&&now<deadline&&!automatic&&auto)return false;
        action=value;automatic=auto;deadline=now+ttl;attempts=0;return true;
    }
    boolean pending(long now){if(action!=null&&now>=deadline)clear();return action!=null;}
    boolean automatic(){return automatic;}
    boolean retry(long now){return pending(now)&&++attempts<(automatic?6:3);}
    T take(long now){if(!pending(now))return null;T value=action;clear();return value;}
    void clear(){action=null;deadline=0;attempts=0;automatic=false;}
}