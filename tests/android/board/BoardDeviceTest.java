package dev.spider.hypermorph;
import android.content.Context;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.lang.reflect.*;

/** Off-screen geometry test on Android. Mock MIUI's adapter and use real Android views. */
public class BoardDeviceTest {
    static Context ctx;
    public static class Record {
        public String spec;
        public Record tile=this;
        public String getTileLabel(){return spec;}
    }
    public static class Holder {public Record item=new Record();}
    static class QSCardItemView extends FrameLayout {QSCardItemView(){super(ctx);}}
    static class QSTileItemView extends FrameLayout {QSTileItemView(){super(ctx);}}
    static class DeviceCenterEntryFrameLayout extends FrameLayout {DeviceCenterEntryFrameLayout(){super(ctx);}}
    static class ToggleSliderView extends FrameLayout {ToggleSliderView(){super(ctx);}}
    static class MediaPlayerPanel extends FrameLayout {MediaPlayerPanel(){super(ctx);}}
    public static class Grid extends FrameLayout {
        Map<View,Holder> attached=new HashMap<>();
        Grid(){super(ctx);}
        public Grid getAdapter(){return this;}
        public int getItemCount(){return getChildCount();}
        public Holder getChildViewHolder(View v){return attached.get(v);}
        void add(View v,String id){
            Holder h=new Holder();h.item.spec=id;attached.put(v,h);
            addView(v,new FrameLayout.LayoutParams(160,160));
        }
    }
    static void check(boolean ok,String desc){if(!ok)throw new AssertionError(desc);}
    static void run() throws Exception {
        Looper.prepareMainLooper();
        Class<?> activity=Class.forName("android.app.ActivityThread");
        Object thread=activity.getMethod("systemMain").invoke(null);
        ctx=(Context)activity.getMethod("getSystemContext").invoke(thread);
        Grid rv=new Grid();
        rv.add(new Space(ctx),"top");
        rv.add(new QSCardItemView(),"wifi");rv.add(new QSCardItemView(),"bt");
        MediaPlayerPanel media=new MediaPlayerPanel();
        for(int i=0;i<5;i++)media.addView(new View(ctx));
        LinearLayout audio=new LinearLayout(ctx);
        for(int i=0;i<3;i++)audio.addView(new ImageView(ctx));
        media.addView(audio);rv.add(media,"player");
        rv.add(new ToggleSliderView(),"light");rv.add(new ToggleSliderView(),"volume");
        rv.add(new DeviceCenterEntryFrameLayout(),"devices");
        rv.add(new QSTileItemView(),"mute");
        for(int i=0;i<28;i++)rv.add(new QSTileItemView(),"tile"+i);
        rv.add(new Space(ctx),"bottom");
        BoardLayout host=new BoardLayout();
        Method bind=BoardLayout.class.getDeclaredMethod("bind",ViewGroup.class,CentreProfile.class);
        bind.setAccessible(true);
        CentreProfile p=CentreProfile.read(CentreProfile.COLOR);
        for(int screen:new int[]{1600,2560}){
            rv.measure(1073741824+699,1073741824+screen);rv.layout(0,0,699,screen);
            bind.invoke(host,rv,p);
            check(host.controls.size()==35,"All controls bound");
            Board initial=host.plan;
            for(Board.Slot s:initial.slots)for(int w=1;w<=4;w++)for(int h=1;h<=4;h++){
                Board b=initial.size(s.id,w,h);
                bind.invoke(host,rv,p.layout(b));
                View v=host.controls.get(s.id);
                check(v.getWidth()>w*174-34 && v.getHeight()>h*197-34,s.id+" dimensions");
                for(View other:host.controls.values()){
                    if(other!=v)check(other.getRight()<=v.getLeft()||other.getLeft()>=v.getRight()||
                        other.getBottom()<=v.getTop()||other.getTop()>=v.getBottom(),"overlap "+s.id);
                }
            }
            bind.invoke(host,rv,p.layout(initial.visibility("wifi",false).exchange("@player","mute",true)));
            check(host.controls.get("wifi").getRight()<0,"hide");
            check(host.controls.get("mute").getHeight()>340,"replace");
            bind.invoke(host,rv,p);
            check(host.controls.get("wifi").getLeft()>=0,"restore");
            System.out.println("Android "+screen+"px height, 35 controls × 16 sizes, hide, swap and restore passed");
        }
        FrameLayout tablet=new FrameLayout(ctx);
        tablet.addView(rv,699,1600);
        tablet.measure(1073741824+2560,1073741824+1600);tablet.layout(0,0,2560,1600);
        Board initial=host.plan;
        CentreProfile separate=p.layout(initial.visibility("wifi",false),true);
        for(int scale:new int[]{80,87,93,100}){
            bind.invoke(host,rv,separate.change(CentreProfile.SCALE,scale));
            View wifi=host.controls.get("wifi");
            check(wifi.getLeft()>=699*(100-scale)/100,"right aligned");
            if(scale<100)check(Math.abs(media.getWidth()-media.getHeight())<=1,"square player");
            if(scale==87)check(Math.abs(media.getWidth()-274)<=2,"reference width");
            check(scale==100?rv.getClipBounds()==null:rv.getClipBounds().bottom<rv.getHeight(),"gesture inset");
            for(View v:host.controls.values())check(v.getRight()<=699,"right edge");
        }
        bind.invoke(host,rv,separate);
        tablet.measure(1073741824+1600,1073741824+2560);tablet.layout(0,0,1600,2560);
        bind.invoke(host,rv,separate);
        check(host.controls.get("wifi").getRight()<0 && rv.getClipBounds()!=null,"portrait layout");
        check(Math.abs(media.getWidth()-265)<=2 && Math.abs(media.getWidth()-media.getHeight())<=1,"portrait player");
        for(int scale:new int[]{80,84,95,100}){
            bind.invoke(host,rv,separate.change(CentreProfile.PORTRAIT_SCALE,scale));
            check(Math.abs(host.pitch-699*scale/400f)<.01f,"portrait size");
            check((scale==100)==(rv.getClipBounds()==null),"restore gesture inset");
        }
        System.out.println("Landscape 80-100%, square media, right alignment and independent portrait passed");
    }
    public static void main(String[] args){
        try{run();System.exit(0);}catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
