package cl.rush.launcher;
public class OdinVolumePolicyTest {
    public static void main(String[] args){
        check(OdinVolumePolicy.reduced(10,0)==7);
        check(OdinVolumePolicy.reduced(1,0)==1);
        check(OdinVolumePolicy.reduced(0,0)==0);
        check(OdinVolumePolicy.reduced(2,1)==2);
        check(OdinVolumePolicy.reduced(5,2)==4);
        check(OdinVolumePolicy.restore(10,7,7));
        check(!OdinVolumePolicy.restore(10,7,8));
        check(!OdinVolumePolicy.restore(10,10,10));
        check(OdinVolumePolicy.reduced(20,0,85)==17);
        check(OdinVolumePolicy.reduced(20,0,50)==10);
        check(OdinVolumePolicy.reduced(10,0,1)==7);
        check(OdinVolumePolicy.restore(10,7,7,"A","A"));
        check(!OdinVolumePolicy.restore(10,7,7,"A","B"));
        check(!OdinVolumePolicy.restore(10,7,7,"",""));
        check(!OdinVolumePolicy.restore(10,7,8,"A","A"));
        System.out.println("Odín volume policy OK");
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
}