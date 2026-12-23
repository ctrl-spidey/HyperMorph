package dev.spider.hypermorph;

/** Time based, independent of the display refresh rate. Heights are screen pixels. */
final class LivingMotion {
    private float fromSpace,toSpace,fromAmount,toAmount;
    private long start;
    private boolean running,initialised;
    float space,amount;

    static float ease(float t){
        if(t>=1)return 1;
        if(t<=0)return 0;
        // Normalised critically damped response.
        float x=t*7;
        return (float)((1-(1+x)*Math.exp(-x))/.9927049443);
    }
    static float clamp(float n){return Math.min(1f,Math.max(0f,n));}
    void reset(){running=initialised=false;}
    void set(float room,float pressure,long now,boolean animate){
        if(!initialised || !animate){
            space=toSpace=room;amount=toAmount=pressure;
            running=false;initialised=true;return;
        }
        if(Math.abs(toSpace-room)<.75f && Math.abs(pressure-toAmount)<.005f)return;
        sample(now);
        fromSpace=space;fromAmount=amount;toSpace=room;toAmount=pressure;
        start=now;running=true;
    }
    boolean sample(long now){
        if(!running)return false;
        float t=ease((now-start)/(toSpace<fromSpace?245f:355f));
        space=fromSpace+(toSpace-fromSpace)*t;
        amount=fromAmount+(toAmount-fromAmount)*t;
        running=t<1;
        return running;
    }
}
