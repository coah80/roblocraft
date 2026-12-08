package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.physics.PhysicsWorld;
import com.roblocraft.physics.RigidBox;
import com.roblocraft.physics.SolverLinks;
import java.util.IdentityHashMap;

final class Constraints {
    private Constraints() {}

    static abstract class Cn extends Joints.Link {
        FxInstance att0, att1;
        RbxBrickColor color;
        boolean visible;
        SolverLinks.Link link;
        RigidBox ka, kb;
        int boundRev = -1;
        long boundMoves;
        boolean poked = true;

        Cn(RbxEnv env, ClassDesc cls) {
            super(env, cls);
            color = colorOf(cls.name);
        }

        void write(RbxEnv env, ClassDesc.Property property, Object value) {
            if (value != null && property.getter != null && value.equals(property.getter.get(env, this))) return;
            property.setter.set(env, this, value);
            poked = true;
        }

        static RbxBrickColor colorOf(String className) {
            return switch (className) {
                case "BallSocketConstraint", "HingeConstraint", "PrismaticConstraint", "CylindricalConstraint", "UniversalConstraint" -> RbxBrickColor.byName("New Yeller");
                case "SpringConstraint", "TorsionSpringConstraint" -> RbxBrickColor.byName("Lemon metalic");
                case "RodConstraint", "LinearVelocity" -> RbxBrickColor.byName("Black");
                case "RopeConstraint" -> RbxBrickColor.byName("Earth orange");
                case "AlignPosition", "PlaneConstraint", "Plane", "RigidConstraint" -> RbxBrickColor.byName("Medium stone grey");
                case "VectorForce", "Torque", "AngularVelocity", "LineForce", "AlignOrientation", "AnimationConstraint" -> RbxBrickColor.byName("Bright blue");
                default -> RbxBrickColor.byNumber(21);
            };
        }

        boolean single() { return false; }

        abstract SolverLinks.Link create();

        abstract void push(SolverLinks.Link l, double dt);

        BasePart partOf(FxInstance a) {
            return a == null ? null : a.part();
        }

        boolean terrainOf(FxInstance a) {
            return a != null && a.part() == null && a.parent() != null && a.parent().isA("Terrain");
        }

        void fill(SolverLinks.Link l, FxInstance a, boolean first, RigidBox body) {
            RbxCFrame w = a.worldFrame();
            double[] pos = first ? l.wa : l.wb;
            double[] x = first ? l.xwa : l.xwb, y = first ? l.ywa : l.ywb, z = first ? l.zwa : l.zwb;
            pos[0] = w.x;
            pos[1] = w.y;
            pos[2] = w.z;
            x[0] = w.r00; x[1] = w.r10; x[2] = w.r20;
            y[0] = w.r01; y[1] = w.r11; y[2] = w.r21;
            z[0] = w.r02; z[1] = w.r12; z[2] = w.r22;
            if (first) l.a = body;
            else l.b = body;
        }

        @Override void unbind(PhysicsWorld w) {
            if (w != null && link != null) w.removeLink(link);
            link = null;
            ka = kb = null;
            boundRev = -1;
        }

        @Override void step(Joints js, PhysicsWorld w) {
            active = enabled && att0 != null && !att0.destroyed() && (att1 != null && !att1.destroyed() || single()) && inWorld();
            if (!active || w == null) { unbind(w); return; }
            if (!js.budget()) { unbind(w); active = false; return; }
            BasePart pa = partOf(att0), pb = partOf(att1);
            RigidBox na = js.bodyOf(pa), nb = js.bodyOf(pb);
            if (pa != null && na == null || pb != null && nb == null) { unbind(w); active = false; return; }
            if (na == null && pa != null) { unbind(w); active = false; return; }
            if (na == null && !terrainOf(att0) && pa == null) { unbind(w); active = false; return; }
            if (att1 != null && nb == null && !terrainOf(att1) && pb == null) { unbind(w); active = false; return; }
            RigidBox sna = na == null ? null : na.solverBody(), snb = nb == null ? null : nb.solverBody();
            if (link == null) link = create();
            link.a = na;
            link.b = nb;
            long moves = att0.revision + (pa == null ? 0 : pa.scriptMoves) + (att1 == null ? 0 : att1.revision) + (pb == null ? 0 : pb.scriptMoves);
            if (boundRev < 0 || boundMoves != moves || link.sa != sna || link.sb != snb) {
                fill(link, att0, true, na);
                if (att1 != null) fill(link, att1, false, nb);
                link.bind();
                w.addLink(link);
                boundRev = 0;
                boundMoves = moves;
            }
            push(link, 0.05);
            link.sleepable = true;
            if (poked) {
                poked = false;
                if (na != null) na.wake();
                if (nb != null) nb.wake();
            }
            active = link.sa != null || link.sb != null || att1 == null;
        }

