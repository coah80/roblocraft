package com.roblocraft.gear;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MoveGearTest {
    @BeforeAll static void boot(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}

    @Test void starterSetExcludesCreativeToolsAndKeepsProtocolOrdinals(){
        GearKind[] defaults={GearKind.SWORD,GearKind.ROCKET_LAUNCHER,GearKind.SLINGSHOT,GearKind.SUPERBALL,
                GearKind.PAINTBALL_GUN,GearKind.TROWEL,GearKind.TIMEBOMB,GearKind.GRAB,GearKind.CLONE,GearKind.HAMMER};
        for(int i=0;i<defaults.length;i++){
            assertEquals(i,defaults[i].ordinal());
            assertEquals(i<7,defaults[i].defaultGear());
        }
        assertEquals(defaults.length,GearKind.MOVE.ordinal());
        assertFalse(GearKind.MOVE.defaultGear());
        assertTrue(GearKind.MOVE.buildTool());
    }

    @Test void reachIsStrictAtSixtyStudsInEveryDirection(){
        Vec3 eye=new Vec3(12,64,-3);
        for(Vec3 axis:new Vec3[]{new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,0,-1)}){
            assertTrue(GearRules.moveInReach(Vec3.ZERO,axis.scale(21.6-1e-6)));
            assertFalse(GearRules.moveInReach(Vec3.ZERO,axis.scale(21.6)));
            assertFalse(GearRules.moveInReach(Vec3.ZERO,axis.scale(21.6+1e-6)));
            assertTrue(GearRules.moveInReach(eye,eye.add(axis.scale(21.6-1e-6))));
            assertFalse(GearRules.moveInReach(eye,eye.add(axis.scale(21.6+1e-6))));
        }
        assertTrue(GearRules.moveInReach(eye,eye));
        assertFalse(GearRules.moveInReach(eye,new Vec3(Double.NaN,0,0)));
        assertFalse(GearRules.moveInReach(eye,new Vec3(Double.POSITIVE_INFINITY,0,0)));
        assertFalse(GearRules.moveInReach(Vec3.ZERO,new Vec3(16,16,0)));
    }

    @Test void blockRefusalRequiresFullSolidsOnBothFaces(){
        var stone=Blocks.STONE.defaultBlockState();var air=Blocks.AIR.defaultBlockState();
        assertTrue(GearRules.moveJoined(new Supports(stone,stone),BlockPos.ZERO));
        assertFalse(GearRules.moveJoined(new Supports(stone,air),BlockPos.ZERO));
        assertFalse(GearRules.moveJoined(new Supports(air,stone),BlockPos.ZERO));
        assertFalse(GearRules.moveJoined(new Supports(air,air),BlockPos.ZERO));
        assertFalse(GearRules.moveJoined(new Supports(Blocks.STONE_SLAB.defaultBlockState(),stone),BlockPos.ZERO));
        assertFalse(GearRules.moveJoined(new Supports(stone,Blocks.WATER.defaultBlockState()),BlockPos.ZERO));
    }

    @Test void partRefusalIncludesSleepingPartsAndMixedBlockContacts(){
        AABB part=new AABB(0,0,0,2,1,2),top=new AABB(.5,1,.5,1.5,2,1.5),bottom=new AABB(0,-1,0,1,0,1);
        assertTrue(GearRules.moveJoined(GearRules.movePartTouches(part,top,true,true),GearRules.movePartTouches(part,bottom,true,false)));
        assertTrue(GearRules.moveJoined(GearRules.movePartTouches(part,top,true,true),GearRules.moveTouches(part,bottom,false)));
        assertTrue(GearRules.moveJoined(GearRules.moveTouches(part,top,true),GearRules.movePartTouches(part,bottom,true,false)));
        assertFalse(GearRules.moveJoined(GearRules.movePartTouches(part,top,false,true),GearRules.movePartTouches(part,bottom,true,false)));
        assertFalse(GearRules.moveJoined(GearRules.movePartTouches(part,top,true,true),GearRules.movePartTouches(part,bottom,false,false)));
    }

    @Test void contactBoundsExcludeSidesEdgesAndGaps(){
        AABB part=new AABB(0,0,0,2,1,2);
        assertTrue(GearRules.moveTouches(part,new AABB(.5,1.01,.5,1.5,2,1.5),true));
        assertFalse(GearRules.moveTouches(part,new AABB(.5,1.03,.5,1.5,2,1.5),true));
        assertFalse(GearRules.moveTouches(part,new AABB(2,1,0,3,2,1),true));
        assertFalse(GearRules.moveTouches(part,new AABB(0,1,2,1,2,3),true));
        assertFalse(GearRules.moveTouches(part,new AABB(2,0,0,3,1,2),true));
        assertFalse(GearRules.moveTouches(part,new AABB(0,1,0,1,2,1),false));
        assertTrue(GearRules.moveTouches(part,new AABB(-1,-2,-1,3,0,3),false));
    }

    private record Supports(BlockState above,BlockState below) implements BlockGetter {
        @Override public BlockEntity getBlockEntity(BlockPos pos){return null;}
        @Override public BlockState getBlockState(BlockPos pos){return pos.equals(BlockPos.ZERO.above())?above:pos.equals(BlockPos.ZERO.below())?below:Blocks.AIR.defaultBlockState();}
        @Override public FluidState getFluidState(BlockPos pos){return getBlockState(pos).getFluidState();}
        @Override public int getHeight(){return 384;}
        @Override public int getMinBuildHeight(){return -64;}
    }
}
