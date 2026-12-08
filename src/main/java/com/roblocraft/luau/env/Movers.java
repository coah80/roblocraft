package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.physics.PhysicsWorld;
import com.roblocraft.physics.RigidBox;
import com.roblocraft.physics.SolverLinks;
import java.util.IdentityHashMap;

public final class Movers {
    private Movers() {}

    public static final class MoveState {
        public double vx, vy, vz;
        public boolean velocity;
        public double px, py, pz, pp, pd;
        public boolean position;
        public double gx, gy, gz, gw = 1, gp, gd;
        public boolean gyro;
        public double fx, fy, fz;
        public boolean rocket;
        public double rx, ry, rz, rocketSpeed;
        public boolean empty() {
            return !velocity && !position && !gyro && fx == 0 && fy == 0 && fz == 0 && !rocket;
        }
    }

    static int rel(String name) {
        return switch (name) {
            case "Attachment0" -> 1;
            case "Attachment1" -> 2;
            default -> 0;
        };
    }

    static abstract class Am extends Constraints.Cn {
        Am(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override boolean single() { return true; }
    }

    static final class AlignPos extends Am {
        String mode = "TwoAttachment";
        LuaVector position = new LuaVector(0, 0, 0);
        double maxForce = 10000, maxVelocity = Double.POSITIVE_INFINITY, responsiveness = 10;
        boolean rigid, atCenter, reactionForce, perAxis;
        String forceLimitMode = "Magnitude", forceRelative = "World";
        LuaVector maxAxes = new LuaVector(10000, 10000, 10000);

        AlignPos(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.AlignPosition(); }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.AlignPosition a = (SolverLinks.AlignPosition) l;
            a.twoAttach = mode.equals("TwoAttachment") && att1 != null;
            a.target[0] = position.x;
            a.target[1] = position.y;
            a.target[2] = position.z;
            a.maxForce = maxForce;
            a.maxVelocity = maxVelocity;
            a.responsiveness = responsiveness;
            a.rigid = rigid;
            a.atCenter = atCenter;
            a.reactionForce = reactionForce;
            a.perAxis = "PerAxis".equals(forceLimitMode);
            a.maxAxes[0] = maxAxes.x;
            a.maxAxes[1] = maxAxes.y;
            a.maxAxes[2] = maxAxes.z;
            a.forceFrame = "Attachment0".equals(forceRelative) ? 1 : "Attachment1".equals(forceRelative) ? 2 : 0;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            AlignPos a = (AlignPos) copy;
            a.mode = mode;
            a.position = position;
            a.maxForce = maxForce;
            a.maxVelocity = maxVelocity;
            a.responsiveness = responsiveness;
            a.rigid = rigid;
            a.atCenter = atCenter;
            a.reactionForce = reactionForce;
            a.forceLimitMode = forceLimitMode;
            a.forceRelative = forceRelative;
            a.maxAxes = maxAxes;
        }
    }

    static final class AlignOr extends Am {
        String mode = "TwoAttachment";
        RbxCFrame cframe = RbxCFrame.IDENTITY;
        double maxTorque = 10000, maxAngularVelocity = Double.POSITIVE_INFINITY, responsiveness = 10;
        boolean rigid, primaryOnly, reaction;
        String alignType = "AllAxes";
        LuaVector look = new LuaVector(0, 0, 0), primary = new LuaVector(1, 0, 0), secondary = new LuaVector(0, 1, 0);

