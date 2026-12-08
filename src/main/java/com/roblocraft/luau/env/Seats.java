package com.roblocraft.luau.env;

import java.util.ArrayList;

public final class Seats {
    private Seats() {}
    public static boolean vehicle(Humanoid h){return h!=null&&h.seatPart instanceof Seat s&&s.isA("VehicleSeat");}
    public static boolean occupied(Humanoid h){return h!=null&&h.seatPart!=null;}
    public static void input(Humanoid h,int throttle,int steer,int action){if(h==null)return;if(action==2){detach(h);return;}if(action==1){detach(h);if(h.stateEnabled("Jumping")&&!h.platformStand&&h.player!=null&&h.player.host!=null)h.player.host.jump();return;}if(h.seatPart instanceof Seat s&&s.isA("VehicleSeat")){s.input("Throttle",Math.clamp(throttle,-1,1));s.input("Steer",Math.clamp(steer,-1,1));}}
    public static void attachNpc(BasePart part, Humanoid h) { attachNpc(part, h, false); }
    static void attachNpc(BasePart part, Humanoid h, boolean asked) {
        if (!(part instanceof Seat s) || s.destroyed() || !asked && s.disabled || s.occupant != null || h == null || h.player != null) return;
        if (h.dead || !h.stateEnabled("Seated") || h.seatPart != null || !asked && h.env.scheduler.gameTime() < h.seatCooldown) return;
        h.seatPart = s; s.occupant = h; h.sit = true; h.changed("Sit"); h.changed("SeatPart"); s.changed("Occupant"); h.setState("Seated");
        s.env.seatedSeats.add(s);
        var ev = h.eventIfExists("Seated"); if (ev != null) ev.fire(true, s);
        holdNpc(s);
    }
    static void holdNpc(Seat s) {
        Humanoid h = s.occupant;
        if (h == null || h.player != null) return;
        BasePart root = h.rootPart();
        if (root == null) return;
        float[] p = s.cframe.pointToWorld(0, npcRise(s, h), 0);
        root.setCFrameInternal(new com.roblocraft.luau.env.types.RbxCFrame(p[0], p[1], p[2], s.cframe.r00, s.cframe.r01, s.cframe.r02, s.cframe.r10, s.cframe.r11, s.cframe.r12, s.cframe.r20, s.cframe.r21, s.cframe.r22), true);
    }
    public static void attach(BasePart part,Player player){attach(part,player,false);}
    static void attach(BasePart part,Player player,boolean asked){
        if(!(part instanceof Seat s)||s.destroyed()||!asked&&s.disabled||s.occupant!=null||player==null)return;
        Humanoid h=player.humanoid();if(h==null||h.dead||!h.stateEnabled("Seated")||h.seatPart!=null||!asked&&h.env.scheduler.gameTime()<h.seatCooldown)return;
        h.seatPart=s;s.occupant=h;h.sit=true;h.changed("Sit");h.changed("SeatPart");s.changed("Occupant");h.setState("Seated");
        if(player.host!=null)player.host.sit(true);
        if(player.character!=null&&player.character.findFirstChild("HumanoidRootPart",false) instanceof BasePart root){
            Joints.Joint weld=(Joints.Joint)h.env.create("Weld");
            weld.setName("SeatWeld");
            weld.part0=s;weld.part1=root;
            weld.c0=new com.roblocraft.luau.env.types.RbxCFrame(0,s.sy/2,0,1,0,0,0,0,1,0,-1,0);
            weld.c1=new com.roblocraft.luau.env.types.RbxCFrame(0,-seatHeight(player.character,root),0,1,0,0,0,0,1,0,-1,0);
            weld.setParent(s);
            s.seatWeld=weld;
        }
        s.env.seatedSeats.add(s);
        var ev=h.eventIfExists("Seated");if(ev!=null)ev.fire(true,s);
        hold(s);
    }
    public static void detach(Humanoid h){
        if(h==null||!(h.seatPart instanceof Seat s))return;
        if(s.seatWeld!=null){s.seatWeld.destroy();s.seatWeld=null;}
        s.env.seatedSeats.remove(s);
        h.seatPart=null;s.occupant=null;h.sit=false;h.seatCooldown=h.env.scheduler.gameTime()+1.5;
        h.changed("Sit");h.changed("SeatPart");s.changed("Occupant");s.input("Throttle",0);s.input("Steer",0);h.setState("Running");
        if(h.player!=null&&h.player.host!=null){if(!h.dead&&!s.destroyed()){float[] top=s.cframe.pointToWorld(0,s.sy/2,0);h.player.host.teleportStuds(top[0],top[1],top[2]);}h.player.host.sit(false);}
        var ev=h.eventIfExists("Seated");if(ev!=null)ev.fire(false,null);
    }
    static void hold(Seat s){Humanoid h=s.occupant;if(h==null||h.player==null||h.player.host==null)return;float[] p=s.cframe.pointToWorld(0,s.seatWeld instanceof Joints.Joint w?w.c0.y-w.c1.y:s.sy/2+1.5f,0);h.player.host.teleportStuds(p[0],p[1]-Players.rootHeight(h.player),p[2]);h.player.host.setYaw(Math.atan2(s.cframe.r02,s.cframe.r22));}
    public static float npcRise(BasePart seat, Humanoid h) {
        BasePart root = h.rootPart();
        return seat.sy / 2 + (root == null ? 1.5f : seatHeight(h.parent(), root));
    }
    private static float seatHeight(Instance character, BasePart root) {
        ArrayList<Instance> all = new ArrayList<>();
        character.descendants(all);
        for (String name : new String[]{"RightUpperLeg", "Right Leg", "LeftUpperLeg", "Left Leg"}) {
            if (!(character.findFirstChild(name, false) instanceof BasePart leg)) continue;
            Joints.Joint hip = jointInto(all, leg);
            if (hip == null) continue;
            com.roblocraft.luau.env.types.RbxCFrame at = hip.c0;
            BasePart from = hip.part0;
            for (int i = 0; i < 4 && from != null && from != root; i++) {
                Joints.Joint up = jointInto(all, from);
                if (up == null) break;
                at = up.c0.mul(up.c1.inverse()).mul(at);
                from = up.part0;
            }
            return leg.sz / 2 - hip.c1.z - at.y;
        }
        return root.sy / 2 + .5f;
    }
    private static Joints.Joint jointInto(ArrayList<Instance> all, BasePart part) {
        for (Instance i : all) if (i instanceof Joints.Joint j && j.part1 == part) return j;
        return null;
    }
    static void track(Seat s) {
        s.env.trackedSeats.add(s);
    }
    static boolean near(Seat s, Humanoid h) {
        BasePart root = h.rootPart();
        if (root == null) return false;
        double dx = root.cframe.x - s.cframe.x, dy = root.cframe.y - s.cframe.y, dz = root.cframe.z - s.cframe.z;
        return dx * dx + dy * dy + dz * dz <= 100;
    }
    static java.util.ArrayList<Humanoid> npcList(RbxEnv e) {
        double now = e.scheduler.gameTime();
        if (e.seatNpcCache == null || now - e.seatNpcTime >= 1) {
            e.seatNpcTime = now;
            e.seatNpcCache = new java.util.ArrayList<>();
            for (Humanoid h : e.npcs) if (h.player == null && h.parent() != null) e.seatNpcCache.add(h);
        }
        return e.seatNpcCache;
    }
    static void step(RbxEnv e){
        for(Seat s:new ArrayList<>(e.seatedSeats))if(s.seatWeld!=null&&(s.seatWeld.destroyed()||!s.seatWeld.inWorld())){s.seatWeld=null;detach(s.occupant);}
        java.util.LinkedHashSet<Seat> seatParts=new java.util.LinkedHashSet<>();
        seatParts.addAll(e.touches.seats);
        seatParts.addAll(e.seatedSeats);
        if (++e.seatTicks % 4 == 0) {
            e.trackedSeats.removeIf(s -> s.destroyed());
            seatParts.addAll(e.trackedSeats);
        }
        java.util.ArrayList<Humanoid> npcs = null;
        for(Seat s:seatParts){
            if(s.occupant!=null){if(s.destroyed()||s.occupant.dead||!s.occupant.sit){detach(s.occupant);continue;}hold(s);holdNpc(s);continue;}
            if(s.disabled||!s.canTouch||!s.inWorld())continue;
            for(Player p:e.players().players()){Humanoid h=p.humanoid();if(h==null||p.host==null||p.host.velocityStuds()[1]>1||!near(s,h))continue;for(BasePart limb:ModelMethods.parts(p.character))if(limb.characterLimb>0&&QueryGeometry.distance(new QueryGeometry.Shape(limb),new QueryGeometry.Shape(s)).distance()<.1){attach(s,p);break;}if(s.occupant!=null)break;}
            if (s.occupant == null) {
                if (npcs == null) npcs = npcList(e);
                for (Humanoid h : npcs) {
                    if (!near(s, h)) continue;
                    for (BasePart limb : ModelMethods.parts(h.parent())) if (QueryGeometry.distance(new QueryGeometry.Shape(limb), new QueryGeometry.Shape(s)).distance() < .1) { attachNpc(s, h); break; }
                    if (s.occupant != null) break;
                }
            }
        }
    }
    static void register(RbxEnv env){
        for(String name:new String[]{"Seat","VehicleSeat"}){
            ClassDesc cls=env.register(new ClassDesc(name,env.cls(name.equals("Seat")?"Part":"BasePart"),true,false,e->{Seat created=new Seat(e,e.cls(name));track(created);return created;}));
            cls.property("Disabled","bool",(e,s)->((Seat)s).disabled,(e,s,v)->{Seat b=(Seat)s;boolean was=b.disabled;b.disabled=(Boolean)v;s.changed("Disabled");if(b.disabled&&!was)detach(b.occupant);},Conv.BOOL)
            .readonly("Occupant","Humanoid",(e,s)->Classes.ud(e,((Seat)s).occupant))
            .method("Sit",(e,s,a)->{if(!(a.instance(1) instanceof Humanoid h))throw a.fail("Unable to cast Instance to Humanoid");if(h.player!=null)attach((Seat)s,h.player,true);else attachNpc((Seat)s,h,true);return 0;});
            if(name.equals("VehicleSeat")){
                for(String p:new String[]{"MaxSpeed","Torque","TurnSpeed","Throttle","Steer","ThrottleFloat","SteerFloat"})cls.property(p,"float",(e,s)->((Seat)s).number(p),(e,s,v)->((Seat)s).number(p,(Double)v),p.equals("Throttle")||p.equals("Steer")?Conv.INT:Conv.FLOAT);
                cls.property("HeadsUpDisplay","bool",(e,s)->((Seat)s).hud,(e,s,v)->{((Seat)s).hud=(Boolean)v;s.changed("HeadsUpDisplay");},Conv.BOOL).readonly("AreHingesDetected","int",(e,s)->0.0);
            }
        }
    }
}

