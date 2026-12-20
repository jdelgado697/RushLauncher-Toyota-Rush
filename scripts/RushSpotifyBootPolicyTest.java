package cl.rush.launcher;
public class RushSpotifyBootPolicyTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  String t="spotify:track:1234567890123456789012";
  check(RushSpotifyBootPolicy.playing(false,t));check(!RushSpotifyBootPolicy.playing(true,t));check(!RushSpotifyBootPolicy.playing(false,""));
  check(RushSpotifyBootPolicy.progress(t,10,t,20));check(!RushSpotifyBootPolicy.progress(t,20,t,20));
  check(RushSpotifyBootPolicy.fallback("https://open.spotify.com/playlist/1234567890123456789012?si=test").equals("spotify:playlist:1234567890123456789012"));
  check(RushSpotifyBootPolicy.fallback("https://example.com/playlist/1234567890123456789012").isEmpty());
  check(RushSpotifyBootPolicy.mayOpen(true,true,false,false));check(!RushSpotifyBootPolicy.mayOpen(false,true,false,false));check(!RushSpotifyBootPolicy.mayOpen(true,true,true,false));
  check(RushSpotifyBootPolicy.cachedTrack(t).equals(t));
  check(RushSpotifyBootPolicy.cachedTrack("https://example.com/test").isEmpty());
  check(RushSpotifyBootPolicy.selectFallback("","",t).equals(t));
  check(RushSpotifyBootPolicy.selectFallback("",t,t).isEmpty());
  check(RushSpotifyBootPolicy.selectFallback("spotify:playlist:1234567890123456789012","",t).startsWith("spotify:playlist:"));
  check(RushSpotifyBootPolicy.selectFallback("https://invalid.example","","").isEmpty());
  System.out.println("Spotify boot policy, fallback URI and playback verification OK");
 }
}