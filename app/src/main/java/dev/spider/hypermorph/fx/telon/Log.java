package dev.spider.hypermorph.fx.telon;
public final class Log {
    public static void i(String text){android.util.Log.i("HyperMorphFX",text);}
    public static void w(String text){android.util.Log.w("HyperMorphFX",text);}
    public static void e(String text,Throwable t){android.util.Log.e("HyperMorphFX",text,t);}
    public static void state(String key,String value){}
}
