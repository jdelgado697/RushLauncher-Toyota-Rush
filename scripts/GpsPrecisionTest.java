package cl.rush.launcher;
public final class GpsPrecisionTest {
    static GpsPrecision.Fix f(String source,double lon,double speed,long at){return new GpsPrecision.Fix(source,-23.65,lon,10,speed,at);}
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        GpsPrecision g=new GpsPrecision();
        check(!g.offer(new GpsPrecision.Fix("Red",-23.65,-70.4,500,0,500)).accepted);
        check(g.offer(f("GPS",-70.4,40,1000)).accepted);
        check(!g.offer(f("GPS",-70.2,40,2000)).accepted);
        check(g.offer(f("GPS",-70.3999,40,3000)).accepted);
        check(!g.offer(f("Red",-70.3999,0,4000)).accepted);
        check(!g.offer(f("iPhone NMEA",-70.2,40,5000)).accepted);
        check(g.offer(f("iPhone NMEA",-70.1999,40,6000)).accepted);
        check(!g.offer(f("iPhone NMEA",-70.1999,40,6000)).accepted);
        GpsPrecision frozen=new GpsPrecision();
        check(frozen.offer(f("GPS",-70.4,40,1000)).accepted);
        for(int i=2;i<=13;i++)check(frozen.offer(f("GPS",-70.4,40,i*1000)).accepted);
        check(!frozen.offer(f("GPS",-70.4,40,14000)).accepted);
        check(!frozen.offer(f("GPS",-70.4,40,35000)).accepted);
        check(!frozen.offer(f("GPS",-70.4,40,36000)).accepted);
        check(frozen.offer(f("GPS",-70.3998,40,37000)).accepted);
        GpsPrecision parked=new GpsPrecision();
        for(int i=1;i<=13;i++)check(parked.offer(f("GPS",-70.4,40,i*1000)).accepted);
        check(!parked.offer(f("GPS",-70.4,40,14000)).accepted);
        check(parked.offer(f("GPS",-70.4,0,15000)).accepted);
        GpsPrecision stopped=new GpsPrecision();
        for(int i=1;i<40;i++)check(stopped.offer(f("GPS",-70.4,0,i*1000)).accepted);
        check(!stopped.offer(new GpsPrecision.Fix("GPS",-23.65,-70.4,500,0,41000)).accepted);
        check(GpsPrecision.rmcEpoch("235959.500","061226")+500==GpsPrecision.rmcEpoch("000000","071226"));
        check(GpsPrecision.rmcEpoch("246000","071226")==-1);
        check(GpsPrecision.rmcEpoch("120000","310226")==-1);
        check(GpsPrecision.recentSample(1000,6999,6000));
        check(!GpsPrecision.recentSample(1000,7000,6000));
        check(!GpsPrecision.recentSample(2000,1000,6000));
        check(!GpsPrecision.recentSample(0,1000,6000));
        System.out.println("GPS Precision: jump, source, frozen, stationary and RMC date tests passed");
    }
}
