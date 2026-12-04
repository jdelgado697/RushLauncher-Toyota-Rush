package cl.rush.launcher;
public class OfflineManeuverTest{
 public static void main(String[] args){
   check(OfflineManeuver.decode(2)[1].equals("left"));
   check(OfflineManeuver.decode(5)[1].equals("right"));
   check(OfflineManeuver.decode(13)[0].equals("roundabout"));
   check(OfflineManeuver.decode(15)[0].equals("uturn"));
   check(OfflineManeuver.decode(12)==null);check(OfflineManeuver.decode(16)==null);check(OfflineManeuver.decode(999)==null);
   System.out.println("Offline maneuver tests passed");
 }
 static void check(boolean ok){if(!ok)throw new AssertionError("Offline command");}
}
