package cl.rush.launcher;

/** Conservative position admission; no extrapolation, no modification of measured speed. */
final class GpsPrecision {
    static final class Fix {
        final String source; final double lat,lon,accuracy,speed; final long at;
        Fix(String source,double lat,double lon,double accuracy,double speed,long at){
            this.source=source;this.lat=lat;this.lon=lon;this.accuracy=accuracy;this.speed=speed;this.at=at;
        }
    }
    static final class Decision {
        final boolean accepted; final String reason;
        Decision(boolean accepted,String reason){this.accepted=accepted;this.reason=reason;}
    }
    private Fix last,pending,stationaryAnchor;
    private long movingSince=-1;
    private boolean frozen=false;
    private long accepted,rejected;
    synchronized long accepted(){return accepted;}
    synchronized long rejected(){return rejected;}
    static double distance(Fix a,Fix b){
        double lat=Math.toRadians((a.lat+b.lat)*.5);
        double dl=((b.lon-a.lon+540)%360)-180;
        return Math.hypot((b.lat-a.lat)*111320,dl*111320*Math.cos(lat));
    }
    static boolean recentSample(long at,long now,long ttl){return at>0&&now>=at&&now-at<ttl;}
    static boolean valid(Fix f){
        return f!=null&&f.source!=null&&Double.isFinite(f.lat)&&Double.isFinite(f.lon)&&Math.abs(f.lat)<=90&&Math.abs(f.lon)<=180&&f.at>=0;
    }
    static double uncertainty(Fix f){
        return Double.isFinite(f.accuracy)&&f.accuracy>=0?Math.min(100,f.accuracy):25;
    }
    static double speed(Fix f){return Double.isFinite(f.speed)&&f.speed>=0&&f.speed<=250?f.speed:Double.NaN;}
    static boolean plausible(Fix a,Fix b){
        double dt=(b.at-a.at)/1000.0;if(dt<=0)return false;
        double va=speed(a),vb=speed(b);
        double velocity=Double.isFinite(va)&&Double.isFinite(vb)?Math.max(va,vb)/3.6:45;
        double budget=Math.max(45,Math.min(70,velocity+12)*Math.min(120,dt)+uncertainty(a)+uncertainty(b)+15);
        return distance(a,b)<=budget;
    }
    private Decision reject(String reason){rejected++;return new Decision(false,reason);}
    private Decision accept(Fix f,String reason){
        last=f;pending=null;accepted++;return new Decision(true,reason);
    }
    synchronized Decision offer(Fix f){
        if(!valid(f))return reject("Coordenadas inválidas");
        if(last!=null&&f.at<=last.at)return reject("Lectura fuera de orden");
        if(Double.isFinite(f.accuracy)&&f.accuracy>120)return reject("Precisión insuficiente");
        if(last==null){stationaryAnchor=f;return accept(f,"Primera posición");}
        if("Red".equals(f.source)&&!"Red".equals(last.source)&&f.at-last.at<30000)
            return reject("Conservando última posición GPS precisa");
        boolean same=last.source.equals(f.source);
        boolean moving=Double.isFinite(speed(f))&&speed(f)>=8;
        // A long gap must not turn repeated frozen coordinates into a new recovery candidate.
        if(frozen&&same&&moving&&stationaryAnchor!=null&&distance(stationaryAnchor,f)<=4){
            pending=null;return reject("Coordenadas congeladas con velocidad positiva");
        }
        double movement=distance(last,f);
        boolean discontinuity=!same&&movement>60 || f.at-last.at>20000&&movement>100 || !plausible(last,f);
        if(discontinuity){
            if(pending!=null&&pending.source.equals(f.source)&&f.at-pending.at>0&&f.at-pending.at<=6000&&plausible(pending,f)){
                stationaryAnchor=f;movingSince=-1;frozen=false;
                return accept(f,"Posición recuperada con dos lecturas coherentes");
            }
            pending=f;return reject("Salto de posición pendiente de confirmación");
        }
        if(!same||!moving){movingSince=-1;stationaryAnchor=f;frozen=false;}
        else {
            if(stationaryAnchor==null||distance(stationaryAnchor,f)>4){stationaryAnchor=f;movingSince=-1;frozen=false;}
            else if(movingSince<0)movingSince=f.at;
            else if(f.at-movingSince>=12000)frozen=true;
            if(frozen)return reject("Coordenadas congeladas con velocidad positiva");
        }
        return accept(f,"Posición aceptada");
    }
    // RMC timestamp deduplication independent of Android wall clock.
    static long rmcEpoch(String time,String date){
        try{
            if(time==null||date==null||!time.matches("[0-9]{6}(\\.[0-9]{1,9})?")||!date.matches("[0-9]{6}"))return -1;
            int day=Integer.parseInt(date.substring(0,2)),month=Integer.parseInt(date.substring(2,4)),yy=Integer.parseInt(date.substring(4,6));
            int hour=Integer.parseInt(time.substring(0,2)),min=Integer.parseInt(time.substring(2,4)),sec=Integer.parseInt(time.substring(4,6));
            int ms=time.length()>6?Integer.parseInt((time.substring(7)+"000").substring(0,3)):0;
            return java.time.LocalDateTime.of(yy>=80?1900+yy:2000+yy,month,day,hour,min,sec,ms*1000000).toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
        }catch(Exception ex){return -1;}
    }
}
