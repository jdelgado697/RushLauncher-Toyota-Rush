package cl.rush.launcher;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/** Pure geometry and text policy. The existing OSM database has street shapes, not house numbers. */
final class OfflineStreetSearch {
    static final String NEARBY_SQL="SELECT roads.id,roads.name,bounds.minx,bounds.maxx,bounds.miny,bounds.maxy FROM bounds CROSS JOIN roads ON roads.id=bounds.id WHERE bounds.minx<=? AND bounds.maxx>=? AND bounds.miny<=? AND bounds.maxy>=? AND roads.kind BETWEEN 0 AND 7 AND roads.name<>'' LIMIT 18000";
    static final double LOCAL_RADIUS_KM=10, CITY_RADIUS_KM=8;
    static final class Query {
        final String stem,city;
        Query(String text){
            SearchAddressPolicy.Parts p=new SearchAddressPolicy.Parts(text);
            stem=p.number.isEmpty()?SearchAddressPolicy.norm(text):p.street;
            city=p.locality;
        }
    }
    // Exact named settlement suffix, not arbitrary substring; do not guess an out-of-town address.
    static String suffix(String stem,String place){
        return suffixNormalized(stem,SearchAddressPolicy.norm(place));
    }
    static String suffixNormalized(String stem,String name){
        if(name.length()<3||!stem.endsWith(" "+name))return "";
        String head=stem.substring(0,stem.length()-name.length()-1).trim();
        return new Matcher(head).valid?head:"";
    }
    static final class Anchor {
        final String name,street;
        final double lat,lon,km;
        final int kind;
        Anchor(String name,String street,double lat,double lon,int kind,double km){this.name=name;this.street=street;this.lat=lat;this.lon=lon;this.kind=kind;this.km=km;}
    }
    static Anchor anchor(Anchor previous,Anchor candidate){
        if(previous==null)return candidate;
        int a=SearchAddressPolicy.norm(previous.name).length(),b=SearchAddressPolicy.norm(candidate.name).length();
        if(a!=b)return b>a?candidate:previous;
        if(Math.abs(candidate.km-previous.km)>50)return candidate.km<previous.km?candidate:previous;
        if(candidate.kind!=previous.kind)return candidate.kind<previous.kind?candidate:previous;
        return candidate.km<previous.km?candidate:previous;
    }
    static int match(String text,String name){return new Matcher(text).match(name);}
    static final class Matcher {
        final List<String> want;
        final boolean valid;
        Matcher(String query){want=SearchAddressPolicy.words(query,true);valid=!want.isEmpty()&&String.join(" ",want).length()>=3;}
        int match(String name){
        if(!valid||name==null||name.isEmpty())return -1;
        List<String> have=SearchAddressPolicy.words(name,true);
        if(have.isEmpty())return -1;
        if(want.equals(have))return 0;
        // Every word must match, allowing only the last word to be a typed prefix.
        for(int i=0;i<want.size();i++){
            String word=want.get(i);boolean found=false;
            for(String token:have)if(token.equals(word)||(i==want.size()-1&&word.length()>=3&&token.startsWith(word))){found=true;break;}
            if(!found)return -1;
        }
        return 1;
        }
    }
    static String key(String name){return String.join(" ",SearchAddressPolicy.words(name,true));}
    static double[] bounds(double lat,double lon,double km){
        double dy=km/110.57,dx=km/(111.32*Math.max(.3,Math.cos(Math.toRadians(lat))));
        return new double[]{lon+dx,lon-dx,lat+dy,lat-dy};
    }
    static double lowerBound(double lat,double lon,double minx,double maxx,double miny,double maxy){
        return OfflinePlaceRank.km(lat,lon,Math.max(miny,Math.min(maxy,lat)),Math.max(minx,Math.min(maxx,lon)));
    }
    static final class Point {
        final double lat,lon,km;
        Point(double lat,double lon,double km){this.lat=lat;this.lon=lon;this.km=km;}
    }
    // Project onto consecutive actual OSM vertices, never the middle of a bounding box.
    static Point nearest(byte[] raw,double lat,double lon){
        if(raw==null||raw.length<16||raw.length%8!=0||raw.length>200000||!OfflinePlaceRank.chile(lat,lon))return null;
        ByteBuffer bytes=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        double scale=Math.cos(Math.toRadians(lat)),ax=0,ay=0;boolean previous=false;Point best=null;
        while(bytes.remaining()>=8){
            double x=bytes.getInt()/1e6,y=bytes.getInt()/1e6;
            if(!OfflinePlaceRank.chile(y,x)){previous=false;continue;}
            if(previous){
                double dx=(x-ax)*scale,dy=y-ay,length=dx*dx+dy*dy;
                double t=length==0?0:Math.max(0,Math.min(1,((lon-ax)*scale*dx+(lat-ay)*dy)/length));
                double px=ax+(x-ax)*t,py=ay+(y-ay)*t;
                double km=OfflinePlaceRank.km(lat,lon,py,px);
                if(best==null||km<best.km)best=new Point(py,px,km);
            }
            previous=true;ax=x;ay=y;
        }
        return best;
    }
    static final class Candidate {
        final long id;final String name;final int match;final double lowerKm;
        Candidate(long id,String name,int match,double lowerKm){this.id=id;this.name=name;this.match=match;this.lowerKm=lowerKm;}
    }
    static final Comparator<Candidate> ORDER=Comparator.comparingInt((Candidate c)->c.match).thenComparingDouble(c->c.lowerKm).thenComparingLong(c->c.id);
    static final class Candidates {
        private final PriorityQueue<Candidate> heap=new PriorityQueue<>(ORDER.reversed());
        void add(Candidate c){
            if(c.match<0||!Double.isFinite(c.lowerKm))return;
            for(Candidate old:heap)if(old.id==c.id)return;
            if(heap.size()<48)heap.add(c);else if(ORDER.compare(c,heap.peek())<0){heap.poll();heap.add(c);}
        }
        boolean hasExact(){for(Candidate c:heap)if(c.match==0)return true;return false;}
        List<Candidate> sorted(){List<Candidate> out=new ArrayList<>(heap);out.sort(ORDER);return out;}
    }
}
