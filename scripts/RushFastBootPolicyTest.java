package cl.rush.launcher;
public final class RushFastBootPolicyTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        RushFastBootPolicy p=new RushFastBootPolicy();
        p.begin(100);
        p.release(120,true);check(!p.released(),"no release before page");
        p.pageReady(450);check(p.pageMs()==350&&!p.released(),"page only");
        p.pageReady(700);check(p.pageMs()==350,"first page retained");
        p.release(550,true);check(p.released()&&p.visualConfirmed()&&p.visualMs()==450,"visual release");
        p.release(900,true);check(p.visualMs()==450,"duplicate visual ignored");
        p.begin(1000);p.pageReady(1200);p.release(2100,false);
        check(p.released()&&!p.visualConfirmed()&&p.visualMs()==-1,"fallback does not fabricate paint");
        p.release(2400,true);check(p.visualMs()==1400&&p.visualConfirmed(),"late visual confirmation");
        check(RushFastBootPolicy.VISUAL_TIMEOUT_MS<=1000&&RushFastBootPolicy.EXTRAS_MS<=1500,"bounded scheduling");
        System.out.println("Rush Fast Boot timing policy passed");
    }
}
