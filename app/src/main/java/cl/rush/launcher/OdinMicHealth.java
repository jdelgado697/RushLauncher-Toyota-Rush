package cl.rush.launcher;
/** Count exact zero PCM samples over at least three seconds; quiet analog audio is not a route failure. */
final class OdinMicHealth{
 private int zeroSamples;
 boolean silent(byte[] pcm,int n){for(int i=0;i+1<n;i+=2){if(pcm[i]!=0||pcm[i+1]!=0){zeroSamples=0;return false;}}zeroSamples=Math.min(48000,zeroSamples+n/2);return zeroSamples>=48000;}
}
