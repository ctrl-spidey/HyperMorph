package dev.spider.hypermorph;

import android.graphics.*;
import android.os.Bundle;
import android.util.Base64;
import java.nio.ByteBuffer;

/** Store only opacity, in wallpaper coordinates. Ignore a mask on a different wallpaper. */
final class DepthMask {
    static final int SIZE=256;
    private Bitmap source,alpha;
    private String encoded;
    private int fingerprint;
    static int fingerprint(Bitmap bitmap){
        if(bitmap==null||bitmap.isRecycled())return 0;
        int w=bitmap.getWidth(),h=bitmap.getHeight(),result=w*31+h;
        for(int y=1;y<6;y++)for(int x=1;x<6;x++)
            result=31*result+bitmap.getPixel(w*x/6,h*y/6);
        return result;
    }
    static RectF crop(Bitmap bitmap,int w,int h){
        float scale=DialLayout.cover(bitmap.getWidth(),bitmap.getHeight(),w,h);
        float x=(w-bitmap.getWidth()*scale)/2,y=(h-bitmap.getHeight()*scale)/2;
        return new RectF(x,y,w-x,h-y);
    }
    static String pack(Bitmap mask){
        ByteBuffer buffer=ByteBuffer.allocate(SIZE*SIZE);
        mask.copyPixelsToBuffer(buffer);
        return Base64.encodeToString(buffer.array(),Base64.NO_WRAP);
    }
    static Bitmap unpack(String data){
        Bitmap a=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ALPHA_8);
        if(data!=null && !data.isEmpty()){
            byte[] bytes=Base64.decode(data,Base64.NO_WRAP);
            if(bytes.length==SIZE*SIZE)a.copyPixelsFromBuffer(ByteBuffer.wrap(bytes));
        }
        return a;
    }
    int wallpaperId=-1;
    Bitmap editing;
    Bitmap get(Bundle b,Bitmap wallpaper){
        if(!b.getBoolean("depth")||wallpaper==null)return null;
        if(editing!=null)return editing;
        String value=b.getString("mask","");
        if(value.isEmpty())return null;
        if(source!=wallpaper){source=wallpaper;fingerprint=fingerprint(source);}
        if(b.getInt("maskId")!=fingerprint && (wallpaperId<=0 || wallpaperId!=b.getInt("maskWallpaper",-1)))return null;
        if(!value.equals(encoded)){alpha=unpack(value);encoded=value;}
        return alpha;
    }
    private float shiftX,shiftY,magnify=1;
    boolean pose(float x,float y,float scale){
        if(shiftX==x && shiftY==y && magnify==scale)return false;
        shiftX=x;shiftY=y;magnify=scale;return true;
    }
    void cut(Canvas c,Bitmap bitmap,Bitmap wallpaper,int w,int h,int strength){
        Paint p=new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(Math.max(0,Math.min(255,strength*255/100)));
        p.setBlendMode(BlendMode.DST_OUT);
        int save=c.save();
        c.translate(shiftX,shiftY);
        c.scale(magnify,magnify,w*.5f,h*.5f);
        c.drawBitmap(bitmap,null,crop(wallpaper,w,h),p);
        c.restoreToCount(save);
    }
}
