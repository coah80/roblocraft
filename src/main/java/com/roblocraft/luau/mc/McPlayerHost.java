package com.roblocraft.luau.mc;

import com.roblocraft.gear.GearEffects;
import com.roblocraft.luau.env.Players;
import com.roblocraft.roblox.UsernameState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

final class McPlayerHost implements Players.PlayerHost {
    static final double STUD = McHost.STUD;

    ServerPlayer player;
    static final int WINDOW = 4;
    static final double TELEPORT_BLOCKS = 12;
    final double[][] history = new double[WINDOW][3];
    int filled;
    int head;
    double vx, vy, vz;
    boolean sampled;
    double walkSpeed = 16, jumpPower = 50;
    boolean hasTarget;
    double tx, ty, tz;
    boolean sit;
    boolean waiting,relative,platform,autoRotate=true;
    double hipHeight,mx,my,mz;
    int disabledStates,moveSequence,yawSequence;
    double yawTarget;
    float heldYaw;
    int heldYawUntil;
    boolean overworld=true,zeroHealth,waitingNoGravity,waitingInvisible,waitingInvulnerable;
    boolean controllerHeld;
    int settling;
    void sendControls(){var p=LuauServer.players.get(player.getUUID());var h=p==null?null:p.humanoid();int mask=disabledStates|(controllerHeld?1<<8:0);if(ServerPlayNetworking.canSend(player,LuauControlPayload.TYPE))ServerPlayNetworking.send(player,new LuauControlPayload(WorldGravity.get(player.level()),platform,autoRotate,hipHeight,mask,waiting||settling>0,com.roblocraft.luau.env.Seats.occupied(h),com.roblocraft.luau.env.Seats.vehicle(h),mx,my,mz,relative,LuauServer.lifecycleActive(),moveSequence,yawTarget,yawSequence));}
    @Override public void controllerHold(boolean hold){if(hold==controllerHeld)return;controllerHeld=hold;sendControls();}
    @Override public double verticalSpeed(){return vy;}
    @Override public void controls(com.roblocraft.luau.env.Humanoid h){platform=h.platformStand();autoRotate=h.autoRotate();hipHeight=h.hipHeight()-h.defaultHipHeight();disabledStates=h.disabledMask();sendControls();if(zeroHealth&&h.stateEnabled("Dead"))setHealth(0);}
    @Override public void move(double x,double y,double z,boolean camera){mx=x;my=y;mz=z;relative=camera;moveSequence++;sendControls();}
    @Override public void forceField(boolean protect,boolean visible){if(!LuauServer.lifecycleActive())return;((GearEffects)player).roblocraft$forceUntil(protect?Long.MAX_VALUE:0);((GearEffects)player).roblocraft$forceVisible(visible);}
    @Override public void setYaw(double r){float yaw=(float)Math.toDegrees(Math.PI-r);player.connection.teleport(player.getX(),player.getY(),player.getZ(),yaw,player.getXRot());player.connection.resetPosition();player.yBodyRot=yaw;player.yHeadRot=yaw;heldYaw=yaw;heldYawUntil=player.tickCount+YAW_HOLD_TICKS;yawTarget=Math.toRadians(yaw);yawSequence++;sendControls();}
    @Override public java.util.List<com.roblocraft.luau.env.Players.CorpsePart> corpse(){
        var parts=com.roblocraft.avatar.AvatarServer.corpse(player.getUUID());
        var out=new java.util.ArrayList<com.roblocraft.luau.env.Players.CorpsePart>(parts.size());
        for(var part:parts){
            if(part.isRemoved())continue;
            var at=part.position();var q=part.rotation();
            out.add(new com.roblocraft.luau.env.Players.CorpsePart(com.roblocraft.luau.env.Players.corpsePartName(part.avatarPart()),com.roblocraft.luau.env.types.RbxCFrame.fromQuaternion((float)(at.x/STUD),(float)(at.y/STUD),(float)(at.z/STUD),q.x,q.y,q.z,q.w)));
        }
        return out;
    }
    @Override public boolean inOverworld(){return player.level().dimension()==net.minecraft.world.level.Level.OVERWORLD;}
    @Override public String rigType(){var state=LuauServer.characterAvatar(player);return state==null?((UsernameState)player).robloxRig()==1?"R15":"R6":state.rig()==1?"R15":"R6";}
    @Override public void appearanceChanged(){com.roblocraft.roblox.UsernameServer.refreshCharacter(player);}
    @Override public void wearNextOutfit(){com.roblocraft.roblox.UsernameServer.wearNext(player);}
    @Override public long outfitId(){return ((UsernameState)player).robloxOutfit();}
    @Override public double defaultHipHeight(){var state=(UsernameState)player;return state.robloxRig()==1?com.roblocraft.client.avatar.R15Rig.DEFAULT.hipHeight*(state.robloxHeight()>0?state.robloxHeight()/com.roblocraft.client.avatar.R15Rig.DEFAULT.height:1):0;}
    @Override public String floorMaterial(){
        if(!player.onGround()&&(hipHeight<=0||Math.abs(vy)>1))return "Air";
        double[] feet=feetStuds();var hit=LuauServer.env==null?null:LuauServer.env.raycast(new com.roblocraft.luau.vm.LuaVector((float)feet[0],(float)feet[1]+.1f,(float)feet[2]),new com.roblocraft.luau.vm.LuaVector(0,(float)-Math.max(1,Math.max(0,hipHeight)+.5),0),LuauServer.players.get(player.getUUID()));
        return hit==null?"Air":hit.material();
    }
    @Override public void waiting(boolean value){if(value==waiting)return;if(value)forceField(false,false);if(value){waitingNoGravity=player.isNoGravity();waitingInvisible=player.isInvisible();waitingInvulnerable=player.isInvulnerable();}waiting=value;player.setNoGravity(value||waitingNoGravity);player.setInvisible(value||waitingInvisible);player.setInvulnerable(value||waitingInvulnerable);sendControls();}

