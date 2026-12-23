package dev.spider.hypermorph;
import dev.spider.hypermorph.fx.telon.NotifPop;
import dev.spider.hypermorph.fx.cc.VolumeFx;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import de.robv.android.xposed.XposedBridge;

final class Tune {
    static volatile boolean coloros;
    static volatile float colorosStag=450,colorosDrop=20,colorosBlur,colorosZoom=12,
        colorosSpeed=1,colorosBounce=1,colorosTrap=1,colorosFinger=1,colorosBg=.55f,colorosDim=.4f,colorosBack=.75f;
    static boolean popReady;
    private static ClassLoader plugin;
    private static boolean seenShade,seenPanel;
    static void opened(boolean shade){
        if(shade ? seenShade : seenPanel)return;
        if(shade)seenShade=true;else seenPanel=true;
        note(shade?"Shade wave started":"Control centre wave started");
        android.util.Log.i("HyperMorph.Centre",shade?"Shade wave started":"Control centre wave started");
    }
    static void note(String msg){XposedBridge.log("HyperMorph: "+msg);}
    static void error(String msg,Throwable t){note(msg+" "+t);}
    static volatile boolean keys,pinFace;
    private static volatile View mounted;
    static void engine(){
        if(dev.spider.hypermorph.fx.xp.XposedBridge.engine()==null)
            dev.spider.hypermorph.fx.xp.XposedBridge.setEngine(new dev.spider.hypermorph.fx.xp.LegacyEngine());
    }
    static void install(ClassLoader loader){
        engine();
        try{dev.spider.hypermorph.fx.Threads.init();}catch(Throwable t){error("Worker",t);}
        try{dev.spider.hypermorph.fx.cc.CcGlass.installFramework();}catch(Throwable t){error("Backdrop",t);}
        try{dev.spider.hypermorph.fx.cc.NotifGlass.install(loader);}catch(Throwable t){error("Banner glass",t);}
        try{dev.spider.hypermorph.fx.telon.Telon.install(loader);}catch(Throwable t){error("Curtain",t);}
        try{NotifPop.install(loader);popReady=true;}catch(Throwable t){error("Banner fallback",t);}
        try{VolumeFx.install(loader);}catch(Throwable t){error("Volume unavailable",t);}
        try{PanelChain.installShade(loader);}catch(Throwable t){error("Shade wave unavailable",t);}
    }
    static void attach(View v){
        View root=v.getRootView();
        if(mounted!=root){mounted=root;new KeyEntrance(root);}
        int id=root.getResources().getIdentifier("content_container","id","com.android.systemui");
        if(!(root.findViewById(id) instanceof ViewGroup group))return;
        for(int i=0;i<group.getChildCount();i++){
            Class<?> cls=group.getChildAt(i).getClass();
            if(cls.getName().endsWith(".ControlCenterWindowViewImpl")){
                installPlugin(cls.getClassLoader());
                ControlStudio.attach(root,group.getChildAt(i));
            }
        }
    }
    static synchronized void installPlugin(ClassLoader cl){
        if(plugin==cl)return;
        plugin=cl;
        try{ControlStudio.install(cl);}catch(Throwable t){error("Studio",t);}
        try{dev.spider.hypermorph.fx.cc.CcGlass.install(cl);}catch(Throwable t){error("Panel glass",t);}
        try{PanelChain.install(cl);}catch(Throwable t){error("Control centre unavailable",t);}
    }
    static void apply(Bundle b){
        ControlStudio.apply(b);
        colorosStag=Math.max(200,Math.min(900,14400f/b.getInt("waveGap",32)));
        colorosSpeed=390f/b.getInt("waveTime",390);
        colorosBounce=b.getInt("waveBounce",48)/48f;
        colorosFinger=b.getInt("follow",100)/100f;
        colorosTrap=b.getInt("trap",100)/100f;
        colorosDrop=b.getInt("drop",20);
        colorosBlur=b.getInt("rowBlur",0);
        colorosZoom=b.getInt("depthZoom",12);
        colorosDim=b.getInt("panelDim",40)/100f;
        coloros=b.getBoolean("wave") && android.animation.ValueAnimator.areAnimatorsEnabled();
        keys=b.getBoolean("keys");pinFace=b.getBoolean("pinFace");
        java.util.Map<String,String> m=new java.util.HashMap<>();
        dev.spider.hypermorph.fx.cc.CcGlass.lightCC=b.getBoolean("lightCC",true);
        m.put("kashiplus_cc_on",b.getBoolean("ccGlass")?"1":"0");
        m.put("kashiplus_cc_outline","0");
        m.put("kashiplus_cc_coloros",coloros?"1":"0");
        m.put("kashiplus_cc_blur",String.valueOf(b.getInt("ccBlur",8)));
        m.put("kashiplus_cc_refr",String.valueOf(b.getInt("lens",20)));
        dev.spider.hypermorph.fx.TuneStore.set(m);
        dev.spider.hypermorph.fx.cc.NotifGlass.enabled=b.getBoolean("bannerGlass");
        dev.spider.hypermorph.fx.cc.NotifGlass.tint=b.getInt("veil",35)/100f;
        dev.spider.hypermorph.fx.telon.Telon.strength=b.getBoolean("curtain")?b.getInt("bend",100)/100f:0;
        View host=mounted;
        if(host!=null)host.post(()->dev.spider.hypermorph.fx.cc.CcGlass.retune(host.getContext()));
        NotifPop.bounce=b.getInt("popBounce",60)/60f;
        NotifPop.speed=420f/b.getInt("popTime",420);
        NotifPop.blur=b.getInt("bannerBlur",70)/100f;
        NotifPop.enabled=b.getBoolean("popup");
        VolumeFx.size=b.getInt("volSize",82)/100f;
        VolumeFx.stretch=b.getInt("stretch",100)/100f;
        VolumeFx.haptics=b.getBoolean("volHaptic");
        VolumeFx.hideButtons=b.getBoolean("volHide");
        VolumeFx.enabled=b.getBoolean("volume");
    }
}
