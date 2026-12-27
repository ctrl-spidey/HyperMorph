package dev.spider.hypermorph;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.widget.ImageView;

/** Xiaomi's wallpaper service fills a square on tablets. The depth cutout
 *  instead fills the visible display. Match that frame behind the stock clock. */
final class DepthBackdrop extends Drawable {
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private View root,layer;
    private long retryAt;
    private ImageView subject;
    private Bitmap image;
    private boolean mounted;
    private final PhotoStyle.Filter filter=new PhotoStyle.Filter();
    private android.os.Bundle effects;
    private Bitmap mask;
    private float x,y,zoom=1,near=1,glow,sweep;
    boolean align(DepthMask cut,int w,int h){
        if(mask==null || !mounted)return cut.pose(0,0,1);
        float travel=Math.min(w,h)*.018f;
        return cut.pose(x*travel,y*travel,near);
    }
    void tilt(float x,float y){
        if(this.x==x && this.y==y)return;
        this.x=x;this.y=y;invalidateSelf();
    }
    void frame(Bitmap mask,float zoom,float near,float glow,float sweep){
        if(this.mask==mask && this.zoom==zoom && this.near==near && this.glow==glow && this.sweep==sweep)return;
        this.mask=mask;this.zoom=zoom;this.near=near;this.glow=glow;this.sweep=sweep;
        invalidateSelf();
    }
    void syncEffect(Bitmap wallpaper,android.os.Bundle b){
        if(root==null)return;
        if(layer==null || !layer.isAttachedToWindow())resolve();
        if(layer==null || !layer.isShown() || wallpaper==null){clear();return;}
        setBounds(0,0,layer.getWidth(),layer.getHeight());
        if(image!=wallpaper || effects!=b){image=wallpaper;effects=b;invalidateSelf();}
        if(!mounted){layer.getOverlay().add(this);mounted=true;}
    }
    void attach(View root){
        clear();
        this.root=root;
        layer=null;subject=null;retryAt=0;
    }
    private void resolve(){
        long now=android.os.SystemClock.uptimeMillis();
        if(now<retryAt)return;
        retryAt=now+500;
        clear();
        layer=find(root,"keyguard_background_layer");
        View v=find(root,"deducted_image_view");
        subject=v instanceof ImageView?(ImageView)v:null;
    }
    private static View find(View root,String name){
        int id=root.getResources().getIdentifier(name,"id","com.android.systemui");
        return id==0?null:root.findViewById(id);
    }
    void clear(){
        if(mounted && layer!=null)layer.getOverlay().remove(this);
        mounted=false;image=null;mask=null;if(effects!=null){effects=null;filter.clear();}
    }
    boolean needsImage(){
        if(root==null)return false;
        if(layer==null || subject==null || !layer.isAttachedToWindow() || !subject.isAttachedToWindow())resolve();
        if(layer==null || subject==null || !subject.isAttachedToWindow() || !layer.isAttachedToWindow()
                || !subject.isShown() || !layer.isShown() || subject.getScaleType()!=ImageView.ScaleType.CENTER_CROP)return false;
        if(!(subject.getDrawable() instanceof BitmapDrawable d))return false;
        Bitmap cut=d.getBitmap();
        return cut!=null && !cut.isRecycled() && cut.getWidth()!=cut.getHeight();
    }
    void sync(Bitmap wallpaper){
        if(effects!=null)clear();
        if(wallpaper==null || !needsImage()){
            clear();return;
        }
        int w=layer.getWidth(),h=layer.getHeight();
        Bitmap cut=((BitmapDrawable)subject.getDrawable()).getBitmap();
        if(!DialLayout.needsBackdrop(wallpaper.getWidth(),wallpaper.getHeight(),cut.getWidth(),cut.getHeight(),w,h)){
            clear();return;
        }
        setBounds(0,0,w,h);
        if(image!=wallpaper){image=wallpaper;invalidateSelf();}
        if(!mounted){
            layer.getOverlay().add(this);mounted=true;
            android.util.Log.i("HyperMorph","Depth crop "+image.getWidth()+"x"+image.getHeight()+" -> "+w+"x"+h);
        }
    }
    public void draw(Canvas c){
        if(image==null || image.isRecycled())return;
        Rect r=getBounds();
        if(effects!=null && filter.draw(c,image,r.width(),r.height(),effects,mask,x,y,zoom,near,glow,sweep))return;
        c.drawBitmap(image,null,DepthMask.crop(image,r.width(),r.height()),paint);
    }
    public int getOpacity(){return PixelFormat.OPAQUE;}
    public void setAlpha(int alpha){}
    public void setColorFilter(ColorFilter filter){}
}
