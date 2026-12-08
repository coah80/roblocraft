package com.roblocraft.tnt;

import com.roblocraft.gear.GearServer;
import com.roblocraft.gear.RobloxExplosion;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import java.util.UUID;

public final class RobloxTntEntity extends PrimedTnt {
    private LivingEntity owner;
    private UUID ownerId;
    public RobloxTntEntity(EntityType<? extends RobloxTntEntity> type,Level level){super(type,level);setBlockState(RobloxTnt.BLOCK.defaultBlockState());}
    public RobloxTntEntity(Level level,double x,double y,double z,LivingEntity owner){
        this(RobloxTnt.TYPE,level);
        setPos(x,y,z);
        double angle=level.random.nextDouble()*Math.PI*2;
        setDeltaMovement(-Math.sin(angle)*.02,.2,-Math.cos(angle)*.02);
        setFuse(80);xo=x;yo=y;zo=z;
        this.owner=owner;ownerId=owner==null?null:owner.getUUID();
    }
    @Override public LivingEntity getOwner(){
        if(owner==null&&ownerId!=null&&level() instanceof ServerLevel level&&level.getEntity(ownerId) instanceof LivingEntity living)owner=living;
        return owner;
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag){super.addAdditionalSaveData(tag);if(ownerId!=null)tag.putUUID("RobloxTntOwner",ownerId);}
    @Override protected void readAdditionalSaveData(CompoundTag tag){super.readAdditionalSaveData(tag);ownerId=tag.hasUUID("RobloxTntOwner")?tag.getUUID("RobloxTntOwner"):null;owner=null;}
    @Override public void restoreFrom(net.minecraft.world.entity.Entity original){super.restoreFrom(original);if(original instanceof RobloxTntEntity tnt){owner=tnt.owner;ownerId=tnt.ownerId;}}
    public void detonate(){
        if(!(level() instanceof ServerLevel level))return;
        GearServer.sound(level,position(),"rocket_shot",1,1);
        RobloxExplosion.explodeTnt(level,position().add(0,.0625,0),10,1000000,getOwner());
    }
}
