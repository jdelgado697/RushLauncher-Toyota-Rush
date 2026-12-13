package cl.rush.launcher;
public class OdinCloudPolicyTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(OdinCloudPolicy.allowed(true,true,true,true,true));
  for(int i=0;i<5;i++){boolean[] flags={true,true,true,true,true};flags[i]=false;check(!OdinCloudPolicy.allowed(flags[0],flags[1],flags[2],flags[3],flags[4]));check(!OdinCloudPolicy.blocker(flags[0],flags[1],flags[2],flags[3],flags[4]).isEmpty());}
  check(OdinCloudPolicy.blocker(true,true,true,true,true).isEmpty());
  System.out.println("Cloud protected-only policy OK");
 }
}