package cl.rush.launcher;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
public class RushHumanVoicePackTest {
 static void check(boolean x){if(!x)throw new AssertionError();}
 static byte[] wav()throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);d.writeBytes("RIFF");d.writeInt(Integer.reverseBytes(32036));d.writeBytes("WAVEfmt ");d.writeInt(Integer.reverseBytes(16));d.writeShort(Short.reverseBytes((short)1));d.writeShort(Short.reverseBytes((short)1));d.writeInt(Integer.reverseBytes(16000));d.writeInt(Integer.reverseBytes(32000));d.writeShort(Short.reverseBytes((short)2));d.writeShort(Short.reverseBytes((short)16));d.writeBytes("data");d.writeInt(Integer.reverseBytes(32000));d.write(new byte[32000]);return b.toByteArray();}
 static byte[] zip(int mode)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(b)){for(String name:RushHumanVoicePack.names()){z.putNextEntry(new ZipEntry(mode==1?"../"+name:name));z.write(mode==2?new byte[10]:wav());z.closeEntry();if(mode==3)break;}}return b.toByteArray();}
 public static void main(String[] args)throws Exception{File root=Files.createTempDirectory("rush-human-test").toFile();check(RushHumanVoicePack.names().size()==57);String id=RushHumanVoicePack.extract(new ByteArrayInputStream(zip(0)),root);check(RushHumanVoicePack.ready(root,id));check(RushHumanVoicePack.clip(root,id,"soon_left")!=null);check(RushHumanVoicePack.clip(root,id,"../../x")==null);for(int mode=1;mode<=3;mode++){boolean rejected=false;try{RushHumanVoicePack.extract(new ByteArrayInputStream(zip(mode)),root);}catch(IOException e){rejected=true;}check(rejected);check(root.list().length==1);check(RushHumanVoicePack.ready(root,id));}RushHumanVoicePack.remove(RushHumanVoicePack.folder(root,id));root.delete();System.out.println("Human voice pack: complete WAV import, path traversal, invalid audio and incomplete pack rejected");}
}
