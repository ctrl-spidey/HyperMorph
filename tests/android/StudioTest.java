package dev.spider.hypermorph;
import android.os.Bundle;
import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import android.graphics.*;

public class StudioTest {
    static void check(boolean ok,String cause){if(!ok)throw new AssertionError(cause);}
    private static void roundTrip(){
        HashMap<String,Object> store=new HashMap<>();
        ClassLoader loader=StudioTest.class.getClassLoader();
        SharedPreferences.Editor editor=(SharedPreferences.Editor)Proxy.newProxyInstance(loader,
            new Class[]{SharedPreferences.Editor.class},(obj,method,args)->{
                store.put((String)args[0],args[1]);return obj;
            });
        SharedPreferences prefs=(SharedPreferences)Proxy.newProxyInstance(loader,
            new Class[]{SharedPreferences.class},(obj,method,args)->store.getOrDefault(args[0],args[1]));
        Bundle b=new Bundle();
        Studio.read(prefs,"",b);
        check(b.getInt("side")==0 && b.getInt("clockY")==-1 && b.getInt("cutAmount")==100,"older set");
        b.putString("signature","Clouds");b.putInt("shortcutL",2);
        b.putInt("layout",1);b.putInt("clockX",572);b.putInt("texture",4);
        Studio.separate(b,1);
        b.putInt("layout",9);b.putInt("clockX",220);b.putInt("texture",3);
        Studio.save(editor,"face1.",b);
        for(String key:new String[]{"","face1."}){
            Bundle restored=new Bundle();
            Studio.read(prefs,key,restored);
            check(restored.getInt("clockX")==220 && restored.getInt("texture")==3,"active orientation");
            Studio.orient(restored,2);
            check(restored.getInt("clockX")==572 && restored.getInt("layout")==1 && restored.getInt("texture")==4,"inactive orientation");
            check(restored.getInt("shortcutL")==2 && "Clouds".equals(restored.getString("signature")),"shared values");
        }
        System.out.println("Older defaults, active and saved orientation preferences passed");
    }
    public static void main(String[] args)throws Exception{
        Thread.setDefaultUncaughtExceptionHandler((thread,e)->{e.printStackTrace();System.exit(1);});
        roundTrip();
        String start="{\"lockscreenInfo\":{\"wallpaperInfo\":{";
        check(LiveWallpaper.template(start+"\"resourceType\":\"video\",\"source\":\"wallpaper\",\"videoType\":4}}}"),"video with static cover");
        check(LiveWallpaper.template(start+"\"originResourcePath\":\"/current/videoWallpaper\"}}}"),"video file");
        check(LiveWallpaper.template(start+"\"isDepthVideo\":true}}}"),"depth video");
        check(!LiveWallpaper.template(start+"\"resourceType\":\"image\",\"videoType\":0}}}"),"static photo");
        check(!LiveWallpaper.template("{\"homeInfo\":{\"wallpaperInfo\":{\"resourceType\":\"video\"}}}"),"home video only");
        check(!LiveWallpaper.template("{") && !LiveWallpaper.template(null),"incomplete template");
        System.out.println("Video, cover, depth, still and home-only template tests passed");
        Bundle b=new Bundle();b.putInt("layout",2);b.putInt("slot2",5);b.putString("signature","Sky");
        Studio.separate(b,1);
        b.putInt("layout",9);b.putInt("slot2",4);b.putInt("clockY",220);
        Studio.Resolver res=new Studio.Resolver();
        Bundle wide=res.get(b,1600,900);
        check(wide!=b && wide.getInt("layout")==2 && wide.getInt("slot2")==5 && wide.getInt("clockY")==-1,"separate");
        check(b.getInt("layout")==9 && b.getInt("slot2")==4,"no mutation");
        Studio.orient(b,2);Studio.orient(b,1);
        check(b.getInt("clockY")==220 && b.getInt("layout")==9,"round trip");
        Studio.History history=new Studio.History();history.mark(b);Studio.reset(b);
        history.step(b,true);check("Sky".equals(b.getString("signature")),"undo");
        history.step(b,false);check(b.getInt("clockY")==-1,"redo");
        for(int i=0;i<50;i++)history.mark(b);
        check(history.undo.size()==24,"history size");
        for(int i=35;i<145;i++)check(DialLayout.scaled(590,740,(i+1)*.01f)>DialLayout.scaled(590,740,i*.01f),"size "+i);
        Bitmap photo=Bitmap.createBitmap(300,180,Bitmap.Config.ARGB_8888);
        Paint p=new Paint();p.setColor(Color.WHITE);Canvas c=new Canvas(photo);
        c.drawRect(0,0,100,180,p);p.setColor(Color.BLUE);c.drawRect(100,0,200,180,p);
        Bitmap centre=Bitmap.createBitmap(photo,60,0,180,180);
        check(PhotoStyle.sameCentre(centre,photo),"square crop");
        centre.eraseColor(Color.YELLOW);
        check(!PhotoStyle.sameCentre(centre,photo),"unrelated wallpaper");
        Bitmap mask=Bitmap.createBitmap(300,180,Bitmap.Config.ALPHA_8);
        new Canvas(mask).drawRect(0,0,200,180,p);
        PhotoStyle style=new PhotoStyle();style.inspect(photo,mask,300,180);
        check(Color.luminance(style.color(0))<.2 && Color.luminance(style.color(2))>.7,"contrast");
        for(int i=0;i<3;i++){style.suggest(b,i);check(b.getInt("clockX")==800,"mask avoidance");}
        Bitmap screen=Bitmap.createBitmap(300,180,Bitmap.Config.ARGB_8888);
        Canvas draw=new Canvas(screen);screen.eraseColor(Color.RED);
        new DepthMask().cut(draw,mask,photo,300,180,50);
        check(Math.abs(Color.alpha(screen.getPixel(45,45))-128)<=1,"depth alpha");
        PhotoStyle.Filter fx=new PhotoStyle.Filter();
        for(int k=1;k<5;k++){
            screen.eraseColor(0);b.putInt("texture",k);
            RenderNode node=new RenderNode("Wallpaper test");node.setPosition(0,0,300,180);
            RecordingCanvas canvas=node.beginRecording();
            check(fx.draw(canvas,photo,300,180,b),"effect "+k);
            node.endRecording();
            Bitmap rendered=(Bitmap)HardwareRenderer.class.getMethod("createHardwareBitmap",RenderNode.class,int.class,int.class).invoke(null,node,300,180);
            Bitmap pixels=rendered.copy(Bitmap.Config.ARGB_8888,false);
            check(pixels.getPixel(10,10)!=0,"output "+k);
            check(!pixels.sameAs(photo),"unchanged effect "+k);
            rendered.recycle();pixels.recycle();
        }
        WidgetLens lens=new WidgetLens();
        Shader source=new BitmapShader(photo,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
        RectF bounds=new RectF(40,35,260,145);
        for(int k=0;k<3;k++){
            RenderNode node=new RenderNode("Motion");node.setPosition(0,0,300,180);
            RecordingCanvas canvas=node.beginRecording();
            b.putInt("texture",k);
            check(fx.draw(canvas,photo,300,180,b,mask,.5f,-.2f,1.03f,1.11f,.65f,.5f),"moving layers");
            Paint glass=new Paint(3);
            glass.setShader(lens.get(k,source,bounds,30,47));
            check(glass.getShader()!=null,"glass compile");
            canvas.drawRoundRect(bounds,30,30,glass);
            node.endRecording();
            Bitmap rendered=(Bitmap)HardwareRenderer.class.getMethod("createHardwareBitmap",RenderNode.class,int.class,int.class).invoke(null,node,300,180);
            Bitmap pixels=rendered.copy(Bitmap.Config.ARGB_8888,false);
            check(pixels.getPixel(10,10)!=0 && pixels.getPixel(75,70)!=photo.getPixel(75,70),"glass pixels");
            pixels.recycle();rendered.recycle();
        }
        Bitmap cover=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);
        cover.eraseColor(Color.RED);
        ArtPalette palette=new ArtPalette();
        android.graphics.drawable.BitmapDrawable album=new android.graphics.drawable.BitmapDrawable(android.content.res.Resources.getSystem(),cover);
        int red=palette.get(album);cover.eraseColor(Color.BLUE);int blue=palette.get(album);
        check(Color.red(red)>Color.blue(red) && Color.blue(blue)>Color.red(blue) && palette.get(null)==0,"cover rebind");
        System.out.println("Glass, layered motion and album colour tests passed");
        check(photo.getPixel(15,15)==Color.WHITE,"original");
        System.out.println("Studio layout, history, sizing, palette, mask, and 4 wallpaper effects passed");
    }
}
