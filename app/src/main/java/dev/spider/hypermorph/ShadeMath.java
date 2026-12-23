package dev.spider.hypermorph;
final class ShadeMath {
    static float fraction(long elapsed,int duration){
        return Math.max(0,Math.min(1,elapsed/(float)Math.max(1,duration)));
    }
    static float pop(float t,int bounce){
        if(t<=0)return 0;
        if(t>=1)return 1;
        float q=1-t;
        return 1-q*q*q+q*q*t*(bounce/25f);
    }
    // A fast dismissal can reach zero before the header spring catches up.
    static float toolFade(float progress,float headerAlpha){
        float coverage=blur(Math.max(0f,Math.min(1f,progress/.86f)));
        return Math.min(coverage,Math.max(0f,headerAlpha));
    }
    static float blur(float ratio){
        if(ratio<=0 || ratio>=1)return ratio;
        return ratio*ratio*(3-2*ratio);
    }
}
