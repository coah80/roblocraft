package com.roblocraft.client.gear;

import com.roblocraft.gear.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import java.util.*;

public final class RocketWhoosh extends AbstractTickableSoundInstance {
    private static final Map<Integer,RocketWhoosh> LOOPS=new HashMap<>();
    private final GearProjectile projectile;
    private RocketWhoosh(GearProjectile e){super(GearServer.SOUNDS.get("rocket_whoosh_01"),SoundSource.PLAYERS,RandomSource.create());projectile=e;looping=true;delay=0;volume=.7f;pitch=1;tick();}
    public static void update(Minecraft mc){
        LOOPS.entrySet().removeIf(e->{if(mc.level!=null&&mc.level.getEntity(e.getKey())==e.getValue().projectile)return false;e.getValue().stop();mc.getSoundManager().stop(e.getValue());return true;});
        if(mc.level==null)return;
        for(var e:com.roblocraft.client.ClientEntities.others())if(e instanceof GearProjectile p&&p.kind()==GearKind.ROCKET_LAUNCHER&&!LOOPS.containsKey(e.getId())){
            RocketWhoosh sound=new RocketWhoosh(p);LOOPS.put(e.getId(),sound);mc.getSoundManager().play(sound);
        }
    }
    public static void clear(){for(var sound:LOOPS.values()){sound.stop();Minecraft.getInstance().getSoundManager().stop(sound);}LOOPS.clear();}
    @Override public void tick(){if(projectile.isRemoved())stop();else{x=projectile.getX();y=projectile.getY();z=projectile.getZ();}}
}
