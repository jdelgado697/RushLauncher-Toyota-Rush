package cl.rush.launcher;
public class RushReleasePolicyTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] a){check(RushReleasePolicy.validTag("v8.9.0-ota"));check(!RushReleasePolicy.validTag("v9.0.0-beta"));check(!RushReleasePolicy.validTag("v1234567.0.0-ota"));check(RushReleasePolicy.compare("v9.0.0-ota","v8.9.0-ota")>0);check(RushReleasePolicy.compare("v8.10.0-ota","v8.9.0-ota")>0);check(RushReleasePolicy.compare("v8.9.0-ota","v8.9.0-ota")==0);System.out.println("OTA release order policy passed");}
}
