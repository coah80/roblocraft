package com.roblocraft.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import it.unimi.dsi.fastutil.objects.Object2IntFunction;

public final class NativePartContext {
    private static MethodHandle getEntity,setEntity,getIds;
    private static Object id;
    private static boolean initialized,available;
    private static int previous;
    private NativePartContext(){}
    public static boolean available(){
        if(initialized)return available;
        initialized=true;
        try{
            var lookup=MethodHandles.publicLookup();
            var captured=Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");var state=captured.getField("INSTANCE").get(null);
            getEntity=lookup.unreflect(captured.getMethod("getCurrentRenderedEntity")).bindTo(state);
            setEntity=lookup.unreflect(captured.getMethod("setCurrentEntity",int.class)).bindTo(state);
            var settings=Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");var world=settings.getField("INSTANCE").get(null);
            getIds=lookup.unreflect(settings.getMethod("getEntityIds")).bindTo(world);
            id=Class.forName("net.irisshaders.iris.shaderpack.materialmap.NamespacedId").getConstructor(String.class,String.class).newInstance("roblocraft","physics_part");
            for(Method method:Class.forName("net.irisshaders.iris.shadows.ShadowRenderer").getDeclaredMethods())if(method.getName().equals("renderEntities"))available=true;
        }catch(ReflectiveOperationException ignored){available=false;}
        return available;
    }
    @SuppressWarnings("unchecked") public static void begin(){
        if(!available())return;
        try{previous=(int)getEntity.invokeExact();var ids=(Object2IntFunction<Object>)getIds.invoke();if(ids!=null)setEntity.invokeExact(ids.applyAsInt(id));}
        catch(Throwable error){throw new IllegalStateException("Cannot set Iris part context",error);}
    }
    public static void end(){if(!available)return;try{setEntity.invokeExact(previous);}catch(Throwable error){throw new IllegalStateException("Cannot restore Iris part context",error);}}
}