        AlignOr(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.AlignOrientation(); }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.AlignOrientation a = (SolverLinks.AlignOrientation) l;
            a.twoAttach = mode.equals("TwoAttachment") && att1 != null;
            float[] q = cframe.quaternion();
            a.q[0] = q[0];
            a.q[1] = q[1];
            a.q[2] = q[2];
            a.q[3] = q[3];
            a.maxTorque = maxTorque;
            a.maxAngularVelocity = maxAngularVelocity;
            a.responsiveness = responsiveness;
            a.rigid = rigid;
            a.primaryAxisOnly = primaryOnly;
            a.alignType = alignType;
            a.reaction = reaction;
            a.lookAt = "PrimaryAxisLookAt".equals(alignType) && !a.twoAttach;
            a.look[0] = look.x;
            a.look[1] = look.y;
            a.look[2] = look.z;
            a.primary[0] = primary.x;
            a.primary[1] = primary.y;
            a.primary[2] = primary.z;
            a.secondary[0] = secondary.x;
            a.secondary[1] = secondary.y;
            a.secondary[2] = secondary.z;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            AlignOr a = (AlignOr) copy;
            a.mode = mode;
            a.cframe = cframe;
            a.maxTorque = maxTorque;
            a.maxAngularVelocity = maxAngularVelocity;
            a.responsiveness = responsiveness;
            a.rigid = rigid;
            a.primaryOnly = primaryOnly;
            a.alignType = alignType;
            a.look = look;
            a.primary = primary;
            a.secondary = secondary;
            a.reaction = reaction;
        }
    }

    static final class LinVel extends Am {
        String mode = "Vector";
        LuaVector vectorVelocity = new LuaVector(0, 0, 0);
        double lineVelocity = -0.0;
        LuaVector lineDirection = new LuaVector(1, 0, 0);
        RbxVector2 planeVelocity = RbxVector2.ZERO;
        LuaVector primaryAxis = new LuaVector(1, 0, 0), secondaryAxis = new LuaVector(0, 1, 0);
        double maxForce = 1000;
        String relativeTo = "World", forceLimitMode = "Magnitude";
        boolean forceLimits = true;
        LuaVector maxAxes = new LuaVector(1000, 1000, 1000);
        RbxVector2 planarMax = new RbxVector2(1000, 1000);

        LinVel(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.Velocity(); }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.Velocity v = (SolverLinks.Velocity) l;
            v.mode = mode.equals("Line") ? 0 : mode.equals("Plane") ? 1 : 2;
            if (v.mode == 2) {
                v.vector[0] = vectorVelocity.x;
                v.vector[1] = vectorVelocity.y;
                v.vector[2] = vectorVelocity.z;
            } else if (v.mode == 0) {
                v.lineDir[0] = lineDirection.x;
                v.lineDir[1] = lineDirection.y;
                v.lineDir[2] = lineDirection.z;
                v.lineSpeed = lineVelocity;
            } else {
                v.vector[0] = planeVelocity.x * primaryAxis.x + planeVelocity.y * secondaryAxis.x;
                v.vector[1] = planeVelocity.x * primaryAxis.y + planeVelocity.y * secondaryAxis.y;
                v.vector[2] = planeVelocity.x * primaryAxis.z + planeVelocity.y * secondaryAxis.z;
            }
            boolean axes = forceLimits && "PerAxis".equals(forceLimitMode);
            v.maxForce = forceLimits ? Math.max(0, maxForce) : Double.MAX_VALUE;
            v.relativeTo = rel(relativeTo);
            v.perAxis = axes && !"Plane".equals(mode);
            v.planarLimit = axes && "Plane".equals(mode);
            v.maxAxes[0] = Math.max(0, maxAxes.x);
            v.maxAxes[1] = Math.max(0, maxAxes.y);
            v.maxAxes[2] = Math.max(0, maxAxes.z);
            v.planarMax[0] = Math.max(0, planarMax.x);
            v.planarMax[1] = Math.max(0, planarMax.y);
            v.tangent0[0] = primaryAxis.x;
            v.tangent0[1] = primaryAxis.y;
            v.tangent0[2] = primaryAxis.z;
            v.tangent1[0] = secondaryAxis.x;
            v.tangent1[1] = secondaryAxis.y;
            v.tangent1[2] = secondaryAxis.z;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            LinVel v = (LinVel) copy;
            v.mode = mode;
            v.vectorVelocity = vectorVelocity;
            v.lineVelocity = lineVelocity;
            v.lineDirection = lineDirection;
            v.planeVelocity = planeVelocity;
            v.primaryAxis = primaryAxis;
            v.secondaryAxis = secondaryAxis;
            v.maxForce = maxForce;
            v.relativeTo = relativeTo;
            v.forceLimits = forceLimits;
            v.forceLimitMode = forceLimitMode;
            v.maxAxes = maxAxes;
            v.planarMax = planarMax;
        }
    }

    static final class AngVel extends Am {
        LuaVector angularVelocity = new LuaVector(0, 0, 0);
        double maxTorque = 0;
        String relativeTo = "World";
        boolean reactionTorque;

        AngVel(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.AngularVelocity(); }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.AngularVelocity a = (SolverLinks.AngularVelocity) l;
            a.vector[0] = angularVelocity.x;
            a.vector[1] = angularVelocity.y;
            a.vector[2] = angularVelocity.z;
            a.maxTorque = maxTorque;
            a.relativeTo = rel(relativeTo);
            a.reactionTorque = reactionTorque;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            AngVel a = (AngVel) copy;
            a.angularVelocity = angularVelocity;
            a.maxTorque = maxTorque;
            a.relativeTo = relativeTo;
            a.reactionTorque = reactionTorque;
        }
    }

    static final class VecForce extends Am {
        LuaVector force = new LuaVector(1000, 0, 0);
        String relativeTo = "Attachment0";
        boolean atCenter;

        VecForce(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.ConstantForce(); }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.ConstantForce f = (SolverLinks.ConstantForce) l;
            f.vector[0] = force.x;
            f.vector[1] = force.y;
            f.vector[2] = force.z;
            f.relativeTo = rel(relativeTo);
            f.atCenter = atCenter;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            VecForce f = (VecForce) copy;
            f.force = force;
            f.relativeTo = relativeTo;
            f.atCenter = atCenter;
        }
    }

    static final class Trq extends Am {
        LuaVector torque = new LuaVector(0, 0, 0);
        String relativeTo = "Attachment0";

        Trq(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.ConstantTorque(); }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.ConstantTorque t = (SolverLinks.ConstantTorque) l;
            t.vector[0] = torque.x;
            t.vector[1] = torque.y;
            t.vector[2] = torque.z;
            t.relativeTo = rel(relativeTo);
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Trq t = (Trq) copy;
            t.torque = torque;
            t.relativeTo = relativeTo;
        }
    }

    static final class Line extends Constraints.Cn {
        double magnitude = 1000, maxForce = Double.POSITIVE_INFINITY;
        boolean inverseSquare, atCenter, reactionForce;
        String relativeTo = "World";

        Line(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.LineForce(); }

        @Override void push(SolverLinks.Link l, double dt) {
            SolverLinks.LineForce f = (SolverLinks.LineForce) l;
            f.magnitude = magnitude;
            f.maxForce = maxForce;
            f.inverseSquare = inverseSquare;
            f.atCenter = atCenter;
            f.reactionForce = reactionForce;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Line f = (Line) copy;
            f.magnitude = magnitude;
            f.maxForce = maxForce;
            f.inverseSquare = inverseSquare;
            f.atCenter = atCenter;
            f.reactionForce = reactionForce;
        }
    }

    static abstract class Body extends Joints.Link {
        SolverLinks.Link link;
        PhysicsWorld boundWorld;
        RigidBox ka;
        int boundRev = -1;
        Player channel;

        boolean poked = true;

        Body(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override public void changed(String property, boolean replicate) {
            poked = true;
            super.changed(property, replicate);
        }

        boolean restful() { return true; }

        abstract SolverLinks.Link create();

        abstract void push(SolverLinks.Link l);

        void channel(MoveState s) {}

        BasePart hostPart() {
            for (Instance p = parent(); p != null; p = p.parent()) if (p instanceof BasePart bp) return bp;
            return null;
        }

        @Override void unbind(PhysicsWorld w) {
            if (boundWorld != null && link != null) boundWorld.removeLink(link);
            else if (w != null && link != null) w.removeLink(link);
            link = null;
            boundWorld = null;
            ka = null;
            boundRev = -1;
        }

        @Override void step(Joints js, PhysicsWorld w) {
            BasePart p = hostPart();
            boolean ok = p != null && p.inWorld() && !p.destroyed();
            active = ok;
            if (!ok) { unbind(w); return; }
            if (p.anchored) { unbind(w); channel = null; active = false; return; }
            Player channelOwner = p.characterOwner != null ? p.characterOwner : Players.bodyOwner(p);
            if (channelOwner != null && channelled()) {
                unbind(w);
                channel = channelOwner;
                MoveState s = js.moverState(channel);
                channel(s);
                return;
            }
            channel = null;
            w = env.host.moverWorld(p);
            if (w == null) { unbind(null); active = false; return; }
            RigidBox na = env.host.moverBody(p);
            if (na == null) na = js.bodyOf(p);
            if (na == null || !w.contains(na)) { unbind(w); active = false; return; }
            if (!js.budget()) { unbind(w); active = false; return; }
            if (boundWorld != null && boundWorld != w) unbind(boundWorld);
            if (link == null) link = create();
            link.a = na;
            link.b = null;
            link.wa[0] = p.cframe.x;
            link.wa[1] = p.cframe.y;
            link.wa[2] = p.cframe.z;
            anchor(link, p);
            if (link.sa != na.solverBody()) {
                link.bind();
                w.addLink(link);
                boundWorld = w;
            }
            push(link);
            link.sleepable = restful();
            if (poked || !link.sleepable) { poked = false; na.wake(); }
        }

        void anchor(SolverLinks.Link l, BasePart p) {}

        boolean channelled() {
            return true;
        }

        @Override protected void copyPropertiesTo(Instance copy) {}
    }

    static final class BodyVelocity extends Body {
        LuaVector velocity = new LuaVector(0, 2, 0);
        LuaVector maxForce = new LuaVector(4000, 4000, 4000);
        double p = 1250;

        BodyVelocity(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.LegacyVelocity(); }

        @Override void push(SolverLinks.Link l) {
            SolverLinks.LegacyVelocity v = (SolverLinks.LegacyVelocity) l;
            v.vector[0] = velocity.x;
            v.vector[1] = velocity.y;
            v.vector[2] = velocity.z;
            v.maxForce[0] = maxForce.x;
            v.maxForce[1] = maxForce.y;
            v.maxForce[2] = maxForce.z;
        }

        @Override void channel(MoveState s) {
            s.velocity = true;
            s.vx += velocity.x;
            s.vy += velocity.y;
            s.vz += velocity.z;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            BodyVelocity v = (BodyVelocity) copy;
            v.velocity = velocity;
            v.maxForce = maxForce;
            v.p = p;
        }
    }

    static final class BodyPosition extends Body {
        LuaVector position = new LuaVector(0, 50, 0);
        LuaVector maxForce = new LuaVector(4000, 4000, 4000);
        double p = 10000, d = 1250;
        boolean reached;
        double lastX, lastY, lastZ;

        BodyPosition(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.LegacyPosition(); }

        @Override void push(SolverLinks.Link l) {
            SolverLinks.LegacyPosition v = (SolverLinks.LegacyPosition) l;
            v.target[0] = position.x;
            v.target[1] = position.y;
            v.target[2] = position.z;
            v.maxForce[0] = maxForce.x;
            v.maxForce[1] = maxForce.y;
            v.maxForce[2] = maxForce.z;
            v.p = p;
            v.d = d;
            lastX = v.last[0];
            lastY = v.last[1];
            lastZ = v.last[2];
            boolean was = reached;
            reached = v.reached;
            if (reached && !was) {
                RbxSignal s = eventIfExists("ReachedTarget");
                if (s != null) s.fire();
            }
        }

        @Override void channel(MoveState s) {
            s.position = true;
            s.px = position.x;
            s.py = position.y;
            s.pz = position.z;
            s.pp = p;
            s.pd = d;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            BodyPosition v = (BodyPosition) copy;
            v.position = position;
            v.maxForce = maxForce;
            v.p = p;
            v.d = d;
        }
    }

    static final class BodyGyro extends Body {
        RbxCFrame cframe = RbxCFrame.IDENTITY;
        LuaVector maxTorque = new LuaVector(400000, 0, 400000);
        double p = 3000, d = 500;

        BodyGyro(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.LegacyGyro(); }

        @Override void push(SolverLinks.Link l) {
            l.xa[0] = 1; l.xa[1] = 0; l.xa[2] = 0; l.ya[0] = 0; l.ya[1] = 1; l.ya[2] = 0; l.za[0] = 0; l.za[1] = 0; l.za[2] = 1;
            SolverLinks.LegacyGyro g = (SolverLinks.LegacyGyro) l;
            float[] q = cframe.quaternion();
            g.q[0] = q[0];
            g.q[1] = q[1];
            g.q[2] = q[2];
            g.q[3] = q[3];
            g.maxTorque[0] = maxTorque.x;
            g.maxTorque[1] = maxTorque.y;
            g.maxTorque[2] = maxTorque.z;
            g.p = p;
            g.d = d;
        }

        @Override void channel(MoveState s) {
            s.gyro = true;
            float[] q = cframe.quaternion();
            s.gx = q[0];
            s.gy = q[1];
            s.gz = q[2];
            s.gw = q[3];
            s.gp = p;
            s.gd = d;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            BodyGyro g = (BodyGyro) copy;
            g.cframe = cframe;
            g.maxTorque = maxTorque;
            g.p = p;
            g.d = d;
        }
    }

    static final class BodyForce extends Body {
        LuaVector force = new LuaVector(0, 1, 0);

        BodyForce(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() {
            SolverLinks.ConstantForce f = new SolverLinks.ConstantForce();
            f.atCenter = true;
            return f;
        }

        @Override void push(SolverLinks.Link l) {
            SolverLinks.ConstantForce f = (SolverLinks.ConstantForce) l;
            f.vector[0] = force.x;
            f.vector[1] = force.y;
            f.vector[2] = force.z;
        }

        @Override void channel(MoveState s) {
            s.fx += force.x;
            s.fy += force.y;
            s.fz += force.z;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            ((BodyForce) copy).force = force;
        }
    }

    static final class BodyThrust extends Body {
        LuaVector force = new LuaVector(0, 1, 0);
        LuaVector location = new LuaVector(0, 0, 0);

        BodyThrust(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.ConstantForce(); }

        @Override void anchor(SolverLinks.Link l, BasePart p) {
            float[] w = p.cframe.pointToWorld(location.x, location.y, location.z);
            l.wa[0] = w[0];
            l.wa[1] = w[1];
            l.wa[2] = w[2];
        }

        @Override void push(SolverLinks.Link l) {
            SolverLinks.ConstantForce f = (SolverLinks.ConstantForce) l;
            f.vector[0] = force.x;
            f.vector[1] = force.y;
            f.vector[2] = force.z;
            f.relativeTo = 1;
        }

        @Override boolean channelled() { return false; }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            BodyThrust t = (BodyThrust) copy;
            t.force = force;
            t.location = location;
        }
    }

    static final class BodyAngular extends Body {
        LuaVector angularVelocity = new LuaVector(0, 2, 0);
        LuaVector maxTorque = new LuaVector(4000, 4000, 4000);
        double p = 1250;

        BodyAngular(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.LegacyAngular(); }

        @Override void push(SolverLinks.Link l) {
            SolverLinks.LegacyAngular a = (SolverLinks.LegacyAngular) l;
            a.vector[0] = angularVelocity.x;
            a.vector[1] = angularVelocity.y;
            a.vector[2] = angularVelocity.z;
            a.maxTorque[0] = maxTorque.x;
            a.maxTorque[1] = maxTorque.y;
            a.maxTorque[2] = maxTorque.z;
            a.p = p;
        }

        @Override boolean channelled() { return false; }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            BodyAngular a = (BodyAngular) copy;
            a.angularVelocity = angularVelocity;
            a.maxTorque = maxTorque;
            a.p = p;
        }
    }

    static final class Rocket extends Body {
        Instance target;
        LuaVector targetOffset = new LuaVector(0, 0, 0);
        LuaVector maxTorque = new LuaVector(400000, 400000, 0);
        double maxSpeed = 30, maxThrust = 4000;
        double thrustP = 5, thrustD = 0.001, turnP = 3000, turnD = 500;
        double cartoonFactor = 0.7, targetRadius = 4;
        boolean firing, reached;

        Rocket(RbxEnv env, ClassDesc cls) { super(env, cls); }

        @Override SolverLinks.Link create() { return new SolverLinks.Rocket(); }

        @Override boolean restful() { return false; }

        @Override void push(SolverLinks.Link l) {
            SolverLinks.Rocket r = (SolverLinks.Rocket) l;
            if (target instanceof BasePart tp) {
                r.target[0] = tp.cframe.x;
                r.target[1] = tp.cframe.y;
                r.target[2] = tp.cframe.z;
            } else if (target instanceof FxInstance at) {
                RbxCFrame w = at.worldFrame();
                r.target[0] = w.x;
                r.target[1] = w.y;
                r.target[2] = w.z;
            } else if (target instanceof Player pl && pl.character instanceof Instance ch) {
                Instance root = ch.findFirstChild("HumanoidRootPart", false);
                if (root instanceof BasePart rp) {
                    r.target[0] = rp.cframe.x;
                    r.target[1] = rp.cframe.y;
                    r.target[2] = rp.cframe.z;
                }
            }
            r.offset[0] = targetOffset.x;
            r.offset[1] = targetOffset.y;
            r.offset[2] = targetOffset.z;
            r.maxSpeed = maxSpeed;
            r.maxThrust = maxThrust;
            r.maxTorque = Math.max(maxTorque.x, Math.max(maxTorque.y, maxTorque.z));
            r.thrustP = thrustP;
            r.thrustD = thrustD;
            r.turnP = turnP;
            r.turnD = turnD;
            r.cartoonFactor = cartoonFactor;
            r.targetRadius = targetRadius;
            r.firing = firing;
            if (r.reached && !reached) {
                reached = true;
                RbxSignal s = eventIfExists("ReachedTarget");
                if (s != null) s.fire();
            }
            if (!firing) reached = false;
        }

        void fire() {
            firing = true;
            reached = false;
            if (link instanceof SolverLinks.Rocket r) r.reached = false;
        }

        void abort() {
            firing = false;
        }

        @Override void channel(MoveState s) {
            if (!firing) return;
            s.rocket = true;
            BasePart p = hostPart();
            if (target instanceof Player pl && pl.character instanceof Instance ch) {
                Instance root = ch.findFirstChild("HumanoidRootPart", false);
                if (root instanceof BasePart rp) {
                    s.rx = rp.cframe.x + targetOffset.x;
                    s.ry = rp.cframe.y + targetOffset.y;
                    s.rz = rp.cframe.z + targetOffset.z;
                }
            } else if (target instanceof BasePart tp) {
                s.rx = tp.cframe.x + targetOffset.x;
                s.ry = tp.cframe.y + targetOffset.y;
                s.rz = tp.cframe.z + targetOffset.z;
            }
            s.rocketSpeed = maxSpeed;
        }

        @Override protected void copyPropertiesTo(Instance copy) {
            super.copyPropertiesTo(copy);
            Rocket r = (Rocket) copy;
            r.target = target;
            r.targetOffset = targetOffset;
            r.maxSpeed = maxSpeed;
            r.maxThrust = maxThrust;
            r.maxTorque = maxTorque;
            r.thrustP = thrustP;
            r.thrustD = thrustD;
            r.turnP = turnP;
            r.turnD = turnD;
            r.cartoonFactor = cartoonFactor;
            r.targetRadius = targetRadius;
        }

        @Override protected void remapReferences(java.util.Map<Instance, Instance> map) {
            Instance mapped = map.get(target);
            if (mapped != null) target = mapped;
        }

        @Override protected void traceExtra(java.util.function.Consumer<Object> marker) {
            if (target != null) marker.accept(target.userdata(env));
        }
    }

    static final ClassDesc.Converter VECTOR2 = (env, p, v) -> {
        if (v instanceof RbxVector2) return v;
        RbxVector2 vector = RbxVector2.from(v);
        if (vector != null) return vector;
        throw Conv.bad(env, p, "Vector2", v);
    };

    static void vectorProp(ClassDesc c, String name, GetV g, SetV s) {
        c.property(name, "Vector3", (e, i) -> g.get((Body) i), (e, i, v) -> {
            s.set((Body) i, (LuaVector) v);
            i.changed(name);
        }, Conv.VECTOR3);
    }

    interface GetV { LuaVector get(Body b); }
    interface SetV { void set(Body b, LuaVector v); }

    static void numBody(ClassDesc c, String name, GetD g, SetD s) {
        c.property(name, "float", (e, i) -> (double) (float) g.get((Body) i), (e, i, v) -> {
            s.set((Body) i, (Double) v);
            i.changed(name);
        }, Conv.NUMBER);
    }

    interface GetD { double get(Body b); }
    interface SetD { void set(Body b, double v); }

    static void moverProps(ClassDesc c, String relType) {
        c.property("Attachment0", "Attachment", (e, s) -> ((Constraints.Cn) s).att0 == null ? null : ((Constraints.Cn) s).att0.userdata(e), (e, s, v) -> {
            Constraints.Cn x = (Constraints.Cn) s;
            x.att0 = (FxInstance) v;
            x.boundRev = -1;
            s.changed("Attachment0");
        }, Conv.instance("Attachment"))
            .property("Attachment1", "Attachment", (e, s) -> ((Constraints.Cn) s).att1 == null ? null : ((Constraints.Cn) s).att1.userdata(e), (e, s, v) -> {
                Constraints.Cn x = (Constraints.Cn) s;
                x.att1 = (FxInstance) v;
                x.boundRev = -1;
                s.changed("Attachment1");
            }, Conv.instance("Attachment"))
            .property("Enabled", "bool", (e, s) -> ((Constraints.Cn) s).enabled, (e, s, v) -> {
                ((Constraints.Cn) s).enabled = (Boolean) v;
                s.changed("Enabled");
                ((Constraints.Cn) s).boundRev = -1;
            }, Conv.BOOL)
            .readonly("Active", "bool", (e, s) -> ((Constraints.Cn) s).active);
    }

    static void register(RbxEnv env, ClassDesc inst) {
        ClassDesc bm = env.register(new ClassDesc("BodyMover", inst, false, false, e -> null));
        ClassDesc bv = env.register(new ClassDesc("BodyVelocity", bm, true, false, e -> new BodyVelocity(e, e.cls("BodyVelocity"))));
        vectorProp(bv, "Velocity", b -> ((BodyVelocity) b).velocity, (b, v) -> ((BodyVelocity) b).velocity = v);
        vectorProp(bv, "MaxForce", b -> ((BodyVelocity) b).maxForce, (b, v) -> ((BodyVelocity) b).maxForce = v);
        numBody(bv, "P", b -> ((BodyVelocity) b).p, (b, v) -> ((BodyVelocity) b).p = v);
        bv.alias("velocity", "Velocity").alias("maxForce", "MaxForce");
        ClassDesc bp = env.register(new ClassDesc("BodyPosition", bm, true, false, e -> new BodyPosition(e, e.cls("BodyPosition"))));
        vectorProp(bp, "Position", b -> ((BodyPosition) b).position, (b, v) -> ((BodyPosition) b).position = v);
        vectorProp(bp, "MaxForce", b -> ((BodyPosition) b).maxForce, (b, v) -> ((BodyPosition) b).maxForce = v);
        numBody(bp, "P", b -> ((BodyPosition) b).p, (b, v) -> ((BodyPosition) b).p = v);
        numBody(bp, "D", b -> ((BodyPosition) b).d, (b, v) -> ((BodyPosition) b).d = v);
        bp.alias("position", "Position").alias("maxForce", "MaxForce");
        bp.readonly("lastForce", "Vector3", (e, s) -> new LuaVector((float) ((BodyPosition) s).lastX, (float) ((BodyPosition) s).lastY, (float) ((BodyPosition) s).lastZ));
        bp.method("GetLastForce", (e, s, a) -> {
            BodyPosition p = (BodyPosition) s;
            a.L.lua_pushvector((float) p.lastX, (float) p.lastY, (float) p.lastZ);
            return 1;
        });
        bp.event("ReachedTarget", s -> s.event("ReachedTarget"));
        ClassDesc bg = env.register(new ClassDesc("BodyGyro", bm, true, false, e -> new BodyGyro(e, e.cls("BodyGyro"))));
        bg.property("CFrame", "CFrame", (e, s) -> ((BodyGyro) s).cframe.toLua(), (e, s, v) -> {
            ((BodyGyro) s).cframe = (RbxCFrame) v;
            s.changed("CFrame");
        }, PartClasses.CFRAME);
        vectorProp(bg, "MaxTorque", b -> ((BodyGyro) b).maxTorque, (b, v) -> ((BodyGyro) b).maxTorque = v);
        numBody(bg, "P", b -> ((BodyGyro) b).p, (b, v) -> ((BodyGyro) b).p = v);
        numBody(bg, "D", b -> ((BodyGyro) b).d, (b, v) -> ((BodyGyro) b).d = v);
        bg.alias("cframe", "CFrame").alias("maxTorque", "MaxTorque");
        ClassDesc bf = env.register(new ClassDesc("BodyForce", bm, true, false, e -> new BodyForce(e, e.cls("BodyForce"))));
        vectorProp(bf, "Force", b -> ((BodyForce) b).force, (b, v) -> ((BodyForce) b).force = v);
        bf.alias("force", "Force");
        ClassDesc bt = env.register(new ClassDesc("BodyThrust", bm, true, false, e -> new BodyThrust(e, e.cls("BodyThrust"))));
        vectorProp(bt, "Force", b -> ((BodyThrust) b).force, (b, v) -> ((BodyThrust) b).force = v);
        vectorProp(bt, "Location", b -> ((BodyThrust) b).location, (b, v) -> ((BodyThrust) b).location = v);
        bt.alias("force", "Force").alias("location", "Location");
        ClassDesc ba = env.register(new ClassDesc("BodyAngularVelocity", bm, true, false, e -> new BodyAngular(e, e.cls("BodyAngularVelocity"))));
        vectorProp(ba, "AngularVelocity", b -> ((BodyAngular) b).angularVelocity, (b, v) -> ((BodyAngular) b).angularVelocity = v);
        vectorProp(ba, "MaxTorque", b -> ((BodyAngular) b).maxTorque, (b, v) -> ((BodyAngular) b).maxTorque = v);
        numBody(ba, "P", b -> ((BodyAngular) b).p, (b, v) -> ((BodyAngular) b).p = v);
        ba.alias("angularvelocity", "AngularVelocity").alias("maxTorque", "MaxTorque");
        ClassDesc rp = env.register(new ClassDesc("RocketPropulsion", bm, true, false, e -> new Rocket(e, e.cls("RocketPropulsion"))));
        rp.property("Target", "Instance", (e, s) -> ((Rocket) s).target == null ? null : ((Rocket) s).target.userdata(e), (e, s, v) -> {
            ((Rocket) s).target = (Instance) v;
            s.changed("Target");
        }, Conv.instance(null))
            .property("TargetOffset", "Vector3", (e, s) -> ((Rocket) s).targetOffset, (e, s, v) -> {
                ((Rocket) s).targetOffset = (LuaVector) v;
                s.changed("TargetOffset");
            }, Conv.VECTOR3)
            .property("MaxSpeed", "float", (e, s) -> ((Rocket) s).maxSpeed, (e, s, v) -> {
                ((Rocket) s).maxSpeed = (Double) v;
                s.changed("MaxSpeed");
            }, Conv.NUMBER)
            .property("MaxThrust", "float", (e, s) -> ((Rocket) s).maxThrust, (e, s, v) -> {
                ((Rocket) s).maxThrust = (Double) v;
                s.changed("MaxThrust");
            }, Conv.NUMBER)
            .property("MaxTorque", "Vector3", (e, s) -> ((Rocket) s).maxTorque, (e, s, v) -> {
                ((Rocket) s).maxTorque = (LuaVector) v;
                s.changed("MaxTorque");
            }, Conv.VECTOR3)
            .property("ThrustP", "float", (e, s) -> ((Rocket) s).thrustP, (e, s, v) -> {
                ((Rocket) s).thrustP = (Double) v;
                s.changed("ThrustP");
            }, Conv.NUMBER)
            .property("ThrustD", "float", (e, s) -> (double) (float) ((Rocket) s).thrustD, (e, s, v) -> {
                ((Rocket) s).thrustD = (Double) v;
                s.changed("ThrustD");
            }, Conv.NUMBER)
            .property("TurnP", "float", (e, s) -> ((Rocket) s).turnP, (e, s, v) -> {
                ((Rocket) s).turnP = (Double) v;
                s.changed("TurnP");
            }, Conv.NUMBER)
            .property("TurnD", "float", (e, s) -> ((Rocket) s).turnD, (e, s, v) -> {
                ((Rocket) s).turnD = (Double) v;
                s.changed("TurnD");
            }, Conv.NUMBER)
            .property("CartoonFactor", "float", (e, s) -> (double) (float) ((Rocket) s).cartoonFactor, (e, s, v) -> {
                ((Rocket) s).cartoonFactor = (Double) v;
                s.changed("CartoonFactor");
            }, Conv.NUMBER)
            .property("TargetRadius", "float", (e, s) -> ((Rocket) s).targetRadius, (e, s, v) -> {
                ((Rocket) s).targetRadius = (Double) v;
                s.changed("TargetRadius");
            }, Conv.NUMBER)
            .readonly("ActiveTarget", "Instance", (e, s) -> ((Rocket) s).target == null ? null : ((Rocket) s).target.userdata(e))
            .method("Fire", (e, s, a) -> {
                ((Rocket) s).fire();
                return 0;
            })
            .method("Abort", (e, s, a) -> {
                ((Rocket) s).abort();
                return 0;
            })
            .event("ReachedTarget", s -> s.event("ReachedTarget"));

        ClassDesc ap = env.register(new ClassDesc("AlignPosition", env.cls("Constraint"), true, false, e -> new AlignPos(e, e.cls("AlignPosition"))));
        moverProps(ap, null);
        ap.property("Mode", "PositionAlignmentMode", (e, s) -> RbxEnumItem.get("PositionAlignmentMode", ((AlignPos) s).mode).toLua(), (e, s, v) -> {
            ((AlignPos) s).mode = ((RbxEnumItem) v).name;
            s.changed("Mode");
        }, PartClasses.enumConv("PositionAlignmentMode"))
            .property("Position", "Vector3", (e, s) -> ((AlignPos) s).position, (e, s, v) -> {
                ((AlignPos) s).position = (LuaVector) v;
                s.changed("Position");
            }, Conv.VECTOR3)
            .property("MaxForce", "float", (e, s) -> ((AlignPos) s).maxForce, (e, s, v) -> {
                ((AlignPos) s).maxForce = (Double) v;
                s.changed("MaxForce");
            }, Conv.NUMBER)
            .property("MaxVelocity", "float", (e, s) -> ((AlignPos) s).maxVelocity, (e, s, v) -> {
                ((AlignPos) s).maxVelocity = (Double) v;
                s.changed("MaxVelocity");
            }, Conv.NUMBER)
            .property("Responsiveness", "float", (e, s) -> ((AlignPos) s).responsiveness, (e, s, v) -> {
                ((AlignPos) s).responsiveness = (Double) v;
                s.changed("Responsiveness");
            }, Conv.NUMBER)
            .property("RigidityEnabled", "bool", (e, s) -> ((AlignPos) s).rigid, (e, s, v) -> {
                ((AlignPos) s).rigid = (Boolean) v;
                s.changed("RigidityEnabled");
            }, Conv.BOOL)
            .property("ApplyAtCenterOfMass", "bool", (e, s) -> ((AlignPos) s).atCenter, (e, s, v) -> {
                ((AlignPos) s).atCenter = (Boolean) v;
                s.changed("ApplyAtCenterOfMass");
            }, Conv.BOOL)
            .property("ReactionForceEnabled", "bool", (e, s) -> ((AlignPos) s).reactionForce, (e, s, v) -> {
                ((AlignPos) s).reactionForce = (Boolean) v;
                s.changed("ReactionForceEnabled");
            }, Conv.BOOL)
            .property("ForceLimitMode", "ForceLimitMode", (e, s) -> RbxEnumItem.get("ForceLimitMode", ((AlignPos) s).forceLimitMode).toLua(), (e, s, v) -> {
                ((AlignPos) s).forceLimitMode = ((RbxEnumItem) v).name;
                s.changed("ForceLimitMode");
            }, PartClasses.enumConv("ForceLimitMode"))
            .property("MaxAxesForce", "Vector3", (e, s) -> ((AlignPos) s).maxAxes, (e, s, v) -> {
                ((AlignPos) s).maxAxes = (LuaVector) v;
                s.changed("MaxAxesForce");
            }, Conv.VECTOR3)
            .property("ForceRelativeTo", "ActuatorRelativeTo", (e, s) -> RbxEnumItem.get("ActuatorRelativeTo", ((AlignPos) s).forceRelative).toLua(), (e, s, v) -> {
                ((AlignPos) s).forceRelative = ((RbxEnumItem) v).name;
                s.changed("ForceRelativeTo");
            }, PartClasses.enumConv("ActuatorRelativeTo"));

        ClassDesc ao = env.register(new ClassDesc("AlignOrientation", env.cls("Constraint"), true, false, e -> new AlignOr(e, e.cls("AlignOrientation"))));
        moverProps(ao, null);
        ao.property("Mode", "OrientationAlignmentMode", (e, s) -> RbxEnumItem.get("OrientationAlignmentMode", ((AlignOr) s).mode).toLua(), (e, s, v) -> {
            ((AlignOr) s).mode = ((RbxEnumItem) v).name;
            s.changed("Mode");
        }, PartClasses.enumConv("OrientationAlignmentMode"))
            .property("CFrame", "CFrame", (e, s) -> ((AlignOr) s).cframe.toLua(), (e, s, v) -> {
                ((AlignOr) s).cframe = (RbxCFrame) v;
                s.changed("CFrame");
            }, PartClasses.CFRAME)
            .property("MaxTorque", "float", (e, s) -> ((AlignOr) s).maxTorque, (e, s, v) -> {
                ((AlignOr) s).maxTorque = (Double) v;
                s.changed("MaxTorque");
            }, Conv.NUMBER)
            .property("MaxAngularVelocity", "float", (e, s) -> ((AlignOr) s).maxAngularVelocity, (e, s, v) -> {
                ((AlignOr) s).maxAngularVelocity = (Double) v;
                s.changed("MaxAngularVelocity");
            }, Conv.NUMBER)
            .property("Responsiveness", "float", (e, s) -> ((AlignOr) s).responsiveness, (e, s, v) -> {
                ((AlignOr) s).responsiveness = (Double) v;
                s.changed("Responsiveness");
            }, Conv.NUMBER)
            .property("RigidityEnabled", "bool", (e, s) -> ((AlignOr) s).rigid, (e, s, v) -> {
                ((AlignOr) s).rigid = (Boolean) v;
                s.changed("RigidityEnabled");
            }, Conv.BOOL)
            .property("PrimaryAxisOnly", "bool", (e, s) -> ((AlignOr) s).primaryOnly, (e, s, v) -> {
                ((AlignOr) s).primaryOnly = (Boolean) v;
                s.changed("PrimaryAxisOnly");
            }, Conv.BOOL)
            .property("AlignType", "AlignType", (e, s) -> RbxEnumItem.get("AlignType", ((AlignOr) s).alignType).toLua(), (e, s, v) -> {
                ((AlignOr) s).alignType = ((RbxEnumItem) v).name;
                s.changed("AlignType");
            }, PartClasses.enumConv("AlignType"))
            .property("LookAtPosition", "Vector3", (e, s) -> ((AlignOr) s).look, (e, s, v) -> {
                ((AlignOr) s).look = (LuaVector) v;
                s.changed("LookAtPosition");
            }, Conv.VECTOR3)
            .property("PrimaryAxis", "Vector3", (e, s) -> ((AlignOr) s).primary, (e, s, v) -> {
                ((AlignOr) s).primary = (LuaVector) v;
                s.changed("PrimaryAxis");
            }, Conv.VECTOR3)
            .property("SecondaryAxis", "Vector3", (e, s) -> ((AlignOr) s).secondary, (e, s, v) -> {
                ((AlignOr) s).secondary = (LuaVector) v;
                s.changed("SecondaryAxis");
            }, Conv.VECTOR3)
            .property("ReactionTorqueEnabled", "bool", (e, s) -> ((AlignOr) s).reaction, (e, s, v) -> {
                ((AlignOr) s).reaction = (Boolean) v;
                s.changed("ReactionTorqueEnabled");
            }, Conv.BOOL);

        ClassDesc lv = env.register(new ClassDesc("LinearVelocity", env.cls("Constraint"), true, false, e -> new LinVel(e, e.cls("LinearVelocity"))));
        moverProps(lv, null);
        lv.property("VelocityConstraintMode", "VelocityConstraintMode", (e, s) -> RbxEnumItem.get("VelocityConstraintMode", ((LinVel) s).mode).toLua(), (e, s, v) -> {
            ((LinVel) s).mode = ((RbxEnumItem) v).name;
            s.changed("VelocityConstraintMode");
        }, PartClasses.enumConv("VelocityConstraintMode"))
            .property("VectorVelocity", "Vector3", (e, s) -> ((LinVel) s).vectorVelocity, (e, s, v) -> {
                ((LinVel) s).vectorVelocity = (LuaVector) v;
                s.changed("VectorVelocity");
            }, Conv.VECTOR3)
            .property("LineVelocity", "float", (e, s) -> ((LinVel) s).lineVelocity, (e, s, v) -> {
                ((LinVel) s).lineVelocity = (Double) v;
                s.changed("LineVelocity");
            }, Conv.NUMBER)
            .property("LineDirection", "Vector3", (e, s) -> ((LinVel) s).lineDirection, (e, s, v) -> {
                ((LinVel) s).lineDirection = (LuaVector) v;
                s.changed("LineDirection");
            }, Conv.VECTOR3)
            .property("PlaneVelocity", "Vector2", (e, s) -> ((LinVel) s).planeVelocity.toLua(), (e, s, v) -> {
                ((LinVel) s).planeVelocity = (RbxVector2) v;
                s.changed("PlaneVelocity");
            }, VECTOR2)
            .property("PrimaryTangentAxis", "Vector3", (e, s) -> ((LinVel) s).primaryAxis, (e, s, v) -> {
                ((LinVel) s).primaryAxis = (LuaVector) v;
                s.changed("PrimaryTangentAxis");
            }, Conv.VECTOR3)
            .property("SecondaryTangentAxis", "Vector3", (e, s) -> ((LinVel) s).secondaryAxis, (e, s, v) -> {
                ((LinVel) s).secondaryAxis = (LuaVector) v;
                s.changed("SecondaryTangentAxis");
            }, Conv.VECTOR3)
            .property("MaxForce", "float", (e, s) -> ((LinVel) s).maxForce, (e, s, v) -> {
                ((LinVel) s).maxForce = (Double) v;
                s.changed("MaxForce");
            }, Conv.NUMBER)
            .property("RelativeTo", "ActuatorRelativeTo", (e, s) -> RbxEnumItem.get("ActuatorRelativeTo", ((LinVel) s).relativeTo).toLua(), (e, s, v) -> {
                ((LinVel) s).relativeTo = ((RbxEnumItem) v).name;
                s.changed("RelativeTo");
            }, PartClasses.enumConv("ActuatorRelativeTo"))
            .property("ForceLimitsEnabled", "bool", (e, s) -> ((LinVel) s).forceLimits, (e, s, v) -> {
                ((LinVel) s).forceLimits = (Boolean) v;
                s.changed("ForceLimitsEnabled");
            }, Conv.BOOL)
            .property("ForceLimitMode", "ForceLimitMode", (e, s) -> RbxEnumItem.get("ForceLimitMode", ((LinVel) s).forceLimitMode).toLua(), (e, s, v) -> {
                ((LinVel) s).forceLimitMode = ((RbxEnumItem) v).name;
                s.changed("ForceLimitMode");
            }, PartClasses.enumConv("ForceLimitMode"))
            .property("MaxAxesForce", "Vector3", (e, s) -> ((LinVel) s).maxAxes, (e, s, v) -> {
                ((LinVel) s).maxAxes = (LuaVector) v;
                s.changed("MaxAxesForce");
            }, Conv.VECTOR3)
            .property("MaxPlanarAxesForce", "Vector2", (e, s) -> ((LinVel) s).planarMax.toLua(), (e, s, v) -> {
                ((LinVel) s).planarMax = (RbxVector2) v;
                s.changed("MaxPlanarAxesForce");
            }, VECTOR2);

        ClassDesc av = env.register(new ClassDesc("AngularVelocity", env.cls("Constraint"), true, false, e -> new AngVel(e, e.cls("AngularVelocity"))));
        moverProps(av, null);
        av.property("AngularVelocity", "Vector3", (e, s) -> ((AngVel) s).angularVelocity, (e, s, v) -> {
            ((AngVel) s).angularVelocity = (LuaVector) v;
            s.changed("AngularVelocity");
        }, Conv.VECTOR3)
            .property("MaxTorque", "float", (e, s) -> ((AngVel) s).maxTorque, (e, s, v) -> {
                ((AngVel) s).maxTorque = (Double) v;
                s.changed("MaxTorque");
            }, Conv.NUMBER)
            .property("RelativeTo", "ActuatorRelativeTo", (e, s) -> RbxEnumItem.get("ActuatorRelativeTo", ((AngVel) s).relativeTo).toLua(), (e, s, v) -> {
                ((AngVel) s).relativeTo = ((RbxEnumItem) v).name;
                s.changed("RelativeTo");
            }, PartClasses.enumConv("ActuatorRelativeTo"))
            .property("ReactionTorqueEnabled", "bool", (e, s) -> ((AngVel) s).reactionTorque, (e, s, v) -> {
                ((AngVel) s).reactionTorque = (Boolean) v;
                s.changed("ReactionTorqueEnabled");
            }, Conv.BOOL);

        ClassDesc vf = env.register(new ClassDesc("VectorForce", env.cls("Constraint"), true, false, e -> new VecForce(e, e.cls("VectorForce"))));
        moverProps(vf, null);
        vf.property("Force", "Vector3", (e, s) -> ((VecForce) s).force, (e, s, v) -> {
            ((VecForce) s).force = (LuaVector) v;
            s.changed("Force");
        }, Conv.VECTOR3)
            .property("RelativeTo", "ActuatorRelativeTo", (e, s) -> RbxEnumItem.get("ActuatorRelativeTo", ((VecForce) s).relativeTo).toLua(), (e, s, v) -> {
                ((VecForce) s).relativeTo = ((RbxEnumItem) v).name;
                s.changed("RelativeTo");
            }, PartClasses.enumConv("ActuatorRelativeTo"))
            .property("ApplyAtCenterOfMass", "bool", (e, s) -> ((VecForce) s).atCenter, (e, s, v) -> {
                ((VecForce) s).atCenter = (Boolean) v;
                s.changed("ApplyAtCenterOfMass");
            }, Conv.BOOL);

        ClassDesc tq = env.register(new ClassDesc("Torque", env.cls("Constraint"), true, false, e -> new Trq(e, e.cls("Torque"))));
        moverProps(tq, null);
        tq.property("Torque", "Vector3", (e, s) -> ((Trq) s).torque, (e, s, v) -> {
            ((Trq) s).torque = (LuaVector) v;
            s.changed("Torque");
        }, Conv.VECTOR3)
            .property("RelativeTo", "ActuatorRelativeTo", (e, s) -> RbxEnumItem.get("ActuatorRelativeTo", ((Trq) s).relativeTo).toLua(), (e, s, v) -> {
                ((Trq) s).relativeTo = ((RbxEnumItem) v).name;
                s.changed("RelativeTo");
            }, PartClasses.enumConv("ActuatorRelativeTo"));

        ClassDesc lf = env.register(new ClassDesc("LineForce", env.cls("Constraint"), true, false, e -> new Line(e, e.cls("LineForce"))));
        moverProps(lf, null);
        lf.property("Magnitude", "float", (e, s) -> ((Line) s).magnitude, (e, s, v) -> {
            ((Line) s).magnitude = (Double) v;
            s.changed("Magnitude");
        }, Conv.NUMBER)
            .property("MaxForce", "float", (e, s) -> ((Line) s).maxForce, (e, s, v) -> {
                ((Line) s).maxForce = (Double) v;
                s.changed("MaxForce");
            }, Conv.NUMBER)
            .property("InverseSquareLaw", "bool", (e, s) -> ((Line) s).inverseSquare, (e, s, v) -> {
                ((Line) s).inverseSquare = (Boolean) v;
                s.changed("InverseSquareLaw");
            }, Conv.BOOL)
            .property("ApplyAtCenterOfMass", "bool", (e, s) -> ((Line) s).atCenter, (e, s, v) -> {
                ((Line) s).atCenter = (Boolean) v;
                s.changed("ApplyAtCenterOfMass");
            }, Conv.BOOL)
            .property("ReactionForceEnabled", "bool", (e, s) -> ((Line) s).reactionForce, (e, s, v) -> {
                ((Line) s).reactionForce = (Boolean) v;
                s.changed("ReactionForceEnabled");
            }, Conv.BOOL)
            .readonly("MaxAxesForce", "Vector3", (e, s) -> new LuaVector(0, 0, 0));
    }
}
