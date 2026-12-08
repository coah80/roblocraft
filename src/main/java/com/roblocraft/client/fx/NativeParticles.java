package com.roblocraft.client.fx;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;

public final class NativeParticles extends Particle {
    private static final Map<String,Strip> STRIPS=new HashMap<>();
    private static final Map<EmitterSettings.Appearance,TextureAtlasSprite> SPRITES=new HashMap<>();
    private record Strip(int width,int height,int[] pixels) {}
    private static final int[] CORNERS={0,1,3,2};
    private static final Vector3f RIGHT=new Vector3f(),UP=new Vector3f();
    private long seenTick;
    public boolean present(){return isAlive()&&seenTick+2>=level.getGameTime();}
    public NativeParticles(ClientLevel level) {super(level,0,0,0);hasPhysics=false;seenTick=level.getGameTime();setBoundingBox(new net.minecraft.world.phys.AABB(-30000000,-30000000,-30000000,30000000,30000000,30000000));}
    @Override public void tick() {seenTick=level.getGameTime();}
    @Override public void render(VertexConsumer out,Camera camera,float partial) {}
    @Override public ParticleRenderType getRenderType() {return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
    public static void reload() {STRIPS.clear();SPRITES.clear();}
    public static TextureAtlasSprite sprite(EmitterSettings.Appearance appearance) {
        return SPRITES.computeIfAbsent(appearance,a->{
            String key=a.main()+"_"+a.shader().name().toLowerCase(java.util.Locale.ROOT);
            return ((TextureAtlas)Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES)).getSprite(ResourceLocation.fromNamespaceAndPath("roblocraft",key));
        });
    }
    public static int stripHeight(String name){try{return Math.max(1,strip(name).height);}catch(RuntimeException e){return 256;}}
    private static Strip strip(String name){
        return STRIPS.computeIfAbsent(name,k->{
            try(var stream=Minecraft.getInstance().getResourceManager().open(ResourceLocation.fromNamespaceAndPath("roblocraft","textures/fx/"+k+".png"));var image=NativeImage.read(stream)) {
                int[] pixels=new int[image.getWidth()*image.getHeight()];for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)pixels[y*image.getWidth()+x]=image.getPixelRGBA(x,y);
                return new Strip(image.getWidth(),image.getHeight(),pixels);
            }catch(java.io.IOException e){throw new IllegalStateException("Missing effect strip "+k,e);}
        });
    }
    public static float sample(String name,float age,float row,int channel) {
        Strip strip=strip(name);
        float x=Math.clamp(age*strip.width-.5f,0,strip.width-1),y=Math.clamp(row*strip.height-.5f,0,strip.height-1);
        int x0=(int)x,y0=(int)y,x1=Math.min(x0+1,strip.width-1),y1=Math.min(y0+1,strip.height-1);
        float a=(strip.pixels[y0*strip.width+x0]>>>channel&255)/255f,b=(strip.pixels[y0*strip.width+x1]>>>channel&255)/255f;
        float c=(strip.pixels[y1*strip.width+x0]>>>channel&255)/255f,d=(strip.pixels[y1*strip.width+x1]>>>channel&255)/255f;
        return (a+(b-a)*(x-x0))*(1-(y-y0))+(c+(d-c)*(x-x0))*(y-y0);
    }
    // One alpha-blended atlas sprite. No per-emitter blend, no clip-space ZOffset, no per-pixel crazy-sparkle branch.
    public static void quad(VertexConsumer out,Camera camera,ParticleEmitter emitter,ParticleEmitter.Particle particle) {
        var appearance=emitter.settings.appearance;
        RIGHT.set(1,0,0).rotate(camera.rotation());UP.set(0,1,0).rotate(camera.rotation());
        var position=camera.getPosition();var look=camera.getLookVector();
        float toward=appearance.z()*ParticleEmitter.STUD;
        float x=particle.position.x-(float)position.x-look.x*toward,y=particle.position.y-(float)position.y-look.y*toward,z=particle.position.z-(float)position.z-look.z*toward;
        float angle=particle.angle(),cos=(float)Math.cos(angle),sin=(float)Math.sin(angle);
        float sx=packedSize(particle.sx),sy=packedSize(particle.sy);
        TextureAtlasSprite sprite=sprite(appearance);
        float age=particle.age(),row=particle.row(),stripAlpha=sample(appearance.alpha(),age,row,0);
        float mul=Math.max(emitter.emissionRateMul,.1f),bright=emitter.settings.brightenOnThrottle;
        float r=appearance.r()+(appearance.r()/mul-appearance.r())*bright,g=appearance.g()+(appearance.g()/mul-appearance.g())*bright,b=appearance.b()+(appearance.b()/mul-appearance.b())*bright,modA=appearance.a()+(appearance.a()/mul-appearance.a())*bright;
        float cr=sample(appearance.color(),age,row,0),cg=sample(appearance.color(),age,row,8),cb=sample(appearance.color(),age,row,16);
        float alpha,red,green,blue;
        switch(appearance.shader()){
            case ADD -> {alpha=stripAlpha;red=(1+cr)*r*alpha;green=(1+cg)*g*alpha;blue=(1+cb)*b*alpha;}
            case MODULATE -> {alpha=stripAlpha*modA;red=cr*r;green=cg*g;blue=cb*b;}
            case CRAZY -> {alpha=appearance.ratio()*stripAlpha;red=r*stripAlpha;green=g*stripAlpha;blue=b*stripAlpha;}
            default -> {alpha=appearance.ratio()*stripAlpha;red=cr*r;green=cg*g;blue=cb*b;}
        }
        for(int corner:CORNERS)emit(out,sprite,(corner&1)*2-1,(corner>>1)*2-1,x,y,z,sx,sy,cos,sin,red,green,blue,alpha);
    }
    private static void emit(VertexConsumer out,TextureAtlasSprite sprite,float cx,float cy,float x,float y,float z,float sx,float sy,float cos,float sin,float r,float g,float b,float alpha) {
        float rx=(cx*cos-cy*sin)*sx,uy=(cx*sin+cy*cos)*sy;
        out.addVertex(x+rx*RIGHT.x+uy*UP.x,y+rx*RIGHT.y+uy*UP.y,z+rx*RIGHT.z+uy*UP.z)
            .setUv(sprite.getU((cx+1)*.5f),sprite.getV((1-cy)*.5f))
            .setColor(Math.clamp(r,0,1),Math.clamp(g,0,1),Math.clamp(b,0,1),Math.clamp(alpha,0,1)).setLight(15728880);
    }
    private static float packedSize(float blocks){return ((short)((blocks/ParticleEmitter.STUD-127)*256+.5f)/256f+127)*ParticleEmitter.STUD;}
}
