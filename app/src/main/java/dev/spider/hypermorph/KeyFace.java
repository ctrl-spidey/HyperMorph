package dev.spider.hypermorph;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Decorative background only. Keyguard retains its text, input and accessibility. */
final class KeyFace extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader tint;
    private float radius;
    private boolean pressed;
    @Override protected void onBoundsChange(Rect b){
        radius=Math.min(b.width(),b.height())*.445f;
        if(radius>0)tint=new LinearGradient(b.centerX(),b.centerY()-radius,b.centerX(),b.centerY()+radius,
            new int[]{0x66ffffff,0x32e8efff,0x40ffffff},null,Shader.TileMode.CLAMP);
    }
    @Override public boolean isStateful(){return true;}
    @Override protected boolean onStateChange(int[] states){
        boolean active=false;
        for(int state:states)if(state==android.R.attr.state_pressed)active=true;
        if(pressed==active)return false;
        pressed=active;invalidateSelf();return true;
    }
    @Override public void draw(Canvas c){
        Rect rect=getBounds();
        float x=rect.exactCenterX(),y=rect.exactCenterY();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x42041022);c.drawCircle(x,y,radius,paint);
        paint.setColor(pressed?0xbaffffff:Color.WHITE);paint.setShader(pressed?null:tint);
        c.drawCircle(x,y,radius,paint);
        paint.setShader(null);paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1,radius*.024f));paint.setColor(0x70ffffff);
        c.drawCircle(x,y,radius,paint);
    }
    public void setAlpha(int a){}
    public void setColorFilter(ColorFilter f){}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
