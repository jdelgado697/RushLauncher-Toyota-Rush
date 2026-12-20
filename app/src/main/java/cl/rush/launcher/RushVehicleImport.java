package cl.rush.launcher;

import android.graphics.BitmapFactory;
import android.util.AtomicFile;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.Iterator;

/** Local, bounded GLB import. Refuses external resources and unsupported compressed content. */
final class RushVehicleImport {
    static final int MAX_BYTES=12*1024*1024, MAX_CHUNK=192*1024, MAX_TRIANGLES=150000;
    private final File file;
    RushVehicleImport(File dir){file=new File(dir,"rush-user-vehicle.glb");}
    static byte[] read(InputStream in) throws IOException {
        if(in==null)throw new IOException("Archivo no disponible");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[32768];
        for(int n;(n=in.read(buf))!=-1;){
            if(n==0)continue;
            if(out.size()+n>MAX_BYTES)throw new IOException("Máximo 12 MB");
            out.write(buf,0,n);
        }
        return out.toByteArray();
    }
    private static void require(boolean ok,String msg) throws IOException {if(!ok)throw new IOException(msg);}
    private static JSONArray arr(JSONObject x,String key){JSONArray a=x.optJSONArray(key);return a==null?new JSONArray():a;}
    private static long end(JSONObject o,String offset,String length) throws JSONException {
        return (long)o.optInt(offset,0)+o.getInt(length);
    }
    static void validate(byte[] bytes) throws Exception {
        require(bytes.length>=28&&bytes.length<=MAX_BYTES,"GLB demasiado grande o incompleto");
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        require(b.getInt()==0x46546c67&&b.getInt()==2&&b.getInt()==bytes.length,"Se requiere GLB 2.0");
        int jl=b.getInt();
        require(jl>=2&&jl<=512*1024&&jl%4==0&&jl<=b.remaining()-12&&b.getInt()==0x4e4f534a,"Cabecera GLB inválida");
        byte[] json=new byte[jl];b.get(json);
        JSONObject j=new JSONObject(new String(json,StandardCharsets.UTF_8).trim());
        int bin=b.getInt();
        require(bin>=0&&bin%4==0&&b.getInt()==0x004e4942&&bin==b.remaining(),"Datos GLB inválidos");
        int start=b.position();
        require("2.0".equals(j.getJSONObject("asset").getString("version")),"Versión no admitida");
        inspect(j,0);
        JSONArray buffers=arr(j,"buffers"),views=arr(j,"bufferViews"),access=arr(j,"accessors"),meshes=arr(j,"meshes"),nodes=arr(j,"nodes"),images=arr(j,"images");
        require(buffers.length()==1&&!buffers.getJSONObject(0).has("uri")&&buffers.getJSONObject(0).getInt("byteLength")<=bin&&buffers.getJSONObject(0).getInt("byteLength")>=bin-3,"GLB debe ser autónomo");
        require(views.length()<=512&&access.length()<=512&&meshes.length()>0&&meshes.length()<=64&&nodes.length()<=128&&images.length()<=16&&arr(j,"materials").length()<=64&&arr(j,"textures").length()<=32,"Modelo excesivamente complejo");
        require(arr(j,"animations").length()==0&&arr(j,"skins").length()==0,"Exporta un modelo estático");
        JSONArray extensions=arr(j,"extensionsUsed");
        for(int i=0;i<extensions.length();i++)require("KHR_materials_unlit".equals(extensions.getString(i))||"KHR_texture_transform".equals(extensions.getString(i)),"Exporta sin compresión Draco, KTX2 ni extensiones avanzadas");
        JSONArray required=arr(j,"extensionsRequired");
        for(int i=0;i<required.length();i++)require("KHR_materials_unlit".equals(required.getString(i))||"KHR_texture_transform".equals(required.getString(i)),"Extensión GLB no admitida");
        for(int i=0;i<views.length();i++){
            JSONObject v=views.getJSONObject(i);
            require(v.getInt("buffer")==0&&v.optInt("byteOffset",0)>=0&&v.getInt("byteLength")>0&&end(v,"byteOffset","byteLength")<=bin,"Buffer inválido");
        }
        for(int i=0;i<access.length();i++){
            JSONObject a=access.getJSONObject(i);
            require(!a.has("sparse")&&a.has("bufferView")&&a.getInt("count")>0&&a.getInt("count")<=MAX_TRIANGLES*3,"Accesor inválido");
            JSONObject v=views.getJSONObject(a.getInt("bufferView"));
            int components;
            switch(a.getString("type")){case "SCALAR":components=1;break;case "VEC2":components=2;break;case "VEC3":components=3;break;case "VEC4":components=4;break;default:throw new IOException("Accesor no admitido");}
            int component;
            switch(a.getInt("componentType")){case 5120:case 5121:component=1;break;case 5122:case 5123:component=2;break;case 5125:case 5126:component=4;break;default:throw new IOException("Tipo de dato no admitido");}
            int size=component*components,stride=v.optInt("byteStride",size),off=a.optInt("byteOffset",0);
            require(off>=0&&stride>=size&&stride<=252&&off+(long)(a.getInt("count")-1)*stride+size<=v.getInt("byteLength"),"Accesor fuera del buffer");
        }
        long pixels=0;
        for(int i=0;i<images.length();i++){
            JSONObject image=images.getJSONObject(i);
            require(!image.has("uri")&&image.has("bufferView"),"Texturas deben estar dentro del GLB");
            String mime=image.getString("mimeType");
            require("image/jpeg".equals(mime)||"image/png".equals(mime),"Usa texturas JPEG o PNG");
            JSONObject view=views.getJSONObject(image.getInt("bufferView"));
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,start+view.optInt("byteOffset",0),view.getInt("byteLength"),o);
            require(o.outWidth>0&&o.outHeight>0&&o.outWidth<=2048&&o.outHeight<=2048&&mime.equals(o.outMimeType),"Textura inválida o mayor que 2048px");
            pixels+=(long)o.outWidth*o.outHeight;
        }
        require(pixels<=12000000,"Reduce el total de texturas");
        long[] tris=new long[meshes.length()];long meshTotal=0;
        for(int i=0;i<meshes.length();i++){
            JSONArray primitives=meshes.getJSONObject(i).getJSONArray("primitives");
            require(primitives.length()>0&&primitives.length()<=64,"Malla inválida");
            for(int k=0;k<primitives.length();k++){
                JSONObject p=primitives.getJSONObject(k);
                require(p.optInt("mode",4)==4&&!p.has("targets"),"Usa triángulos estáticos");
                JSONObject pos=access.getJSONObject(p.getJSONObject("attributes").getInt("POSITION"));
                require("VEC3".equals(pos.getString("type"))&&pos.getInt("componentType")==5126,"Posiciones inválidas");
                int count=pos.getInt("count");
                if(p.has("indices")){
                    JSONObject index=access.getJSONObject(p.getInt("indices"));
                    int type=index.getInt("componentType");
                    require("SCALAR".equals(index.getString("type"))&&(type==5121||type==5123||type==5125),"Índices inválidos");
                    count=index.getInt("count");
                }
                require(count%3==0,"Triángulos inválidos");
                tris[i]+=count/3;meshTotal+=count/3;
            }
        }
        require(meshTotal<=MAX_TRIANGLES,"Máximo 150.000 triángulos de geometría");
        // Reject repeated/cyclic node references; count rendered instances, not only unique meshes.
        JSONArray scenes=j.getJSONArray("scenes");require(scenes.length()==1,"Exporta una sola escena");
        long total=0;
        Set<Integer> seen=new HashSet<>();
        JSONArray roots=scenes.getJSONObject(0).getJSONArray("nodes");
        for(int i=0;i<roots.length();i++)total+=nodeTriangles(nodes,tris,roots.getInt(i),seen,0);
        require(total>0&&total<=MAX_TRIANGLES,"Máximo 150.000 triángulos visibles");
    }
    private static void inspect(Object value,int depth)throws Exception{
        require(depth<40,"JSON demasiado profundo");
        if(value instanceof JSONObject){
            JSONObject o=(JSONObject)value;
            require(!o.has("uri"),"El GLB no puede referenciar archivos externos");
            JSONObject ext=o.optJSONObject("extensions");
            if(ext!=null)for(Iterator<String> p=ext.keys();p.hasNext();){
                String k=p.next();
                require("KHR_materials_unlit".equals(k)||"KHR_texture_transform".equals(k),"Extensión GLB no admitida");
            }
            for(Iterator<String> p=o.keys();p.hasNext();)inspect(o.get(p.next()),depth+1);
        }else if(value instanceof JSONArray){
            JSONArray a=(JSONArray)value;
            for(int i=0;i<a.length();i++)inspect(a.get(i),depth+1);
        }
    }
    private static long nodeTriangles(JSONArray nodes,long[] tris,int idx,Set<Integer> seen,int depth)throws Exception{
        require(idx>=0&&idx<nodes.length()&&depth<32&&seen.add(idx),"Jerarquía GLB inválida");
        JSONObject n=nodes.getJSONObject(idx);long t=0;
        if(n.has("mesh"))t=tris[n.getInt("mesh")];
        JSONArray children=arr(n,"children");
        for(int i=0;i<children.length();i++)t+=nodeTriangles(nodes,tris,children.getInt(i),seen,depth+1);
        return t;
    }
    synchronized void save(byte[] bytes)throws IOException{
        AtomicFile atomic=new AtomicFile(file);
        FileOutputStream out=null;
        try{out=atomic.startWrite();out.write(bytes);atomic.finishWrite(out);}
        catch(IOException e){if(out!=null)atomic.failWrite(out);throw e;}
    }
    synchronized String info(){
        long length=file.length();
        return length>=28&&length<=MAX_BYTES?length+":"+file.lastModified():"";
    }
    synchronized String chunk(String revision,int offset){
        String current=info();
        if(current.isEmpty()||!current.equals(revision)||offset<0||offset>=file.length())return "";
        try(RandomAccessFile r=new RandomAccessFile(file,"r")){
            byte[] bytes=new byte[(int)Math.min(MAX_CHUNK,r.length()-offset)];
            r.seek(offset);r.readFully(bytes);return Base64.encodeToString(bytes,Base64.NO_WRAP);
        }catch(IOException e){return "";}
    }
    synchronized void erase(){new AtomicFile(file).delete();}
}
