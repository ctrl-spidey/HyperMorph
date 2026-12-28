package dev.spider.hypermorph;

import android.content.Context;
import android.animation.ValueAnimator;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.FileOutputStream;
import java.lang.reflect.Field;

/** Offscreen System UI controls and media gestures. No media sessions or real notifications. */
public final class PlayerDeviceTest {
    static Context ctx;
    static float dp;
    static final class Panel extends FrameLayout {
        public int mStatusBarState=1;
        Panel(){super(ctx);}
        public boolean isShown(){return true;}
    }
    static final class Row extends View {
        public int actual;
        Row(){super(ctx);actual=Math.round(42*dp);layout(0,0,Math.round(300*dp),actual);}
    }

    static void stackCheck(Panel panel,LockPlayer player,boolean expected)throws Exception{
        Row row=new Row();
        java.util.ArrayList<View> rows=new java.util.ArrayList<>();
        rows.add(row);
        LockStack stack=new LockStack();
        check(stack.prepare(panel,rows,Row.class.getField("actual"),new Bundle(),player),"sample row");
        check(stack.visible(0)==expected,"notification visibility during player expansion");
        check(row.getAlpha()==1 && row.getVisibility()==View.VISIBLE,"native row left untouched");
        stack.reset();
    }

    static final class Header extends FrameLayout {
        Header(){super(ctx);}
        public boolean isShown(){return true;}
    }
    static class Icon extends ImageView {
        Icon(){super(ctx);}
        public boolean isShown(){return getVisibility()==VISIBLE;}
        public boolean isAttachedToWindow(){return true;}
    }
    static class Label extends TextView {
        Label(String s){super(ctx);setText(s);}
        public boolean isShown(){return true;}
        public boolean isAttachedToWindow(){return true;}
    }
    static final class Progress extends SeekBar {
        int down,up,cancel;
        Progress(){super(ctx);}
        public boolean isShown(){return true;}
        public boolean dispatchTouchEvent(MotionEvent e){
            if(e.getAction()==MotionEvent.ACTION_DOWN)down++;
            if(e.getAction()==MotionEvent.ACTION_CANCEL)cancel++;
            if(e.getAction()==MotionEvent.ACTION_UP)up++;
            return super.dispatchTouchEvent(e);
        }
    }
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    static void add(Header h,View v,String name,int w,int height){
        int id=ctx.getResources().getIdentifier(name,"id","com.android.systemui");
        check(id!=0,"native id "+name);
        v.setId(id);
        h.addView(v,Math.round(w*dp),Math.round(height*dp));
    }
    static final int EXACT=View.MeasureSpec.EXACTLY;
    static void size(Panel p,int w,int h){
        p.measure(EXACT+Math.round(w*dp),EXACT+Math.round(h*dp));
        p.layout(0,0,p.getMeasuredWidth(),p.getMeasuredHeight());
    }
    private static void set(GlassDial dial, String key, Object value) throws Exception {
        Field f=GlassDial.class.getDeclaredField(key); f.setAccessible(true); f.set(dial,value);
    }
    static long time;
    static boolean send(LockPlayer player,Panel p,int a,float x,float y,int ms){
        if(a==0)time=SystemClock.uptimeMillis();
        MotionEvent e=MotionEvent.obtain(time,time+ms,a,x*dp,y*dp,0);
        try{return player.touch(p,e);}finally{e.recycle();}
    }
    static void tap(LockPlayer player,Panel p,float x,float y){
        check(send(player,p,0,x,y,0),"accepted down");
        check(send(player,p,1,x,y,45),"accepted up");
    }
    static void frame(LockPlayer player, Panel p, Bundle prefs, String path)throws Exception{
        player.prepare(p,prefs);
        Bitmap image=Bitmap.createBitmap(p.getWidth(),p.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(image);
        canvas.drawColor(0xffa6adbc);
        player.draw(canvas);
        if(path!=null)try(FileOutputStream out=new FileOutputStream(path)){
            image.compress(Bitmap.CompressFormat.PNG,100,out);
        }
        image.recycle();
    }
    static void run(String dir)throws Exception{
        Looper.prepareMainLooper();
        if (Typeface.DEFAULT == null) {
            var fonts = Typeface.class.getDeclaredMethod("loadPreinstalledSystemFontMap");
            fonts.setAccessible(true);
            fonts.invoke(null);
        }
        Class<?> at=Class.forName("android.app.ActivityThread");
        Object thread=at.getMethod("systemMain").invoke(null);
        Context sys=(Context)at.getMethod("getSystemContext").invoke(thread);
        ctx=sys.createPackageContext("com.android.systemui",0);
        dp=ctx.getResources().getDisplayMetrics().density;
        Panel p=new Panel();
        Header h=new Header();
        p.addView(h,-1,Math.round(160*dp));
        Label title=new Label("Evening Light");
        add(h,title,"header_title",140,25);
        add(h,new Label("Sample artist"),"header_artist",140,20);
        add(h,new Label("1:14"),"media_elapsed_time",60,18);
        add(h,new Label("3:42"),"media_total_time",60,18);
        Icon art=new Icon();
        Bitmap cover=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
        Paint brush=new Paint(3);
        brush.setShader(new LinearGradient(32,20,200,240,0xff5b4787,0xffff9964,Shader.TileMode.CLAMP));
        Canvas drawing=new Canvas(cover);
        drawing.drawPaint(brush);
        brush.setShader(null);brush.setColor(0xffffd891);
        drawing.drawCircle(146,142,54,brush);
        brush.setColor(0xff39284a);drawing.drawCircle(121,370,204,brush);
        art.setImageBitmap(cover);
        add(h,art,"album_art_image",80,80);
        int[] clicks={0,0,0};
        int[] icons={android.R.drawable.ic_media_previous,android.R.drawable.ic_media_play,android.R.drawable.ic_media_next};
        Icon[] controls=new Icon[3];
        for(int i=0;i<3;i++){
            final int index=i;
            Icon button=controls[i]=new Icon();
            button.setImageResource(icons[i]);
            button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            button.setPadding(16,16,16,16);
            button.setOnClickListener(v->clicks[index]++);
            add(h,button,"action"+(i+1),48,48);
        }
        Progress seek=new Progress();
        seek.setProgress(33);
        add(h,seek,"media_progress_bar",200,24);
        LockPlayer player=new LockPlayer(Panel.class.getField("mStatusBarState"),Header.class);
        Field field=LockPlayer.class.getDeclaredField("layout");field.setAccessible(true);
        PlayerLayout m=(PlayerLayout)field.get(player);
        Bundle b=new Bundle();
        b.putBoolean("player",true);b.putBoolean("motionPaused",true);
        b.putBoolean("immersive",true);b.putBoolean("dial",true);
        for(int[] dims:new int[][]{{360,800},{320,568},{800,360},{1280,800},{800,1280}}){
            player.reset();
            int w=dims[0],height=dims[1];
            String file=dir==null?null:dir+"/"+w;
            size(p,w,height);
            frame(player,p,b,file==null?null:file+"-closed.png");
            check(player.replaces(h),"header bound at "+w+" "+player.report());
            for(int i=0;i<3;i++){
                int prev=clicks[i];
                tap(player,p,m.button(i),m.controls);
                check(clicks[i]==prev+1,"action "+i);
            }
            float x=m.artX+18,y=m.artY+18;
            send(player,p,0,x,y,0);
            send(player,p,2,x,y-m.travel()*.63f,80);
            check(player.expansion()>.2f && player.expansion()<.9f,"gesture follows finger");
            frame(player,p,b,file==null?null:file+"-drag.png");
            send(player,p,3,x,y-80,120);
            check(player.expansion()==0,"gesture cancelled");
            frame(player,p,b,null);
            tap(player,p,x,y);
            frame(player,p,b,file==null?null:file+"-open.png");
            check(player.expansion()==1,"tap expands");
            stackCheck(p,player,false);
            if (w<height) {
                Bundle config=new Bundle(b);
                config.putInt("slot0",1);config.putInt("slot1",2);config.putInt("slot2",3);
                config.putInt("widgetGlass",0);
                GlassDial dial=new GlassDial();
                Bitmap clock=Bitmap.createBitmap(p.getWidth(),p.getHeight(),Bitmap.Config.ARGB_8888);
                Canvas c=new Canvas(clock);
                for(int percent : new int[]{55,80,120}){
                    config.putInt("rowSize",percent);
                    // Supply clock content locally. app_process has no Settings provider identity.
                    set(dial,"immersiveDate",true); set(dial,"time","05:42");
                    set(dial,"dateText","Dec 28  Mon"); set(dial,"minute",System.currentTimeMillis()/60000);
                    dial.draw(c,ctx,p.getWidth(),p.getHeight(),config,null,.57f,player.clockLimit(),LockWidgets.SAMPLES,false);
                    check(!dial.touchBounds.isEmpty() && !dial.widgetBounds.isEmpty(),"clock and widget row rendered");
                    check(dial.touchBounds.bottom<dial.widgetBounds.top,"clock clears widgets");
                    check(dial.widgetBounds.bottom<player.clockLimit(),"widgets clear player");
                }
                clock.recycle();
            }
            float line=m.timeline;
            int before=seek.up;
            send(player,p,0,m.center,line,0);
            send(player,p,2,m.right-40,line,100);
            send(player,p,1,m.right-40,line,150);
            check(seek.up==before+1 && seek.getProgress()>75,"native seek");
            send(player,p,0,m.center,line,0);
            send(player,p,3,m.center,line,100);
            check(seek.cancel==seek.up,"cancel seek");
            send(player,p,0,m.center,m.top+36,0);
            send(player,p,2,m.center,m.top+36+m.travel(),100);
            send(player,p,1,m.center,m.top+36+m.travel(),120);
            check(player.expansion()==0,"drag closes");
            stackCheck(p,player,true);
            controls[1].setVisibility(View.INVISIBLE);
            player.prepare(p,b);check(!player.replaces(h),"native fallback");
            controls[1].setVisibility(View.VISIBLE);
            p.mStatusBarState=0;
            player.prepare(p,b);check(!player.replaces(h),"stock shade");
            p.mStatusBarState=1;
            System.out.println("Passed Android media checks at "+w+" x "+height+" dp");
        }
        player.reset();
        size(p,360,800);
        b.putBoolean("motionPaused",false);
        frame(player,p,b,null);
        if (ValueAnimator.areAnimatorsEnabled()) {
            tap(player,p,m.artX+20,m.artY+20);
            Field anim=LockPlayer.class.getDeclaredField("tween");anim.setAccessible(true);
            ValueAnimator a=(ValueAnimator)anim.get(player);
            check(a!=null && a.isRunning(),"animated open");
            a.setCurrentFraction(.12f);
            frame(player,p,b,null);
            float partial=player.expansion();
            check(partial>0 && partial<1,"animated intermediate position");
            send(player,p,0,m.center,m.top+20,0);
            check(!a.isRunning() && partial==player.expansion(),"catch at same position");
            send(player,p,2,m.center,m.top+10+m.travel(),100);
            send(player,p,1,m.center,m.top+10+m.travel(),130);
            a.end();
            check(player.expansion()==0,"reverse direction mid-flight");
            title.setText("A new track with a very long title that should stay clear of controls");
            player.onPreDraw();
            frame(player,p,b,null);
            tap(player,p,m.artX+20,m.artY+20);
            check(a.isRunning(),"animation reused");
            player.reset();
            check(!a.isRunning() && !player.replaces(h),"sleep cancels animation");
            System.out.println("Passed Android animation, interruption, title update and sleep checks");
        }
        b.putBoolean("playerLarge",true);
        art.setVisibility(View.GONE);
        frame(player,p,b,null);
        check(player.expansion()==1 && !m.largeArt && m.opened==178,"compact player without art");
        check(!send(player,p,0,180,799,0),"bottom gesture kept native");
        player.reset();
        check(!send(player,p,0,100,100,0),"no touches after sleep");
    }
    public static void main(String[] args){
        try {run(args.length==0?null:args[0]);System.exit(0);}
        catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
