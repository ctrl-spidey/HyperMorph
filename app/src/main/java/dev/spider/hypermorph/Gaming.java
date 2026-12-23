package dev.spider.hypermorph;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import java.util.*;
import de.robv.android.xposed.*;
import dev.spider.hypermorph.fx.AutoPause;
import dev.spider.hypermorph.fx.Exclude;

/** Re-evaluate only on task events, Game Turbo changes or preference changes. */
final class Gaming {
    private Handler worker;
    private ActivityManager tasks;
    private Runnable changed;
    private volatile Set<String> selected=Collections.emptySet();
    private boolean enabled, paused;
    private final Runnable check=()->{
        boolean next=active();
        if(next!=paused)changed.run();
    };
    void install(ClassLoader loader){
        XC_MethodHook callback=new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){
                if(!selected.isEmpty())schedule();
            }
        };
        for(String name:new String[]{"com.android.systemui.shared.system.TaskStackChangeListeners$Impl",
                "com.android.wm.shell.common.TaskStackListenerImpl"}){
            Class<?> cls=XposedHelpers.findClassIfExists(name,loader);
            if(cls==null)continue;
            for(String method:new String[]{"onTaskStackChanged","onTaskMovedToFront"})
                XposedBridge.hookAllMethods(cls,method,callback);
        }
    }
    private void schedule(){
        Handler h=worker;
        if(h==null)return;
        h.removeCallbacks(check);
        h.postDelayed(check,60);
    }
    void connect(Context c,Handler h,Runnable onChange){
        worker=h;changed=onChange;tasks=c.getSystemService(ActivityManager.class);
        AutoPause.install(c,true,this::schedule);
    }
    void configure(Bundle b){
        enabled=b.getBoolean("gaming");
        selected=enabled?Exclude.parse(b.getString("games")):Collections.emptySet();
        AutoPause.configure(Collections.singletonMap(AutoPause.KEY_GAME,enabled?"1":"0"));
    }
    @SuppressWarnings("deprecation")
    private boolean active(){
        if(!enabled)return false;
        if(AutoPause.active())return true;
        if(selected.isEmpty())return false;
        try{
            List<ActivityManager.RunningTaskInfo> top=tasks.getRunningTasks(1);
            return !top.isEmpty() && top.get(0).topActivity!=null &&
                selected.contains(top.get(0).topActivity.getPackageName());
        }catch(RuntimeException ignored){return false;}
    }
    Bundle effective(Bundle saved){
        boolean next=saved!=Bundle.EMPTY && active();
        if(next!=paused)Tune.note("Gaming mode "+(next?"paused effects":"restored effects"));
        paused=next;
        dev.spider.hypermorph.fx.cc.CcGlass.gamePaused=next;
        if(!next)return saved;
        Bundle out=new Bundle(saved);
        for(String key:new String[]{"wave","ccGlass","bannerGlass","curtain","popup","volume","glass","motion","blur"})
            out.putBoolean(key,false);
        for(String key:new String[]{"wake","tilt","widgetGlass","musicTint"})out.putInt(key,0);
        out.putBoolean("motionPaused",true);
        return out;
    }
}
