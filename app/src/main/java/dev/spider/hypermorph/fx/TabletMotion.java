package dev.spider.hypermorph.fx;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import dev.spider.hypermorph.fx.xp.*;
import java.util.WeakHashMap;

final class TabletMotion {
    private static final WeakHashMap<View, ValueAnimator> active = new WeakHashMap<>();
    private static final OvershootInterpolator SPRING = new OvershootInterpolator(2.3f);

    static void install(ClassLoader cl, String type, String... methods) {
        Class<?> owner = XposedHelpers.findClass("com.miui.home.launcher." + type, cl);
        for (String method : methods) {
            if (XposedBridge.hookAllMethods(owner, method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Object candidate = p.thisObject;
                    if (type.equals("folder.FolderAnimController")) candidate = p.args[0];
                    if (type.equals("allapps.AllAppsSheet") && candidate instanceof android.app.Dialog dialog
                        && dialog.getWindow() != null) candidate = dialog.getWindow().getDecorView();
                    if (candidate instanceof View v) v.post(() -> animate(v, method));
                }
            }).isEmpty()) throw new IllegalStateException(type + "." + method);
        }
    }

    static void animate(View v, String method) {
        if (!v.isShown() || !ValueAnimator.areAnimatorsEnabled()) return;
        ValueAnimator prior = active.remove(v);
        if (prior != null) prior.cancel();
        float start = method.startsWith("open") ? .90f : .82f;
        ValueAnimator a = ValueAnimator.ofFloat(start, 1f);
        active.put(v, a);
        v.setPivotX(v.getWidth() * .5f);
        v.setPivotY(v.getHeight() * .5f);
        a.setInterpolator(SPRING);
        a.setDuration(370);
        a.addUpdateListener(anim -> {
            float scale = (float) anim.getAnimatedValue();
            v.setScaleX(scale);
            v.setScaleY(scale);
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator anim) {
                if (active.get(v) == anim) {
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                    active.remove(v);
                }
            }

            @Override public void onAnimationCancel(Animator anim) {
                if (active.get(v) == anim) active.remove(v);
            }
        });
        a.start();
        Log.i("Tablet spring " + method);
    }
}
