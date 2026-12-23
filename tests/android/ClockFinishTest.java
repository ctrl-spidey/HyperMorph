package dev.spider.hypermorph;

import android.graphics.*;
import android.os.Bundle;

// Run on Android with the built APK on the class path. No editor or settings changes.
public class ClockFinishTest {
    private static void check(boolean value,String test){
        if(!value)throw new AssertionError(test);
    }
    public static void main(String[] args){
        ClockFinish effect=new ClockFinish();
        Bundle b=new Bundle();
        b.putBoolean("immersive",true);
        Path path=new Path();
        Bitmap bitmap=Bitmap.createBitmap(240,240,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        Shader photo=new LinearGradient(0,0,0,220,Color.RED,Color.BLUE,Shader.TileMode.CLAMP);
        Paint ink=new Paint(3);
        RectF r=new RectF(20,20,220,220);
        effect.prepare(b,path,r,false,120,10,photo,photo,1);
        check(!effect.active && !effect.changed(b),"legacy style");
        for(boolean stacked:new boolean[]{false,true}){
            path.rewind();
            path.addRect(20,20,stacked?220:108,stacked?108:220,Path.Direction.CW);
            path.addRect(stacked?20:132,stacked?132:20,220,220,Path.Direction.CW);
            b.putInt("layout",stacked?9:1);
            b.putInt("tint",2);b.putInt("minutes",3);
            for(int finish=0;finish<4;finish++)for(int edge=0;edge<4;edge++){
                b.putInt("finish",finish);b.putInt("outline",edge);
                check(effect.changed(b),"cache invalidation");
                effect.prepare(b,path,r,stacked,120,10,photo,photo,1);
                check(effect.active && !effect.changed(b),"cache hit");
                bitmap.eraseColor(0);effect.draw(canvas,ink);
                int first=bitmap.getPixel(75,75),second=bitmap.getPixel(170,170);
                check((first==0)==((edge&1)!=0),"hours outline");
                check((second==0)==((edge&2)!=0),"minutes outline");
                if(edge==0 && finish==0)check(first==Faces.COLORS[2]&&second==Faces.COLORS[3],"split tints");
                if(edge==0)check((bitmap.getPixel(120,120)!=0)==(finish==3),"overlap");
            }
        }
        System.out.println("32 finish and outline combinations passed");
    }
}
