package dev.spider.hypermorph;

import android.view.*;
import android.graphics.Rect;
import android.widget.*;
import android.util.Log;
import de.robv.android.xposed.*;
import java.util.*;
import static de.robv.android.xposed.XposedHelpers.*;

/** Reuses Xiaomi's attached holders, callbacks and touch targets in a four-column mosaic. */
final class BoardLayout {
    private static final int KEY=0x7e427125;
    private static final String TAG="HyperMorph.Centre";
    final LinkedHashMap<String,View> controls=new LinkedHashMap<>();
    final LinkedHashMap<String,String> titles=new LinkedHashMap<>();
    private final IdentityHashMap<View,Board.Slot> styles=new IdentityHashMap<>();
    static Board.Slot style(View v){
        return active(v)?of((ViewGroup)v.getParent()).styles.get(v):null;
    }
    Board plan=Board.EMPTY;
    private Board source;
    private List<Board.Slot> previous;
    private Map<String,Integer> packed;
    private boolean sameSlots(List<Board.Slot> slots){
        if(previous==null || previous.size()!=slots.size())return false;
        for(int i=0;i<slots.size();i++){
            Board.Slot a=previous.get(i),b=slots.get(i);
            if(a.w!=b.w || a.h!=b.h || !a.id.equals(b.id))return false;
        }
        return true;
    }
    private int offset,range;
    private Rect oldClip,appliedClip;
    private void restoreClip(View rv){
        if(appliedClip==null)return;
        if(appliedClip.equals(rv.getClipBounds()))rv.setClipBounds(oldClip);
        appliedClip=oldClip=null;
    }
    private void bottomInset(View rv,int inset){
        if(inset==0){restoreClip(rv);return;}
        Rect now=rv.getClipBounds();
        if(appliedClip==null || !appliedClip.equals(now))oldClip=now;
        Rect next=new Rect(0,0,rv.getWidth(),rv.getHeight()-inset);
        if(oldClip!=null && !next.intersect(oldClip))return;
        appliedClip=next;
        if(!next.equals(now))rv.setClipBounds(next);
    }
    float pitch;
    static boolean portrait(View v){
        View root=v.getRootView();
        return root.getHeight()>=root.getWidth();
    }
    static float scale(View v,CentreProfile p){
        if(!p.color())return 1f;
        boolean vertical=portrait(v);
        float minWidth=(vertical?600:900)*v.getResources().getDisplayMetrics().density;
        if(v.getRootView().getWidth()<minWidth)return 1f;
        return p.get(vertical?CentreProfile.PORTRAIT_SCALE:CentreProfile.SCALE)/100f;
    }
    static float cell(View v){
        ViewGroup parent=(ViewGroup)v.getParent();
        BoardLayout b=of(parent);
        return b!=null && b.ready?b.pitch:parent.getWidth()/4f;
    }
    private boolean ready;
    private static Object inflating;
    private static boolean reported;
    static BoardLayout of(ViewGroup rv){return (BoardLayout)rv.getTag(KEY);}
    static boolean active(View v){
        return v.getParent() instanceof ViewGroup g && of(g)!=null && of(g).ready;
    }
    static void begin(ViewGroup rv,Object manager,boolean enabled){
        if(!enabled){
            if(of(rv)!=null){
                of(rv).restoreClip(rv);
                rv.setTag(KEY,null);
                setIntField(manager,"mPendingScrollPosition",0);
                setIntField(manager,"mPendingScrollPositionOffset",0);
            }
            return;
        }
        if(of(rv)==null)rv.setTag(KEY,new BoardLayout());
        inflating=manager;
        setIntField(manager,"mPendingScrollPosition",0);
        setIntField(manager,"mPendingScrollPositionOffset",0);
    }
    static void finish(ViewGroup rv,Object manager,CentreProfile p){
        if(inflating!=manager)return;
        inflating=null;
        BoardLayout b=of(rv);
        if(b==null)return;
        b.ready=false;
        try{b.bind(rv,p);}
        catch(Throwable t){b.ready=false;if(!reported){reported=true;Log.w(TAG,"Board unavailable",t);}}
        finally{if(!b.ready)b.restoreClip(rv);}
    }
    static void install(Class<?> manager){
        Class<?> linear=manager.getSuperclass();
        for(java.lang.reflect.Method method:linear.getDeclaredMethods())
            if(method.getName().equals("onLayoutChildren"))
                dev.spider.hypermorph.fx.xp.XposedBridge.deoptimizeMethod(method);
        XposedBridge.hookAllMethods(linear,"calculateExtraLayoutSpace",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam h){
                if(h.thisObject==inflating && h.args[1] instanceof int[] extra)extra[1]=65536;
            }
        });
        XposedBridge.hookAllMethods(linear,"scrollToPosition",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                BoardLayout b=ControlStudio.board(h.thisObject);
                if(b!=null && Integer.valueOf(0).equals(h.args[0]))b.offset=0;
            }
        });
        XposedBridge.hookAllMethods(manager,"scrollVerticallyBy",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                BoardLayout b=ControlStudio.board(h.thisObject);
                if(b==null || !b.ready || inflating!=null)return;
                int old=b.offset;
                int next=Math.min(b.range,Math.max(0,old+(int)h.args[0]));
                if(next!=old)callMethod(h.thisObject,"offsetChildrenVertical",old-next);
                b.offset=next;
                h.setResult(next-old);
            }
        });
        for(String name:new String[]{"computeVerticalScrollRange","computeVerticalScrollOffset","computeVerticalScrollExtent"}){
            XC_MethodHook metric=new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam h){
                    BoardLayout b=ControlStudio.board(h.thisObject);
                    if(b==null || !b.ready)return;
                    if(name.endsWith("Offset"))h.setResult(b.offset);
                    else h.setResult((int)callMethod(h.thisObject,"getHeight")+(name.endsWith("Range")?b.range:0));
                }
            };
            XposedBridge.hookAllMethods(manager,name,metric);
            XposedBridge.hookAllMethods(linear,name,metric);
        }
    }
    private String title(Object record,String id,View view){
        try{
            Object label=callMethod(getObjectField(record,"tile"),"getTileLabel");
            if(label!=null && !label.toString().isBlank())return label.toString();
        }catch(Throwable ignored){}
        CharSequence text=view.getContentDescription();
        return text==null?id:text.toString();
    }
    private void bind(ViewGroup rv,CentreProfile p){
        int count=(int)callMethod(callMethod(rv,"getAdapter"),"getItemCount");
        if(count!=rv.getChildCount() || count==0){
            if(!reported){reported=true;Log.i(TAG,"Board waiting for views "+rv.getChildCount()+"/"+count);}
            return;
        }
        controls.clear();titles.clear();styles.clear();
        int top=0,bottom=0,sliders=0;
        ArrayList<View> footer=new ArrayList<>();
        ArrayList<Board.Slot> slots=new ArrayList<>();
        for(int i=0;i<count;i++){
            View v=rv.getChildAt(i);
            String cls=v.getClass().getSimpleName();
            int w=1,h=1;
            String id,label;
            switch(cls){
                case "QSTileItemView","QSCardItemView" -> {
                    Object record=getObjectField(callMethod(rv,"getChildViewHolder",v),"item");
                    id=(String)getObjectField(record,"spec");
                    if(id==null)return;
                    w=cls.equals("QSCardItemView")?2:p.span(id);
                    label=p.color() && id.equals("mute")?"Ring":title(record,id,v);
                }
                case "ToggleSliderView" -> {
                    boolean first=sliders++==0;
                    id=first?"@light":"@volume";label=first?"Brightness":"Volume";
                    if(p.get(CentreProfile.BARS)==1)w=2;else h=2;
                }
                case "DeviceCenterEntryFrameLayout" -> {id="@hub";label="My devices";w=ColourPanel.split()?2:4;}
                case "MediaPlayerPanel" -> {id="@player";label="Media player";w=h=2;}
                default -> {
                    if(controls.isEmpty())top=Math.max(top,v.getBottom());
                    else {footer.add(v);bottom+=v.getHeight();}
                    continue;
                }
            }
            if(controls.put(id,v)!=null)return;
            titles.put(id,label);slots.add(new Board.Slot(id,w,h,false));
        }
        if(slots.isEmpty())return;
        Board next=p.boardFor(portrait(rv));
        if(source!=next || !sameSlots(slots)){
            plan=next.resolve(slots);
            if(plan.slots.stream().allMatch(s->s.hidden))plan=Board.EMPTY.resolve(slots);
            packed=plan.pack();
            source=next;previous=slots;
        }
        Map<String,Integer> cells=packed;
        float scale=scale(rv,p);
        boolean compact=scale<1f;
        float unit=pitch=rv.getWidth()*scale/4f;
        int origin=rv.getWidth()-Math.round(4*unit),rows=0;
        for(Board.Slot s:plan.slots)if(!s.hidden)rows=Math.max(rows,cells.get(s.id)/4+s.h);
        if(rows==0)return;
        // Only single-cell shortcuts need caption space. Keep the media grid square.
        boolean[] labels=new boolean[rows];
        for(Board.Slot s:plan.slots)if(!s.hidden && s.w==1 && s.h==1 &&
            controls.get(s.id).getClass().getSimpleName().equals("QSTileItemView"))labels[cells.get(s.id)/4]=true;
        int[] lines=new int[rows+1];
        // Xiaomi reserves 120dp for its header. Leave space for the date and
        // keep the next row below the gesture bar when the board is at rest.
        if(compact)top=Math.max(0,top-Math.round(unit*.14f));
        int safeBottom=compact?Math.round(28*rv.getResources().getDisplayMetrics().density):0;
        bottomInset(rv,safeBottom);
        float cursor=top;
        lines[0]=top;
        for(int r=0;r<rows;r++){
            cursor+=unit*(compact?(labels[r]?1.17f:1f):p.color()?1.135f:1.04f);
            lines[r+1]=Math.round(cursor);
        }
        int end=lines[rows];
        range=Math.max(0,end+bottom+safeBottom+Math.round(unit*.2f)-rv.getHeight());
        offset=Math.min(offset,range);
        ready=true;
        for(Board.Slot s:plan.slots){
            View v=controls.get(s.id);
            styles.put(v,s);
            if(s.hidden){
                v.layout(-2*rv.getWidth(),0,-2*rv.getWidth()+v.getMeasuredWidth(),v.getMeasuredHeight());
                continue;
            }
            int cell=cells.get(s.id),col=cell%4;
            boolean tile=v.getClass().getSimpleName().equals("QSTileItemView");
            int inset=tile?0:Math.round(unit*(compact?.096f:.08f));
            int left=origin+Math.round(unit*col)+inset;
            int y=lines[cell/4]-offset+inset;
            int width=origin+Math.round(unit*(col+s.w))-left-inset,height=lines[cell/4+s.h]-lines[cell/4]-2*inset;
            boolean slider=s.id.equals("@light")||s.id.equals("@volume");
            if(slider && p.get(CentreProfile.BARS)==1){
                int delta=(width-height)/2;
                place(v,left+delta,y-delta,height,width);
                v.setPivotX(height*.5f);v.setPivotY(width*.5f);v.setRotation(90);
            }else place(v,left,y,width,height);
            if(compact && v.getClass().getSimpleName().equals("QSCardItemView") && s.w>=2 &&
                    v instanceof ViewGroup card && card.getChildAt(0) instanceof ViewGroup inner &&
                    inner.getChildCount()>1){
                View names=inner.getChildAt(1);
                // Give focused titles their full measured width before scaling to the smaller pill.
                place(names,names.getLeft(),names.getTop(),Math.round(Math.max(unit*1.17f,width-unit*.93f)),names.getHeight());
            }
            if(s.id.equals("@player"))media((ViewGroup)v,s.w,s.h);
        }
        int y=end-offset;
        for(View v:footer){
            int height=v.getMeasuredHeight();
            int start=compact && portrait(rv)?(rv.getWidth()-v.getMeasuredWidth()+origin)/2:v.getLeft();
            v.layout(start,y,start+v.getMeasuredWidth(),y+height);
            y+=height;
        }
    }
    private static void place(View v,int left,int top,int w,int h){
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(left,top,left+w,top+h);
    }
    private static void media(ViewGroup group,int cols,int rows){
        if(group.getChildCount()<6)return;
        int w=group.getWidth(),h=group.getHeight();
        if(cols>=2 && rows>=2){
            // Reserve transport space even when the native cover and text margins no longer fit.
            if(h<w*1.05f && h<=group.getResources().getDisplayMetrics().density*155){
                int x=Math.round(h*.095f),side=Math.round(h*.30f);
                place(group.getChildAt(0),x,x,side,side);
                place(group.getChildAt(2),x,Math.round(.40f*h),w-2*x,Math.round(.16f*h));
                place(group.getChildAt(3),x,Math.round(.56f*h),w-2*x,Math.round(.13f*h));
                place(group.getChildAt(4),x,Math.round(.32f*h),w-2*x,Math.round(.31f*h));
            }
            return;
        }
        // Collapse metadata before transport actions when space is short.
        for(int i=0;i<6;i++){
            View v=group.getChildAt(i);
            if(i==0 && (rows>1 || cols>1)){
                int side=Math.round(Math.min(w,h)*.6f);
                place(v,(Math.min(w,h)-side)/2,(Math.min(w,h)-side)/2,side,side);
            }else if(i==5 && v instanceof ViewGroup audio){
                int start=cols>1?h:0;
                int size=Math.min(h*2/3,(w-start)/Math.min(cols,3));
                int y=rows>1?h-size-w/4:(h-size)/2;
                place(audio,start,y,w-start,size);
                for(int j=0;j<audio.getChildCount();j++){
                    View action=audio.getChildAt(j);
                    if(cols<3 && j!=1)action.layout(-w,0,-w+size,size);
                    else place(action,(w-start-size)/2+(j-1)*size,0,size,size);
                }
            }else v.layout(-2*w,0,-2*w+v.getMeasuredWidth(),v.getMeasuredHeight());
        }
    }
}
