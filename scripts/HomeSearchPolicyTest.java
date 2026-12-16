package cl.rush.launcher;

public class HomeSearchPolicyTest {
 static void check(boolean test,String message){if(!test)throw new AssertionError(message);}
 public static void main(String[] args){
  String url=HomeSearchPolicy.photonUrl("Manuel Bulnes 271 Loncoche");
  check(url.startsWith("https://photon.komoot.io/api/?q=Manuel+Bulnes+271+Loncoche"),"query encoding");
  check(url.contains("lang=default")&&!url.contains("lang=es"),"published Photon supported language");
  check(url.contains("&countrycode=CL"),"country");
  check(HomeSearchPolicy.photonUrl("Viña & Mall").contains("Vi%C3%B1a+%26+Mall"),"accents and reserved characters");
  check(!HomeSearchPolicy.valid("  ")&&!HomeSearchPolicy.valid(null)&&!HomeSearchPolicy.valid("ab")&&HomeSearchPolicy.valid("Mall"),"validation");
  check(!HomeSearchPolicy.valid(new String(new char[101]).replace('\0','x')),"length bound");
  System.out.println("HomeSearchPolicy: 6 regression checks passed");
 }
}
