package cl.rush.launcher;
public class RushMediaStartupTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
  RushMediaStartup s=new RushMediaStartup();s.restore(10,-2,-2);
  check(!s.done("music"));check(s.claim("music"));check(!s.claim("music"));check(!s.done("projection"));check(s.claim("projection"));
  s.restore(10,-2,-2);check(s.done("music"));check(s.done("projection"));
  s.restore(11,10,10);check(!s.done("music"));check(!s.done("projection"));
  s.restore(11,11,10);check(s.done("music"));check(s.claim("projection"));check(!s.claim("unknown"));
  s.restore(-1,-2,-2);check(s.claim("music"));s.restore(-1,-2,-2);check(!s.claim("music"));
  check("target".equals(RushMediaStartup.playbackDecision(true,"a","a")));
  check("other".equals(RushMediaStartup.playbackDecision(true,"b","a")));
  check("other".equals(RushMediaStartup.playbackDecision(true,"","a")));
  check("start".equals(RushMediaStartup.playbackDecision(false,"b","a")));
  check(RushMediaStartup.shouldOpenSpotify(true,true,true,false,false));
  check(!RushMediaStartup.shouldOpenSpotify(false,true,true,false,false));
  check(!RushMediaStartup.shouldOpenSpotify(true,false,true,false,false));
  check(!RushMediaStartup.shouldOpenSpotify(true,true,false,false,false));
  check(!RushMediaStartup.shouldOpenSpotify(true,true,true,true,false));
  check(!RushMediaStartup.shouldOpenSpotify(true,true,true,false,true));
  check(RushMediaStartup.resumeDeferred(true,true,true,true,true,false));
  check(!RushMediaStartup.resumeDeferred(true,true,true,true,true,true));
  check(!RushMediaStartup.resumeDeferred(false,true,true,true,true,false));
  check(!RushMediaStartup.resumeDeferred(true,false,true,true,true,false));
  check(!RushMediaStartup.resumeDeferred(true,true,false,true,true,false));
  check(!RushMediaStartup.resumeDeferred(true,true,true,false,true,false));
  check(!RushMediaStartup.resumeDeferred(true,true,true,true,false,false));
  check(RushMediaStartup.mayRetryLocal(false,true,false));
  check(!RushMediaStartup.mayRetryLocal(true,true,false));
  check(!RushMediaStartup.mayRetryLocal(false,false,false));
  check(!RushMediaStartup.mayRetryLocal(false,true,true));
  System.out.println("Multimedia Pro: independent boot slots, migration and playback protection passed");
 }
}
