package dev.spider.hypermorph;

import android.content.Context;
import android.graphics.*;
import android.os.Looper;
import android.widget.*;

// Off-screen Android runtime check. Uses the firmware's own System UI resource IDs.
public class BackdropTest {
    static void check(boolean pass,String name){
        if(!pass)throw new AssertionError(name);
        System.out.println("PASS "+name);
    }
    public static void main(String[] args)throws Exception{
        Looper.prepareMainLooper();
        Class<?> at=Class.forName("android.app.ActivityThread");
        Object thread=at.getMethod("systemMain").invoke(null);
        Context sys=(Context)at.getMethod("getSystemContext").invoke(thread);
        Context c=sys.createPackageContext("com.android.systemui",0);
        FrameLayout root=new FrameLayout(c);
        DepthBackdrop fix=new DepthBackdrop();
        fix.attach(root);
        check(!fix.needsImage(),"wait for native views");
        FrameLayout layer=new FrameLayout(c){
            public boolean isAttachedToWindow(){return true;}
            public boolean isShown(){return true;}
        };
        ImageView cut=new ImageView(c){
            public boolean isAttachedToWindow(){return true;}
            public boolean isShown(){return true;}
        };
        layer.setId(c.getResources().getIdentifier("keyguard_background_layer","id","com.android.systemui"));
        cut.setId(c.getResources().getIdentifier("deducted_image_view","id","com.android.systemui"));
        root.addView(layer);root.addView(cut);
        cut.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap photo=Bitmap.createBitmap(2304,1440,Bitmap.Config.ARGB_8888);
        photo.setDensity(c.getResources().getDisplayMetrics().densityDpi);
        Paint paint=new Paint();
        paint.setColor(Color.GREEN);
        new Canvas(photo).drawRect(864,216,1440,504,paint);
        cut.setImageBitmap(photo);
        layer.layout(0,0,2560,1600);
        cut.layout(0,0,2560,1600);
        Thread.sleep(550);
        check(fix.needsImage(),"resolve delayed depth layer");
        fix.sync(photo);
        check(fix.getCallback()!=null,"mounted landscape");
        Bitmap actual=Bitmap.createBitmap(2560,1600,Bitmap.Config.ARGB_8888);
        Bitmap expected=Bitmap.createBitmap(2560,1600,Bitmap.Config.ARGB_8888);
        layer.draw(new Canvas(actual));
        cut.draw(new Canvas(expected));
        check(actual.getPixel(1280,250)==Color.GREEN && actual.getPixel(1280,180)==0,"landscape position");
        int mismatch=0;
        for(int y=0;y<1600;y+=2)for(int x=0;x<2560;x+=2)
            if((Color.alpha(actual.getPixel(x,y))>127)!=(Color.alpha(expected.getPixel(x,y))>127))mismatch++;
        check(mismatch==0,"same edges as Xiaomi foreground ImageView");
        layer.layout(0,0,1600,2560);
        fix.sync(photo);
        check(fix.getCallback()==null,"unmounted after rotation");
        cut.setImageBitmap(Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888));
        check(!fix.needsImage(),"square untouched");
    }
}
