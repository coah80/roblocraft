package com.roblocraft.f3x;

import com.roblocraft.gear.GearRules;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import java.util.*;

public final class F3xServer {
    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath("roblocraft", "building_tools"), new BuildingToolItem());
    public static final List<Material> MATERIALS = List.of(Material.SmoothPlastic,Material.Plastic,Material.Brick,Material.Cobblestone,Material.Concrete,Material.CorrodedMetal,Material.DiamondPlate,Material.Fabric,Material.Foil,Material.Granite,Material.Grass,Material.Ice,Material.Marble,Material.Metal,Material.Neon,Material.Pebble,Material.Sand,Material.Slate,Material.Wood,Material.WoodPlanks,Material.Glass);
    private record Change(String dimension, Map<BlockPos,BlockState> beforeBlocks, Map<BlockPos,BlockState> afterBlocks, Map<UUID,CompoundTag> beforeParts, Map<UUID,CompoundTag> afterParts) {}
    private static final Map<UUID,F3xHistory<Change>> HISTORIES = new HashMap<>();
    private static final Map<UUID,GearRules.RateLimiter> RATES = new HashMap<>();
    private static boolean silentFixture;
    public static void fixture(boolean enabled){silentFixture=enabled&&net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()&&Boolean.getBoolean("roblocraft.autotest");}
    public static boolean holding(Player p) { return p != null && p.getMainHandItem().is(ITEM); }
    public static void give(ServerPlayer p) { if (!p.getInventory().contains(new ItemStack(ITEM))) { var s=new ItemStack(ITEM); if(!p.getInventory().add(s))p.drop(s,false); } }
    public static void initialize() {
        F3xLighting.initialize();
        F3xGeometry.initialize();
        PayloadTypeRegistry.playC2S().register(F3xPayload.TYPE,F3xPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(F3xResult.TYPE,F3xResult.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(F3xPayload.TYPE,(p,c)->execute(c.player(),p));
        AttackBlockCallback.EVENT.register((p,l,h,pos,d)->holding(p)?InteractionResult.FAIL:InteractionResult.PASS);
        AttackEntityCallback.EVENT.register((p,l,h,e,hit)->holding(p)?InteractionResult.FAIL:InteractionResult.PASS);
        UseBlockCallback.EVENT.register((p,l,h,hit)->holding(p)?InteractionResult.FAIL:InteractionResult.PASS);
        UseEntityCallback.EVENT.register((p,l,h,e,hit)->holding(p)?InteractionResult.FAIL:InteractionResult.PASS);
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{HISTORIES.remove(h.player.getUUID());RATES.remove(h.player.getUUID());});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{HISTORIES.clear();RATES.clear();});
    }
    private static boolean allowed(ServerPlayer p, BlockPos pos) {
        return pos.getY() >= p.serverLevel().getMinBuildHeight() && pos.getY() < p.serverLevel().getMaxBuildHeight()
            && p.serverLevel().getWorldBorder().isWithinBounds(pos) && p.position().distanceToSqr(Vec3.atCenterOf(pos)) <= 360*360 && GearRules.allowed(p,pos);
    }
    private static void validatePart(ServerPlayer p, PhysicsPartEntity part) {
        if (part.isRemoved() || part.avatarPart() >= 0 || part.getTags().contains("roblocraft_drag") || part.getTags().contains("roblocraft_grab")) throw new IllegalArgumentException("Part isn't selectable");
        Vector3f size=part.size();
        if(!size.isFinite()||Math.min(size.x,Math.min(size.y,size.z)) < .072-1e-6||Math.max(size.x,Math.max(size.y,size.z))>32)throw new IllegalArgumentException("Part size must be 0.2 studs to 32 blocks");
        AABB box=part.getBoundingBox();
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ)))
            if(!allowed(p,pos))throw new IllegalArgumentException("Part destination is protected, unloaded or out of reach");
        for(var pos:F3xLighting.positions(part).keySet())if(!allowed(p,pos))throw new IllegalArgumentException("Light destination is protected, unloaded or out of reach");
    }
    private static CompoundTag snapshot(PhysicsPartEntity p) { return p.saveWithoutId(new CompoundTag()); }
    private static PhysicsPartEntity detached(ServerLevel l, CompoundTag tag) { var p=new PhysicsPartEntity(PhysicsParts.TYPE,l);p.load(tag.copy());return p; }
    private static void installPart(ServerLevel level, UUID id, CompoundTag tag) {
        if(level.getEntity(id) instanceof PhysicsPartEntity old){F3xLighting.remove(old);PhysicsParts.manager(level).remove(old);old.discard();}
        if(tag!=null){var next=detached(level,tag);level.addFreshEntity(next);PhysicsParts.manager(level).add(next);}
    }
    private static void apply(ServerPlayer p, Change c, boolean forward) {
        if(!p.serverLevel().dimension().location().toString().equals(c.dimension))throw new IllegalArgumentException("History belongs to another dimension");
        var expected=forward?c.beforeBlocks:c.afterBlocks;
        var blocks=forward?c.afterBlocks:c.beforeBlocks;
        var parts=forward?c.afterParts:c.beforeParts;
        var oldParts=forward?c.beforeParts:c.afterParts;
        var level=p.serverLevel();
        if(blocks.size()>32768||parts.size()>512)throw new IllegalArgumentException("Operation size limit");
        for(var e:expected.entrySet()){
            if(!allowed(p,e.getKey())||level.getBlockState(e.getKey())!=e.getValue()||level.getBlockEntity(e.getKey())!=null)throw new IllegalArgumentException("Blocks changed or permission was revoked");
            if(!e.getValue().isAir()&&!F3xBlocks.selectable(e.getValue()))throw new IllegalArgumentException("Protected block");
        }
        long anchored=PhysicsParts.manager(level).parts().stream().filter(a->a.anchored).count();
        long dynamic=PhysicsParts.manager(level).parts().stream().filter(a->!a.anchored||!a.f3x()).count();
        for(UUID id:parts.keySet()){
            var live=level.getEntity(id);
            if(oldParts.get(id)==null&&live!=null||oldParts.get(id)!=null&&!(live instanceof PhysicsPartEntity))throw new IllegalArgumentException("Part changed since the edit");
            if(live instanceof PhysicsPartEntity a){validatePart(p,a);if(a.anchored)anchored--;if(!a.anchored||!a.f3x())dynamic--;}
            var tag=parts.get(id);if(tag!=null){var next=detached(level,tag);validatePart(p,next);if(next.anchored)anchored++;if(!next.anchored||!next.f3x())dynamic++;}
        }
        if(anchored>8192||dynamic>com.roblocraft.parts.PhysicsLimit.get())throw new IllegalArgumentException("Level part limit reached");
        var drops=level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS);boolean previousDrops=drops.get();
        var manager=PhysicsParts.manager(level);
        var riders=new LinkedHashMap<UUID,List<net.minecraft.world.entity.Entity>>();
        for(var id:parts.keySet())if(level.getEntity(id) instanceof PhysicsPartEntity live&&!live.getPassengers().isEmpty())riders.put(id,List.copyOf(live.getPassengers()));
        manager.beginJointEdit();
        try{drops.set(false,p.server);for(var e:blocks.entrySet())level.setBlock(e.getKey(),e.getValue(),2|16);for(var e:parts.entrySet())installPart(level,e.getKey(),e.getValue());manager.refreshJoints();for(var pos:blocks.keySet())level.updateNeighborsAt(pos,level.getBlockState(pos).getBlock());}finally{manager.endJointEdit();drops.set(previousDrops,p.server);}
        riders.forEach((id,passengers)->{if(level.getEntity(id) instanceof PhysicsPartEntity seat&&(seat.buildingShape().equals("Seat")||seat.buildingShape().equals("VehicleSeat")))for(var rider:passengers)if(!rider.isRemoved())rider.startRiding(seat,true);});
    }
    public static boolean execute(ServerPlayer p,F3xPayload request) {
        var history=HISTORIES.computeIfAbsent(p.getUUID(),id->new F3xHistory<>());
        List<UUID> selectedParts=new ArrayList<>();List<BlockPos> selectedBlocks=new ArrayList<>();String message="";
        try {
            if(!holding(p)||!p.createCommandSourceStack().hasPermission(3)||!p.isAlive()||p.isSpectator())throw new IllegalArgumentException("You don't have permission");
            if(!p.serverLevel().dimension().location().toString().equals(request.dimension()))throw new IllegalArgumentException("Dimension changed");
            if(!RATES.computeIfAbsent(p.getUUID(),id->new GearRules.RateLimiter()).accept(p.serverLevel().getGameTime(),2))throw new IllegalArgumentException("Please slow down");
            if(request.action().equals("export"))throw new IllegalArgumentException("Export isn't available in Minecraft");
            if(request.action().equals("undo")||request.action().equals("redo")){
                boolean redo=request.action().equals("redo");var change=redo?history.redoRecord():history.undoRecord();
                if(change!=null){apply(p,change,redo);if(redo)history.redone();else history.undone();var parts=redo?change.afterParts:change.beforeParts;var blocks=redo?change.afterBlocks:change.beforeBlocks;parts.forEach((id,tag)->{if(tag!=null)selectedParts.add(id);});blocks.forEach((pos,state)->{if(!state.isAir())selectedBlocks.add(pos);});}
            } else {
                if(request.axis()<0||request.axis()>(Set.of("texalpha","texu","texv").contains(request.action())?5:2)||request.mode()<0||request.mode()>2||!Double.isFinite(request.amount())||!Double.isFinite(request.x())||!Double.isFinite(request.y())||!Double.isFinite(request.z()))throw new IllegalArgumentException("Invalid edit");
                if(request.parts().size()>512||request.blocks().size()>32768||new HashSet<>(request.parts()).size()!=request.parts().size()||new HashSet<>(request.blocks()).size()!=request.blocks().size())throw new IllegalArgumentException("Selection limit or duplicate targets");
                var level=p.serverLevel();var beforeB=new LinkedHashMap<BlockPos,BlockState>();var afterB=new LinkedHashMap<BlockPos,BlockState>();
                var beforeP=new LinkedHashMap<UUID,CompoundTag>();var afterP=new LinkedHashMap<UUID,CompoundTag>();
                var targets=new ArrayList<PhysicsPartEntity>();
                for(var id:request.parts()){
                    if(!(level.getEntity(id) instanceof PhysicsPartEntity part))throw new IllegalArgumentException("Part no longer exists");
                    validatePart(p,part);targets.add(part);beforeP.put(id,snapshot(part));
                }
                for(var pos:request.blocks()){
                    if(!allowed(p,pos)||!F3xBlocks.selectable(level.getBlockState(pos)))throw new IllegalArgumentException("Block isn't selectable");
                    beforeB.put(pos,level.getBlockState(pos));
                }
                var focus=targets.isEmpty()||request.focusBlock()?null:targets.getLast();
                boolean joiningSurface=request.action().equals("surface")&&Set.of("Weld","Glue").contains(request.material());
                boolean geometryEdit=Set.of("move","position","resize","size","rotate","rotation","anchor").contains(request.action());
                if(request.action().equals("weld")||request.action().equals("delete")||joiningSurface||geometryEdit) {
                    var jointTargets=new ArrayList<>(targets);
                    if(joiningSurface) {
                        int face=F3xToolEdits.face(request.amount(),true);
                        for(var part:targets)for(int side=0;side<6;side++)if(face==-1||face==side)jointTargets.addAll(F3xJoints.touching(level,part,side));
                    }
                    for(var related:F3xJoints.related(level,jointTargets))if(!beforeP.containsKey(related.getUUID())){validatePart(p,related);beforeP.put(related.getUUID(),snapshot(related));}
                }
                AABB bounds=null;for(var t:targets)bounds=bounds==null?t.getBoundingBox():bounds.minmax(t.getBoundingBox());for(var pos:beforeB.keySet())bounds=bounds==null?new AABB(pos):bounds.minmax(new AABB(pos));
                Vec3 pivot=bounds==null?p.position():bounds.getCenter();if(request.mode()==2){if(focus!=null)pivot=focus.position();else if(!beforeB.isEmpty())pivot=Vec3.atCenterOf(new ArrayList<>(beforeB.keySet()).getLast());}
                var turn=new Quaterniond().rotationAxis(Math.toRadians(request.amount()),request.axis()==0?1:0,request.axis()==1?1:0,request.axis()==2?1:0);
                if(request.action().equals("rotate")&&request.mode()==2&&focus!=null){var direction=new Quaterniond(focus.rotation()).transform(new Vector3d().setComponent(request.axis(),1));turn.rotationAxis(Math.toRadians(request.amount()),direction.x,direction.y,direction.z);}
                for(var target:targets){
                    var copy=detached(level,beforeP.get(target.getUUID()));var position=new Vector3d(copy.position().x,copy.position().y,copy.position().z);var rotation=new Quaterniond(copy.rotation());var size=new Vector3d(copy.size());var mat=copy.material;
                    switch(request.action()){
                        case "move" -> position.add(F3xMath.direction(request.axis(),F3xMath.Axes.values()[request.mode()],rotation,focus==null?rotation:new Quaterniond(focus.rotation())).mul(request.amount()*(request.blocks().isEmpty()?.36:1)));
                        case "position" -> position.setComponent(request.axis(),new double[]{request.x(),request.y(),request.z()}[request.axis()]*.36);
                        case "resize" -> {var resized=F3xMath.resize(new Vector3d(size).div(.36),new Vector3d(position).div(.36),rotation,request.axis(),request.color()<0?-1:1,request.amount()*(request.blocks().isEmpty()?1:1/.36),request.mode()==1);size.set(resized.size()).mul(.36);position.set(resized.center()).mul(.36);}
                        case "size" -> size.setComponent(request.axis(),new double[]{request.x(),request.y(),request.z()}[request.axis()]*.36);
                        case "rotate" -> {if(request.mode()!=1){position=F3xMath.orbit(position,new Vector3d(pivot.x,pivot.y,pivot.z),turn);rotation.premul(turn);}else rotation.mul(turn);}
                        case "rotation" -> {var angles=rotation.getEulerAnglesYXZ(new Vector3d());angles.setComponent(request.axis(),Math.toRadians(new double[]{request.x(),request.y(),request.z()}[request.axis()]));rotation.rotationYXZ(angles.y,angles.x,angles.z);}
                        case "decorate" -> copy.setEffects(com.roblocraft.fx.EffectProperties.edit(copy.effects(),request.material(),switch(request.axis()){case 0->request.mode()==0?"Enabled":request.mode()==1?"Remove":"Color";case 1->request.mode()==0?"Size":request.mode()==1?"Heat":"SecondaryColor";default->request.mode()==0?"Opacity":"RiseVelocity";},request.amount(),request.color()));
                        case "paint" -> copy.setColor(request.color());
                        case "material" -> {mat=Material.valueOf(request.material());if(!MATERIALS.contains(mat))throw new IllegalArgumentException("Unsupported material");}
                        case "transparency" -> copy.setTransparency((float)request.amount());
                        case "reflectance" -> copy.setReflectance((float)request.amount());
                        case "anchor" -> copy.anchored=request.amount()!=0;
                        case "collision" -> copy.setCanCollide(request.amount()!=0);
                        case "clone" -> {copy.setUUID(UUID.randomUUID());copy.converted=false;beforeP.put(copy.getUUID(),null);}
                        case "delete" -> {afterP.put(copy.getUUID(),null);continue;}
                        case "weld" -> { }
                        default -> {if(F3xToolEdits.ACTIONS.contains(request.action()))F3xToolEdits.edit(copy,request);else throw new IllegalArgumentException("Unknown tool action");}
                    }
                    if(Set.of("move","position","resize","size","rotate","rotation").contains(request.action()))copy.stopMotion();
                    copy.setF3x();
                    copy.setPos(position.x,position.y,position.z);copy.configure(new Vector3f((float)size.x,(float)size.y,(float)size.z),new Quaternionf(rotation),mat,copy.color(),copy.blockState(),-1,copy.anchored);
                    if(request.action().equals("anchor")&&copy.anchored&&copy.converted&&copy.size().distance(new Vector3f(1))<1e-5&&GearRules.axisAligned(rotation)){
                        var cell=BlockPos.containing(copy.position());
                        if(copy.position().distanceTo(Vec3.atCenterOf(cell))<1e-5&&allowed(p,cell)&&level.getBlockState(cell).canBeReplaced()){
                            var block=GearRules.placementState(copy.blockState(),rotation);if(block!=null){beforeB.put(cell,level.getBlockState(cell));afterB.put(cell,block);afterP.put(copy.getUUID(),null);selectedBlocks.add(cell);continue;}
                        }
                    }
                    if(request.action().equals("clone"))afterP.put(target.getUUID(),beforeP.get(target.getUUID()));
                    afterP.put(copy.getUUID(),snapshot(copy));selectedParts.add(copy.getUUID());
                }
                if(request.action().equals("weld")||request.action().equals("delete")||joiningSurface||geometryEdit) {
                    var copies=new ArrayList<PhysicsPartEntity>();
                    for(var e:beforeP.entrySet())if(e.getValue()!=null)copies.add(detached(level,afterP.get(e.getKey())==null?e.getValue():afterP.get(e.getKey())));
                    var selected=copies.stream().filter(a->request.parts().contains(a.getUUID())).toList();
                    if(request.action().equals("weld")) {
                        if(focus==null||request.amount()!=0&&request.amount()!=1)throw new IllegalArgumentException("Select parts and a part focus for Weld");
                        if(request.amount()==0)F3xJoints.remove(copies,selected);
                        else {if(selected.size()<2)throw new IllegalArgumentException("Select at least two parts to weld");F3xJoints.weld(copies,selected,focus);}
                    } else if(request.action().equals("delete")) F3xJoints.remove(copies,selected);
                    else if(joiningSurface) {
                        int face=F3xToolEdits.face(request.amount(),true);
                        for(var chosen:selected)for(int side=0;side<6;side++)if(face==-1||face==side)
                            for(var touching:F3xJoints.touching(level,chosen,side))
                                F3xJoints.weld(copies,List.of(chosen,touching),chosen);
                    }
                    if(geometryEdit){var removed=copies.stream().filter(a->afterP.containsKey(a.getUUID())&&afterP.get(a.getUUID())==null).toList();if(!removed.isEmpty())F3xJoints.remove(copies,removed);}
                    if(geometryEdit)F3xJoints.rebase(copies);
                    for(var copy:copies)if(!afterP.containsKey(copy.getUUID())||afterP.get(copy.getUUID())!=null)afterP.put(copy.getUUID(),snapshot(copy));
                }
                if(request.action().equals("clone")) {
                    var ids=new HashMap<UUID,UUID>();
                    for(int i=0;i<targets.size();i++)ids.put(targets.get(i).getUUID(),selectedParts.get(i));
                    var clones=selectedParts.stream().map(id->detached(level,afterP.get(id))).toList();
                    F3xJoints.remapClones(clones,ids);
                    for(var copy:clones)afterP.put(copy.getUUID(),snapshot(copy));
                }
                int skipped=0;
                if(!request.blocks().isEmpty()){
                    var source=new LinkedHashMap<BlockPos,BlockState>();for(var pos:request.blocks())source.put(pos,beforeB.get(pos));
                    int delta=(int)Math.rint(request.amount());
                    if(Set.of("move","resize","rotate").contains(request.action())&&Math.abs(delta-request.amount())>1e-6)throw new IllegalArgumentException("Blocks require integer steps");
                    if(request.action().equals("move")||request.action().equals("rotate")||request.action().equals("clone")){
                        if(request.action().equals("rotate")&&(delta%90!=0||request.mode()==1))throw new IllegalArgumentException("Blocks require 90 degree Center or Last rotation");
                        if(request.action().equals("move")&&request.mode()!=0)throw new IllegalArgumentException("Blocks use Global axes");
                        AABB blockBounds=null;for(var pos:source.keySet())blockBounds=blockBounds==null?new AABB(pos):blockBounds.minmax(new AABB(pos));int height=(int)Math.round(blockBounds.getYsize());
                        if(!request.action().equals("clone"))for(var pos:source.keySet())afterB.put(pos,Blocks.AIR.defaultBlockState());
                        for(var e:source.entrySet()){
                            BlockPos dest=request.action().equals("rotate")?F3xBlocks.rotate(e.getKey(),pivot.x,pivot.y,pivot.z,request.axis(),delta/90):request.action().equals("clone")?e.getKey().above(height):e.getKey().offset(request.axis()==0?delta:0,request.axis()==1?delta:0,request.axis()==2?delta:0);
                            if(!allowed(p,dest)||!source.containsKey(dest)&&!level.getBlockState(dest).canBeReplaced()||level.getBlockEntity(dest)!=null)throw new IllegalArgumentException("Destination is protected or occupied");
                            beforeB.putIfAbsent(dest,level.getBlockState(dest));afterB.put(dest,request.action().equals("rotate")?F3xBlocks.rotateState(e.getValue(),request.axis(),delta/90):e.getValue());selectedBlocks.add(dest);
                        }
                    }else if(request.action().equals("resize")){
                        AABB blockBounds=null;for(var pos:source.keySet())blockBounds=blockBounds==null?new AABB(pos):blockBounds.minmax(new AABB(pos));BlockPos lo=BlockPos.containing(blockBounds.minX,blockBounds.minY,blockBounds.minZ),hi=BlockPos.containing(blockBounds.maxX-1e-6,blockBounds.maxY-1e-6,blockBounds.maxZ-1e-6);
                        int sign=request.color()<0?-1:1;int[] min={lo.getX(),lo.getY(),lo.getZ()},max={hi.getX(),hi.getY(),hi.getZ()};int boundary=sign>0?max[request.axis()]:min[request.axis()];
                        var counts=new LinkedHashMap<net.minecraft.world.level.block.Block,Integer>();source.forEach((pos,s)->{if(pos.get(request.axis()==0?Direction.Axis.X:request.axis()==1?Direction.Axis.Y:Direction.Axis.Z)==boundary)counts.merge(s.getBlock(),1,Integer::sum);});
                        var common=counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();BlockState fill=source.values().stream().filter(s->s.getBlock()==common).findFirst().orElseThrow();
                        if(sign>0)max[request.axis()]+=delta;else min[request.axis()]-=delta;if(request.mode()==1){if(sign>0)min[request.axis()]-=delta;else max[request.axis()]+=delta;}
                        long volume=1;for(int i=0;i<3;i++){if(max[i]<min[i])throw new IllegalArgumentException("Cannot shrink below one block");volume*=max[i]-min[i]+1L;}if(volume>32768)throw new IllegalArgumentException("Region limit");
                        for(var pos:source.keySet())afterB.put(pos,Blocks.AIR.defaultBlockState());
                        for(var mutable:BlockPos.betweenClosed(new BlockPos(min[0],min[1],min[2]),new BlockPos(max[0],max[1],max[2]))){var pos=mutable.immutable();if(!allowed(p,pos)||!source.containsKey(pos)&&!level.getBlockState(pos).canBeReplaced())throw new IllegalArgumentException("Resize destination occupied or protected");beforeB.putIfAbsent(pos,level.getBlockState(pos));afterB.put(pos,source.getOrDefault(pos,fill));selectedBlocks.add(pos);}
                    }else for(var e:source.entrySet()){
                        BlockState next=e.getValue();switch(request.action()){
                            case "delete" -> next=Blocks.AIR.defaultBlockState();
                            case "paint" -> {next=F3xBlocks.paint(next,request.color());if(next==e.getValue())skipped++;}
                            case "material" -> {var mat=Material.valueOf(request.material());if(!MATERIALS.contains(mat))throw new IllegalArgumentException("Unsupported material");next=F3xBlocks.material(mat,next,next.getMapColor(level,e.getKey()).col);}
                            case "anchor" -> {if(request.amount()==0){if(!GearRules.convertible(next,level,e.getKey()))throw new IllegalArgumentException("Block cannot become a part");var part=new PhysicsPartEntity(PhysicsParts.TYPE,level);part.setPos(Vec3.atCenterOf(e.getKey()));part.converted=true;part.setF3x();part.configure(new Vector3f(1),new Quaternionf(),PhysicsParts.material(next),0xffffff,next,-1,false);beforeP.put(part.getUUID(),null);afterP.put(part.getUUID(),snapshot(part));selectedParts.add(part.getUUID());next=Blocks.AIR.defaultBlockState();}}
                            case "collision" -> {if(request.amount()==0)throw new IllegalArgumentException("Collision false isn't supported on blocks");}
                            default -> throw new IllegalArgumentException("This field is only available for parts");
                        }afterB.put(e.getKey(),next);if(!next.isAir())selectedBlocks.add(e.getKey());
                    }
                }
                if(request.action().equals("new")){
                    if(!Double.isFinite(request.sizeY())||!Double.isFinite(request.sizeZ()))throw new IllegalArgumentException("Invalid part size");
                    String shape=request.material().equals("Plastic")?"Normal":request.material();
                    if(!F3xProperties.SHAPES.contains(shape))throw new IllegalArgumentException("Unknown part shape");
                    var part=new PhysicsPartEntity(PhysicsParts.TYPE,level);part.anchored=true;part.setF3x();part.addTag("roblocraft_f3x");var properties=new CompoundTag();properties.putString("Shape",shape);part.setBuilding(properties);part.setPos(request.x(),request.y(),request.z());part.configure(new Vector3f((float)request.amount(),(float)request.sizeY(),(float)request.sizeZ()),new Quaternionf(),Material.Plastic,0xa3a2a5,null,-1,true);beforeP.put(part.getUUID(),null);afterP.put(part.getUUID(),snapshot(part));selectedParts.add(part.getUUID());
                }
                if(beforeB.isEmpty()&&beforeP.isEmpty())throw new IllegalArgumentException("Select a part or block first");
                beforeB.forEach(afterB::putIfAbsent);
                beforeP.keySet().forEach(id->{if(!afterP.containsKey(id))afterP.put(id,beforeP.get(id));});
                var change=new Change(request.dimension(),beforeB,afterB,beforeP,afterP);apply(p,change,true);history.add(change);
                if(skipped>0)message="Skipped "+skipped+" blocks";
            }
            if(!silentFixture&&ServerPlayNetworking.canSend(p,F3xResult.TYPE))ServerPlayNetworking.send(p,new F3xResult(message,selectedParts,selectedBlocks,history.undoCount(),history.redoCount()));
            return true;
        } catch(IllegalArgumentException e){if(Boolean.getBoolean("roblocraft.autotest"))com.roblocraft.Roblocraft.LOGGER.info("[RoblocraftTest] f3x refusal action={} reason={}",request.action(),e.getMessage());if(!silentFixture&&ServerPlayNetworking.canSend(p,F3xResult.TYPE))ServerPlayNetworking.send(p,new F3xResult(e.getMessage(),request.parts(),request.blocks(),history.undoCount(),history.redoCount()));return false;}
    }
}
