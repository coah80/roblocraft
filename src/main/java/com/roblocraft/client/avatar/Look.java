package com.roblocraft.client.avatar;

import net.minecraft.resources.ResourceLocation;

/** How a mesh is drawn beyond its texture: Roblox Transparency and Reflectance, Neon, the PBR gloss and metalness, and an optional emissive texture drawn full bright over the lit mesh. */
public record Look(float transparency,float reflectance,boolean neon,float gloss,float metalness,ResourceLocation glow) {
    public static final Look NONE=new Look(0,0,false,0,0,null);
    public boolean plain(){return transparency<=0&&reflectance<=0&&!neon&&gloss<=0&&metalness<=0&&glow==null;}
}
