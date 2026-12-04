package cl.rush.launcher;
public class TripAccumulatorTest {
    public static void main(String[] args){
        TripAccumulator a=new TripAccumulator();
        check(a.add(1000,36,"GPS",6000),0);check(a.add(2000,36,"GPS",6000),0.01);
        check(a.add(2000,36,"GPS",6000),0);check(a.add(3000,36,"ECU",6000),0);
        check(a.add(4000,36,"ECU",6000),0.01);check(a.add(20000,36,"ECU",6000),0);
        a.reset();check(a.add(21000,36,"ECU",6000),0);check(a.add(22000,Double.NaN,"ECU",6000),0);check(a.add(23000,36,"ECU",6000),0);
        System.out.println("Trip accumulator tests passed");
    }
    private static void check(double actual,double expected){if(Math.abs(actual-expected)>1e-9)throw new AssertionError(actual+" != "+expected);}
}
