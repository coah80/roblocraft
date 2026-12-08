package com.roblocraft.parts;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;

public final class MobPieceEntity extends Entity {
    public static final EntityType<MobPieceEntity> TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,
        ResourceLocation.fromNamespaceAndPath("roblocraft","mob_piece"),
        EntityType.Builder.<MobPieceEntity>of(MobPieceEntity::new,MobCategory.MISC).sized(1,1).clientTrackingRange(160).noSave().noSummon().build("roblocraft:mob_piece"));
    public MobPieceEntity(EntityType<? extends MobPieceEntity> type,Level level){super(type,level);noPhysics=true;}
    public static void initialize() {}
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
