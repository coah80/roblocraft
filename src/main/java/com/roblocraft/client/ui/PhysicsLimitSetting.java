package com.roblocraft.client.ui;

import com.roblocraft.parts.PhysicsLimit;
import net.minecraft.client.Minecraft;

public final class PhysicsLimitSetting {
    private static final int[] PRESETS={50,100,200,300,400,600,800,1000,1500,2000,3000,4000,5000};
    private PhysicsLimitSetting(){}
    public static int[] presets(){return PRESETS.clone();}
    public static boolean editable(){return Minecraft.getInstance().hasSingleplayerServer();}
    public static void step(int direction){
        int current=PhysicsLimit.get(),next=current;
        if(direction>0){for(int preset:PRESETS)if(preset>current){next=preset;break;}if(next==current)next=PhysicsLimit.MAX;}
        else for(int i=PRESETS.length-1;i>=0;i--)if(PRESETS[i]<current){next=PRESETS[i];break;}
        if(direction<0&&next==current)next=PhysicsLimit.MIN;
        set(next);
    }
    public static void set(int limit){
        var server=Minecraft.getInstance().getSingleplayerServer();
        if(server==null)return;
        int clamped=PhysicsLimit.clamp(limit);
        PhysicsLimit.applyRemote(clamped);
        server.execute(()->PhysicsLimit.set(server,clamped));
    }
}
