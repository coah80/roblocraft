package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaVector;

final class HumanoidClasses {
    private HumanoidClasses() {}

    static Humanoid h(Instance s) {
        return (Humanoid) s;
    }

    static void applyJump(RbxEnv env, Humanoid hu) {
        if (hu.player == null || hu.player.host == null) return;
        double power = hu.useJumpPower ? hu.jumpPower : 50.0 * Math.sqrt(hu.jumpHeight / 7.2);
        hu.player.host.setJumpPower(power);
    }

    static void register(RbxEnv env, ClassDesc inst) {
        ClassDesc c = env.register(new ClassDesc("Humanoid", inst, true, false, e -> new Humanoid(e, e.cls("Humanoid"))));
        c.property("AutomaticScalingEnabled", "bool", (e, s) -> !Boolean.FALSE.equals(s.gen.getOrDefault("AutomaticScalingEnabled", true)), (e, s, v) -> {
                s.gen.put("AutomaticScalingEnabled", v);
                s.changed("AutomaticScalingEnabled");
            }, Conv.BOOL)
            .property("EvaluateStateMachine", "bool", (e, s) -> !Boolean.FALSE.equals(s.gen.getOrDefault("EvaluateStateMachine", true)), (e, s, v) -> {
                s.gen.put("EvaluateStateMachine", v);
                s.changed("EvaluateStateMachine");
            }, Conv.BOOL)
            .property("Health", "float", (e, s) -> h(s).health(), (e, s, v) -> h(s).setHealth((Double) v), Conv.FLOAT)
            .property("MaxHealth", "float", (e, s) -> h(s).maxHealth(), (e, s, v) -> {
                Humanoid hu = h(s);
                double m = Math.max(0, (Double) v);
                if (hu.player != null && hu.player.host != null) hu.player.host.setMaxHealth(m);
                else {
                    hu.maxHealth = m;
                }
                s.changed("MaxHealth");
            }, Conv.FLOAT)
            .property("WalkSpeed", "float", (e, s) -> h(s).walkSpeed, (e, s, v) -> {
                Humanoid hu = h(s);
                hu.walkSpeed = Math.max(0, (Double) v);
                if (hu.player != null && hu.player.host != null) hu.player.host.setWalkSpeed(hu.walkSpeed);
                s.changed("WalkSpeed");
            }, Conv.FLOAT)
            .property("JumpPower", "float", (e, s) -> h(s).jumpPower, (e, s, v) -> {
                Humanoid hu = h(s);
                hu.jumpPower = Math.clamp((Double) v, 0, 1000);
                applyJump(e, hu);
                s.changed("JumpPower");
            }, Conv.FLOAT)
            .property("JumpHeight", "float", (e, s) -> (double) (float) h(s).jumpHeight, (e, s, v) -> {
                h(s).jumpHeight = Math.max(0, (Double) v);
                applyJump(e, h(s));
                s.changed("JumpHeight");
            }, Conv.FLOAT)
            .property("UseJumpPower", "bool", (e, s) -> h(s).useJumpPower, (e, s, v) -> {
                h(s).useJumpPower = (Boolean) v;
                applyJump(e, h(s));
                s.changed("UseJumpPower");
            }, Conv.BOOL)
            .property("HipHeight", "float", (e, s) -> h(s).hipHeight, (e, s, v) -> {
                h(s).hipHeight = (Double) v;
                h(s).controls();
                s.changed("HipHeight");
            }, Conv.FLOAT)
            .property("DisplayName", "string", (e, s) -> {
                Humanoid hu = h(s);
                if (hu.displayName.isEmpty() && hu.player != null && hu.player.host != null) return hu.player.host.displayName();
                return hu.displayName;
            }, (e, s, v) -> {
                h(s).displayName = (String) v;
                s.changed("DisplayName");
            }, Conv.STRING)
            .property("Sit", "bool", (e, s) -> h(s).sit, (e, s, v) -> {
                Humanoid hu = h(s);
                if(!(Boolean)v&&e.client&&!e.applying&&hu.player==e.localPlayer&&hu.seatPart!=null)e.host.seatAction(2);
                if(!(Boolean)v)Seats.detach(hu);
                boolean was = hu.sit;
                hu.sit = (Boolean) v;
                if (hu.player != null && hu.player.host != null) hu.player.host.sit(hu.sit);
                s.changed("Sit");
                if (was != hu.sit) {
                    if (hu.player == null) hu.queueState(hu.sit ? "Seated" : "Running");
                    else hu.setState(hu.sit ? "Seated" : "Running");
                    RbxSignal seated = hu.eventIfExists("Seated");
                    if (seated != null) seated.fire(hu.sit, null);
                }
            }, Conv.BOOL)
            .property("Jump", "bool", (e, s) -> h(s).jump, (e, s, v) -> {
                Humanoid hu = h(s);
                hu.jump = (Boolean) v;
                if(hu.jump&&e.client&&!e.applying&&hu.player==e.localPlayer&&hu.seatPart!=null&&hu.stateEnabled("Jumping"))e.host.seatAction(1);
                if(hu.jump)Seats.detach(hu);
                if (hu.jump && hu.stateEnabled("Jumping") && !hu.platformStand && hu.player != null && hu.player.host != null) hu.player.host.jump();
                if (hu.jump && hu.stateEnabled("Jumping") && !hu.platformStand && hu.player == null) hu.npcJumpQueued = true;
                s.changed("Jump");
            }, Conv.BOOL)
            .property("PlatformStand", "bool", (e, s) -> h(s).platformStand, (e, s, v) -> {
                Humanoid hu = h(s);
                boolean old = hu.platformStand;
                hu.platformStand = (Boolean) v;
                hu.controls();
                s.changed("PlatformStand");
                if (old != (Boolean) v) {
                    if (hu.player == null) hu.queueState((Boolean) v ? "PlatformStanding" : "Running");
                    RbxSignal sig = s.eventIfExists("PlatformStanding");
                    if (sig != null) sig.fire((Boolean) v);
                }
            }, Conv.BOOL)
            .property("AutoRotate", "bool", (e, s) -> h(s).autoRotate, (e, s, v) -> {
                h(s).autoRotate = (Boolean) v;
                h(s).controls();
                s.changed("AutoRotate");
            }, Conv.BOOL)
            .property("BreakJointsOnDeath", "bool", (e, s) -> h(s).breakJointsOnDeath, (e, s, v) -> {h(s).breakJointsOnDeath = (Boolean) v;s.changed("BreakJointsOnDeath");}, Conv.BOOL)
            .property("RequiresNeck", "bool", (e, s) -> h(s).requiresNeck, (e, s, v) -> {h(s).requiresNeck = (Boolean) v;s.changed("RequiresNeck");}, Conv.BOOL)
            .readonly("SeatPart","BasePart",(e,s)->Classes.ud(e,h(s).seatPart))
            .readonly("MoveDirection", "Vector3", (e, s) -> h(s).moveDirection)
            .property("DisplayDistanceType", "HumanoidDisplayDistanceType", (e, s) -> RbxEnumItem.get("HumanoidDisplayDistanceType", h(s).displayDistanceType).toLua(), (e, s, v) -> {h(s).displayDistanceType = ((RbxEnumItem) v).name;s.changed("DisplayDistanceType");}, PartClasses.enumConv("HumanoidDisplayDistanceType"))
            .property("HealthDisplayType", "HumanoidHealthDisplayType", (e, s) -> RbxEnumItem.get("HumanoidHealthDisplayType", h(s).healthDisplayType).toLua(), (e, s, v) -> {h(s).healthDisplayType = ((RbxEnumItem) v).name;s.changed("HealthDisplayType");}, PartClasses.enumConv("HumanoidHealthDisplayType"))
            .property("NameDisplayDistance", "float", (e, s) -> h(s).nameDisplayDistance, (e, s, v) -> {h(s).nameDisplayDistance = Math.max(0, (Double) v);s.changed("NameDisplayDistance");}, Conv.FLOAT)
            .property("HealthDisplayDistance", "float", (e, s) -> h(s).healthDisplayDistance, (e, s, v) -> {h(s).healthDisplayDistance = Math.max(0, (Double) v);s.changed("HealthDisplayDistance");}, Conv.FLOAT)
            .property("AutoJumpEnabled", "bool", (e, s) -> h(s).autoJumpEnabled, (e, s, v) -> {h(s).autoJumpEnabled = (Boolean) v;s.changed("AutoJumpEnabled");}, Conv.BOOL)
            .property("MaxSlopeAngle", "float", (e, s) -> h(s).maxSlopeAngle, (e, s, v) -> {h(s).maxSlopeAngle = Math.clamp((Double) v, 0, (double) 89.9f);s.changed("MaxSlopeAngle");}, Conv.FLOAT)
            .readonly("RootPart", "BasePart", (e, s) -> Classes.ud(e, h(s).rootPart()))
            .readonly("Animator", "Animator", (e, s) -> { Instance a = s.findFirstChild("Animator", false); if (a == null) { a = e.create("Animator"); if (a != null) a.setParent(s); } return Classes.ud(e, a); })
            .readonly("RigType", "HumanoidRigType", (e, s) -> RbxEnumItem.get("HumanoidRigType", h(s).rigTypeName()).toLua())
            .readonly("FloorMaterial", "Material", (e, s) -> RbxEnumItem.get("Material", h(s).floorMaterial).toLua())
            .method("TakeDamage", (e, s, a) -> {
                h(s).takeDamage(a.number(1));
                return 0;
            })
            .method("MoveTo", (e, s, a) -> {
                Object v = a.required(1);
                if (!(v instanceof LuaVector pos)) throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
                Humanoid hu = h(s);
                hu.moveTarget = pos;
                hu.walkPoint = pos;
                hu.walkActive = true;
                Object partArg = a.get(2);
                hu.walkPart = partArg != null && Instance.from(partArg) instanceof BasePart bp ? bp : null;
                hu.moveDeadline = e.scheduler.gameTime() + 8;
                if (hu.player != null && hu.player.host != null) hu.player.host.moveTo(pos.x, pos.y, pos.z);
                return 0;
            })
            .method("Move", (e, s, a) -> {
                Object v = a.required(1);
                if (!(v instanceof LuaVector dir)) throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
                if (h(s).player == null && h(s).rootPart() == null) return 0;
                h(s).moveDirection = dir;
                h(s).npcMoveDir = dir;
                if(h(s).player!=null&&h(s).player.host!=null)h(s).player.host.move(dir.x,dir.y,dir.z,a.bool(2,false));
                return 0;
            })
            .property("WalkToPoint", "Vector3", (e, s) -> h(s).walkPoint == null ? new LuaVector(0f, 0f, 0f) : h(s).walkPoint, (e, s, v) -> {
                Humanoid hu = h(s);
                hu.walkPoint = (LuaVector) v;
                hu.walkPart = null;
                hu.walkActive = !e.applying;
                hu.moveTarget = null;
                s.changed("WalkToPoint");
            }, Conv.VECTOR3)
            .property("WalkToPart", "BasePart", (e, s) -> h(s).walkPart == null ? null : h(s).walkPart.userdata(e), (e, s, v) -> {
                Humanoid hu = h(s);
                hu.walkPart = (BasePart) v;
                if (v != null) hu.walkPoint = ((BasePart) v).position();
                hu.walkActive = !e.applying;
                hu.moveTarget = null;
                s.changed("WalkToPart");
            }, Conv.instance("BasePart"))
            .method("GetState", (e, s, a) -> a.push(RbxEnumItem.get("HumanoidStateType", s.inWorld() ? h(s).state : "None").toLua()))
            .method("ChangeState", (e, s, a) -> {
                RbxEnumItem st = RbxEnumItem.resolve(com.roblocraft.luau.env.types.RbxEnum.get("HumanoidStateType"), a.get(1));
                Humanoid hu = h(s);
                if (st == null || !s.inWorld() || (hu.player == null && hu.rootPart() == null)) return 0;
                if (e.client && hu.player == e.localPlayer && hu.seatPart != null && !st.name.equals("Seated") && !st.name.equals("Dead") && !st.name.equals("None")) e.host.seatAction(st.name.equals("Jumping") ? 1 : 2);
                if (st.name.equals("Dead")) {
                    if (hu.player != null) hu.setHealth(0);
                    else hu.queueDie();
                } else if (st.name.equals("Jumping") && hu.stateEnabled("Jumping") && !hu.platformStand && hu.player != null && hu.player.host != null) hu.player.host.jump();
                else if (st.name.equals("Jumping") && hu.stateEnabled("Jumping") && !hu.platformStand && hu.player == null) { hu.npcJumpQueued = true; hu.queueState("Jumping"); }
                else if (hu.player == null) hu.queueState(st.name);
                else hu.setState(st.name);
                return 0;
            })
            .method("SetStateEnabled", (e, s, a) -> {
                a.need(2);
                RbxEnumItem st = RbxEnumItem.coerce(a.L, "HumanoidStateType", a.required(1), "state");
                if (st.value >= 0 && st.value < 32) {boolean enabled=a.bool(2,false);boolean old=!h(s).disabledStates[st.value];h(s).disabledStates[st.value]=!enabled;if(old!=enabled){var ev=s.eventIfExists("StateEnabledChanged");if(ev!=null)ev.fire(st.toLua(),enabled);}}
                h(s).controls();
                return 0;
            })
            .method("GetStateEnabled", (e, s, a) -> {
                RbxEnumItem st = RbxEnumItem.coerce(a.L, "HumanoidStateType", a.required(1), "state");
                a.L.lua_pushboolean(st.value < 0 || st.value >= 32 || !h(s).disabledStates[st.value]);
                return 1;
            })
            .method("UnequipTools", (e, s, a) -> 0)
            .event("Died", s -> s.event("Died"))
            .event("Running", s -> s.event("Running"))
            .event("Jumping", s -> s.event("Jumping"))
            .event("HealthChanged", s -> s.event("HealthChanged"))
            .event("StateChanged", s -> s.event("StateChanged"))
            .event("StateEnabledChanged",s->s.event("StateEnabledChanged"))
            .event("MoveToFinished", s -> s.event("MoveToFinished"))
            .event("FreeFalling", s -> s.event("FreeFalling"))
            .event("Climbing", s -> s.event("Climbing"))
            .event("Swimming", s -> s.event("Swimming"))
            .event("Landed", s -> s.event("Landed"))
            .event("GettingUp", s -> s.event("GettingUp"))
            .event("FallingDown", s -> s.event("FallingDown"))
            .event("Seated", s -> s.event("Seated"))
            .event("PlatformStanding", s -> s.event("PlatformStanding"))
            .event("Touched", s -> s.event("Touched"));
        c.alias("takeDamage", "TakeDamage").alias("moveTo", "MoveTo");
    }
}
