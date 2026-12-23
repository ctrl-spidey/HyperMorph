package dev.spider.hypermorph;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.util.Log;
import java.util.*;
import java.lang.reflect.*;
import de.robv.android.xposed.*;
import static de.robv.android.xposed.XposedHelpers.*;

final class StyleCarousel {
    static final String[] NAMES=Faces.NAMES;
    static final String TAG="HyperMorph", KEY="hm.carousel";
    private final Activity activity;
    private final View pager;
    private final IdentityHashMap<Object,Integer> items=new IdentityHashMap<>();
    private final Bundle[] drafts=new Bundle[NAMES.length];
    private final Bitmap[] papers=new Bitmap[NAMES.length];
    private final boolean[] loading=new boolean[NAMES.length];
    private final Map<Long,Bundle> saved=new HashMap<>();
    private final Bundle active;
    private final long activeId;
    private Object selected;
    private boolean customising;
    private Bundle editing,pending;
    private boolean applying,explicitStock;
    private final boolean activeVideo;
    private static void complete(Activity a){
        StyleCarousel s=(StyleCarousel)getAdditionalInstanceField(a,KEY);
        if(s==null || !s.applying)return;
        s.applying=false;
        Bundle draft=s.pending;
        s.pending=null;
        try{
            if(draft==null && !s.explicitStock && s.active.getBoolean("dial") && s.active.getBoolean("immersive")
                    && !s.activeVideo && LiveWallpaper.active(a)){
                // A wallpaper-only change to video must not disable the previous dial.
                draft=new Bundle(s.active);
                draft.remove("mask");draft.remove("maskId");draft.remove("maskWallpaper");
            }
            if(draft==null){
                NativeEditor.style(a,"stockApplied",null);
                return;
            }
            if(LiveWallpaper.active(a)){
                draft.remove("mask");draft.remove("maskId");draft.remove("maskWallpaper");
            }
            if(!draft.getString("mask","").isEmpty()){
                WallpaperManager wm=WallpaperManager.getInstance(a);
                int id=wm.getWallpaperId(WallpaperManager.FLAG_LOCK);
                if(id<0)id=wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
                draft.putInt("maskWallpaper",id);
                Log.i(TAG,"Depth bound to wallpaper "+id);
            }
            draft.putLong("setId",SavedStyles.activeId(a));
            NativeEditor.style(a,"immersive",draft);
            Log.i(TAG,"Applied "+NAMES[draft.getInt("face")]+" size="+draft.getInt("immersiveSize")+" weight="+draft.getInt("stroke"));
        }catch(Throwable t){NativeEditor.failure(a,t);}
    }
    private NativeEditor.Preview preview;
    private static final String PRESET="kg_hm16_";
    private static final String EDIT="hm.edit";
    private static final String DIR="/product/media/wallpaper/";
    private static final ThreadLocal<NativeEditor.Preview> opening=new ThreadLocal<>();
    static String maskPath(int index){
        return Wallpapers.findMask(Faces.WALLS[index]);
    }
    private static String config(Context context,int index)throws Exception{
        String json;
        try(java.io.InputStream in=context.getAssets().open("config/kg_classic_max_style1.json")){
            json=new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        }
        org.json.JSONObject template=new org.json.JSONObject(json);
        org.json.JSONObject lock=template.getJSONObject("lockscreenInfo");
        org.json.JSONObject info=lock.getJSONObject("wallpaperInfo");
        info.put("source",Faces.WALLS[index]);
        String mask=maskPath(index);
        info.put("mask",mask);info.put("magicType",mask==null?0:20000);
        info.put("supportSubject",mask!=null);
        template.getJSONObject("homeInfo").getJSONObject("wallpaperInfo").put("source",Faces.WALLS[index]);
        return template.toString();
    }
    private StyleCarousel(Activity a,View v,boolean newSet){
        activity=a;pager=v;
        activeId=SavedStyles.activeId(a);
        activeVideo=LiveWallpaper.active(a);
        Bundle requestActive=new Bundle();requestActive.putLong("setId",activeId);
        active=NativeEditor.style(a,"active",newSet?null:requestActive);
        if(newSet){
            customising=true;
            // No catalogue in CommonEditorActivity. Start with Xiaomi's clock
            // and offer a fresh draft without any old wallpaper mask.
            if(!active.getBoolean("immersive"))drafts[0]=NativeEditor.style(a,"read",new Bundle());
            return;
        }
        for(int i=0;i<NAMES.length;i++){
            Bundle request=new Bundle();request.putInt("face",i);
            drafts[i]=NativeEditor.style(a,"read",request);
        }
    }
    private static Activity activity(View v){
        Context c=v.getContext();
        while(c instanceof ContextWrapper){
            if(c instanceof Activity)return (Activity)c;
            c=((ContextWrapper)c).getBaseContext();
        }
        return null;
    }
    private static StyleCarousel session(View v){
        Activity a=activity(v);
        return a==null?null:(StyleCarousel)getAdditionalInstanceField(a,KEY);
    }
    private static int id(View v,String name){
        return v.getResources().getIdentifier(name,"id","com.miui.aod");
    }
    // A history folder is named for the time it was archived, not when it
    // was applied. Match its original updateTemplate value instead.
    private java.io.File historyFolder(long id){
        return new java.io.File(activity.createDeviceProtectedStorageContext().getFilesDir(),
            "templates/"+(id>0?"history/"+id:"current"));
    }
    private Bundle resolve(Object bean){
        if(bean==null)return null;
        Integer index=items.get(bean);
        if(index!=null)return drafts[index];
        try{
            if(callMethod(bean,"getPreset")!=null)return null;
            Object current=callMethod(bean,"getCurrent");
            Object history=callMethod(bean,"getHistory");
            if(current!=null || history!=null && ((Number)callMethod(history,"isCurrent")).intValue()!=0){
                return active.getBoolean("immersive") && active.getBoolean("dial")?active:null;
            }
            if(history==null)return null;
            long id=((Number)callMethod(history,"getId")).longValue();
            if(saved.containsKey(id))return saved.get(id);
            Object config=callMethod(history,"getAccessConfig");
            long stamp=config!=null?((Number)callMethod(config,"getUpdateTemplate")).longValue():0;
            if(stamp<=0){
                java.io.File f=new java.io.File(historyFolder(id),"config");
                if(f.isFile() && f.length()<131072)
                    stamp=new org.json.JSONObject(java.nio.file.Files.readString(f.toPath())).optLong("updateTemplate");
            }
            Bundle value=null;
            if(stamp>0){
                Bundle request=new Bundle();request.putLong("setId",stamp);
                Bundle result=NativeEditor.style(activity,"saved",request);
                if(result.getBoolean("immersive"))value=result;
            }
            saved.put(id,value);
            return value;
        }catch(Throwable t){Log.w(TAG,"Set lookup",t);return null;}
    }
    static void install(ClassLoader loader){
        try{EditorTools.install(loader);}catch(Throwable e){Log.w(TAG,"Extra tools unavailable",e);}
        try{
            String base="com.miui.keyguard.editor.homepage.view.";
            XposedBridge.hookAllMethods(findClass("com.miui.keyguard.editor.utils.FileUtil",loader),"readFileFromAssets",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p)throws Throwable{
                    if(p.args.length!=2||!(p.args[1] instanceof String path)||!path.contains(PRESET))return;
                    for(int i=0;i<NAMES.length;i++)if(path.contains(PRESET+i+"." )||path.contains(PRESET+i+"_")){
                        p.setResult(config((Context)p.args[0],i));return;
                    }
                }
            });
            Class<?> cross=findClass(base+"CrossViewPager",loader);
            Class<?> holder=findClass(base+"adapter.TemplatePreviewViewHolder",loader);
            Class<?> item=findClass("com.miui.keyguard.editor.homepage.bean.TemplateItemBean",loader);
            Method bound=holder.getDeclaredMethod("onViewHolderBound",item,int.class);
            Method customize=cross.getDeclaredMethod("onTemplateCustomized",int.class,int.class,item,int.class);
            findAndHookMethod(Activity.class,"onDestroy",new XC_MethodHook(){
                protected void afterHookedMethod(MethodHookParam p){
                    removeAdditionalInstanceField(p.thisObject,KEY);
                }
            });
            // Only hand control back to the stock clock after Xiaomi reports success.
            Class<?> editor=findClass("com.miui.keyguard.editor.EditorActivity",loader);
            XposedBridge.hookAllMethods(editor,"dispatchTouchEvent",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    StyleCarousel s=(StyleCarousel)getAdditionalInstanceField(p.thisObject,KEY);
                    if(s!=null && s.preview!=null && s.preview.b==s.editing &&
                        s.preview.dispatchCorner((MotionEvent)p.args[0]))p.setResult(true);
                }
            });
            XposedBridge.hookAllMethods(editor,"onApplyCompletedAction",new XC_MethodHook(){
                protected void afterHookedMethod(MethodHookParam p){
                    if(!p.hasThrowable() && Boolean.TRUE.equals(p.args[0]))complete((Activity)p.thisObject);
                }
            });
            // The customised lock screen exits via the edit transaction directly.
            // It never enters EditorActivity.onApplyCompletedAction on ruan.
            Class<?> transaction=findClassIfExists("com.miui.keyguard.editor.edit.EditFragment$applyTransaction$1",loader);
            if(transaction!=null)XposedBridge.hookAllMethods(transaction,"onApplied",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    if(!Boolean.TRUE.equals(p.args[0]))return;
                    Object fragment=getObjectField(p.thisObject,"this$0");
                    Activity a=(Activity)callMethod(fragment,"getActivity");
                    if(a!=null)complete(a);
                }
            });
            Class<?> currentHolder=findClassIfExists(base+"adapter.MyTemplateViewHolder",loader);
            if(currentHolder!=null)XposedBridge.hookAllMethods(currentHolder,"onViewHolderBound",new XC_MethodHook(){
                protected void afterHookedMethod(MethodHookParam p){
                    if(((Method)p.method).isBridge() || p.hasThrowable())return;
                    View root=(View)getObjectField(p.thisObject,"itemView");
                    StyleCarousel s=session(root);
                    if(s==null)return;
                    Object holder=p.thisObject,bean=p.args[0];
                    root.post(()->s.bindCurrent(holder,bean));
                }
            });
            Class<?> effects=findClassIfExists("com.miui.keyguard.editor.edit.base.EffectsTemplateView",loader);
            if(effects!=null){
                for(String name:new String[]{"onHierarchySelected","onWallpaperChanged"}){
                    XposedBridge.hookAllMethods(effects,name,new XC_MethodHook(){
                        protected void afterHookedMethod(MethodHookParam p){
                            StyleCarousel s=session((View)p.thisObject);
                            if(s==null || s.preview==null || s.preview.template!=p.thisObject || p.hasThrowable())return;
                            if(name.equals("onHierarchySelected"))s.preview.depth.nativeSelection(p.args[0]);
                            else s.preview.depth.wallpaperChanged(p.args[0]);
                        }
                    });
                }
            }
            XposedBridge.hookMethod(bound,new XC_MethodHook(){
                protected void afterHookedMethod(MethodHookParam p){
                    try{
                        View root=(View)getObjectField(p.thisObject,"itemView");
                        StyleCarousel s=session(root);
                        if(s!=null)s.bind(root,p.args[0]);
                    }catch(Throwable e){Log.w(TAG,"Card bind",e);}
                }
            });
            XposedBridge.hookMethod(customize,new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    StyleCarousel s=session((View)p.thisObject);
                    if(s==null)return;
                    s.selected=p.args[2];s.customising=true;s.explicitStock=false;
                    Bundle begin=s.resolve(s.selected);
                    s.applying=false;s.pending=null;s.preview=null;
                    s.editing=begin==null?null:new Bundle(begin);
                    Log.i(TAG,"Customise "+(begin==null?"Xiaomi":NAMES[begin.getInt("face")]));
                }
            });
            Class<?> main=findClass("com.miui.keyguard.editor.homepage.MainFragment",loader);
            XposedBridge.hookAllMethods(main,"onApply",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    Activity a=(Activity)callMethod(p.thisObject,"getActivity");
                    if(a==null)return;
                    StyleCarousel s=(StyleCarousel)getAdditionalInstanceField(a,KEY);
                    if(s==null)return;
                    Bundle picked=s.resolve(callMethod(s.pager,"getSelectedItem"));
                    s.applying=true;
                    s.pending=picked==null?null:new Bundle(picked);
                }
            });
            Class<?> edit=findClass("com.miui.keyguard.editor.edit.EditFragment",loader);
            // My sets → + launches a second Activity with its own EditFragment.
            // It does not bind CrossViewPager or send onTemplateCustomized.
            Class<?> common=findClassIfExists("com.miui.keyguard.editor.CommonEditorActivity",loader);
            if(common!=null)XposedBridge.hookAllMethods(edit,"onViewCreated",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    try{
                        Activity a=(Activity)callMethod(p.thisObject,"getActivity");
                        if(!common.isInstance(a) || !(p.args[0] instanceof View root))return;
                        if(getAdditionalInstanceField(a,KEY)!=null)return;
                        setAdditionalInstanceField(a,KEY,new StyleCarousel(a,root,true));
                        Log.i(TAG,"New set editor attached");
                    }catch(Throwable t){Log.w(TAG,"New set unavailable",t);}
                }
            });
            XposedBridge.hookAllMethods(edit,"onApply",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    Activity a=(Activity)callMethod(p.thisObject,"getActivity");
                    if(a==null)return;
                    StyleCarousel s=(StyleCarousel)getAdditionalInstanceField(a,KEY);
                    if(s!=null){
                        if(s.preview!=null && s.preview.b==s.editing)s.preview.depth.prepareApply();
                        s.applying=true;
                        s.pending=s.editing==null?null:new Bundle(s.editing);
                        Log.i(TAG,"Custom Apply draft="+(s.pending!=null));
                    }
                }
            });
            XposedBridge.hookAllMethods(edit,"onCancel",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    Activity a=(Activity)callMethod(p.thisObject,"getActivity");
                    if(a==null)return;
                    StyleCarousel s=(StyleCarousel)getAdditionalInstanceField(a,KEY);
                    if(s!=null){s.applying=false;s.pending=null;s.preview=null;s.editing=null;s.customising=false;}
                }
            });
            Class<?> combine=findClass("com.miui.keyguard.editor.edit.base.CombineEditView",loader);
            XposedBridge.hookAllMethods(combine,"onLayout",new XC_MethodHook(){
                protected void afterHookedMethod(MethodHookParam p){
                    View v=(View)p.thisObject;StyleCarousel s=session(v);
                    if(s!=null&&s.customising)v.post(()->s.mount(v));
                }
            });
            Class<?> sheet=findClass("com.miui.keyguard.editor.view.AutoBottomSheet",loader);
            XposedBridge.hookAllMethods(sheet,"setContentView",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    NativeEditor.Preview panel=opening.get();
                    if(panel!=null && p.args.length==1){
                        p.args[0]=new ClockSheet(panel,p.thisObject).make();
                    }
                }
            });
            XposedBridge.hookAllMethods(cross,"setData",new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    try{
                        View v=(View)p.thisObject;
                        Activity a=activity(v);
                        if(a==null||id(v,"kg_btn_editor_apply")==0)return;
                        StyleCarousel s=session(v);
                        if(s==null||s.pager!=v)s=new StyleCarousel(a,v,false);
                        List<?> data=(List<?>)p.args[0];
                        List<Object> updated=s.insert(data);
                        if(updated==null)return;
                        setAdditionalInstanceField(a,KEY,s);
                        p.args[0]=updated;

                    }catch(Throwable t){Log.w(TAG,"Keeping original catalogue",t);}
                }
            });
            Log.i(TAG,"Carousel hooks ready");
        }catch(Throwable t){Log.w(TAG,"Unsupported editor",t);}
    }
    private List<Object> insert(List<?> floors)throws Exception{
        ArrayList<Object> result=new ArrayList<>(floors);
        for(int row=0;row<floors.size();row++){
            Object floor=floors.get(row);
            List<?> list=(List<?>)callMethod(floor,"getItems");
            if(list==null||list.isEmpty())continue;
            Object original=list.get(0),preset=callMethod(original,"getPreset");
            if(preset==null)continue;
            Integer title=(Integer)callMethod(floor,"getTitle");
            String name=title==null||title==0?"":pager.getResources().getResourceEntryName(title);
            Log.i(TAG,"Preset row "+row+" "+name+" count "+list.size());
            if(!name.contains("classic"))continue;
            if(list.size()>1 && items.containsKey(list.get(1)))return null;
            Constructor<?> ctor=null;
            for(Constructor<?> c:original.getClass().getDeclaredConstructors())if(c.getParameterCount()==13)ctor=c;
            if(ctor==null)return null;
            ctor.setAccessible(true);
            ArrayList<Object> cards=new ArrayList<>(list);
            for(int i=0;i<NAMES.length;i++){
                String name16=PRESET+i;
                Object source=callMethod(preset,"getBindItemConfig");
                String mask=maskPath(i);
                Object entry=callMethod(source,"copy",name16,Faces.WALLS[i],mask,mask!=null,false,false,null,
                    callMethod(source,"getLoadingColor"),callMethod(source,"getTemplateId"));
                for(String dim:new String[]{"ReqWidth","ReqHeight"})
                    callMethod(entry,"set"+dim,callMethod(source,"get"+dim));
                Object candidate=preset.getClass().getDeclaredConstructor(Bitmap.class,Bitmap.class,android.graphics.drawable.Drawable.class,String.class,int.class).newInstance(null,null,null,"config/"+name16+".json",callMethod(preset,"getHideFlag"));
                callMethod(candidate,"setBindItemConfig",entry);
                callMethod(candidate,"setLoadingDrawable",callMethod(preset,"getLoadingDrawable"));
                Object bean=ctor.newInstance(callMethod(original,"getItemType"),getIntField(original,"floor"),
                    callMethod(original,"getTitleRes"),callMethod(original,"getDescriptionRes"),null,
                    candidate,null,null,null,false,false,false,false);
                items.put(bean,i);
                cards.add(i+1,bean);
            }
            Object copy=newInstance(floor.getClass(),callMethod(floor,"getFloor"),title,getObjectField(floor,"desc"),cards);
            callMethod(copy,"setItemType",callMethod(floor,"getItemType"));
            callMethod(copy,"setLoop",getObjectField(floor,"isLoop"));
            int pos=(int)callMethod(floor,"getSelectPosition");
            callMethod(copy,"setSelectPosition",pos>0?pos+NAMES.length:pos);
            result.set(row,copy);
            Log.i(TAG,"Added "+NAMES.length+" styles to Classic");
            return result;
        }
        return null;
    }
    private void load(int index,NativeEditor.Preview panel){
        panel.bg=papers[index];
        if(panel.bg!=null || loading[index])return;
        loading[index]=true;
        new Thread(()->{
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inSampleSize=4;
            Bitmap bg=BitmapFactory.decodeFile(DIR+Faces.WALLS[index],options);
            pager.post(()->{
                loading[index]=false;
                if(activity.isDestroyed())return;
                papers[index]=bg;panel.bg=bg;panel.invalidate();
                update(activity.getWindow().getDecorView(),index);
            });
        },"StyleBackdrop").start();
    }
    private void update(View v,int index){
        if(v instanceof NativeEditor.Preview p && !p.saved && p.b.getInt("face")==index){
            p.bg=papers[index];
            if(!p.card && p.isShown())p.depth.attachPreset();
            p.invalidate();
        }else if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)update(g.getChildAt(i),index);
    }
    private void bindCurrent(Object holder,Object bean){
        try{
            Object lock=callMethod(holder,"getLockPreview");
            if(lock==null)return;
            ViewGroup clock=(ViewGroup)callMethod(lock,"getClockLayer");
            if(clock==null || clock.findViewWithTag(KEY)!=null)return;
            Bundle style=resolve(bean);
            if(style==null)return;
            NativeEditor.Preview panel=new NativeEditor.Preview(activity,style);
            panel.card=true;panel.saved=true;panel.setTag(KEY);
            loadSet(bean,panel);
            clock.addView(panel,new FrameLayout.LayoutParams(-1,-1));
            Log.i(TAG,"Current My sets card mounted");
        }catch(Throwable t){Log.w(TAG,"Current set preview",t);}
    }
    private void loadSet(Object bean,NativeEditor.Preview panel){
        panel.saved=true;
        Object history=callMethod(bean,"getHistory");
        long id=history==null || callMethod(bean,"getCurrent")!=null?0:((Number)callMethod(history,"getId")).longValue();
        java.io.File wall=new java.io.File(historyFolder(id),"wallpaper");
        panel.dial.live=panel.dial.live || (id==0?activeVideo:new java.io.File(historyFolder(id),"videoWallpaper").length()>0);
        new Thread(()->{
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=4;
            Bitmap bitmap=BitmapFactory.decodeFile(wall.getPath(),opts);
            pager.post(()->{
                if(activity.isDestroyed() || bitmap==null)return;
                panel.bg=bitmap;
                panel.dial.mask.wallpaperId=panel.b.getInt("maskWallpaper",-1);
                panel.invalidate();
            });
        },"SetBackdrop").start();
    }
    private void mount(View v){
        if(!customising || applying || !v.isAttachedToWindow())return;
        try{
            Object lock=callMethod(v,"getLockTemplateView");
            if(lock==null)return;
            Object layer=callMethod(lock,"getClockLayer");
            if(!(layer instanceof FrameLayout clock) || clock.findViewWithTag(EDIT)!=null || clock.getChildCount()==0)return;
            boolean preset=items.containsKey(selected);
            boolean useCustom=editing!=null;
            Bundle draft=useCustom?editing:new Bundle(active.getBoolean("immersive")?active:drafts[0]);
            if(!useCustom){
                draft.remove("mask");draft.remove("maskWallpaper");draft.remove("maskId");
                draft.putBoolean("immersive",true);
            }
            NativeEditor.Preview panel=new NativeEditor.Preview(activity,draft);
            panel.clock=clock;panel.template=lock;panel.setTag(EDIT);
            Object info=callMethod(lock,"getWallpaperInfo");
            boolean current=selected!=null && callMethod(selected,"getCurrent")!=null;
            panel.dial.live=!preset && (current && activeVideo || LiveWallpaper.draft(info,false));
            Log.i(TAG,"Wallpaper mode "+(panel.dial.live?"live":"photo"));
            if(info!=null){
                panel.initialSource=(String)callMethod(info,"getSource");
                if(!preset){
                    Bitmap original=(Bitmap)callMethod(info,"getCurrentWallpaper");
                    if(original!=null && !original.isRecycled() && original.getConfig()!=Bitmap.Config.HARDWARE)
                        panel.bg=original;
                }
            }
            if(preset)load(draft.getInt("face"),panel);
            else{
                panel.saved=true;panel.dial.mask.wallpaperId=draft.getInt("maskWallpaper",-1);
                if(panel.bg==null && selected!=null && (callMethod(selected,"getHistory")!=null||callMethod(selected,"getCurrent")!=null))
                    loadSet(selected,panel);
                else if(panel.bg==null && panel.initialSource!=null && !panel.initialSource.contains("..")){
                    String path=panel.initialSource;
                    if(!path.startsWith("/"))path=path.startsWith("product/")?"/"+path:DIR+path;
                    if(path.startsWith(DIR))loadStock(path,panel);
                }
            }
            preview=panel;
            ArrayList<View> children=new ArrayList<>();
            for(int i=0;i<clock.getChildCount();i++)children.add(clock.getChildAt(i));
            float[] alpha=new float[children.size()];
            int[] access=new int[children.size()];
            for(int i=0;i<children.size();i++){
                alpha[i]=children.get(i).getAlpha();access[i]=children.get(i).getImportantForAccessibility();
            }
            clock.addView(panel,new FrameLayout.LayoutParams(-1,-1));
            TextView switcher=new TextView(activity);
            float d=activity.getResources().getDisplayMetrics().density;
            switcher.setTextColor(Color.WHITE);switcher.setTextSize(15);
            switcher.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            switcher.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable pill=new android.graphics.drawable.GradientDrawable();
            pill.setCornerRadius(24*d);pill.setColor(0xcc1c1c20);pill.setStroke(Math.max(1,Math.round(d)),0x48ffffff);
            switcher.setBackground(pill);
            switcher.setElevation(4*d);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams((int)(168*d),(int)(44*d),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            lp.bottomMargin=(int)(34*d);
            clock.addView(switcher,lp);panel.switcher=switcher;
            java.util.function.Consumer<Boolean> activate=on->{
                editing=on?draft:null;
                for(int i=0;i<children.size();i++){
                    View child=children.get(i);
                    child.setAlpha(on?0:alpha[i]);
                    child.setImportantForAccessibility(on?View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:access[i]);
                }
                panel.setVisibility(on?View.VISIBLE:View.GONE);
                switcher.setText(on?"System clock":"Clock styles");
                if(on)panel.post(panel.depth::attachPreset);
            };
            switcher.setOnClickListener(button->{
                boolean on=editing==null;explicitStock=!on;
                activate.accept(on);
                if(on)panel.post(()->showSheet(panel,0));
            });
            activate.accept(useCustom);
            Log.i(TAG,"Mounted "+clock.getClass().getSimpleName()+" custom="+useCustom);
        }catch(Throwable t){Log.w(TAG,"Clock mount failed",t);}
    }
    private void loadStock(String path,NativeEditor.Preview panel){
        new Thread(()->{
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=4;
            Bitmap bitmap=BitmapFactory.decodeFile(path,opts);
            pager.post(()->{
                if(activity.isDestroyed() || bitmap==null)return;
                panel.bg=bitmap;panel.invalidate();
                if(panel.isShown())panel.depth.attachPreset();
            });
        },"StockBackdrop").start();
    }
    static void showSheet(NativeEditor.Preview preview,int tab){
        preview.tab=tab;
        opening.set(preview);
        try{
            View anchor=preview.clock.findViewById(id(preview,"kg_time_area_frame"));
            callMethod(preview.clock,"onClickClockFrame",anchor==null?preview:anchor);
        }catch(Throwable t){NativeEditor.failure(activity(preview),t);}
        finally{opening.remove();}
    }
    private void bind(View root,Object bean){
        View lock=root.findViewById(id(root,"kg_template_preview_lock"));
        if(lock==null || !(lock.getParent() instanceof FrameLayout))return;
        FrameLayout group=(FrameLayout)lock.getParent();
        View old=group.findViewWithTag(KEY);
        if(old!=null)group.removeView(old);
        Integer index=items.get(bean);
        Bundle style=resolve(bean);
        if(style==null)return;
        NativeEditor.Preview panel=new NativeEditor.Preview(activity,style);
        panel.card=true;panel.setTag(KEY);
        if(index==null)loadSet(bean,panel);
        else load(index,panel);
        int idx=group.indexOfChild(lock);
        group.addView(panel,idx>=0?Math.min(idx+1,group.getChildCount()):-1,new FrameLayout.LayoutParams(-1,-1));
        Log.i(TAG,"Bound "+(index==null?"My sets ":"")+NAMES[style.getInt("face")]);
    }
}
