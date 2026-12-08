package com.roblocraft.client;

import com.roblocraft.RobloxServer;
import com.roblocraft.humanoid.Humanoid;
import com.roblocraft.humanoid.RobloxConstants;
import com.roblocraft.luau.mc.LeaderstatsPayload;
import com.roblocraft.luau.mc.LuauHumanoidPayload;
import com.roblocraft.luau.mc.TeamsPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.joml.Vector3d;

public final class LuauClient {
    private LuauClient() {}

    static LuauHumanoidPayload humanoid;
    static boolean jumpPending;
    static volatile List<String> columns = List.of();
    static volatile Map<UUID, LeaderstatsPayload.Row> rows = Map.of();
    static volatile List<TeamsPayload.Team> teams = List.of();
    static volatile Map<UUID, TeamsPayload.Member> teamMembers = Map.of();
    static volatile List<TeamsPayload.Team> headersCache = List.of();
    static com.roblocraft.luau.mc.LuauControlPayload control;
    static com.roblocraft.luau.mc.LuauMoverPayload mover;
    static double gyroYaw = Double.NaN;
    static boolean scriptedOverridden;
    static net.minecraft.client.multiplayer.ClientLevel gravityLevel;
    static net.minecraft.client.player.LocalPlayer gravityPlayer;
    static net.minecraft.world.phys.Vec3 waitingPosition;
    public static boolean autoRespawn(){return control!=null&&control.autoRespawn();}
    public static boolean waiting(){return control!=null&&control.waiting();}
    public static boolean platformStanding(){return control!=null&&control.platform();}
    public static boolean seated(){return control!=null&&control.seated();}

    private static final java.util.concurrent.ConcurrentLinkedQueue<com.roblocraft.luau.mc.LuauPushPayload> pushes=new java.util.concurrent.ConcurrentLinkedQueue<>();

    public static void push(boolean set,double x,double y,double z){pushes.add(new com.roblocraft.luau.mc.LuauPushPayload(0,set,x,y,z));}

    private static void ackPush(int seq){
        if(seq>0&&ClientPlayNetworking.canSend(com.roblocraft.luau.mc.LuauPushAckPayload.TYPE))ClientPlayNetworking.send(new com.roblocraft.luau.mc.LuauPushAckPayload(seq));
    }

    private static void pushBody(Humanoid h){
        int ack=0;
        for(com.roblocraft.luau.mc.LuauPushPayload q;(q=pushes.poll())!=null;){
            ack=Math.max(ack,q.seq());
            if(h.state().kinematicHold()||control!=null&&(control.seated()||control.waiting()))continue;
            var v=h.body.velocity(new Vector3d());
            if(q.set())v.set(q.x(),q.y(),q.z());else v.add(q.x(),q.y(),q.z());
            h.body.setVelocity(v,h.body.angularVelocity(new Vector3d()));
            if(h.stateType()==com.roblocraft.humanoid.StateType.RUNNING_NO_PHYS||h.stateType()==com.roblocraft.humanoid.StateType.STRAFING_NO_PHYS)h.setActivatePhysics(true,new Vector3d());
        }
        ackPush(ack);
    }

