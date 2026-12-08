package cl.rush.launcher;
import java.io.*;import java.nio.file.*;import java.util.zip.*;
public class RushWazePackTest{
 static void check(boolean x){if(!x)throw new AssertionError();}
 static byte[] zip(boolean bad)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(b)){for(String name:RushWazePack.REQUIRED){z.putNextEntry(new ZipEntry((bad?"../":"audio/")+name));z.write(new byte[200]);z.closeEntry();}}return b.toByteArray();}
 public static void main(String[] args)throws Exception{File root=Files.createTempDirectory("rush-waze").toFile();String id=RushWazePack.extract(new ByteArrayInputStream(zip(false)),root);check(RushWazePack.ready(root,id));check(RushWazePack.clip(root,id,"TurnLeft.mp3")!=null);boolean rejected=false;try{RushWazePack.extract(new ByteArrayInputStream(zip(true)),root);}catch(IOException e){rejected=true;}check(rejected);check(root.list().length==1);check(RushWazePack.action("roundabout","right")==null);check("TurnLeft.mp3".equals(RushWazePack.action("turn","left")));check("KeepRight.mp3".equals(RushWazePack.action("fork","right")));check(RushWazePack.distance(300)==null);check("200meters.mp3".equals(RushWazePack.distance(210)));RushHumanVoicePack.remove(RushHumanVoicePack.folder(root,id));root.delete();System.out.println("Waze pack archive and safe maneuver mapping passed");}
}
