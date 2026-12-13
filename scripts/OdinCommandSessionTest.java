package cl.rush.launcher;
public class OdinCommandSessionTest{
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
  check(OdinCommandSession.active(false,false,false,100,200));
  check(!OdinCommandSession.active(false,false,false,200,200));
  check(!OdinCommandSession.active(false,false,true,100,200));
  check(!OdinCommandSession.active(false,true,false,100,200));
  check(OdinCommandSession.active(true,false,true,100,0));
  check(!OdinCommandSession.active(true,true,false,100,200));
  check(OdinCommandSession.duration(true,45)==15000&&OdinCommandSession.duration(false,45)==45000);
  check(OdinCommandSession.localWakeOnly("")&&!OdinCommandSession.localWakeOnly(null)&&!OdinCommandSession.localWakeOnly("baja volumen"));
  System.out.println("Odin wake context and bounded verified owner session OK");
 }
}