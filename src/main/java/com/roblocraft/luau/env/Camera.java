package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxRay;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;

public final class Camera extends Instance {
    public RbxCFrame cframe = new RbxCFrame(0f, 20f, 20f, 1f, 0f, -0f, -0f, 0.707106829f, 0.707106829f, 0f, -0.707106829f, 0.707106829f);
    public RbxCFrame focus = new RbxCFrame(0f, 0f, -5f);
    public double fov = 70;
    public String cameraType = "Fixed";
    public Instance subject;
    public double nearZ = -0.5;
    public boolean fovSet;

    Camera(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    void poke() {
        if (env.view != null && env.game.workspace != null && env.game.workspace.current == this) env.view.camera(this);
    }

    public BasePart subjectPart() {
        if (subject instanceof BasePart b) return b;
        if (subject instanceof Humanoid humanoid && humanoid.parent != null) {
            Instance root = humanoid.parent.findFirstChild("HumanoidRootPart", false);
            if (root instanceof BasePart body) return body;
        }
        if (subject instanceof Model model && model.primaryPart instanceof BasePart part) return part;
        return null;
    }

    public double[] focusPoint() {
        if (subject instanceof Humanoid humanoid && humanoid.parent != null) {
            BasePart root = subjectPart();
            if (humanoid.dead || "Dead".equals(humanoid.state)) {
                BasePart fallen = humanoid.parent.findFirstChild("Head", false) instanceof BasePart head ? head : root;
                if (fallen != null) return new double[] {fallen.cframe.x, fallen.cframe.y, fallen.cframe.z};
            } else if (root != null) {
                float height = 1.5f;
                if ("R15".equals(humanoid.rigTypeName())) height = Boolean.FALSE.equals(humanoid.gen.getOrDefault("AutomaticScalingEnabled", true)) ? 2 : 1.5f + (root.sy - 2) / 2;
                float[] offset = humanoid.cameraOffset();
                float[] w = offset == null ? root.cframe.pointToWorld(0, height, 0) : root.cframe.pointToWorld(offset[0], height + offset[1], offset[2]);
                return new double[] {w[0], w[1], w[2]};
            }
        }
        if (subject instanceof BasePart b) return new double[] {b.cframe.x, b.cframe.y, b.cframe.z};
        if (subject instanceof Humanoid) {
            BasePart body = subjectPart();
            return body == null ? null : new double[] {body.cframe.x, body.cframe.y, body.cframe.z};
        }
        if (subject instanceof Model model) {
            ArrayList<Instance> kids = new ArrayList<>();
            kids.add(model);
            model.descendants(kids);
            double x = 0, y = 0, z = 0;
            int n = 0;
            for (Instance i : kids) if (i instanceof BasePart b) {
                x += b.cframe.x;
                y += b.cframe.y;
                z += b.cframe.z;
                n++;
            }
            if (n > 0) return new double[] {x / n, y / n, z / n};
        }
        BasePart body = subjectPart();
        return body == null ? null : new double[] {body.cframe.x, body.cframe.y, body.cframe.z};
    }

    public int fillSubjectEntities(int[] dest) {
        if (subject == null || dest == null || dest.length == 0) return 0;
        if (subject instanceof BasePart part) return putEntity(dest, 0, part);
        Instance root = null;
        if (subject instanceof Humanoid humanoid && humanoid.parent instanceof Model model && !(model instanceof Workspace)) root = model;
        else if (subject instanceof Model model && !(model instanceof Workspace)) root = model;
        int n = putEntity(dest, 0, subjectPart());
        if (root == null) return n;
        ArrayList<Instance> stack = new ArrayList<>();
        stack.add(root);
        int steps = 0;
        while (!stack.isEmpty() && n < dest.length && steps < 32768) {
            Instance node = stack.remove(stack.size() - 1);
            steps++;
            int count = node.children.size();
            for (int i = 0; i < count && n < dest.length; i++) {
                Instance child = node.children.get(i);
                if (child instanceof BasePart part) n = putEntity(dest, n, part);
                if (n < dest.length) stack.add(child);
            }
        }
        return n;
    }

    private static int putEntity(int[] dest, int n, BasePart part) {
        if (part == null || n >= dest.length) return n;
        int id = part.mcEntityId();
        if (id == 0 || n > 0 && id == dest[0]) return n;
        dest[n] = id;
        return n + 1;
    }

    public RbxVector2 viewport() {
        if (env.view != null && env.game.workspace.current == this) return env.view.viewport();
        return new RbxVector2(1f, 1f);
    }

    public RbxRay viewportRay(double x, double y) {
        RbxVector2 vp = viewport();
        double vw = Math.max(1, vp.x), vh = Math.max(1, vp.y);
        double tan = Math.tan(Math.toRadians(fov) * 0.5);
        double aspect = vw / vh;
        double ndcX = x / vw * 2 - 1;
        double ndcY = 1 - y / vh * 2;
        double rx = cframe.r00, ry = cframe.r10, rz = cframe.r20;
        double ux = cframe.r01, uy = cframe.r11, uz = cframe.r21;
        double lx = -cframe.r02, ly = -cframe.r12, lz = -cframe.r22;
        double dx = rx * ndcX * tan * aspect + ux * ndcY * tan + lx;
        double dy = ry * ndcX * tan * aspect + uy * ndcY * tan + ly;
        double dz = rz * ndcX * tan * aspect + uz * ndcY * tan + lz;
        double m = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (m < 1e-8) m = 1;
        return new RbxRay(new LuaVector(cframe.x, cframe.y, cframe.z), new LuaVector((float) (dx / m), (float) (dy / m), (float) (dz / m)));
    }

    public double[] project(LuaVector point) {
        double dx = point.x - cframe.x, dy = point.y - cframe.y, dz = point.z - cframe.z;
        double depth = -(dx * cframe.r02 + dy * cframe.r12 + dz * cframe.r22);
        double right = dx * cframe.r00 + dy * cframe.r10 + dz * cframe.r20;
        double up = dx * cframe.r01 + dy * cframe.r11 + dz * cframe.r21;
        RbxVector2 vp = viewport();
        double vw = Math.max(1, vp.x), vh = Math.max(1, vp.y);
        double tan = Math.tan(Math.toRadians(fov) * 0.5);
        double aspect = vw / vh;
        double ndcX = depth == 0 ? 0 : right / (depth * tan * aspect);
        double ndcY = depth == 0 ? 0 : up / (depth * tan);
        double sx = (ndcX + 1) * 0.5 * vw;
        double sy = (1 - ndcY) * 0.5 * vh;
        boolean on = depth > 0 && sx >= 0 && sy >= 0 && sx <= vw && sy <= vh;
        return new double[] {sx, sy, depth, on ? 1 : 0};
    }

    public LuaTable obscuring(Object points, Object ignoreList) {
        LuaTable out = new LuaTable(env.L, 0, 0);
        LuaTable ignore = ignoreList instanceof LuaTable table ? table : null;
        ArrayList<LuaVector> casts = new ArrayList<>();
        collectPoints(points, casts);
        if (casts.isEmpty()) return out;
        ArrayList<Instance> parts = new ArrayList<>();
        env.game.workspace.descendants(parts);
        LuaVector origin = new LuaVector(cframe.x, cframe.y, cframe.z);
        int n = 1;
        for (Instance i : parts) {
            if (!(i instanceof BasePart b)) continue;
            if (ignore != null && ignored(ignore, i)) continue;
            for (LuaVector point : casts) {
                if (!hits(b, origin, point)) continue;
                out.setnum(env.L, n++, i.userdata(env));
                break;
            }
        }
        return out;
    }

    static void collectPoints(Object points, ArrayList<LuaVector> out) {
        if (points instanceof LuaVector vec) {
            out.add(vec);
            return;
        }
        if (points instanceof com.roblocraft.luau.vm.Userdata u && u.data instanceof LuaVector vec) {
            out.add(vec);
            return;
        }
        if (!(points instanceof LuaTable t)) return;
        Object[] kv = new Object[2];
        for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) addPoint(kv[1], out);
    }

