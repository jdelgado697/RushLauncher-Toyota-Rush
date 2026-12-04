package cl.rush.launcher;
public class GuardianRuleTest {
    public static void main(String[] args){
        GuardianRule r=new GuardianRule(10000,20000);
        if(r.observe(1000,true,false)||r.observe(1000,true,false)||r.observe(6000,true,false))throw new AssertionError("Early/duplicate");
        if(!r.observe(11000,true,false)||!r.active())throw new AssertionError("Sustained warning");
        if(r.observe(16000,true,false))throw new AssertionError("Repeated warning");
        r.observe(17000,false,true);if(r.active())throw new AssertionError("Clear");
        r.observe(18000,true,false);if(r.observe(50000,true,false)||r.active())throw new AssertionError("Stale gap");
        r.reset();if(r.active())throw new AssertionError("Reset");
        System.out.println("Guardian rule tests passed");
    }
}
