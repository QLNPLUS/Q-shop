package com.qshop.api;

import java.util.Arrays;

import static com.qshop.api.RandomMarketEngine.*;

/** Run this main with a JDK 17+: no Forge server, Gradle, JUnit or network required. */
public final class RandomMarketEngineTest {
    private static int checks;
    private static final double LO = 0.1, HI = 5;
    private static final Params P = new Params(100, 4, 8, 1000, 0, 0, 90, 90);

    public static void main(String[] args) {
        impulse(-1); impulse(1); splitAndIsolation(); noDoubleCounting();
        idle(-1); idle(1); capAndClamp(-1); capAndClamp(1);
        restoreAndReplay(); noCrossover(); numericEdges(); sizesAndOverlap();
        System.out.println("RandomMarketEngineTest: " + checks + " checks passed");
    }

    private static void impulse(int sign) {
        State s = new State(40, 1);
        trade(s, 100, sign, 0, 100, LO, HI);
        near(1, quote(s, LO, HI)); // no speculative or instant settlement
        double target = 1 + sign * 0.08;
        double prev = 1;
        double weights = 0;
        for (int j = 0; j < 4; j++) {
            double w = (4-j) / 10.0;
            weights += w;
            check(advanceOne(s, 41+j, 1, sign, P, LO, HI));
            double now = quote(s, LO, HI);
            near(Math.pow(target, weights), now);
            near(Math.pow(target, w), now/prev);
            prev = now;
        }
        near(target, quote(s, LO, HI));
        advanceOne(s, 45, 1, sign, P, LO, HI);
        near(target, quote(s, LO, HI));
    }

    private static void splitAndIsolation() {
        State singles = new State(0, 1), bulk = new State(0, 1);
        State unrelated = new State(0, 1);
        for (int i=0; i<100; i++) trade(singles, 1, -1, 1, 1000, LO, HI);
        trade(bulk, 100, -1, 1, 1000, LO, HI);
        near(.999, quote(singles, LO, HI));
        near(quote(bulk, LO, HI), quote(singles, LO, HI));
        check(singles.periodUnits == 100 && bulk.periodUnits == 100);
        near(1, quote(unrelated, LO, HI)); check(unrelated.periodUnits == 0);
        for (int j=1;j<=10;j++) {
            advanceOne(singles, j, 1, -1, P, LO, HI);
            advanceOne(bulk, j, 1, -1, P, LO, HI);
            near(quote(bulk, LO, HI), quote(singles, LO, HI));
        }
    }

    private static void noDoubleCounting() {
        State state = new State(99,1);
        trade(state, 0, -1, 5, 10, LO, HI);
        trade(state, -2, -1, 5, 10, LO, HI);
        check(state.periodUnits == 0);
        trade(state, 3, -1, 5, 10, LO, HI); // 3 filled units, independent of stack size
        near(.985, quote(state, LO, HI)); check(state.periodUnits == 3);
        advanceOne(state,100,1,-1,P,LO,HI);
        near(.985*(1-.08*.03), quote(state, LO, HI)); check(state.periodUnits == 0);
        near(1, state.baseline);
    }

    private static void idle(int sign) {
        State s = new State(-2, 1);
        Params recover = new Params(100, 0, 0, 2, 10, 25, 90, 90);
        trade(s,10,sign,20,10,LO,HI);
        advanceOne(s,-1,1,sign,recover,LO,HI); // trade bucket: not idle
        near(0, s.idlePeriods);
        double before=s.logOffset;
        for (int i=1; i<=7; i++) {
            advanceOne(s,-1+i,1,sign,recover,LO,HI);
            double rate = Math.min(25, Math.max(0, (i-2)*10)) / 100.0;
            near(before * (1-rate), s.logOffset);
            check(sign*s.logOffset >= 0);
            near(1,s.baseline);
            before=s.logOffset;
        }
        trade(s,1,sign,0,10,LO,HI); check(s.idlePeriods == 0);
    }

    private static void capAndClamp(int sign) {
        State s = new State(0,1);
        Params capped = new Params(1,1,50,100,0,0,7,10);
        for (int j=1; j<=5; j++) {
            trade(s, 1, sign, 0, 1, LO, HI);
            advanceOne(s,j,1,sign,capped,LO,HI);
            near(1 + sign * (j == 1 ? .07 : .10),quote(s, LO, HI));
        }
        advanceOne(s,6,1,sign,capped,LO,HI);
        near(1+sign*.10,quote(s, LO, HI)); // dropped excess is not backlogged
        double min=.8, max=1.1;
        State hard = new State(0,1);
        trade(hard,10000,sign,50,1,min,max);
        near(sign<0?min:max,quote(hard,min,max));
        advanceOne(hard,1,1,sign,capped,min,max);
        near(sign<0?min:max,quote(hard,min,max));
    }

