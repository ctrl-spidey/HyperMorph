package dev.spider.hypermorph;

import android.graphics.*;
import android.graphics.drawable.*;

/** Sample only when the player supplies a new cover. No album art is stored. */
final class ArtPalette {
    private Drawable previous;
    private Bitmap sample;
    private int generation,accent;
    int get(Drawable drawable){
        if(drawable==null){previous=null;return accent=0;}
        if(drawable instanceof LayerDrawable layers){
            for(int i=layers.getNumberOfLayers()-1;i>=0;i--){
                Drawable layer=layers.getDrawable(i);
                if(layer instanceof BitmapDrawable){drawable=layer;break;}
            }
        }
        Bitmap bitmap=drawable instanceof BitmapDrawable d?d.getBitmap():null;
        int id=bitmap==null?0:bitmap.getGenerationId();
        if(previous==drawable && id==generation)return accent;
        previous=drawable;generation=id;accent=0;
        try{
            if(bitmap==null || bitmap.isRecycled())return 0;
            if(sample==null)sample=Bitmap.createBitmap(12,12,Bitmap.Config.ARGB_8888);
            sample.eraseColor(0);
            if(bitmap.getConfig()==Bitmap.Config.HARDWARE){
                // Never read back a full hardware image on the System UI thread.
                return 0;
            }
            new Canvas(sample).drawBitmap(bitmap,null,new Rect(0,0,12,12),new Paint(3));
            float[] hsv=new float[3],hues=new float[24];
            float best=0;
            for(int i=0;i<12;i++)for(int j=0;j<12;j++){
                int rgb=sample.getPixel(i,j);
                if(Color.alpha(rgb)<180)continue;
                Color.colorToHSV(rgb,hsv);
                int bin=Math.round(hsv[0]/15)%24;
                hues[bin]+=hsv[1]*hsv[2];
                if(hues[bin]>best){best=hues[bin];accent=Color.HSVToColor(new float[]{bin*15,.39f,1});}
            }
            if(best<1)accent=0;
        }catch(RuntimeException ignored){accent=0;}
        return accent;
    }
}