    private static void pushPlayer(net.minecraft.client.player.LocalPlayer player){
        int ack=0;
        for(com.roblocraft.luau.mc.LuauPushPayload q;(q=pushes.poll())!=null;){
            ack=Math.max(ack,q.seq());
            var d=player.getDeltaMovement();
            player.setDeltaMovement(q.set()?new net.minecraft.world.phys.Vec3(q.x()*.018,q.y()*.018,q.z()*.018):d.add(q.x()*.018,q.y()*.018,q.z()*.018));
        }
        ackPush(ack);
    }

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.luau.mc.LuauPushPayload.TYPE,(p,c)->pushes.add(p));
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.luau.mc.LuauMoverPayload.TYPE,(p,c)->mover=p);
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.luau.mc.LuauConstraintPayload.TYPE,(p,c)->c.client().execute(()->LuauConstraintRender.receive(p)));
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.luau.mc.LuauControlPayload.TYPE,(p,c)->{
            if(control==null||control.mx()!=p.mx()||control.my()!=p.my()||control.mz()!=p.mz()||control.relative()!=p.relative()||control.moveSequence()!=p.moveSequence())scriptedOverridden=false;
            if(p.yawSequence()!=0&&(control==null||control.yawSequence()!=p.yawSequence()))RobloxPlayerState.INSTANCE.teleportYaw(p.yaw());
            control=p;
            if(c.client().level!=null)com.roblocraft.luau.mc.WorldGravity.set(c.client().level,p.gravity());
            if(c.client().player!=null)com.roblocraft.luau.mc.WorldGravity.player(c.client().player,p.gravity());
            if(c.client().level!=null)com.roblocraft.client.netown.ClientPartSim.get().setGravity(p.gravity());
            com.roblocraft.client.mob.MobBreakup.setGravity(p.gravity());
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if(mc.player!=null&&!RobloxPlayerState.INSTANCE.controls(mc.player))pushPlayer(mc.player);
            var p=control;if(p==null||mc.player==null)return;
            if(mc.level!=gravityLevel||mc.player!=gravityPlayer){gravityLevel=mc.level;gravityPlayer=mc.player;waitingPosition=null;com.roblocraft.luau.mc.WorldGravity.set(mc.level,p.gravity());com.roblocraft.luau.mc.WorldGravity.player(mc.player,p.gravity());com.roblocraft.client.netown.ClientPartSim.get().setGravity(p.gravity());com.roblocraft.client.mob.MobBreakup.setGravity(p.gravity());}
            if(p.waiting()){var at=mc.player.position();if(waitingPosition==null||at.distanceToSqr(waitingPosition)>1)waitingPosition=at;mc.player.setPos(waitingPosition);}else waitingPosition=null;
            if(p.seated()){
                boolean enabled = com.roblocraft.luau.client.ClientHost.controlsEnabled();
                boolean jump=enabled&&mc.options.keyJump.isDown()&&com.roblocraft.luau.client.ClientHost.seatJumpAllowed();
                if(p.vehicle()||jump)ClientPlayNetworking.send(new com.roblocraft.luau.mc.SeatInputPayload(enabled?(mc.options.keyUp.isDown()?1:0)-(mc.options.keyDown.isDown()?1:0):0,enabled?(mc.options.keyRight.isDown()?1:0)-(mc.options.keyLeft.isDown()?1:0):0,jump?1:0));
            }
            if(p.waiting()||p.seated())mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            var mv=mover;
            if(mv!=null&&mc.player!=null&&mc.player.isAlive()&&RobloxServer.clientServerFeatures&&!RobloxPlayerState.INSTANCE.controls(mc.player)){
                if(mv.velocity())mc.player.setDeltaMovement(mv.vx()*.018,mv.vy()*.018,mv.vz()*.018);
                if(mv.fx()!=0||mv.fy()!=0||mv.fz()!=0){var d=mc.player.getDeltaMovement();mc.player.setDeltaMovement(d.add(mv.fx()*.018*.05/14,mv.fy()*.018*.05/14,mv.fz()*.018*.05/14));}
                if(mv.position()){var pos=mc.player.position();double tx=mv.px()*.36,ty=mv.py()*.36,tz=mv.pz()*.36;mc.player.setPos(pos.x+(tx-pos.x)*Math.min(1,.2),pos.y+(ty-pos.y)*Math.min(1,.2),pos.z+(tz-pos.z)*Math.min(1,.2));}
                if(mv.rocket()){var pos=mc.player.position();double dx=mv.rx()*.36-pos.x,dy=mv.ry()*.36-pos.y,dz=mv.rz()*.36-pos.z;double len=Math.sqrt(dx*dx+dy*dy+dz*dz);if(len>.1){double sp=mv.rocketSpeed()*.36/20;mc.player.setDeltaMovement(dx/len*sp,dy/len*sp,dz/len*sp);}}
            }
        });
        LuauFxClient.initialize();
        ClientPlayNetworking.registerGlobalReceiver(LuauHumanoidPayload.TYPE, (p, c) -> {
            humanoid = p;
            if (p.jump()) jumpPending = true;
        });
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.luau.mc.LuauConsolePayload.TYPE, (p, c) -> c.client().execute(() -> com.roblocraft.client.ui.DeveloperConsole.receive(p)));
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.luau.mc.PlaceImportPayload.TYPE, (p, c) -> com.roblocraft.client.place.PlaceProgress.receive(p));
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.luau.mc.TerrainPayload.TYPE, (p, c) -> com.roblocraft.client.terrain.TerrainClient.receive(p.data()));
        ClientPlayNetworking.registerGlobalReceiver(LeaderstatsPayload.TYPE, (p, c) -> {
            columns = List.copyOf(p.columns());
            Map<UUID, LeaderstatsPayload.Row> nextRows = new HashMap<>();
            for (var r : p.rows()) nextRows.put(r.player(), r);
            rows = Map.copyOf(nextRows);
        });
        ClientPlayNetworking.registerGlobalReceiver(TeamsPayload.TYPE, (p, c) -> {
            teams = List.copyOf(p.teams());
            Map<UUID, TeamsPayload.Member> next = new HashMap<>();
            for (var m : p.members()) next.put(m.player(), m);
            teamMembers = Map.copyOf(next);
            Map<String, TeamsPayload.Team> byColor = new java.util.LinkedHashMap<>();
            for (var t : teams) byColor.put(t.colorName(), t);
            java.util.ArrayList<TeamsPayload.Team> hs = new java.util.ArrayList<>(byColor.values());
            hs.sort(java.util.Comparator.comparingInt(TeamsPayload.Team::id));
            headersCache = List.copyOf(hs);
        });
        com.roblocraft.luau.client.ClientHost.initialize();
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> {
            com.roblocraft.client.ui.DeveloperConsole.disconnected();
            humanoid = null;
            control=null;scriptedOverridden=false;gravityLevel=null;gravityPlayer=null;waitingPosition=null;
            mover=null;gyroYaw=Double.NaN;LuauConstraintRender.clear();pushes.clear();
            jumpPending = false;
            columns = List.of();
            rows = Map.of();
            teams = List.of();
            com.roblocraft.client.place.PlaceProgress.clear();
            teamMembers = Map.of();
            headersCache = List.of();
        });
    }

    public static double walkFactor() {
        if(control!=null&&(control.platform()||control.waiting()||control.seated()||(control.disabledStates()&(1<<8))!=0))return 0;
        return humanoid == null ? 1 : Math.max(0, humanoid.walkSpeed()) / RobloxConstants.WALK_SPEED;
    }

    public static double jumpFactor() {
        if(control!=null&&(control.platform()||control.waiting()||control.seated()||(control.disabledStates()&(1<<3))!=0))return 0;
        return humanoid == null ? 1 : Math.max(0, humanoid.jumpPower()) / 50.0;
    }

    public static boolean consumeJump() {
        boolean pending = jumpPending;
        jumpPending = false;
        return pending;
    }

    public static net.minecraft.world.phys.Vec3 moveTarget() {
        var state = humanoid;
        return state == null || !state.hasTarget() ? null : new net.minecraft.world.phys.Vec3(state.tx() * .36, state.ty() * .36, state.tz() * .36);
    }

    public static boolean scriptStats() {
        return !columns.isEmpty();
    }

    public static boolean robloxTeams() {
        return !teams.isEmpty();
    }

    public static List<TeamsPayload.Team> headers() {
        return headersCache;
    }

    public static String headerKey(UUID id) {
        var m = teamMembers.get(id);
        if (m == null || m.neutral()) return "\u0000";
        for (var t : headers()) if (t.colorName().equals(m.colorName())) return t.colorName();
        return "\u0000";
    }

    public static int headerIndex(UUID id) {
        String key = headerKey(id);
        if (key.equals("\u0000")) return headers().size();
        var hs = headers();
        for (int i = 0; i < hs.size(); i++) if (hs.get(i).colorName().equals(key)) return i;
        return hs.size();
    }

    public static TeamsPayload.Member memberByName(String name) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.getConnection() == null) return null;
        for (var p : mc.getConnection().getOnlinePlayers()) {
            if (com.roblocraft.client.roblox.RobloxNames.name(p.getProfile().getId(), p.getProfile().getName()).equals(name)) return teamMembers.get(p.getProfile().getId());
        }
        return null;
    }

    public static List<String> columns() {
        return columns;
    }

    public static String value(UUID player, int column) {
        var r = rows.get(player);
        if (r == null || column >= r.values().size()) return "";
        return r.values().get(column);
    }

    public static Double number(UUID player, int column) {
        var r = rows.get(player);
        if (r == null || column >= r.numbers().size()) return null;
        return r.numbers().get(column);
    }

    static void apply(Humanoid h, double rootX, double rootZ, Vector3d move) {
        pushBody(h);
        var p=control;
        if(p!=null){
            h.body.gravity=p.gravity();h.autorotate=p.autoRotate();h.hipHeight=p.hipHeight();h.platformStanding=p.platform()||p.waiting();h.standKinematic=false;
            for(int i=0;i<h.stateEnabled.length;i++)h.stateEnabled[i]=(p.disabledStates()&(1<<i))==0;
            if(move.lengthSquared()>0)scriptedOverridden=true;
            if(!scriptedOverridden&&move.lengthSquared()==0){
                Vector3d dir=new Vector3d(p.mx(),p.my(),p.mz());
                if(p.relative()){double yaw=Math.atan2(-h.cameraLook.x,-h.cameraLook.z);dir.rotateY(yaw);}
                if(dir.lengthSquared()>1)dir.normalize();h.moveDirection.set(dir);
            }
            if(p.platform()||p.waiting()||p.seated()||!h.stateEnabled[8]){h.moveDirection.zero();h.walkDirection.zero();h.jumpInput=false;}
            if(!h.stateEnabled[3])h.jumpInput=false;
            if(p.seated())h.sit=true;
        }
        var state = humanoid;
        if (state == null) return;
        h.walkSpeed = state.walkSpeed();
        h.jumpPower = RobloxConstants.JUMP_POWER * state.jumpPower() / 50.0;
        if (move.lengthSquared() == 0 && state.hasTarget()) {
            double dx = state.tx() - rootX, dz = state.tz() - rootZ;
            double len = Math.hypot(dx, dz);
            if (len > 0.5) h.walkDirection.set(dx / len, 0, dz / len);
        }
        if (jumpPending && (h.stateType()!=com.roblocraft.humanoid.StateType.SEATED||control==null||control.seated())) {
            jumpPending = false;
            h.jumpInput = control==null||!control.platform()&&!control.waiting()&&!control.seated()&&(control.disabledStates()&(1<<3))==0;
        }
        h.sit = state.sit() || control!=null&&control.seated();
        var mv = mover;
        if (mv != null) {
            if (mv.velocity()) h.body.setVelocity(new Vector3d(mv.vx(), mv.vy(), mv.vz()), h.body.angularVelocity(new Vector3d()));
            if (mv.fx() != 0 || mv.fy() != 0 || mv.fz() != 0) h.body.forceAtCenter(mv.fx(), mv.fy(), mv.fz());
            if (mv.position()) {
                var pos = h.body.position(new Vector3d());
                var vel = h.body.velocity(new Vector3d());
                h.body.forceAtCenter((mv.px() - pos.x) * mv.pp() - vel.x * mv.pd(), (mv.py() - pos.y) * mv.pp() - vel.y * mv.pd(),
                    (mv.pz() - pos.z) * mv.pp() - vel.z * mv.pd());
            }
            if (mv.rocket()) {
                var pos = h.body.position(new Vector3d());
                double dx = mv.rx() - pos.x, dy = mv.ry() - pos.y, dz = mv.rz() - pos.z;
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len > .5) h.body.setVelocity(new Vector3d(dx / len * mv.rocketSpeed(), dy / len * mv.rocketSpeed(), dz / len * mv.rocketSpeed()),
                    h.body.angularVelocity(new Vector3d()));
            }
            gyroYaw = mv.gyro() ? quatYaw(mv.qx(), mv.qy(), mv.qz(), mv.qw()) : Double.NaN;
            if (mv.velocity() || mv.position() || mv.fx() != 0 || mv.fy() != 0 || mv.fz() != 0 || mv.rocket())
                h.setActivatePhysics(true, new Vector3d());
        } else gyroYaw = Double.NaN;
    }

    static double quatYaw(double qx, double qy, double qz, double qw) {
        double fx = 2 * (qx * qz - qw * qy), fz = 1 - 2 * (qx * qx + qy * qy);
        return Math.atan2(-fx, fz);
    }

    public static double gyroYaw() {
        return gyroYaw;
    }
    public static net.minecraft.world.phys.Vec3 scriptedMove(){
        var p=control;var mc=net.minecraft.client.Minecraft.getInstance();if(p==null||mc.player==null||p.waiting()||p.platform()||p.seated())return null;
        if(mc.player.input.forwardImpulse!=0||mc.player.input.leftImpulse!=0)scriptedOverridden=true;
        if(scriptedOverridden)return null;
        var dir=new net.minecraft.world.phys.Vec3(p.mx(),p.my(),p.mz());if(p.relative())dir=dir.yRot((float)(Math.PI-Math.toRadians(mc.player.getYRot())));return dir.lengthSqr()>1?dir.normalize():dir;
    }

    public static List<String> statColumns(List<String> fallback) {
        return scriptStats() ? columns : fallback;
    }

    static ArrayList<String> empty() {
        return new ArrayList<>();
    }
}
