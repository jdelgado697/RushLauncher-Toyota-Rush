package cl.rush.launcher;
public class RushPendingActionTest{
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  RushPendingAction<String> p=new RushPendingAction<>();
  check(!p.offer(null,true,0));check(!p.pending(0));
  check(p.offer("auto",true,0));check(p.offer("pause",false,1));
  check(!p.offer("auto",true,2));check(p.retry(3));check(p.retry(4));check(!p.retry(5));
  check("pause".equals(p.take(6)));check(p.take(7)==null);
  check(p.offer("next",false,8));check(p.offer("previous",false,9));check("previous".equals(p.take(10)));
  p.offer("auto",true,10);check(p.pending(45010));for(int i=0;i<5;i++)check(p.retry(45011+i));check(!p.retry(45020));check(!p.pending(90010));
  p.offer("play",false,90011);check(!p.pending(135011));p.offer("play",false,135012);p.clear();check(!p.pending(135013));
  check(p.offer("voice",false,200000,8000));check(p.take(208000)==null);
  check(p.offer("voice",false,210000,8000));check("voice".equals(p.take(217999)));
  System.out.println("Pending media commands: supersession, retry budget, expiration and cancellation OK");
 }
}