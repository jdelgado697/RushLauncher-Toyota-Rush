package cl.rush.launcher;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only explicit destination fields; never navigate to the camera center or route origin. */
final class RushConnectDestination {
    private static final Pattern COORD=Pattern.compile("^\\s*([+-]?\\d{1,3}(?:\\.\\d+)?)\\s*,\\s*([+-]?\\d{1,3}(?:\\.\\d+)?)\\s*$");
    private static final Pattern LINK=Pattern.compile("(?i)https://[^\\s<>\"']+");
    private static final Pattern PIN=Pattern.compile("!3d([+-]?\\d+(?:\\.\\d+)?)!4d([+-]?\\d+(?:\\.\\d+)?)");
    final Double lat,lon;
    final String label,source,shortUrl;
    private RushConnectDestination(Double a,Double b,String l,String s,String u){lat=a;lon=b;label=l;source=s;shortUrl=u;}
    boolean coordinates(){return lat!=null&&lon!=null;}
    static String clean(String s,int max){
        if(s==null)return "";
        String t=s.replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").replaceAll("\\s+"," ").trim();
        return t.length()>max?t.substring(0,max):t;
    }
    static RushConnectDestination coordinate(String raw,String label,String source){
        Matcher m=COORD.matcher(raw==null?"":raw);
        if(!m.matches())return null;
        try{
            double a=Double.parseDouble(m.group(1)),b=Double.parseDouble(m.group(2));
            if(!Double.isFinite(a)||!Double.isFinite(b)||Math.abs(a)>90||Math.abs(b)>180||(a==0&&b==0))return null;
            String name=clean(label,100);
            if(name.isEmpty()||COORD.matcher(name).matches())name=String.format(Locale.ROOT,"%.6f, %.6f",a,b);
            return new RushConnectDestination(a,b,name,source,null);
        }catch(RuntimeException ex){return null;}
    }
    static RushConnectDestination text(String raw,String source){
        String value=clean(raw,101);
        if(value.length()<3||value.length()>100||value.contains("://")||COORD.matcher(value).matches())return null;
        return new RushConnectDestination(null,null,value,source,null);
    }
    private static String decode(String s){try{return URLDecoder.decode(s,StandardCharsets.UTF_8.name());}catch(Exception ex){return "";}}
    private static String query(URI u,String... keys){
        String raw=u.getRawQuery();if(raw==null&&"geo".equalsIgnoreCase(u.getScheme())){String sp=u.getRawSchemeSpecificPart();int at=sp.indexOf('?');if(at>=0)raw=sp.substring(at+1);}
        if(raw==null)return "";
        for(String key:keys)for(String part:raw.split("&")){int cut=part.indexOf('=');if(cut>=0&&key.equalsIgnoreCase(decode(part.substring(0,cut))))return decode(part.substring(cut+1));}
        return "";
    }
    static boolean trustedUrl(URI u){
        if(u==null||!"https".equalsIgnoreCase(u.getScheme())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)||u.getHost()==null)return false;
        String h=u.getHost().toLowerCase(Locale.ROOT),path=u.getPath()==null?"":u.getPath();
        if(h.equals("maps.app.goo.gl")||h.equals("maps.apple.com"))return true;
        if(h.equals("goo.gl"))return path.startsWith("/maps/");
        if(h.equals("google.com")||h.equals("www.google.com")||h.equals("maps.google.com")||h.equals("www.google.cl")||h.equals("maps.google.cl")||h.equals("google.cl"))return path.equals("/maps")||path.startsWith("/maps/")||(h.startsWith("maps.")&&(path.isEmpty()||path.equals("/")));
        return (h.equals("waze.com")||h.equals("www.waze.com")||h.equals("ul.waze.com"))&&(path.equals("/ul")||path.startsWith("/ul/")||path.isEmpty()||path.equals("/"));
    }
    private static RushConnectDestination choice(String raw,String source){
        if(raw==null||raw.trim().isEmpty())return null;
        RushConnectDestination c=coordinate(raw,"",source);
        return c!=null?c:text(raw,source);
    }
    static RushConnectDestination parse(String raw){
        if(raw==null||raw.length()>3072)return null;
        String value=raw.trim();if(value.isEmpty())return null;
        RushConnectDestination c=coordinate(value,"","Coordenadas");if(c!=null)return c;
        if(value.regionMatches(true,0,"geo:",0,4)){
            try{
                URI u=URI.create(value);String q=query(u,"q");if(!q.isEmpty()){
                    Matcher mm=Pattern.compile("^([+-]?\\d+(?:\\.\\d+)?,\\s*[+-]?\\d+(?:\\.\\d+)?)(?:\\s*\\(([^)]*)\\))?$").matcher(q.trim());
                    if(mm.matches())return coordinate(mm.group(1),mm.group(2),"Ubicación");
                    return choice(q,"Ubicación");
                }
                return coordinate(u.getSchemeSpecificPart().split("[?;]",2)[0],"","Ubicación");
            }catch(RuntimeException ex){return null;}
        }
        Matcher link=LINK.matcher(value);
        if(!link.find())return value.contains("://")||value.startsWith("http:")?null:text(value,"Dirección");
        String url=link.group().replaceFirst("[.,)\\]]+$","");
        if(link.find())return null;
        try{
            URI u=URI.create(url);if(!trustedUrl(u))return null;
            String h=u.getHost().toLowerCase(Locale.ROOT),path=u.getRawPath()==null?"":u.getRawPath();
            if(h.equals("maps.app.goo.gl")||h.equals("goo.gl"))return new RushConnectDestination(null,null,"","Google Maps",url);
            if(h.equals("maps.apple.com")){
                String direct=query(u,"destination","daddr");if(!direct.isEmpty())return choice(direct,"Apple Maps");
                String label=query(u,"q","name","address");
                String ll=query(u,"coordinate");if(ll.isEmpty()&&!label.isEmpty())ll=query(u,"ll");c=coordinate(ll,label,"Apple Maps");if(c!=null)return c;
                if(!label.isEmpty())return choice(label,"Apple Maps");
                // Modern opaque Apple place links may redirect, but never use viewport parameters.
                if(path.startsWith("/p/")||path.startsWith("/place"))return new RushConnectDestination(null,null,"","Apple Maps",url);
                return null;
            }
            if(h.endsWith("waze.com")){
                c=coordinate(query(u,"ll"),query(u,"q"),"Waze");if(c!=null)return c;
                return choice(query(u,"q"),"Waze");
            }
            String target=query(u,"destination","daddr","query","q");
            if(!target.isEmpty())return choice(target,"Google Maps");
            // A Maps place URL can contain the pin after !3d/!4d; @ is the camera, not the pin.
            if(path.startsWith("/maps/place/")){
                String slug=path.substring("/maps/place/".length()).split("/",2)[0];
                String name=decode(slug);
                Matcher pin=PIN.matcher(path);if(pin.find()){
                    String coords=pin.group(1)+","+pin.group(2);
                    if(!pin.find())return coordinate(coords,name,"Google Maps");
                }
                return choice(name,"Google Maps");
            }
            return null;
        }catch(RuntimeException ex){return null;}
    }
    static boolean privateIPv4(byte[] a){
        if(a==null||a.length!=4)return false;int x=a[0]&255,y=a[1]&255;
        return x==10||(x==172&&y>=16&&y<=31)||(x==192&&y==168);
    }
    static boolean sameSubnet(byte[] a,byte[] b,int prefix){
        if(!privateIPv4(a)||!privateIPv4(b)||prefix<8||prefix>30)return false;
        for(int i=0;i<4;i++){int bits=Math.max(0,Math.min(8,prefix-i*8));int mask=bits==0?0:(255<<(8-bits))&255;if(((a[i]^b[i])&mask)!=0)return false;}
        return true;
    }
}