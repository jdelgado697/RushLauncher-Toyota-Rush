package cl.rush.launcher;
public class OdinContinuityPolicyTest{
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  check(OdinContinuityPolicy.canListen(true,true,true,true,false));
  check(OdinContinuityPolicy.canListen(true,true,true,false,true));
  check(!OdinContinuityPolicy.canListen(true,true,true,false,false));
  check(!OdinContinuityPolicy.canListen(true,true,false,true,true));
  check(!OdinContinuityPolicy.canListen(false,true,true,true,true));
  check(!OdinContinuityPolicy.canListen(true,false,true,true,true));
  for(String c:new String[]{"play","pause","next","previous","volumeup","volumedown"})check(OdinContinuityPolicy.backgroundCommand(c));
  for(String c:new String[]{"favorite","home","destination:loncoche","openmap","health","openspotify","cancelroute",null})check(!OdinContinuityPolicy.backgroundCommand(c));
  check(OdinContinuityPolicy.canDispatch(true,false,false,"pause"));
  check(!OdinContinuityPolicy.canDispatch(true,true,true,"pause"));
  check(!OdinContinuityPolicy.canDispatch(false,false,true,"play"));
  check(!OdinContinuityPolicy.canDispatch(true,false,false,"home"));
  check(OdinContinuityPolicy.canDispatch(true,false,true,"home"));
  System.out.println("Odin continuity permission and command policy OK");
 }
}