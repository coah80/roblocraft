package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;

final class PartClasses {
    private PartClasses() {}

    static RbxCFrame withPosition(RbxCFrame c, float x, float y, float z) {
        return new RbxCFrame(x, y, z, c.r00, c.r01, c.r02, c.r10, c.r11, c.r12, c.r20, c.r21, c.r22);
    }

    static float[] toOrientation(RbxCFrame c) {
        double x = Math.asin(-clamp(c.r12));
        double y, z;
        if (Math.abs(c.r12) < 0.99999) {
            y = Math.atan2(c.r02, c.r22);
            z = Math.atan2(c.r10, c.r11);
        } else {
            y = Math.atan2(-c.r20, c.r00);
            z = 0;
        }
        return new float[] {deg(x), deg(y), deg(z)};
    }

    static float[] toEulerXYZ(RbxCFrame c) {
        double y = Math.asin(clamp(c.r02));
        double x, z;
        if (Math.abs(c.r02) < 0.99999) {
            x = Math.atan2(-c.r12, c.r22);
            z = Math.atan2(-c.r01, c.r00);
        } else {
            x = Math.atan2(c.r21, c.r11);
            z = 0;
        }
        return new float[] {deg(x), deg(y), deg(z)};
    }

    static double clamp(double v) {
        return v < -1 ? -1 : v > 1 ? 1 : v;
    }

    static float deg(double radians) {
        float v = (float) Math.toDegrees(radians);
        return v == 0f ? 0f : v;
    }

