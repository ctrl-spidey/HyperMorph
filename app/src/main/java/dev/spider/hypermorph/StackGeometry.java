package dev.spider.hypermorph;

final class StackGeometry {
    static float tail(float peek,int index){
        return index<=0?0:index==1?peek:peek*1.48f;
    }
    // Damped step response, normalized to finish exactly at the final position.
    static float spring(float t){
        if(t<=0)return 0;
        if(t>=1)return 1;
        double a=8*t;
        return (float)(1-Math.exp(-a)*(Math.cos(7*t)+8.0/7*Math.sin(7*t)));
    }
    static float shadeScale(int index,int inset,float progress){
        float depth=Math.min(2,index);
        return 1-depth*(.04f+.009f*inset)*(1-Math.max(0,Math.min(1,progress)));
    }
    static float reveal(int index,float height,float gap,float dp){
        if(index==1)return Math.min(height*.48f,dp*(25+gap));
        if(index==2)return Math.min(height*.19f,dp*(6+gap*.8f));
        return 0;
    }
    static float bottom(float frontBottom,float gap,int index){
        return frontBottom+Math.min(index,3)*gap;
    }
    static float scale(int index,int insetPercent,float progress){
        return 1-2*Math.min(index,3)*insetPercent/100f*(1-progress);
    }
}
