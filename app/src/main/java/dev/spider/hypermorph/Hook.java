package dev.spider.hypermorph;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import java.util.*;
import java.lang.reflect.Field;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class Hook implements IXposedHookLoadPackage {
    Bundle effects(){return failed?Bundle.EMPTY:config;}
    private Class<?> row;
    private Field keyguard,actual,scroll;
    private final ArrayList<View> rows=new ArrayList<>();
    private static final Comparator<View> BY_Y=Comparator.comparingDouble(View::getY);
    private LockStack stack;
    private boolean lockMode,routing;
    private final int[] screen=new int[2];
    private Shade shade;
    private LockPlayer player;
    private ClockLayer clockLayer;
    private AmbientMonitor ambient;
    boolean awake(){return ambient!=null && ambient.awake();}
    void screenChanged(boolean awake){
        if(!awake){
            resetDeck();
            if(player!=null)try{player.reset();}catch(Throwable t){XposedBridge.log(t);}
        }
        if(clockLayer!=null)try{clockLayer.screenChanged(awake);}catch(Throwable t){XposedBridge.log(t);}
        View parent=target.get();
        if(parent!=null)parent.invalidate();
    }

    private void resetDeck(){
        if(stack!=null)stack.reset();
        routing=lockMode=false;
        rows.clear();
    }

    private float stockTop=Float.MAX_VALUE;
    private void prepare(ViewGroup parent) throws Exception{
        stockTop=Float.MAX_VALUE;
        rows.clear();
        Bundle b=config;
        if(failed || !awake())return;
        if(player!=null)try{player.prepare(parent,b);}catch(Throwable t){player.fail(t);}
        if(!stackReady)return;
        if(!b.getBoolean("lockStack")){
            if(b.getInt("responsive",1)!=0 && b.getBoolean("dial") && parent.isShown()){
                for(int i=0;i<parent.getChildCount();i++){
                    View v=parent.getChildAt(i);
                    if(row.isInstance(v) && v.isShown() && v.getAlpha()>.1f && actual.getInt(v)>0 && keyguard.getBoolean(v) && v.getY()>0){
                        v.getLocationOnScreen(screen);
                        stockTop=Math.min(stockTop,screen[1]-12*parent.getResources().getDisplayMetrics().density);
                    }
                }
            }
            return;
        }
        if(parent.getContext().getSystemService(
            android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled())return;
        boolean scrolling=scroll.getInt(parent)!=0;
        for(int i=0;i<parent.getChildCount();i++){
            View v=parent.getChildAt(i);
            if(!row.isInstance(v) || v.getVisibility()!=View.VISIBLE || v.getAlpha()<=.05f ||
                v.getWidth()<=0 || actual.getInt(v)<=0)continue;
            if(scrolling){
                lockMode=keyguard.getBoolean(v) && stack.nativeScroll(parent);
                return;
            }
            if(v.getY()>=0 && v.getY()<parent.getHeight())rows.add(v);
        }
        if(rows.isEmpty())return;
        rows.sort(BY_Y);
        if(!keyguard.getBoolean(rows.get(0))){rows.clear();return;}
        lockMode=stack.prepare(parent,rows,actual,b,player);
    }
    private void hookDeck(Class<?> layout){
        stack=new LockStack();
        Class<?> window=XposedHelpers.findClass("com.android.systemui.shade.NotificationShadeWindowView",layout.getClassLoader());
        XposedHelpers.findAndHookMethod(window,"dispatchTouchEvent",MotionEvent.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                View parent=target.get();
                MotionEvent event=(MotionEvent)h.args[0];
                try{ControlStudio.watch((View)h.thisObject,event);}catch(Throwable ignored){}
                if(!awake())return;
                if(!failed && player!=null)try{
                    if(player.touch((View)h.thisObject,event)){h.setResult(true);return;}
                }catch(Throwable t){player.fail(t);}
                if(!failed && clockLayer!=null)try{
                    if(clockLayer.watch((View)h.thisObject,event)){h.setResult(true);return;}
                }catch(Throwable t){XposedBridge.log(t);}
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    routing=false;
                    if(failed || !lockMode || parent==null || !parent.isShown() ||
                        parent.getRootView()!=h.thisObject || !stack.contains(
                        event.getRawX()-stack.screen[0],event.getRawY()-stack.screen[1]))return;
                    routing=true;
                }
                if(!routing || parent==null)return;
                if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_UP)routing=false;
                MotionEvent local=MotionEvent.obtain(event);
                try{
                    local.setLocation(event.getRawX()-stack.screen[0],event.getRawY()-stack.screen[1]);
                    parent.dispatchTouchEvent(local);
                    h.setResult(true);
                }finally{local.recycle();}
            }
        });
        XposedHelpers.findAndHookMethod(layout,"dispatchDraw",Canvas.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                try{
                    boolean previouslyActive=lockMode;
                    lockMode=false;
                    prepare((ViewGroup)h.thisObject);
                    if(previouslyActive && !lockMode)resetDeck();
                    if(clockLayer!=null)clockLayer.compact(lockMode?stack.open():0,
                        lockMode?stack.clockLimit():stockTop,
                        player==null?Float.MAX_VALUE:player.clockLimit(),player==null?0:player.clockAccent(),
                        player==null?0:player.sideSpace(),player==null?0:player.expansion(),(lockMode && stack.moving()) || (player!=null && player.moving()));
                }
                catch(Throwable t){resetDeck();failed=true;Tune.apply(Bundle.EMPTY);XposedBridge.log(t);}
            }
            protected void afterHookedMethod(MethodHookParam h){
                if(!failed && awake()){
                    if(lockMode)stack.drawCount((Canvas)h.args[0]);
                    if(player!=null)player.draw((Canvas)h.args[0]);

                }
            }
        });
        XposedHelpers.findAndHookMethod(layout,"dispatchTouchEvent",MotionEvent.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                if(failed || !awake())return;
                MotionEvent down=(MotionEvent)h.args[0];
                if(player!=null && player.hiddenTarget((View)h.thisObject,down) &&
                    (!lockMode || !stack.contains(down.getX(),down.getY()))){h.setResult(false);return;}
                if(lockMode)stack.touch(h,down);
            }
            protected void afterHookedMethod(MethodHookParam h){
                MotionEvent mapped=(MotionEvent)h.getObjectExtra("mapped");
                if(mapped!=null)mapped.recycle();
            }
        });
        XposedBridge.hookAllMethods(layout,"setIsExpanded",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam h){
                if(h.args.length>0 && Boolean.FALSE.equals(h.args[0]))resetDeck();
            }
        });
    }
    private java.lang.ref.WeakReference<View> target=new java.lang.ref.WeakReference<>(null);
    private Handler worker;
    private final Gaming gaming=new Gaming();
    private Bundle saved=Bundle.EMPTY;
    private void applyGaming(){
        config=gaming.effective(blocked||failed?Bundle.EMPTY:saved);
        Tune.apply(config);
    }
    private volatile Bundle config=Bundle.EMPTY;
    private volatile boolean failed,blocked;
    private boolean counted,stackReady,motionReady;

    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
        if("com.miui.aod".equals(p.packageName)){StyleCarousel.install(p.classLoader);return;}
        if("com.miui.home".equals(p.packageName) && p.packageName.equals(p.processName)){
            Tune.engine();
            dev.spider.hypermorph.fx.MainHook.onPackage(p.packageName,p.processName,p.classLoader,p.appInfo==null?null:p.appInfo.dataDir);
            return;
        }
        if(!"com.android.systemui".equals(p.processName) || !"com.android.systemui".equals(p.packageName)) return;
        // Vector can report a resource-only LoadedApk before SystemUI creates its views.
        // Resolve classes from the real view hierarchy, then remove the bootstrap hook.
        bootstrap=XposedBridge.hookAllMethods(ViewGroup.class,"addViewInner",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                if(installed || !(h.args[0] instanceof View))return;
                Class<?> cls=h.args[0].getClass();
                if(!cls.getName().startsWith("com.android.systemui."))return;
                install(cls.getClassLoader());
            }
        });
        install(p.classLoader);
    }
    private Set<XC_MethodHook.Unhook> bootstrap;
    private volatile boolean installed;
    private final Set<ClassLoader> tried=Collections.newSetFromMap(new IdentityHashMap<>());
    private synchronized void install(ClassLoader loader){
        if(installed || !tried.add(loader))return;
        try {
            String base="com.android.systemui.statusbar.notification.";
            Class<?> layout=XposedHelpers.findClassIfExists(base+"stack.NotificationStackScrollLayout",loader);
            if(layout==null)return;
            row=XposedHelpers.findClass(base+"row.ExpandableNotificationRow",loader);
            installed=true;
            Tune.install(loader);
            try{
                Class<?> mediator=XposedHelpers.findClassIfExists("com.android.systemui.keyguard.KeyguardViewMediator",loader);
                if(mediator!=null)XposedBridge.hookAllMethods(mediator,"startKeyguardExitAnimation",new XC_MethodHook(){
                    protected void beforeHookedMethod(MethodHookParam h){
                        if(clockLayer!=null)clockLayer.exit();
                    }
                });
            }catch(Throwable ignored){}
            ambient=new AmbientMonitor(this,loader);
            try{gaming.install(loader);}catch(Throwable t){Tune.error("Game detection",t);}
            if(bootstrap!=null)for(XC_MethodHook.Unhook hook:bootstrap)hook.unhook();
            XposedBridge.log("HyperMorph: resolved notification views");
            try {
                keyguard=XposedHelpers.findField(row,"mOnKeyguard");
                actual=XposedHelpers.findField(row,"mActualHeight");
                scroll=XposedHelpers.findField(layout,"mOwnScrollY");
            } catch(Throwable t){XposedBridge.log(t);}
            // Different ROMs omit some stack fields. Media can still use its own header.
            try {
                hookDeck(layout);
                stackReady=keyguard!=null && actual!=null && scroll!=null;
                player=new LockPlayer(layout);
            } catch(Throwable t){XposedBridge.log(t);}
            try {
                if(keyguard!=null && actual!=null)shade=new Shade(this,layout,row,keyguard,actual);
                motionReady=shade!=null;
            } catch(Throwable t){XposedBridge.log(t);}
            // Quick settings can open before the first notification is drawn.
            XposedBridge.hookAllConstructors(layout,new XC_MethodHook(){
                protected void afterHookedMethod(MethodHookParam h){
                    View panel=(View)h.thisObject;
                    panel.post(()->{
                        if(!panel.isAttachedToWindow() || target.get()==panel)return;
                        try{bindPanel(panel);}catch(Throwable t){XposedBridge.log(t);}
                    });
                }
            });
            XposedHelpers.findAndHookMethod(layout,"drawChild",Canvas.class,View.class,long.class,new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam h){
                    if(failed)return;
                    try{
                        View parent=(View)h.thisObject;
                        if(target.get()!=parent)bindPanel(parent);
                        if(!awake())return;
                        View v=(View)h.args[1];
                        Bundle b=config;
                        if(player!=null && player.replaces(v)){h.setResult(false);return;}
                        if(!row.isInstance(v) || b==Bundle.EMPTY)return;
                        Canvas canvas=(Canvas)h.args[0];
                        int index=lockMode?rows.indexOf(v):-1;
                        if(index>=0){
                            if(!stack.visible(index)){h.setResult(false);return;}
                            h.setObjectExtra("save",canvas.save());
                            stack.transform(canvas,v,index);
                        }else if(player!=null && player.expansion()>0 && keyguard!=null && actual!=null && keyguard.getBoolean(v)){
                            // The stock list may be wider than the expanded player too.
                            int alpha=Math.round(255*PlayerLayout.notificationAlpha(player.expansion()));
                            if(alpha==0){h.setResult(false);return;}
                            if(alpha<255)h.setObjectExtra("save",canvas.saveLayerAlpha(v.getX(),v.getY(),
                                v.getX()+v.getWidth(),v.getY()+actual.getInt(v),alpha));
                        }else if(!lockMode && shade!=null)shade.draw(parent,v,canvas,h,b);
                    } catch(Throwable t){failed=true;Tune.apply(Bundle.EMPTY);XposedBridge.log(t);}
                }
                protected void afterHookedMethod(MethodHookParam h){
                    Integer save=(Integer)h.getObjectExtra("save");
                    if(save!=null){
                        Canvas canvas=(Canvas)h.args[0];
                        canvas.restoreToCount(save);
                    }
                }
            });
        } catch(Throwable t){XposedBridge.log(t);}
    }

    private void bindPanel(View parent){
        if(worker==null)connect(parent.getContext().getApplicationContext());
        target=new java.lang.ref.WeakReference<>(parent);
        parent.post(()->{
            if(target.get()!=parent)return;
            try{
                if(clockLayer!=null)clockLayer.attach(parent);
                Tune.attach(parent);
                parent.postDelayed(()->{
                    if(target.get()==parent && parent.isAttachedToWindow()){
                        try{Tune.attach(parent);}catch(Throwable t){XposedBridge.log(t);}
                    }
                },1500);
            }catch(Throwable t){XposedBridge.log(t);}
        });
    }
    private void connect(Context app){
        HandlerThread thread=new HandlerThread("HyperMorph");
        thread.start();
        worker=new Handler(thread.getLooper());
        gaming.connect(app,worker,this::applyGaming);
        ambient.connect(app);
        try{clockLayer=new ClockLayer(this,app,worker);}catch(Throwable t){XposedBridge.log(t);}
        app.registerReceiver(new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){refresh(app);}
        },new IntentFilter(Prefs.ACTION),"dev.spider.hypermorph.CONFIGURE",worker,Context.RECEIVER_EXPORTED);
        app.registerReceiver(new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        },new IntentFilter("dev.spider.hypermorph.RELOAD_SYSUI"),"dev.spider.hypermorph.CONFIGURE",worker,Context.RECEIVER_EXPORTED);
        worker.post(()->refresh(app));
    }
    private void refresh(Context app){
        try {
            Bundle b=app.getContentResolver().call(Prefs.URI,"read",null,null);
            if(b==null)throw new IllegalStateException("Config unavailable");
            SharedPreferences p=app.createDeviceProtectedStorageContext().getSharedPreferences("hypermorph_guard",0);
            boolean reset=p.getLong("reset",0)!=b.getLong("reset");
            if(reset){p.edit().clear().putLong("reset",b.getLong("reset")).commit(); counted=false;blocked=false;failed=false;}
            if(!counted && (CentreProfile.read(b.getString(CentreProfile.KEY)).enabled() || b.getBoolean("pinFace") || b.getBoolean("ccGlass") || b.getBoolean("bannerGlass") || b.getBoolean("keys") || b.getBoolean("curtain") || b.getBoolean("volume") || b.getBoolean("wave") || b.getBoolean("popup") || b.getBoolean("dial") || b.getBoolean("player") || b.getBoolean("glass") || b.getBoolean("blur") || b.getBoolean("lockStack") || b.getBoolean("motion"))){
                long now=SystemClock.elapsedRealtime();
                int count=Guard.next(p.getLong("last",0),now,p.getInt("count",0));
                blocked=count>=3;
                p.edit().putLong("last",now).putInt("count",count).commit();
                counted=true;
            }

            saved=b;
            gaming.configure(b);
            applyGaming();
            new Handler(Looper.getMainLooper()).post(()->{
                View v=target.get();
                if(clockLayer!=null)clockLayer.refresh();
                if(v!=null){
                    resetDeck();
                    v.invalidate();
                    try{XposedHelpers.callMethod(v,"requestChildrenUpdate");}catch(Throwable ignored){}
                }
            });
            app.sendBroadcast(new Intent(Prefs.ACTION+".STATUS").setPackage("dev.spider.hypermorph")
                .putExtra("status",blocked||failed?"Effects paused · reset to restore":
                "Connected  ·  "+(stackReady?"Lock screen ready":"Lock screen unavailable")+"  ·  "+(motionReady?"Shade ready":"Shade unavailable"))
                .putExtra("sysuiHooked",true)
                .putExtra("ambientStatus",ambient.report())
                .putExtra("playerStatus",player==null?"native":player.report())
                .putExtra("stackReady",stackReady)
                .putExtra("motionReady",motionReady)
                .putExtra("blocked",blocked)
                .putExtra("failed",failed));
        } catch(Throwable t){saved=Bundle.EMPTY;config=Bundle.EMPTY;Tune.apply(config);XposedBridge.log(t);}
    }
}
