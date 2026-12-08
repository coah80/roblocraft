package com.roblocraft.client.avatar;

import com.roblocraft.roblox.R15Data;
import org.joml.Matrix4f;
import java.util.*;

public record AvatarDefinition(int id, List<Part> parts, R15Data r15, List<Effect> effects) {
    /** A light or particle emitter an accessory carries: its rig part, frame in that part, Roblox class, properties and (for ParticleEmitters) the particle texture. */
    public record Effect(int part, Matrix4f local, String kind, com.google.gson.JsonObject props, net.minecraft.resources.ResourceLocation texture) {}
    public record Part(int index, String mesh, String texture, int color, Matrix4f local) {}
    public static final AvatarDefinition CLASSIC=classic();
    public AvatarDefinition(int id,List<Part> parts){this(id,parts,null,List.of());}
    public AvatarDefinition(int id,List<Part> parts,R15Data r15){this(id,parts,r15,List.of());}
    public boolean isR15(){return r15!=null;}
    /** Rig geometry for R15 definitions; the default layout for R6 ones so callers never need a null check. */
    public R15Rig.Layout layout(){return r15==null?R15Rig.DEFAULT:r15.layout();}
    private static AvatarDefinition classic() {
        List<Part> parts=new ArrayList<>();
        for(int i=0;i<6;i++) parts.add(new Part(i,i==0?"r6_head":"box",i==0?"face_classic.png":"white.png",i==0||i==2||i==3?0xf5cd30:i==1?0x0d69ac:0xa4bd47,new Matrix4f()));
        return new AvatarDefinition(0,List.copyOf(parts));
    }
    public static AvatarDefinition byId(int id) {return CLASSIC;}
}