    static void addPoint(Object v, ArrayList<LuaVector> out) {
        if (v instanceof LuaVector vec) out.add(vec);
        else if (v instanceof com.roblocraft.luau.vm.Userdata u && u.data instanceof LuaVector vec) out.add(vec);
    }

    public static String face(BasePart b, float x, float y, float z) {
        float[] p = b.cframe.pointToObject(x, y, z);
        float ax = Math.abs(p[0]) / Math.max(1e-4f, b.sx * 0.5f);
        float ay = Math.abs(p[1]) / Math.max(1e-4f, b.sy * 0.5f);
        float az = Math.abs(p[2]) / Math.max(1e-4f, b.sz * 0.5f);
        if (ax >= ay && ax >= az) return p[0] >= 0 ? "Right" : "Left";
        if (ay >= az) return p[1] >= 0 ? "Top" : "Bottom";
        return p[2] >= 0 ? "Back" : "Front";
    }

    static boolean ignored(LuaTable t, Instance i) {
        Object[] kv = new Object[2];
        for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
            Instance g = Instance.from(kv[1]);
            if (g != null && (g == i || i.isDescendantOf(g))) return true;
        }
        return false;
    }

    public static boolean hits(BasePart b, LuaVector a, LuaVector c) {
        return !Float.isNaN(hitFraction(b,a,c));
    }

    public static float hitFraction(BasePart b,LuaVector a,LuaVector c) {
        float box=boxFraction(b,a,c);
        if(Float.isNaN(box))return box;
        PartHulls.Set hulls=PartHulls.of(b);
        return hulls==null?box:PartHulls.fraction(b,hulls,a,c);
    }

    private static float boxFraction(BasePart b,LuaVector a,LuaVector c) {
        float hx = b.sx * 0.5f, hy = b.sy * 0.5f, hz = b.sz * 0.5f;
        float[] p = b.cframe.pointToObject(a.x, a.y, a.z);
        float[] q = b.cframe.pointToObject(c.x, c.y, c.z);
        float dx = q[0] - p[0], dy = q[1] - p[1], dz = q[2] - p[2];
        float tmin = 0f, tmax = 1f;
        float[] o = {p[0], p[1], p[2]}, d = {dx, dy, dz}, h = {hx, hy, hz};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(d[axis]) < 1e-8f) {
                if (o[axis] < -h[axis] || o[axis] > h[axis]) return Float.NaN;
                continue;
            }
            float t1 = (-h[axis] - o[axis]) / d[axis];
            float t2 = (h[axis] - o[axis]) / d[axis];
            if (t1 > t2) {
                float s = t1;
                t1 = t2;
                t2 = s;
            }
            tmin = Math.max(tmin, t1);
            tmax = Math.min(tmax, t2);
            if (tmin > tmax) return Float.NaN;
        }
        return tmax >= 0 && tmin <= 1?tmin:Float.NaN;
    }

    @Override
    protected int memorySize() {
        return 768;
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        Camera c = (Camera) copy;
        c.cframe = cframe;
        c.focus = focus;
        c.fov = fov;
        c.cameraType = cameraType;
        c.subject = subject;
        c.nearZ = nearZ;
        c.fovSet = fovSet;
    }

    @Override
    protected void remapReferences(java.util.Map<Instance, Instance> map) {
        Instance mapped = map.get(subject);
        if (mapped != null) subject = mapped;
    }
}
