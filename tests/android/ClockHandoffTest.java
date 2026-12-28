package dev.spider.hypermorph;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;

/** Exercise restoration of the two stock clock containers on Android, off screen. */
public final class ClockHandoffTest {
    private static void set(Object owner,String key,Object value) throws Exception {
        Field f=owner.getClass().getDeclaredField(key);
        f.setAccessible(true);
        f.set(owner,value);
    }

    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
    }

    private static void run()throws Exception {
        Looper.prepareMainLooper();
        Class<?> activity=Class.forName("android.app.ActivityThread");
        Object thread=activity.getMethod("systemMain").invoke(null);
        Context sys=(Context)activity.getMethod("getSystemContext").invoke(thread);
        Context app=new ContextWrapper(sys) {
            public Intent registerReceiver(BroadcastReceiver ignored,IntentFilter filter,int flags){return null;}
            public ContentResolver getContentResolver(){throw new UnsupportedOperationException();}
        };
        Hook hook=new Hook();
        Bundle config=new Bundle();
        config.putBoolean("dial",true);
        set(hook,"config",config);
        ClockLayer clock=new ClockLayer(hook,app,new Handler(Looper.getMainLooper()));
        set(hook,"clockLayer",clock);
        FrameLayout root=new FrameLayout(sys);
        FrameLayout back=new FrameLayout(sys), front=new FrameLayout(sys);
        root.addView(back);root.addView(front);
        View first=new View(sys),second=new View(sys),gone=new View(sys);
        back.addView(first);front.addView(second);front.addView(gone);
        clock.attach(root);
        Method mute=ClockLayer.class.getDeclaredMethod("mute",ViewGroup.class);
        mute.setAccessible(true);
        for(int cycle=0;cycle<12;cycle++){
            first.setAlpha(.74f);second.setAlpha(1);gone.setAlpha(0);
            set(clock,"host",front);
            front.getOverlay().add(clock);
            mute.invoke(clock,back);mute.invoke(clock,front);
            check(first.getAlpha()==0 && second.getAlpha()==0,"custom layer mutes stock children");
            // A vendor animation can regain ownership before the next pre-draw.
            if(cycle%2==0)second.setAlpha(.45f);
            if(cycle%3==0)hook.screenChanged(false);
            for(int i=0;i<4;i++)check(clock.onPreDraw(),"allow ambient frame");
            check(first.getAlpha()==.74f,"original opacity restored");
            check(second.getAlpha()==(cycle%2==0?.45f:1f),"preserve vendor transition");
            check(gone.getAlpha()==0,"hidden native child stays hidden");
            check(clock.getCallback()==null,"custom drawable detached");
        }
        System.out.println("Passed 12 clock handoffs and 48 ambient pre-draw checks on Android");
    }
    public static void main(String[] args){
        try{run();System.exit(0);}
        catch(Throwable error){error.printStackTrace();System.exit(1);}
    }
}
