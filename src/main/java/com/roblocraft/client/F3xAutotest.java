package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.admin.KohlsAdmin;
import com.roblocraft.f3x.*;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import org.joml.*;
import java.util.*;
import java.lang.Math;

public final class F3xAutotest {
    private static int ticks;
    private static boolean started;
    private static volatile boolean prepared;
    private static UUID partId,secondId;
    private static final UUID[] visualIds=new UUID[6];
    private static UUID trussId,spawnId,wedgeId;
    private static volatile boolean visualPrepared;
    private static boolean primaryDialog,secondaryDialog;
    private static int paintBefore;
    private static boolean pickedSlope;
    private static double perfMax,perfTotal;
    private static int perfSamples;
    private static void check(String name, boolean ok, Object value) { AutotestResults.check("f3x", name, ok, value); }
    private static PhysicsPartEntity part(ServerPlayer p){return (PhysicsPartEntity)p.serverLevel().getEntity(partId);}
    private static PhysicsPartEntity create(ServerLevel level,Vec3 pos,Vector3f size,Quaternionf q,Material mat){var p=new PhysicsPartEntity(PhysicsParts.TYPE,level);p.anchored=true;p.setF3x();p.setPos(pos);p.configure(size,q,mat,0xa3a2a5,null,-1,true);level.addFreshEntity(p);PhysicsParts.manager(level).add(p);return p;}
    private static boolean edit(ServerPlayer p,String action,List<UUID> parts,List<BlockPos> blocks,int axis,int mode,double amount,int color,String material){p.server.getWorldData().overworldData().setGameTime(p.serverLevel().getGameTime()+3);return F3xServer.execute(p,new F3xPayload(p.serverLevel().dimension().location().toString(),action,parts,blocks,axis,mode,amount,0,0,0,color,material));}
    private static boolean partEdit(ServerPlayer p,String action,int axis,int mode,double amount){return edit(p,action,List.of(partId),List.of(),axis,mode,amount,0xffffff,"Wood");}
    private static CompoundTag save(PhysicsPartEntity p){return p.saveWithoutId(new CompoundTag());}
    private static void phase9bServerTests(ServerPlayer p) {
        var level=p.serverLevel();
        var states=List.of(Blocks.GRASS_BLOCK.defaultBlockState(),Blocks.OAK_PLANKS.defaultBlockState(),Blocks.STONE_BRICKS.defaultBlockState(),Blocks.RED_WOOL.defaultBlockState());
        for(int i=0;i<states.size();i++) {
            var pos=new BlockPos(-8+i*2,-58,3);var expected=states.get(i);level.setBlockAndUpdate(pos,expected);
            boolean unanchored=edit(p,"anchor",List.of(),List.of(pos),0,0,0,0,"Plastic");
            var converted=PhysicsParts.manager(level).parts().stream().filter(a->a.converted&&a.position().distanceTo(Vec3.atCenterOf(pos))<1e-6).findFirst().orElseThrow();
            boolean appearance=converted.renderMode()==PhysicsPartEntity.RenderMode.BLOCKSTATE&&converted.blockState()==expected;
            boolean restored=edit(p,"anchor",List.of(converted.getUUID()),List.of(),0,0,1,0,"Plastic")&&level.getBlockState(pos)==expected;
            check("blockstate_render_restore_"+i,unanchored&&appearance&&restored,expected+" render="+converted.renderMode()+" exact="+restored);
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        }
        var specimen=create(level,new Vec3(-4,-56,4),new Vector3f(.72f),new Quaternionf(),Material.Plastic);
        UUID id=specimen.getUUID();
        record Property(String action,int axis,int mode,double value,int color,String key,java.util.function.Predicate<PhysicsPartEntity> matches) {}
        var operations=List.of(
            new Property("surface",0,0,0,0,"Inlets",a->a.building().getCompound("Surfaces").getString("0").equals("Inlets")&&!a.building().getCompound("Surfaces").contains("1")),
            new Property("mesh",0,0,0,0,"Head",a->a.building().getCompound("Mesh").getString("Kind").equals("Head")),
            new Property("meshscale",1,0,2,0,"",a->a.building().getCompound("Mesh").getDouble("ScaleY")==2),
            new Property("meshoffset",2,0,.5,0,"",a->a.building().getCompound("Mesh").getDouble("OffsetZ")==.5),
            new Property("meshcolor",0,0,0,0x123456,"",a->a.building().getCompound("Mesh").getInt("Color")==0x123456),
            new Property("mesh",0,0,0,0,"FileMesh",a->a.building().getCompound("Mesh").getString("Kind").equals("FileMesh")),
            new Property("meshasset",0,0,0,0,"head",a->a.building().getCompound("Mesh").getString("Asset").equals("head")),
            new Property("texture",0,0,2,0,"face",a->a.building().getCompound("Textures").getCompound("2").getString("Kind").equals("Decal")),
            new Property("texture",0,1,4,0,"studs",a->a.building().getCompound("Textures").getCompound("4").getString("Kind").equals("Texture")),
            new Property("texalpha",2,0,.4,0,"",a->a.building().getCompound("Textures").getCompound("2").getDouble("Transparency")==.4),
            new Property("texu",4,0,3,0,"",a->a.building().getCompound("Textures").getCompound("4").getDouble("U")==3),
            new Property("texv",4,0,4,0,"",a->a.building().getCompound("Textures").getCompound("4").getDouble("V")==4),
            new Property("light",0,0,0,0,"PointLight",a->a.building().getCompound("Light").getDouble("Range")==8),
            new Property("brightness",0,0,2,0,"",a->a.building().getCompound("Light").getDouble("Brightness")==2),
            new Property("range",0,0,20,0,"",a->a.building().getCompound("Light").getDouble("Range")==20),
            new Property("lightcolor",0,0,0,0xabcdef,"",a->a.building().getCompound("Light").getInt("Color")==0xabcdef),
            new Property("light",0,0,0,0,"SpotLight",a->a.building().getCompound("Light").getString("Kind").equals("SpotLight")),
            new Property("lightangle",0,0,45,0,"",a->a.building().getCompound("Light").getDouble("Angle")==45),
            new Property("lightface",0,0,3,0,"",a->a.building().getCompound("Light").getInt("Face")==3));
        int index=0;CompoundTag latestBefore=null;
        for(var row:operations) {
            var before=save((PhysicsPartEntity)level.getEntity(id));
            latestBefore=before;
            boolean applied=edit(p,row.action(),List.of(id),List.of(),row.axis(),row.mode(),row.value(),row.color(),row.key());
            var live=(PhysicsPartEntity)level.getEntity(id);var after=save(live);var loaded=new PhysicsPartEntity(PhysicsParts.TYPE,level);loaded.load(after);
            boolean persisted=row.matches().test(live)&&loaded.building().equals(live.building());
            boolean undone=edit(p,"undo",List.of(),List.of(),0,0,0,0,"")&&save((PhysicsPartEntity)level.getEntity(id)).equals(before);
            boolean redone=edit(p,"redo",List.of(),List.of(),0,0,0,0,"")&&save((PhysicsPartEntity)level.getEntity(id)).equals(after);
            check("phase9b_property_history_"+index++,applied&&persisted&&undone&&redone,row.action()+" persisted="+persisted+" undo="+undone+" redo="+redone);
        }
        var original=save((PhysicsPartEntity)level.getEntity(id));
        var withoutMesh=create(level,new Vec3(-2,-56,4),new Vector3f(.72f),new Quaternionf(),Material.Plastic);
        var otherTag=save(withoutMesh);UUID otherId=withoutMesh.getUUID();
        boolean atomic=!edit(p,"meshscale",List.of(id,otherId),List.of(),0,0,3,0,"")&&save((PhysicsPartEntity)level.getEntity(id)).equals(original)&&save((PhysicsPartEntity)level.getEntity(otherId)).equals(otherTag);
        boolean sameHistory=edit(p,"undo",List.of(),List.of(),0,0,0,0,"")&&save((PhysicsPartEntity)level.getEntity(id)).equals(latestBefore)&&save((PhysicsPartEntity)level.getEntity(otherId)).equals(otherTag);
        sameHistory&=edit(p,"redo",List.of(),List.of(),0,0,0,0,"")&&save((PhysicsPartEntity)level.getEntity(id)).equals(original);
        check("phase9b_multi_target_atomic",atomic&&sameHistory,"both snapshots and prior undo/redo record retained");
        for(var row:List.of(new Property("meshasset",0,0,0,0,"123456",a->true),new Property("texture",0,0,2,0,"https://example.com/a",a->true),new Property("surface",0,0,6,0,"Weld",a->true),new Property("meshscale",0,0,Double.NaN,0,"",a->true),new Property("texu",4,0,0,0,"",a->true),new Property("range",0,0,61,0,"",a->true))) {
            boolean refused=!edit(p,row.action(),List.of(id),List.of(),row.axis(),row.mode(),row.value(),row.color(),row.key());
            check("phase9b_refuse_"+index++,refused&&save((PhysicsPartEntity)level.getEntity(id)).equals(original),row.action()+" "+row.key());
        }
        edit(p,"light",List.of(id),List.of(),0,0,0,0,"Remove");
        edit(p,"light",List.of(id),List.of(),0,0,0,0,"PointLight");
        F3xLighting.tick(level);var oldCell=BlockPos.containing(((PhysicsPartEntity)level.getEntity(id)).position());
        boolean initial=level.getBlockState(oldCell).is(Blocks.LIGHT);
        boolean moved=edit(p,"move",List.of(id),List.of(),0,0,6,0,"");F3xLighting.tick(level);
        var newCell=BlockPos.containing(((PhysicsPartEntity)level.getEntity(id)).position());
        boolean followed=level.getBlockState(oldCell).isAir()&&level.getBlockState(newCell).is(Blocks.LIGHT);
        boolean undo=edit(p,"undo",List.of(),List.of(),0,0,0,0,"");F3xLighting.tick(level);
        boolean restored=level.getBlockState(oldCell).is(Blocks.LIGHT)&&level.getBlockState(newCell).isAir();
        var unrelated=oldCell.above();level.setBlockAndUpdate(unrelated,Blocks.LIGHT.defaultBlockState());
        boolean deleted=edit(p,"delete",List.of(id),List.of(),0,0,0,0,"");F3xLighting.tick(level);
        check("phase9b_light_lifecycle",initial&&moved&&followed&&undo&&restored&&deleted&&level.getBlockState(oldCell).isAir()&&level.getBlockState(unrelated).is(Blocks.LIGHT),"follow="+followed+" undo="+restored+" unrelated retained");
        level.setBlockAndUpdate(unrelated,Blocks.AIR.defaultBlockState());
        var jointA=create(level,new Vec3(-8,-55,5),new Vector3f(.72f),new Quaternionf(),Material.Plastic);
        var jointB=create(level,new Vec3(-7.28,-55,5),new Vector3f(.72f),new Quaternionf(),Material.Plastic);
        UUID aId=jointA.getUUID(),bId=jointB.getUUID();
        var beforeA=save(jointA);var beforeB=save(jointB);
        boolean welded=edit(p,"weld",List.of(aId,bId),List.of(),0,0,1,0,"");
        boolean endpoints=F3xJoints.linked((PhysicsPartEntity)level.getEntity(aId),bId)&&F3xJoints.linked((PhysicsPartEntity)level.getEntity(bId),aId);
        boolean jointUndo=edit(p,"undo",List.of(),List.of(),0,0,0,0,"")&&save((PhysicsPartEntity)level.getEntity(aId)).equals(beforeA)&&save((PhysicsPartEntity)level.getEntity(bId)).equals(beforeB);
        boolean jointRedo=edit(p,"redo",List.of(),List.of(),0,0,0,0,"")&&F3xJoints.linked((PhysicsPartEntity)level.getEntity(aId),bId);
        boolean broken=edit(p,"weld",List.of(aId),List.of(),0,0,0,0,"")&&F3xJoints.links((PhysicsPartEntity)level.getEntity(aId)).isEmpty()&&F3xJoints.links((PhysicsPartEntity)level.getEntity(bId)).isEmpty();
        boolean breakUndo=edit(p,"undo",List.of(),List.of(),0,0,0,0,"")&&F3xJoints.linked((PhysicsPartEntity)level.getEntity(bId),aId);
        check("phase9b_weld_history",welded&&endpoints&&jointUndo&&jointRedo&&broken&&breakUndo,"both endpoints, create/remove undo/redo");
        var manager=PhysicsParts.manager(level);
        boolean dynamic=edit(p,"anchor",List.of(bId),List.of(),0,0,0,0,"");
        var pinned=(PhysicsPartEntity)level.getEntity(bId);var pinnedPosition=pinned.position();
        for(int step=0;step<12;step++)manager.tick();
        boolean imported=pinned.position().distanceTo(pinnedPosition)<1e-6;
        var anchor=(PhysicsPartEntity)level.getEntity(aId);var anchorTag=save(anchor);
        manager.remove(anchor);anchor.discard();
        for(int step=0;step<12;step++)manager.tick();
        boolean incomplete=pinned.position().distanceTo(pinnedPosition)<1e-6&&pinned.body.frozen;
        var reloaded=new PhysicsPartEntity(PhysicsParts.TYPE,level);reloaded.load(anchorTag);level.addFreshEntity(reloaded);manager.add(reloaded);
        for(int step=0;step<12;step++)manager.tick();
        boolean repinned=pinned.position().distanceTo(pinnedPosition)<1e-6;
        boolean disconnected=edit(p,"weld",List.of(bId),List.of(),0,0,0,0,"");
        for(int step=0;step<12;step++)manager.tick();
        boolean released=((PhysicsPartEntity)level.getEntity(bId)).getY()<pinnedPosition.y-.1;
        boolean restoredJoint=edit(p,"undo",List.of(),List.of(),0,0,0,0,"");
        for(int step=0;step<12;step++)manager.tick();
        boolean undoPinned=((PhysicsPartEntity)level.getEntity(bId)).position().distanceTo(pinnedPosition)<1e-6;
        check("phase9b_joint_admission",dynamic&&imported&&incomplete&&repinned&&disconnected&&released&&restoredJoint&&undoPinned,"pin="+imported+" incomplete="+incomplete+" reload="+repinned+" release="+released+" undo="+undoPinned);
        edit(p,"anchor",List.of(bId),List.of(),0,0,1,0,"");
        edit(p,"weld",List.of(aId),List.of(),0,0,0,0,"");
        for(String surface:List.of("Weld","Glue")) {
            boolean applied=edit(p,"surface",List.of(aId),List.of(),0,0,4,0,surface);
            boolean connected=F3xJoints.linked((PhysicsPartEntity)level.getEntity(aId),bId)&&F3xJoints.linked((PhysicsPartEntity)level.getEntity(bId),aId);
            boolean reverted=edit(p,"undo",List.of(),List.of(),0,0,0,0,"")&&F3xJoints.links((PhysicsPartEntity)level.getEntity(aId)).isEmpty()&&F3xJoints.links((PhysicsPartEntity)level.getEntity(bId)).isEmpty();
            check("phase9b_touching_"+surface,applied&&connected&&reverted,"right touching face and partner undo");
        }
        edit(p,"surface",List.of(aId),List.of(),0,0,4,0,"Hinge");
        check("phase9b_hinge_render_only",F3xJoints.links((PhysicsPartEntity)level.getEntity(aId)).isEmpty(),"Hinge texture, no fixed joint");
        edit(p,"delete",List.of(aId,bId),List.of(),0,0,0,0,"");
        for(String shape:List.of("Normal","Truss","Wedge","Corner","Cylinder","Ball","Seat","VehicleSeat","Spawn")) {
            var beforeIds=PhysicsParts.manager(level).parts().stream().map(PhysicsPartEntity::getUUID).collect(java.util.stream.Collectors.toSet());
            p.server.getWorldData().overworldData().setGameTime(level.getGameTime()+3);
            boolean made=F3xServer.execute(p,new F3xPayload(level.dimension().location().toString(),"new",List.of(),List.of(),0,0,.72,-6,-58,4,0,shape,.72,.72));
            var created=PhysicsParts.manager(level).parts().stream().filter(a->!beforeIds.contains(a.getUUID())).findFirst().orElseThrow();
            boolean behavior=created.anchored&&created.lifetime==-1&&created.buildingShape().equals(shape)&&!created.collisionSlices().isEmpty();
            if(shape.equals("Seat")||shape.equals("VehicleSeat")) {
                created.interact(p,net.minecraft.world.InteractionHand.MAIN_HAND);behavior&=p.getVehicle()==created;
                UUID seatId=created.getUUID();
                boolean editedSeat=edit(p,"paint",List.of(seatId),List.of(),0,0,0,0x123456,"");
                behavior&=editedSeat&&p.getVehicle()==level.getEntity(seatId);
                boolean undoSeat=edit(p,"undo",List.of(),List.of(),0,0,0,0,"");
                behavior&=undoSeat&&p.getVehicle()==level.getEntity(seatId);p.stopRiding();
            }
            check("phase9b_shape_"+shape,made&&behavior,created.building()+" passenger="+p.isPassenger());
            edit(p,"delete",List.of(created.getUUID()),List.of(),0,0,0,0,"");
        }
    }
    private static void serverTests(ServerPlayer p){
        var level=p.serverLevel();p.server.getPlayerList().deop(p.getGameProfile());check("non_op_denied",KohlsAdmin.execute(p,"btools2","")==0,p.getInventory().items);
        p.server.getPlayerList().op(p.getGameProfile());p.server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(p.getGameProfile(),4,false));
        check("command_gives_item",KohlsAdmin.execute(p,"btools2","")==1&&p.getInventory().contains(new ItemStack(F3xServer.ITEM)),p.getInventory().items);
        p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack(),"roblocraft btools2 me");check("brigadier_command",p.getInventory().contains(new ItemStack(F3xServer.ITEM)),"btools2");
        p.getInventory().selected=0;p.getInventory().setItem(0,new ItemStack(F3xServer.ITEM));
        partId=create(level,new Vec3(2,-59,5),new Vector3f(1.44f,.72f,.72f),new Quaternionf(),Material.Plastic).getUUID();
        secondId=create(level,new Vec3(4,-59,5),new Vector3f(.72f),new Quaternionf(),Material.Plastic).getUUID();
        var original=save(part(p));check("part_move",partEdit(p,"move",0,0,2)&&Math.abs(part(p).getX()-2.72)<1e-6,part(p).position());
        var afterMove=save(part(p));check("undo_exact",edit(p,"undo",List.of(),List.of(),0,0,0,0,"Plastic")&&save(part(p)).equals(original),save(part(p)));
        check("redo_exact",edit(p,"redo",List.of(),List.of(),0,0,0,0,"Plastic")&&save(part(p)).equals(afterMove),part(p).position());
        check("part_resize",partEdit(p,"resize",0,1,1)&&Math.abs(part(p).size().x-2.16)<1e-5,part(p).size());
        check("part_rotate",partEdit(p,"rotate",1,1,90)&&Math.abs(new Quaterniond(part(p).rotation()).transform(new Vector3d(1,0,0)).z+1)<1e-5,part(p).rotation());
        record ModeOperation(String action,int mode) {}
        for(var row:List.of(new ModeOperation("move",1),new ModeOperation("move",2),new ModeOperation("rotate",0),new ModeOperation("rotate",1),new ModeOperation("rotate",2))){
            var a=part(p);var b=(PhysicsPartEntity)level.getEntity(secondId);var aTag=save(a);var bTag=save(b);var aPos=a.position();var bPos=b.position();
            boolean applied=edit(p,row.action(),List.of(secondId,partId),List.of(),row.action().equals("move")?0:1,row.mode(),row.action().equals("move")?1:15,0,"Plastic");
            var newA=part(p).position();var newB=((PhysicsPartEntity)level.getEntity(secondId)).position();
            boolean geometry=row.action().equals("move")?newA.distanceTo(aPos.add(0,0,-.36))<1e-5&&newB.distanceTo(bPos.add(row.mode()==1?new Vec3(.36,0,0):new Vec3(0,0,-.36)))<1e-5:
                row.mode()==0?newA.distanceTo(aPos)>.01&&newB.distanceTo(bPos)>.01:row.mode()==1?newA.distanceTo(aPos)<1e-6&&newB.distanceTo(bPos)<1e-6:newA.distanceTo(aPos)<1e-6&&newB.distanceTo(bPos)>.01;
            boolean undo=edit(p,"undo",List.of(),List.of(),0,0,0,0,"Plastic")&&save(part(p)).equals(aTag)&&save((PhysicsPartEntity)level.getEntity(secondId)).equals(bTag);
            check("mode_"+row.action()+"_"+row.mode(),applied&&geometry&&undo,"geometry="+geometry+" undo="+undo);
        }
        var beforeNormal=part(p).position();float beforeSize=part(p).size().y;
        boolean resized=partEdit(p,"resize",1,0,1)&&Math.abs(part(p).size().y-beforeSize-.36)<1e-5&&part(p).position().distanceTo(beforeNormal.add(0,.18,0))<1e-5;
        check("mode_normal_resize",resized,part(p).position());edit(p,"undo",List.of(),List.of(),0,0,0,0,"Plastic");
        record PartOperation(String name,String action,double amount,java.util.function.Predicate<PhysicsPartEntity> matches) {}
        for(var row:List.of(
            new PartOperation("paint","paint",0,a->a.color()==0xff0000),
            new PartOperation("material","material",0,a->a.material==Material.Wood),
            new PartOperation("transparency","transparency",.4,a->Math.abs(a.transparency()-.4)<1e-5),
            new PartOperation("reflectance","reflectance",.8,a->Math.abs(a.reflectance()-.8)<1e-5),
            new PartOperation("collision_false","collision",0,a->!a.canCollide()&&!a.body.canCollide),
            new PartOperation("collision_true","collision",1,PhysicsPartEntity::canCollide),
            new PartOperation("unanchor","anchor",0,a->!a.anchored),
            new PartOperation("anchor","anchor",1,a->a.anchored))){
            boolean edited=edit(p,row.action(),List.of(partId),List.of(),0,0,row.amount(),0xff0000,"Wood");
            check("part_"+row.name(),edited&&row.matches().test(part(p)),save(part(p)));
        }
        var state=save(part(p));
        var convertedState=create(level,new Vec3(8,-55,4),new Vector3f(.36f),new Quaternionf().rotationY(.4f),Material.Slate);
        convertedState.configure(new Vector3f(.36f),new Quaternionf().rotationY(.4f),Material.Slate,0xa3a2a5,Blocks.STONE.defaultBlockState(),200,true);
        convertedState.converted=true;convertedState.attach();convertedState.body.sleep();
        for(var row:Map.of("edited_f3x",part(p),"converted_sleeping_block",convertedState).entrySet()){
            var source=row.getValue();var before=save(source);var copy=new PhysicsPartEntity(PhysicsParts.TYPE,level);copy.load(before);copy.attach();
            boolean fields=copy.size().equals(source.size())&&copy.material==source.material&&Objects.equals(copy.blockState(),source.blockState())&&copy.lifetime==source.lifetime&&copy.body.orientation.equals(source.body.orientation,1e-5)&&copy.sleeping()==source.sleeping()&&copy.converted==source.converted&&copy.anchored==source.anchored&&copy.canCollide()==source.canCollide()&&copy.color()==source.color()&&copy.transparency()==source.transparency()&&copy.reflectance()==source.reflectance();
            check("part_nbt_"+row.getKey(),fields&&save(copy).equals(before),"before="+before+" after="+save(copy));
        }
        convertedState.discard();
        int count=PhysicsParts.manager(level).parts().size();check("clone_part",partEdit(p,"clone",0,0,0)&&PhysicsParts.manager(level).parts().size()==count+1,"zero offset duplicate");
        check("delete_part",partEdit(p,"delete",0,0,0)&&level.getEntity(partId)==null,"no drops");
        check("undo_delete",edit(p,"undo",List.of(),List.of(),0,0,0,0,"Plastic")&&save(part(p)).equals(state),"restored full state");
        var b=new BlockPos(0,-60,7);level.setBlockAndUpdate(b,Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));
        var log=b.east();level.setBlockAndUpdate(log,Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS,Direction.Axis.X));
        check("block_move",edit(p,"move",List.of(),List.of(b,log),1,0,1,0,"Plastic")&&level.getBlockState(b).isAir()&&level.getBlockState(b.above()).is(Blocks.OAK_STAIRS),"stairs and log moved together");
        check("block_rotate",edit(p,"rotate",List.of(),List.of(b.above(),log.above()),1,2,90,0,"Plastic")&&level.getBlockState(log.above()).getValue(BlockStateProperties.AXIS)==Direction.Axis.Z,"focus-pivot quarter turn");
        check("block_undo_rotate",edit(p,"undo",List.of(),List.of(),0,0,0,0,"Plastic")&&level.getBlockState(b.above()).getValue(BlockStateProperties.HORIZONTAL_FACING)==Direction.NORTH,"stairs facing restored");
        check("block_redo_rotate",edit(p,"redo",List.of(),List.of(),0,0,0,0,"Plastic"),"reapplied");
        var stone=new BlockPos(-2,-60,7);level.setBlockAndUpdate(stone,Blocks.STONE.defaultBlockState());
        record BlockOperation(String name,java.util.function.BooleanSupplier passes) {}
        for(var row:List.of(
            new BlockOperation("paint",()->edit(p,"paint",List.of(),List.of(stone),0,0,0,0xff0000,"Plastic")&&level.getBlockState(stone).is(Blocks.RED_CONCRETE)),
            new BlockOperation("material",()->edit(p,"material",List.of(),List.of(stone),0,0,0,0xffffff,"Wood")&&level.getBlockState(stone).is(Blocks.OAK_PLANKS)),
            new BlockOperation("resize",()->edit(p,"resize",List.of(),List.of(stone),0,1,1,1,"Wood")&&level.getBlockState(stone.east()).is(Blocks.OAK_PLANKS)&&level.getBlockState(stone.west()).is(Blocks.OAK_PLANKS)),
            new BlockOperation("clone",()->edit(p,"clone",List.of(),List.of(stone,stone.east(),stone.west()),0,0,0,0,"Plastic")&&level.getBlockState(stone.above()).is(Blocks.OAK_PLANKS)),
            new BlockOperation("delete",()->edit(p,"delete",List.of(),List.of(stone.above()),0,0,0,0,"Plastic")&&level.getBlockState(stone.above()).isAir()),
            new BlockOperation("delete_undo",()->edit(p,"undo",List.of(),List.of(),0,0,0,0,"Plastic")&&level.getBlockState(stone.above()).is(Blocks.OAK_PLANKS))))check("block_"+row.name(),row.passes().getAsBoolean(),level.getBlockState(stone));
        check("block_collision_refused",!edit(p,"collision",List.of(),List.of(stone),0,0,0,0,"Plastic"),"notification");
        var collisionState=level.getBlockState(stone);check("block_collision_true",edit(p,"collision",List.of(),List.of(stone),0,0,1,0,"Plastic")&&level.getBlockState(stone)==collisionState,"already collidable");
        check("block_unanchor",edit(p,"anchor",List.of(),List.of(stone),0,0,0,0,"Plastic")&&level.getBlockState(stone).isAir(),"converted with block loot provenance");
        var converted=PhysicsParts.manager(level).parts().stream().filter(a->a.converted&&a.position().distanceTo(Vec3.atCenterOf(stone))<1e-6).findFirst().orElseThrow();
        check("block_reanchor",edit(p,"anchor",List.of(converted.getUUID()),List.of(),0,0,1,0,"Plastic")&&level.getBlockState(stone).is(Blocks.OAK_PLANKS),"integer-cell block restoration");
        double mixedStart=part(p).getZ();check("mixed_move",edit(p,"move",List.of(partId),List.of(stone),2,0,1,0,"Plastic")&&Math.abs(part(p).getZ()-mixedStart-1)<1e-6&&level.getBlockState(stone.south()).is(Blocks.OAK_PLANKS),"one block displacement for both target kinds");edit(p,"undo",List.of(),List.of(),0,0,0,0,"Plastic");
        var chest=new BlockPos(0,-60,10);level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());check("chest_unselectable",!edit(p,"delete",List.of(),List.of(chest),0,0,0,0,"Plastic")&&level.getBlockEntity(chest)!=null,"chest intact");
        var protectedPos=stone.offset(4,0,0);level.setBlockAndUpdate(protectedPos,Blocks.BEDROCK.defaultBlockState());check("protected_destination_atomic",!edit(p,"move",List.of(),List.of(stone),0,0,4,0,"Plastic")&&level.getBlockState(stone).is(Blocks.OAK_PLANKS)&&level.getBlockState(protectedPos).is(Blocks.BEDROCK),"whole edit refused");
        check("protected_source",!edit(p,"delete",List.of(),List.of(protectedPos),0,0,0,0,"Plastic"),"bedrock unselectable");
        check("reach_refused",!partEdit(p,"move",0,0,1001),part(p).position());
        check("fractional_block_move_refused",!edit(p,"move",List.of(),List.of(stone),0,0,.5,0,"Plastic"),"integer-only");
        check("rate_limit",!F3xServer.execute(p,new F3xPayload(level.dimension().location().toString(),"delete",List.of(partId),List.of(),0,0,0,0,0,0,0,"Plastic")),"second transaction same tick");
        p.server.getWorldData().overworldData().setGameTime(level.getGameTime()+3);int beforeNew=PhysicsParts.manager(level).parts().size();check("new_part_anchored",F3xServer.execute(p,new F3xPayload(level.dimension().location().toString(),"new",List.of(),List.of(),0,0,1,0,-59,4,0,"Plastic"))&&PhysicsParts.manager(level).parts().size()==beforeNew+1&&PhysicsParts.manager(level).parts().stream().anyMatch(a->a.position().distanceTo(new Vec3(0,-59,4))<1e-6&&a.anchored&&a.lifetime==-1),"Normal anchored part");
        var transition=create(level,new Vec3(10,-52,4),new Vector3f(.36f),new Quaternionf(),Material.Plastic);var manager=PhysicsParts.manager(level);transition.anchored=false;manager.add(transition);manager.world.wake(transition.body);manager.tick();boolean fell=transition.getY()<-52;transition.anchored=true;manager.add(transition);double held=transition.getY();manager.tick();check("anchor_bucket_transition",fell&&transition.body.anchored&&transition.getY()==held,"falls after direct unanchor, holds after direct anchor");
        phase9bServerTests(p);
        var ramp=create(level,new Vec3(12,-58.2,6),new Vector3f(8,.36f,2),new Quaternionf().rotationZ((float)Math.PI/6),Material.Brick);
        p.teleportTo(7.8,-60,6);p.setOnGround(true);com.roblocraft.RobloxServer.applyStep(p,true);double start=p.getY();for(int i=0;i<55;i++)p.move(MoverType.SELF,new Vec3(.12,-.08,0));check("walk_rotated_ramp",p.getY()>start+1.5,p.position());p.teleportTo(.5,-60,.5);
        PhysicsParts.manager(level).clear();
        partId=create(level,new Vec3(0,-59.3,5),new Vector3f(1.44f,.72f,.72f),new Quaternionf(),Material.Plastic).getUUID();secondId=create(level,new Vec3(2,-59.3,5),new Vector3f(.72f),new Quaternionf(),Material.Plastic).getUUID();
        for(int i=0;i<F3xServer.MATERIALS.size();i++){var sample=create(level,new Vec3(-10+i,-59.2,9),new Vector3f(.85f),new Quaternionf(),F3xServer.MATERIALS.get(i));if(sample.material==Material.Neon)sample.setColor(0x39ff14);if(sample.material==Material.Glass)sample.setColor(0xaaffff);}
        for(int x=-1;x<=1;x++)level.setBlockAndUpdate(new BlockPos(x,-60,7),Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState());
        p.teleportTo(-2,-60,.5);
        ((com.roblocraft.gear.GearEffects)p).roblocraft$forceUntil(0);
        prepared=true;
    }
    private static void shot(Minecraft mc,String name){Screenshot.grab(mc.gameDirectory,"f3x-"+name+".png",mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] f3x screenshot={} {}",name,m.getString()));}
    private static void phase9bVisual(ServerPlayer p) {
        var level=p.serverLevel();PhysicsParts.manager(level).clear();
        int i=0;
        for(String shape:List.of("Normal","Truss","Wedge","Corner","Cylinder","Ball","Seat","VehicleSeat","Spawn")) {
            var part=create(level,new Vec3(-6+i*1.5,-59.2,8),new Vector3f(1),new Quaternionf(),Material.Plastic);
            var tag=new CompoundTag();tag.putString("Shape",shape);part.setBuilding(tag);i++;
        }
        var truss=create(level,new Vec3(-9,-57,5),new Vector3f(.72f,6,.72f),new Quaternionf(),Material.Plastic);var trussTag=new CompoundTag();trussTag.putString("Shape","Truss");truss.setBuilding(trussTag);trussId=truss.getUUID();
        var spawn=create(level,new Vec3(9,-59.8,5),new Vector3f(1.5f,.4f,1.5f),new Quaternionf(),Material.Plastic);var spawnTag=new CompoundTag();spawnTag.putString("Shape","Spawn");spawn.setBuilding(spawnTag);spawnId=spawn.getUUID();
        var wedge=create(level,new Vec3(-6,-57.8,5),new Vector3f(1.5f),new Quaternionf().rotationY((float)Math.PI),Material.Plastic);var wedgeTag=new CompoundTag();wedgeTag.putString("Shape","Wedge");wedge.setBuilding(wedgeTag);wedgeId=wedge.getUUID();
        for(i=0;i<8;i++) {
            var part=create(level,new Vec3(-5.25+i*1.5,-58.1,10),new Vector3f(1),new Quaternionf(),Material.Plastic);
            var tag=new CompoundTag();var surfaces=new CompoundTag();String kind=new String[]{"Studs","Inlets","Smooth","Weld","Glue","Universal","Hinge","Motor"}[i];
            for(int face=0;face<6;face++)surfaces.putString(Integer.toString(face),kind);tag.put("Surfaces",surfaces);part.setBuilding(tag);
        }
        for(i=0;i<6;i++)visualIds[i]=create(level,new Vec3(-3.5+i*1.4,-58.7,5),new Vector3f(.9f),new Quaternionf(),Material.Plastic).getUUID();
        var surface=(PhysicsPartEntity)level.getEntity(visualIds[0]);var surfaceTag=new CompoundTag();var sides=new CompoundTag();sides.putString("3","Universal");surfaceTag.put("Surfaces",sides);surface.setBuilding(surfaceTag);
        var mesh=(PhysicsPartEntity)level.getEntity(visualIds[1]);var meshData=new CompoundTag();var head=new CompoundTag();head.putString("Kind","Head");meshData.put("Mesh",head);mesh.setBuilding(meshData);
        var texture=(PhysicsPartEntity)level.getEntity(visualIds[2]);var data=new CompoundTag();var overlays=new CompoundTag();var decal=new CompoundTag();decal.putString("Kind","Decal");decal.putString("Asset","face");overlays.put("3",decal);data.put("Textures",overlays);texture.setBuilding(data);
        F3xJoints.weld(List.of((PhysicsPartEntity)level.getEntity(visualIds[3]),(PhysicsPartEntity)level.getEntity(visualIds[4])),(PhysicsPartEntity)level.getEntity(visualIds[4]));PhysicsParts.manager(level).refreshJoints();
        F3xServer.fixture(true);try{edit(p,"light",List.of(visualIds[4]),List.of(),0,0,0,0,"PointLight");edit(p,"range",List.of(visualIds[4]),List.of(),0,0,35,0,"");}finally{F3xServer.fixture(false);}
        for(i=0;i<4;i++) {
            var state=List.of(Blocks.GRASS_BLOCK.defaultBlockState(),Blocks.OAK_PLANKS.defaultBlockState(),Blocks.STONE_BRICKS.defaultBlockState(),Blocks.RED_WOOL.defaultBlockState()).get(i);
            var part=create(level,new Vec3(-2.25+i*1.5,-57,12),new Vector3f(1),new Quaternionf(),PhysicsParts.material(state));part.converted=true;part.configure(new Vector3f(1),new Quaternionf(),PhysicsParts.material(state),0xffffff,state,-1,true);
        }
        visualPrepared=true;
    }
    private static void trussClientCheck(Minecraft mc) {
        var world=new CharacterWorldAdapter(mc.level);
        var humanoid=new com.roblocraft.humanoid.Humanoid(world);
        humanoid.spawn(new org.joml.Vector3d(-9/.36,-60/.36+3,4.3/.36),0,new org.joml.Vector3d());
        humanoid.moveDirection.set(0,0,1);
        boolean climbed=false;double start=0,rise=0;
        for(int i=0;i<27;i++) {
            var root=humanoid.body.position(new org.joml.Vector3d());world.refresh(root.x*.36,root.y*.36,root.z*.36);
            humanoid.tick(12);
            if(i==0)start=humanoid.body.y();
            climbed|=humanoid.stateType()==com.roblocraft.humanoid.StateType.CLIMBING;
            rise=Math.max(rise,(humanoid.body.y()-start)*.36);
        }
        check("phase9b_truss_climb",find(mc,trussId)!=null&&climbed&&rise>1,"Climbing="+climbed+" rise="+rise);
    }
    private static void selectVisual(Minecraft mc,int index,int tool) {
        var target=find(mc,visualIds[index]);F3xClient.PARTS.clear();F3xClient.BLOCKS.clear();if(target!=null)F3xClient.select(new EntityHitResult(target),false,false);F3xClient.choose(tool);F3xClient.clearNotice();
    }
    private static boolean fireColorDialog(Minecraft mc,int row,float hue) {
        cursor(mc,120,334+row*28);F3xClient.mouse(0,1);F3xClient.mouse(0,0);
        if(!(mc.screen instanceof F3xColorScreen screen))return false;
        double scale=com.roblocraft.client.ui.UiConfig.scale()/mc.getWindow().getGuiScale();
        int ox=com.roblocraft.client.ui.UiDraw.width()/2-105,oy=com.roblocraft.client.ui.UiDraw.height()/2-90;
        screen.mouseClicked((ox+hue*180)*scale,oy*scale,0);screen.mouseReleased(0,0,0);
        screen.mouseClicked((ox+200)*scale,oy*scale,0);screen.mouseReleased(0,0,0);
        screen.mouseClicked((ox+50)*scale,(oy+193)*scale,0);screen.mouseReleased(0,0,0);
        return mc.screen==null;
    }
    public static void tick(Minecraft mc){
        mc.options.pauseOnLostFocus=false;mc.options.hideGui=false;mc.getToasts().clear();
        if(!started){started=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{try{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var l=p.serverLevel();p.setGameMode(GameType.CREATIVE);p.teleportTo(.5,-60,.5);p.getInventory().clearContent();PhysicsParts.manager(l).clear();l.setDayTime(6000);var entities=new ArrayList<net.minecraft.world.entity.Entity>();l.getAllEntities().forEach(entities::add);for(var e:entities)if(e!=p)e.discard();for(int x=-16;x<=18;x++)for(int z=-4;z<=15;z++){l.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.GRASS_BLOCK.defaultBlockState());for(int y=-60;y<=-52;y++)l.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}F3xServer.fixture(true);try{serverTests(p);}finally{F3xServer.fixture(false);}}catch(Exception e){F3xServer.fixture(false);AutotestResults.fail("f3x","server_exception",e);Roblocraft.LOGGER.error("F3X test exception",e);prepared=true;}});}
        if(!prepared)return;ticks++;com.roblocraft.client.camera.RobloxCamera.INSTANCE.setView(0,ticks>=115?28:10,ticks>=115?15:20);
        if(ticks==25){F3xClient.clearNotice();mc.gui.getChat().clearMessages(true);com.roblocraft.client.ui.CoreGui.MESSAGES.clear();var target=find(mc,partId);if(target!=null)F3xClient.select(new EntityHitResult(target),false,false);check("part_selection",F3xClient.PARTS.contains(partId),F3xClient.PARTS);}
        if(ticks==26)F3xClient.send("move",0,0,1);
        if(ticks==40){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);check("network_move",Math.abs(part(p).getX()-.36)<1e-6,part(p).position());});}
        if(ticks==48){F3xClient.clearNotice();mc.gui.getChat().clearMessages(true);com.roblocraft.client.ui.CoreGui.MESSAGES.clear();}
        if(ticks==50)shot(mc,"dock-move");
        if(ticks==55){var target=find(mc,secondId);if(target!=null)F3xClient.select(new EntityHitResult(target),true,false);check("multi_select",F3xClient.PARTS.size()==2,F3xClient.PARTS);}
        if(ticks==60)shot(mc,"handles");
        if(ticks==65)F3xClient.choose(2);
        if(ticks==70)shot(mc,"rotate-arcs");
        if(ticks==75)F3xClient.choose(3);
        if(ticks==80)shot(mc,"paint-palette");
        if(ticks==85){F3xClient.choose(5);F3xClient.materialOpen=true;}
        if(ticks==90)shot(mc,"material-samples");
        if(ticks==95){F3xClient.choose(0);F3xClient.PARTS.clear();F3xClient.BLOCKS.clear();F3xClient.select(new BlockHitResult(Vec3.atCenterOf(new BlockPos(0,-60,7)),Direction.UP,new BlockPos(0,-60,7),false),false,false);check("select_block",F3xClient.BLOCKS.size()==1,F3xClient.BLOCKS);F3xClient.BLOCKS.add(new BlockPos(-1,-60,7));F3xClient.BLOCKS.add(new BlockPos(1,-60,7));}
        if(ticks==100)shot(mc,"block-region");
        if(ticks==105){F3xClient.PARTS.clear();F3xClient.BLOCKS.clear();F3xClient.rectangleSelect(300,200,1000,600);check("rectangle_select",F3xClient.PARTS.contains(partId)&&!F3xClient.BLOCKS.isEmpty(),F3xClient.PARTS.size()+" parts "+F3xClient.BLOCKS.size()+" blocks");F3xClient.downX=300;F3xClient.downY=200;cursor(mc,1000,600);F3xClient.rectangle=true;F3xClient.down=true;}
        if(ticks==110){shot(mc,"rectangle-select");F3xClient.rectangle=false;F3xClient.down=false;}
        if(ticks==115){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->phase9bVisual(mc.getSingleplayerServer().getPlayerList().getPlayer(id)));}
        if(ticks==125&&visualPrepared){trussClientCheck(mc);selectVisual(mc,0,4);net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new F3xPayload(mc.level.dimension().location().toString(),"surface",List.of(visualIds[0]),List.of(),0,0,0,0,0,0,0,"Inlets"));}
        if(ticks==130){var wedge=find(mc,wedgeId);F3xClient.PARTS.clear();F3xClient.BLOCKS.clear();F3xClient.choose(4);if(wedge!=null){F3xClient.select(new EntityHitResult(wedge),false,false);var point=F3xClient.project(wedge.position());if(point!=null){cursor(mc,point[0],point[1]);F3xClient.pick(1);pickedSlope=mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==wedge&&hit.getLocation().distanceTo(wedge.position())<.1;F3xClient.mouse(0,1);F3xClient.mouse(0,0);}}}
        if(ticks==134){var wedge=find(mc,wedgeId);check("phase9b_wedge_face_pointer",pickedSlope&&wedge!=null&&wedge.building().getCompound("Surfaces").getString("0").equals("Studs"),wedge==null?"missing":wedge.building());selectVisual(mc,0,4);}
        if(ticks==135){var target=find(mc,visualIds[0]);check("phase9b_network_surface",target!=null&&target.building().getCompound("Surfaces").getString("0").equals("Inlets"),target==null?"missing":target.building());shot(mc,"phase9b-surface");}
        if(ticks==140){selectVisual(mc,0,8);cursor(mc,120,334);F3xClient.mouse(0,1);F3xClient.mouse(0,0);}
        if(ticks==145)shot(mc,"phase9b-shapes");
        if(ticks==150)selectVisual(mc,1,9);
        if(ticks==155)shot(mc,"phase9b-mesh");
        if(ticks==156){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);edit(p,"mesh",List.of(visualIds[1]),List.of(),0,0,0,0,"FileMesh");edit(p,"meshasset",List.of(visualIds[1]),List.of(),0,0,0,0,"torso");});}
        if(ticks==159)shot(mc,"phase9b-filemesh");
        if(ticks==160){selectVisual(mc,2,10);var target=find(mc,visualIds[2]);if(target!=null){var hit=target.position().add(0,0,-.45);var screen=F3xClient.project(hit);if(screen!=null){cursor(mc,screen[0],screen[1]);mc.hitResult=new EntityHitResult(target,hit);F3xClient.mouse(0,1);F3xClient.mouse(0,0);}}}
        if(ticks==165)shot(mc,"phase9b-decal");
        if(ticks==166){cursor(mc,180,334);F3xClient.mouse(0,1);F3xClient.mouse(0,0);net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new F3xPayload(mc.level.dimension().location().toString(),"texture",List.of(visualIds[2]),List.of(),0,1,3,0,0,0,0,"studs"));}
        if(ticks==169)shot(mc,"phase9b-texture");
        if(ticks==170){selectVisual(mc,3,11);var target=find(mc,visualIds[4]);if(target!=null)F3xClient.select(new EntityHitResult(target),true,false);}
        if(ticks==175)shot(mc,"phase9b-weld");
        if(ticks==180){selectVisual(mc,4,12);mc.level.setDayTime(18000);var server=mc.getSingleplayerServer();server.execute(()->server.overworld().setDayTime(18000));}
        if(ticks==190)shot(mc,"phase9b-lighting");
        if(ticks==195){selectVisual(mc,5,13);mc.level.setDayTime(6000);var server=mc.getSingleplayerServer();server.execute(()->{server.overworld().setDayTime(6000);var part=(PhysicsPartEntity)server.overworld().getEntity(visualIds[5]);var effects=new CompoundTag();for(String type:List.of("Fire","Smoke","Sparkles"))effects.put(type,com.roblocraft.fx.EffectProperties.defaults(type));part.setEffects(effects);});}
        if(ticks==200){paintBefore=F3xClient.color;primaryDialog=fireColorDialog(mc,3,0);}
        if(ticks==205)secondaryDialog=fireColorDialog(mc,6,.5f);
        if(ticks==215){var target=find(mc,visualIds[5]);var fire=target==null?new CompoundTag():target.effects().getCompound("Fire");check("phase9b_fire_color_callbacks",primaryDialog&&secondaryDialog&&fire.getInt("Color")==0xff0000&&fire.getInt("SecondaryColor")==0x00ffff&&F3xClient.color==paintBefore,fire);}
        if(ticks==220)shot(mc,"phase9b-decorate");
        if(ticks==221){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);p.teleportTo(9,-59.6,5);});}
        if(ticks==224){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var server=mc.getSingleplayerServer();var p=server.getPlayerList().getPlayer(id);var spawn=(PhysicsPartEntity)p.serverLevel().getEntity(spawnId);var dimension=p.serverLevel().dimension();boolean recorded=p.getRespawnPosition()!=null&&p.getRespawnDimension().equals(dimension);p.setHealth(0);p.connection.handleClientCommand(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));var respawned=server.getPlayerList().getPlayer(id);boolean clear=spawn.collisionSlices().stream().noneMatch(respawned.getBoundingBox()::intersects);check("phase9b_spawn_respawn",recorded&&respawned.serverLevel().dimension().equals(dimension)&&Math.abs(respawned.getX()-spawn.getX())<1e-6&&Math.abs(respawned.getZ()-spawn.getZ())<1e-6&&respawned.getY()>spawn.getBoundingBox().maxY&&respawned.getY()<spawn.getBoundingBox().maxY+.1&&clear,"feet="+respawned.position()+" clear="+clear);respawned.teleportTo(-2,-60,.5);});}
        if(ticks==225){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var l=p.serverLevel();PhysicsParts.manager(l).clear();for(int i=0;i<8000;i++)create(l,new Vec3(-15+i%50*.5,-55,i/50*.5),new Vector3f(.18f),new Quaternionf(),Material.Plastic);check("anchored_count",PhysicsParts.manager(l).parts().size()==8000,"8000");});}
        if(ticks>=240&&ticks<=280){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);double ms=PhysicsParts.manager(p.serverLevel()).milliseconds();perfMax=Math.max(perfMax,ms);perfTotal+=ms;perfSamples++;});}
        if(ticks==290){Roblocraft.LOGGER.info("[RoblocraftTest] f3x BENCHMARK samples={} meanMs={} maxMs={}",perfSamples,perfTotal/Math.max(1,perfSamples),perfMax);AutotestResults.finish("f3x");}
        if(ticks==292){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);p.getInventory().clearContent();PhysicsParts.manager(p.serverLevel()).clear();});}
        if(ticks==295)mc.stop();
    }
    private static PhysicsPartEntity find(Minecraft mc,UUID id){for(var e:mc.level.entitiesForRendering())if(e instanceof PhysicsPartEntity p&&p.getUUID().equals(id))return p;return null;}
    private static void cursor(Minecraft mc,double x,double y){var mouse=(com.roblocraft.mixin.client.MouseAccess)mc.mouseHandler;mouse.robloxCursorX(x);mouse.robloxCursorY(y);}
}
