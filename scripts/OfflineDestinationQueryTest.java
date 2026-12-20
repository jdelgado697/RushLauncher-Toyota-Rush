package cl.rush.launcher;
public class OfflineDestinationQueryTest {
    static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args){
        check(OfflineDestinationQuery.match("Gimnasio Municipal Loncoche").equals("gimnasio* municipal* loncoche*"));
        check(OfflineDestinationQuery.match("Av. Ñielol 123 Temuco").equals("nielol* 123 temuco*"));
        check(OfflineDestinationQuery.match("Mall & \"OR\"").equals("mall* or*"));
        check(OfflineDestinationQuery.match("a").isEmpty());
        check(OfflineDestinationQuery.match("Calle de Chile").isEmpty());
        check(OfflineDestinationQuery.sql(true).contains("d.lat-?"));
        check(!OfflineDestinationQuery.sql(false).contains("d.lat-?"));
        System.out.println("Offline destination search: 7 query checks passed");
    }
}
