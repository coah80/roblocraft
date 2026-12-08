package com.roblocraft.tnt;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TntBlock;

public final class RobloxTntBlock extends TntBlock {
    public static final MapCodec<TntBlock> CODEC=simpleCodec(RobloxTntBlock::new);
    public RobloxTntBlock(Properties properties){super(properties);}
    @Override public MapCodec<TntBlock> codec(){return CODEC;}
    @Override public void wasExploded(Level level,BlockPos pos,Explosion explosion){
        if(level.isClientSide)return;
        RobloxTntEntity tnt=new RobloxTntEntity(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,explosion.getIndirectSourceEntity());
        tnt.setFuse(level.random.nextInt(tnt.getFuse()/4)+tnt.getFuse()/8);
        level.addFreshEntity(tnt);
    }
}
