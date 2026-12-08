package com.roblocraft.gear;

import com.roblocraft.physics.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import org.joml.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.lang.Math;

public class GearRulesTest {
    @BeforeAll static void boot(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @Test void paintOnlyFullSolidsWithoutData(){
        var world=EmptyBlockGetter.INSTANCE;var pos=BlockPos.ZERO;
        assertTrue(GearRules.paintEligible(Blocks.STONE.defaultBlockState(),world,pos));
        for(var block:new net.minecraft.world.level.block.Block[]{Blocks.STONE_SLAB,Blocks.CHEST,Blocks.OAK_DOOR,Blocks.OAK_SIGN,Blocks.AIR,Blocks.BEDROCK,Blocks.OBSIDIAN})assertFalse(GearRules.paintEligible(block.defaultBlockState(),world,pos),block.toString());
    }
    @Test void ballElasticityIncludesSurface(){assertEquals(.75,GearRules.elasticity(Material.Plastic),1e-9);assertEquals(.6,GearRules.elasticity(Material.Slate),1e-9);assertEquals(.575,GearRules.elasticity(Material.Ice),1e-9);}
    @Test void dependentBlocksCannotBecomeLooseBlockStates(){
        for(var block:new net.minecraft.world.level.block.Block[]{Blocks.OAK_PRESSURE_PLATE,Blocks.REPEATER,Blocks.LANTERN,Blocks.AMETHYST_CLUSTER,Blocks.CAKE,Blocks.CANDLE,Blocks.CACTUS,Blocks.SUGAR_CANE,Blocks.SCAFFOLDING,Blocks.COCOA,Blocks.CHORUS_PLANT,Blocks.HANGING_ROOTS,Blocks.BAMBOO,Blocks.POINTED_DRIPSTONE})assertTrue(GearRules.dependent(block.defaultBlockState()),block.toString());
        assertFalse(GearRules.dependent(Blocks.STONE.defaultBlockState()));assertFalse(GearRules.dependent(Blocks.OAK_LOG.defaultBlockState()));
    }
    @Test void collisionIgnoresIntangiblesAndAcceptsOnlySolidTargets(){
        assertTrue(GearRules.collision(false,false,false,true,false,false,false));assertTrue(GearRules.collision(false,false,false,false,true,false,false));assertTrue(GearRules.collision(false,false,false,false,false,true,false));assertTrue(GearRules.collision(false,false,false,false,false,false,true));
        assertFalse(GearRules.collision(true,false,false,true,true,true,true));assertFalse(GearRules.collision(false,true,false,true,true,true,true));assertFalse(GearRules.collision(false,false,true,true,true,true,true));assertFalse(GearRules.collision(false,false,false,false,false,false,false));
    }
    @Test void radiusCutoffIsStrict(){assertTrue(GearRules.radiusAllowed(1.99,1));assertFalse(GearRules.radiusAllowed(2,1));assertFalse(GearRules.radiusAllowed(3,1));assertFalse(GearRules.radiusAllowed(0,0));}
    @Test void torqueUsesWorldInertiaAndBlastAxis(){
        var b=new RigidBox(1,new Vector3d(),new Vector3d(1,2,3),Material.Plastic);b.orientation.rotationY(.7);b.refresh();
        var n=new Vector3d(1,2,3).normalize();double j=.1;
        var expected=b.inverseInertiaWorld.transform(new Vector3d(n).mul(j*.5*b.radius));
        b.angularImpulse(new Vector3d(n).mul(j*.5*b.radius));assertTrue(expected.equals(b.angularVelocity,1e-10));
        b.angularVelocity.zero();b.angularImpulse(new Vector3d(n).mul(1e9));assertTrue(b.angularVelocity.length()>40);
    }
    @Test void onlyConvertedBlocksWithProperToolsDrop(){
        for(boolean creative:new boolean[]{false,true})for(boolean tool:new boolean[]{false,true})assertFalse(GearRules.drops(false,creative,tool));
        assertTrue(GearRules.drops(true,false,true));assertFalse(GearRules.drops(true,false,false));assertFalse(GearRules.drops(true,true,true));
    }
    @Test void permissionsRequireAllThreeChecks(){
        for(boolean op:new boolean[]{false,true}){assertFalse(GearRules.permission(false,false,false,op));assertFalse(GearRules.permission(true,true,false,op));}
        assertFalse(GearRules.permission(true,false,true,false));assertTrue(GearRules.permission(true,false,true,true));assertTrue(GearRules.permission(true,false,false,false));
    }
    @Test void limiterSharesTickBudget(){var r=new GearRules.RateLimiter();assertTrue(r.accept(10,4));assertFalse(r.accept(10,4));assertFalse(r.accept(13,4));assertTrue(r.accept(14,4));var drag=new GearRules.RateLimiter();assertTrue(drag.accept(1,1));assertFalse(drag.accept(1,1));assertTrue(drag.accept(2,1));}
    @Test void quarterTurnsKeepAlignmentAndReturnAfterFour(){
        var q=new Quaterniond();for(int i=0;i<4;i++){q=new Quaterniond().rotationY(Math.PI/2).mul(q);assertTrue(GearRules.axisAligned(q));}assertEquals(1,Math.abs(q.w),1e-9);
        assertTrue(GearRules.axisAligned(new Quaterniond().rotationAxis(Math.PI/2,1,0,0)));assertFalse(GearRules.axisAligned(new Quaterniond().rotationY(.2)));
    }
    @Test void placementRotatesDirectionalAndAxisStates(){
        var q=new Quaterniond().rotationY(Math.PI/2);
        assertEquals(net.minecraft.core.Direction.EAST,GearRules.placementState(Blocks.FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.SOUTH),q).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(net.minecraft.core.Direction.Axis.Z,GearRules.placementState(Blocks.OAK_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS,net.minecraft.core.Direction.Axis.X),q).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS));
        assertNull(GearRules.placementState(Blocks.FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.NORTH),new Quaterniond().rotationAxis(Math.PI/2,1,0,0)));
    }
    @Test void replacementRequiresGeometryAndPaidClone(){
        assertTrue(GearRules.replace(true,true,true,true,true,false,false));assertTrue(GearRules.replace(true,true,true,true,false,true,false));assertTrue(GearRules.replace(true,true,true,true,false,false,true));
        assertFalse(GearRules.replace(true,true,true,true,false,false,false));assertFalse(GearRules.replace(false,true,true,true,true,true,true));assertFalse(GearRules.replace(true,false,true,true,true,true,true));assertFalse(GearRules.replace(true,true,false,true,true,true,true));assertFalse(GearRules.replace(true,true,true,false,true,true,true));
    }
}
