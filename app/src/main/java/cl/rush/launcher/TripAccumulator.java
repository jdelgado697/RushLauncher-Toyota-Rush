package cl.rush.launcher;
final class TripAccumulator {
    private long at=-1;
    private double last;
    private String source="";
    double add(long time,double value,String stream,long maxGap){
        if(!Double.isFinite(value)||value<0){reset();return 0;}
        if(at>=0&&time<=at)return 0;
        double result=at>=0&&source.equals(stream)&&time-at<=maxGap?(last+value)*0.5*(time-at)/3600000.0:0;
        at=time;last=value;source=stream;return result;
    }
    void reset(){at=-1;last=0;source="";}
}
