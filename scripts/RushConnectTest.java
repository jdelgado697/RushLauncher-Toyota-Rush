package cl.rush.launcher;
import java.io.*;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

public final class RushConnectTest {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    private static void coord(String input,double lat,double lon){
        RushConnectDestination d=RushConnectDestination.parse(input);
        check(d!=null&&d.coordinates()&&Math.abs(d.lat-lat)<1e-7&&Math.abs(d.lon-lon)<1e-7,"coordinates: "+input);
    }
    private static String req(RushConnectServer s,String host,String auth,String origin,String body)throws Exception{
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        String h="POST /api/destination HTTP/1.1\r\nHost: "+host+"\r\nContent-Type: application/json\r\nContent-Length: "+bytes.length+"\r\n"+(auth==null?"":"Authorization: "+auth+"\r\n")+(origin==null?"":"Origin: "+origin+"\r\n")+"\r\n";
        ByteArrayOutputStream all=new ByteArrayOutputStream();all.write(h.getBytes(StandardCharsets.US_ASCII));all.write(bytes);
        ByteArrayOutputStream out=new ByteArrayOutputStream();s.handle(new ByteArrayInputStream(all.toByteArray()),out);return out.toString("UTF-8");
    }
    public static void main(String[] args)throws Exception{
        coord("-39.285,-72.225",-39.285,-72.225);
        coord("https://maps.google.com/?q=-39.285%2C-72.225",-39.285,-72.225);
        coord("https://www.google.com/maps/dir/?api=1&origin=-33,-70&destination=-39.285,-72.225",-39.285,-72.225);
        coord("https://www.google.com/maps/place/Villarrica/@-33,-70,13z/data=!3d-39.285!4d-72.225",-39.285,-72.225);
        coord("https://maps.apple.com/place?coordinate=-39.285,-72.225&name=Villarrica",-39.285,-72.225);
        coord("https://maps.apple.com/?daddr=-39.285,-72.225",-39.285,-72.225);
        coord("https://waze.com/ul?ll=-39.285%2C-72.225&navigate=yes",-39.285,-72.225);
        coord("Ubicación compartida https://maps.google.com/?q=-39.285,-72.225",-39.285,-72.225);
        coord("geo:0,0?q=-39.285,-72.225(Villarrica)",-39.285,-72.225);
        check(!RushConnectDestination.parse("Av. Pedro de Valdivia 200, Temuco").coordinates(),"address must require search");
        check(RushConnectDestination.parse("https://maps.app.goo.gl/abcd").shortUrl!=null,"short link requires constrained resolution");
        check(RushConnectDestination.parse("https://www.google.com/maps/@-33,-70,14z")==null,"camera not destination");
        check(RushConnectDestination.parse("https://maps.apple.com/?ll=-33,-70")==null,"camera not destination");
        check(RushConnectDestination.parse("https://www.google.com/maps/dir/?api=1&origin=-33,-70")==null,"origin not destination");
        check(RushConnectDestination.parse("https://maps.app.goo.gl.evil.com/x")==null,"untrusted host");
        check(RushConnectDestination.parse("https://maps.app.goo.gl@192.168.1.1/x")==null,"userinfo");
        check(RushConnectDestination.parse("http://192.168.1.1/")==null,"no local SSRF");
        check(RushConnectDestination.parse("100,200")==null,"invalid coords");
        check(RushConnectDestination.parse("https://waze.com/ul?ll=100,200")==null,"invalid waze coords");
        check(RushConnectDestination.parse("https://maps.google.com/?q=-33,-70 https://maps.google.com/?q=-39,-72")==null,"multiple ambiguous locations");
        check(RushConnectDestination.sameSubnet(new byte[]{(byte)192,(byte)168,1,10},new byte[]{(byte)192,(byte)168,1,80},24),"private peer");
        check(!RushConnectDestination.sameSubnet(new byte[]{(byte)192,(byte)168,1,10},new byte[]{(byte)192,(byte)168,2,80},24),"outside subnet");
        check(!RushConnectDestination.privateIPv4(new byte[]{8,8,8,8}),"not public");
        RushConnectInbox box=new RushConnectInbox();RushConnectDestination d=RushConnectDestination.parse("Villarrica");
        RushConnectInbox.Item first=box.offer(d,100);check(first!=null&&box.offer(d,101)==null,"one proposal");
        check(box.take("wrong",102)==null&&box.peek(103)==first,"wrong id cannot consume");
        check(box.take(first.id,104)==first&&box.peek(105)==null,"confirmation consumes once");
        check(box.offer(d,200)!=null&&box.peek(200+RushConnectInbox.TTL_MS)==null,"expires");
        String token="a".repeat(64),host="192.168.1.2:8765",auth="Bearer "+token;
        AtomicReference<RushConnectDestination> got=new AtomicReference<>();
        RushConnectServer server=new RushConnectServer(InetAddress.getByName("192.168.1.2"),24,token,"<html>Rush</html>",item->{got.set(item);return true;});
        check(req(server,host,null,null,"{\"text\":\"Villarrica\"}").startsWith("HTTP/1.1 401"),"missing auth");
        check(req(server,host,"Bearer wrong",null,"{\"text\":\"Villarrica\"}").startsWith("HTTP/1.1 401"),"bad auth");
        check(req(server,"example.com",auth,null,"{\"text\":\"Villarrica\"}").startsWith("HTTP/1.1 403"),"DNS rebinding");
        check(req(server,host,auth,"https://example.com","{\"text\":\"Villarrica\"}").startsWith("HTTP/1.1 403"),"cross origin");
        check(req(server,host,auth,null,"{\"text\":\"https://evil.com/\"}").startsWith("HTTP/1.1 422"),"unknown link");
        check(req(server,host,auth,null,"{\"text\":\""+"x".repeat(4200)+"\"}").startsWith("HTTP/1.1 413"),"payload cap");
        check(got.get()==null,"no unauthorized proposal");
        check(req(server,host,auth,"http://"+host,"{\"lat\":-39.285,\"lon\":-72.225,\"name\":\"Villarrica\"}").startsWith("HTTP/1.1 202"),"authorized numeric coords");
        check(got.get()!=null&&got.get().coordinates(),"server yields proposal");
        check(req(server,host,auth,null,"{\"text\":\"Temuco\"}").startsWith("HTTP/1.1 429"),"rate limited");
        server.close();check(req(server,host,auth,null,"{\"text\":\"Temuco\"}").startsWith("HTTP/1.1 503"),"closed server");
        check("connectaccept".equals(VoiceCommand.parse("Odín, acepta destino recibido"))&&VoiceCommand.requiresStop("connectaccept"),"exact parked voice action");
        check(!"connectaccept".equals(VoiceCommand.parse("no acepta destino recibido")),"negated command rejected");
        System.out.println("Rush Connect destination, inbox, authorization, subnet and HTTP tests passed");
    }
}