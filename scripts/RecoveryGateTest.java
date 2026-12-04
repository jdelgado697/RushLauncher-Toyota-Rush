package cl.rush.launcher;
public class RecoveryGateTest{
 public static void main(String[] args){
  RecoveryGate g=new RecoveryGate(10000,30000,3);
  check(!g.update(0,true));check(!g.update(9999,true));check(g.update(10000,true));
  check(!g.update(39999,true));check(g.update(40000,true));check(g.update(70000,true));check(!g.update(100000,true));
  check(!g.update(110000,false));check(!g.update(140000,false));check(g.attempts()==0);
  check(!g.update(150000,true));check(g.update(160000,true));g.reset();check(g.attempts()==0);
  System.out.println("Recovery gate tests passed");
 }
 static void check(boolean ok){if(!ok)throw new AssertionError("Recovery gate");}
}
