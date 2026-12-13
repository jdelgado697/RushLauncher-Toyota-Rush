package cl.rush.launcher;
public class VoiceCommandTest {
 public static void main(String[] args){
  if(!"home".equals(VoiceCommand.parse("Rush, llévame a casa")))throw new AssertionError("Accent");
  if(!"favorite".equals(VoiceCommand.parse("Pon mis favoritas")))throw new AssertionError("Music");
  if(!"".equals(VoiceCommand.parse("Borra todos los datos")))throw new AssertionError("Unknown");
  if(!VoiceCommand.requiresStop("home")||VoiceCommand.requiresStop("health"))throw new AssertionError("Safety");
  if(!"eta".equals(VoiceCommand.parse("¿Cuánto falta para llegar?"))||VoiceCommand.requiresStop("eta"))throw new AssertionError("ETA");
  System.out.println("Voice command tests passed");
 }
}
