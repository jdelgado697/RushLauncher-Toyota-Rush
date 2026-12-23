package cl.rush.launcher;
public class RushSpotifySessionPolicyTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  check(RushSpotifySessionPolicy.target("com.spotify.music",true));
  check(!RushSpotifySessionPolicy.target("com.spotify.music",false));
  check(!RushSpotifySessionPolicy.target("com.other.player",true));
  check(!RushSpotifySessionPolicy.target(null,true));
  check(RushSpotifySessionPolicy.mayPlay(false,false,false,true));
  check(!RushSpotifySessionPolicy.mayPlay(true,false,false,true));
  check(!RushSpotifySessionPolicy.mayPlay(false,true,false,true));
  check(!RushSpotifySessionPolicy.mayPlay(false,false,true,true));
  check(!RushSpotifySessionPolicy.mayPlay(false,false,false,false));
  check(RushSpotifySessionPolicy.confirmed(true,"a",1000,"a",2000));
  check(!RushSpotifySessionPolicy.confirmed(true,"a",1000,"a",1000));
  check(!RushSpotifySessionPolicy.confirmed(false,"a",1000,"a",2000));
  check(!RushSpotifySessionPolicy.confirmed(true,"",1000,"a",2000));
  check(RushSpotifySessionPolicy.savedNmea(true,true));
  check(!RushSpotifySessionPolicy.savedNmea(false,true));
  check(!RushSpotifySessionPolicy.savedNmea(true,false));
  System.out.println("Ignition: local-only Spotify, no duplicate playback, verified advancement, saved GPS only");
 }
}