        void render(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out) {}

        int colorRgb() {
            return color.color.toRgbInt();
        }

        void beamEntry(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out, int kind, double thickness, double radius, int coils) {
            if (att0 == null || !inWorld() || destroyed()) return;
            var a = att0.worldFrame();
            double x1 = 0, y1 = 0, z1 = 0;
            if (att1 != null) {
                var b = att1.worldFrame();
                x1 = b.x;
                y1 = b.y;
                z1 = b.z;
            }
            out.add(new com.roblocraft.luau.mc.LuauConstraintPayload.Entry(kind, a.x * 0.36, a.y * 0.36, a.z * 0.36, x1 * 0.36, y1 * 0.36, z1 * 0.36,
                thickness * 0.36, colorRgb(), radius * 0.36, coils));
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            Cn c = (Cn) copy;
            c.att0 = att0;
            c.att1 = att1;
            c.color = color;
            c.visible = visible;
            c.enabled = enabled;
        }

        @Override protected void remapReferences(java.util.Map<Instance, Instance> map) {
            Instance a = map.get(att0);
            Instance b = map.get(att1);
            if (a instanceof FxInstance f) att0 = f;
            if (b instanceof FxInstance f) att1 = f;
        }

        @Override protected void traceExtra(java.util.function.Consumer<Object> marker) {
            if (att0 != null) marker.accept(att0.userdata(env));
            if (att1 != null) marker.accept(att1.userdata(env));
        }
    }

    static Cn cn(Instance s) { return (Cn) s; }

    static Object genGet(Instance s, String name) { return s.gen.get(name); }

    static void genPut(Instance s, String name, Object v) { s.gen.put(name, v); }

    static Object ref(RbxEnv e, Object stored) {
        return stored instanceof Instance i ? i.userdata(e) : stored;
    }

    static void shared(ClassDesc c) {
        c.property("Attachment0", "Attachment", (e, s) -> s instanceof Cn cn ? cn.att0 == null ? null : cn.att0.userdata(e) : ref(e, genGet(s, "Attachment0")), (e, s, v) -> {
            if (s instanceof Cn cn) {
                cn.att0 = (FxInstance) v;
                cn.relink();
                cn.boundRev = -1;
            } else genPut(s, "Attachment0", v);
            s.changed("Attachment0");
        }, Conv.instance("Attachment"))
            .property("Attachment1", "Attachment", (e, s) -> s instanceof Cn cn ? cn.att1 == null ? null : cn.att1.userdata(e) : ref(e, genGet(s, "Attachment1")), (e, s, v) -> {
                if (s instanceof Cn cn) {
                    cn.att1 = (FxInstance) v;
                    cn.relink();
                    cn.boundRev = -1;
                } else genPut(s, "Attachment1", v);
                s.changed("Attachment1");
            }, Conv.instance("Attachment"))
            .property("Color", "BrickColor", (e, s) -> s instanceof Cn cn ? cn.color.toLua() : (genGet(s, "Color") == null ? Cn.colorOf(s.cls.name).toLua() : genGet(s, "Color")), (e, s, v) -> {
                if (s instanceof Cn cn) cn.color = (RbxBrickColor) v;
                else genPut(s, "Color", v);
                s.changed("Color");
            }, PartClasses.BRICKCOLOR)
            .property("Visible", "bool", (e, s) -> s instanceof Cn cn ? cn.visible : Boolean.TRUE.equals(genGet(s, "Visible")), (e, s, v) -> {
                if (s instanceof Cn cn) cn.visible = (Boolean) v;
                else genPut(s, "Visible", v);
                s.changed("Visible");
            }, Conv.BOOL)
            .property("Enabled", "bool", (e, s) -> s instanceof Cn cn ? cn.enabled : !Boolean.FALSE.equals(genGet(s, "Enabled")), (e, s, v) -> {
                if (s instanceof Cn cn) {
                    cn.enabled = (Boolean) v;
                    cn.boundRev = -1;
                } else genPut(s, "Enabled", v);
                s.changed("Enabled");
            }, Conv.BOOL)
            .readonly("Active", "bool", (e, s) -> s instanceof Cn cn ? cn.active : Boolean.TRUE.equals(genGet(s, "Active")));
    }

    static LuaVector worldAxis(Cn c) {
        if (c.att0 == null) return new LuaVector(1, 0, 0);
        RbxCFrame w = c.att0.worldFrame();
        return new LuaVector(w.r00, w.r10, w.r20);
    }

