package cl.rush.launcher;
public class SearchAddressPolicyTest{
 static void c(boolean v){if(!v)throw new AssertionError();}
 static int r(String q,String street,String locality,String number,String precision){return SearchAddressPolicy.rank(q,street,"",street,locality,number,precision);}
 public static void main(String[] a){
 c(SearchAddressPolicy.matchesNumber("Calle Ejemplo 271 Loncoche","271"));
 c(!SearchAddressPolicy.matchesNumber("Calle Ejemplo 271 Loncoche","27"));
 c(SearchAddressPolicy.requestedNumber("21 de Mayo 123 Temuco").equals("123"));
 c(SearchAddressPolicy.requestedNumber("Gimnasio Municipal Loncoche").isEmpty());
 c("interpolated".equals(SearchAddressPolicy.precision("Address Range","271")));
 c(r("Manuel Bulnes 271 Loncoche","Calle Manuel Bulnes","Loncoche Araucanía","271","address")==0);
 c(r("Manuel Bulnes 271 Loncoche","Arturo Prat","Loncoche","271","address")==3);
 c(r("Manuel Bulnes 271 Loncoche","Manuel Bulnes","Temuco","271","address")==3);
 c(r("Manuel Bulnes 271 Loncoche","Manuel Bulnes","","271","address")==3);
 c(r("Manuel Bulnes 271 Loncoche","Manuel Bulnes","Loncoche","271","interpolated")==1);
 c(r("Manuel Bulnes 271 locncohe","Manuel Bulnes","Loncoche","271","address")==3);
 c(r("Manuel Bulnes 271 loncohce","Manuel Bulnes","Loncoche","271","address")==2);
 c(SearchAddressPolicy.rank("Gimnasio Municipal Loncoche","Gimnasio Municipal","","","Loncoche","","place")==0);
 c(SearchAddressPolicy.rank("Gimnasio Municipal Loncoche","Municipalidad","","","Loncoche","","place")==3);
 c(SearchAddressPolicy.rank("Gimnasio Municipal Loncoche","Gimnasio Municipal","","","Temuco","","place")==3);
 c(SearchAddressPolicy.rank("Gimnasio Municipal Loncohce","Gimnasio Municipal","","","Loncoche","","place")==2);
 System.out.println("Search Ultra: joint street-number-locality, numbered street, POI and typo evidence passed");}
}