    private static void restoreAndReplay() {
        State s = new State(3, .98);
        trade(s, 100, -1, 1, 50, LO, HI); advanceOne(s,4,.99,-1,P,LO,HI);
        trade(s, 30, -1, 1, 50, LO, HI);
        State copy=new State(s.bucket,s.baseline);
        copy.logOffset=s.logOffset; copy.periodUnits=s.periodUnits; copy.idlePeriods=s.idlePeriods;
        System.arraycopy(s.pending,0,copy.pending,0,QUEUE_SIZE);
        double[] pending=copy.pending.clone();
        check(!advanceOne(copy,4,1.2,-1,P,LO,HI) && !advanceOne(copy,3,1.2,-1,P,LO,HI));
        check(Arrays.equals(copy.pending,pending));
        boolean rejected=false;
        try { advanceOne(copy, 6, 1, -1, P,LO,HI); } catch(IllegalArgumentException e) { rejected=true; }
        check(rejected); near(.99,copy.baseline);
        for (int j=5; j<=16; j++) {
            double baseline=1+0.03*Math.sin(j);
            advanceOne(s,j,baseline,-1,P,LO,HI); advanceOne(copy,j,baseline,-1,P,LO,HI);
            near(quote(s,LO,HI),quote(copy,LO,HI));
            check(Arrays.equals(s.pending,copy.pending)); near(baseline, s.baseline);
        }
    }

    private static void noCrossover() {
        State s = new State(22,1.35);
        Params recover = new Params(100,0,0,0,100,100,90,90);
        advanceOne(s,23,1.30,-1,recover,LO,HI);
        near(1.30,quote(s, LO, HI)); // no hidden inactivity inflation
        trade(s,10,-1,15,10,LO,HI); advanceOne(s,24,1.35,-1,recover,LO,HI);
        advanceOne(s,25,1.40,-1,recover,LO,HI); near(1.40,quote(s,LO,HI));
    }

    private static void numericEdges() {
        State s = new State(0,Double.NaN);
        near(1,quote(s,LO,HI));
        trade(s,Long.MAX_VALUE,1,2,3,LO,HI); trade(s,1,1,2,3,LO,HI);
        check(s.periodUnits==Long.MAX_VALUE); near(HI,quote(s,LO,HI));
        Params sanitised=new Params(0,1000,Double.NaN,-10,Double.POSITIVE_INFINITY,-2,200,999);
        check(sanitised.maxPeriods()==QUEUE_SIZE && sanitised.referenceUnits()==1);
        near(0,sanitised.maxImpactPercent()); near(0,sanitised.idleGainPercent());
        advanceOne(s,1,1,1,sanitised,LO,HI); near(HI,quote(s,LO,HI));
    }

    private static void sizesAndOverlap() {
        State small=new State(0,1), large=new State(0,1), huge=new State(0,1);
        trade(small,25,1,0,1,LO,HI); trade(large,100,1,0,1,LO,HI);
        trade(huge,100000,1,0,1,LO,HI);
        for (int j=1;j<=4;j++) {
            advanceOne(small,j,1,1,P,LO,HI); advanceOne(large,j,1,1,P,LO,HI);
            advanceOne(huge,j,1,1,P,LO,HI);
            near(quote(huge,LO,HI),quote(large,LO,HI));
            if(j>=2) near(1.02,quote(small,LO,HI));
        }
        State overlap=new State(0,1);
        for (int j=1;j<=5;j++) {
            if (j<=2) trade(overlap,100,1,0,1,LO,HI);
            advanceOne(overlap,j,1,1,P,LO,HI);
        }
        near(1.08*1.08, quote(overlap,LO,HI));
    }

    private static void near(double expected, double actual) {
        checks++;
        if (!Double.isFinite(actual) || Math.abs(expected-actual)>2e-12*Math.max(1.0,Math.abs(expected)))
            throw new AssertionError("expected "+expected+" got "+actual);
    }
    private static void check(boolean value) {checks++; if(!value) throw new AssertionError();}
}
