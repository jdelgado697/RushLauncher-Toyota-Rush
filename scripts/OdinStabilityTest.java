package cl.rush.launcher;
public class OdinStabilityTest{
  private static int count;
  static void check(boolean condition,String label){count++;if(!condition)throw new AssertionError(label);}
  static void cmd(String raw,String expected){String wake=OdinWake.afterWake(raw);String text=wake==null?raw:wake;check(expected.equals(VoiceCommand.parse(text)),raw);}
  public static void main(String[] a){
    String[][] cases={
      {"Odín, siguiente canción","next"},{"Odín, baja el volumen","volumedown"},
      {"Odín, pausa Spotify","pause"},{"Odín, bájame el volumen","volumedown"},
      {"Odín, sube un poquito el volumen","volumeup"},{"Odín, cambia a la siguiente","next"},
      {"Odín, pon la canción que sonaba antes","previous"},{"Odín, vuelve al tema que sonaba antes","previous"},
      {"Odín, revisa si el motor está bien","health"},{"Odín, llévame al gimnasio municipal de Loncoche","destination:gimnasio municipal de loncoche"},
      {"Odín, baja un poco la música","volumedown"},{"Odín, pon mis canciones favoritas","favorite"},
      {"Odín, qué canción está sonando","nowplaying"},{"Odín, detén la música de Spotify","pause"},
      {"Odín, bájame un poquito el volumen","volumedown"},{"Odín, no bajes el volumen",""},
      {"Odín, si llueve baja el volumen",""},{"Odín, baja la música y sube el volumen",""},
      {"Odín, pon la canción que sonaba antes y pausa Spotify",""},{"Odín, enciende los faros",""}
    };
    for(String[] row:cases)cmd(row[0],row[1]);
    check(OdinBrain.classify("revisa si el motor está bien").action.equals("health"),"exact indirect question");
    check(OdinBrain.classify("vuelve al tema que sonaba antes").action.equals("previous"),"exact previous track");
    check(!OdinBrain.classify("si llueve sube el volumen").found(),"conditional rejected");
    check(!OdinBrain.classify("no revises si el motor está bien").found(),"negation rejected");
    check(!OdinBrain.classify("antes de salir sube el volumen").found(),"sequence rejected");
    check(OdinCommandSession.retryWindow(true,false,false,16000,46000),"45s retry");
    check(!OdinCommandSession.retryWindow(true,false,false,46000,46000),"expired");
    check(!OdinCommandSession.retryWindow(true,false,true,16000,46000),"strict");
    check(!OdinCommandSession.retryWindow(true,true,false,16000,46000),"background");
    check(!OdinCommandSession.retryWindow(false,false,false,16000,46000),"wake-only");
    check(!OdinCommandSession.followupAllowed(true,null),"strict cloud rejects missing name");
    check(OdinCommandSession.followupAllowed(true,"pausa spotify"),"strict named");
    check(OdinCommandSession.followupAllowed(false,null),"normal followup");
    check(OdinCommandSession.shortWakeHint(true,""),"only a bare name may give a hint");
    check(!OdinCommandSession.shortWakeHint(true,"pausa"),"never authorize a short command");
    check(!OdinCommandSession.shortWakeHint(false,""),"no unverified hint in protected turn");
    check(!OdinCommandSession.shortWakeHint(true,null),"no hint from ordinary speech");
    check(VoiceCommand.parse(OdinCommandSession.SHORT_WAKE).isEmpty(),"hint cannot be dispatched");
    check(OdinVoiceIdentity.enoughSpeech(new float[11200])==false,"silence rejected");
    check(OdinCommandSession.duration(true,45)==15000,"Voice ID bound unchanged");
    System.out.println("Odin Stability: "+count+" checks passed, including 14/14 audited utterances");
  }
}
