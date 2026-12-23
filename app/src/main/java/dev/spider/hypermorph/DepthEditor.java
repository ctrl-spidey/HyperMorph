package dev.spider.hypermorph;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import de.robv.android.xposed.XposedHelpers;
import java.util.function.Consumer;

final class DepthEditor {
    private final NativeEditor.Preview view;
    private int generation;
    private float lastX,lastY;
    private boolean erase,select;
    DepthEditor(NativeEditor.Preview view){this.view=view;}
    private void message(String text){Toast.makeText(view.getContext(),text,Toast.LENGTH_SHORT).show();}
    void choose(Runnable refresh){
        if(view.dial.mask.editing!=null){
            finish();refresh.run();return;
        }
        boolean supported=false;
        try{
            Class<?> type=XposedHelpers.findClass("com.miui.keyguard.editor.utils.segment.ImageSegmentHandler",view.getContext().getClassLoader());
            supported=XposedHelpers.getStaticObjectField(type,"context")!=null;
        }catch(Throwable ignored){}
        final boolean detectAvailable=supported;
        String[] options={"Use Xiaomi wallpaper layers","Select by colour","Brush foreground","Erase foreground","Turn off depth","Detect subject"};
        new AlertDialog.Builder(view.getContext()).setTitle("Depth effect")
            .setItems(java.util.Arrays.copyOf(options,detectAvailable?6:5),(d,n)->{
                generation++;view.history.mark(view.b);
                if(n==4){
                    view.b.putBoolean("depth",false);
                    try{
                        if(Boolean.TRUE.equals(XposedHelpers.callMethod(view.template,"getHierarchyEnable"))){
                            View button=(View)XposedHelpers.callMethod(view.template,"getHierarchyBtn");
                            if(button!=null && button.isEnabled())button.performClick();
                        }
                    }catch(Throwable ignored){}
                }
                else if(n==0){
                    if(!xiaomiLayer()){
                        message("No Xiaomi foreground for this wallpaper. Try the brush.");
                        return;
                    }
                    view.b.putBoolean("depth",true);
                }
                else if(view.bg==null){message("Set a still wallpaper to edit its foreground");return;}
                else if(n==5){detect(refresh);return;}
                else{
                    view.b.putBoolean("depth",true);
                    Bitmap old=view.dial.mask.get(view.b,view.bg);
                    view.dial.mask.editing=old==null?DepthMask.unpack(null):old.copy(Bitmap.Config.ALPHA_8,true);
                    if(view.switcher!=null)view.switcher.setVisibility(View.INVISIBLE);
                    select=n==1;erase=n==3;
                    if(select)message("Tap a colour to select its connected area, then tap Done");
                    else
                    message(erase?"Brush to reveal the clock, then tap Done":"Paint over the clock to hide it behind the subject, then tap Done");
                }
                refresh.run();view.invalidate();
            }).show();
    }
    void wallpaperChanged(Object info){
        try{
            view.dial.live=LiveWallpaper.draft(wallpaperInfo(),LiveWallpaper.draft(info,false));
            if(view.dial.live){
                generation++;view.dial.mask.editing=null;view.history.clear();view.bg=null;
                view.b.remove("mask");view.b.remove("maskWallpaper");view.invalidate();
            }
            Bitmap bitmap=(Bitmap)XposedHelpers.callMethod(info,"getBitmap");
            if(bitmap==null || bitmap.isRecycled() || bitmap.getConfig()==Bitmap.Config.HARDWARE)return;
            generation++;
            view.history.clear();view.bg=bitmap;
            view.initialSource=(String)XposedHelpers.callMethod(wallpaperInfo(),"getSource");
            view.b.remove("mask");view.b.remove("maskWallpaper");
            view.dial.mask.editing=null;view.invalidate();
        }catch(Throwable t){android.util.Log.w("HyperMorph","Changed wallpaper unavailable",t);}
    }
    void nativeSelection(Object info){
        if(view.dial.live || !view.isShown() || view.dial.mask.editing!=null)return;
        boolean enabled=info!=null && info.getClass().getSimpleName().equals("SegmentInfo");
        view.b.putBoolean("depth",enabled);
        if(enabled && view.bg!=null)try{
            Bitmap mask=subjectAlpha((Bitmap)XposedHelpers.callMethod(info,"getBitmap"));
            if(mask!=null){
                view.dial.mask.editing=mask;
                view.initialSource=(String)XposedHelpers.callMethod(wallpaperInfo(),"getSource");
                finish();
            }
        }catch(Throwable t){android.util.Log.w("HyperMorph","Selected subject unavailable",t);}
        view.invalidate();
        android.util.Log.i("HyperMorph","Native depth "+enabled);
    }
    private Object wallpaperInfo(){
        return XposedHelpers.callMethod(view.template,"getWallpaperInfo");
    }
    private boolean originalPreset(){
        try{
            String source=(String)XposedHelpers.callMethod(wallpaperInfo(),"getSource");
            return source!=null && source.equals(view.initialSource);
        }catch(Throwable ignored){return false;}
    }
    void prepareApply(){
        finish();
        if(!originalPreset()){
            view.b.remove("mask");view.b.remove("maskWallpaper");
        }
    }
    void attachPreset(){
        if(!view.dial.live && view.isAttachedToWindow() && view.bg!=null && view.b.getBoolean("depth") &&
           view.b.getString("mask","").isEmpty()){
            xiaomiLayer();
        }
    }
    // Xiaomi can compose a subject from the shipped mask even on builds
    // where its HierarchyImageView is disabled. Reuse the resulting alpha.
    private boolean xiaomiLayer(){
        if(view.bg==null || !originalPreset())return false;
        try{
            Bitmap subject=(Bitmap)XposedHelpers.callMethod(wallpaperInfo(),"getSubjectBitmap");
            if(subject==null){
                Object info=XposedHelpers.callMethod(view.template,"getSubjectInfo");
                if(info!=null)subject=(Bitmap)XposedHelpers.callMethod(info,"getBitmap");
            }
            Bitmap mask=subjectAlpha(subject);
            if(mask==null)return false;
            view.dial.mask.editing=mask;
            finish();
            android.util.Log.i("HyperMorph","Xiaomi subject "+subject.getWidth()+"x"+subject.getHeight());
            return true;
        }catch(Throwable error){
            android.util.Log.w("HyperMorph","Xiaomi subject unavailable",error);
            return false;
        }
    }
    private static Bitmap subjectAlpha(Bitmap bitmap){
        if(bitmap==null||bitmap.isRecycled()||!bitmap.hasAlpha())return null;
        Bitmap mask=DepthMask.unpack(null);
        int size=DepthMask.SIZE;
        new Canvas(mask).drawBitmap(bitmap,null,new Rect(0,0,size,size),new Paint(3));
        int solid=0,clear=0;
        for(int y=0;y<size;y+=4)for(int x=0;x<size;x+=4){
            int a=Color.alpha(mask.getPixel(x,y));
            if(a>180)solid++;if(a<50)clear++;
        }
        return solid>=16 && clear>=200?mask:null;
    }
    void finish(){
        Bitmap editing=view.dial.mask.editing;
        if(editing==null)return;
        view.b.putString("mask",DepthMask.pack(editing));
        view.b.putInt("maskId",DepthMask.fingerprint(view.bg));
        view.dial.mask.editing=null;
        if(view.switcher!=null)view.switcher.setVisibility(View.VISIBLE);
        view.invalidate();
    }
    void stroke(int action,float x,float y){
        RectF rect=DepthMask.crop(view.bg,view.getWidth(),view.getHeight());
        if(select){
            if(action!=MotionEvent.ACTION_DOWN)return;
            int size=DepthMask.SIZE;
            int u=(int)((x-rect.left)*size/rect.width()),v=(int)((y-rect.top)*size/rect.height());
            Bitmap map=Bitmap.createScaledBitmap(view.bg,size,size,true);
            int[] pixels=new int[size*size];map.getPixels(pixels,0,size,0,0,size,size);
            java.nio.ByteBuffer bytes=java.nio.ByteBuffer.allocate(size*size);
            view.dial.mask.editing.copyPixelsToBuffer(bytes);
            if(RegionSelect.select(pixels,size,u,v,bytes.array())){
                bytes.rewind();view.dial.mask.editing.copyPixelsFromBuffer(bytes);view.invalidate();
            }else message("Selection too wide. Try the brush for finer control.");
            return;
        }
        if(action==MotionEvent.ACTION_DOWN){lastX=x;lastY=y;}
        Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
        brush.setStrokeWidth(view.getHeight()*.035f);brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setColor(Color.WHITE);
        if(erase)brush.setBlendMode(BlendMode.CLEAR);
        Canvas c=new Canvas(view.dial.mask.editing);
        c.scale(DepthMask.SIZE/rect.width(),DepthMask.SIZE/rect.height());
        c.translate(-rect.left,-rect.top);
        c.drawLine(lastX,lastY,x,y,brush);
        c.drawPoint(x,y,brush);
        lastX=x;lastY=y;view.invalidate();
    }
    private void detect(Runnable refresh){
        int token=++generation;
        message("Looking for a foreground subject…");
        try{
            Class<?> type=XposedHelpers.findClass("com.miui.keyguard.editor.utils.segment.ImageSegmentHandler",view.getContext().getClassLoader());
            Object handler=XposedHelpers.getStaticObjectField(type,"INSTANCE");
            Consumer<Object> receive=info->view.post(()->{
                if(token!=generation||!view.isAttachedToWindow())return;
                generation++;
                try{
                    Bitmap result=info==null?null:(Bitmap)XposedHelpers.callMethod(info,"getBitmap");
                    Bitmap mask=subjectAlpha(result);
                    if(mask==null)throw new IllegalArgumentException();
                    view.dial.mask.editing=mask;view.b.putBoolean("depth",true);
                    finish();refresh.run();message("Foreground detected");
                }catch(Throwable error){message("No clear subject found. Try Brush foreground.");}
            });
            XposedHelpers.callMethod(handler,"segment",view.bg,receive);
            view.postDelayed(()->{
                if(token==generation&&view.isAttachedToWindow()){generation++;message("Detection timed out. Try Brush foreground.");}
            },8000);
        }catch(Throwable error){message("Subject detection unavailable. Try Brush foreground.");}
    }
}
