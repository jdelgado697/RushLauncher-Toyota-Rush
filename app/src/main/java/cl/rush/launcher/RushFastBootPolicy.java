package cl.rush.launcher;

/** Monotonic activity-start timing, independent of head-unit/firmware boot. */
final class RushFastBootPolicy {
    static final long VISUAL_TIMEOUT_MS=900L;
    static final long EXTRAS_MS=1000L;
    private long started=-1L,page=-1L,visual=-1L;
    private boolean released;
    void begin(long now){started=now;page=-1;visual=-1;released=false;}
    void pageReady(long now){if(started>=0&&page<0&&now>=started)page=now-started;}
    void release(long now,boolean confirmed){
        if(page<0||now<started)return;
        released=true;
        if(confirmed&&visual<0)visual=now-started;
    }
    boolean released(){return released;}
    boolean visualConfirmed(){return visual>=0;}
    long pageMs(){return page;}
    long visualMs(){return visual;}
}
