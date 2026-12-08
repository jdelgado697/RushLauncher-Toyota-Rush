package cl.rush.launcher;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;

/** Reads public custom voice archives, never writes archive paths. */
final class RushWazePack {
 static final long MAX=24L*1024*1024;static final int CLIP=1024*1024;
 static final String[] REQUIRED={"TurnLeft.mp3","TurnRight.mp3","KeepLeft.mp3","KeepRight.mp3","Straight.mp3","Arrive.mp3","200meters.mp3","400meters.mp3"};
 static final Set<String> ALLOWED=new HashSet<>(Arrays.asList("200meters.mp3","400meters.mp3","800meters.mp3","1000meters.mp3","1500meters.mp3","TurnLeft.mp3","TurnRight.mp3","KeepLeft.mp3","KeepRight.mp3","Straight.mp3","Arrive.mp3","uturn.mp3","ExitLeft.mp3","ExitRight.mp3","StartDrive1.mp3"));
 static String catalog(String key){
  if("pamela".equals(key))return "16a785e7-6944-4a11-bb2b-4f98de329ce1";
  if("christina".equals(key))return "11d32e15-4ccf-49ad-a3eb-82c280a90210";
  return null;
 }
 static String basename(String path)throws IOException{
  if(path==null||path.length()>240||path.startsWith("/")||path.contains("\\")||path.contains(":"))throw new IOException("Ruta de archivo inválida");
  String[] parts=path.split("/");for(String p:parts)if(p.equals(".."))throw new IOException("Ruta de archivo inválida");
  return parts.length==0?"":parts[parts.length-1];
 }
 static void readFully(InputStream in,byte[] b,int n)throws IOException{int off=0;while(off<n){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();int r=in.read(b,off,n-off);if(r<0)throw new EOFException("Archivo truncado");off+=r;}}
 static long octal(byte[] b,int at,int len)throws IOException{String s=new String(b,at,len,StandardCharsets.US_ASCII).replace("\u0000","").trim();if(s.isEmpty())return 0;if(!s.matches("[0-7]+"))throw new IOException("Tar inválido");try{return Long.parseLong(s,8);}catch(NumberFormatException e){throw new IOException("Tar inválido");}}
 static String string(byte[] b,int at,int n){int end=at;while(end<at+n&&b[end]!=0)end++;return new String(b,at,end-at,StandardCharsets.UTF_8);}
 static void copy(InputStream in,File dest,long size)throws IOException{
  byte[] b=new byte[8192];try(OutputStream out=dest==null?null:new FileOutputStream(dest)){while(size>0){int n=(int)Math.min(b.length,size);readFully(in,b,n);if(out!=null)out.write(b,0,n);size-=n;}}
 }
 static void tar(InputStream in,File dir)throws IOException{
  byte[] head=new byte[512];long total=0;int count=0;Set<String> seen=new HashSet<>();
  while(true){readFully(in,head,512);boolean zero=true;for(byte b:head)if(b!=0){zero=false;break;}if(zero)break;
   if(++count>128)throw new IOException("Demasiados archivos");
   long check=0;for(int i=0;i<512;i++)check+=i>=148&&i<156?32:head[i]&255;
   if(check!=octal(head,148,8))throw new IOException("Checksum tar inválido");
   long size=octal(head,124,12);if(size<0||size>CLIP||total+size>MAX)throw new IOException("Archivo demasiado grande");total+=size;
   String name=basename(string(head,0,100));int type=head[156];if(type!=0&&type!='0'&&type!='5')throw new IOException("Tipo tar no admitido");
   File target=null;if(type!='5'&&ALLOWED.contains(name)){if(!seen.add(name))throw new IOException("MP3 duplicado");target=new File(dir,name);}
   copy(in,target,size);copy(in,null,(512-size%512)%512);
  }
 }
 static void zip(InputStream in,File dir)throws IOException{
  ZipInputStream z=new ZipInputStream(in);ZipEntry e;Set<String> seen=new HashSet<>();int count=0;long total=0;byte[] b=new byte[8192];
  while((e=z.getNextEntry())!=null){if(++count>128)throw new IOException("Demasiados archivos");String name=basename(e.getName());File target=null;
   if(!e.isDirectory()&&ALLOWED.contains(name)){if(!seen.add(name))throw new IOException("MP3 duplicado");target=new File(dir,name);}
   try(OutputStream out=target==null?null:new FileOutputStream(target)){int n;long size=0;while((n=z.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();size+=n;total+=n;if(size>CLIP||total>MAX)throw new IOException("Archivo demasiado grande");if(out!=null)out.write(b,0,n);}}z.closeEntry();
  }
 }
 static String extract(InputStream input,File root)throws IOException{
  if(input==null)throw new IOException("Archivo no disponible");if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Sin almacenamiento");
  String id="voice-"+UUID.randomUUID().toString().replace("-","");File dir=RushHumanVoicePack.folder(root,id);if(!dir.mkdir())throw new IOException("Sin espacio");
  boolean ok=false;try(BufferedInputStream in=new BufferedInputStream(input)){in.mark(4);int a=in.read(),b=in.read();in.reset();
   if(a==31&&b==139)try(GZIPInputStream gz=new GZIPInputStream(in)){tar(gz,dir);}
   else if(a=='P'&&b=='K')zip(in,dir);else throw new IOException("Formato esperado TAR.GZ o ZIP");
   if(!ready(root,id))throw new IOException("Faltan instrucciones esenciales Waze");ok=true;return id;
  }finally{if(!ok)RushHumanVoicePack.remove(dir);}
 }
 static boolean ready(File root,String id){File dir=RushHumanVoicePack.folder(root,id);if(dir==null||!dir.isDirectory())return false;for(String name:REQUIRED){File f=new File(dir,name);if(!f.isFile()||f.length()<128)return false;}return true;}
 static File clip(File root,String id,String name){File dir=RushHumanVoicePack.folder(root,id);if(dir==null||!ALLOWED.contains(name))return null;File f=new File(dir,name);return f.isFile()?f:null;}
 static String action(String t,String m){
  if("arrive".equals(t))return "Arrive.mp3";
  if("depart".equals(t))return "StartDrive1.mp3";
  if(t.contains("roundabout")||t.contains("rotary"))return null; // cannot infer exit number
  if("uturn".equals(t)||m.contains("uturn")||m.contains("u-turn"))return "uturn.mp3";
  if(t.contains("ramp")||t.equals("exit"))return m.contains("left")?"ExitLeft.mp3":m.contains("right")?"ExitRight.mp3":null;
  if(m.contains("left"))return m.contains("slight")||t.equals("fork")||t.equals("merge")?"KeepLeft.mp3":"TurnLeft.mp3";
  if(m.contains("right"))return m.contains("slight")||t.equals("fork")||t.equals("merge")?"KeepRight.mp3":"TurnRight.mp3";
  return m.equals("straight")?"Straight.mp3":null;
 }
 static String distance(double meters){
  if(!Double.isFinite(meters)||meters<0)return null;
  if(meters>=150&&meters<=250)return "200meters.mp3";
  if(meters>=350&&meters<=450)return "400meters.mp3";
  return null;
 }
}
