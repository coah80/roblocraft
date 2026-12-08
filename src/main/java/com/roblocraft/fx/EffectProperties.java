package com.roblocraft.fx;

import net.minecraft.nbt.CompoundTag;
import java.util.Set;

public final class EffectProperties {
    public static final Set<String> TYPES=Set.of("Fire","Smoke","Sparkles");
    public static CompoundTag defaults(String type){
        if(!TYPES.contains(type))throw new IllegalArgumentException("Unknown effect");
        var t=new CompoundTag();t.putBoolean("Enabled",true);
        if(type.equals("Fire")){t.putFloat("Size",5);t.putFloat("Heat",9);t.putInt("Color",0xec8b46);t.putInt("SecondaryColor",0x8b5037);}
        if(type.equals("Smoke")){t.putFloat("Size",1);t.putFloat("RiseVelocity",1);t.putFloat("Opacity",.5f);t.putInt("Color",0xffffff);}
        if(type.equals("Sparkles"))t.putInt("Color",0x9019ff);
        return t;
    }
    public static CompoundTag edit(CompoundTag effects,String type,String field,double value,int color){
        if(!TYPES.contains(type)||!Double.isFinite(value))throw new IllegalArgumentException("Invalid effect");
        var out=effects.copy();
        if(field.equals("Remove")){out.remove(type);return out;}
        var t=out.contains(type)?out.getCompound(type).copy():defaults(type);
        switch(field){
            case "Enabled"->t.putBoolean(field,value!=0);
            case "Color"->t.putInt(field,color&0xffffff);
            case "SecondaryColor"->{if(!type.equals("Fire"))throw new IllegalArgumentException("Fire property");t.putInt(field,color&0xffffff);}
            case "Size"->{if(type.equals("Sparkles"))throw new IllegalArgumentException("No Sparkles Size");t.putFloat(field,(float)Math.clamp(value,type.equals("Fire")?2:.1,type.equals("Fire")?30:100));}
            case "Heat"->{if(!type.equals("Fire"))throw new IllegalArgumentException("Fire property");t.putFloat(field,(float)Math.clamp(value,-25,25));}
            case "RiseVelocity"->{if(!type.equals("Smoke"))throw new IllegalArgumentException("Smoke property");t.putFloat(field,(float)Math.clamp(value,-25,25));}
            case "Opacity"->{if(!type.equals("Smoke"))throw new IllegalArgumentException("Smoke property");t.putFloat(field,(float)Math.clamp(value,0,1));}
            default->throw new IllegalArgumentException("Unknown effect property");
        }
        out.put(type,t);return out;
    }
}
