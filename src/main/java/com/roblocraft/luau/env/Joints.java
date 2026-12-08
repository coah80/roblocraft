package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.physics.FixedJoint;
import com.roblocraft.physics.PhysicsWorld;
import com.roblocraft.physics.RigidBox;
import com.roblocraft.physics.SolverLinks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class Joints {
    public static final int MAX_JOINTS = 8192;
    final RbxEnv env;
    final ArrayList<Link> all = new ArrayList<>();
    final java.util.Set<Link> trackedLinks = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    final IdentityHashMap<BasePart, ArrayList<Link>> byPart = new IdentityHashMap<>();
    boolean capWarned;
    int activeThisStep;
    private final java.util.Set<RigidBox> incompleteBodies=java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private void incomplete(RigidBox body){if(body!=null){body.scriptJointIncomplete=true;incompleteBodies.add(body);}}

    Joints(RbxEnv env) {
        this.env = env;
    }

    public PhysicsWorld world() {
        return env.host.physicsWorld();
    }

    private final IdentityHashMap<BasePart,Assembly> assemblies=new IdentityHashMap<>();
    static final class Assembly {
        final ArrayList<BasePart> members;
        boolean dirty=true,groundedDirty=true;
        boolean grounded;
        double mass;
        com.roblocraft.luau.vm.LuaVector center;
        BasePart root;
        Assembly(LinkedHashSet<BasePart> parts){members=new ArrayList<>(parts);}
    }
    boolean rebind;
    void dirty() { assemblies.clear(); rebind = true; }
    void partChanged(BasePart part){Assembly a=assemblies.get(part);if(a!=null)a.dirty=true;}
    void anchorChanged(BasePart part){Assembly a=assemblies.get(part);if(a!=null){a.dirty=true;a.groundedDirty=true;}}
    private static final float SEAT_ROOT_WEIGHT=20,HRP_ROOT_WEIGHT=10,TORSO_ROOT_WEIGHT=5;

    boolean grounded(BasePart part){
        if(part.anchored)return true;
        Assembly a=assemblies.get(part);
        if(a==null)return assembly(part).grounded;
        if(!a.groundedDirty)return a.grounded;
        boolean g=false;
        for(BasePart p:a.members)if(p.anchored){g=true;break;}
        a.grounded=g;a.groundedDirty=false;
        return g;
    }

    Assembly assembly(BasePart part){
        Assembly a=assemblies.get(part);
        if(a==null){var set=new LinkedHashSet<BasePart>();joinParts(set,part,true);a=new Assembly(set);for(BasePart p:set)assemblies.put(p,a);}
        if(a.dirty){
            double mass=0,x=0,y=0,z=0;BasePart root=a.members.iterator().next();boolean grounded=false;
            for(BasePart p:a.members){grounded|=p.anchored;if(rootBefore(p,root))root=p;}
            for(BasePart p:a.members){double pm=p.massless&&p!=root?0:PartClasses.mass(p);mass+=pm;var com=PartClasses.worldCenterOfMass(p);x+=pm*com.x;y+=pm*com.y;z+=pm*com.z;}
            a.mass=mass;a.center=mass>0?new com.roblocraft.luau.vm.LuaVector((float)(x/mass),(float)(y/mass),(float)(z/mass)):null;a.root=root;a.grounded=grounded;a.dirty=false;a.groundedDirty=false;
        }
        return a;
    }

    public IdentityHashMap<BasePart,RbxCFrame> rigidFrames(BasePart start){
        var frames=new IdentityHashMap<BasePart,RbxCFrame>();
        frames.put(start,RbxCFrame.IDENTITY);
        var queue=new ArrayDeque<BasePart>();
        queue.add(start);
        while(!queue.isEmpty()){
            BasePart p=queue.poll();
            var list=byPart.get(p);
            if(list==null)continue;
            RbxCFrame at=frames.get(p);
            for(Link l:list){
                if(!l.rigid()||!l.joinable())continue;
                RbxCFrame offset=l.offset();
                if(offset==null)continue;
                boolean forward=l.part0()==p;
                BasePart other=forward?l.part1():l.part0();
                if(other==null||frames.containsKey(other))continue;
                frames.put(other,at.mul(forward?offset:offset.inverse()));
                queue.add(other);
            }
        }
        return frames;
    }

    private static boolean rootBefore(BasePart a,BasePart b){
        if(a.anchored!=b.anchored)return a.anchored;
        if(a.massless!=b.massless)return !a.massless;
        if(a.rootPriority!=b.rootPriority)return a.rootPriority>b.rootPriority;
        return rootSize(a)>rootSize(b);
    }

    private static float rootSize(BasePart p){
        float face=Math.max(p.sx*p.sy,Math.max(p.sy*p.sz,p.sx*p.sz));
        if(p.isA("Seat")||p.isA("VehicleSeat"))return face*SEAT_ROOT_WEIGHT;
        if("HumanoidRootPart".equals(p.name))return face*HRP_ROOT_WEIGHT;
        if("Torso".equals(p.name))return face*TORSO_ROOT_WEIGHT;
        return face;
    }

    final IdentityHashMap<Player, Movers.MoveState> charMovers = new IdentityHashMap<>();
    final IdentityHashMap<Player, Movers.MoveState> lastMovers = new IdentityHashMap<>();

    Movers.MoveState moverState(Player p) {
        return charMovers.computeIfAbsent(p, k -> new Movers.MoveState());
    }

    void characterMovers() {
        for (var e : charMovers.entrySet()) {
            Player p = e.getKey();
            Movers.MoveState s = e.getValue();
            if (p.host != null) p.host.bodyMovers(p, s);
            lastMovers.put(p, s);
        }
        for (var p : new ArrayList<>(lastMovers.keySet())) {
            if (!charMovers.containsKey(p)) {
                if (p.host != null) p.host.bodyMovers(p, null);
                lastMovers.remove(p);
            }
        }
        charMovers.clear();
    }

    void close() {
        PhysicsWorld w = world();
        for (Link l : new ArrayList<>(all)) {
            l.unbind(w);
            l.tracked = false;
        }
        all.clear();
        trackedLinks.clear();
        assemblies.clear();
        for(RigidBox body:incompleteBodies)body.scriptJointIncomplete=false;
        incompleteBodies.clear();
        byPart.clear();
        charMovers.clear();
        lastMovers.clear();
    }

    public void collectRender(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out) {
        for (Link l : all) if (l instanceof Constraints.Cn c) c.render(out);
    }

    void neckDestroyed(Instance scope) {
        Instance model = scope;
        while (model != null && !(model instanceof Model)) model = model.parent();
        if (model == null || model instanceof Model m && m.dismantling) return;
        Instance h = model.findFirstChild("Humanoid", false);
        if (h instanceof Humanoid hu && hu.requiresNeck && !hu.dead) hu.setHealth(0);
    }

    static RbxCFrame bodyRelation(BasePart a, BasePart b, RbxCFrame relation) {
        float[] ca = a.shapeCenter(), cb = b.shapeCenter();
        if (ca == null && cb == null) return relation;
        float[] p = cb == null ? new float[] {relation.x, relation.y, relation.z} : relation.pointToWorld(cb[0], cb[1], cb[2]);
        if (ca != null) for (int i = 0; i < 3; i++) p[i] -= ca[i];
        return new RbxCFrame(p[0], p[1], p[2], relation.r00, relation.r01, relation.r02, relation.r10, relation.r11, relation.r12, relation.r20, relation.r21, relation.r22);
    }

    public RigidBox bodyOf(BasePart p) {
        if (p == null || p.destroyed()) return null;
        Object h = p.hostHandle;
        if (h instanceof PhysicsPartEntity e && e.body != null) {
            PhysicsWorld w = world();
            if (w != null && w.contains(e.body)) return e.body;
        }
        if (h instanceof RigidBox box) {
            PhysicsWorld w = world();
            if (w != null && w.contains(box)) return box;
        }
        return null;
    }

    void track(Link l) {
        if (trackedLinks.add(l)) all.add(l);
        index(l, true);
    }

    void untrack(Link l) {
        l.unbind(world());
        trackedLinks.remove(l);
        all.remove(l);
        index(l, false);
    }

    void index(Link l, boolean add) {
        dirty();
        for (BasePart p : new BasePart[] {l.part0(), l.part1()}) {
            if (p == null) continue;
            var list = byPart.computeIfAbsent(p, k -> new ArrayList<>());
            if (add) { if (!list.contains(l)) list.add(l); }
            else list.remove(l);
            if (list.isEmpty()) byPart.remove(p);
        }
    }

    void reindex(Link l) {
        index(l, false);
        index(l, true);
    }

    public void step() {
        long start = System.nanoTime();
        PhysicsWorld w = world();
        int before = w == null ? 0 : w.fixedJoints().size(), revision = w == null ? 0 : w.jointRevision;
        for(RigidBox body:incompleteBodies)body.scriptJointIncomplete=false;
        incompleteBodies.clear();
        activeThisStep = 0;
        if (w != null) w.beginJointEdit();
        try {
            for (int i = 0; i < all.size(); i++) {
                Link l = all.get(i);
                if (l.destroyed()) { untrack(l); i--; continue; }
                boolean active=l.active;
                l.step(this, w);
                if(active!=l.active)dirty();
            }
        } finally {
            if (w != null) w.endJointEdit();
        }
        if (w != null) {
            w.ensureCompounds();
            int after = w.fixedJoints().size();
            if (after > before && after >= 100) com.roblocraft.Roblocraft.LOGGER.info("Bound {} fixed joints in {} ms", after, (System.nanoTime() - start) / 1e6);
        }
        if (w != null && w.jointRevision != revision) rebindSolvers(w);
        ModernApi.beforeMovers(this);
        characterMovers();
        rebind = false;
    }

    private void rebindSolvers(PhysicsWorld w) {
        activeThisStep = 0;
        w.beginJointEdit();
        try {
            for (Link l : new ArrayList<>(all)) if (l.solverLink() && !l.destroyed()) l.step(this, w);
        } finally {
            w.endJointEdit();
        }
    }

    boolean budget() {
        if (++activeThisStep <= MAX_JOINTS) return true;
        if (!capWarned) {
            capWarned = true;
            env.output.warn("Too many joints", null);
        }
        return false;
    }

    void joinParts(LinkedHashSet<BasePart> out, BasePart start, boolean recursive) {
        out.clear();
        ArrayDeque<BasePart> queue = new ArrayDeque<>();
        queue.add(start);
        out.add(start);
        while (!queue.isEmpty()) {
            BasePart p = queue.poll();
            var list = byPart.get(p);
            if (list == null) continue;
            for (Link l : list) {
                if (!l.rigid() || !l.joinable()) continue;
                BasePart other = l.part0() == p ? l.part1() : l.part0();
                if (other != null && out.add(other) && recursive) queue.add(other);
            }
        }
    }

    LinkedHashSet<BasePart> mechanism(BasePart start) {
        IdentityHashMap<BasePart, ArrayList<BasePart>> near = new IdentityHashMap<>();
        for (Link l : trackedLinks) {
            BasePart a = l instanceof Constraints.Cn c ? c.partOf(c.att0) : l.part0(), b = l instanceof Constraints.Cn c ? c.partOf(c.att1) : l.part1();
            if (a == null || b == null || !l.enabled) continue;
            near.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
            near.computeIfAbsent(b, k -> new ArrayList<>()).add(a);
        }
        LinkedHashSet<BasePart> out = new LinkedHashSet<>();
        ArrayDeque<BasePart> queue = new ArrayDeque<>();
        queue.add(start);
        out.add(start);
        while (!queue.isEmpty()) {
            var list = near.get(queue.poll());
            if (list == null) continue;
            for (BasePart other : list) if (out.add(other)) queue.add(other);
        }
        return out;
    }

    void connectedParts(LinkedHashSet<BasePart> out, BasePart start, boolean recursive) {
        ArrayDeque<BasePart> queue = new ArrayDeque<>();
        queue.add(start);
        out.add(start);
        while (!queue.isEmpty()) {
            BasePart p = queue.poll();
            var list = byPart.get(p);
            if (list == null) continue;
            for (Link l : list) {
                if (!l.rigid() || !l.connected()) continue;
                BasePart other = l.part0() == p ? l.part1() : l.part0();
                if (other != null && out.add(other) && recursive) queue.add(other);
            }
        }
    }

    void placed(BasePart part, RbxCFrame next) {
        var list = byPart.get(part);
        if (list == null) return;
        for (Link l : list) if (l.rigid() && l.connected()) l.moved(part, next);
    }

    void carry(BasePart part, RbxCFrame next) {
        if (env.client) return;
        var list = byPart.get(part);
        if (list == null) return;
        IdentityHashMap<BasePart, Boolean> seen = null;
        for (int i = 0; i < list.size(); i++) {
            Link l = list.get(i);
            if (!l.unbound()) continue;
            if (seen == null) { seen = new IdentityHashMap<>(); seen.put(part, true); }
            carry(l, part, next, seen);
        }
    }

    private void carry(Link l, BasePart from, RbxCFrame at, IdentityHashMap<BasePart, Boolean> seen) {
        BasePart other = l.part0() == from ? l.part1() : l.part0();
        if (other == null || seen.put(other, true) != null) return;
        RbxCFrame rel = l.offset(), target = l.part0() == from ? at.mul(rel) : at.mul(rel.inverse());
        var list = byPart.get(other);
        if (list != null) for (Link n : new ArrayList<>(list)) if (n != l && n.unbound()) carry(n, other, target, seen);
        other.setCFrameInternal(target, false);
    }

    private static final double DRAG_RATIO = 4;
    boolean pulls(BasePart free, Player owner) {
        if (free.anchored) return true;
        RigidBox body = bodyOf(free);
        if (body == null || free.massless && body.assemblyBody() == body) return false;
        double own = 0;
        if (owner.character != null) for (BasePart p : ModelMethods.parts(owner.character)) if (p.characterOwner == owner) own += PartClasses.mass(p);
        return body.assemblyBody().mass > own * DRAG_RATIO;
    }

    public BasePart assemblyRoot(BasePart part) {
        return assembly(part).root;
    }

    public ArrayList<Instance> noCollisionsOf(BasePart p) {
        ArrayList<Instance> out = new ArrayList<>();
        var list = byPart.get(p);
        if (list != null) for (Link l : list) if (l instanceof NoCollision && l.enabled && l.part0 != null && l.part1 != null && l.part0.inWorld() && l.part1.inWorld() && l.inWorld()) out.add(l);
        return out;
    }

    public ArrayList<Instance> jointsOf(BasePart p) {
        ArrayList<Instance> out = new ArrayList<>();
        var list = byPart.get(p);
        if (list != null) for (Link l : list) if (l.rigid() && l.connected()) out.add(l);
        return out;
    }

    public void breakJoints(BasePart p) {
        var list = byPart.get(p);
        if (list == null) return;
        for (Link l : new ArrayList<>(list)) if (!(l instanceof Movers.Body)) l.destroy();
    }

    public void breakJoints(Instance model) {
        ArrayList<Instance> within = new ArrayList<>();
        model.descendants(within);
        for (Link l : new ArrayList<>(all)) {
            if (l instanceof Movers.Body) continue;
            if (l.parent() != null && l.parent().isDescendantOf(model)) { l.destroy(); continue; }
            BasePart a = l.part0(), b = l.part1();
            if (a != null && within.contains(a) || b != null && within.contains(b)) l.destroy();
        }
    }

    void detachModelLinks(Instance model) {
        for (Link l : new ArrayList<>(all)) if (l.parent() != null && l.parent().isDescendantOf(model)) l.destroy();
    }

    public void explodeJoints(com.roblocraft.luau.vm.LuaVector center, double radius) {
        for (Link l : new ArrayList<>(all)) {
            if (!l.rigid()) continue;
            BasePart a = l.part0(), b = l.part1();
            if (a == null || b == null) continue;
            boolean cut=false;
            for(BasePart part:new BasePart[]{a,b}){
                float[] point=part.cframe.pointToObject(center.x,center.y,center.z);
                double x=Math.max(0,Math.abs(point[0])-part.sx/2),y=Math.max(0,Math.abs(point[1])-part.sy/2),z=Math.max(0,Math.abs(point[2])-part.sz/2);
                if(x*x+y*y+z*z<=radius*radius){cut=true;break;}
            }
            if(cut)l.destroy();
        }
    }

    static double sq(double v) {
        return v * v;
    }

    static double[] faceNormal(BasePart p, int face) {
        double x = face == 4 ? 1 : face == 5 ? -1 : 0, y = face == 0 ? 1 : face == 1 ? -1 : 0, z = face == 2 ? 1 : face == 3 ? -1 : 0;
        RbxCFrame c = p.cframe;
        return new double[] {c.r00 * x + c.r01 * y + c.r02 * z, c.r10 * x + c.r11 * y + c.r12 * z, c.r20 * x + c.r21 * y + c.r22 * z};
    }

    static double faceExtent(BasePart p, double nx, double ny, double nz) {
        RbxCFrame c = p.cframe;
        return (Math.abs(c.r00 * nx + c.r10 * ny + c.r20 * nz) * p.sx + Math.abs(c.r01 * nx + c.r11 * ny + c.r21 * nz) * p.sy
                + Math.abs(c.r02 * nx + c.r12 * ny + c.r22 * nz) * p.sz) / 2;
    }

    static double faceGap(BasePart a, BasePart b, int face) {
        double[] n = faceNormal(a, face);
        double dist = (b.cframe.x - a.cframe.x) * n[0] + (b.cframe.y - a.cframe.y) * n[1] + (b.cframe.z - a.cframe.z) * n[2];
        return dist - faceExtent(a, n[0], n[1], n[2]) - faceExtent(b, n[0], n[1], n[2]);
    }

    static int faceOpposite(BasePart a, BasePart b, int face) {
        double[] n = faceNormal(a, face);
        int best = -1;
        double dot = -Math.cos(.05);
        for (int i = 0; i < 6; i++) {
            double[] o = faceNormal(b, i);
            double d = n[0] * o[0] + n[1] * o[1] + n[2] * o[2];
            if (d < dot) { dot = d; best = i; }
        }
        return best;
    }

    static boolean snapSurface(byte a, byte b) {
        return a == 1 && b == 2 || a == 2 && b == 1 || a == 5 && (b == 1 || b == 2 || b == 5) || b == 5 && (a == 1 || a == 2);
    }

    static boolean weldSurface(byte a, byte b) {
        return a == 3 || b == 3;
    }

    static boolean compatibleSurface(byte a, byte b) {
        return surfaceJoint(a,b)!=null;
    }

    static String surfaceJoint(byte a,byte b) {
        byte rotation=a>=6?a:b;
        if(rotation>=6)return rotation==6?"Rotate":rotation==7?"RotateV":"RotateP";
        if(weldSurface(a,b))return "Weld";
        if(snapSurface(a,b))return "Snap";
        return a==4||b==4?"Glue":null;
    }

    static int joinFace(BasePart a, BasePart b) {
        double best = 0.14;
        int face = -1;
        double dx = b.cframe.x - a.cframe.x, dy = b.cframe.y - a.cframe.y, dz = b.cframe.z - a.cframe.z;
        for (int i = 0; i < 6; i++) {
            double gap = faceGap(a, b, i);
            double[] n = faceNormal(a, i);
            double t = dx * n[0] + dy * n[1] + dz * n[2];
            byte sa = a.surface[i];
            int back = faceOpposite(a, b, i);
            if(back<0)continue;
            String type=surfaceJoint(sa,b.surface[back]);
            if(type==null)continue;
            double limit=type.equals("Glue")||type.startsWith("Rotate")?.05:.01;
            double[] otherNormal=faceNormal(b,back);
            double angle=type.startsWith("Rotate")?.025:limit;
            if(-(n[0]*otherNormal[0]+n[1]*otherNormal[1]+n[2]*otherNormal[2])<Math.cos(angle))continue;
            if (gap >= -limit && gap <= limit && gap < best) {
                boolean overlap=true;
                for(int tangent=0;tangent<6;tangent+=2){
                    int axis=tangent==0?4:tangent==2?0:2;
                    if(axis/2==i/2)continue;
                    double[] u=faceNormal(a,axis);
                    double distance=Math.abs(dx*u[0]+dy*u[1]+dz*u[2]);
                    double extent=faceExtent(a,u[0],u[1],u[2])+faceExtent(b,u[0],u[1],u[2]);
                    if(extent-distance<.1){overlap=false;break;}
                }
                if(overlap){best=gap;face=i;}
            }
        }
        return face;
    }

    int joinType(BasePart a, BasePart b) {
        return joinFace(a, b) >= 0 ? 1 : 0;
    }

    private ArrayList<BasePart> joiningCandidates(BasePart part) {
        double[] bounds=new QueryGeometry.Shape(part).bounds();
        double margin=Math.max(part.sx,Math.max(part.sy,part.sz))*.5+.14;
        for(int i=0;i<3;i++){bounds[i]-=margin;bounds[i+3]+=margin;}
        return new ArrayList<>(env.queries.candidates(bounds));
    }

    public void makeJoints(BasePart part) {
        if(!part.inWorld())return;
        ArrayList<Instance> parts = new ArrayList<>();
        env.workspace().descendants(parts);
        IdentityHashMap<BasePart,Integer> order=new IdentityHashMap<>();
        for(Instance i:parts)if(i instanceof BasePart p)order.put(p,order.size());
        var candidates=joiningCandidates(part);
        candidates.removeIf(p->!order.containsKey(p));
        candidates.sort(java.util.Comparator.comparingInt(order::get));
        for(BasePart other:candidates)if(other!=part&&!other.destroyed())surfaceWeld(part,other);
    }

    void surfaceWeld(BasePart a,BasePart b) {
        int face=joinFace(a,b);
        if(face<0)return;
        var existing=byPart.get(a);
        if(existing!=null)for(Link l:existing)if(!l.destroyed()&&(l.part0()==b||l.part1()==b))return;
        int opposite=faceOpposite(a,b,face);
        if(b.surface[opposite]>=6&&(a.surface[face]<6||b.sx+b.sy+b.sz>a.sx+a.sy+a.sz)){
            BasePart swap=a;a=b;b=swap;
            int index=face;face=opposite;opposite=index;
        }
        String type=surfaceJoint(a.surface[face],b.surface[opposite]);
        Joint joint=(Joint)env.create(type);
        joint.surfaceCreated=true;
        joint.part0=a;
        joint.part1=b;
        joint.active=true;
        double[] n=faceNormal(a,face);
        double half=faceExtent(a,n[0],n[1],n[2]);
        float nx=face==4?1:face==5?-1:0,ny=face==0?1:face==1?-1:0,nz=face==2?1:face==3?-1:0;
        float ux=face==0?-1:face==1?1:face==2?1:face==3?-1:0;
        float uy=0;
        float uz=face==4?-1:face==5?1:0;
        float vx=ny*uz-nz*uy,vy=nz*ux-nx*uz,vz=nx*uy-ny*ux;
        joint.c0=new RbxCFrame((float)(nx*half),(float)(ny*half),(float)(nz*half),ux,vx,nx,uy,vy,ny,uz,vz,nz);
        joint.c1=b.cframe.inverse().mul(a.cframe.mul(joint.c0));
        joint.setParent(env.service("JointsService"));
    }

    void removeSurfaceJoints(BasePart part) {
        var links=byPart.get(part);
        if(links!=null)for(Link link:new ArrayList<>(links))if(link instanceof Joint joint&&joint.surfaceCreated)joint.destroy();
    }

    void weld(BasePart a, BasePart b) {
        if (a == null || b == null) return;
        var existing = byPart.get(a);
        if (existing != null) for (Link l : existing) if (l.rigid() && l.connected() && (l.part0() == b || l.part1() == b)) return;
        Joint w = (Joint) env.create("Weld");
        w.part0 = a;
        w.part1 = b;
        w.c0 = RbxCFrame.IDENTITY;
        w.c1 = b.cframe.inverse().mul(a.cframe);
        w.setParent(a);
    }

    public void makeJoints(Instance model) {
        ArrayList<Instance> parts = new ArrayList<>();
        model.descendants(parts);
        ArrayList<BasePart> list = new ArrayList<>();
        for (Instance i : parts) if (i instanceof BasePart b) list.add(b);
        ArrayList<Instance> world = new ArrayList<>();
        env.workspace().descendants(world);
        IdentityHashMap<BasePart,Integer> order=new IdentityHashMap<>();
        for(BasePart p:list)order.put(p,order.size());
        for(Instance i:world)if(i instanceof BasePart p&&!order.containsKey(p))order.put(p,order.size());
        for(BasePart p:list){
            if(!p.inWorld())continue;
            var candidates=joiningCandidates(p);
            candidates.removeIf(o->!order.containsKey(o));
            candidates.sort(java.util.Comparator.comparingInt(order::get));
            for(BasePart o:candidates)if(o!=p)surfaceWeld(p,o);
        }
    }

    void neckBroken(Instance character) {
        if (!(character instanceof Instance)) return;
        if(character instanceof Model m&&m.dismantling)return;
        Instance h = character.findFirstChild("Humanoid", false);
        if (h instanceof Humanoid hu && hu.requiresNeck && !hu.dead) hu.setHealth(0);
    }

    public static abstract class Link extends Instance {
        BasePart part0, part1;
        boolean enabled = true;
        boolean active;
        boolean tracked;
        Link(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }
        public BasePart part0() { return part0; }
        public BasePart part1() { return part1; }
        public RbxCFrame restOffset() { return offset(); }
        boolean rigid() { return false; }
        boolean solverLink() { return !rigid(); }
        boolean joinable() { return enabled && active; }
        boolean connected() { return enabled && part0 != null && part1 != null && part0.inWorld() && part1.inWorld(); }
        boolean unbound() { return false; }
        RbxCFrame offset() { return null; }
        void moved(BasePart part, RbxCFrame next) {}
        void follow(Joints js, RbxCFrame relation) {
            boolean free0 = part0.characterOwner == null, free1 = part1.characterOwner == null;
            BasePart follower = part1;
            if (free0 != free1) {
                BasePart free = free0 ? part0 : part1, owned = free0 ? part1 : part0;
                follower = free instanceof Seat s && s.seatWeld == this || js.pulls(free, owned.characterOwner) ? owned : free;
            }
            follower.setCFrameInternal(follower == part1 ? part0.cframe.mul(relation) : part1.cframe.mul(relation.inverse()), false);
            RigidBox body = js.bodyOf(follower);
            PhysicsWorld w = js.world();
            if (body != null && !body.anchored && w != null) w.settle(body.assemblyBody());
        }
        @Override protected void remapReferences(java.util.Map<Instance, Instance> map) {
            Instance a = map.get(part0), b = map.get(part1);
            if (a instanceof BasePart p) part0 = p;
            if (b instanceof BasePart p) part1 = p;
        }
        abstract void step(Joints js, PhysicsWorld w);
        void unbind(PhysicsWorld w) {}
        void relink() {
            if (!tracked) return;
            env.joints.reindex(this);
        }
        Instance scope;

        @Override public void setParent(Instance parent) {
            super.setParent(parent);
            boolean active=inWorld();
            for(Instance p=parent;p!=null&&!active;p=p.parent())active=p.isA("JointsService");
            onWorldChanged(active);
        }

        @Override protected void onWorldChanged(boolean inWorld) {
            if (inWorld && !tracked) {
                tracked = true;
                scope = parent();
                env.joints.track(this);
            } else if (!inWorld && tracked) {
                tracked = false;
                if (name().equals("Neck") && part0 != null && part1 != null) env.joints.neckDestroyed(scope);
                env.joints.untrack(this);
            }
        }
        @Override protected void onDestroyed() {
            if (tracked) { tracked = false; env.joints.untrack(this); }
        }
    }

    static boolean ends(Joint j) {
        return j.enabled && j.part0 != null && j.part1 != null && j.part0.inWorld() && j.part1.inWorld() && !j.part0.destroyed() && !j.part1.destroyed();
    }

    public static class Joint extends Link {
        RbxCFrame c0 = RbxCFrame.IDENTITY, c1 = RbxCFrame.IDENTITY;
        FixedJoint bound;
        SolverLinks.Link link;
        RigidBox ka, kb;
        int boundRev = -1;
        boolean dirty = true;
        boolean surfaceCreated;
        double angle;

        Joint(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }

        RbxCFrame relation() {
            return c0.mul(c1.inverse());
        }

        RbxCFrame driveRelation() {
            return relation();
        }

        public RbxCFrame c0Frame() { return c0; }
        public RbxCFrame c1Frame() { return c1; }
        RbxCFrame middle() { return RbxCFrame.IDENTITY; }
        @Override boolean joinable() { return connected() && !(part0.anchored && part1.anchored); }
        @Override boolean unbound() { return !solver() && bound == null && joinable() && part0.characterOwner == null && part1.characterOwner == null; }
        @Override RbxCFrame offset() { return relation(); }
        @Override void moved(BasePart part, RbxCFrame next) {
            if (solver()) return;
            if (part == part0) { c0 = next.inverse().mul(part1.cframe).mul(c1).mul(middle().inverse()); dirty = true; changed("C0"); }
            else { c1 = next.inverse().mul(part0.cframe).mul(c0).mul(middle()); dirty = true; changed("C1"); }
        }
        void scaleOffsets(float f) {
            c0 = c0.withPosition(c0.x * f, c0.y * f, c0.z * f);
            c1 = c1.withPosition(c1.x * f, c1.y * f, c1.z * f);
            dirty = true;
            changed("C0");
            changed("C1");
        }
        boolean solver() {
            return false;
        }

        SolverLinks.Link makeSolver() {
            return null;
        }

        void pushSolver(SolverLinks.Link l) {}

        @Override boolean rigid() {
            return true;
        }

        @Override boolean solverLink() {
            return solver();
        }

        @Override void unbind(PhysicsWorld w) {
            if (w != null) {
                if (bound != null) w.releaseJoint(bound);
                if (link != null) w.removeLink(link);
            }
            bound = null;
            link = null;
            ka = kb = null;
            dirty = true;
            boundRev = -1;
        }

        @Override void step(Joints js, PhysicsWorld w) {
            boolean ok = ends(this);
            active = ok;
            if (!ok) { unbind(w); return; }
            if (part0.anchored && part1.anchored) { unbind(w); active = false; return; }
            RigidBox na = js.bodyOf(part0), nb = js.bodyOf(part1);
            if (na != null && nb != null) {
                if (w == null || na == nb) { unbind(w); return; }
                if (!js.budget()) { unbind(w); active = false; return; }
                if (solver()) {
                    if (bound != null) { w.releaseJoint(bound); bound = null; }
                    if (link == null) link = makeSolver();
                    link.a = na;
                    link.b = nb;
                    if (link.sa != na.solverBody() || link.sb != nb.solverBody() || dirty) bindSolver(js, w, na, nb);
                    pushSolver(link);
                    na.wake();
                    nb.wake();
                    return;
                }
                if (link != null) { w.removeLink(link); link = null; }
                if (bound != null && boundRev != w.jointRevision) {
                    if (!w.hasJoint(bound)) {
                        if (ka == na && kb == nb) { unbind(w); destroy(); return; }
                        w.releaseJoint(bound);
                        bound = null;
                        ka = kb = null;
                        boundRev = -1;
                    }
                    boundRev = w.jointRevision;
                }
                if (dirty && bound != null && ka == na && kb == nb && w.jointRefs(bound) <= 1) {
                    RbxCFrame rel = bodyRelation(part0, part1, relation());
                    float[] rq = rel.quaternion();
                    w.setJointRelation(bound, new Vector3d(rel.x * 0.36, rel.y * 0.36, rel.z * 0.36), new Quaterniond(rq[0], rq[1], rq[2], rq[3]));
                    dirty = false;
                    boundRev = w.jointRevision;
                    return;
                }
                if (bound == null || ka != na || kb != nb || dirty) bindWeld(js, w, na, nb);
                return;
            }
            unbind(w);
            if(w!=null&&(na!=null||nb!=null)&&part0.characterOwner==null&&part1.characterOwner==null){
                js.incomplete(na);
                js.incomplete(nb);
                return;
            }
            drive(js);
        }

        void bindSolver(Joints js, PhysicsWorld w, RigidBox na, RigidBox nb) {
            ka = na;
            kb = nb;
            dirty = false;
            link.a = na;
            link.b = nb;
            anchors(js);
            link.bind();
            w.addLink(link);
        }

        void bindWeld(Joints js, PhysicsWorld w, RigidBox na, RigidBox nb) {
            if (bound != null) { w.releaseJoint(bound); bound = null; }
            ka = na;
            kb = nb;
            boundRev = w.jointRevision;
            dirty = false;
            RbxCFrame rel = bodyRelation(part0, part1, relation());
            float[] rq = rel.quaternion();
            Vector3d off = new Vector3d(rel.x * 0.36, rel.y * 0.36, rel.z * 0.36);
            Quaterniond rot = new Quaterniond(rq[0], rq[1], rq[2], rq[3]);
            bound = w.weld(na, nb, off, rot);
            w.retainJoint(bound);
        }

        void anchors(Joints js) {
            RbxCFrame fa = part0.cframe.mul(c0), fb = part1.cframe.mul(c1);
            link.wa[0] = fa.x; link.wa[1] = fa.y; link.wa[2] = fa.z;
            link.wb[0] = fb.x; link.wb[1] = fb.y; link.wb[2] = fb.z;
            axes(fa, link.xwa, link.ywa, link.zwa);
            axes(fb, link.xwb, link.ywb, link.zwb);
        }

        void drive(Joints js) {
            if (part1 == null || part0 == null) return;
            if(env.client&&netId>0&&!(this instanceof Motor6D)&&part0.replicatedEntity!=0&&part1.replicatedEntity!=0&&part0.characterOwner==null&&part1.characterOwner==null)return;
            if (!js.budget()) return;
            follow(js, driveRelation());
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            Joint j = (Joint) copy;
            j.part0 = part0;
            j.part1 = part1;
            j.c0 = c0;
            j.c1 = c1;
            j.enabled = enabled;
        }

        @Override protected void traceExtra(java.util.function.Consumer<Object> marker) {
            if (part0 != null) marker.accept(part0.userdata(env));
            if (part1 != null) marker.accept(part1.userdata(env));
        }
    }

    static void axes(RbxCFrame c, double[] x, double[] y, double[] z) {
        x[0] = c.r00; x[1] = c.r10; x[2] = c.r20;
        y[0] = c.r01; y[1] = c.r11; y[2] = c.r21;
        z[0] = c.r02; z[1] = c.r12; z[2] = c.r22;
    }

    static final class Weld extends Joint {
        Weld(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override protected int memorySize() { return 256; }
    }

    static final class WeldConstraint extends Link {
        RbxCFrame captured, savedFrame;
        int savedState;
        boolean dirty;
        FixedJoint bound;
        RigidBox ka, kb;
        int boundRev = -1;

        WeldConstraint(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }

        @Override boolean rigid() { return true; }
        @Override boolean joinable() { return connected() && !(part0.anchored && part1.anchored); }
        @Override boolean unbound() { return bound == null && captured != null && joinable() && part0.characterOwner == null && part1.characterOwner == null; }
        @Override RbxCFrame offset() { return captured; }
        @Override void moved(BasePart part, RbxCFrame next) {
            if (captured == null) return;
            captured = part == part0 ? next.inverse().mul(part1.cframe) : part0.cframe.inverse().mul(next);
            dirty = true;
            publish();
        }
        void recapture() {
            captured = null;
            savedFrame = null;
            savedState = 0;
            dirty = true;
            tryCapture();
        }
        void tryCapture() {
            if (captured != null || !tracked || !connected()) return;
            captured = savedState == 3 && savedFrame != null ? savedFrame : part0.cframe.inverse().mul(part1.cframe);
            savedFrame = null;
            savedState = 0;
            dirty = true;
            publish();
        }
        void publish() {
            if (env.replica != null && !env.applying) env.replica.changed(this, "CapturedFrame");
        }
        void scale(float f) {
            if (captured != null) captured = captured.withPosition(captured.x * f, captured.y * f, captured.z * f);
            if (savedFrame != null) savedFrame = savedFrame.withPosition(savedFrame.x * f, savedFrame.y * f, savedFrame.z * f);
            dirty = true;
            publish();
        }
        @Override protected void onWorldChanged(boolean inWorld) {
            super.onWorldChanged(inWorld);
            if (inWorld) tryCapture();
        }

        @Override void unbind(PhysicsWorld w) {
            if (w != null && bound != null) w.releaseJoint(bound);
            bound = null;
            ka = kb = null;
            boundRev = -1;
        }

        void drive(Joints js) {
            if (captured == null) return;
            if (env.client && netId > 0 && part0.characterOwner == null && part1.characterOwner == null) return;
            if (part0.characterOwner != null && part1.characterOwner != null) return;
            if (!js.budget()) return;
            follow(js, captured);
        }

        @Override void step(Joints js, PhysicsWorld w) {
            boolean ok = connected() && !part0.destroyed() && !part1.destroyed();
            active = ok;
            if (!ok) { unbind(w); return; }
            tryCapture();
            if (part0.anchored && part1.anchored) { unbind(w); active = false; return; }
            if (w == null) { drive(js); return; }
            RigidBox na = js.bodyOf(part0), nb = js.bodyOf(part1);
            if (na == null || nb == null || na == nb) {
                unbind(w);
                if (part0.characterOwner == null && part1.characterOwner == null) { if (nb == null) js.incomplete(na); if (na == null) js.incomplete(nb); }
                else drive(js);
                return;
            }
            if (!js.budget()) { unbind(w); active = false; return; }
            if (bound != null && boundRev != w.jointRevision) {
                if (!w.hasJoint(bound)) {
                    if (ka == na && kb == nb) { unbind(w); destroy(); return; }
                    w.releaseJoint(bound);
                    bound = null;
                    ka = kb = null;
                    boundRev = -1;
                }
                boundRev = w.jointRevision;
            }
            if (captured == null) return;
            RbxCFrame between = bodyRelation(part0, part1, captured);
            float[] rq = between.quaternion();
            Vector3d rel = new Vector3d(between.x * 0.36, between.y * 0.36, between.z * 0.36);
            Quaterniond rot = new Quaterniond(rq[0], rq[1], rq[2], rq[3]);
            if (dirty && bound != null && ka == na && kb == nb && w.jointRefs(bound) <= 1) {
                w.setJointRelation(bound, rel, rot);
                dirty = false;
                boundRev = w.jointRevision;
                return;
            }
            if (bound == null || ka != na || kb != nb || dirty) {
                unbind(w);
                bound = w.weld(na, nb, rel, rot);
                w.retainJoint(bound);
                ka = na;
                kb = nb;
                boundRev = w.jointRevision;
                dirty = false;
            }
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            WeldConstraint j = (WeldConstraint) copy;
            j.part0 = part0;
            j.part1 = part1;
            j.enabled = enabled;
            j.captured = captured;
            j.savedFrame = savedFrame;
            j.savedState = savedState;
        }

        @Override protected void traceExtra(java.util.function.Consumer<Object> marker) {
            if (part0 != null) marker.accept(part0.userdata(env));
            if (part1 != null) marker.accept(part1.userdata(env));
        }
    }

    static final class NoCollision extends Link {
        RigidBox ka, kb;
        boolean applied;

        NoCollision(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }

        @Override void unbind(PhysicsWorld w) {
            if (w != null && applied && ka != null && kb != null) w.noCollide(ka, kb, false);
            applied = false;
        }

        @Override void step(Joints js, PhysicsWorld w) {
            boolean ok = enabled && part0 != null && part1 != null && part0.inWorld() && part1.inWorld() && !part0.destroyed() && !part1.destroyed();
            active = ok;
            RigidBox na = ok ? js.bodyOf(part0) : null, nb = ok ? js.bodyOf(part1) : null;
            if (!ok || w == null || na == null || nb == null) { unbind(w); ka = kb = null; return; }
            if (!js.budget()) { unbind(w); active = false; return; }
            if (!applied || ka != na || kb != nb) {
                unbind(w);
                ka = na;
                kb = nb;
                w.noCollide(na, nb, true);
                applied = true;
            }
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            NoCollision j = (NoCollision) copy;
            j.part0 = part0;
            j.part1 = part1;
            j.enabled = enabled;
        }

        @Override protected void traceExtra(java.util.function.Consumer<Object> marker) {
            if (part0 != null) marker.accept(part0.userdata(env));
            if (part1 != null) marker.accept(part1.userdata(env));
        }
    }

    public static final class Motor6D extends Joint {
        public RbxCFrame transformFrame() { return transform; }
        public void setTransformFrame(RbxCFrame cf) { if (!transform.equals(cf)) { transform = cf; dirty = true; changed("Transform"); } }
        RbxCFrame transform = RbxCFrame.IDENTITY;
        double maxVelocity, desiredAngle, currentAngle;

        Motor6D(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override void step(Joints js, PhysicsWorld w) { currentAngle = Math.atan2(transform.r10, transform.r00); super.step(js, w); }

        @Override RbxCFrame relation() {
            return c0.mul(transform).mul(c1.inverse());
        }

        @Override RbxCFrame middle() { return transform; }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            ((Motor6D) copy).transform = transform;
            ((Motor6D) copy).maxVelocity = maxVelocity;
            ((Motor6D) copy).desiredAngle = desiredAngle;
        }
    }

    static final class Motor extends Joint {
        double maxVelocity, desiredAngle, currentAngle;

        Motor(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override boolean solver() { return true; }

        @Override RbxCFrame relation() {
            float s = (float) Math.sin(angle), c = (float) Math.cos(angle);
            return c0.mul(new RbxCFrame(0, 0, 0, c, -s, 0, s, c, 0, 0, 0, 1)).mul(c1.inverse());
        }

        @Override SolverLinks.Link makeSolver() {
            return new SolverLinks.Hinge();
        }

        @Override void anchors(Joints js) {
            super.anchors(js);
            RbxCFrame fa = part0.cframe.mul(c0), fb = part1.cframe.mul(c1);
            link.xwa[0] = fa.r02; link.xwa[1] = fa.r12; link.xwa[2] = fa.r22;
            link.xwb[0] = fb.r02; link.xwb[1] = fb.r12; link.xwb[2] = fb.r22;
            link.ywa[0] = fa.r00; link.ywa[1] = fa.r10; link.ywa[2] = fa.r20;
            link.ywb[0] = fb.r00; link.ywb[1] = fb.r10; link.ywb[2] = fb.r20;
        }

        @Override void pushSolver(SolverLinks.Link l) {
            SolverLinks.Hinge h = (SolverLinks.Hinge) l;
            h.actuator = 2;
            h.targetAngle = desiredAngle;
            h.angularSpeed = maxVelocity;
            h.servoMaxTorque = 1e9;
            currentAngle = h.current;
        }

        @Override void drive(Joints js) {
            double dt = 1.0 / 20;
            double dv = desiredAngle - angle;
            double step = Math.max(-maxVelocity * dt, Math.min(maxVelocity * dt, dv));
            angle += step;
            currentAngle = angle;
            super.drive(js);
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            ((Motor) copy).maxVelocity = maxVelocity;
            ((Motor) copy).desiredAngle = desiredAngle;
        }
    }

    static class Rotate extends Joint {
        Rotate(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override boolean solver() { return true; }
        @Override SolverLinks.Link makeSolver() {
            return new SolverLinks.Hinge();
        }
        @Override void anchors(Joints js) {
            RbxCFrame fa = part0.cframe.mul(c0), fb = part1.cframe.mul(c1);
            link.wa[0] = fa.x; link.wa[1] = fa.y; link.wa[2] = fa.z;
            link.wb[0] = fb.x; link.wb[1] = fb.y; link.wb[2] = fb.z;
            link.xwa[0] = fa.r02; link.xwa[1] = fa.r12; link.xwa[2] = fa.r22;
            link.xwb[0] = fb.r02; link.xwb[1] = fb.r12; link.xwb[2] = fb.r22;
            link.ywa[0] = fa.r00; link.ywa[1] = fa.r10; link.ywa[2] = fa.r20;
            link.ywb[0] = fb.r00; link.ywb[1] = fb.r10; link.ywb[2] = fb.r20;
            link.zwa[0] = fa.r01; link.zwa[1] = fa.r11; link.zwa[2] = fa.r21;
            link.zwb[0] = fb.r01; link.zwb[1] = fb.r11; link.zwb[2] = fb.r21;
        }
    }

    static final class RotateV extends Rotate {
        RotateV(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override SolverLinks.Link makeSolver() {
            SolverLinks.Prismatic p = new SolverLinks.Prismatic();
            p.spinFree = true;
            return p;
        }
    }

    static final class RotateP extends Rotate {
        RotateP(RbxEnv env, ClassDesc cls) { super(env, cls); }
    }

    static Joint joint(Instance s) {
        return (Joint) s;
    }

    static Link linkOf(Instance s) {
        return (Link) s;
    }

    static void jointProps(ClassDesc c) {
        c.property("Part0", "BasePart", (e, s) -> ((Link) s).part0 == null ? null : ((Link) s).part0.userdata(e), (e, s, v) -> {
            Link j = (Link) s;
            boolean moved = j.part0 != v;
            j.part0 = (BasePart) v;
            j.relink();
            if (moved && !e.applying && j instanceof WeldConstraint w) w.recapture();
            s.changed("Part0");
        }, Conv.instance("BasePart"))
            .property("Part1", "BasePart", (e, s) -> ((Link) s).part1 == null ? null : ((Link) s).part1.userdata(e), (e, s, v) -> {
                Link j = (Link) s;
                boolean moved = j.part1 != v;
                j.part1 = (BasePart) v;
                j.relink();
                if (moved && !e.applying && j instanceof WeldConstraint w) w.recapture();
                s.changed("Part1");
            }, Conv.instance("BasePart"))
            .property("Enabled", "bool", (e, s) -> ((Link) s).enabled, (e, s, v) -> {
                Link j = (Link) s;
                boolean was = j.enabled;
                j.enabled = (Boolean) v;
                e.joints.dirty();
                s.changed("Enabled");
                if (j instanceof Joint jj) jj.dirty = true;
                if (j instanceof WeldConstraint w) { w.boundRev = -1; if (!was && j.enabled && !e.applying) w.recapture(); }
                if (!j.enabled) j.active = false;
            }, Conv.BOOL)
            .readonly("Active", "bool", (e, s) -> {
                Link j = (Link) s;
                return j.active || (j.enabled && j.part0 != null && j.part1 != null && j.part0.inWorld() && j.part1.inWorld() && !(j.part0.anchored && j.part1.anchored));
            });
    }

    static void c01(ClassDesc c) {
        c.property("C0", "CFrame", (e, s) -> joint(s).c0.toLua(), (e, s, v) -> {
            joint(s).c0 = (RbxCFrame) v;
            joint(s).dirty = true;
            s.changed("C0");
        }, PartClasses.CFRAME).property("C1", "CFrame", (e, s) -> joint(s).c1.toLua(), (e, s, v) -> {
            joint(s).c1 = (RbxCFrame) v;
            joint(s).dirty = true;
            s.changed("C1");
        }, PartClasses.CFRAME);
    }

    public static final class Mesh extends Instance {
        public String meshId2() { return meshId; }
        public String textureId2() { return textureId; }
        public LuaVector scale2() { return scale; }
        public LuaVector offset2() { return offset; }
        public LuaVector vertexColor2() { return vertexColor; }
        public String meshType2() { return meshType; }
        String meshId = "", textureId = "";
        LuaVector scale = new LuaVector(1, 1, 1), offset = new LuaVector(0, 0, 0), vertexColor = new LuaVector(1, 1, 1);
        String meshType = "Head";
        Mesh(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override protected int memorySize() { return 256; }
        @Override protected void copyPropertiesTo(Instance copy) { Mesh m = (Mesh) copy; m.meshId = meshId; m.textureId = textureId; m.scale = scale; m.offset = offset; m.vertexColor = vertexColor; m.meshType = meshType; }
    }

    static void meshProps(ClassDesc c) {
        c.property("Scale", "Vector3", (e, s) -> ((Mesh) s).scale, (e, s, v) -> { ((Mesh) s).scale = (LuaVector) v; s.changed("Scale"); }, Conv.VECTOR3)
            .property("Offset", "Vector3", (e, s) -> ((Mesh) s).offset, (e, s, v) -> { ((Mesh) s).offset = (LuaVector) v; s.changed("Offset"); }, Conv.VECTOR3)
            .property("VertexColor", "Vector3", (e, s) -> ((Mesh) s).vertexColor, (e, s, v) -> { ((Mesh) s).vertexColor = (LuaVector) v; s.changed("VertexColor"); }, Conv.VECTOR3);
    }

    static void register(RbxEnv env, ClassDesc inst) {
        env.register(new ClassDesc("JointsService",inst,false,true,e->new Instance(e,e.cls("JointsService"))));
        ClassDesc dataMesh = env.register(new ClassDesc("DataModelMesh", inst, false, false, null));
        meshProps(dataMesh);
        ClassDesc fileMesh = env.register(new ClassDesc("FileMesh", dataMesh, true, false, e -> { Mesh m=new Mesh(e,e.cls("FileMesh"));m.meshType="FileMesh";return m; }));
        fileMesh.property("MeshId", "string", (e, s) -> ((Mesh) s).meshId, (e, s, v) -> { ((Mesh) s).meshId = (String) v; s.changed("MeshId"); }, Conv.STRING)
            .property("TextureId", "string", (e, s) -> ((Mesh) s).textureId, (e, s, v) -> { ((Mesh) s).textureId = (String) v; s.changed("TextureId"); }, Conv.STRING);
        ClassDesc mesh = env.register(new ClassDesc("SpecialMesh", fileMesh, true, false, e -> new Mesh(e, e.cls("SpecialMesh"))));
        mesh.property("MeshType", "MeshType", (e, s) -> RbxEnumItem.get("MeshType", ((Mesh) s).meshType).toLua(), (e, s, v) -> { ((Mesh) s).meshType = ((RbxEnumItem) v).name; s.changed("MeshType"); }, PartClasses.enumConv("MeshType"));
        ClassDesc block = env.register(new ClassDesc("BlockMesh", dataMesh, true, false, e -> {
            Mesh m = new Mesh(e, e.cls("BlockMesh"));
            m.meshType = "Brick";
            m.name = "Mesh";
            return m;
        }));
        ClassDesc cylinder = env.register(new ClassDesc("CylinderMesh", dataMesh, true, false, e -> {
            Mesh m = new Mesh(e, e.cls("CylinderMesh"));
            m.meshType = "CylinderY";
            m.name = "Mesh";
            return m;
        }));
        Constraints.register(env, inst);
        ClassDesc ji = env.register(new ClassDesc("JointInstance", inst, false, false, e -> null));
        jointProps(ji);
        c01(ji);
        ClassDesc dyn = env.register(new ClassDesc("DynamicRotate", ji, false, false, null));
        dyn.property("BaseAngle", "float", (e, s) -> {
            Object v = s.gen.get("BaseAngle");
            return v == null ? 0.0 : ApiCompat.single(v);
        }, (e, s, v) -> {
            s.gen.put("BaseAngle", v);
            s.changed("BaseAngle");
        }, Conv.NUMBER);
        ClassDesc msji = env.register(new ClassDesc("ManualSurfaceJointInstance", ji, false, false, null));
        env.register(new ClassDesc("ManualGlue", msji, true, false, e -> new Weld(e, e.cls("ManualGlue"))));
        env.register(new ClassDesc("VelocityMotor", ji, true, false, e -> new Weld(e, e.cls("VelocityMotor"))));
        ClassDesc weld = env.register(new ClassDesc("Weld", ji, true, false, e -> new Weld(e, e.cls("Weld"))));
        env.register(new ClassDesc("ManualWeld", ji, true, false, e -> new Weld(e, e.cls("ManualWeld"))));
        env.register(new ClassDesc("Snap", ji, true, false, e -> new Weld(e, e.cls("Snap"))));
        env.register(new ClassDesc("Glue", ji, true, false, e -> new Weld(e, e.cls("Glue"))));
        ClassDesc m6 = env.register(new ClassDesc("Motor6D", ji, true, false, e -> new Motor6D(e, e.cls("Motor6D"))));
        m6.property("Transform", "CFrame", (e, s) -> ((Motor6D) s).transform.toLua(), (e, s, v) -> {
            Motor6D m = (Motor6D) s;
            m.transform = (RbxCFrame) v;
            m.dirty = true;
            s.changed("Transform");
        }, PartClasses.CFRAME)
            .property("MaxVelocity", "float", (e, s) -> ((Motor6D) s).maxVelocity, (e, s, v) -> {
                ((Motor6D) s).maxVelocity = (Double) v;
                s.changed("MaxVelocity");
            }, Conv.NUMBER)
            .property("DesiredAngle", "float", (e, s) -> ((Motor6D) s).desiredAngle, (e, s, v) -> {
                ((Motor6D) s).desiredAngle = (Double) v;
                s.changed("DesiredAngle");
            }, Conv.NUMBER)
            .readonly("CurrentAngle", "float", (e, s) -> ((Motor6D) s).currentAngle)
            .method("SetDesiredAngle", (e, s, a) -> {
                ((Motor6D) s).desiredAngle = a.number(1);
                s.changed("DesiredAngle");
                return 0;
            });
        ClassDesc motor = env.register(new ClassDesc("Motor", ji, true, false, e -> new Motor(e, e.cls("Motor"))));
        motor.property("MaxVelocity", "float", (e, s) -> ((Motor) s).maxVelocity, (e, s, v) -> {
            ((Motor) s).maxVelocity = (Double) v;
            s.changed("MaxVelocity");
        }, Conv.NUMBER)
            .property("DesiredAngle", "float", (e, s) -> ((Motor) s).desiredAngle, (e, s, v) -> {
                ((Motor) s).desiredAngle = (Double) v;
                s.changed("DesiredAngle");
            }, Conv.NUMBER)
            .readonly("CurrentAngle", "float", (e, s) -> ((Motor) s).currentAngle)
            .method("SetDesiredAngle", (e, s, a) -> {
                ((Motor) s).desiredAngle = a.number(1);
                s.changed("DesiredAngle");
                return 0;
            });
        env.register(new ClassDesc("Rotate", env.cls("DynamicRotate"), true, false, e -> new Rotate(e, e.cls("Rotate"))));
        env.register(new ClassDesc("RotateP", env.cls("DynamicRotate"), true, false, e -> new RotateP(e, e.cls("RotateP"))));
        env.register(new ClassDesc("RotateV", env.cls("DynamicRotate"), true, false, e -> new RotateV(e, e.cls("RotateV"))));
        ClassDesc wc = env.register(new ClassDesc("WeldConstraint", inst, true, false, e -> new WeldConstraint(e, e.cls("WeldConstraint"))));
        jointProps(wc);
        wc.members.put("Part0Internal", new ClassDesc.Property("Part0Internal", "BasePart", (e, s) -> ((Link) s).part0 == null ? null : ((Link) s).part0.userdata(e), (e, s, v) -> { WeldConstraint w = (WeldConstraint) s; w.part0 = (BasePart) v; w.relink(); w.tryCapture(); }, Conv.instance("BasePart"), false, false));
        wc.members.put("Part1Internal", new ClassDesc.Property("Part1Internal", "BasePart", (e, s) -> ((Link) s).part1 == null ? null : ((Link) s).part1.userdata(e), (e, s, v) -> { WeldConstraint w = (WeldConstraint) s; w.part1 = (BasePart) v; w.relink(); w.tryCapture(); }, Conv.instance("BasePart"), false, false));
        wc.members.put("CFrame0", new ClassDesc.Property("CFrame0", "CFrame", (e, s) -> { WeldConstraint w = (WeldConstraint) s; RbxCFrame f = w.captured != null ? w.captured : w.savedFrame; return (f == null ? RbxCFrame.IDENTITY : f).toLua(); }, (e, s, v) -> ((WeldConstraint) s).savedFrame = (RbxCFrame) v, PartClasses.CFRAME, false, false));
        wc.members.put("State", new ClassDesc.Property("State", "int", (e, s) -> (double) ((WeldConstraint) s).savedState, (e, s, v) -> { WeldConstraint w = (WeldConstraint) s; w.savedState = ((Number) v).intValue(); if ((w.savedState & 1) == 0) w.enabled = false; }, Conv.INT, false, false));
        wc.members.put("CapturedFrame", new ClassDesc.Property("CapturedFrame", "CFrame", (e, s) -> { RbxCFrame f = ((WeldConstraint) s).captured; return f == null ? null : f.toLua(); }, (e, s, v) -> { WeldConstraint w = (WeldConstraint) s; if (e.applying) { w.captured = (RbxCFrame) v; w.dirty = true; } }, (e, p, v) -> v == null ? null : RbxCFrame.from(v), false, true));
        ClassDesc nc = env.register(new ClassDesc("NoCollisionConstraint", inst, true, false, e -> new NoCollision(e, e.cls("NoCollisionConstraint"))));
        jointProps(nc);
        Movers.register(env, inst);
    }
}
