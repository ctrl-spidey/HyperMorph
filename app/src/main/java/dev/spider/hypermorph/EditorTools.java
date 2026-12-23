package dev.spider.hypermorph;

import android.content.*;
import android.os.Bundle;
import de.robv.android.xposed.*;
import static de.robv.android.xposed.XposedHelpers.*;

/** Only affect the lock editor. Leave form factor, model, region and service checks intact. */
final class EditorTools {
    static final String THEMES="com.android.thememanager";
    static volatile boolean enabled,router;
    static void refresh(Context c){
        if(c==null)return;
        try{
            Bundle config=c.getContentResolver().call(Prefs.URI,"style","tools",null);
            enabled=config!=null && config.getBoolean("tools");
            router=enabled && new Intent("miui.intent.action.AI_ROUTER").setPackage(THEMES)
                .resolveActivity(c.getPackageManager())!=null;
        }catch(Throwable ignored){enabled=router=false;}
    }
    // Themes 11.5.3.1 on ruan looks for a tablet dialog when the editor
    // opens a picker activity. Use its direct activity-result route instead.
    private static void installPicker(ClassLoader loader){
        if(!"ruan".equals(android.os.Build.DEVICE))return;
        Class<?> fragment=findClassIfExists("androidx.fragment.app.Fragment",loader);
        if(fragment==null)return;
        XposedBridge.hookAllMethods(fragment,"startActivityForResult",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam p){
                if(!enabled || p.args.length<2 || !(p.args[0] instanceof Intent in)
                    || !Integer.valueOf(113).equals(p.args[1]) || !THEMES.equals(in.getPackage())
                    || !"miui.intent.action.THEME_WALLPAPER_PICKER_PAGE_AOD".equals(in.getAction())
                    || !in.getBooleanExtra("editEntrance",false) || in.hasExtra("caller"))return;
                try{
                    Context context=(Context)callMethod(p.thisObject,"getActivity");
                    if(context==null || context.getPackageManager().getPackageInfo(THEMES,0).getLongVersionCode()!=11531)return;
                    android.util.Log.i("HyperMorph","Wallpaper picker direct return, source="+in.getIntExtra("openSource",-1));
                    p.args[0]=new Intent(in).putExtra("openSource",6).putExtra("caller","custom");
                }catch(Exception e){android.util.Log.w("HyperMorph","Wallpaper picker compatibility unavailable",e);}
            }
        });
    }
    static void install(ClassLoader loader){
        installPicker(loader);
        String base="com.miui.keyguard.editor.";
        Class<?> handler=findClassIfExists(base+"utils.segment.ImageSegmentHandler",loader);
        if(handler!=null)XposedBridge.hookAllMethods(handler,"init",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam p){
                if(p.args.length>0 && p.args[0] instanceof Context c)refresh(c);
            }
        });
        Class<?> editor=findClassIfExists(base+"EditorActivity",loader);
        if(editor!=null)XposedBridge.hookAllMethods(editor,"onCreate",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam p){
                refresh((Context)p.thisObject);
                android.util.Log.i("HyperMorph","Extra editor tools "+enabled+" AI router "+router);
            }
        });
        Class<?> device=findClassIfExists(base+"utils.DeviceUtil",loader);
        if(device!=null)XposedBridge.hookAllMethods(device,"isSupportHierarchyDevices",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){if(enabled && !p.hasThrowable())p.setResult(true);}
        });
        Class<?> ai=findClassIfExists(base+"edit.aiwapper.AIWallPaperManager",loader);
        if(ai!=null)XposedBridge.hookAllMethods(ai,"isSupportedDevice",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){if(router && !p.hasThrowable())p.setResult(true);}
        });
    }
}