    static RbxCFrame fromOrientation(float px, float py, float pz, double xd, double yd, double zd) {
        double x = Math.toRadians(xd), y = Math.toRadians(yd), z = Math.toRadians(zd);
        double cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y), cz = Math.cos(z), sz = Math.sin(z);
        double r00 = cy * cz + sy * sx * sz, r01 = -cy * sz + sy * sx * cz, r02 = sy * cx;
        double r10 = cx * sz, r11 = cx * cz, r12 = -sx;
        double r20 = -sy * cz + cy * sx * sz, r21 = sy * sz + cy * sx * cz, r22 = cy * cx;
        return new RbxCFrame(px, py, pz, (float) r00, (float) r01, (float) r02, (float) r10, (float) r11, (float) r12, (float) r20, (float) r21,
            (float) r22);
    }

    static RbxCFrame fromEulerXYZ(float px, float py, float pz, double xd, double yd, double zd) {
        double x = Math.toRadians(xd), y = Math.toRadians(yd), z = Math.toRadians(zd);
        double cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y), cz = Math.cos(z), sz = Math.sin(z);
        double r00 = cy * cz, r01 = -cy * sz, r02 = sy;
        double r10 = cx * sz + sx * sy * cz, r11 = cx * cz - sx * sy * sz, r12 = -sx * cy;
        double r20 = sx * sz - cx * sy * cz, r21 = sx * cz + cx * sy * sz, r22 = cx * cy;
        return new RbxCFrame(px, py, pz, (float) r00, (float) r01, (float) r02, (float) r10, (float) r11, (float) r12, (float) r20, (float) r21,
            (float) r22);
    }

    static final ClassDesc.Converter CFRAME = (env, p, v) -> {
        RbxCFrame c = RbxCFrame.from(v);
        if (c == null) throw Conv.bad(env, p, "CoordinateFrame", v);
        return c;
    };

    static final ClassDesc.Converter COLOR3 = (env, p, v) -> {
        RbxColor3 c = RbxColor3.from(v);
        if (c == null) throw Conv.bad(env, p, "Color3", v);
        return c;
    };

    static final ClassDesc.Converter BRICKCOLOR = (env, p, v) -> {
        RbxBrickColor c = RbxBrickColor.from(v);
        if (c == null) throw Conv.bad(env, p, "BrickColor", v);
        return c;
    };

    private static float[] trussSize(float x, float y, float z) {
        float longest = Math.max(2, Math.max(x, Math.max(y, z)));
        return x >= y && x >= z ? new float[] {longest, 2, 2} : y >= z ? new float[] {2, longest, 2} : new float[] {2, 2, longest};
    }
    static final String[] SURFACE_TO_ENUM = {"Smooth", "Studs", "Inlet", "Weld", "Glue", "Universal", "Hinge", "Motor", "SteppingMotor"};
    static final byte[] ENUM_TO_SURFACE = new byte[16];

    static {
        ENUM_TO_SURFACE[0] = 0;
        ENUM_TO_SURFACE[1] = 4;
        ENUM_TO_SURFACE[2] = 3;
        ENUM_TO_SURFACE[3] = 1;
        ENUM_TO_SURFACE[4] = 2;
        ENUM_TO_SURFACE[5] = 5;
        ENUM_TO_SURFACE[6] = 6;
        ENUM_TO_SURFACE[7] = 7;
        ENUM_TO_SURFACE[8] = 8;
        ENUM_TO_SURFACE[10] = 0;
    }

    static double assemblyMass(RbxEnv env, BasePart part) {
        var assembly = env.joints.assembly(part);
        return assembly.grounded && part.inWorld() ? Double.POSITIVE_INFINITY : assembly.mass;
    }

    static double reportedMass(RbxEnv env, BasePart part) { return part.massless && env.joints.assembly(part).root != part ? 0 : mass(part); }

    static LuaVector assemblyCom(RbxEnv env, BasePart part) {
        var center = env.joints.assembly(part).center;
        if (center == null || !part.inWorld()) return worldCenterOfMass(part);
        return center;
    }

    static ClassDesc.Converter enumConv(String enumName) {
        return (env, p, v) -> RbxEnumItem.coerce(env.currentThread(), enumName, v, p);
    }

    static BasePart bp(Instance i) {
        return (BasePart) i;
    }

    static void register(RbxEnv env, ClassDesc inst) {
        ClassDesc pv = env.cls("PVInstance");
        pv.method("GetPivot", (e, s, a) -> {
            if (s instanceof BasePart b) return a.push(b.cframe.mul(b.pivotOffset).toLua());
            if (s instanceof Model m) return a.push(ModelMethods.pivot(m).toLua());
            return a.push(RbxCFrame.IDENTITY.toLua());
        }).method("PivotTo", (e, s, a) -> {
            a.need(1);
            RbxCFrame c = RbxCFrame.from(a.get(1));
            if (c == null) throw a.fail("Unable to cast %s to CoordinateFrame", RbxEnv.typeName(a.L, a.get(1)));
            if (s instanceof BasePart b) b.setCFrame(c.mul(b.pivotOffset.inverse()));
            else if (s instanceof Model m) ModelMethods.pivotTo(m, c);
            return 0;
        });

        ClassDesc base = env.register(new ClassDesc("BasePart", pv, false, false, null));
        base.property("CFrame", "CFrame", (e, s) -> bp(s).cframe.toLua(), (e, s, v) -> bp(s).setCFrame((RbxCFrame) v), CFRAME)
            .property("Position", "Vector3", (e, s) -> bp(s).position(), (e, s, v) -> {
                LuaVector p = (LuaVector) v;
                bp(s).place(withPosition(bp(s).cframe, p.x, p.y, p.z));
            }, Conv.VECTOR3)
            .property("Orientation", "Vector3", (e, s) -> {
                float[] o = toOrientation(bp(s).cframe);
                return new LuaVector(o[0], o[1], o[2]);
            }, (e, s, v) -> {
                LuaVector o = (LuaVector) v;
                RbxCFrame c = bp(s).cframe;
                bp(s).place(fromOrientation(c.x, c.y, c.z, o.x, o.y, o.z));
            }, Conv.VECTOR3)
            .property("Rotation", "Vector3", (e, s) -> {
                float[] o = toEulerXYZ(bp(s).cframe);
                return new LuaVector(o[0], o[1], o[2]);
            }, (e, s, v) -> {
                LuaVector o = (LuaVector) v;
                RbxCFrame c = bp(s).cframe;
                bp(s).place(fromEulerXYZ(c.x, c.y, c.z, o.x, o.y, o.z));
            }, Conv.VECTOR3)
            .property("Size", "Vector3", (e, s) -> new LuaVector(bp(s).sx, bp(s).sy, bp(s).sz), (e, s, v) -> {
                LuaVector z = (LuaVector) v;
                float ox = bp(s).sx, oy = bp(s).sy, oz = bp(s).sz;
                if (bp(s).isA("TrussPart")) { float[] truss = trussSize(z.x, z.y, z.z); bp(s).setSize(truss[0], truss[1], truss[2]); }
                else bp(s).setSize(z.x, z.y, z.z);
                if (ox != bp(s).sx || oy != bp(s).sy || oz != bp(s).sz) {
                    s.changed("AssemblyMass", false);
                    s.changed("Mass", false);
                }
            }, Conv.VECTOR3)
            .property("Anchored", "bool", (e, s) -> bp(s).anchored, (e, s, v) -> {if(bp(s).anchored!=(Boolean)v){bp(s).set("Anchored", () -> bp(s).anchored = (Boolean) v);e.joints.dirty();}}, Conv.BOOL)
            .property("CanCollide", "bool", (e, s) -> bp(s).canCollide, (e, s, v) -> bp(s).set("CanCollide", () -> bp(s).canCollide = (Boolean) v),
                Conv.BOOL)
            .property("CanTouch", "bool", (e, s) -> bp(s).canTouch, (e, s, v) -> bp(s).set("CanTouch", () -> bp(s).canTouch = (Boolean) v), Conv.BOOL)
            .property("CanQuery", "bool", (e, s) -> bp(s).canQuery, (e, s, v) -> bp(s).set("CanQuery", () -> bp(s).canQuery = (Boolean) v), Conv.BOOL)
            .property("Locked", "bool", (e, s) -> bp(s).locked, (e, s, v) -> bp(s).set("Locked", () -> bp(s).locked = (Boolean) v), Conv.BOOL)
            .property("Massless", "bool", (e, s) -> bp(s).massless, (e, s, v) -> bp(s).set("Massless", () -> bp(s).massless = (Boolean) v), Conv.BOOL)
            .property("Transparency", "float", (e, s) -> (double) bp(s).transparency, (e, s, v) -> bp(s).set("Transparency",
                () -> bp(s).transparency = (float) (double) (Double) v), Conv.FLOAT)
            .property("Reflectance", "float", (e, s) -> (double) bp(s).reflectance, (e, s, v) -> bp(s).set("Reflectance",
                () -> bp(s).reflectance = (float) (double) (Double) v), Conv.FLOAT)
            .property("Color", "Color3", (e, s) -> bp(s).color.toLua(), (e, s, v) -> {
                bp(s).set("Color", () -> bp(s).color = ((RbxColor3) v).truncatedToBytes());
                s.changed("BrickColor");
            }, COLOR3)
            .property("BrickColor", "BrickColor", (e, s) -> RbxBrickColor.nearest(bp(s).color).toLua(), (e, s, v) -> {
                bp(s).set("Color", () -> bp(s).color = ((RbxBrickColor) v).color);
                s.changed("BrickColor");
            }, BRICKCOLOR)
            .property("Material", "Material", (e, s) -> RbxEnumItem.get("Material", bp(s).material).toLua(),
                (e, s, v) -> bp(s).set("Material", () -> bp(s).material = ((RbxEnumItem) v).name), enumConv("Material"))
            .property("AssemblyLinearVelocity", "Vector3", (e, s) -> bp(s).velocity, (e, s, v) -> bp(s).set("AssemblyLinearVelocity",
                () -> bp(s).velocity = (LuaVector) v), Conv.VECTOR3)
            .property("AssemblyAngularVelocity", "Vector3", (e, s) -> bp(s).angularVelocity, (e, s, v) -> bp(s).set("AssemblyAngularVelocity",
                () -> bp(s).angularVelocity = (LuaVector) v), Conv.VECTOR3)
            .readonly("AssemblyMass", "float", (e, s) -> assemblyMass(e, bp(s)))
            .event("Touched", s -> s.event("Touched"))
            .event("TouchEnded", s -> s.event("TouchEnded"))
            .method("GetTouchingParts", (e, s, a) -> Classes.pushList(e, a, new ArrayList<>(bp(s).touching)))
            .method("GetMass", (e, s, a) -> a.push(reportedMass(e, bp(s))))
            .method("BreakJoints", (e, s, a) -> {
                e.joints.breakJoints(bp(s));
                e.host.partChanged(bp(s), "BreakJoints");
                return 0;
            })
            .method("ApplyImpulse", (e, s, a) -> {
                Object v = a.required(1);
                if (!(v instanceof LuaVector)) throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
                bp(s).pendingImpulse = (LuaVector) v;
                e.host.partChanged(bp(s), "ApplyImpulse");
                return 0;
            })
            .method("SetNetworkOwner", (e, s, a) -> {
                networkCheck(a, bp(s));
                Object o = a.get(1);
                Player owner = null;
                if (o != null) {
                    Instance i = a.instance(1);
                    if (!(i instanceof Player p)) throw a.fail("Unable to cast Instance to Player");
                    owner = p;
                }
                bp(s).netOwner = owner;
                bp(s).netHeld = owner == null;
                e.host.setNetworkOwner(bp(s), owner);
                return 0;
            })
            .method("GetNetworkOwner", (e, s, a) -> {
                networkCheck(a, bp(s));
                Player owner = e.host.networkOwner(bp(s));
                return a.pushInstance(owner != null ? owner : e.ownerWrites.owner(bp(s)));
            })
            .method("SetNetworkOwnershipAuto", (e, s, a) -> {
                networkCheck(a, bp(s));
                bp(s).netOwner = null;
                bp(s).netHeld = false;
                e.host.setNetworkOwnershipAuto(bp(s));
                return 0;
            })
            .method("GetNetworkOwnershipAuto", (e, s, a) -> {
                networkCheck(a, bp(s));
                a.L.lua_pushboolean(e.host.networkOwnershipAuto(bp(s)));
                return 1;
            })
            .method("CanSetNetworkOwnership", (e, s, a) -> {
                BasePart b = bp(s);
                if (!b.inWorld()) {
                    a.L.lua_pushboolean(false);
                    a.L.lua_pushstring("Can only call Network Ownership API on a part that is descendent of Workspace");
                    return 2;
                }
                if (b.anchored) {
                    a.L.lua_pushboolean(false);
                    a.L.lua_pushstring("Network Ownership API cannot be called on Anchored parts or parts welded to Anchored parts.");
                    return 2;
                }
                a.L.lua_pushboolean(true);
                return 1;
            })
            .method("CanCollideWith", (e, s, a) -> {
                BasePart o = (BasePart) a.instance(1);
                if (!bp(s).inWorld() || !o.inWorld()) throw a.fail("CanCollideWith expects both parts to be descendants of the same WorldRoot.");
                a.L.lua_pushboolean(bp(s).canCollide && o.canCollide && e.collide(bp(s),o));
                return 1;
            });
        base.alias("Velocity", "AssemblyLinearVelocity").alias("RotVelocity", "AssemblyAngularVelocity")
            .alias("getMass", "GetMass").alias("breakJoints", "BreakJoints").alias("touched", "Touched");
        base.property("CollisionGroup","string",(e,s)->bp(s).collisionGroup,(e,s,v)->CollisionGroups.assign(bp(s),(String)v),Conv.STRING)
        .method("GetTouchingParts",(e,s,a)->{BasePart p=bp(s);ArrayList<Instance> result=new ArrayList<>(p.touching);boolean interest=p.canTouch&&TouchTracker.listening(p);if((p.canCollide||interest)&&p.inWorld())for(Instance i:e.queries.overlap(new QueryGeometry.Shape(p),null,p,true,false))if(i instanceof BasePart b&&(p.canCollide&&b.canCollide||interest&&b.canTouch)&&!result.contains(i))result.add(i);return Classes.pushList(e,a,result);});
        base.readonly("AssemblyRootPart", "BasePart", (e, s) -> bp(s).inWorld() ? e.joints.assemblyRoot(bp(s)).userdata(e) : null)
            .readonly("AssemblyCenterOfMass", "Vector3", (e, s) -> assemblyCom(e, bp(s)))
            .property("RootPriority", "int", (e, s) -> (double) bp(s).rootPriority, (e, s, v) -> {
                bp(s).rootPriority = (int) (double) (Double) v;
                e.joints.partChanged(bp(s));
                e.host.partChanged(bp(s), "RootPriority");
                s.changed("RootPriority");
            }, Conv.INT)
            .method("IsGrounded", (e, s, a) -> {
                a.L.lua_pushboolean(e.joints.assembly(bp(s)).grounded);
                return 1;
            })
            .method("GetJoints", (e, s, a) -> Classes.pushList(e, a, e.joints.jointsOf(bp(s))))
            .method("GetNoCollisionConstraints", (e, s, a) -> Classes.pushList(e, a, e.joints.noCollisionsOf(bp(s))))
            .method("GetConnectedParts", (e, s, a) -> {
                boolean recursive = a.get(1) instanceof Boolean b && b;
                var set = new java.util.LinkedHashSet<BasePart>();
                e.joints.connectedParts(set, bp(s), recursive);
                return Classes.pushList(e, a, new ArrayList<Instance>(set));
            })
            .method("GetRootPart", (e, s, a) -> a.pushInstance(bp(s).inWorld() ? e.joints.assemblyRoot(bp(s)) : null))
            .method("Resize", (e, s, a) -> {
                a.need(2);
                RbxEnumItem face = RbxEnumItem.coerce(a.L, "NormalId", a.get(1), "normalId");
                double delta = a.number(2);
                BasePart p = bp(s);
                int axis = face.name.equals("Right") || face.name.equals("Left") ? 0 : face.name.equals("Top") || face.name.equals("Bottom") ? 1 : 2;
                double sign = face.name.equals("Right") || face.name.equals("Top") || face.name.equals("Back") ? 1 : -1;
                double[] size = {p.sx, p.sy, p.sz};
                if (size[axis] + delta <= 0) {
                    a.L.lua_pushboolean(false);
                    return 1;
                }
                size[axis] += delta;
                float[] shift = new float[3];
                shift[axis] = (float) (sign * delta / 2);
                ((ClassDesc.Property) s.cls.member("Size")).setter.set(e, s, new LuaVector((float) size[0], (float) size[1], (float) size[2]));
                p.setCFrame(p.cframe.mul(new com.roblocraft.luau.env.types.RbxCFrame(shift[0], shift[1], shift[2])));
                a.L.lua_pushboolean(true);
                return 1;
            })
            .method("MakeJoints", (e, s, a) -> {
                e.joints.makeJoints(bp(s));
                return 0;
            })
            .method("ApplyImpulseAtPosition", (e, s, a) -> {
                Object imp = a.required(1), at = a.required(2);
                if (!(imp instanceof LuaVector) || !(at instanceof LuaVector)) throw a.fail("Vector3 expected");
                BasePart p = bp(s);
                p.pendingImpulse = (LuaVector) imp;
                p.pendingImpulseAt = (LuaVector) at;
                e.host.partChanged(p, "ApplyImpulse");
                return 0;
            })
            .method("ApplyAngularImpulse", (e, s, a) -> {
                Object v = a.required(1);
                if (!(v instanceof LuaVector)) throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
                BasePart p = bp(s);
                p.pendingAngularImpulse = (LuaVector) v;
                e.host.partChanged(p, "ApplyImpulse");
                return 0;
            });
        base.alias("makeJoints", "MakeJoints");
        base.property("PivotOffset", "CFrame", (e, s) -> bp(s).pivotOffset.toLua(), (e, s, v) -> {
            bp(s).pivotOffset = (RbxCFrame) v;
            s.changed("PivotOffset");
        }, CFRAME);
        base.members.put("ExtentsCFrame", new ClassDesc.Property("ExtentsCFrame", "CFrame", (e, s) -> bp(s).bodyFrame().toLua(), null, null, true, false));
        base.property("CustomPhysicalProperties", "PhysicalProperties", (e, s) -> {
            com.roblocraft.luau.env.types.RbxPhysicalProperties p = bp(s).customPhys;
            return p == null ? null : p.toLua();
        }, (e, s, v) -> {
            BasePart b = bp(s);
            if (java.util.Objects.equals(b.customPhys, v)) return;
            b.customPhys = com.roblocraft.luau.env.types.RbxPhysicalProperties.DEFAULT.equals(v) ? null : (com.roblocraft.luau.env.types.RbxPhysicalProperties) v;
            e.joints.partChanged(b);
            e.host.partChanged(b, "CustomPhysicalProperties");
            s.changed("CustomPhysicalProperties");
        }, (e, p, v) -> {
            if (v == null) return null;
            com.roblocraft.luau.env.types.RbxPhysicalProperties x = com.roblocraft.luau.env.types.RbxPhysicalProperties.from(v);
            if (x == null) throw Conv.bad(e, p, "PhysicalProperties", v);
            return x;
        });
        base.readonly("CurrentPhysicalProperties", "PhysicalProperties", (e, s) -> {
            BasePart b = bp(s);
            return (b.customPhys != null ? b.customPhys : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(b.material)).toLua();
        });
        base.property("Elasticity", "float", (e, s) -> {
            BasePart b = bp(s);
            return (double) (b.customPhys != null ? b.customPhys.elasticity : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(b.material).elasticity);
        }, (e, s, v) -> {
            BasePart b = bp(s);
            double f = (Double) v;
            com.roblocraft.luau.env.types.RbxPhysicalProperties c = b.customPhys != null ? b.customPhys
                : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(b.material);
            b.customPhys = com.roblocraft.luau.env.types.RbxPhysicalProperties.clamped(c.density, c.friction, (float) f, c.frictionWeight, c.elasticityWeight,
                c.acousticAbsorption);
            e.host.partChanged(b, "Elasticity");
            s.changed("Elasticity");
        }, Conv.FLOAT);
        base.property("Friction", "float", (e, s) -> {
            BasePart b = bp(s);
            return (double) (b.customPhys != null ? b.customPhys.friction : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(b.material).friction);
        }, (e, s, v) -> {
            BasePart b = bp(s);
            double f = (Double) v;
            com.roblocraft.luau.env.types.RbxPhysicalProperties c = b.customPhys != null ? b.customPhys
                : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(b.material);
            b.customPhys = com.roblocraft.luau.env.types.RbxPhysicalProperties.clamped(c.density, (float) f, c.elasticity, c.frictionWeight, c.elasticityWeight,
                c.acousticAbsorption);
            e.host.partChanged(b, "Friction");
            s.changed("Friction");
        }, Conv.FLOAT);
        base.readonly("Mass", "float", (e, s) -> reportedMass(e, bp(s)));
        base.readonly("CenterOfMass", "Vector3", (e, s) -> { float[] c = bp(s).localCenterOfMass(); return c == null ? new LuaVector(0f, 0f, 0f) : new LuaVector(c[0], c[1], c[2]); });
        base.property("CastShadow", "bool", (e, s) -> {
            Object v = s.gen.get("CastShadow");
            return v == null || (Boolean) v;
        }, (e, s, v) -> {
            s.gen.put("CastShadow", v);
            s.changed("CastShadow");
        }, Conv.BOOL)
            .property("AudioCanCollide", "bool", (e, s) -> {
                Object v = s.gen.get("AudioCanCollide");
                return v == null || (Boolean) v;
            }, (e, s, v) -> {
                s.gen.put("AudioCanCollide", v);
                s.changed("AudioCanCollide");
            }, Conv.BOOL)
            .property("EnableFluidForces", "bool", (e, s) -> {
                Object v = s.gen.get("EnableFluidForces");
                return v == null || (Boolean) v;
            }, (e, s, v) -> {
                s.gen.put("EnableFluidForces", v);
                s.changed("EnableFluidForces");
            }, Conv.BOOL)
            .readonly("ExtentsSize", "Vector3", (e, s) -> new LuaVector(bp(s).sx, bp(s).sy, bp(s).sz))
            .readonly("ResizeableFaces", "Faces", (e, s) -> com.roblocraft.luau.env.types.RbxTypes.facesValue(63))
            .readonly("ResizeIncrement", "int", (e, s) -> bp(s).isA("TrussPart") ? 2.0 : 1.0)
            .property("CollisionGroupId", "int", (e, s) -> s.gen.get("_collisionGroupId") instanceof Double raw ? raw : (double) Math.max(0, e.collisionGroups.id(bp(s).collisionGroup)), (e, s, v) -> {
                int id = ((Number) v).intValue();
                if (id >= 0 && id < CollisionGroups.MAX && e.collisionGroups.names[id] != null) {
                    s.gen.remove("_collisionGroupId");
                    CollisionGroups.assign(bp(s), e.collisionGroups.names[id]);
                } else s.gen.put("_collisionGroupId", (double) id);
            }, Conv.INT);
        base.property("SpecificGravity", "float", (e, s) -> {
            BasePart b = bp(s);
            return (double) (b.customPhys != null ? b.customPhys.density : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(b.material).density);
        }, (e, s, v) -> {
            BasePart b = bp(s);
            double d = (Double) v;
            com.roblocraft.luau.env.types.RbxPhysicalProperties c = b.customPhys != null ? b.customPhys
                : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(b.material);
            b.customPhys = com.roblocraft.luau.env.types.RbxPhysicalProperties.clamped((float) d, c.friction, c.elasticity, c.frictionWeight, c.elasticityWeight,
                c.acousticAbsorption);
            e.joints.partChanged(b);
            e.host.partChanged(b, "SpecificGravity");
            s.changed("SpecificGravity");
        }, Conv.FLOAT);

        String[] SURFACE_PROPS = {"TopSurface", "BottomSurface", "BackSurface", "FrontSurface", "RightSurface", "LeftSurface"};
        for (int i = 0; i < 6; i++) {
            int face = i;
            base.property(SURFACE_PROPS[i], "SurfaceType", (e, s) -> RbxEnumItem.get("SurfaceType", SURFACE_TO_ENUM[bp(s).surface[face]]).toLua(), (e, s, v) -> {
                bp(s).surface[face] = ENUM_TO_SURFACE[((RbxEnumItem) v).value];
                e.host.partChanged(bp(s), SURFACE_PROPS[face]);
                s.changed(SURFACE_PROPS[face]);
            }, enumConv("SurfaceType"));
        }

        ClassDesc formFactor = env.register(new ClassDesc("FormFactorPart", base, false, false, null));
        formFactor.property("FormFactor","FormFactor",(e,s)->RbxEnumItem.get("FormFactor",bp(s).formFactor).toLua(),(e,s,v)->{String n=((RbxEnumItem)v).name;if(n.equals(bp(s).formFactor))return;bp(s).formFactor=n;s.changed("FormFactor");},enumConv("FormFactor")).alias("formFactor","FormFactor");
        ClassDesc part = env.register(new ClassDesc("Part", formFactor, true, false, e -> new BasePart(e, e.cls("Part"))));
        part.property("Shape", "PartType", (e, s) -> RbxEnumItem.get("PartType", bp(s).shape).toLua(),
            (e, s, v) -> bp(s).set("Shape", () -> bp(s).shape = ((RbxEnumItem) v).name), enumConv("PartType"));
        ClassDesc spawn = env.register(new ClassDesc("SpawnLocation", part, true, false, e -> new BasePart(e, e.cls("SpawnLocation"))));
        spawn.property("Neutral", "bool", (e, s) -> bp(s).neutral, (e, s, v) -> bp(s).set("Neutral", () -> bp(s).neutral = (Boolean) v), Conv.BOOL)
            .property("Duration", "int", (e, s) -> (double) bp(s).forceFieldDuration,
                (e, s, v) -> bp(s).set("Duration", () -> bp(s).forceFieldDuration = (int) (double) (Double) v), Conv.INT)
            .property("Enabled", "bool", (e, s) -> bp(s).spawnEnabled, (e, s, v) -> bp(s).set("Enabled", () -> bp(s).spawnEnabled = (Boolean) v),
                Conv.BOOL)
            .property("TeamColor", "BrickColor", (e, s) -> bp(s).spawnTeamColor.toLua(),
                (e, s, v) -> bp(s).set("TeamColor", () -> bp(s).spawnTeamColor = (RbxBrickColor) v), BRICKCOLOR)
            .property("AllowTeamChangeOnTouch", "bool", (e, s) -> bp(s).allowTeamChangeOnTouch,
                (e, s, v) -> bp(s).set("AllowTeamChangeOnTouch", () -> bp(s).allowTeamChangeOnTouch = (Boolean) v), Conv.BOOL);
        env.register(new ClassDesc("WedgePart", formFactor, true, false, e -> {
            BasePart b = new BasePart(e, e.cls("WedgePart"));
            b.shape = "Wedge";
            b.surface[0] = 0;
            return b;
        }));
        env.register(new ClassDesc("CornerWedgePart", base, true, false, e -> {
            BasePart b = new BasePart(e, e.cls("CornerWedgePart"));
            b.shape = "CornerWedge";
            b.sx = 2;
            b.sy = 2;
            b.sz = 2;
            java.util.Arrays.fill(b.surface, (byte) 0);
            return b;
        }));
        env.register(new ClassDesc("TrussPart", base, true, false, e -> {
            BasePart b = new BasePart(e, e.cls("TrussPart"));
            b.sx = 2;
            b.sy = 2;
            b.sz = 2;
            java.util.Arrays.fill(b.surface, (byte) 5);
            return b;
        }));
    }

    static void networkCheck(Args a, BasePart b) {
        if (b.anchored) throw a.fail("Network Ownership API cannot be called on Anchored parts or parts welded to Anchored parts.");
        if (!b.inWorld()) throw a.fail("Can only call Network Ownership API on a part that is descendent of Workspace");
    }

    static double mass(BasePart p) { return (double) (float) p.robloxMass(); }

    static com.roblocraft.luau.vm.LuaVector worldCenterOfMass(BasePart p) {
        float[] c = p.localCenterOfMass();
        if (c == null) return p.position();
        float[] w = p.cframe.pointToWorld(c[0], c[1], c[2]);
        return new com.roblocraft.luau.vm.LuaVector(w[0], w[1], w[2]);
    }
}
