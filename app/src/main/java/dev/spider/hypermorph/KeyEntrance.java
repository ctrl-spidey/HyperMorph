package dev.spider.hypermorph;

import android.view.*;
import java.util.ArrayList;
import dev.spider.hypermorph.fx.cc.PinIntro;

// Only animate the visible key views. Leave input and verification to Keyguard.
final class KeyEntrance implements ViewTreeObserver.OnPreDrawListener {
    private final View root;
    private final int id;
    private final java.util.Map<View,android.graphics.drawable.Drawable> original=new java.util.WeakHashMap<>();
    private void restore(){
        for(var entry:original.entrySet())if(entry.getKey().getBackground() instanceof KeyFace)
            entry.getKey().setBackground(entry.getValue());
        original.clear();
    }
    private View pad;
    private long last;
    private boolean visible,failed;
    KeyEntrance(View root){
        this.root=root;
        id=root.getResources().getIdentifier("keyguard_pin_view","id","com.android.systemui");
        if(id!=0)root.getViewTreeObserver().addOnPreDrawListener(this);
    }
    private void collect(View v,ArrayList<View> keys){
        if(v.getClass().getName().endsWith("NumPadKey"))keys.add(v);
        else if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),keys);
    }
    public boolean onPreDraw(){
        if(failed)return true;
        if(!Tune.pinFace && !original.isEmpty())restore();
        if(!Tune.keys && !Tune.pinFace)return true;
        try{
            if(pad==null || !pad.isAttachedToWindow())pad=root.findViewById(id);
            boolean shown=pad!=null && pad.isShown() && pad.getAlpha()>.01f && pad.getWidth()>0;
            if(shown && (!visible || (Tune.pinFace && original.isEmpty()))){
                ArrayList<View> keys=new ArrayList<>();collect(pad,keys);
                if(keys.size()==10){
                    if(Tune.pinFace)for(View key:keys){
                        if(key.getBackground() instanceof KeyFace)continue;
                        original.put(key,key.getBackground());key.setBackground(new KeyFace());
                    }
                    if(Tune.keys && android.os.SystemClock.uptimeMillis()-last>450 && android.animation.ValueAnimator.areAnimatorsEnabled()){
                        last=android.os.SystemClock.uptimeMillis();PinIntro.play(keys);
                    }
                }
            }
            visible=shown;
        }catch(Throwable t){failed=true;restore();Tune.error("PIN animation disabled",t);}
        return true;
    }
}
