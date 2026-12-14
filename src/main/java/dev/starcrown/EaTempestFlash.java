package dev.starcrown;

/** A signed two-stroke pulse. The light in the cloud obeys the same clock as its discharge. */
public final class EaTempestFlash {
    public static final int PERIOD=43;
    public static float turn(long seed){return (seed&1023)*.006135923f;}
    private EaTempestFlash(){}
    public static float clock(float tick,float seed,int lane){
        return tick+seed*3.45f+lane*PERIOD/3f;
    }
    // Every second primary return in a seeded lane gets one rumble. The echo and
    // other two lanes are part of the same thunderclap, never separate audio loops.
    public static int thunder(long tick,long seed){
        int lane=(int)Math.floorMod(seed>>>10,3);
        float local=clock(tick,turn(seed),lane);
        int cycle=(int)(local/PERIOD);
        float since=local-PERIOD*cycle;
        // A short window survives a skipped client tick. The cast remembers the last cycle.
        return (cycle&1)==0 && since>=1 && since<4 ? cycle : -1;
    }
    public static float strike(float local){
        float primary=1-FateClient.step(local,.15f,4.9f);
        float echo=FateClient.step(local,5.4f,6.8f)*(1-FateClient.step(local,6.8f,9.7f));
        return Math.max(primary,.57f*echo);
    }
    public static float value(float tick,float age,float seed){
        float n=0;
        for(int i=0;i<3;i++)n=Math.max(n,strike(clock(tick,seed,i)%PERIOD));
        return n*FateClient.step(age,91,205);
    }
}
