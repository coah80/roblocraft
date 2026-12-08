package com.roblocraft.client.avatar;

import com.roblocraft.Roblocraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Hands the normal and specular maps of {@link AvatarTexture}s to Iris through its public PBR loader registry (found by name, so the mod runs without Iris).
 * Iris only asks a loader when the active pack samples {@code normals} or {@code specular} in a program it draws entities with (its pipeline checks the program's samplers, and binds PBR only while
 * rendering the world). Verified against Photon v1.3b with its NORMAL_MAPPING and SPECULAR_MAPPING options on (they are off by default, so by default Photon never asks): Iris requests the
 * avatar texture, the maps are served, and entity shading changes. Complementary Reimagined declares the samplers in lib/uniforms.glsl but never asked for entity maps in the avatar captures.
 */
final class AvatarIris {
    private static boolean registered,served,called;
    static void register(){
        if(registered)return;
        try {
            Class<?> registry=Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoaderRegistry"),loader=Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoader"),consumer=Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoader$PBRTextureConsumer");
            Method acceptNormal=consumer.getMethod("acceptNormalTexture",AbstractTexture.class),acceptSpecular=consumer.getMethod("acceptSpecularTexture",AbstractTexture.class);
            Object proxy=Proxy.newProxyInstance(loader.getClassLoader(),new Class<?>[]{loader},(self,method,args)->{
                if(method.getDeclaringClass()==Object.class)return switch(method.getName()){case "hashCode"->System.identityHashCode(self);case "equals"->self==args[0];default->"AvatarIrisLoader";};
                if(method.getName().equals("load")&&args!=null&&!called){called=true;Roblocraft.LOGGER.info("[Roblocraft] Iris PBR load requested for {} (maps: {})",args[0].getClass().getSimpleName(),args[0] instanceof AvatarTexture t&&t.hasMaps());}
                if(method.getName().equals("load")&&args!=null&&args.length==3&&args[0] instanceof AvatarTexture texture&&texture.hasMaps()){
                    if(!served){served=true;Roblocraft.LOGGER.info("[Roblocraft] Iris asked for the PBR maps of an avatar texture");}
                    var normal=texture.copyNormal();if(normal!=null)acceptNormal.invoke(args[2],new DynamicTexture(normal));
                    var specular=texture.copySpecular();if(specular!=null)acceptSpecular.invoke(args[2],new DynamicTexture(specular));
                }
                return null;
            });
            registry.getMethod("register",Class.class,loader).invoke(registry.getField("INSTANCE").get(null),AvatarTexture.class,proxy);
            registered=true;
            Roblocraft.LOGGER.info("[Roblocraft] Iris PBR loader registered for avatar textures");
        } catch(ReflectiveOperationException|LinkageError e) {Roblocraft.LOGGER.info("[Roblocraft] Iris PBR bridge unavailable: {}",e.toString());}
    }
}