    static double span(Cn c) {
        if (c.att0 == null || c.att1 == null) return 0;
        RbxCFrame a = c.att0.worldFrame(), b = c.att1.worldFrame();
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    static double live(Cn c) { return c.inWorld() && c.att0 != null && c.att1 != null ? span(c) : 0; }

    static double slide(Cn c) {
        if (!c.inWorld() || c.att0 == null || c.att1 == null) return 0;
        RbxCFrame a = c.att0.worldFrame(), b = c.att1.worldFrame();
        return (b.x - a.x) * a.r00 + (b.y - a.y) * a.r10 + (b.z - a.z) * a.r20;
    }

    static LuaVector worldDir(Cn c) {
        if (c.att0 == null || c.att1 == null) return new LuaVector(0, 0, 0);
        RbxCFrame a = c.att0.worldFrame(), b = c.att1.worldFrame();
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z, n = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (n < 1e-8) return new LuaVector(0, 0, 0);
        return new LuaVector(dx / n, dy / n, dz / n);
    }

    static ClassDesc num(ClassDesc c, String name, Get g, Set s) {
        return c.property(name, "float", (e, i) -> (double) (float) g.get(cn(i)), (e, i, v) -> {
            if (g.get(cn(i)) == (Double) v) return;
            s.set(cn(i), (Double) v);
            i.changed(name);
        }, Conv.NUMBER);
    }

    static ClassDesc boolP(ClassDesc c, String name, GetB g, SetB s) {
        return c.property(name, "bool", (e, i) -> g.get(cn(i)), (e, i, v) -> {
            if (g.get(cn(i)) == (Boolean) v) return;
            s.set(cn(i), (Boolean) v);
            i.changed(name);
        }, Conv.BOOL);
    }

    interface Get { double get(Cn c); }
    interface Set { void set(Cn c, double v); }
    interface GetB { boolean get(Cn c); }
    interface SetB { void set(Cn c, boolean v); }

    static final class Ball extends Cn {
        boolean limits, twistLimits;
        double upperAngle = 45, twistLower = -45, twistUpper = 45, restitution, maxFrictionTorque, radius = 0.15;

        Ball(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.BallSocket(); }

        @Override void render(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out) {
            if (visible) beamEntry(out, 4, radius, 0, 0);
        }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.BallSocket b = (SolverLinks.BallSocket) l;
            b.limits = limits;
            b.twistLimits = limits && twistLimits;
            b.upperAngle = Math.toRadians(upperAngle);
            b.twistLower = Math.toRadians(twistLower);
            b.twistUpper = Math.toRadians(twistUpper);
            b.restitution = restitution;
            b.maxFrictionTorque = maxFrictionTorque;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Ball b = (Ball) copy;
            b.limits = limits;
            b.twistLimits = twistLimits;
            b.upperAngle = upperAngle;
            b.twistLower = twistLower;
            b.twistUpper = twistUpper;
            b.restitution = restitution;
            b.maxFrictionTorque = maxFrictionTorque;
            b.radius = radius;
        }
    }

    static final class Hinge extends Cn {
        String actuator = "None";
        double angularVelocity, motorMaxTorque = 0, motorMaxAcceleration = 500000, angularSpeed = 0;
        double servoMaxTorque = 0, targetAngle, responsiveness = 45;
        boolean limits, useResponsiveness, softlock;
        double lowerAngle = -45, upperAngle = 45, restitution, radius = 0.15;
        double current;

        Hinge(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.Hinge(); }

