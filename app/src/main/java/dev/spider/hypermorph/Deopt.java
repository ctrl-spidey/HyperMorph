// Adapted from olilio3/HyperSpring by HyperMorph. Copyright 2026 HyperSpring contributors.
// Apache-2.0, see assets/hyperspring. Changed namespace, hooks, settings and logging.
// Screen capture and upstream glass integration are excluded.
package dev.spider.hypermorph;

import java.lang.reflect.Member;
import java.lang.reflect.Method;

import de.robv.android.xposed.XposedBridge;

/**
 * ART puede incrustar (inline) métodos pequeños dentro de quien los llama al
 * compilar el launcher; entonces el hook nunca se ejecuta. "Desoptimizar" al
 * llamador lo obliga a interpretarse y a pasar otra vez por el método enganchado.
 * Lo hace el motor de hooks que esté en uso (ver de.robv.android.xposed.Engine).
 */
final class Deopt {

    static void method(Member m) {
        if (m == null) return;
        try { XposedBridge.class.getMethod("deoptimizeMethod",Member.class).invoke(null,m); } catch (ReflectiveOperationException ignored) {}
    }

    /** Desoptimiza todos los métodos declarados de una clase (envoltorios ofuscados de Kashi). */
    static int all(Class<?> c) {
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())
                    || java.lang.reflect.Modifier.isNative(m.getModifiers())) continue;
            method(m);
            n++;
        }
        return n;
    }

    private Deopt() {
    }
}
