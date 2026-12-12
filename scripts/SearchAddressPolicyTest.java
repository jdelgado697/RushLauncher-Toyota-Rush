package cl.rush.launcher;
public class SearchAddressPolicyTest{
 static void c(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] a){c(SearchAddressPolicy.matchesNumber("Calle Ejemplo 271 Loncoche","271"));c(!SearchAddressPolicy.matchesNumber("Calle Ejemplo 271 Loncoche","27"));c(SearchAddressPolicy.requestedNumber("Gimnasio Municipal Loncoche").isEmpty());c("interpolated".equals(SearchAddressPolicy.precision("Address Range","271")));c("address".equals(SearchAddressPolicy.precision("Point Address","271")));c("place".equals(SearchAddressPolicy.precision("Street","271")));System.out.println("Address precision policy passed");}
}