    static final int SETTLE_TICKS = 200;
    static final int YAW_HOLD_TICKS = 10;
    static final double SETTLE_BLOCKS = 16;

    boolean partsSent(){
        if(!(player.level() instanceof net.minecraft.server.level.ServerLevel level))return true;
        var trackers=((com.roblocraft.mixin.ChunkMapEntityAccess)level.getChunkSource().chunkMap).roblocraft$entityMap();
        for(var part:level.getEntitiesOfClass(com.roblocraft.parts.PhysicsPartEntity.class,player.getBoundingBox().inflate(SETTLE_BLOCKS))){
            if(part.isRemoved()||!part.canCollide()||part.avatarOwner()!=null)continue;
            var tracker=trackers.get(part.getId());
            if(tracker==null||!((com.roblocraft.mixin.PartTrackedEntityAccess)tracker).roblocraft$seenBy().contains(player.connection))return false;
        }
        return true;
    }

    McPlayerHost(ServerPlayer player) {
        this.player = player;
    }

    void sample() {
        if(!inOverworld())overworld=false;
        if(waiting||settling>0){player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);player.resetFallDistance();}
        if(settling>0&&(--settling==0||partsSent())){settling=0;sendControls();}
        if (!sampled) {
            filled = 0;
            head = 0;
            vx = 0;
            vy = 0;
            vz = 0;
        }
        if (filled > 0) {
            double[] last = history[(head + WINDOW - 1) % WINDOW];
            double dx = player.getX() - last[0], dy = player.getY() - last[1], dz = player.getZ() - last[2];
            if (dx * dx + dy * dy + dz * dz > TELEPORT_BLOCKS * TELEPORT_BLOCKS) {
                filled = 0;
                head = 0;
            }
        }
        double[] slot = history[head];
        slot[0] = player.getX();
        slot[1] = player.getY();
        slot[2] = player.getZ();
        head = (head + 1) % WINDOW;
        if (filled < WINDOW) filled++;
        sampled = true;
        if (filled < 2) return;
        double[] newest = history[(head + WINDOW - 1) % WINDOW];
        double[] oldest = history[(head + WINDOW - filled) % WINDOW];
        double seconds = (filled - 1) / 20.0;
        vx = (newest[0] - oldest[0]) / seconds / STUD;
        vy = (newest[1] - oldest[1]) / seconds / STUD;
        vz = (newest[2] - oldest[2]) / seconds / STUD;
    }

    void send(boolean jump) {
        if (ServerPlayNetworking.canSend(player, LuauHumanoidPayload.TYPE))
            ServerPlayNetworking.send(player, new LuauHumanoidPayload(walkSpeed, jumpPower, hasTarget, tx, ty, tz, jump, sit));
    }

    private boolean moverSent;

    @Override
    public void pushCharacter(boolean set, double x, double y, double z) {
        if (!ServerPlayNetworking.canSend(player, LuauPushPayload.TYPE)) return;
        lastPush = System.nanoTime();
        sentPushes.add(new SentPush(++pushSeq, lastPush, set, x, y, z));
        ServerPlayNetworking.send(player, new LuauPushPayload(pushSeq, set, x, y, z));
    }

    void ackPush(int seq) {
        while (!sentPushes.isEmpty() && sentPushes.peek().seq <= seq) sentPushes.poll();
    }

    private record SentPush(int seq, long at, boolean set, double x, double y, double z) {}

    private static final long PUSH_EXACT_NANOS = 1_000_000_000L, PUSH_LOST_NANOS = 2_000_000_000L;
    private final java.util.ArrayDeque<SentPush> sentPushes = new java.util.ArrayDeque<>();
    private int pushSeq;
    private long lastPush;

    private double[] pushedVelocity() {
        long now = System.nanoTime();
        while (!sentPushes.isEmpty() && now - sentPushes.peek().at > PUSH_LOST_NANOS) sentPushes.poll();
        var state = com.roblocraft.avatar.AvatarServer.state(player.getUUID());
        double[] v = state == null ? new double[] {vx, vy, vz} : new double[] {state.vx(), state.vertical(), state.vz()};
        if (state != null && LuauServer.env != null && (state.state() == com.roblocraft.humanoid.HumanoidController.State.Freefall.ordinal() || state.state() == com.roblocraft.humanoid.HumanoidController.State.Jumping.ordinal())) {
            long age = player.serverLevel().getGameTime() - com.roblocraft.avatar.AvatarServer.lastPacket(player.getUUID());
            if (age > 0) v[1] -= com.roblocraft.luau.env.CharacterPush.gravity(LuauServer.env) * age / 20.0;
        }
        for (SentPush push : sentPushes) {
            if (push.set) { v[0] = push.x; v[1] = push.y; v[2] = push.z; }
            else { v[0] += push.x; v[1] += push.y; v[2] += push.z; }
        }
        return v;
    }

    @Override
    public void bodyMovers(com.roblocraft.luau.env.Player pl, com.roblocraft.luau.env.Movers.MoveState s) {
        if (!ServerPlayNetworking.canSend(player, LuauMoverPayload.TYPE)) return;
        if (s == null) {
            if (moverSent) {
                moverSent = false;
                ServerPlayNetworking.send(player, new LuauMoverPayload(false, 0, 0, 0, false, 0, 0, 0, 0, 0, false, 0, 0, 0, 1, 0, 0, 0, false, 0, 0, 0, 0));
            }
            return;
        }
        moverSent = true;
        ServerPlayNetworking.send(player, new LuauMoverPayload(s.velocity, s.vx, s.vy, s.vz, s.position, s.px, s.py, s.pz, s.pp, s.pd, s.gyro, s.gx, s.gy,
            s.gz, s.gw, s.fx, s.fy, s.fz, s.rocket, s.rx, s.ry, s.rz, s.rocketSpeed));
    }

    @Override
    public String name() {
        return player.getGameProfile().getName();
    }

    @Override
    public String displayName() {
        String roblox = ((UsernameState) player).robloxUsername();
        return roblox == null || roblox.isEmpty() ? name() : roblox;
    }

    @Override
    public long userId() {
        long id = ((UsernameState) player).robloxUserId();
        if (id > 0) return id;
        return -1 - (player.getUUID().getLeastSignificantBits() & 0x7fffffffL);
    }

    @Override
    public boolean alive() {
        return player.isAlive() && !player.isRemoved();
    }

    @Override
    public double[] feetStuds() {
        return new double[] {player.getX() / STUD, player.getY() / STUD, player.getZ() / STUD};
    }

    @Override
    public double yaw() {
        return Math.PI - Math.toRadians(com.roblocraft.RobloxServer.enabled(player)?bodyYaw():player.getYRot());
    }

    private float bodyYaw() {
        Float reported = com.roblocraft.avatar.AvatarServer.bodyYaw(player.getUUID());
        if (reported == null) return player.yBodyRot;
        return player.tickCount < heldYawUntil && Math.abs(net.minecraft.util.Mth.wrapDegrees(reported - heldYaw)) > 1 ? heldYaw : reported;
    }

    @Override
    public double[] velocityStuds() {
        if (lastPush != 0 && System.nanoTime() - lastPush < PUSH_EXACT_NANOS) return pushedVelocity();
        return new double[] {vx, vy, vz};
    }

    @Override
    public double health() {
        return zeroHealth?0:player.getHealth();
    }

    @Override
    public double maxHealth() {
        return player.getMaxHealth();
    }

    @Override
    public void setHealth(double value) {
        if (!alive()) return;
        if (value <= 0) {
            var p=LuauServer.players.get(player.getUUID());if(p!=null&&p.humanoid()!=null&&!p.humanoid().stateEnabled("Dead")){zeroHealth=true;player.setHealth(.0001f);return;}
            player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
            return;
        }
        player.setHealth((float) value);
        zeroHealth=false;
    }

    @Override
    public void setMaxHealth(double value) {
        var attribute = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (attribute == null) return;
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft", "luau_max_health");
        attribute.removeModifier(id);
        double delta = value - attribute.getValue();
        if (Math.abs(delta) > 1e-6) attribute.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(id, delta,
            net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        if (player.getHealth() > value) player.setHealth((float) value);
    }

    @Override
    public void takeDamage(double amount) {
        if (!alive() || GearEffects.protectedByForceField(player)) return;
        setHealth(health() - amount);
    }

    @Override
    public void kick(String message) {
        String text = message == null || message.isEmpty() ? "You were kicked from this experience" : "You were kicked from this experience: " + message;
        player.connection.disconnect(Component.literal(LuauServer.decode(text)));
    }

    @Override
    public void teleportStuds(double x, double y, double z) {
        if (!Double.isFinite(x + y + z)) return;
        player.teleportTo(x * STUD, y * STUD, z * STUD);
        sampled = false;
    }

    @Override
    public void respawn() {
        if (!player.isAlive()) {
            player.server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            return;
        }
        var pos = player.serverLevel().getSharedSpawnPos();
        player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        player.setHealth(player.getMaxHealth());
        LuauServer.characterRespawned(player);
    }

    @Override
    public void setWalkSpeed(double value) {
        walkSpeed = value;
        send(false);
    }

    @Override
    public void setJumpPower(double value) {
        jumpPower = value;
        send(false);
    }

    @Override
    public void moveTo(double x, double y, double z) {
        hasTarget = true;
        tx = x;
        ty = y;
        tz = z;
        send(false);
    }

    @Override
    public void moveFinished() {
        if (!hasTarget) return;
        hasTarget = false;
        send(false);
    }

    @Override
    public void characterSpawned() {
        zeroHealth=false;
        waiting(false);platform=false;autoRotate=true;hipHeight=0;disabledStates=0;mx=my=mz=0;
        settling=LuauServer.env!=null&&LuauServer.env.placeWorld?SETTLE_TICKS:0;
        WorldGravity.player(player,WorldGravity.get(player.level()));sendControls();
        walkSpeed = 16;
        jumpPower = 50;
        hasTarget = false;
        sit = false;
        send(false);
        appearanceChanged();
    }

    @Override
    public void jump() {
        send(true);
    }

    @Override
    public void sit(boolean value) {
        sit = value;
        send(false);
        sendControls();
    }
}