        @Override void render(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out) {
            if (visible) beamEntry(out, 3, radius, 0, 0);
        }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.Hinge h = (SolverLinks.Hinge) l;
            h.actuator = actuator.equals("Motor") ? 1 : actuator.equals("Servo") ? 2 : 0;
            h.angularVelocity = angularVelocity;
            h.motorMaxTorque = motorMaxTorque;
            h.motorMaxAcceleration = motorMaxAcceleration;
            h.servoMaxTorque = servoMaxTorque;
            h.angularSpeed = angularSpeed;
            h.targetAngle = Math.toRadians(targetAngle);
            h.limits = limits;
            h.lowerAngle = Math.toRadians(lowerAngle);
            h.upperAngle = Math.toRadians(upperAngle);
            h.restitution = restitution;
            h.responsiveness = responsiveness;
            h.useResponsiveness = useResponsiveness;
            h.softlock = softlock;
            current = Math.toDegrees(h.current);
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Hinge h = (Hinge) copy;
            h.actuator = actuator;
            h.angularVelocity = angularVelocity;
            h.motorMaxTorque = motorMaxTorque;
            h.motorMaxAcceleration = motorMaxAcceleration;
            h.angularSpeed = angularSpeed;
            h.servoMaxTorque = servoMaxTorque;
            h.targetAngle = targetAngle;
            h.responsiveness = responsiveness;
            h.useResponsiveness = useResponsiveness;
            h.softlock = softlock;
            h.limits = limits;
            h.lowerAngle = lowerAngle;
            h.upperAngle = upperAngle;
            h.restitution = restitution;
            h.radius = radius;
        }
    }

    static class Prismatic extends Cn {
        String actuator = "None";
        double velocity, motorMaxForce = 0, speed = 0, servoMaxForce = 0, targetPosition;
        boolean limits, useLinearResponsiveness, softlock;
        double lowerLimit = 0, upperLimit = 5, linearResponsiveness = 45, motorMaxAcceleration = Double.POSITIVE_INFINITY, restitution, size = 0.15;
        boolean cylindrical;

        Prismatic(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() {
            SolverLinks.Prismatic p = new SolverLinks.Prismatic();
            p.spinFree = cylindrical;
            return p;
        }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.Prismatic p = (SolverLinks.Prismatic) l;
            p.actuator = actuator.equals("Motor") ? 1 : actuator.equals("Servo") ? 2 : 0;
            p.velocity = velocity;
            p.motorMaxForce = motorMaxForce;
            p.servoMaxForce = servoMaxForce;
            p.speed = speed;
            p.targetPosition = targetPosition;
            p.limits = limits;
            p.lowerLimit = lowerLimit;
            p.upperLimit = upperLimit;
            p.useLinearResponsiveness = useLinearResponsiveness;
            p.linearResponsiveness = linearResponsiveness;
            p.softlock = softlock;
            p.linearMaxAcceleration = motorMaxAcceleration;
            p.restitution = restitution;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Prismatic p = (Prismatic) copy;
            p.actuator = actuator;
            p.velocity = velocity;
            p.motorMaxForce = motorMaxForce;
            p.speed = speed;
            p.servoMaxForce = servoMaxForce;
            p.targetPosition = targetPosition;
            p.limits = limits;
            p.lowerLimit = lowerLimit;
            p.upperLimit = upperLimit;
            p.useLinearResponsiveness = useLinearResponsiveness;
            p.linearResponsiveness = linearResponsiveness;
            p.softlock = softlock;
            p.motorMaxAcceleration = motorMaxAcceleration;
            p.restitution = restitution;
            p.size = size;
        }
    }

    static final class Cylindrical extends Prismatic {
        String angleActuator = "None";
        double angularVelocity, motorMaxTorque = 0, motorMaxAcceleration = 500000, angularSpeed = 0;
        double servoMaxTorque = 0, targetAngle, angularResponsiveness = 45, angularRestitution, inclinationAngle;
        boolean angleLimits, spinLimits, useAngleResponsiveness, softlockAngle, rotationAxisVisible;
        double lowerAngle = -45, upperAngle = 45;
        double currentAngle;

        Cylindrical(RbxEnv env, ClassDesc cls) {
            super(env, cls);
            cylindrical = true;
        }

        @Override void push(SolverLinks.Link l, double dt) {
            super.push(l, dt);
            SolverLinks.Prismatic p = (SolverLinks.Prismatic) l;
            p.angleActuator = angleActuator.equals("Motor") ? 1 : angleActuator.equals("Servo") ? 2 : 0;
            p.angularVelocity = angularVelocity;
            p.motorMaxTorque = motorMaxTorque;
            p.motorMaxAcceleration = motorMaxAcceleration;
            p.servoMaxTorque = servoMaxTorque;
            p.targetAngle = Math.toRadians(targetAngle);
            p.angularSpeed = angularSpeed;
            p.angleLimits = angleLimits;
            p.lowerAngle = Math.toRadians(lowerAngle);
            p.upperAngle = Math.toRadians(upperAngle);
            p.spinFree = true;
            p.useAngleResponsiveness = useAngleResponsiveness;
            p.angleResponsiveness = angularResponsiveness;
            p.softlockAngle = softlockAngle;
            p.angularRestitution = angularRestitution;
            p.inclination = Math.toRadians(inclinationAngle);
            currentAngle = Math.toDegrees(p.angleCurrent);
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Cylindrical c = (Cylindrical) copy;
            c.angleActuator = angleActuator;
            c.angularVelocity = angularVelocity;
            c.motorMaxTorque = motorMaxTorque;
            c.motorMaxAcceleration = motorMaxAcceleration;
            c.angularSpeed = angularSpeed;
            c.servoMaxTorque = servoMaxTorque;
            c.targetAngle = targetAngle;
            c.angleLimits = angleLimits;
            c.lowerAngle = lowerAngle;
            c.upperAngle = upperAngle;
            c.useAngleResponsiveness = useAngleResponsiveness;
            c.angularResponsiveness = angularResponsiveness;
            c.angularRestitution = angularRestitution;
            c.inclinationAngle = inclinationAngle;
            c.softlockAngle = softlockAngle;
            c.rotationAxisVisible = rotationAxisVisible;
        }
    }

    static final class Rope extends Cn {
        double length = 5, restitution, thickness = 0.1, winchTarget = 5, winchSpeed = 2, winchForce = 10000, winchResponsiveness = 45;
        boolean winch;

        Rope(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() {
            SolverLinks.Distance d = new SolverLinks.Distance();
            d.minOnly = true;
            return d;
        }

        @Override void render(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out) {
            if (visible) beamEntry(out, 0, Math.max(thickness, 0.1), 0, 0);
        }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.Distance d = (SolverLinks.Distance) l;
            if (winch) {
                double dv = winchTarget - length;
                double step = Math.max(-winchSpeed * dt, Math.min(winchSpeed * dt, dv));
                length += step;
            }
            d.length = length;
            d.damping = 40;
            d.restitution = restitution;
            d.maxForce = winch && winchForce > 0 ? winchForce : Double.MAX_VALUE;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Rope r = (Rope) copy;
            r.length = length;
            r.restitution = restitution;
            r.thickness = thickness;
            r.winch = winch;
            r.winchTarget = winchTarget;
            r.winchSpeed = winchSpeed;
            r.winchForce = winchForce;
            r.winchResponsiveness = winchResponsiveness;
        }
    }

    static final class Rod extends Cn {
        double length = 5, thickness = 0.1, limitAngle0 = 90, limitAngle1 = 90;
        boolean limits;

        Rod(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.Rod(); }

        @Override void render(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out) {
            if (visible) beamEntry(out, 1, Math.max(thickness, 0.1), 0, 0);
        }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.Rod r = (SolverLinks.Rod) l;
            r.length = length;
            r.limits = limits;
            r.limitAngle = Math.toRadians(Math.max(limitAngle0, limitAngle1));
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Rod r = (Rod) copy;
            r.length = length;
            r.thickness = thickness;
            r.limits = limits;
            r.limitAngle0 = limitAngle0;
            r.limitAngle1 = limitAngle1;
        }
    }

    static final class Spring extends Cn {
        double freeLength = 1, stiffness = 0, damping = 0, maxForce = Double.POSITIVE_INFINITY;
        double minLength, maxLength = 5, coils = 3, radius = 0.4, thickness = 0.1;
        boolean limits;

        Spring(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.Distance(); }

        @Override void render(java.util.List<com.roblocraft.luau.mc.LuauConstraintPayload.Entry> out) {
            if (visible) beamEntry(out, 2, Math.max(thickness, 0.1), radius, (int) Math.round(coils));
        }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.Distance d = (SolverLinks.Distance) l;
            d.length = freeLength;
            d.stiffness = stiffness;
            d.damping = damping;
            d.maxForce = maxForce;
            d.limits = limits;
            d.minLength = minLength;
            d.maxLength = maxLength;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Spring s = (Spring) copy;
            s.freeLength = freeLength;
            s.stiffness = stiffness;
            s.damping = damping;
            s.maxForce = maxForce;
            s.minLength = minLength;
            s.maxLength = maxLength;
            s.limits = limits;
            s.coils = coils;
            s.radius = radius;
            s.thickness = thickness;
        }
    }

    static void register(RbxEnv env, ClassDesc inst) {
        ClassDesc cn = env.register(new ClassDesc("Constraint", inst, false, false, e -> null));
        shared(cn);
        ClassDesc ball = env.register(new ClassDesc("BallSocketConstraint", cn, true, false, e -> new Ball(e, e.cls("BallSocketConstraint"))));
        boolP(ball, "LimitsEnabled", c -> ((Ball) c).limits, (c, v) -> ((Ball) c).limits = v);
        boolP(ball, "TwistLimitsEnabled", c -> ((Ball) c).twistLimits, (c, v) -> ((Ball) c).twistLimits = v);
        num(ball, "UpperAngle", c -> ((Ball) c).upperAngle, (c, v) -> ((Ball) c).upperAngle = v);
        num(ball, "TwistLowerAngle", c -> ((Ball) c).twistLower, (c, v) -> ((Ball) c).twistLower = v);
        num(ball, "TwistUpperAngle", c -> ((Ball) c).twistUpper, (c, v) -> ((Ball) c).twistUpper = v);
        num(ball, "Restitution", c -> ((Ball) c).restitution, (c, v) -> ((Ball) c).restitution = v);
        num(ball, "MaxFrictionTorque", c -> ((Ball) c).maxFrictionTorque, (c, v) -> ((Ball) c).maxFrictionTorque = v);
        num(ball, "Radius", c -> ((Ball) c).radius, (c, v) -> ((Ball) c).radius = v);
        ClassDesc hinge = env.register(new ClassDesc("HingeConstraint", cn, true, false, e -> new Hinge(e, e.cls("HingeConstraint"))));
        hinge.property("ActuatorType", "ActuatorType", (e, s) -> RbxEnumItem.get("ActuatorType", ((Hinge) cn(s)).actuator).toLua(), (e, s, v) -> {
            ((Hinge) cn(s)).actuator = ((RbxEnumItem) v).name;
            s.changed("ActuatorType");
        }, PartClasses.enumConv("ActuatorType"));
        num(hinge, "AngularVelocity", c -> ((Hinge) c).angularVelocity, (c, v) -> ((Hinge) c).angularVelocity = v);
        num(hinge, "MotorMaxTorque", c -> ((Hinge) c).motorMaxTorque, (c, v) -> ((Hinge) c).motorMaxTorque = v);
        num(hinge, "MotorMaxAcceleration", c -> ((Hinge) c).motorMaxAcceleration, (c, v) -> ((Hinge) c).motorMaxAcceleration = v);
        num(hinge, "AngularSpeed", c -> ((Hinge) c).angularSpeed, (c, v) -> ((Hinge) c).angularSpeed = v);
        num(hinge, "ServoMaxTorque", c -> ((Hinge) c).servoMaxTorque, (c, v) -> ((Hinge) c).servoMaxTorque = v);
        num(hinge, "TargetAngle", c -> ((Hinge) c).targetAngle, (c, v) -> ((Hinge) c).targetAngle = v);
        num(hinge, "AngularResponsiveness", c -> ((Hinge) c).responsiveness, (c, v) -> { ((Hinge) c).responsiveness = v; ((Hinge) c).useResponsiveness = true; });
        boolP(hinge, "SoftlockServoUponReachingTarget", c -> ((Hinge) c).softlock, (c, v) -> ((Hinge) c).softlock = v);
        num(hinge, "Radius", c -> ((Hinge) c).radius, (c, v) -> ((Hinge) c).radius = v);
        num(hinge, "Restitution", c -> ((Hinge) c).restitution, (c, v) -> ((Hinge) c).restitution = v);
        boolP(hinge, "LimitsEnabled", c -> ((Hinge) c).limits, (c, v) -> ((Hinge) c).limits = v);
        num(hinge, "LowerAngle", c -> ((Hinge) c).lowerAngle, (c, v) -> ((Hinge) c).lowerAngle = v);
        num(hinge, "UpperAngle", c -> ((Hinge) c).upperAngle, (c, v) -> ((Hinge) c).upperAngle = v);
        hinge.readonly("CurrentAngle", "float", (e, s) -> ((Hinge) cn(s)).current);
        hinge.readonly("CurrentDistance", "float", (e, s) -> span((Hinge) cn(s)));
        hinge.readonly("WorldAxis", "Vector3", (e, s) -> worldAxis((Hinge) cn(s)));
        ClassDesc sliding = env.register(new ClassDesc("SlidingBallConstraint", cn, false, false, e -> null));
        sliding.property("ActuatorType", "ActuatorType", (e, s) -> RbxEnumItem.get("ActuatorType", ((Prismatic) cn(s)).actuator).toLua(), (e, s, v) -> {
            ((Prismatic) cn(s)).actuator = ((RbxEnumItem) v).name;
            s.changed("ActuatorType");
        }, PartClasses.enumConv("ActuatorType"));
        num(sliding, "Velocity", c -> ((Prismatic) c).velocity, (c, v) -> ((Prismatic) c).velocity = v);
        num(sliding, "MotorMaxForce", c -> ((Prismatic) c).motorMaxForce, (c, v) -> ((Prismatic) c).motorMaxForce = v);
        num(sliding, "Speed", c -> ((Prismatic) c).speed, (c, v) -> ((Prismatic) c).speed = v);
        num(sliding, "ServoMaxForce", c -> ((Prismatic) c).servoMaxForce, (c, v) -> ((Prismatic) c).servoMaxForce = v);
        num(sliding, "TargetPosition", c -> ((Prismatic) c).targetPosition, (c, v) -> ((Prismatic) c).targetPosition = v);
        boolP(sliding, "LimitsEnabled", c -> ((Prismatic) c).limits, (c, v) -> ((Prismatic) c).limits = v);
        num(sliding, "LowerLimit", c -> ((Prismatic) c).lowerLimit, (c, v) -> ((Prismatic) c).lowerLimit = v);
        num(sliding, "UpperLimit", c -> ((Prismatic) c).upperLimit, (c, v) -> ((Prismatic) c).upperLimit = v);
        num(sliding, "LinearResponsiveness", c -> ((Prismatic) c).linearResponsiveness, (c, v) -> { ((Prismatic) c).linearResponsiveness = v; ((Prismatic) c).useLinearResponsiveness = true; });
        num(sliding, "MotorMaxAcceleration", c -> ((Prismatic) c).motorMaxAcceleration, (c, v) -> ((Prismatic) c).motorMaxAcceleration = v);
        num(sliding, "Restitution", c -> ((Prismatic) c).restitution, (c, v) -> ((Prismatic) c).restitution = v);
        num(sliding, "Size", c -> ((Prismatic) c).size, (c, v) -> ((Prismatic) c).size = v);
        boolP(sliding, "SoftlockServoUponReachingTarget", c -> ((Prismatic) c).softlock, (c, v) -> ((Prismatic) c).softlock = v);
        sliding.readonly("CurrentPosition", "float", (e, s) -> slide(cn(s)));
        sliding.readonly("WorldSpaceAxis", "Vector3", (e, s) -> worldAxis((Prismatic) cn(s)));
        env.register(new ClassDesc("PrismaticConstraint", sliding, true, false, e -> new Prismatic(e, e.cls("PrismaticConstraint"))));
        ClassDesc cyl = env.register(new ClassDesc("CylindricalConstraint", sliding, true, false, e -> new Cylindrical(e, e.cls("CylindricalConstraint"))));
        cyl.property("AngularActuatorType", "ActuatorType", (e, s) -> RbxEnumItem.get("ActuatorType", ((Cylindrical) cn(s)).angleActuator).toLua(), (e, s, v) -> {
            ((Cylindrical) cn(s)).angleActuator = ((RbxEnumItem) v).name;
            s.changed("AngularActuatorType");
        }, PartClasses.enumConv("ActuatorType"));
        num(cyl, "AngularVelocity", c -> ((Cylindrical) c).angularVelocity, (c, v) -> ((Cylindrical) c).angularVelocity = v);
        num(cyl, "MotorMaxAngularAcceleration", c -> ((Cylindrical) c).motorMaxAcceleration, (c, v) -> ((Cylindrical) c).motorMaxAcceleration = v);
        num(cyl, "MotorMaxTorque", c -> ((Cylindrical) c).motorMaxTorque, (c, v) -> ((Cylindrical) c).motorMaxTorque = v);
        num(cyl, "ServoMaxTorque", c -> ((Cylindrical) c).servoMaxTorque, (c, v) -> ((Cylindrical) c).servoMaxTorque = v);
        num(cyl, "AngularSpeed", c -> ((Cylindrical) c).angularSpeed, (c, v) -> ((Cylindrical) c).angularSpeed = v);
        num(cyl, "TargetAngle", c -> ((Cylindrical) c).targetAngle, (c, v) -> ((Cylindrical) c).targetAngle = v);
        boolP(cyl, "AngularLimitsEnabled", c -> ((Cylindrical) c).angleLimits, (c, v) -> ((Cylindrical) c).angleLimits = v);
        num(cyl, "LowerAngle", c -> ((Cylindrical) c).lowerAngle, (c, v) -> ((Cylindrical) c).lowerAngle = v);
        num(cyl, "UpperAngle", c -> ((Cylindrical) c).upperAngle, (c, v) -> ((Cylindrical) c).upperAngle = v);
        num(cyl, "AngularResponsiveness", c -> ((Cylindrical) c).angularResponsiveness, (c, v) -> { ((Cylindrical) c).angularResponsiveness = v; ((Cylindrical) c).useAngleResponsiveness = true; });
        num(cyl, "AngularRestitution", c -> ((Cylindrical) c).angularRestitution, (c, v) -> ((Cylindrical) c).angularRestitution = v);
        num(cyl, "InclinationAngle", c -> ((Cylindrical) c).inclinationAngle, (c, v) -> ((Cylindrical) c).inclinationAngle = v);
        boolP(cyl, "RotationAxisVisible", c -> ((Cylindrical) c).rotationAxisVisible, (c, v) -> ((Cylindrical) c).rotationAxisVisible = v);
        boolP(cyl, "SoftlockAngularServoUponReachingTarget", c -> ((Cylindrical) c).softlockAngle, (c, v) -> ((Cylindrical) c).softlockAngle = v);
        cyl.readonly("CurrentAngle", "float", (e, s) -> ((Cylindrical) cn(s)).currentAngle);
        cyl.readonly("WorldRotationAxis", "Vector3", (e, s) -> worldAxis((Cylindrical) cn(s)));
        ClassDesc rope = env.register(new ClassDesc("RopeConstraint", cn, true, false, e -> new Rope(e, e.cls("RopeConstraint"))));
        num(rope, "Length", c -> ((Rope) c).length, (c, v) -> ((Rope) c).length = v);
        num(rope, "Restitution", c -> ((Rope) c).restitution, (c, v) -> ((Rope) c).restitution = v);
        num(rope, "Thickness", c -> ((Rope) c).thickness, (c, v) -> ((Rope) c).thickness = v);
        boolP(rope, "WinchEnabled", c -> ((Rope) c).winch, (c, v) -> ((Rope) c).winch = v);
        num(rope, "WinchTarget", c -> ((Rope) c).winchTarget, (c, v) -> ((Rope) c).winchTarget = v);
        num(rope, "WinchSpeed", c -> ((Rope) c).winchSpeed, (c, v) -> ((Rope) c).winchSpeed = v);
        num(rope, "WinchForce", c -> ((Rope) c).winchForce, (c, v) -> ((Rope) c).winchForce = v);
        num(rope, "WinchResponsiveness", c -> ((Rope) c).winchResponsiveness, (c, v) -> ((Rope) c).winchResponsiveness = v);
        rope.readonly("CurrentDistance", "float", (e, s) -> live(cn(s)));
        rope.readonly("RestLength", "float", (e, s) -> ((Rope) cn(s)).length);
        ClassDesc rod = env.register(new ClassDesc("RodConstraint", cn, true, false, e -> new Rod(e, e.cls("RodConstraint"))));
        num(rod, "Length", c -> ((Rod) c).length, (c, v) -> ((Rod) c).length = v);
        num(rod, "Thickness", c -> ((Rod) c).thickness, (c, v) -> ((Rod) c).thickness = v);
        boolP(rod, "LimitsEnabled", c -> ((Rod) c).limits, (c, v) -> ((Rod) c).limits = v);
        num(rod, "LimitAngle0", c -> ((Rod) c).limitAngle0, (c, v) -> ((Rod) c).limitAngle0 = v);
        num(rod, "LimitAngle1", c -> ((Rod) c).limitAngle1, (c, v) -> ((Rod) c).limitAngle1 = v);
        rod.readonly("CurrentDistance", "float", (e, s) -> live(cn(s)));
        rod.readonly("WorldCurrentDirection", "Vector3", (e, s) -> worldDir((Rod) cn(s)));
        ClassDesc spring = env.register(new ClassDesc("SpringConstraint", cn, true, false, e -> new Spring(e, e.cls("SpringConstraint"))));
        num(spring, "FreeLength", c -> ((Spring) c).freeLength, (c, v) -> ((Spring) c).freeLength = v);
        num(spring, "Stiffness", c -> ((Spring) c).stiffness, (c, v) -> ((Spring) c).stiffness = v);
        num(spring, "Damping", c -> ((Spring) c).damping, (c, v) -> ((Spring) c).damping = v);
        num(spring, "MaxForce", c -> ((Spring) c).maxForce, (c, v) -> ((Spring) c).maxForce = v);
        boolP(spring, "LimitsEnabled", c -> ((Spring) c).limits, (c, v) -> ((Spring) c).limits = v);
        num(spring, "MinLength", c -> ((Spring) c).minLength, (c, v) -> ((Spring) c).minLength = v);
        num(spring, "MaxLength", c -> ((Spring) c).maxLength, (c, v) -> ((Spring) c).maxLength = v);
        num(spring, "Coils", c -> ((Spring) c).coils, (c, v) -> ((Spring) c).coils = v);
        num(spring, "Radius", c -> ((Spring) c).radius, (c, v) -> ((Spring) c).radius = v);
        num(spring, "Thickness", c -> ((Spring) c).thickness, (c, v) -> ((Spring) c).thickness = v);
        spring.readonly("CurrentLength", "float", (e, s) -> live(cn(s)));
    }
}