final class Seat extends BasePart {
    boolean disabled,hud=true;
    Humanoid occupant;
    Instance seatWeld;
    double maxSpeed=25,torque=10,turnSpeed=1,throttle,steer,throttleFloat,steerFloat;
    Seat(RbxEnv e,ClassDesc c){super(e,c);}
    double number(String p){return switch(p){case "MaxSpeed"->maxSpeed;case "Torque"->torque;case "TurnSpeed"->turnSpeed;case "Throttle"->throttle;case "Steer"->steer;case "ThrottleFloat"->throttleFloat;default->steerFloat;};}
    void number(String p,double v){if(number(p)==v)return;switch(p){case "MaxSpeed"->maxSpeed=v;case "Torque"->torque=v;case "TurnSpeed"->turnSpeed=v;case "Throttle"->throttle=Math.clamp(v,-1,1);case "Steer"->steer=Math.clamp(v,-1,1);case "ThrottleFloat"->throttleFloat=Math.clamp(v,-1,1);default->steerFloat=Math.clamp(v,-1,1);}changed(p);}
    void input(String p,int v){number(p,v);number(p+"Float",v);}
    @Override protected int memorySize(){return 1280;}
    @Override protected void onDestroyed(){Seats.detach(occupant);super.onDestroyed();}
    @Override protected void onWorldChanged(boolean world){if(!world)Seats.detach(occupant);super.onWorldChanged(world);}
    @Override protected void copyPropertiesTo(Instance copy){super.copyPropertiesTo(copy);Seat s=(Seat)copy;s.disabled=disabled;s.hud=hud;s.maxSpeed=maxSpeed;s.torque=torque;s.turnSpeed=turnSpeed;s.throttle=throttle;s.steer=steer;s.throttleFloat=throttleFloat;s.steerFloat=steerFloat;}
    @Override protected void traceExtra(java.util.function.Consumer<Object> marker){super.traceExtra(marker);if(occupant!=null)marker.accept(occupant.userdata(env));}
}
