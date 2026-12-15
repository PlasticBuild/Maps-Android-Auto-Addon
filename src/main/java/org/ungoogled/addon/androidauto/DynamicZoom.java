package org.ungoogled.addon.androidauto;

import java.lang.ref.WeakReference;

public final class DynamicZoom {
    private static volatile WeakReference<Object> controller=new WeakReference<>(null);
    private static volatile WeakReference<Object> shared=new WeakReference<>(null);
    private static volatile WeakReference<Object> animation=new WeakReference<>(null);
    private static volatile boolean guiding,following,manual;
    static volatile float offset;
    public static void car(Object value){
        following=false;manual=false;
        shared=new WeakReference<>(null);animation=new WeakReference<>(null);
        controller=new WeakReference<>(value);
    }
    public static void mode(Object value,Object mode){
        if(value==controller.get())following=mode instanceof Enum && ((Enum<?>)mode).ordinal()==0;
    }
    public static void bind(Object value,Object camera){
        if(value!=controller.get()||camera==null||camera==shared.get())return;
        try{
            java.lang.reflect.Field f=camera.getClass().getDeclaredField("x");
            f.setAccessible(true);
            animation=new WeakReference<>(f.get(camera));
            shared=new WeakReference<>(camera);
        }catch(Exception ignored){animation=new WeakReference<>(null);}
    }
    public static void manual(Object camera,Object zoom){
        if(camera==shared.get())manual=zoom!=null;
    }
    static void navigation(boolean active,float levels){
        offset=levels;guiding=active;
        if(!active)manual=false;
    }
    public static Object adjust(Object source,Object key,Object value){
        float shift=offset;
        if(!guiding||!following||manual||shift==0||source==null||source!=animation.get()
                ||!(key instanceof Enum)||((Enum<?>)key).ordinal()!=1||!(value instanceof Float))return value;
        float level=(Float)value;
        if(!Float.isFinite(level)||level<3||level>21)return value;
        return Float.valueOf(Math.min(21f,Math.max(3f,level+shift)));
    }
}
