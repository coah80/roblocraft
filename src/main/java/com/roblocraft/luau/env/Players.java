package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;

public final class Players extends ServiceInstance {
    Players(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    public record CorpsePart(String name,RbxCFrame frame) {}
    public static String corpsePartName(int avatarPart){
        if(avatarPart>=com.roblocraft.parts.PhysicsPartEntity.R15_PART)return com.roblocraft.client.avatar.R15Rig.NAMES[avatarPart-com.roblocraft.parts.PhysicsPartEntity.R15_PART];
        return new String[]{"Head","Torso","Right Arm","Left Arm","Right Leg","Left Leg"}[avatarPart];
    }
    public static boolean followCorpse(Model model,java.util.List<CorpsePart> parts){
        if(parts.isEmpty())return false;
        RbxCFrame torso=null;
        for(var corpse:parts){
            if(model.findFirstChild(corpse.name(),false) instanceof BasePart part)part.setCFrameInternal(corpse.frame(),true);
            if(corpse.name().equals("UpperTorso")||corpse.name().equals("Torso"))torso=corpse.frame();
        }
        if(torso!=null&&model.findFirstChild("HumanoidRootPart",false) instanceof BasePart root)root.setCFrameInternal(torso,true);
        return true;
    }
    public interface PlayerHost {
        default java.util.List<CorpsePart> corpse(){return java.util.List.of();}
        default void forceField(boolean protect,boolean visible) {}
        default void setYaw(double radians) {}
        default void controls(Humanoid h) {}
        default void move(double x,double y,double z,boolean relative) {}
        default String rigType(){return "R6";}
        default double defaultHipHeight(){return 0;}
        default void appearanceChanged() {}
        default void wearNextOutfit() {}
        default long outfitId(){return 0;}
        default String floorMaterial(){return "Air";}
        default void waiting(boolean value) {}
        default boolean inOverworld(){return true;}
        String name();

        String displayName();

        long userId();

        boolean alive();

        double[] feetStuds();

        double yaw();

        double[] velocityStuds();

        double health();

        double maxHealth();

        void setHealth(double value);

        void setMaxHealth(double value);

        void takeDamage(double amount);

        void kick(String message);

        void teleportStuds(double x, double y, double z);

        void respawn();

        void setWalkSpeed(double value);

        void setJumpPower(double value);

        void moveTo(double x, double y, double z);

        void jump();

        void sit(boolean value);

        void moveFinished();

        void characterSpawned();

        default void bodyMovers(Player player, Movers.MoveState state) {}

        default void controllerHold(boolean hold) {}

        default double verticalSpeed() { return 0; }

        default void pushCharacter(boolean set, double x, double y, double z) {}
    }

    public ArrayList<Player> players() {
        ArrayList<Player> out = new ArrayList<>();
        for (Instance c : children) if (c instanceof Player p) out.add(p);
        return out;
    }

    public Player addPlayer(PlayerHost host) {
        return addPlayer(host, p -> {});
    }

    public Player addPlayer(PlayerHost host, java.util.function.Consumer<Player> beforeAdded) {
        Player p = (Player) env.create("Player");
        p.host = host;
        p.name = host.name();
        p.displayName = host.displayName();
        p.userId = host.userId();
        Starters.containers(p);
        p.setParent(this);
        Instance teams = env.game.findService("Teams");
        if (teams instanceof TeamsService svc) svc.autoAssign(p);
        beforeAdded.accept(p);
        DefaultInputContexts.give(p);
        Starters.scripts(p);
        RbxSignal s = eventIfExists("PlayerAdded");
        if (s != null) s.fire(p);
        env.scheduler.settle();
        return p;
    }

    public void removePlayer(Player p) {
        RbxSignal s = eventIfExists("PlayerRemoving");
        if (s != null) s.fire(p);
        removeCharacter(p);
        p.assignTeam(null);
        p.parentLocked = false;
        p.setParent(null);
        p.host = null;
    }

    void collectSpawns(Instance root, ArrayList<BasePart> out, Player player) {
        for (Instance c : root.children) {
            if (c instanceof BasePart b && b.className().equals("SpawnLocation") && b.spawnEnabled) {
                boolean match = !player.neutral && b.spawnTeamColor != null && b.spawnTeamColor.number == player.teamColor.number && !b.neutral;
                if (match || b.neutral) out.add(b);
            }
            collectSpawns(c, out, player);
        }
    }

    void collectSpawns(Instance root, ArrayList<BasePart> out) {
        for (Instance c : root.children) {
            if (c instanceof BasePart b && b.className().equals("SpawnLocation") && b.spawnEnabled) out.add(b);
            collectSpawns(c, out);
        }
    }

    static void collectParts(Instance root, ArrayList<BasePart> out) {
        for (Instance c : root.children) {
            if (c instanceof BasePart b) out.add(b);
            collectParts(c, out);
        }
    }

    public double[] defaultSpawn() {
        ArrayList<BasePart> options = new ArrayList<>();
        collectSpawns(env.game.workspace, options);
        for (BasePart b : options) if (b.neutral) return spawnPoint(b);
        for (BasePart b : options) return spawnPoint(b);
        return originSpawn();
    }

    public double[] originSpawn() {
        double feet = 100;
        ArrayList<BasePart> parts = new ArrayList<>();
        collectParts(env.game.workspace, parts);
        for (BasePart b : parts) {
            if (!b.canCollide || b.characterOwner != null) continue;
            float[] local = b.cframe.pointToObject(0, 0, 0);
            if (Math.abs(local[0]) > b.sx / 2 || Math.abs(local[2]) > b.sz / 2) continue;
            double top = b.cframe.pointToWorld(local[0], b.sy / 2, local[2])[1];
            double bottom = b.cframe.pointToWorld(local[0], -b.sy / 2, local[2])[1];
            if (top > feet + 1.98 && bottom < feet + 3.98) feet = top - 1.85;
        }
        return new double[] {0, feet, 0, 0};
    }

    static double[] spawnPoint(BasePart s) {
        float[] w = s.cframe.pointToWorld(0, s.sy / 2, 0);
        return new double[] {w[0], w[1], w[2], s.forceFieldDuration};
    }

    double[] pickSpawn(Player player) {
        ArrayList<BasePart> options = new ArrayList<>();
        collectSpawns(env.game.workspace, options, player);
        if (!player.neutral) {
            ArrayList<BasePart> team = new ArrayList<>();
            for (BasePart b : options) if (!b.neutral && b.spawnTeamColor.number == player.teamColor.number) team.add(b);
            if (!team.isEmpty()) options = team;
            else {
                ArrayList<BasePart> neutral = new ArrayList<>();
                for (BasePart b : options) if (b.neutral) neutral.add(b);
                options = neutral;
            }
        } else {
            ArrayList<BasePart> neutral = new ArrayList<>();
            for (BasePart b : options) if (b.neutral) neutral.add(b);
            options = neutral;
        }
        if (options.isEmpty()) return env.placeWorld ? originSpawn() : null;
        java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
        BasePart s = options.get(random.nextInt(options.size()));
        float rx = (float) ((random.nextDouble() - 0.5) * Math.max(0, s.sx - 2));
        float rz = (float) ((random.nextDouble() - 0.5) * Math.max(0, s.sz - 2));
        float[] w = s.cframe.pointToWorld(rx, s.sy / 2, rz);
        return new double[] {w[0], w[1], w[2],s.forceFieldDuration,Math.atan2(s.cframe.r02,s.cframe.r22)};
    }

    public void spawnCharacter(Player p) {
        spawnCharacter(p,true);
    }
    public boolean characterAutoLoads(){return characterAutoLoads;}
    public double respawnTime(){return respawnTime;}
    public void spawnCharacter(Player p,boolean useSpawn) {
        removeCharacter(p);
        if(p.host!=null)p.host.waiting(false);
        double duration=10;
        if (p.host != null && useSpawn) {
            double[] spawn = pickSpawn(p);
            if (spawn != null) {p.host.teleportStuds(spawn[0], spawn[1], spawn[2]);p.host.setYaw(spawn.length>4?spawn[4]:0);duration=spawn[3];}
        }
        Model starter = starterCharacter();
        if (starter != null) { spawnStarter(p, starter, duration); return; }
        Model m = (Model) env.create("Model");
        m.name = p.name;
        m.characterPlayer = p;
        p.characterLayout = null;
        if(p.characterRest!=null)env.L.global.charge(-15*64L);
        p.characterRest = null;
        p.appearanceLoaded = false;
        PlaceCharacters.prepare(p, m);
        Humanoid h = (Humanoid) env.create("Humanoid");
        h.gen.put(StubApis.RIG_STATUS, Boolean.TRUE);
        h.player = p;
        h.defaultHipHeight=env.placeWorld||p.host==null?0:p.host.defaultHipHeight();h.hipHeight=h.defaultHipHeight;
        String[] names = {"HumanoidRootPart", "Torso", "Head", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
        float[][] size = {{2, 2, 1}, {2, 2, 1}, {2, 1, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}};
        BasePart root = null;
        boolean r15 = PlaceCharacters.rig(p).equals("R15");
        if (r15) root = PlaceCharacters.build(p, m, h);
        else for (int i = 0; i < names.length; i++) {
            BasePart b = (BasePart) env.create("Part");
            b.name = names[i];
            b.sx = size[i][0];
            b.sy = size[i][1];
            b.sz = size[i][2];
            b.characterOwner = p;
            b.env.touches.refresh(b);
            b.characterLimb = i;
            b.canCollide = i != 0;
            b.transparency = i == 0 ? 1 : 0;
            b.setParent(m);
            if (i == 0) root = b;
        }
        h.setParent(m);
        PlaceCharacters.values(p,m,h);
        if (!r15) CharacterJoints.create(env, m, false);
        if(duration>0){Instance shield=env.create("ForceField");shield.setParent(m);env.addTimer(env.scheduler.gameTime()+duration,()->{if(!shield.destroyed())shield.destroy();});}
        env.create("Animator").setParent(h);
        m.primaryPart = root;
        p.character = m;
        Starters.character(p);
        if (p.host != null) p.host.characterSpawned();
        Starters.apply(p);
        syncCharacter(p);
        RbxSignal s = p.eventIfExists("CharacterAdded");
        if (s != null) s.fire(m);
        if(p.character!=m||m.destroyed())return;
        p.changed("Character");
        PlaceCharacters.appearance(p, m);
        m.setParent(env.game.workspace);
        Starters.spawned(p);
        env.scheduler.settle();
    }

    public void removeCharacter(Player p) {
        Model m = p.character;
        if (m == null) return;
        RbxSignal s = p.eventIfExists("CharacterRemoving");
        if (s != null) s.fire(m);
        m.dismantling=true;
        Seats.detach(p.humanoid());
        p.character = null;
        m.destroy();
        p.changed("Character");
    }

    public static final String CUSTOM_BODY = "_CustomCharacter";

    public static boolean customBody(Instance model) {
        return model != null && model.getAttribute(CUSTOM_BODY) != null;
    }

    public static float rootHeight(Player p) {
        if (p.character != null && p.character.getAttribute(CUSTOM_BODY) instanceof Number height) return height.floatValue();
        return p.characterLayout == null ? 3 : p.characterLayout.rootHeight;
    }

    public static Player bodyOwner(Instance part) {
        for (Instance a = part.parent(); a != null; a = a.parent()) if (a instanceof Model m && m.characterPlayer != null && customBody(m)) return m.characterPlayer;
        return null;
    }

    void assignCharacter(Player p, Model next) {
        Model old = p.character;
        if (old == next) return;
        if (env.client) {
            p.character = next;
            p.changed("Character");
            return;
        }
        if (old != null) {
            RbxSignal removing = p.eventIfExists("CharacterRemoving");
            if (removing != null) removing.fire(old);
            leaveBody(p, old);
        }
        p.character = next;
        if (next == null) {
            if (p.host != null) p.host.waiting(true);
        } else {
            enterBody(p, next);
            RbxSignal added = p.eventIfExists("CharacterAdded");
            if (added != null) added.fire(next);
        }
        p.changed("Character");
    }

    private void leaveBody(Player p, Model old) {
        Humanoid was = p.humanoid();
        Seats.detach(was);
        old.dismantling = true;
        if (!old.destroyed()) old.setParent(null);
        old.dismantling = false;
        old.characterPlayer = null;
        if (was != null) was.player = null;
        for (Instance c : old.children) if (c instanceof BasePart b) {
            if (b.characterOwner == p) b.characterOwner = null;
            b.bodyRootOf = null;
        }
    }

    private void enterBody(Player p, Model m) {
        NpcRig rig = NpcRig.detect(m);
        Humanoid h = null;
        for (Instance c : m.children) if (c instanceof Humanoid found) { h = found; break; }
        boolean drivable = h != null && rig != null && rig.valid();
        p.characterLayout = null;
        if (p.characterRest != null) { env.L.global.charge(-15 * 64L); p.characterRest = null; }
        m.setAttribute("_HumanoidRig", rig == null ? "R6" : rig.rigType);
        float height = drivable ? bodyHeight(rig, h) : 3;
        m.setAttribute(CUSTOM_BODY, (double) height);
        m.characterPlayer = p;
        if (h != null) {
            h.player = p;
            h.defaultHipHeight = h.hipHeight;
            h.rigDirty = true;
        }
        if (p.host == null) return;
        p.host.waiting(!drivable);
        if (!drivable) return;
        rig.root.bodyRootOf = p;
        p.host.characterSpawned();
        p.host.setMaxHealth(h.maxHealth);
        p.host.setHealth(h.health);
        p.host.setWalkSpeed(h.walkSpeed);
        HumanoidClasses.applyJump(env, h);
        p.host.controls(h);
        p.host.teleportStuds(rig.root.cframe.x, rig.root.cframe.y - height, rig.root.cframe.z);
        p.host.setYaw(Math.atan2(rig.root.cframe.r02, rig.root.cframe.r22));
    }

    private static float bodyHeight(NpcRig rig, Humanoid h) {
        BasePart root = rig.root;
        boolean r15 = "R15".equals(rig.rigType);
        float low = root.cframe.y - root.sy / 2;
        for (String name : r15 ? new String[]{"LeftFoot", "RightFoot"} : new String[]{"Left Leg", "Right Leg"}) {
            BasePart leg = NpcRig.part(rig.model, name);
            if (leg != null) low = Math.min(low, leg.cframe.y - leg.sy / 2);
        }
        float reach = root.cframe.y - low;
        return r15 && h.hipHeight > 0 ? (float) h.hipHeight + root.sy / 2 : reach + (r15 ? 0 : (float) h.hipHeight);
    }

    private Model starterCharacter() {
        if (!env.placeWorld) return null;
        Instance starter = env.game.findService("StarterPlayer");
        Instance found = starter == null ? null : starter.findFirstChild("StarterCharacter", false);
        if (!(found instanceof Model m)) return null;
        NpcRig rig = NpcRig.detect(m);
        if (rig == null || !rig.valid()) return null;
        for (Instance c : m.children) if (c instanceof Humanoid) return m;
        return null;
    }

    private void spawnStarter(Player p, Model starter, double duration) {
        if (!(starter.cloneInstance() instanceof Model m)) return;
        m.name = p.name;
        NpcRig rig = NpcRig.detect(m);
        Humanoid h = null;
        for (Instance c : m.children) if (c instanceof Humanoid found) { h = found; break; }
        if (rig == null || h == null) return;
        if (p.host != null) {
            double[] feet = p.host.feetStuds();
            double yaw = p.host.yaw();
            float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw), height = bodyHeight(rig, h);
            RbxCFrame target = new RbxCFrame((float) feet[0], (float) feet[1] + height, (float) feet[2], c, 0, s, 0, 1, 0, -s, 0, c);
            RbxCFrame move = target.mul(rig.root.cframe.inverse());
            ArrayList<BasePart> parts = new ArrayList<>();
            collectParts(m, parts);
            for (BasePart part : parts) part.setCFrameInternal(move.mul(part.cframe), true);
        }
        p.appearanceLoaded = false;
        enterBody(p, m);
        NpcClasses.ensureAccessories(env, m);
        if (duration > 0) { Instance shield = env.create("ForceField"); shield.setParent(m); env.addTimer(env.scheduler.gameTime() + duration, () -> { if (!shield.destroyed()) shield.destroy(); }); }
        if (h.findFirstChild("Animator", false) == null) env.create("Animator").setParent(h);
        p.character = m;
        Starters.character(p);
        syncCharacter(p);
        RbxSignal added = p.eventIfExists("CharacterAdded");
        if (added != null) added.fire(m);
        if (p.character != m || m.destroyed()) return;
        p.changed("Character");
        m.setParent(env.game.workspace);
        Starters.spawned(p);
        env.scheduler.settle();
    }

    private void moveRoot(BasePart root, RbxCFrame frame, float vx, float vy, float vz) {
        root.velocity = new LuaVector(vx, vy, vz);
        RbxCFrame was = root.cframe;
        root.setCFrameInternal(frame, true);
        if (!env.client && root.cframe != was) env.host.partChanged(root, "CFrame");
    }

    private void driveBody(Player p) {
        Humanoid h = p.humanoid();
        BasePart root = h == null ? null : h.rootPart();
        if (root != null && !h.dead && p.host.alive()) {
            if (root.anchored) {
                float height = rootHeight(p);
                double[] feet = p.host.feetStuds();
                double dx = feet[0] - root.cframe.x, dy = feet[1] + height - root.cframe.y, dz = feet[2] - root.cframe.z;
                if (dx * dx + dy * dy + dz * dz > .25) p.host.teleportStuds(root.cframe.x, root.cframe.y - height, root.cframe.z);
            } else {
                double[] feet = p.host.feetStuds(), vel = p.host.velocityStuds();
                double yaw = p.host.yaw();
                float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
                moveRoot(root, new RbxCFrame((float) feet[0], (float) feet[1] + rootHeight(p), (float) feet[2], c, 0, s, 0, 1, 0, -s, 0, c), (float) vel[0], (float) vel[1], (float) vel[2]);
            }
        }
        if (h != null) h.sync();
    }

    static final float[][] LIMB_OFFSET = {{0, 0, 0}, {0, 0, 0}, {0, 1.5f, 0}, {1.5f, 0, 0}, {-1.5f, 0, 0}, {0.5f, -2, 0}, {-0.5f, -2, 0}};

    public void grantPlayerScripts(Player p) {
        Starters.scripts(p);
    }

    public void placeCharacter(Player p, double x, double y, double z, double yaw, double vx, double vy, double vz) {
        Model m = p.character;
        if (m == null) return;
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float rx = (float) x, ry = (float) y + rootHeight(p), rz = (float) z;
        RbxCFrame rot = new RbxCFrame(rx, ry, rz, c, 0, s, 0, 1, 0, -s, 0, c);
        if (customBody(m)) {
            for (Instance ch : m.children) if (ch instanceof BasePart b && b.characterOwner == p) b.characterOwner = null;
            Humanoid h = p.humanoid();
            BasePart root = h == null ? null : h.rootPart();
            if (root != null && !root.anchored) moveRoot(root, rot, (float) vx, (float) vy, (float) vz);
            return;
        }
        boolean holding = PlaceCharacters.holding(m);
        for (Instance ch : m.children) {
            if (!(ch instanceof BasePart b) || b.characterOwner != p) continue;
            RbxCFrame cf = rot.mul(PlaceCharacters.offset(p,b,holding));
            b.velocity = new LuaVector((float) vx, (float) vy, (float) vz);
            b.setCFrameInternal(cf, true);
        }
    }

    public void syncCharacter(Player p) {
        p.identity.refresh();
        Model m = p.character;
        if (m == null || p.host == null) return;
        if (customBody(m)) { driveBody(p); return; }
        if (!p.host.alive() && followCorpse(m, p.host.corpse())) {
            Humanoid fallen = p.humanoid();
            if (fallen != null) fallen.sync();
            return;
        }
        double[] feet = p.host.feetStuds();
        double yaw = p.host.yaw();
        double[] vel = p.host.velocityStuds();
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float rx = (float) feet[0], ry = (float) feet[1] + rootHeight(p), rz = (float) feet[2];
        RbxCFrame rot = new RbxCFrame(rx, ry, rz, c, 0, s, 0, 1, 0, -s, 0, c);
        boolean holding = PlaceCharacters.holding(m);
        for (Instance ch : m.children) {
            if (!(ch instanceof BasePart b) || b.characterOwner != p) continue;
            RbxCFrame cf = rot.mul(PlaceCharacters.offset(p,b,holding));
            b.velocity = new LuaVector((float) vel[0], (float) vel[1], (float) vel[2]);
            b.setCFrameInternal(cf, true);
        }
        Humanoid h = p.humanoid();
        if (h != null) h.sync();
    }

    public void moveCharacter(Player p, LuaVector rootPosition) {
        if (p.host == null) return;
        p.host.teleportStuds(rootPosition.x, rootPosition.y - rootHeight(p), rootPosition.z);
        syncCharacter(p);
    }
    public void moveCharacter(Player p,RbxCFrame cf){moveCharacter(p,new LuaVector(cf.x,cf.y,cf.z));if(p.host!=null)p.host.setYaw(Math.atan2(cf.r02,cf.r22));syncCharacter(p);}

    public Player fromCharacter(Instance character) {
        for (Player p : players()) if (p.character == character && character != null) return p;
        return null;
    }

    static void register(RbxEnv env, ClassDesc svc) {
        ClassDesc c = env.register(new ClassDesc("Players", svc, false, true, e -> new Players(e, e.cls("Players"))));
        c.event("PlayerAdded", s -> s.event("PlayerAdded")).event("PlayerRemoving", s -> s.event("PlayerRemoving"))
            .method("GetPlayers", (e, s, a) -> Classes.pushList(e, a, new ArrayList<>(((Players) s).players())))
            .method("GetPlayerFromCharacter", (e, s, a) -> {
                if (a.count() < 1) throw a.fail("Argument 1 missing or nil");
                Instance ch = a.optInstance(1);
                return a.pushInstance(ch == null ? null : ((Players) s).fromCharacter(ch));
            })
            .method("GetPlayerByUserId", (e, s, a) -> {
                if (a.get(1) instanceof String) throw a.fail("Unable to cast string to User");
                long id = (long) a.number(1);
                for (Player p : ((Players) s).players()) if (TextChatServices.userId(p) == id) return a.pushInstance(p);
                return a.pushInstance(null);
            })
            .readonly("LocalPlayer", "Player", (e, s) -> e.localPlayer == null ? null : e.localPlayer.userdata(e))
            .readonly("MaxPlayers", "int", (e, s) -> 12.0)
            .readonly("NumPlayers", "int", (e, s) -> (double) ((Players) s).players().size())
            .property("CharacterAutoLoads", "bool", (e, s) -> ((Players) s).characterAutoLoads, (e, s, v) -> {((Players) s).characterAutoLoads = (Boolean) v;s.changed("CharacterAutoLoads");},
                Conv.BOOL)
            .property("RespawnTime", "float", (e, s) -> ((Players) s).respawnTime, (e, s, v) -> {((Players) s).respawnTime = Math.max(0,(Double) v);s.changed("RespawnTime");}, Conv.FLOAT);
        c.alias("getPlayers", "GetPlayers").alias("playerFromCharacter", "GetPlayerFromCharacter").alias("GetChildren", "GetChildren");

        ClassDesc pl = env.register(new ClassDesc("Player", env.cls("Instance"), false, false, e -> new Player(e, e.cls("Player"))));
        pl.property("UserId", "int64", (e, s) -> (double) (((Player) s).host == null ? ((Player) s).userId : ((Player) s).host.userId()), (e, s, v) -> {
                throw e.error("The current thread cannot set 'Player's ID' (lacking capability WritePlayer)");
            }, Conv.NUMBER)
            .readonly("LocaleId", "string", (e, s) -> "en-us")
            .method("GetJoinData", (e, s, a) -> {
                a.L.lua_createtable(0, 0);
                return 1;
            })
            .method("GetFriendsOnline", (e, s, a) -> {
                if (!e.client) throw a.fail("GetFriendsOnline must be invoked on the Local Player");
                a.L.lua_createtable(0, 0);
                return 1;
            })
            .method("RequestStreamAroundAsync", (e, s, a) -> {
                if (!Boolean.TRUE.equals(PlaceApis.raw(e, e.workspace(), "StreamingEnabled"))) throw a.fail("Workspace.StreamingEnabled is false, cannot RequestStreamAroundAsync");
                return 0;
            })
            .property("CanLoadCharacterAppearance","bool",(e,s)->s.gen.getOrDefault("CanLoadCharacterAppearance",true),(e,s,v)->{s.gen.put("CanLoadCharacterAppearance",v);s.changed("CanLoadCharacterAppearance");},Conv.BOOL)
            .property("CharacterAppearanceId","int64",(e,s)->s.gen.getOrDefault("CharacterAppearanceId",(double)(((Player)s).host==null?((Player)s).userId:((Player)s).host.userId())),(e,s,v)->{s.gen.put("CharacterAppearanceId",v);s.changed("CharacterAppearanceId");},Conv.INT)
            .readonly("DisplayName", "string", (e, s) -> ((Player) s).host == null ? ((Player) s).displayName : ((Player) s).host.displayName())
            .readonly("AccountAge", "int", (e, s) -> (double)((Player)s).identity.age())
            .property("Character", "Model", (e, s) -> Classes.ud(e, ((Player) s).character), (e, s, v) -> e.players().assignCharacter((Player) s, (Model) v), Conv.instance("Model"))
            .property("Neutral", "bool", (e, s) -> ((Player) s).neutral, (e, s, v) -> ((Player) s).assignNeutral((Boolean) v), Conv.BOOL)
            .property("Team", "Team", (e, s) -> Classes.ud(e, ((Player) s).team), (e, s, v) -> ((Player) s).assignTeam((Team) v), Conv.instance("Team"))
            .property("TeamColor", "BrickColor", (e, s) -> ((Player) s).teamColor.toLua(), (e, s, v) -> ((Player) s).assignTeamColor((RbxBrickColor) v),
                PartClasses.BRICKCOLOR)
            .event("CharacterAdded", s -> s.event("CharacterAdded"))
            .event("CharacterRemoving", s -> s.event("CharacterRemoving"))
            .event("CharacterAppearanceLoaded", s -> s.event("CharacterAppearanceLoaded"))
            .event("Chatted", s -> s.event("Chatted"))
            .event("Idled", s -> s.event("Idled"))
            .method("Kick", (e, s, a) -> {
                Player p = (Player) s;
                String msg = a.optString(1, "");
                if (p.host != null) p.host.kick(msg);
                return 0;
            })
            .method("LoadCharacter", (e, s, a) -> {
                Player p = (Player) s;
                if (p.host != null) {
                    Model old = p.character;
                    p.host.respawn();
                    if (p.character == old && p.host.alive() && p.host.inOverworld()) e.players().spawnCharacter(p);
                } else e.players().spawnCharacter(p);
                return 0;
            })
            .yielding("IsInGroup", (e, s, a) -> ((Player)s).identity.group(a,"IsInGroup"))
            .yielding("GetRankInGroup", (e, s, a) -> ((Player)s).identity.group(a,"GetRankInGroup"))
            .yielding("GetRoleInGroup", (e, s, a) -> ((Player)s).identity.group(a,"GetRoleInGroup"))
            .yielding("IsFriendsWith", (e, s, a) -> ((Player)s).identity.friend(a))
            .method("HasAppearanceLoaded", (e, s, a) -> {
                a.L.lua_pushboolean(e.placeWorld?((Player) s).appearanceLoaded:((Player)s).character!=null);
                return 1;
            })
            .method("DistanceFromCharacter", (e, s, a) -> {
                Object v = a.required(1);
                Player p = (Player) s;
                if (!(v instanceof LuaVector pos) || p.character == null || !(p.character.primaryPart instanceof BasePart root)) return a.push(0.0);
                double dx = pos.x - root.cframe.x, dy = pos.y - root.cframe.y, dz = pos.z - root.cframe.z;
                return a.push(Math.sqrt(dx * dx + dy * dy + dz * dz));
            })
            .readonly("DataReady", "bool", (e, s) -> false)
            .method("WaitForDataReady", (e, s, a) -> {
                a.L.lua_pushboolean(true);
                return 1;
            })
            .method("LoadNumber", (e, s, a) -> {
                key(a, 1);
                a.L.lua_pushnumber(0);
                return 1;
            })
            .method("LoadString", (e, s, a) -> {
                key(a, 1);
                a.L.lua_pushstring("");
                return 1;
            })
            .method("LoadBoolean", (e, s, a) -> {
                key(a, 1);
                a.L.lua_pushboolean(false);
                return 1;
            })
            .method("LoadInstance", (e, s, a) -> {
                key(a, 1);
                a.L.lua_pushnil();
                return 1;
            })
            .method("SaveNumber", (e, s, a) -> {
                key(a, 1);
                a.number(2);
                return 0;
            })
            .method("SaveString", (e, s, a) -> {
                key(a, 1);
                a.string(2);
                return 0;
            })
            .method("SaveBoolean", (e, s, a) -> {
                key(a, 1);
                saveBool(a, 2);
                return 0;
            })
            .method("SaveInstance", (e, s, a) -> {
                key(a, 1);
                saveInstance(a);
                return 0;
            })
            .method("SaveData", (e, s, a) -> {
                saveInstance(a);
                return 0;
            })
            .method("LoadData", (e, s, a) -> {
                saveInstance(a);
                a.L.lua_pushnil();
                return 1;
            })
            .readonly("DataComplexity", "int", (e, s) -> 0.0)
            .property("DataComplexityLimit", "int", (e, s) -> 45000.0, (e, s, v) -> {
                s.changed("DataComplexityLimit");
            }, Conv.INT);
        pl.alias("userId", "UserId").alias("character", "Character").alias("loadCharacter", "LoadCharacter");
    }

    boolean characterAutoLoads = true;
    double respawnTime = 5;

    static String key(Args a, int n) {
        Object o = a.required(n);
        if (o instanceof String s) return s;
        if (o instanceof Double d) return com.roblocraft.luau.vm.LObject.num2str(d);
        throw a.fail("Unable to cast %s to string", RbxEnv.typeName(a.L, o));
    }

    static void saveBool(Args a, int n) {
        Object o = a.required(n);
        if (o instanceof Boolean) return;
        throw a.fail("Unable to cast %s to bool", RbxEnv.typeName(a.L, o));
    }

    static void saveInstance(Args a) {
        if (a.count() >= 2 && a.get(2) != null) a.instance(2);
    }
}
