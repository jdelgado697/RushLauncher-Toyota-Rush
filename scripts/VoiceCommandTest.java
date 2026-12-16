package cl.rush.launcher;
public class VoiceCommandTest {
 public static void main(String[] args){
  if(!"home".equals(VoiceCommand.parse("Rush, llévame a casa")))throw new AssertionError("Accent");
  if(!"favorite".equals(VoiceCommand.parse("Pon mis favoritas")))throw new AssertionError("Music");
  if(!"".equals(VoiceCommand.parse("Borra todos los datos")))throw new AssertionError("Unknown");
  if(!VoiceCommand.requiresStop("home")||VoiceCommand.requiresStop("health"))throw new AssertionError("Safety");
  if(!"eta".equals(VoiceCommand.parse("¿Cuánto falta para llegar?"))||VoiceCommand.requiresStop("eta"))throw new AssertionError("ETA");
  String d=VoiceCommand.parse("Llévame al gimnasio municipal de Loncoche");
  if(!"destination:gimnasio municipal de loncoche".equals(d)||!VoiceCommand.requiresStop(d))throw new AssertionError("Destination search safety");
  if(!"destination:manuel bulnes 271 loncoche".equals(VoiceCommand.parse("Busca destino Manuel Bulnes 271 Loncoche")))throw new AssertionError("Numbered voice search");
  if(!"".equals(VoiceCommand.parse("Busca destino")))throw new AssertionError("Empty destination");
  if(!"volumedown".equals(VoiceCommand.parse("Oye Odín, bájale un poco al volumen")))throw new AssertionError("Natural volume");
  if(!"next".equals(VoiceCommand.parse("Cámbiame la canción")))throw new AssertionError("Natural music");
  if(!"play".equals(VoiceCommand.parse("Odín ponme música")))throw new AssertionError("Natural playback");
  if(!"".equals(VoiceCommand.parse("No cambies la canción")))throw new AssertionError("Negation");
  if(!"volumedown".equals(VoiceCommand.parse("Odín por favor quiero que bajes el volumen")))throw new AssertionError("Polite command");
  if(!"next".equals(VoiceCommand.parse("Cambia a la siguiente canción")))throw new AssertionError("Next track");
  if(!"favorite".equals(VoiceCommand.parse("Puedes poner alguna de mis favoritas en Spotify")))throw new AssertionError("Favorites");
  if(!"amoled".equals(VoiceCommand.parse("Activa modo AMOLED")))throw new AssertionError("AMOLED");
  if(!"nowplaying".equals(VoiceCommand.parse("¿Qué canción está sonando?")))throw new AssertionError("Now playing");
  if(!"".equals(VoiceCommand.parse("No quiero que bajes el volumen")))throw new AssertionError("Negative");
  if(!"".equals(VoiceCommand.parse("Baja el volumen y pausa Spotify")))throw new AssertionError("Compound");
  System.out.println("Voice command tests passed");
 }
}
