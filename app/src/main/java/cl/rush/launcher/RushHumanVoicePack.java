package cl.rush.launcher;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Local, user-authorized recordings. No executable metadata, downloads or synthesis. */
final class RushHumanVoicePack {
    static final int MAX_CLIP=1200000,MAX_TOTAL=64*1024*1024;
    static Set<String> names(){
        Set<String> keys=new LinkedHashSet<>();
        for(String t:new String[]{"soon","d100","d200","d300","d400","d500"})
            for(String a:new String[]{"left","right","keep_left","keep_right","straight","roundabout","uturn","approach","follow"})keys.add("rushvoice_"+t+"_"+a+".wav");
        for(String k:new String[]{"start","arrived","test"})keys.add("rushvoice_"+k+".wav");
        return keys;
    }
    static File folder(File root,String id){return id!=null&&id.matches("voice-[0-9a-f]{32}")?new File(root,id):null;}
    static File clip(File root,String id,String key){
        File dir=folder(root,id);String name="rushvoice_"+key+".wav";
        if(dir==null||!names().contains(name))return null;
        File file=new File(dir,name);return file.isFile()?file:null;
    }
    static boolean ready(File root,String id){
        File dir=folder(root,id);if(dir==null||!dir.isDirectory())return false;
        for(String name:names())if(!new File(dir,name).isFile())return false;
        return true;
    }
    static void remove(File f){if(f==null)return;File[] items=f.listFiles();if(items!=null)for(File item:items)item.delete();f.delete();}
    private static long u32(RandomAccessFile r)throws IOException{return Integer.toUnsignedLong(Integer.reverseBytes(r.readInt()));}
    private static int u16(RandomAccessFile r)throws IOException{return Short.toUnsignedInt(Short.reverseBytes(r.readShort()));}
    static void validate(File f)throws IOException{
        try(RandomAccessFile r=new RandomAccessFile(f,"r")){
            if(r.length()<44||r.length()>MAX_CLIP||r.readInt()!=0x52494646)throw new IOException("WAV inválido");
            if(u32(r)+8!=r.length()||r.readInt()!=0x57415645)throw new IOException("RIFF inválido");
            int rate=0;long data=-1;boolean fmt=false;
            while(r.getFilePointer()+8<=r.length()){
                int tag=r.readInt();long len=u32(r),start=r.getFilePointer(),end=start+len+(len&1);
                if(end>r.length())throw new IOException("WAV truncado");
                if(tag==0x666d7420){
                    if(fmt||len<16)throw new IOException("Formato WAV");
                    int codec=u16(r),channels=u16(r);long hz=u32(r),bytes=u32(r);int align=u16(r),bits=u16(r);
                    if(codec!=1||channels!=1||bits!=16||hz<16000||hz>48000||align!=2||bytes!=hz*2)throw new IOException("Usa WAV PCM mono 16 bits, 16–48 kHz");
                    rate=(int)hz;fmt=true;
                }else if(tag==0x64617461){if(data>=0)throw new IOException("Datos duplicados");data=len;}
                r.seek(end);
            }
            if(r.getFilePointer()!=r.length()||!fmt||data<rate*.4||data>rate*2L*10||data%2!=0)throw new IOException("Duración de clip fuera de 0,2–10 s");
        }
    }
    static String extract(InputStream input,File root)throws IOException{
        if(input==null)throw new IOException("Archivo no disponible");
        if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Sin almacenamiento");
        String id="voice-"+UUID.randomUUID().toString().replace("-","");
        File dir=folder(root,id);if(!dir.mkdir())throw new IOException("Sin espacio");
        boolean complete=false;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(input))){
            Set<String> missing=names();byte[] buf=new byte[8192];long total=0;ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                String name=entry.getName();
                if(entry.isDirectory()||!missing.remove(name))throw new IOException("Archivo extra, duplicado o nombre inválido: solo 57 WAV en raíz");
                File out=new File(dir,name);int n;long size=0;
                try(OutputStream stream=new FileOutputStream(out)){
                    while((n=zip.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();size+=n;total+=n;if(size>MAX_CLIP||total>MAX_TOTAL)throw new IOException("Paquete demasiado grande");stream.write(buf,0,n);}
                }
                validate(out);zip.closeEntry();
            }
            if(!missing.isEmpty())throw new IOException("Faltan "+missing.size()+" locuciones de 57");
            complete=true;return id;
        }finally{if(!complete)remove(dir);}
    }
}
