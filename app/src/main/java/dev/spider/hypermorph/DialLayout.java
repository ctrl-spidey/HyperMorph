package dev.spider.hypermorph;

final class DialLayout {
    static float cover(int iw,int ih,int w,int h){
        return Math.max(w/(float)iw,h/(float)ih);
    }
    static boolean needsBackdrop(int iw,int ih,int sw,int sh,int w,int h){
        if(iw<=0 || ih<=0 || sw<=0 || sh<=0 || w<=0 || h<=0)return false;
        float ratio=(float)iw*sh/(ih*(float)sw);
        if(Math.abs(ratio-1)>.005f)return false;
        float surface=Math.max(w,h)/(float)Math.min(iw,ih);
        return surface>cover(iw,ih,w,h)*1.001f;
    }
    static float stackHeight(int w,int h){
        return Math.min(h*(w>h?.59f:.54f),w*1.17f);
    }
    static float scaled(float base,float limit,float factor){
        float normal=Math.min(base,limit*.92f);
        if(factor<=1)return normal*factor;
        return normal+(Math.min(limit,normal*1.45f)-normal)*(factor-1)/.45f;
    }
    static int fitStack(int size,float height,float room){
        // Let the bottom edge tuck behind the subject, keeping most of the minutes visible.
        if(height<=0)return size;
        return Math.min(size,clampSize(Math.round(100*room/(height*.92f))));
    }
    static final int MIN_SIZE=35, MAX_SIZE=145;
    static int clampSize(int value){
        return Math.max(MIN_SIZE,Math.min(MAX_SIZE,value));
    }
    // The bottom moves by the full height delta, the right edge by half the width.
    static int resize(int size,float width,float height,float dx,float dy){
        if(width<=0 || height<=0)return size;
        float horizontal=2*dx/width,vertical=dy/height;
        float distance=Math.abs(dx)+Math.abs(dy);
        if(distance==0)return size;
        float fraction=(horizontal*Math.abs(dx)+vertical*Math.abs(dy))/distance;
        return clampSize(Math.round(size*(1+fraction)));
    }
    static final String[] WIDGET_KEYS={"rowSize","rowX","rowY","columnSize","columnX","columnY"};
    static int widgetDefault(String key){
        return key.endsWith("Size")?(key.startsWith("row")?80:100):-1;
    }
    static int widgetValue(String key,int value){
        return key.endsWith("Size")?Math.min(120,Math.max(55,value)):Math.max(-1,Math.min(1000,value));
    }
    static final class Widgets {
        float left,top,width,height,step,unit,minX,minY,rangeX,rangeY;
        boolean wide;
        String prefix;
        void place(int w,int h,float limit,float clockBottom,int count,int size,int x,int y){
            wide=w>h;
            prefix=wide?"column":"row";
            float edge=.034f*Math.min(w,h);
            minX=edge;minY=h*.105f;
            float safeBottom=Math.min(h*.899f,limit-edge);
            float available=Math.max(0,safeBottom-minY);
            float unitsX=wide?142:count*123-9,unitsY=wide?count*78-20:48;
            unit=Math.min((wide?Math.min(h/800f,w/1150f):w/440f)*size/100f,
                Math.min((w-edge*2)/unitsX,available/unitsY));
            step=unit*(wide?78:123);
            width=unit*unitsX;height=unit*unitsY;
            rangeX=Math.max(0,w-edge*2-width);
            rangeY=Math.max(0,available-height);
            left=minX+rangeX*(x<0?(wide?1:.5f):x/1000f);
            float below=Math.max(clockBottom+edge*1.6f,h*.631f);
            top=y>=0?minY+rangeY*y/1000f:wide?minY:Math.min(minY+rangeY,below);
        }
        float clockScale(float pivot,float glyphBottom,float fixed,float gap){
            if(glyphBottom<=pivot)return 1;
            return Math.max(0,Math.min(1,(top-gap-fixed-pivot)/(glyphBottom-pivot)));
        }
        int position(float origin,boolean horizontal){
            float range=horizontal?rangeX:rangeY;
            return range<=0?0:Math.max(0,Math.min(1000,Math.round(1000*(origin-(horizontal?minX:minY))/range)));
        }
    }
    static float scale(float height,float available,float expansion){
        float preferred=1-.23f*Math.max(0,Math.min(1,expansion));
        return Math.max(0,Math.min(preferred,available/height));
    }
}
