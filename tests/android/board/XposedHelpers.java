package de.robv.android.xposed;
/** Test-only reflection adapter for app_process outside LSPosed. */
public class XposedHelpers {
    public static Object callMethod(Object target,String name,Object... args){
        try{
            for(java.lang.reflect.Method method:target.getClass().getMethods())
                if(method.getName().equals(name)&&method.getParameterCount()==args.length)return method.invoke(target,args);
        }catch(Exception e){throw new AssertionError(e);}
        throw new IllegalArgumentException(name);
    }
    public static Object getObjectField(Object target,String name){
        try{return target.getClass().getField(name).get(target);}catch(Exception e){throw new AssertionError(e);}
    }
}
