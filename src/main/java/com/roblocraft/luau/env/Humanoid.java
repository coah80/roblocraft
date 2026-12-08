package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaVector;

public final class Humanoid extends Instance {
    public Player player;
    double defaultHipHeight;
    public double defaultHipHeight(){return defaultHipHeight;}
    public double health = 100, maxHealth = 100, walkSpeed = 16, jumpPower = 50, jumpHeight = 7.2, hipHeight;
    public boolean useJumpPower = true, sit, jump, platformStand, autoRotate = true, dead, breakJointsOnDeath = true, requiresNeck = true;
    public String displayName = "";
    String state = "Running";
    String floorMaterial="Air";
    double lastSpeed = -1;
    double lastHealth = -1;
    public LuaVector moveTarget;
    public double moveDeadline;
    public LuaVector moveDirection = new LuaVector(0f, 0f, 0f);
    public BasePart seatPart;
    public NpcRig rig;
    public boolean rigDirty = true;
    public LuaVector walkPoint;
    public BasePart walkPart;
    public boolean walkActive;
    public LuaVector npcMoveDir = new LuaVector(0f, 0f, 0f);
    public boolean npcJumpQueued;
    public double npcStateTime;
    public String displayDistanceType = "Viewer";
    public String healthDisplayType = "DisplayWhenDamaged";
    public double nameDisplayDistance = 100;
    public double healthDisplayDistance = 100;
    public boolean autoJumpEnabled = true;
    public double maxSlopeAngle = 89;
    public Object npcBody;
    public long npcSleepUntil;
    double seatCooldown;
    public boolean stateEnabled(String name){int n=RbxEnumItem.get("HumanoidStateType",name).value;return n<0||n>=disabledStates.length||!disabledStates[n];}
    public boolean platformStand(){return platformStand;}
    public boolean autoRotate(){return autoRotate;}
    public double hipHeight(){return hipHeight;}
    public float[] cameraOffset(){return gen.get("CameraOffset") instanceof LuaVector v&&(v.x!=0||v.y!=0||v.z!=0)?new float[]{v.x,v.y,v.z}:null;}
    public boolean breakJointsOnDeath(){return breakJointsOnDeath;}
    public int disabledMask(){int mask=0;for(int i=0;i<32;i++)if(disabledStates[i])mask|=1<<i;return mask;}
    public void controls(){if(player!=null&&player.host!=null)player.host.controls(this);}
    final boolean[] disabledStates = new boolean[32];

    Instance npcAnchor;

