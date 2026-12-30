package cl.rush.launcher;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Bound exclusively to a private on-link interface; no remote cloud, CORS, or route execution. */
final class RushConnectServer implements AutoCloseable {
    static final int PORT=8765, MAX_BODY=4096;
    interface Receiver { boolean offer(RushConnectDestination d); }
    final String ip,token;
    final int prefix;
    private final InetAddress address;
    private final byte[] page;
    private final Receiver receiver;
    private volatile boolean closed,ready;
    private volatile ServerSocket server;
    private volatile Socket current;
    private volatile String error="";
    private long lastAccepted=0;
    RushConnectServer(InetAddress a,int prefix,String token,String html,Receiver r){
        if(!RushConnectDestination.privateIPv4(a.getAddress())||prefix<8||prefix>30||!token.matches("[0-9a-f]{64}"))throw new IllegalArgumentException();
        address=a;ip=a.getHostAddress();this.prefix=prefix;this.token=token;page=html.getBytes(StandardCharsets.UTF_8);receiver=r;
    }
    String base(){return "http://"+ip+":"+PORT;}
    boolean ready(){return ready&&!closed;}
    String error(){return error;}
    void start(){Thread t=new Thread(this::serve,"rush-connect-lan");t.setDaemon(true);t.start();}
    private void serve(){
        try(ServerSocket listener=new ServerSocket()){
            server=listener;if(closed)return;listener.setReuseAddress(true);listener.bind(new InetSocketAddress(address,PORT),4);listener.setSoTimeout(1000);ready=true;
            while(!closed){
                try(Socket client=listener.accept()){
                    current=client;
                    if(closed||!RushConnectDestination.sameSubnet(address.getAddress(),client.getInetAddress().getAddress(),prefix))continue;
                    client.setSoTimeout(1800);
                    long end=System.nanoTime()+3500000000L;
                    InputStream raw=client.getInputStream();
                    InputStream bounded=new FilterInputStream(raw){
                        @Override public int read()throws IOException{if(System.nanoTime()>end)throw new SocketTimeoutException();return super.read();}
                        @Override public int read(byte[] b,int off,int len)throws IOException{if(System.nanoTime()>end)throw new SocketTimeoutException();return super.read(b,off,len);}
                    };
                    handle(bounded,client.getOutputStream());
                }catch(SocketTimeoutException ignored){}catch(IOException ignored){}finally{current=null;}
            }
        }catch(IOException|RuntimeException ex){if(!closed)error="Puerto local no disponible. Revisa la red y pulsa Reintentar.";}
        finally{ready=false;server=null;}
    }
    private static String line(InputStream in,int max)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        while(b.size()<=max){int c=in.read();if(c<0)throw new EOFException();if(c=='\r'){if(in.read()!='\n')throw new IOException("line");return b.toString("US-ASCII");}if(c<32||c>126)throw new IOException("line");b.write(c);}
        throw new IOException("line");
    }
    private static void response(OutputStream out,int code,String type,byte[] data)throws IOException{
        String reason=code==200?"OK":code==202?"Accepted":code==400?"Bad Request":code==401?"Unauthorized":code==403?"Forbidden":code==404?"Not Found":code==409?"Conflict":code==413?"Payload Too Large":code==422?"Unprocessable Content":code==429?"Too Many Requests":"Service Unavailable";
        String h="HTTP/1.1 "+code+" "+reason+"\r\nContent-Type: "+type+"; charset=utf-8\r\nContent-Length: "+data.length+"\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: DENY\r\nContent-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n\r\n";
        out.write(h.getBytes(StandardCharsets.US_ASCII));out.write(data);out.flush();
    }
    private static void json(OutputStream out,int code,String msg)throws IOException{
        String data="{\"message\":"+JSONObject.quote(msg)+",\"received\":"+(code==202)+"}";
        response(out,code,"application/json",data.getBytes(StandardCharsets.UTF_8));
    }
    private boolean authorized(String value){return value!=null&&MessageDigest.isEqual(("Bearer "+token).getBytes(StandardCharsets.UTF_8),value.getBytes(StandardCharsets.UTF_8));}
    // Package-visible for hermetic protocol tests; no network needed for long links.
    void handle(InputStream input,OutputStream output)throws IOException{
        try{
            String[] start=line(input,256).split(" ",-1);
            if(start.length!=3||!"HTTP/1.1".equals(start[2])){json(output,400,"Solicitud inválida.");return;}
            Map<String,String> headers=new HashMap<>();int total=0;
            for(int i=0;;i++){String l=line(input,2048);total+=l.length();if(i>24||total>8192){json(output,400,"Cabeceras demasiado grandes.");return;}if(l.isEmpty())break;
                int n=l.indexOf(':');if(n<1){json(output,400,"Solicitud inválida.");return;}
                String k=l.substring(0,n).toLowerCase(Locale.ROOT);if(!k.matches("[a-z0-9-]+")||headers.put(k,l.substring(n+1).trim())!=null){json(output,400,"Cabecera inválida.");return;}
            }
            String host=headers.get("host");
            if(!(ip+":"+PORT).equals(host)){json(output,403,"Usa la dirección local que muestra Rush.");return;}
            if(headers.containsKey("transfer-encoding")||headers.containsKey("expect")){json(output,400,"Formato no admitido.");return;}
            if("GET".equals(start[0])&&"/".equals(start[1])){
                response(output,200,"text/html",page);return;
            }
            if(!"POST".equals(start[0])||!"/api/destination".equals(start[1])){json(output,404,"Ruta no disponible.");return;}
            String origin=headers.get("origin");if(origin!=null&&!base().equals(origin)){json(output,403,"Origen no permitido.");return;}
            if(!authorized(headers.get("authorization"))){json(output,401,"Vincula el teléfono con el QR vigente.");return;}
            if(closed){json(output,503,"Rush Connect está detenido.");return;}
            String type=headers.getOrDefault("content-type","");
            if(!type.split(";",2)[0].trim().equalsIgnoreCase("application/json")){json(output,400,"Envía JSON.");return;}
            String size=headers.getOrDefault("content-length","");
            if(!size.matches("[0-9]{1,5}")){json(output,400,"Longitud inválida.");return;}
            int n=Integer.parseInt(size);
            if(n<2||n>MAX_BODY){json(output,413,"Destino demasiado largo.");return;}
            byte[] bytes=new byte[n];for(int at=0;at<n;){int got=input.read(bytes,at,n-at);if(got<0)throw new EOFException();at+=got;}
            long now=System.nanoTime()/1000000L;
            if(lastAccepted!=0&&now-lastAccepted<1500L){json(output,429,"Espera un momento antes de enviar otro destino.");return;}
            JSONObject data=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            RushConnectDestination d;
            if(data.has("lat")&&data.has("lon"))d=RushConnectDestination.coordinate(String.valueOf(data.get("lat"))+","+String.valueOf(data.get("lon")),data.optString("name",""),"Coordenadas");
            else d=data.opt("text") instanceof String?RushConnectDestination.parse((String)data.opt("text")):null;
            if(d!=null&&d.shortUrl!=null)d=expand(d.shortUrl);
            if(d==null||d.shortUrl!=null){json(output,422,"No encontré un destino inequívoco. Envía coordenadas, una dirección o el enlace completo del lugar.");return;}
            if(closed){json(output,503,"Rush Connect se detuvo.");return;}
            if(!receiver.offer(d)){json(output,409,"Ya hay un destino pendiente o Rush no está activo. Confírmalo o descártalo primero.");return;}
            lastAccepted=now;json(output,202,"Destino recibido en Rush. Confírmalo con el vehículo estacionado.");
        }catch(org.json.JSONException|IllegalArgumentException e){json(output,400,"Formato de destino inválido.");}
    }
    private static RushConnectDestination expand(String raw){
        try{
            URI uri=URI.create(raw);long end=System.nanoTime()+10000000000L;
            for(int i=0;i<4&&System.nanoTime()<end;i++){
                if(!RushConnectDestination.trustedUrl(uri))return null;
                RushConnectDestination known=RushConnectDestination.parse(uri.toString());
                if(known!=null&&known.shortUrl==null)return known;
                HttpsURLConnection http=(HttpsURLConnection)uri.toURL().openConnection();
                try{
                    http.setInstanceFollowRedirects(false);http.setConnectTimeout(2500);http.setReadTimeout(2500);
                    http.setRequestProperty("User-Agent","RushLauncher/11.3.6");
                    int code=http.getResponseCode();String next=http.getHeaderField("Location");
                    if(code<300||code>=400||next==null)return null;uri=uri.resolve(next);
                }finally{http.disconnect();}
            }
            RushConnectDestination finalDest=RushConnectDestination.trustedUrl(uri)?RushConnectDestination.parse(uri.toString()):null;
            return finalDest!=null&&finalDest.shortUrl==null?finalDest:null;
        }catch(Exception ex){return null;}
    }
    @Override public void close(){closed=true;ready=false;try{Socket c=current;if(c!=null)c.close();}catch(IOException ignored){}try{ServerSocket s=server;if(s!=null)s.close();}catch(IOException ignored){}}
}