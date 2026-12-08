package com.roblocraft.gear;

import com.roblocraft.*;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import com.roblocraft.client.avatar.*;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.commands.Commands;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.*;
import java.lang.Math;
import java.util.*;

public final class GearServer {
    public static final Map<GearKind,GearItem> ITEMS=new EnumMap<>(GearKind.class);
    public static final Map<String,SoundEvent> SOUNDS=new HashMap<>();
    public static final EntityType<GearProjectile> PROJECTILE=Registry.register(BuiltInRegistries.ENTITY_TYPE,id("gear_projectile"),
        net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder.<GearProjectile>create(MobCategory.MISC,GearProjectile::new).dimensions(EntityDimensions.fixed(.36f,.36f)).trackRangeBlocks(160).trackedUpdateRate(1).build());
    public static DataComponentType<UUID> INSTANCE;
    public static final class ToolState {
        public long ready=0;
        public long lastAttack=-100,lunge=-100;
        public double swordDamage=5;
        public final Set<Integer> swordTouches=new HashSet<>();
        public Matrix4f previousBlade;
        public long bladeTick=Long.MIN_VALUE;
        public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> bladeLevel;
    }
    public static final class State {
        public final long[] ready=new long[GearKind.values().length];
        public final Map<UUID,Long> instanceReady=new HashMap<>();
        public long lastAttack=-100,lunge=-100;
        public double swordDamage=5;
        public int swing;
        public int handSlot=-1,dragSlot=-1;
        public UUID dragInstance;
        public GearKind offhandKind;
        public UUID offhandInstance;
        public GearKind equipped;
        public GearKind equippedKind;
        public UUID equippedInstance;
        public PhysicsPartEntity drag;
        public GearDragger session;
        public boolean snapped;
        public long pruned=-1000;
        public final GearRules.RateLimiter buildRate=new GearRules.RateLimiter(), dragRate=new GearRules.RateLimiter();
        public final Map<UUID,ToolState> tools=new LinkedHashMap<>();
        double lastMotionY=Double.NaN,verticalMotion;
        public final AvatarAnimator animator;
        State(UUID uuid){animator=new AvatarAnimator(uuid.getLeastSignificantBits());}
    }
    private static final class Wall {
        final ServerPlayer owner;final ServerLevel level;final Vec3 origin;final Quaternionf rotation;final int color;final long start;final double startY;int built;
        Wall(ServerPlayer owner,ServerLevel level,Vec3 origin,Quaternionf rotation,int color,long start){this.owner=owner;this.level=level;this.origin=origin;this.rotation=rotation;this.color=color;this.start=start;this.startY=owner.getY();}
    }
    private static final Map<UUID,State> STATES=new HashMap<>();
    private static final List<Wall> WALLS=new ArrayList<>();
    public static State state(ServerPlayer p){return STATES.computeIfAbsent(p.getUUID(),State::new);}
    public static int handSlot(ServerPlayer p){int slot=state(p).handSlot;return slot<0?p.getInventory().selected:slot;}
    public static ItemStack handStack(ServerPlayer p){return GearHands.stack(p,handSlot(p));}
    public static UUID instanceId(ItemStack stack){return INSTANCE==null?null:stack.get(INSTANCE);}
    public static UUID ensureInstance(ItemStack stack){
        UUID id=stack.get(INSTANCE);
        if(id==null){id=UUID.randomUUID();stack.set(INSTANCE,id);}
        return id;
    }
    public static ItemStack freshStack(GearKind kind){
        ItemStack stack=new ItemStack(ITEMS.get(kind));
        stack.set(INSTANCE,UUID.randomUUID());
        return stack;
    }
    public static ToolState toolState(ServerPlayer p,UUID id){
        State s=state(p);
        ToolState t=s.tools.get(id);
        if(t==null){
            while(s.tools.size()>=64)s.tools.remove(s.tools.keySet().iterator().next());
            t=new ToolState();
            s.tools.put(id,t);
        }
        return t;
    }
    public static ToolState toolState(ServerPlayer p,ItemStack stack){return toolState(p,ensureInstance(stack));}
    private static void instances(ServerPlayer p,long now){
        State s=state(p);
        var inv=p.getInventory();
        Set<UUID> seen=new HashSet<>();
        boolean changed=false;
        for(ItemStack stack:inv.items){
            if(!(stack.getItem() instanceof GearItem))continue;
            UUID id=stack.get(INSTANCE);
            if(id==null||!seen.add(id)){id=UUID.randomUUID();stack.set(INSTANCE,id);changed=true;}
        }
        ItemStack off=p.getItemBySlot(EquipmentSlot.OFFHAND);
        if(off.getItem() instanceof GearItem){
            UUID id=off.get(INSTANCE);
            if(id==null||!seen.add(id)){id=UUID.randomUUID();off.set(INSTANCE,id);changed=true;}
        }
        if(changed)inv.setChanged();
        if(now-s.pruned<200)return;
        s.pruned=now;
        for(var it=s.tools.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            if(!seen.contains(entry.getKey())&&now-entry.getValue().ready>6000)it.remove();
        }
        while(s.tools.size()>64)s.tools.remove(s.tools.keySet().iterator().next());
    }
    public static ResourceLocation id(String name){return ResourceLocation.fromNamespaceAndPath("roblocraft",name);}
    public static void initialize(){
        INSTANCE=Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,id("gear_instance"),DataComponentType.<UUID>builder().persistent(Codec.STRING.xmap(UUID::fromString,UUID::toString)).networkSynchronized(StreamCodec.of((RegistryFriendlyByteBuf b,UUID u)->b.writeUUID(u),(RegistryFriendlyByteBuf b)->b.readUUID())).build());
        for(GearKind kind:GearKind.values())ITEMS.put(kind,Registry.register(BuiltInRegistries.ITEM,id(kind.id),new GearItem(kind)));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,id("gears"),FabricItemGroup.builder().title(Component.literal("Roblocraft")).icon(()->new ItemStack(com.roblocraft.stud.Studcraft.STUD_BLOCK_ITEM)).displayItems((p,out)->{ITEMS.values().forEach(out::accept);out.accept(com.roblocraft.f3x.F3xServer.ITEM);}).build());
        for(String name:List.of("swordslash","swordlunge","unsheath","rocket_whoosh_01","collide","rubber_band_sling_shot","short_spring_sound","paintball","bass","clickfast","rocket_shot","electronicpingshort"))
            SOUNDS.put(name,Registry.register(BuiltInRegistries.SOUND_EVENT,id("gear."+name),SoundEvent.createVariableRangeEvent(id("gear."+name))));
        for(String name:GearSounds.NAMES)SOUNDS.put(name,Registry.register(BuiltInRegistries.SOUND_EVENT,id("gear."+name),SoundEvent.createVariableRangeEvent(id("gear."+name))));
        PayloadTypeRegistry.playC2S().register(GearActivatePayload.TYPE,GearActivatePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(GearDragPayload.TYPE,GearDragPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(GearKeyPayload.TYPE,GearKeyPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(GearKeyPayload.TYPE,(p,c)->key(c.player(),p));
        PayloadTypeRegistry.playC2S().register(GearTurnPayload.TYPE,GearTurnPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(GearTurnPayload.TYPE,(p,c)->BlockTurn.turn(c.player(),p));
        PayloadTypeRegistry.playS2C().register(GearStatePayload.TYPE,GearStatePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ExplosionPayload.TYPE,ExplosionPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(GearImpulsePayload.TYPE,GearImpulsePayload.CODEC);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(RobloxExplosion::clear);
        ServerPlayNetworking.registerGlobalReceiver(GearActivatePayload.TYPE,(p,c)->activate(c.player(),p));
        ServerPlayNetworking.registerGlobalReceiver(GearDragPayload.TYPE,(p,c)->drag(c.player(),p));
        for(GearBehavior behavior:GearBehaviors.all())behavior.register();
        AttackBlockCallback.EVENT.register((p,l,h,pos,d)->holding(p)&&com.roblocraft.RobloxServer.enabled(p)?InteractionResult.FAIL:InteractionResult.PASS);
        AttackEntityCallback.EVENT.register((p,l,h,e,hit)->holding(p)&&(com.roblocraft.RobloxServer.enabled(p)||((GearItem)p.getMainHandItem().getItem()).sword())?InteractionResult.FAIL:InteractionResult.PASS);
        UseBlockCallback.EVENT.register((p,l,h,hit)->holding(p)&&(com.roblocraft.RobloxServer.enabled(p)||((GearItem)p.getMainHandItem().getItem()).rightClickActivates(p))?InteractionResult.FAIL:InteractionResult.PASS);
        UseEntityCallback.EVENT.register((p,l,h,e,hit)->holding(p)&&(com.roblocraft.RobloxServer.enabled(p)||((GearItem)p.getMainHandItem().getItem()).rightClickActivates(p))?InteractionResult.FAIL:InteractionResult.PASS);
        ServerPlayConnectionEvents.JOIN.register((h,s,server)->spawnProtection(h.player));
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old,p,alive)->{if(!alive){resetBehaviors(old);release(state(old));STATES.remove(p.getUUID());spawnProtection(p);}});
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{resetBehaviors(h.player);release(state(h.player));STATES.remove(h.player.getUUID());});
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity,source)->{
            if(entity instanceof ServerPlayer dead)resetBehaviors(dead);
            if(entity instanceof ServerPlayer p)for(int slot=0;slot<p.getInventory().getContainerSize();slot++)
                if(p.getInventory().getItem(slot).is(ITEMS.get(GearKind.MOVE)))p.getInventory().setItem(slot,ItemStack.EMPTY);
        });
        ServerTickEvents.END_WORLD_TICK.register(GearServer::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{for(var state:List.copyOf(STATES.values()))release(state);});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{STATES.clear();WALLS.clear();});
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(Commands.literal("roblocraft").then(Commands.literal("gears").executes(c->{give(c.getSource().getPlayerOrException(),true);return 1;}))));
    }
    private static void key(ServerPlayer p,GearKeyPayload payload){
        var stack=GearHands.stack(p,payload.slot());
        if(!p.isAlive()||p.isSpectator()||!(stack.getItem() instanceof GearItem item)||payload.key()<0||payload.key()>400||payload.slot()==net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND&&item.sword())return;
        var behavior=GearBehaviors.get(item.kind);if(behavior==null)return;
        var s=state(p);int previous=s.handSlot;s.handSlot=payload.slot();
        try{behavior.key(p,s,payload.key(),payload.down());}finally{s.handSlot=previous;}
    }
    public static boolean holding(Player p){return p!=null&&p.getMainHandItem().getItem() instanceof GearItem;}
    public static void give(ServerPlayer p,boolean again){
        for(GearKind kind:GearKind.values()){
            if(!kind.defaultGear())continue;
            ItemStack stack=freshStack(kind);
            if(!p.getInventory().add(stack)&&again)p.sendSystemMessage(Component.literal("Make room in your inventory for "+kind.id.replace('_',' ')+"."));
        }
    }
    public static int giveBtools(ServerPlayer p){
        int granted=0;
        for(GearKind kind:List.of(GearKind.MOVE,GearKind.CLONE,GearKind.HAMMER)){
            boolean has=false;
            for(ItemStack stack:p.getInventory().items)if(stack.is(ITEMS.get(kind))){has=true;break;}
            if(!has&&p.getInventory().add(freshStack(kind)))granted++;
        }
        return granted;
    }
    public static DamageSource source(ServerLevel level,String type,ServerPlayer owner){
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE,id(type))),owner);
    }
    public static void spawnProtection(ServerPlayer p){((GearEffects)p).roblocraft$forceUntil(p.serverLevel().getGameTime()+200);((GearEffects)p).roblocraft$tint(0xffffff);}
    public static void damage(LivingEntity target,double amount,ServerPlayer owner){damage(target,amount,owner,false);}
    public static boolean doomspireTeammate(ServerPlayer owner,Entity target){return owner!=null&&target instanceof Player&&owner.getTeam()!=null&&owner.getTeam()==target.getTeam();}
    public static void damage(LivingEntity target,double amount,ServerPlayer owner,boolean pierce){
        if(!GearRules.humanoid(target)||!pierce&&(GearEffects.protectedByForceField(target)||com.roblocraft.DoomspireRule.protectedFromGear(target)))return;
        if(target instanceof Player p&&(p.isCreative()||p.isSpectator()))return;
        target.invulnerableTime=0;
        target.hurt(source((ServerLevel)target.level(),"gear",owner),(float)GearMath.damage(amount,target.getMaxHealth(),target instanceof Player));
    }
    public static void sound(ServerLevel level,Vec3 pos,String name,float volume,float pitch){
        var event=SOUNDS.get(name);
        if(event==null){if(Boolean.getBoolean("roblocraft.autotest"))com.roblocraft.Roblocraft.LOGGER.info("[GearCapture] sound-missing={}",name);return;}
        level.playSound(null,pos.x,pos.y,pos.z,event,SoundSource.PLAYERS,volume,pitch);
        if(Boolean.getBoolean("roblocraft.autotest"))com.roblocraft.Roblocraft.LOGGER.info("[GearCapture] sound={}",name);
    }
    private static boolean finite(Vec3 v){return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);}
    public static void eaten(ServerPlayer p){eaten(p,p.getMainHandItem());}
    public static void eaten(ServerPlayer p,ItemStack stack){
        int slot=stack==p.getMainHandItem()?p.getInventory().selected:stack==p.getOffhandItem()?net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND:-1;
        var look=p.getLookAngle();
        activate(p,new GearActivatePayload(slot,p.getEyePosition().add(look),look,p.getEyePosition(),instanceId(stack)));
    }
    public static boolean activate(ServerPlayer p,GearActivatePayload payload){
        State s=state(p);int previous=s.handSlot;s.handSlot=payload.slot();
        try{return activateHand(p,payload);}finally{s.handSlot=previous;}
    }
    private static boolean activateHand(ServerPlayer p,GearActivatePayload payload){
        ItemStack stack=GearHands.stack(p,payload.slot());
        if(!p.isAlive()||p.isSpectator()||!(stack.getItem() instanceof GearItem item)||!finite(payload.aimPoint())||!finite(payload.aimDir())||payload.aimDir().lengthSqr()<.5||payload.aimDir().lengthSqr()>1.5)return false;
        GearKind kind=item.kind;
        if(payload.slot()==net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND&&item.sword())return false;
        UUID id=ensureInstance(stack);
        if(payload.instance()!=null&&!payload.instance().equals(id))return false;
        State s=state(p);
        ToolState t=toolState(p,id);
        long now=p.serverLevel().getGameTime();
        GearBehavior opt=GearBehaviors.get(kind);
        boolean instanced=opt!=null&&opt.perInstanceCooldown();
        UUID instance=instanced?GearInstanceIds.id(p):null;
        long savedKind=s.ready[kind.ordinal()];
        long slot=savedKind;
        if(!instanced){s.ready[kind.ordinal()]=now;if(opt!=null)opt.prepareActivate(p,s,now);slot=s.ready[kind.ordinal()];s.ready[kind.ordinal()]=savedKind;}
        else if(opt!=null)opt.prepareActivate(p,s,now);
        long gate=t.ready;
        if(instanced)gate=Math.max(gate,s.instanceReady.getOrDefault(instance,0L));
        else gate=Math.max(gate,slot);
        if(gate>now&&(opt==null||!opt.clicksWhileWaiting()))return false;
        if(kind.buildTool()&&!s.buildRate.accept(now,4))return false;
        Vec3 target=payload.aimPoint();if(target.distanceToSqr(p.getEyePosition())>1100*1100)return false;
        if(kind==GearKind.HAMMER&&target.distanceTo(p.getEyePosition())>RobloxServer.CURSOR_BLOCK_REACH)return false;
        if(kind==GearKind.MOVE&&!GearRules.moveInReach(p.getEyePosition(),target))return false;
        target=loadedAim(p,target);
        if(target==null)return false;
        Vec3 direction=target.subtract(p.getEyePosition());direction=direction.lengthSqr()<1e-8?payload.aimDir().normalize():direction.normalize();
        boolean doomspire=com.roblocraft.DoomspireRule.enabled(p.serverLevel());
        long until=now+kind.cooldown;
        t.ready=until;
        if(instanced)s.instanceReady.put(instance,until);else s.ready[kind.ordinal()]=until;
        int animation=0;
        switch(kind){
            case SWORD->{
                boolean lunge=GearMath.lunge(now,t.lastAttack);t.lastAttack=now;t.swordDamage=lunge?30:doomspire?5:10;
                s.animator.playToolAnim(lunge?"Lunge":"Slash");animation=lunge?2:1;
                sound(p.serverLevel(),p.position(),lunge?"swordlunge":"swordslash",lunge?.6f:.7f,1);
                if(lunge){t.lunge=now;t.ready=now+20;if(doomspire)DoomspireMotion.launch(p);else{p.setDeltaMovement(p.getDeltaMovement().multiply(1,0,1).add(0,10*.36/20,0));p.hurtMarked=true;}}
            }
            case ROCKET_LAUNCHER->{
                Vec3 muzzle=doomspire?p.position().add(0,4.5*.36,0):handle(p,kind),dir=target.subtract(muzzle).normalize();
                Vec3 launch=muzzle.add(dir.scale((doomspire?8:6)*.36));
                var obstruction=p.serverLevel().clip(new net.minecraft.world.level.ClipContext(muzzle,launch,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
                if(doomspire&&obstruction.getType()==HitResult.Type.BLOCK)launch=obstruction.getLocation().add(Vec3.atLowerCornerOf(obstruction.getDirection().getNormal()).scale(.18));
                spawn(p,kind,launch,dir.scale((doomspire?60:30)*.36),!doomspire&&p.getTeam()!=null&&p.getTeam().getColor().getColor()!=null?p.getTeam().getColor().getColor():0x0d69ac);
            }
            case SLINGSHOT->{
                Vec3 launch=(doomspire?p.position().add(0,3*.36,0):p.getEyePosition()).add(direction.scale(5*.36)),delta=target.subtract(launch);
                double theta=GearMath.launchAngle(delta.horizontalDistance()/.36,delta.y/.36,doomspire?com.roblocraft.luau.mc.WorldGravity.get(p.serverLevel()):GearMath.GRAVITY);
                Vec3 horizontal=new Vec3(delta.x,0,delta.z).normalize();
                spawn(p,kind,launch,horizontal.scale(Math.cos(theta)*85*.36).add(0,Math.sin(theta)*85*.36,0),0xa1a5a2);
                sound(p.serverLevel(),p.position(),"rubber_band_sling_shot",1,1);
            }
            case SUPERBALL->{spawn(p,kind,p.position().add(0,4.5*.36,0).add(direction.scale(5*.36)),direction.scale(200*.36),randomColor(p.serverLevel()));sound(p.serverLevel(),p.position(),"short_spring_sound",1,1);}
            case PAINTBALL_GUN->{spawn(p,kind,p.position().add(0,4.5*.36,0).add(direction.scale(8*.36)),direction.scale(100*.36),PAINT_COLORS[p.getRandom().nextInt(PAINT_COLORS.length)]);sound(p.serverLevel(),p.position(),"paintball",1,1);}
            case TIMEBOMB->{
                Vec3 pos=handle(p,kind).add(0,3*.36,0);
                if(doomspire){
                    if(!finite(payload.cameraDir())||payload.cameraDir().lengthSqr()<.5||payload.cameraDir().lengthSqr()>1.5||!finite(payload.cameraUp())||payload.cameraUp().lengthSqr()<.5||payload.cameraUp().lengthSqr()>1.5)return false;
                    Vec3 forward=payload.cameraDir().normalize(),up=payload.cameraUp().normalize();
                    pos=p.position().add(0,4.5*.36,0).add(up.scale(4*.36)).add(forward.scale(2*.36));
                }
                spawn(p,kind,pos,Vec3.ZERO,doomspire?0x111111:0xc4281c);
                if(doomspire)DoomspireMotion.expectBoost(p);
            }
            case TROWEL->{
                Vec3 origin=target;
                var aimHit=p.serverLevel().clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(),target,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
                Vec3 rayStart=target.add(aimHit.getType()==HitResult.Type.BLOCK?Vec3.atLowerCornerOf(aimHit.getDirection().getNormal()).scale(.001):new Vec3(0,.001,0));
                var hit=p.serverLevel().clip(new net.minecraft.world.level.ClipContext(rayStart,target.add(0,-4,0),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
                boolean clutch=doomspire&&aimHit.getType()==HitResult.Type.MISS&&!p.onGround()&&direction.y<-.5&&target.distanceToSqr(p.getEyePosition())>64*64;
                if(!doomspire&&!clutch&&hit.getType()==HitResult.Type.BLOCK)origin=new Vec3(target.x,hit.getLocation().y,target.z);
                float yaw=(float)(Math.abs(direction.x)>Math.abs(direction.z)?direction.x>0?-Math.PI/2:Math.PI/2:direction.z>0?Math.PI:0);
                if(clutch)origin=p.position().add(-Math.sin(yaw)*GearMath.STUD,-.432,-Math.cos(yaw)*GearMath.STUD);
                if(!GearRules.allowed(p,BlockPos.containing(origin)))return false;
                WALLS.add(new Wall(p,p.serverLevel(),origin,new Quaternionf().rotationY(yaw),randomColor(p.serverLevel()),now));sound(p.serverLevel(),origin,"bass",1,1);
            }
            case GRAB,CLONE,HAMMER,MOVE->{if(!build(p,kind,target,payload.origin())){t.ready=now;s.ready[kind.ordinal()]=now;return false;}}
            default->{var behavior=GearBehaviors.get(kind);long preset=instanced?s.instanceReady.getOrDefault(instance,0L):s.ready[kind.ordinal()];if(behavior==null||!behavior.activate(p,s,payload,target,direction)){long current=instanced?s.instanceReady.getOrDefault(instance,0L):s.ready[kind.ordinal()];if(current==preset){t.ready=now;if(instanced)s.instanceReady.put(instance,now);else s.ready[kind.ordinal()]=now;}else t.ready=current;s.swing=0;return false;}long current=instanced?s.instanceReady.getOrDefault(instance,0L):s.ready[kind.ordinal()];if(current!=preset)t.ready=current;animation=s.swing;s.swing=0;}
        }
        mirror(p,kind,id,animation);return true;
    }
    public static GearProjectile spawn(ServerPlayer owner,GearKind kind,Vec3 pos,Vec3 velocity,int color){
        if(!owner.serverLevel().hasChunkAt(BlockPos.containing(pos))||!owner.serverLevel().isPositionEntityTicking(BlockPos.containing(pos)))return null;
        GearProjectile projectile=new GearProjectile(PROJECTILE,owner.serverLevel());projectile.setPos(pos);projectile.configure(kind,owner,velocity,color);owner.serverLevel().addFreshEntity(projectile);
        if(projectile.doomspire()&&(kind==GearKind.SLINGSHOT||kind==GearKind.SUPERBALL)&&(kind==GearKind.SLINGSHOT||!owner.onGround())&&state(owner).verticalMotion<=.01&&pos.y<=owner.getY()+.2&&pos.y>=owner.getY()-.9&&pos.subtract(owner.position()).horizontalDistance()<radiusFor(kind)+owner.getBbWidth()/2){
            supportJump(owner,kind);
        }
        return projectile;
    }
    private static double radiusFor(GearKind kind){return kind==GearKind.SUPERBALL?.36:.18;}
    public static void supportJump(ServerPlayer player,GearKind kind){
        if(RobloxServer.enabled(player)&&player.connection!=null&&ServerPlayNetworking.canSend(player,GearImpulsePayload.TYPE))ServerPlayNetworking.send(player,new GearImpulsePayload(new Vec3(0,50*GearMath.STUD,0),true));
        else{var v=player.getDeltaMovement();player.setDeltaMovement(v.x,Math.max(v.y,com.roblocraft.DoomspireRule.enabled(player.serverLevel())?(kind==GearKind.SUPERBALL?DoomspireMotion.BALL_SUPPORT:DoomspireMotion.SUPPORT_SPEED):.9),v.z);player.hurtMarked=true;player.resetFallDistance();DoomspireMotion.launch(player);}
    }
    public static Matrix4f swordTransform(ServerPlayer p){
        State s=state(p);long now=p.serverLevel().getGameTime();
        ItemStack held=p.getMainHandItem();
        UUID hid=held.getItem() instanceof GearItem?instanceId(held):null;
        ToolState tool=hid==null?null:s.tools.get(hid);
        long lunge=tool==null?s.lunge:tool.lunge;
        return swordTransform(p,GearKind.SWORD,now>=lunge+5&&now<lunge+20);
    }
    public static Matrix4f swordTransform(ServerPlayer p,GearKind kind,boolean out){
        return swordTransform(p,kind.grip(out));
    }
    public static Matrix4f swordTransform(ServerPlayer p,Matrix4f grip){
        State s=state(p);
        var motion=p.onGround()?com.roblocraft.humanoid.HumanoidController.State.Running:p.getDeltaMovement().y>0?com.roblocraft.humanoid.HumanoidController.State.Jumping:com.roblocraft.humanoid.HumanoidController.State.Freefall;
        Matrix4f[] poses=R6Rig.pose(s.animator.update(motion,(float)(p.getDeltaMovement().horizontalDistance()*20/.36),true,.05f));
        return new Matrix4f().translation((float)p.getX(),(float)p.getY(),(float)p.getZ()).rotateY((float)Math.toRadians(180-(com.roblocraft.RobloxServer.enabled(p)?p.yBodyRot:p.yHeadRot))).scale(.36f).mul(R6Rig.grip(poses[2])).mul(new Matrix4f(grip).invert());
    }
    private static Vec3 handle(ServerPlayer p,GearKind kind){
        var pose=R6Rig.pose(AnimationLibrary.CLIPS.get(AnimationLibrary.resolve("toolnone")).sample(.2f));
        Vector3f v=new Matrix4f().rotateY((float)Math.toRadians(180-p.getYRot())).scale(.36f).mul(R6Rig.grip(pose[handSlot(p)==net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND?3:2])).mul(kind.grip(false,com.roblocraft.DoomspireRule.enabled(p.serverLevel())).invert()).getTranslation(new Vector3f());
        return p.position().add(v.x,v.y,v.z);
    }
    public static boolean bladeTouches(Matrix4f transform,AABB box){return bladeTouches(transform,box,1.5,1.4,4);}
    public static boolean bladeTouchesBody(Matrix4f transform,Entity entity,AABB box,double hx,double hy,double hz){
        if(bladeTouches(transform,box,hx,hy,hz))return true;
        if(!(entity instanceof ServerPlayer target)||!com.roblocraft.RobloxServer.enabled(target))return false;
        Vec3 center=box.getCenter();
        Float synced=com.roblocraft.avatar.AvatarServer.bodyYaw(target.getUUID());
        Matrix4f local=new Matrix4f().rotateY((float)-Math.toRadians(180-(synced==null?target.yBodyRot:synced))).translate((float)-center.x,(float)-box.minY,(float)-center.z).mul(transform);
        return bladeTouches(local,new AABB(-2*.36,0,-.5*.36,2*.36,box.getYsize(),.5*.36),hx,hy,hz);
    }
    public static boolean bladeTouches(Matrix4f transform,AABB box,double hx,double hy,double hz){
        Vector3f center=transform.transformPosition(new Vector3f());
        Vector3f[] axes={transform.transformDirection(new Vector3f(1,0,0)).normalize(),transform.transformDirection(new Vector3f(0,1,0)).normalize(),transform.transformDirection(new Vector3f(0,0,1)).normalize()};
        double[] half={hx*.36,hy*.36,hz*.36};Vec3 bc=box.getCenter();Vector3d delta=new Vector3d(bc.x-center.x,bc.y-center.y,bc.z-center.z);
        double[] bh={box.getXsize()/2,box.getYsize()/2,box.getZsize()/2};
        List<Vector3d> tests=new ArrayList<>();
        for(Vector3f axis:axes)tests.add(new Vector3d(axis));
        for(int i=0;i<3;i++){
            Vector3d axis=new Vector3d().setComponent(i,1);tests.add(axis);
            for(Vector3f a:axes)tests.add(new Vector3d(a).cross(axis));
        }
        for(Vector3d axis:tests){
            if(axis.lengthSquared()<1e-10)continue;axis.normalize();
            double r=0;for(int i=0;i<3;i++)r+=half[i]*Math.abs(axis.dot(new Vector3d(axes[i])));
            r+=bh[0]*Math.abs(axis.x)+bh[1]*Math.abs(axis.y)+bh[2]*Math.abs(axis.z);
            if(Math.abs(delta.dot(axis))>r)return false;
        }
        return true;
    }
    public static Matrix4f[] swordSweep(Matrix4f previous, Matrix4f current) {
        Matrix4f[] poses = new Matrix4f[5];
        poses[0] = previous;
        poses[4] = current;
        Vector3f from = previous.getTranslation(new Vector3f()), to = current.getTranslation(new Vector3f());
        Quaternionf fromRotation = previous.getUnnormalizedRotation(new Quaternionf()), toRotation = current.getUnnormalizedRotation(new Quaternionf());
        for (int i = 1; i < 4; i++) poses[i] = new Matrix4f().translationRotate(new Vector3f(from).lerp(to, i / 4f), new Quaternionf(fromRotation).slerp(toRotation, i / 4f)).scale(.36f);
        return poses;
    }
    private static boolean build(ServerPlayer p,GearKind kind,Vec3 target,Vec3 origin){
        var level=p.serverLevel();Vec3 eye=p.getEyePosition();double reach=kind==GearKind.HAMMER?RobloxServer.CURSOR_BLOCK_REACH:kind==GearKind.MOVE?GearRules.MOVE_REACH:60*.36;
        if(eye.distanceTo(target)>reach)return false;
        if(kind==GearKind.MOVE&&!GearRules.moveInReach(eye,target))return false;
        Vec3 start=origin!=null&&finite(origin)&&origin.distanceToSqr(eye)<=64*64?origin:eye;
        Vec3 dir=target.subtract(start).normalize(),end=start.add(dir.scale(Math.max(start.distanceTo(target),.01)+.25));
        end=loadedAim(p,end);if(end==null)return false;
        var block=level.clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        double distance=block.getType()==HitResult.Type.MISS?Double.POSITIVE_INFINITY:start.distanceTo(block.getLocation());
        Vec3 hitPoint=block.getLocation();
        PhysicsPartEntity selected=null;
        var ray=new org.joml.Vector3d(dir.x,dir.y,dir.z);var from=new org.joml.Vector3d(start.x,start.y,start.z);
        for(var part:level.getEntitiesOfClass(PhysicsPartEntity.class,new AABB(start,end).inflate(1))){
            if(part.body==null||part.isRemoved())continue;
            double t=GearGeometry.ray(from,ray,GearGeometry.Box.of(part));
            if(t>=0&&t<=start.distanceTo(end)&&t<=distance){distance=t;hitPoint=start.add(dir.scale(t));selected=part;}
        }
        if(selected==null&&block.getType()!=HitResult.Type.BLOCK||eye.distanceTo(hitPoint)>(kind==GearKind.HAMMER?reach:reach+1))return false;
        if(kind==GearKind.MOVE&&(!GearRules.moveInReach(eye,hitPoint)
                ||(selected==null?GearRules.moveJoined(level,block.getBlockPos()):GearRules.moveJoined(selected))))return false;
        if(selected!=null&&!GearRules.allowed(p,BlockPos.containing(selected.position())))return false;
        if(selected!=null&&selected.blockState()!=null){
            float hardness=selected.blockState().getDestroySpeed(level,BlockPos.containing(selected.position()));
            if(hardness<0||hardness>=50)return false;
        }
        if(selected!=null&&kind!=GearKind.HAMMER)for(var member:kind==GearKind.GRAB?GearDragger.model(selected):List.of(selected))if(alreadyDragged(member))return false;
        if((selected==null||kind==GearKind.CLONE&&selected.lifetime<0)&&kind!=GearKind.HAMMER&&!GearRules.looseRoom(level))return false;
        BlockPos converted=null;BlockState convertedState=null;
        if(selected==null){
            BlockPos pos=block.getBlockPos();var state=level.getBlockState(pos);float hardness=state.getDestroySpeed(level,pos);
            if(hardness<0||hardness>=50||!state.getFluidState().isEmpty()||!GearRules.allowed(p,pos))return false;
            if(kind!=GearKind.HAMMER&&!GearRules.convertible(state,level,pos))return false;
            if(kind==GearKind.GRAB&&!GearRules.mayBreak(p,pos,state,null))return false;
            if(kind==GearKind.HAMMER){
                var be=level.getBlockEntity(pos);
                if(!GearRules.mayBreak(p,pos,state,be))return false;
                if(be instanceof Container c)Containers.dropContents(level,pos,c);level.removeBlockEntity(pos);level.removeBlock(pos,false);RobloxExplosion.explode(level,Vec3.atCenterOf(pos),4,0,p,true);sound(level,target,"collide",1,1);return true;
            }
            if(kind==GearKind.CLONE){
                selected=PhysicsParts.spawnBox(level,Vec3.atCenterOf(pos),new Vector3f(1),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,PhysicsParts.material(state),state,-1,false);
                if(selected!=null)GearDragger.liftClear(selected);
            }else {selected=PhysicsParts.convertBlockToPart(level,pos,Vec3.ZERO);if(selected!=null){selected.lifetime=-1;selected.addTag("roblocraft_grab");converted=pos;convertedState=state;}}
        }else{
            if(kind==GearKind.HAMMER){Vec3 pos=selected.position();selected.discard();RobloxExplosion.explode(level,pos,4,0,p,true);sound(level,pos,"collide",1,1);return true;}
            if(kind==GearKind.CLONE){
                var original=selected;
                selected=original.blockState()==null?PhysicsParts.spawnBox(level,original.position(),original.size(),original.rotation(),Vec3.ZERO,Vec3.ZERO,original.material,original.color(),PhysicsParts.DEBRIS_LIFETIME_TICKS,false):PhysicsParts.spawnBox(level,original.position(),original.size(),original.rotation(),Vec3.ZERO,Vec3.ZERO,original.material,original.blockState(),PhysicsParts.DEBRIS_LIFETIME_TICKS,false);
                if(selected==null)return false;
                selected.anchored=original.anchored;selected.body.anchored=original.anchored;selected.converted=false;
                selected.setPaintTint(original.paintTint());
                for(String tag:original.getTags())if(!tag.equals("roblocraft_crater")&&!tag.equals("roblocraft_grab")&&!tag.equals("roblocraft_drag"))selected.addTag(tag);
                selected.lifetime=original.getTags().contains("roblocraft_wall")?480:original.getTags().contains("roblocraft_splat")?2400:original.lifetime;
                if(original.avatarPart()>=0)selected.setAvatarPart(original.avatarId(),original.avatarPart());
                var building=original.building();building.remove("Welds");selected.setBuilding(building);selected.setCanCollide(original.canCollide());selected.setTransparency(original.transparency());selected.setReflectance(original.reflectance());if(original.hasEffects())selected.setEffects(original.effects());
                GearDragger.liftClear(selected);
            }
        }
        if(selected==null)return false;
        State s=state(p);release(s);
        var group=kind==GearKind.GRAB?GearDragger.model(selected):List.of(selected);
        s.dragSlot=handSlot(p);s.dragInstance=instanceId(handStack(p));s.drag=selected;s.snapped=false;s.session=new GearDragger(p,kind,group,selected,kind==GearKind.CLONE?selected.position():hitPoint,converted,convertedState);
        if(kind==GearKind.CLONE)sound(level,target,"electronicpingshort",1,1);
        return true;
    }
    private static boolean alreadyDragged(PhysicsPartEntity part){for(var s:STATES.values())if(s.session!=null&&s.session.parts.contains(part))return true;return false;}
    public static Vec3 loadedAim(ServerPlayer p,Vec3 target){
        Vec3 eye=p.getEyePosition(),delta=target.subtract(eye);
        if(delta.length()>512)delta=delta.normalize().scale(512);
        Vec3 last=eye;boolean complete=true;
        for(double d=0;d<=delta.length();d+=.5){
            Vec3 point=eye.add(delta.normalize().scale(d));
            if(!p.serverLevel().hasChunkAt(BlockPos.containing(point))){complete=false;break;}
            last=point;
        }
        if(complete&&p.serverLevel().hasChunkAt(BlockPos.containing(eye.add(delta))))last=eye.add(delta);
        return last.distanceToSqr(eye)<1e-8?null:last;
    }
    public static void drag(ServerPlayer p,GearDragPayload payload){
        State s=state(p);if(s.session==null)return;
        if(s.drag.level()!=p.serverLevel()||s.drag.isRemoved()||payload.release()||!p.isAlive()||p.isSpectator()||!GearHands.matches(GearHands.stack(p,s.dragSlot),s.session.kind)||!Objects.equals(s.dragInstance,instanceId(GearHands.stack(p,s.dragSlot)))){release(s);return;}
        if(!s.dragRate.accept(p.serverLevel().getGameTime(),1)||!finite(payload.aimDir())||payload.aimDir().lengthSqr()<.5||payload.aimDir().lengthSqr()>1.5||payload.rotation()<0||payload.rotation()>2)return;
        Vec3 eye=p.getEyePosition(),origin=payload.origin()!=null&&finite(payload.origin())&&payload.origin().distanceToSqr(eye)<=64*64?payload.origin():eye;
        boolean was=s.session.started;s.session.drag(origin,payload.aimDir().normalize(),payload.rotation());s.snapped=s.session.snapped;
        if(!was&&s.session.started)mirror(p,s.session.kind,s.dragInstance,0);
    }
    private static void release(State s){
        var session=s.session;if(session==null)return;
        UUID instance=s.dragInstance;s.session=null;s.drag=null;s.dragSlot=-1;s.dragInstance=null;session.finish();
        if(session.player.isAlive()&&!session.player.hasDisconnected())mirror(session.player,session.kind,instance,0);
    }
    private static void mirror(ServerPlayer p,GearKind kind,UUID instance,int animation){
        State s=state(p);
        ToolState t=instance==null?null:s.tools.get(instance);
        long ready=t==null?s.ready[kind.ordinal()]:t.ready;
        var opt=GearBehaviors.get(kind);if(opt!=null&&opt.perInstanceCooldown())ready=Math.max(ready,s.instanceReady.getOrDefault(instance,0L));
        long lunge=t==null?s.lunge:Math.max(t.lunge,s.lunge);
        boolean dragging=s.session!=null&&Objects.equals(instance,s.dragInstance);
        var payload=new GearStatePayload(p.getId(),kind.ordinal(),ready,lunge,animation,dragging&&s.session.started,dragging&&s.drag!=null?s.drag.getId():-1,instance);
        ServerPlayNetworking.send(p,payload);for(var viewer:PlayerLookup.tracking(p))ServerPlayNetworking.send(viewer,payload);
    }
    private static void resetBehaviors(ServerPlayer p){var s=state(p);s.handSlot=-1;for(GearBehavior behavior:GearBehaviors.all())behavior.reset(p,s);}
    private static void tick(ServerLevel level){
        RobloxExplosion.tick(level);
        for(GearBehavior behavior:GearBehaviors.all())behavior.levelTick(level);
        for(var it=WALLS.iterator();it.hasNext();){
            var wall=it.next();if(wall.level!=level)continue;
            long tick=level.getGameTime();int wanted=(int)Math.min(12,Math.floor((tick-wall.start)*.05/.04)+1);
            for(int i=wall.built;i<wanted;i++){
                Vector3d local=GearMath.wall().get(i);Vector3f v=wall.rotation.transform(new Vector3f((float)local.x,(float)local.y,(float)local.z).mul(.36f));
                var center=wall.origin.add(v.x,v.y,v.z);
                if(wall.owner.serverLevel()!=level||!GearRules.allowed(wall.owner,BlockPos.containing(center)))continue;
                boolean doomspire=com.roblocraft.DoomspireRule.enabled(level);
                var part=PhysicsParts.spawnBox(level,center,new Vector3f(1.44f,.432f,.72f),wall.rotation,Vec3.ZERO,Vec3.ZERO,Material.Plastic,wall.color,doomspire?Math.max(1,300-(int)(level.getGameTime()-wall.start)):480,false);if(part!=null){part.addTag("roblocraft_wall");
                    var bounds=part.getBoundingBox();var player=wall.owner;var feet=player.getBoundingBox();
                    if(doomspire){
                        var jointBounds=bounds.inflate(.002);
                        for(var pos:BlockPos.betweenClosed(BlockPos.containing(jointBounds.minX,jointBounds.minY,jointBounds.minZ),BlockPos.containing(jointBounds.maxX,jointBounds.maxY,jointBounds.maxZ))){
                            if(level.getBlockState(pos).getCollisionShape(level,pos).toAabbs().stream().anyMatch(box->box.move(pos).intersects(jointBounds))){part.anchored=true;part.body.anchored=true;PhysicsParts.manager(level).add(part);break;}
                        }
                    }
                    if(doomspire&&i<3&&!player.onGround()&&player.isAlive()&&wall.startY>=bounds.maxY-.01&&player.getY()<bounds.maxY&&player.getY()>bounds.maxY-4&&feet.maxX>bounds.minX&&feet.minX<bounds.maxX&&feet.maxZ>bounds.minZ&&feet.minZ<bounds.maxZ){
                        player.teleportTo(player.getX(),bounds.maxY+.01,player.getZ());player.connection.resetPosition();player.resetFallDistance();
                    }
                    var building=part.building().copy();var surfaces=new net.minecraft.nbt.CompoundTag();surfaces.putString("0","Studs");surfaces.putString("1",doomspire?"Weld":"Inlets");building.put("Surfaces",surfaces);part.setBuilding(building);if(i>=3){var down=wall.rotation.transform(new Vector3f(0,-.432f,0));var below=center.add(down.x,down.y,down.z);PhysicsPartEntity lower=null;for(var other:PhysicsParts.manager(level).parts())if(other!=part&&other.getTags().contains("roblocraft_wall")&&other.position().distanceToSqr(below)<.01)lower=other;if(lower!=null){com.roblocraft.f3x.F3xJoints.weld(java.util.List.of(part,lower),java.util.List.of(lower),part);PhysicsParts.manager(level).refreshJoints();}}var support=center.add(0,-.432/2-.02,0);if(!level.getBlockState(BlockPos.containing(support)).getCollisionShape(level,BlockPos.containing(support)).isEmpty()||PhysicsParts.manager(level).parts().stream().anyMatch(other->other!=part&&other.getBoundingBox().inflate(.025).contains(support)))part.body.sleep();}
            }
            wall.built=wanted;
            if(wanted==12)it.remove();
        }
        for(ServerPlayer p:level.players()){
            long now=level.getGameTime();
            instances(p,now);
            State s=state(p);
            s.verticalMotion=Double.isNaN(s.lastMotionY)?0:p.getY()-s.lastMotionY;s.lastMotionY=p.getY();
            ItemStack held=p.getMainHandItem();
            GearKind kind=held.getItem() instanceof GearItem gear?gear.kind:null;
            UUID heldId=kind==null?null:held.get(INSTANCE);
            ItemStack off=com.roblocraft.RobloxServer.enabled(p)?ItemStack.EMPTY:p.getOffhandItem();
            GearKind offKind=off.getItem() instanceof GearItem gear&&!gear.sword()?gear.kind:null;
            UUID offId=offKind==null?null:instanceId(off);
            GearKind oldKind=s.equipped;
            boolean mainChanged=kind!=s.equipped||!Objects.equals(heldId,s.equippedInstance);
            if(s.session!=null&&(!GearHands.matches(GearHands.stack(p,s.dragSlot),s.session.kind)||!Objects.equals(s.dragInstance,instanceId(GearHands.stack(p,s.dragSlot)))))release(s);
            if(kind!=s.equipped||!java.util.Objects.equals(heldId,s.equippedInstance)){
                var left=s.equipped==null?null:GearBehaviors.get(s.equipped);if(left!=null&&(com.roblocraft.RobloxServer.enabled(p)||offKind!=left.kind))left.unequipped(p,s);
                ToolState old=s.equippedInstance==null?null:s.tools.get(s.equippedInstance);
                if(old!=null){old.swordTouches.clear();old.previousBlade=null;}
                s.equipped=kind;s.equippedKind=kind;s.equippedInstance=heldId;
                var entered=kind==null?null:GearBehaviors.get(kind);if(entered!=null)entered.equipped(p,s);
                if(kind==GearKind.SWORD)sound(level,p.position(),"unsheath",1,1);
                if(kind!=null)mirror(p,kind,heldId,0);
            }
            if(offKind!=s.offhandKind||!Objects.equals(offId,s.offhandInstance)){
                var left=s.offhandKind==null?null:GearBehaviors.get(s.offhandKind);
                if(left!=null&&!GearHands.held(p,left.kind)&&!(mainChanged&&oldKind==left.kind))left.unequipped(p,s);
                s.offhandKind=offKind;s.offhandInstance=offId;
                s.handSlot=net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND;
                try{
                    var entered=offKind==null?null:GearBehaviors.get(offKind);if(entered!=null)entered.equipped(p,s);
                    if(offKind!=null)mirror(p,offKind,offId,0);
                }finally{s.handSlot=-1;}
            }
            for(GearBehavior behavior:GearBehaviors.all()){
                s.handSlot=GearHands.slot(p,behavior.kind);
                try{behavior.tick(p,s,s.handSlot>=0);}finally{s.handSlot=-1;}
            }
            if(!p.isAlive()){release(s);s.tools.clear();s.equipped=null;s.equippedKind=null;s.equippedInstance=null;s.offhandKind=null;s.offhandInstance=null;s.swordDamage=5;s.lastAttack=-100;s.lunge=-100;continue;}
            if(s.drag!=null&&s.drag.level()!=level)release(s);
            ToolState active=heldId==null?null:(kind==GearKind.SWORD?toolState(p,heldId):s.tools.get(heldId));
            if(kind==GearKind.SWORD&&active!=null){
                if(now<active.lunge+10&&!com.roblocraft.RobloxServer.enabled(p)&&!com.roblocraft.DoomspireRule.enabled(level)){var velocity=p.getDeltaMovement();p.setDeltaMovement(velocity.x*.5,10*.36/20,velocity.z*.5);p.hurtMarked=true;}
                if(now>=active.lunge+20&&active.swordDamage==30)active.swordDamage=com.roblocraft.DoomspireRule.enabled(level)?5:10;
            }
            if(s.drag!=null&&s.drag.isRemoved())release(s);
            if(kind==GearKind.SWORD&&!p.isSpectator()&&active!=null){
                Matrix4f blade=swordTransform(p);Set<Integer> touches=new HashSet<>();
                boolean continuous=active.previousBlade!=null&&active.bladeLevel==level.dimension()&&active.bladeTick+1==now;
                Matrix4f[] sweep=swordSweep(continuous?active.previousBlade:blade,blade);
                Vector3f from=sweep[0].getTranslation(new Vector3f()),to=blade.getTranslation(new Vector3f());
                AABB search=new AABB(from.x,from.y,from.z,to.x,to.y,to.z).inflate(5);
                for(Entity entity:level.getEntities(p,search,GearRules::collision)){
                    if(entity==p||!entity.isAlive()||com.roblocraft.DoomspireRule.enabled(level)&&doomspireTeammate(p,entity))continue;
                    boolean touched=false;
                    for(int i=0;i<5&&!touched;i++) {
                        AABB box=entity.getBoundingBox();
                        touched=com.roblocraft.DoomspireRule.enabled(level)?bladeTouchesBody(sweep[i],entity,box,.5,.4,2):bladeTouchesBody(sweep[i],entity,box,1.5,1.4,4);
                        if(!touched&&continuous) touched=bladeTouchesBody(sweep[i],entity,box.move((entity.xo-entity.getX())*(1-i/4.0),(entity.yo-entity.getY())*(1-i/4.0),(entity.zo-entity.getZ())*(1-i/4.0)),com.roblocraft.DoomspireRule.enabled(level)?.5:1.5,com.roblocraft.DoomspireRule.enabled(level)?.4:1.4,com.roblocraft.DoomspireRule.enabled(level)?2:4);
                    }
                    if(!touched)continue;
                    touches.add(entity.getId());if(!active.swordTouches.contains(entity.getId())){if(GearRules.humanoid(entity))damage((LivingEntity)entity,active.swordDamage,p);else GearRules.push(entity,p.getLookAngle().scale(active.swordDamage*.1),entity.position());}
                }
                for(PhysicsPartEntity part:level.getEntitiesOfClass(PhysicsPartEntity.class,search)){
                    var hum=com.roblocraft.luau.mc.NpcDamage.humanoid(part);if(hum==null)continue;
                    boolean touched=false;
                    for(int i=0;i<5&&!touched;i++)touched=com.roblocraft.DoomspireRule.enabled(level)?bladeTouches(sweep[i],part.getBoundingBox(),.5,.4,2):bladeTouches(sweep[i],part.getBoundingBox());
                    if(!touched)continue;
                    int key;com.roblocraft.luau.env.BasePart rp=hum.rootPart();
                    if(rp!=null&&rp.hostHandle instanceof PhysicsPartEntity re)key=re.getId();else key=Integer.MIN_VALUE+System.identityHashCode(hum);
                    touches.add(key);if(!active.swordTouches.contains(key))com.roblocraft.luau.mc.NpcDamage.damage(part,active.swordDamage,p);
                }
                active.swordTouches.clear();active.swordTouches.addAll(touches);
                active.previousBlade=blade;active.bladeTick=now;active.bladeLevel=level.dimension();
            }
        }
    }
    public static final int[] PAINT_COLORS={0xb4d2e4,0xa4bd47,0xc4281c,0xf5cd30,0x0d69ac,0xe29b40,0x6b327c};
    public static final int[] BRICK_COLORS={
        0x27462d,0x506d54,0x008f9c,0x1b2a35,0x2154b9,0x0010b0,0x002060,0x2c651d,0x287f47,0x12eed4,
        0x5b5d69,0x527cae,0x335882,0x102adc,0x3d1585,0x3a7d15,0x348e40,0x5b9a4c,0x00ffff,0x74869d,
        0x6e99ca,0x0d69ac,0x0000ff,0x592259,0x1f801d,0x4b974b,0x7f8e64,0x00ff00,0x9ff3e9,0x9fa1ac,
        0x0989cf,0x8c5b9f,0x6225d1,0x7b007b,0x789082,0x7c9c6b,0x8aab85,0xb9c4b1,0xafddff,0x9fadc0,
        0x04afec,0xb480ff,0xa75e9b,0x7b2f7b,0x6b327c,0xc1be42,0xa4bd47,0x94be81,0xa8bd99,0xdfdfde,
        0xcacbd1,0x80bbdb,0xb1a7ff,0xff66cc,0xff00bf,0xaa00aa,0x970000,0xffaf00,0xffff00,0xa1c48c,
        0xb1e5a6,0xccffcc,0xe5e4df,0xb4d2e4,0x98c2db,0xff98dc,0xff5959,0xff0000,0xc4281c,0x750000,
        0xefb838,0xf5cd30,0xf8d96d,0xfdea8d,0xffffcc,0xe7e7ec,0xc7d4e4,0xe0b2d0,0xd490bd,0xbe6862,
        0xa34b4b,0x562424,0xffaf00,0xd5733d,0xda8541,0xf1e7c7,0xfef3bb,0xf8f8f8,0xf2f3f3,0xe8bac8,
        0xffc9c9,0xff9494,0x965555,0x8f4c2a,0xaa5500,0xe29b40,0xd3be96,0xe2dcbc,0xedeaea,0xe9dada,
        0xffcc99,0xeab892,0xda867a,0x883e3e,0x694028,0xbc9b5d,0xc7ac78,0xcabfa3,0xbbb3b2,0xcdcdcd,
        0xd7c59a,0xcc8e69,0x7c5c46,0x6c584b,0xa0844f,0x957977,0x958988,0xaba89e,0xaf9483,0x966766,
        0xa05f35,0x564236,0x7e683f,0x635f62,0xa3a2a5,0x69665c,0x5a4c42,0x6a3909,0x111111
    };
    public static int randomColor(ServerLevel level){return BRICK_COLORS[level.random.nextInt(BRICK_COLORS.length)];}
    public static Block concrete(int rgb){
        int[] palette={0xcfd5d6,0xe06101,0xa9309f,0x2489c7,0xf1af15,0x5ea918,0xd6658f,0x373a3e,0x7d7d73,0x157788,0x64209c,0x2d2f8f,0x603c20,0x495b24,0x8e2121,0x080a0f};
        DyeColor nearest=DyeColor.WHITE;double best=Double.POSITIVE_INFINITY;
        for(DyeColor c:DyeColor.values()){
            int color=palette[c.getId()];double d=0;for(int shift:new int[]{0,8,16})d+=Math.pow((rgb>>shift&255)-(color>>shift&255),2);
            if(d<best){best=d;nearest=c;}
        }
        return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(nearest.getName()+"_concrete"));
    }
}