    Humanoid(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    @Override
    public void setParent(Instance next) {
        super.setParent(next);
        trackNpcAnchor();
    }

    @Override
    protected void onWorldChanged(boolean inWorld) {
        trackNpcAnchor();
        if (inWorld && player == null && health <= 0) queueDeath();
    }

    @Override
    protected void onDestroyed() {
        trackNpcAnchor();
    }

    void trackNpcAnchor() {
        Instance key = !destroyed() && inWorld() ? parent : null;
        if (key == npcAnchor) return;
        if (npcAnchor != null) {
            if (env.npcParents.merge(npcAnchor, -1, Integer::sum) <= 0) env.npcParents.remove(npcAnchor);
            npcAnchor = null;
        }
        if (key == null) {
            env.npcs.remove(this);
            return;
        }
        npcAnchor = key;
        env.npcParents.merge(key, 1, Integer::sum);
        env.npcs.add(this);
    }

    double health() {
        if (player != null && player.host != null && !dead) return player.host.health();
        return health;
    }

    double maxHealth() {
        if (player != null && player.host != null) return player.host.maxHealth();
        return maxHealth;
    }

    void setHealth(double v) {
        double max = maxHealth();
        double clamped = Math.max(0, Math.min(v, max));
        if (player != null && player.host != null) {
            if (dead) return;
            player.host.setHealth(clamped);
            sync();
            return;
        }
        if (dead || clamped == health) return;
        health = clamped;
        changed("Health");
        RbxSignal hc = eventIfExists("HealthChanged");
        if (hc != null) hc.fire(health);
        if (health <= 0) queueDeath();
    }

    boolean deathQueued;

    void queueDeath() {
        if (deathQueued || dead || !inWorld() || !(parent instanceof Model)) return;
        boolean body = false;
        for (Instance c : parent.children()) if (c instanceof BasePart) body = true;
        if (!body) return;
        deathQueued = true;
        env.addTimer(env.scheduler.gameTime(), () -> {
            deathQueued = false;
            if (!destroyed() && !dead && health <= 0) die();
        });
    }

    void queueDie() {
        env.addTimer(env.scheduler.gameTime(), () -> {
            if (!destroyed() && !dead) die(true);
        });
    }

    void queueState(String name) {
        env.addTimer(env.scheduler.gameTime(), () -> {
            if (!destroyed() && !dead) setState(name);
        });
    }

    public void takeDamage(double amount) {
        if(WorldEffects.protectedCharacter(parent))return;
        if (player != null && player.host != null) {
            if (dead) return;
            player.host.takeDamage(amount);
            sync();
            return;
        }
        if (dead) return;
        double next = health - amount;
        if (next == health) return;
        health = next;
        changed("Health");
        RbxSignal hc = eventIfExists("HealthChanged");
        if (hc != null) hc.fire(health);
        if (health <= 0) queueDeath();
    }

    void die() {
        die(false);
    }

    void die(boolean keepHealth) {
        if (dead || !stateEnabled("Dead")) return;
        Seats.detach(this);
        dead = true;
        if (!keepHealth) {
            boolean was = health != 0;
            health = 0;
            if (was && player == null) changed("Health");
        }
        if (breakJointsOnDeath && parent != null) env.joints.breakJoints(parent);
        if (player == null || Players.customBody(parent)) env.host.npcDied(this);
        setState("Dead");
        RbxSignal d = eventIfExists("Died");
        if (d != null) d.fire();
    }

    public boolean isNpc() {
        return player == null;
    }

    public NpcRig refreshRig() {
        if (!rigDirty && rig != null) return rig;
        rigDirty = false;
        rig = parent instanceof Model ? NpcRig.detect(parent) : null;
        if (rig != null && player == null && findFirstChild("Animator", false) == null) {
            Instance animator = env.create("Animator");
            if (animator != null) animator.setParent(this);
        }
        return rig;
    }

    public BasePart rootPart() {
        NpcRig r = refreshRig();
        if (r != null && r.root != null) return r.root;
        if (parent instanceof Model m && m.primaryPart instanceof BasePart b && b.isDescendantOf(m)) return b;
        return null;
    }

    public String rigTypeName() {
        if (player != null) return PlaceCharacters.rig(player);
        NpcRig r = refreshRig();
        return r == null ? "R6" : r.rigType;
    }

    void fireStateEvent(String entered) {
        String event = switch (entered) {
            case "Jumping" -> "Jumping";
            case "Freefall" -> "FreeFalling";
            case "Climbing" -> "Climbing";
            case "Swimming" -> "Swimming";
            case "Landed" -> "Landed";
            case "GettingUp" -> "GettingUp";
            case "FallingDown" -> "FallingDown";
            default -> null;
        };
        if (event == null) return;
        RbxSignal s = eventIfExists(event);
        if (s == null) return;
        if (entered.equals("Jumping") || entered.equals("Freefall")) s.fire(true);
        else if (entered.equals("Climbing") || entered.equals("Swimming")) s.fire(0.0);
        else s.fire();
    }

    void setState(String newState) {
        if(!inWorld()||!stateEnabled(newState))return;
        if (newState.equals(state)) return;
        String old = state;
        state = newState;
        fireStateEvent(newState);
        RbxSignal sc = eventIfExists("StateChanged");
        if (sc != null) sc.fire(RbxEnumItem.get("HumanoidStateType", old).toLua(), RbxEnumItem.get("HumanoidStateType", newState).toLua());
    }

    void sync() {
        if (player == null || player.host == null) return;
        Players.PlayerHost h = player.host;
        if(jump){jump=false;changed("Jump");}
        h.forceField(WorldEffects.protectedCharacter(parent),WorldEffects.visibleProtection(parent));
        String floor=dead?"Air":h.floorMaterial();if(!floor.equals(floorMaterial)){floorMaterial=floor;changed("FloorMaterial");}
        double hp = dead ? 0 : h.health();
        if (lastHealth < 0) lastHealth = hp;
        if (hp != lastHealth) {
            lastHealth = hp;
            changed("Health");
            RbxSignal hc = eventIfExists("HealthChanged");
            if (hc != null) hc.fire(hp);
        }
        if (!dead && (!h.alive() || hp <= 0)) die();
        if (dead) return;
        double[] v = h.velocityStuds();
        double speed = Math.sqrt(v[0] * v[0] + v[2] * v[2]);
        if (speed < 0.1) speed = 0;
        if (Math.abs(speed - lastSpeed) > 0.05 || (speed == 0) != (lastSpeed == 0)) {
            lastSpeed = speed;
            RbxSignal r = eventIfExists("Running");
            if (r != null) r.fire(speed);
        }
        if (!sit && Math.abs(v[1]) > 1 && v[1] > 0 && !state.equals("Jumping") && !state.equals("Freefall")) {
            setState("Jumping");
        } else if (!sit && v[1] < -1) {
            setState("Freefall");
        } else if (!sit && Math.abs(v[1]) <= 1) {
            setState("Running");
        }
        if (moveTarget != null) {
            double[] feet = h.feetStuds();
            double dx = moveTarget.x - feet[0], dz = moveTarget.z - feet[2];
            if (Math.sqrt(dx * dx + dz * dz) < 1.5) finishMove(true);
            else if (env.scheduler.gameTime() > moveDeadline) finishMove(false);
        }
    }

    public void npcSetState(String next) {
        setState(next);
    }

    public void npcRunning(double speed) {
        if (Math.abs(speed - lastSpeed) > 0.05 || (speed == 0) != (lastSpeed == 0) || lastSpeed < 0) {
            lastSpeed = speed;
            RbxSignal r = eventIfExists("Running");
            if (r != null) r.fire(speed);
        }
        if (state.equals("Climbing")) {
            RbxSignal c = eventIfExists("Climbing");
            if (c != null) c.fire(speed);
        }
        if (state.equals("Swimming")) {
            RbxSignal c = eventIfExists("Swimming");
            if (c != null) c.fire(speed);
        }
    }

    public void npcFloor(String material) {
        if (!material.equals(floorMaterial)) {
            floorMaterial = material;
            changed("FloorMaterial");
        }
    }

    public void finishMove(boolean reached) {
        moveTarget = null;
        walkPoint = null;
        walkPart = null;
        walkActive = false;
        if (player != null && player.host != null) player.host.moveFinished();
        RbxSignal f = eventIfExists("MoveToFinished");
        if (f != null) f.fire(reached);
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        Humanoid h = (Humanoid) copy;
        h.health = health;
        h.maxHealth = maxHealth;
        h.walkSpeed = walkSpeed;
        h.jumpPower = jumpPower;
        h.displayName = displayName;
        h.jumpHeight=jumpHeight;h.hipHeight=hipHeight;h.defaultHipHeight=defaultHipHeight;h.useJumpPower=useJumpPower;h.sit=sit;h.jump=jump;h.platformStand=platformStand;h.autoRotate=autoRotate;h.breakJointsOnDeath=breakJointsOnDeath;h.requiresNeck=requiresNeck;
        h.displayDistanceType=displayDistanceType;h.healthDisplayType=healthDisplayType;h.nameDisplayDistance=nameDisplayDistance;h.healthDisplayDistance=healthDisplayDistance;h.autoJumpEnabled=autoJumpEnabled;h.maxSlopeAngle=maxSlopeAngle;h.displayName=displayName;
        System.arraycopy(disabledStates,0,h.disabledStates,0,disabledStates.length);
    }
    @Override protected int memorySize(){return 1024;}
    @Override protected void traceExtra(java.util.function.Consumer<Object> marker){if(seatPart!=null)marker.accept(seatPart.userdata(env));}
}
