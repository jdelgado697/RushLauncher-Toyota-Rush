package cl.rush.launcher;
final class OfflineManeuver{
    static String[] decode(int cmd){
        switch(cmd){
            case 2:case 3:case 4:return new String[]{"turn","left","Gira a la izquierda"};
            case 5:case 6:case 7:return new String[]{"turn","right","Gira a la derecha"};
            case 8:case 17:return new String[]{"turn","left","Mantente a la izquierda"};
            case 9:case 18:return new String[]{"turn","right","Mantente a la derecha"};
            case 10:case 11:case 15:return new String[]{"uturn","uturn","Realiza cambio de sentido cuando sea permitido"};
            case 13:case 14:return new String[]{"roundabout","straight","Entra a la rotonda"};
            // OFFR / BL: do not turn off-road or fabricate a beeline.
            default:return null;
        }
    }
}
