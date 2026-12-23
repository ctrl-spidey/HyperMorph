package dev.spider.hypermorph.fx;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.view.ViewGroup;
import java.util.WeakHashMap;

final class TabletGlass {
    private static final WeakHashMap<View,GradientDrawable> lenses=new WeakHashMap<>();
    private static final Rect tmpRect=new Rect();
    private static final View.OnLayoutChangeListener layout=(v,l,t,r,b,ol,ot,or,ob)->place(v);
    static void icon(View v,boolean active){
        v.removeOnLayoutChangeListener(layout);
        if(active)v.addOnLayoutChangeListener(layout);
        if(active){place(v);return;}
        GradientDrawable lens=lenses.remove(v);
        if(lens!=null){
            v.getOverlay().remove(lens);
            if(v.getAlpha()==.81f)v.setAlpha(1f);
        }
    }
    private static void place(View v){
        GradientDrawable lens=lenses.get(v);
        tmpRect.setEmpty();
        boolean valid=IconGlass.iconBounds(v,tmpRect);
        if(!valid||tmpRect.width()>v.getWidth()||tmpRect.height()>v.getHeight())return;
        if(lens==null){
            lens=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x86ffffff,0x11ffffff,0x020e2642,0x3eb9e9ff});
            lenses.put(v,lens);
            v.getOverlay().add(lens);
            if(v.getAlpha()==1f)v.setAlpha(.81f);
        }
        if(!tmpRect.equals(lens.getBounds())){
            lens.setCornerRadius(tmpRect.width()*.265f);
            lens.setStroke(Math.max(1,tmpRect.width()/50),0x99ffffff);
            lens.setBounds(tmpRect);
        }
    }

    private static final WeakHashMap<View,GradientDrawable> bars=new WeakHashMap<>();
    private static void fitBar(View child){
        GradientDrawable bar=bars.get(child);
        if(bar==null)return;
        int w=child.getWidth(),h=child.getHeight();
        Rect cur=bar.getBounds();
        if(cur.width()==w && cur.height()==h && cur.left==0 && cur.top==0)return;
        bar.setCornerRadius(h*.36f);
        bar.setBounds(0,0,w,h);
    }
    static boolean dock(View v){
        if(!(v instanceof ViewGroup group))return false;
        for(int i=0;i<group.getChildCount();i++){
            View child=group.getChildAt(i);
            if(!child.getClass().getName().endsWith("HotSeatsListContentNormalBackground"))continue;
            // Keep the tablet's blur behind the icons. The launcher sizes it
            // independently when recent apps enter or leave the dock.
            if(!bars.containsKey(child)){
                GradientDrawable bar=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x55ffffff,0x0effffff,0x110e2248,0x29ffffff});
                bar.setStroke(Math.max(1,Math.round(child.getResources().getDisplayMetrics().density)),0x99ffffff);
                bars.put(child,bar);
                child.getOverlay().add(bar);
                child.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->fitBar(view));
                fitBar(child);
            }
            child.setAlpha(.72f);
            return true;
        }
        return false;
    }
}
