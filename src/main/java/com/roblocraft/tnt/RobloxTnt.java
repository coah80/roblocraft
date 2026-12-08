package com.roblocraft.tnt;

import com.roblocraft.gear.GearServer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.gameevent.GameEvent;

public final class RobloxTnt {
    public static final RobloxTntBlock BLOCK=Registry.register(BuiltInRegistries.BLOCK,GearServer.id("roblox_tnt"),new RobloxTntBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.TNT)));
    public static final Item ITEM=Registry.register(BuiltInRegistries.ITEM,GearServer.id("roblox_tnt"),new BlockItem(BLOCK,new Item.Properties()));
    public static final EntityType<RobloxTntEntity> TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,GearServer.id("roblox_tnt"),EntityType.Builder.<RobloxTntEntity>of(RobloxTntEntity::new,MobCategory.MISC).fireImmune().sized(.98f,.98f).eyeHeight(.15f).clientTrackingRange(10).updateInterval(10).build("roblocraft:roblox_tnt"));
    public static void prime(Level level,BlockPos pos,LivingEntity owner){
        if(level.isClientSide)return;
        var tnt=new RobloxTntEntity(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,owner);
        level.addFreshEntity(tnt);
        level.playSound(null,tnt.getX(),tnt.getY(),tnt.getZ(),SoundEvents.TNT_PRIMED,SoundSource.BLOCKS,1,1);
        level.gameEvent(owner,GameEvent.PRIME_FUSE,pos);
    }
    public static void initialize(){
        ((FireBlock)Blocks.FIRE).setFlammable(BLOCK,15,100);
        ItemGroupEvents.modifyEntriesEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,GearServer.id("gears"))).register(entries->entries.accept(ITEM));
        DispenserBlock.registerBehavior(ITEM,new DefaultDispenseItemBehavior(){
            @Override protected ItemStack execute(BlockSource source,ItemStack stack){
                BlockPos pos=source.pos().relative(source.state().getValue(DispenserBlock.FACING));
                prime(source.level(),pos,null);stack.shrink(1);return stack;
            }
        });
    }
}
