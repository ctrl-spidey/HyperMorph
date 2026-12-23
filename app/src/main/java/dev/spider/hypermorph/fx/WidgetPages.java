package dev.spider.hypermorph.fx;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import dev.spider.hypermorph.fx.xp.XposedHelpers;
import java.util.*;
import java.lang.ref.WeakReference;
import static dev.spider.hypermorph.fx.GridEditor.prefs;

final class WidgetPages {
    final WeakReference<View> anchor;
    final String key;
    final ArrayList<Integer> ids=new ArrayList<>();
    final int hostId;
    int index;
    boolean active;
    AppWidgetHost host;
    WeakReference<AppWidgetHostView> current=new WeakReference<>(null);
    static int hostFor(long id){return 0x48000000|((int)id&0x00ffffff);}
    static void deleted(Context context,long id){
        String key="widget_"+id;
        if(!prefs.contains(key))return;
        try{
            AppWidgetHost owner=new AppWidgetHost(context,hostFor(id));
            for(String part:prefs.getString(key,"").split(","))owner.deleteAppWidgetId(Integer.parseInt(part));
            prefs.edit().remove(key).remove(key+"_page").apply();
        }catch(Throwable t){Log.e("Widget cleanup",t);}
    }
    WidgetPages(View v,String name){
        anchor=new WeakReference<>(v);key=name;
        hostId=hostFor(Long.parseLong(name.substring(7)));
        for(String value:prefs.getString(key,"").split(",")){
            try{ids.add(Integer.parseInt(value));}catch(NumberFormatException ignored){}
        }
        index=Math.min(ids.size(),Math.max(0,prefs.getInt(key+"_page",0)));
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View view){refresh();}
            public void onViewDetachedFromWindow(View view){hide();}
        });
    }
    int count(){return ids.size()+1;}
    void refresh(){
        View v=anchor.get();
        if(v!=null && v.getParent() instanceof ViewGroup g)GridEditor.schedule(g);
    }
    void save(){
        SharedPreferences.Editor e=prefs.edit();
        if(ids.isEmpty())e.remove(key).remove(key+"_page");
        else e.putString(key,android.text.TextUtils.join(",",ids)).putInt(key+"_page",index);
        e.apply();
        refresh();
    }
    void hide(){
        active=false;
        AppWidgetHostView page=current.get();
        current.clear();
        if(page!=null && page.getParent() instanceof ViewGroup group){
            group.removeView(page);
            if(group.getChildCount()>0)group.getChildAt(0).setVisibility(View.VISIBLE);
        }
        if(host!=null){try{host.stopListening();}catch(Throwable ignored){}host=null;}
    }
    void turn(int direction){
        hide();index=Math.floorMod(index+direction,count());save();
    }
    void show(boolean visible){
        if(!visible){hide();return;}
        if(active)return;
        View v=anchor.get();
        if(v==null||!v.isAttachedToWindow())return;
        active=true;
        if(index==0)return;
        try{
            FrameLayout container=(FrameLayout)XposedHelpers.callMethod(v,"getWidgetContainer");
            if(container==null||container.getChildCount()==0){active=false;return;}
            int id=ids.get(index-1);
            AppWidgetProviderInfo provider=AppWidgetManager.getInstance(v.getContext()).getAppWidgetInfo(id);
            if(provider==null){index=0;return;}
            host=new AppWidgetHost(v.getContext().getApplicationContext(),hostId);
            AppWidgetHostView page=host.createView(v.getContext(),id,provider);
            current=new WeakReference<>(page);
            host.startListening();
            container.addView(page,new FrameLayout.LayoutParams(-1,-1));
            container.getChildAt(0).setVisibility(View.INVISIBLE);
            page.setTranslationY(v.getHeight()*.08f);
            page.setAlpha(.45f);
            page.animate().translationY(0).alpha(1).setDuration(170).start();
        }catch(Throwable t){hide();index=0;Log.e("Widget page",t);}
    }
    String label(Activity a,AppWidgetProviderInfo info){
        if(info==null)return "Unavailable";
        String name=info.loadLabel(a.getPackageManager());
        return (name==null?info.provider.getPackageName():name)+"  ·  "+info.minWidth+" × "+info.minHeight+" px";
    }
    void menu(Activity a){
        AppWidgetManager manager=AppWidgetManager.getInstance(a);
        ArrayList<String> names=new ArrayList<>();
        names.add("＋  Add widget");
        names.add("Show original widget");
        for(int id:ids)names.add(label(a,manager.getAppWidgetInfo(id)));
        new AlertDialog.Builder(a).setTitle("Widget stack").setItems(names.toArray(new String[0]),(d,i)->{
            if(i==0){pick(a);return;}
            if(i==1){hide();index=0;save();return;}
            int pos=i-2;
            new AlertDialog.Builder(a).setTitle(names.get(i)).setItems(new String[]{"Show page","Move earlier","Move later","Remove from stack"},(dialog,op)->{
                hide();
                if(op==3){
                    int id=ids.get(pos);
                    try{new AppWidgetHost(a,hostId).deleteAppWidgetId(id);}
                    catch(Throwable t){Log.e("Widget removal",t);refresh();return;}
                    ids.remove(pos);index=0;
                }else{
                    int to=Math.max(0,Math.min(ids.size()-1,pos+(op==1?-1:op==2?1:0)));
                    Collections.swap(ids,pos,to);index=to+1;
                }
                save();
            }).show();
        }).show();
    }
    void pick(Activity a){
        View v=anchor.get();if(v==null)return;
        AppWidgetManager manager=AppWidgetManager.getInstance(a);
        ArrayList<AppWidgetProviderInfo> choices=new ArrayList<>();
        for(AppWidgetProviderInfo p:manager.getInstalledProviders()){
            if((p.widgetCategory&AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)==0)continue;
            if(p.configure!=null&&(p.widgetFeatures&AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL)==0)continue;
            if(Math.min(p.minWidth,p.minResizeWidth)>v.getWidth()||Math.min(p.minHeight,p.minResizeHeight)>v.getHeight())continue;
            choices.add(p);
        }
        choices.sort(Comparator.comparing(p->label(a,p),String.CASE_INSENSITIVE_ORDER));
        String[] names=new String[choices.size()];
        for(int i=0;i<names.length;i++)names[i]=label(a,choices.get(i));
        if(names.length==0){Toast.makeText(a,"No compatible widgets for this size",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(a).setTitle("Add a widget").setItems(names,(d,i)->{
            if(!v.isAttachedToWindow())return;
            AppWidgetHost owner=new AppWidgetHost(a,hostId);
            int id=-1;
            try{
                id=owner.allocateAppWidgetId();
                float dp=v.getResources().getDisplayMetrics().density;
                View box=(View)XposedHelpers.callMethod(v,"getWidgetContainer");
                int w=Math.round(box.getWidth()/dp),h=Math.round(box.getHeight()/dp);
                android.os.Bundle b=new android.os.Bundle();
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,w);
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,w);
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,h);
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,h);
                if(!manager.bindAppWidgetIdIfAllowed(id,choices.get(i).provider,b))throw new IllegalStateException("Binding denied");
                hide();ids.add(id);index=ids.size();save();
            }catch(Throwable t){
                if(id!=-1)try{owner.deleteAppWidgetId(id);}catch(Throwable ignored){}
                Toast.makeText(a,"Could not add widget",Toast.LENGTH_SHORT).show();Log.e("Add widget",t);
            }
        }).show();
    }
}
