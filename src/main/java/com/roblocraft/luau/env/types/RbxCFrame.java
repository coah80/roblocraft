package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public final class RbxCFrame {
    public final float x, y, z;
    public final float r00, r01, r02, r10, r11, r12, r20, r21, r22;

    public static final RbxCFrame IDENTITY = new RbxCFrame(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f);

    static final Meta.Type<RbxCFrame> TYPE = new Meta.Type<>("CFrame", RbxTypes.TAG_CFRAME, RbxCFrame.class);

    private static final float HALF_PI = (float) (Math.PI / 2);

    public RbxCFrame(float x, float y, float z, float r00, float r01, float r02, float r10, float r11, float r12, float r20, float r21,
        float r22) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.r00 = r00;
        this.r01 = r01;
        this.r02 = r02;
        this.r10 = r10;
        this.r11 = r11;
        this.r12 = r12;
        this.r20 = r20;
        this.r21 = r21;
        this.r22 = r22;
    }

    public RbxCFrame(float x, float y, float z) {
        this(x, y, z, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f);
    }

    private RbxCFrame(float x, float y, float z, float[] m) {
        this(x, y, z, m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8]);
    }

    public static RbxCFrame from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxCFrame check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxCFrame opt(LuaState L, int idx, RbxCFrame def) {
        return TYPE.opt(L, idx, def);
    }

    public static RbxCFrame to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    float[] rot() {
        return new float[] {r00, r01, r02, r10, r11, r12, r20, r21, r22};
    }

    static float[] mul3(float[] a, float[] b) {
        float[] r = new float[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }
        return r;
    }

    public LuaVector position() {
        return new LuaVector(x, y, z);
    }

    public RbxCFrame rotation() {
        return new RbxCFrame(0f, 0f, 0f, r00, r01, r02, r10, r11, r12, r20, r21, r22);
    }

    public RbxCFrame withPosition(float px, float py, float pz) {
        return new RbxCFrame(px, py, pz, r00, r01, r02, r10, r11, r12, r20, r21, r22);
    }

    public LuaVector rightVector() {
        return new LuaVector(r00, r10, r20);
    }

    public LuaVector upVector() {
        return new LuaVector(r01, r11, r21);
    }

    public LuaVector zVector() {
        return new LuaVector(r02, r12, r22);
    }

    public LuaVector lookVector() {
        return new LuaVector(-r02, -r12, -r22);
    }

    public RbxCFrame mul(RbxCFrame o) {
        return new RbxCFrame(
            r00 * o.x + r01 * o.y + r02 * o.z + x,
            r10 * o.x + r11 * o.y + r12 * o.z + y,
            r20 * o.x + r21 * o.y + r22 * o.z + z,
            r00 * o.r00 + r01 * o.r10 + r02 * o.r20,
            r00 * o.r01 + r01 * o.r11 + r02 * o.r21,
            r00 * o.r02 + r01 * o.r12 + r02 * o.r22,
            r10 * o.r00 + r11 * o.r10 + r12 * o.r20,
            r10 * o.r01 + r11 * o.r11 + r12 * o.r21,
            r10 * o.r02 + r11 * o.r12 + r12 * o.r22,
            r20 * o.r00 + r21 * o.r10 + r22 * o.r20,
            r20 * o.r01 + r21 * o.r11 + r22 * o.r21,
            r20 * o.r02 + r21 * o.r12 + r22 * o.r22
        );
    }

    public float[] pointToWorld(float px, float py, float pz) {
        return new float[] {
            (r00 * px + r01 * py + r02 * pz) + x,
            (r10 * px + r11 * py + r12 * pz) + y,
            (r20 * px + r21 * py + r22 * pz) + z
        };
    }

    public float[] vectorToWorld(float px, float py, float pz) {
        return new float[] {r00 * px + r01 * py + r02 * pz, r10 * px + r11 * py + r12 * pz, r20 * px + r21 * py + r22 * pz};
    }

    public float[] pointToObject(float px, float py, float pz) {
        return vectorToObject(px - x, py - y, pz - z);
    }

    public float[] vectorToObject(float px, float py, float pz) {
        return new float[] {r00 * px + r10 * py + r20 * pz, r01 * px + r11 * py + r21 * pz, r02 * px + r12 * py + r22 * pz};
    }

    public LuaVector pointToWorld(LuaVector v) {
        return new LuaVector(
            (r00 * v.x + r01 * v.y + r02 * v.z) + x,
            (r10 * v.x + r11 * v.y + r12 * v.z) + y,
            (r20 * v.x + r21 * v.y + r22 * v.z) + z
        );
    }

    public RbxCFrame inverse() {
        return new RbxCFrame(
            -(r00 * x + r10 * y + r20 * z),
            -(r01 * x + r11 * y + r21 * z),
            -(r02 * x + r12 * y + r22 * z),
            r00, r10, r20, r01, r11, r21, r02, r12, r22
        );
    }

    public RbxCFrame add(LuaVector v) {
        return withPosition(x + v.x, y + v.y, z + v.z);
    }

    public RbxCFrame sub(LuaVector v) {
        return withPosition(x - v.x, y - v.y, z - v.z);
    }

    public float[] quaternion() {
        float[] v = new float[4];
        float t = r00 + r11 + r22;
        if (t > 0f) {
            float s = (float) Math.sqrt(t + 1.0f);
            float inv = 0.5f / s;
            v[3] = s * 0.5f;
            v[0] = (r21 - r12) * inv;
            v[1] = (r02 - r20) * inv;
            v[2] = (r10 - r01) * inv;
        } else if (r00 > r11 && r00 > r22) {
            float s = (float) Math.sqrt(((r00 + 1.0f) - r11) - r22);
            float inv = 0.5f / -s;
            v[0] = -s * 0.5f;
            v[1] = (r10 + r01) * inv;
            v[2] = (r20 + r02) * inv;
            v[3] = (r21 - r12) * inv;
        } else if (r11 > r22) {
            float s = (float) Math.sqrt(((r11 + 1.0f) - r00) - r22);
            float inv = 0.5f / -s;
            v[1] = -s * 0.5f;
            v[0] = (r01 + r10) * inv;
            v[2] = (r21 + r12) * inv;
            v[3] = (r02 - r20) * inv;
        } else {
            float s = (float) Math.sqrt(((r22 + 1.0f) - r00) - r11);
            float inv = 0.5f / -s;
            v[2] = -s * 0.5f;
            v[0] = (r02 + r20) * inv;
            v[1] = (r12 + r21) * inv;
            v[3] = (r10 - r01) * inv;
        }
        return v;
    }

    static float[] quatMatrix(float qx, float qy, float qz, float qw) {
        float n = qx * qx + qy * qy + qz * qz + qw * qw;
        float inv = 1.0f / (float) Math.sqrt(n);
        qx *= inv;
        qy *= inv;
        qz *= inv;
        qw *= inv;
        float xx = 2.0f * qx * qx;
        float xy = 2.0f * qx * qy;
        float xz = 2.0f * qx * qz;
        float xw = 2.0f * qx * qw;
        float yy = 2.0f * qy * qy;
        float yz = 2.0f * qy * qz;
        float yw = 2.0f * qy * qw;
        float zz = 2.0f * qz * qz;
        float zw = 2.0f * qz * qw;
        return new float[] {1.0f - (yy + zz), xy - zw, xz + yw, xy + zw, 1.0f - (xx + zz), yz - xw, xz - yw, yz + xw, 1.0f - (xx + yy)};
    }

    public static RbxCFrame fromQuaternion(float px, float py, float pz, float qx, float qy, float qz, float qw) {
        return new RbxCFrame(px, py, pz, quatMatrix(qx, qy, qz, qw));
    }

    static float[] axisTrig(float angle) {
        float a = (float) angle;
        return new float[] {(float) Math.cos(a), (float) Math.sin(a)};
    }

    static float[] axisMatrix(int axis, float angle) {
        float[] t = axisTrig(angle);
        float c = t[0], s = t[1];
        return switch (axis) {
            case 0 -> new float[] {1f, 0f, 0f, 0f, c, -s, 0f, s, c};
            case 1 -> new float[] {c, 0f, s, 0f, 1f, 0f, -s, 0f, c};
            default -> new float[] {c, -s, 0f, s, c, 0f, 0f, 0f, 1f};
        };
    }

    static final int[][] ORDERS = {{0, 1, 2}, {0, 2, 1}, {1, 2, 0}, {1, 0, 2}, {2, 0, 1}, {2, 1, 0}};

    public static RbxCFrame fromEulerAngles(float rx, float ry, float rz, int order) {
        int[] o = ORDERS[order < 0 || order > 5 ? 0 : order];
        if (o == ORDERS[0]) return new RbxCFrame(0f, 0f, 0f, eulerXYZ(rx, ry, rz));
        float[] a = {rx, ry, rz};
        float[] m = mul3(mul3(axisMatrix(o[0], a[o[0]]), axisMatrix(o[1], a[o[1]])), axisMatrix(o[2], a[o[2]]));
        return new RbxCFrame(0f, 0f, 0f, m);
    }

    static float[] eulerXYZ(float rx, float ry, float rz) {
        float[] tx = axisTrig(rx), ty = axisTrig(ry), tz = axisTrig(rz);
        float cx = tx[0], sx = tx[1], cy = ty[0], sy = ty[1], cz = tz[0], sz = tz[1];
        float sxsy = sx * sy, cxsy = cx * sy;
        return new float[] {
            cy * cz, -(cy * sz), sy,
            sxsy * cz + cx * sz, cx * cz - sxsy * sz, -(cy * sx),
            sx * sz - cxsy * cz, cz * sx + cxsy * sz, cx * cy};
    }

    public static RbxCFrame fromEulerAnglesXYZ(float rx, float ry, float rz) {
        return fromEulerAngles(rx, ry, rz, 0);
    }

    public static RbxCFrame fromEulerAnglesYXZ(float rx, float ry, float rz) {
        return fromEulerAngles(rx, ry, rz, 3);
    }

    public float[] toEulerAngles(int order) {
        int[] o = ORDERS[order < 0 || order > 5 ? 0 : order];
        int i = o[0], j = o[1], k = o[2];
        float s = (order == 0 || order == 2 || order == 4) ? 1f : -1f;
        float[] m = rot();
        float v = s * m[i * 3 + k];
        float a, b, c;
        if (v < 0.9999996f) {
            if (v > -0.9999996f) {
                a = (float) Math.atan2(-s * m[j * 3 + k], m[k * 3 + k]);
                b = (float) Math.asin(v);
                c = (float) Math.atan2(-s * m[i * 3 + j], m[i * 3 + i]);
            } else {
                a = (float) Math.atan2(-s * m[j * 3 + i], m[j * 3 + j]);
                b = -HALF_PI;
                c = 0f;
            }
        } else {
            a = (float) Math.atan2(s * m[j * 3 + i], m[j * 3 + j]);
            b = HALF_PI;
            c = 0f;
        }
        float[] r = new float[3];
        r[i] = a;
        r[j] = b;
        r[k] = c;
        return r;
    }

    public static RbxCFrame fromAxisAngle(LuaVector axisIn, float radians) {
        LuaVector axis = RbxVector3.unit(axisIn);
        float[] t = axisTrig(radians);
        float fCos = t[0], fSin = t[1];
        float omc = 1.0f - fCos;
        float x2 = axis.x * axis.x;
        float y2 = axis.y * axis.y;
        float z2 = axis.z * axis.z;
        float xym = axis.x * axis.y * omc;
        float xzm = axis.x * axis.z * omc;
        float yzm = axis.y * axis.z * omc;
        float xs = axis.x * fSin;
        float ys = axis.y * fSin;
        float zs = axis.z * fSin;
        return new RbxCFrame(0f, 0f, 0f, x2 * omc + fCos, xym - zs, xzm + ys, xym + zs, y2 * omc + fCos, yzm - xs, xzm - ys, yzm + xs,
            z2 * omc + fCos);
    }

    static float acos(float v) {
        return v <= -1f ? (float) Math.PI : v >= 1f ? 0f : (float) Math.acos(v);
    }

    static float[] unitize(float[] v) {
        float m2 = v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
        float m = (float) Math.sqrt(m2);
        if (m > 1e-6f) {
            float inv = 1.0f / m;
            v[0] *= inv;
            v[1] *= inv;
            v[2] *= inv;
        }
        return v;
    }

    static final float AXIS_EPS = 0.0001f;
    static final float AXIS_PI_APPROX = 3.1415927f;
    static final float AXIS_NEAR_PI = 3.1414928f;

    static float[] unitize3(float x, float y, float z) {
        float m2 = x * x + y * y + z * z;
        float m = (float) Math.sqrt(m2);
        float inv = 1.0f / m;
        return new float[] {x * inv, y * inv, z * inv};
    }

    public Object[] toAxisAngle() {
        float cos = ((r00 + r11 + r22) - 1.0f) * 0.5f;
        float rad;
        float ax, ay, az;
        if (-1.0f < cos && cos < 1.0f) {
            rad = (float) Math.acos((double) cos);
            if (AXIS_EPS < rad && rad < AXIS_NEAR_PI) {
                float[] u = unitize3(r21 - r12, r02 - r20, r10 - r01);
                ax = u[0];
                ay = u[1];
                az = u[2];
            } else if (rad >= AXIS_NEAR_PI) {
                float[] u;
                if (r00 < r11) {
                    if (r22 <= r11) {
                        float h = (float) Math.sqrt((double) (((r11 - r00) - r22) + 1.0f));
                        if (h < 0.0f) h = (float) Math.sqrt((double) -(((r11 - r00) - r22) + 1.0f));
                        float half = 0.5f / (h * 0.5f);
                        u = new float[] {half * r01, h * 0.5f, half * r12};
                    } else {
                        u = zDominant();
                    }
                } else if (r22 <= r00) {
                    float h = (float) Math.sqrt((double) (((r00 - r11) - r22) + 1.0f));
                    if (h < 0.0f) h = (float) Math.sqrt((double) -(((r00 - r11) - r22) + 1.0f));
                    float half = 0.5f / (h * 0.5f);
                    u = new float[] {h * 0.5f, half * r01, half * r02};
                } else {
                    u = zDominant();
                }
                rad = AXIS_PI_APPROX;
                ax = u[0];
                ay = u[1];
                az = u[2];
            } else {
                rad = 0f;
                ax = 1f;
                ay = 0f;
                az = 0f;
            }
        } else if (cos >= 1.0f) {
            rad = 0f;
            ax = 1f;
            ay = 0f;
            az = 0f;
        } else {
            float[] u;
            if (r00 < r11) {
                if (r22 <= r11) {
                    float h = (float) Math.sqrt((double) (((r11 - r00) - r22) + 1.0f));
                    if (h < 0.0f) h = (float) Math.sqrt((double) -(((r11 - r00) - r22) + 1.0f));
                    float half = 0.5f / (h * 0.5f);
                    u = new float[] {half * r01, h * 0.5f, half * r12};
                } else {
                    u = zDominant();
                }
            } else if (r22 <= r00) {
                float h = (float) Math.sqrt((double) (((r00 - r11) - r22) + 1.0f));
                if (h < 0.0f) h = (float) Math.sqrt((double) -(((r00 - r11) - r22) + 1.0f));
                float half = 0.5f / (h * 0.5f);
                u = new float[] {h * 0.5f, half * r01, half * r02};
            } else {
                u = zDominant();
            }
            rad = AXIS_PI_APPROX;
            ax = u[0];
            ay = u[1];
            az = u[2];
        }
        return new Object[] {new LuaVector(ax, ay, az), rad};
    }

    float[] zDominant() {
        float h = (float) Math.sqrt((double) (((r22 - r00) - r11) + 1.0f));
        if (h < 0.0f) h = (float) Math.sqrt((double) -(((r22 - r00) - r11) + 1.0f));
        float half = 0.5f / (h * 0.5f);
        return new float[] {half * r02, half * r12, h * 0.5f};
    }

    public RbxCFrame lerp(RbxCFrame o, float alpha) {
        if (alpha == 1.0f) return o;
        if (alpha == 0.0f) return this;
        float[] q0 = quaternion();
        float[] q1 = o.quaternion();
        float cosphi = q0[0] * q1[0] + q0[1] * q1[1] + q0[2] * q1[2] + q0[3] * q1[3];
        float abscos = Math.abs(cosphi);
        float a = abscos > 1.0f ? 1.0f : abscos;
        float[] q = new float[4];
        if (a <= 0.99981f) {
            float phi = acos(a);
            float s = (float) Math.sqrt(1.0f - a * a);
            float s0 = (float) Math.sin((1.0f - alpha) * phi) * (1.0f / s);
            float s1 = (float) Math.sin(alpha * phi) * (1.0f / s);
            if (cosphi < 0) s1 = -s1;
            for (int i = 0; i < 4; i++) q[i] = q0[i] * s0 + q1[i] * s1;
        } else {
            float s0 = 1.0f - alpha;
            float s1 = cosphi < 0 ? -alpha : alpha;
            for (int i = 0; i < 4; i++) q[i] = q0[i] * s0 + q1[i] * s1;
            float m = (float) Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
            float inv = 1.0f / m;
            for (int i = 0; i < 4; i++) q[i] *= inv;
        }
        float[] m = quatMatrix(q[0], q[1], q[2], q[3]);
        float b = 1 - alpha;
        return new RbxCFrame(x * b + o.x * alpha, y * b + o.y * alpha, z * b + o.z * alpha, m);
    }

    public RbxCFrame orthonormalize() {
        float[] e = rot();
        float inv = 1.0f / (float) Math.sqrt(e[0] * e[0] + e[3] * e[3] + e[6] * e[6]);
        e[0] *= inv;
        e[3] *= inv;
        e[6] *= inv;
        float d0 = e[0] * e[1] + e[3] * e[4] + e[6] * e[7];
        e[1] -= d0 * e[0];
        e[4] -= d0 * e[3];
        e[7] -= d0 * e[6];
        inv = 1.0f / (float) Math.sqrt(e[1] * e[1] + e[4] * e[4] + e[7] * e[7]);
        e[1] *= inv;
        e[4] *= inv;
        e[7] *= inv;
        float d1 = e[1] * e[2] + e[4] * e[5] + e[7] * e[8];
        d0 = e[0] * e[2] + e[3] * e[5] + e[6] * e[8];
        e[2] -= d0 * e[0] + d1 * e[1];
        e[5] -= d0 * e[3] + d1 * e[4];
        e[8] -= d0 * e[6] + d1 * e[7];
        inv = 1.0f / (float) Math.sqrt(e[2] * e[2] + e[5] * e[5] + e[8] * e[8]);
        e[2] *= inv;
        e[5] *= inv;
        e[8] *= inv;
        return new RbxCFrame(x, y, z, e);
    }

    static RbxCFrame fromColumns(LuaVector p, LuaVector cx, LuaVector cy, LuaVector cz) {
        return new RbxCFrame(p.x, p.y, p.z, cx.x, cy.x, cz.x, cx.y, cy.y, cz.y, cx.z, cy.z, cz.z);
    }

    public static RbxCFrame lookAtLegacy(LuaVector pos, LuaVector target) {
        LuaVector up = RbxVector3.unit(RbxVector3.Y_AXIS);
        LuaVector look = RbxVector3.unit(RbxVector3.sub(target, pos));
        if (Math.abs(RbxVector3.dot(look, up)) > .99f) {
            up = RbxVector3.X_AXIS;
            if (Math.abs(RbxVector3.dot(look, up)) > .99) up = RbxVector3.Y_AXIS;
        }
        up = RbxVector3.sub(up, RbxVector3.scale(look, RbxVector3.dot(look, up)));
        float[] u = unitize(new float[] {up.x, up.y, up.z});
        up = new LuaVector(u[0], u[1], u[2]);
        LuaVector zc = RbxVector3.neg(look);
        LuaVector xc = RbxVector3.cross(up, zc);
        float[] xv = unitize(new float[] {xc.x, xc.y, xc.z});
        xc = new LuaVector(xv[0], xv[1], xv[2]);
        LuaVector yc = RbxVector3.cross(zc, xc);
        return fromColumns(pos, xc, yc, zc);
    }

    static LuaVector norm3(float x, float y, float z) {
        float m2 = x * x + y * y + z * z;
        float m = (float) Math.sqrt(m2);
        float inv = 1.0f / m;
        return new LuaVector(x * inv, y * inv, z * inv);
    }

    static float maxAbs3(float x, float y, float z) {
        float m = Math.abs(x);
        if (Math.abs(y) > m) m = Math.abs(y);
        if (Math.abs(z) > m) m = Math.abs(z);
        return m;
    }

    public static RbxCFrame lookAt(LuaVector at, LuaVector target, LuaVector up) {
        if (at.x == target.x && at.y == target.y && at.z == target.z) return new RbxCFrame(at.x, at.y, at.z, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN);
        LuaVector ez = norm3(target.x - at.x, target.y - at.y, target.z - at.z);
        LuaVector f = norm3(up.x, up.y, up.z);
        float rxx = ez.y * f.z - ez.z * f.y;
        float rxy = ez.z * f.x - ez.x * f.z;
        float rxz = ez.x * f.y - ez.y * f.x;
        if (!(maxAbs3(rxx, rxy, rxz) >= 5e-07f)) {
            float ax = f.y * 0f, az = f.x * 0f;
            float bx = f.z - ax, bz = ax - f.y, by = bx - f.z * 0f;
            rxy = bx;
            rxz = bz;
            rxx = by;
            if (!(maxAbs3(rxx, rxy, rxz) >= 5e-07f)) {
                rxy = rxy - f.z;
                rxz = f.z * 0f - rxx;
                rxx = f.x - rxy;
            }
        }
        float inv = 1.0f / (float) Math.sqrt(rxx * rxx + rxy * rxy + rxz * rxz);
        rxx *= inv;
        rxy *= inv;
        rxz *= inv;
        float nx = -ez.x, ny = -ez.y, nz = -ez.z;
        float ux = rxy * ez.z - rxz * ez.y, uy = rxz * ez.x - rxx * ez.z, uz = rxx * ez.y - rxy * ez.x;
        return new RbxCFrame(at.x, at.y, at.z, rxx, ux, nx, rxy, uy, ny, rxz, uz, nz);
    }

    public static RbxCFrame fromRotationBetweenVectors(LuaVector from, LuaVector to) {
        LuaVector u = RbxVector3.unit(from);
        LuaVector v = RbxVector3.unit(to);
        float d = RbxVector3.dot(u, v);
        if (d < -1f + 1e-6f) {
            LuaVector axis = RbxVector3.cross(RbxVector3.X_AXIS, u);
            if (RbxVector3.magnitude(axis) < 1e-6f) axis = RbxVector3.cross(RbxVector3.Y_AXIS, u);
            axis = RbxVector3.unit(axis);
            return fromQuaternion(0f, 0f, 0f, axis.x, axis.y, axis.z, 0f);
        }
        LuaVector c = RbxVector3.cross(u, v);
        return fromQuaternion(0f, 0f, 0f, c.x, c.y, c.z, 1f + d);
    }

    public float angleBetween(RbxCFrame o) {
        float[] a = quaternion();
        float[] b = o.quaternion();
        double d = (double) a[0] * b[0] + (double) a[1] * b[1] + (double) a[2] * b[2] + (double) a[3] * b[3];
        double t = d * d;
        double s = 1.0 - t;
        if (s <= 0.0) s = 0.0;
        return (float) (2.0 * Math.atan2(Math.sqrt(s), d));
    }

    public boolean fuzzyEq(RbxCFrame o, float eps) {
        if (!RbxVector3.fuzzy(x, o.x, eps) || !RbxVector3.fuzzy(y, o.y, eps) || !RbxVector3.fuzzy(z, o.z, eps)) return false;
        float[] a = quaternion();
        float[] b = o.quaternion();
        float d = Math.abs(a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]);
        return 1f - d <= eps;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxCFrame c && c.x == x && c.y == y && c.z == z && c.r00 == r00 && c.r01 == r01 && c.r02 == r02 && c.r10 == r10
            && c.r11 == r11 && c.r12 == r12 && c.r20 == r20 && c.r21 == r21 && c.r22 == r22;
    }

    @Override
    public int hashCode() {
        return Meta.hash(x, y, z, r00, r01, r02, r10, r11, r12, r20, r21, r22);
    }

    @Override
    public String toString() {
        float[] c = {x, y, z, r00, r01, r02, r10, r11, r12, r20, r21, r22};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0) sb.append(", ");
            sb.append(Meta.g(c[i]));
        }
        return sb.toString();
    }

    private static int rotationOrder(LuaState L, int idx) {
        if (L.lua_isnoneornil(idx)) return 0;
        return RbxEnumItem.checkArg(L, idx, "RotationOrder").value;
    }

    private static void pushEuler(LuaState L, float[] e) {
        L.lua_pushnumber(e[0]);
        L.lua_pushnumber(e[1]);
        L.lua_pushnumber(e[2]);
    }

    private interface CfOp {
        RbxCFrame apply(RbxCFrame self, RbxCFrame arg);
    }

    private interface VecOp {
        float[] apply(RbxCFrame self, LuaVector v);
    }

    private static Meta.Method<RbxCFrame> cfMany(CfOp op) {
        return (L, self) -> {
            int n = L.lua_gettop();
            if (n == 0) {
                op.apply(self, IDENTITY).push(L);
                return 1;
            }
            RbxCFrame[] in = new RbxCFrame[n];
            for (int i = 1; i <= n; i++) in[i - 1] = check(L, i);
            L.luaL_checkstack(n, null);
            for (RbxCFrame c : in) op.apply(self, c).push(L);
            return n;
        };
    }

    private static Meta.Method<RbxCFrame> vecMany(VecOp op) {
        return (L, self) -> {
            int n = L.lua_gettop();
            if (n == 0) {
                float[] p = op.apply(self, RbxVector3.ZERO);
                L.lua_pushvector(p[0], p[1], p[2]);
                return 1;
            }
            LuaVector[] in = new LuaVector[n];
            for (int i = 1; i <= n; i++) in[i - 1] = RbxVector3.check(L, i);
            L.luaL_checkstack(n, null);
            for (LuaVector v : in) {
                float[] p = op.apply(self, v);
                L.lua_pushvector(p[0], p[1], p[2]);
            }
            return n;
        };
    }

    static {
        TYPE.props("Position", "p", "Rotation", "X", "Y", "Z", "x", "y", "z", "LookVector", "lookVector", "RightVector", "rightVector",
            "UpVector", "upVector", "XVector", "YVector", "ZVector");
        TYPE.tostring(RbxCFrame::toString);
        TYPE.getter((L, c, key) -> {
            switch (key) {
                case "Position", "p" -> L.lua_pushvector(c.x, c.y, c.z);
                case "Rotation" -> c.rotation().push(L);
                case "X", "x" -> L.lua_pushnumber(c.x);
                case "Y", "y" -> L.lua_pushnumber(c.y);
                case "Z", "z" -> L.lua_pushnumber(c.z);
                case "LookVector", "lookVector" -> L.lua_pushvector(-c.r02, -c.r12, -c.r22);
                case "RightVector", "rightVector", "XVector" -> L.lua_pushvector(c.r00, c.r10, c.r20);
                case "UpVector", "upVector", "YVector" -> L.lua_pushvector(c.r01, c.r11, c.r21);
                case "ZVector" -> L.lua_pushvector(c.r02, c.r12, c.r22);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.method((L, c) -> {
            c.inverse().push(L);
            return 1;
        }, "Inverse", "inverse");
        TYPE.method((L, c) -> {
            RbxCFrame g = Meta.castArg(L, 1, TYPE, "CoordinateFrame");
            c.lerp(g, Meta.castFloat(L, 2)).push(L);
            return 1;
        }, "Lerp", "lerp");
        TYPE.method((L, c) -> {
            c.orthonormalize().push(L);
            return 1;
        }, "Orthonormalize");
        TYPE.method(cfMany(RbxCFrame::mul), "ToWorldSpace", "toWorldSpace");
        TYPE.method(cfMany((s, o) -> s.inverse().mul(o)), "ToObjectSpace", "toObjectSpace");
        TYPE.method(vecMany((s, v) -> s.pointToWorld(v.x, v.y, v.z)), "PointToWorldSpace", "pointToWorldSpace");
        TYPE.method(vecMany((s, v) -> s.pointToObject(v.x, v.y, v.z)), "PointToObjectSpace", "pointToObjectSpace");
        TYPE.method(vecMany((s, v) -> s.vectorToWorld(v.x, v.y, v.z)), "VectorToWorldSpace", "vectorToWorldSpace");
        TYPE.method(vecMany((s, v) -> s.vectorToObject(v.x, v.y, v.z)), "VectorToObjectSpace", "vectorToObjectSpace");
        TYPE.method((L, c) -> {
            float[] v = {c.x, c.y, c.z, c.r00, c.r01, c.r02, c.r10, c.r11, c.r12, c.r20, c.r21, c.r22};
            for (float f : v) L.lua_pushnumber(f);
            return 12;
        }, "GetComponents", "components");
        TYPE.method((L, c) -> {
            pushEuler(L, c.toEulerAngles(rotationOrder(L, 1)));
            return 3;
        }, "ToEulerAngles");
        TYPE.method((L, c) -> {
            pushEuler(L, c.toEulerAngles(0));
            return 3;
        }, "ToEulerAnglesXYZ", "toEulerAnglesXYZ");
        TYPE.method((L, c) -> {
            pushEuler(L, c.toEulerAngles(3));
            return 3;
        }, "ToEulerAnglesYXZ", "toEulerAnglesYXZ", "ToOrientation", "toOrientation");
        TYPE.method((L, c) -> {
            Object[] r = c.toAxisAngle();
            RbxVector3.push(L, (LuaVector) r[0]);
            L.lua_pushnumber((Float) r[1]);
            return 2;
        }, "ToAxisAngle", "toAxisAngle");
        TYPE.method((L, c) -> {
            RbxCFrame o = check(L, 1);
            L.lua_pushboolean(c.fuzzyEq(o, Meta.fuzzyEps(L, 2)));
            return 1;
        }, "FuzzyEq");
        TYPE.method((L, c) -> {
            L.lua_pushnumber(c.angleBetween(check(L, 1)));
            return 1;
        }, "AngleBetween");
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.meta("__mul", L -> {
            RbxCFrame a = to(L, 1);
            if (a != null) {
                RbxCFrame b = to(L, 2);
                if (b != null) {
                    a.mul(b).push(L);
                    return 1;
                }
                LuaVector v = L.lua_tovector(2);
                if (v != null) {
                    float[] p = a.pointToWorld(v.x, v.y, v.z);
                    L.lua_pushvector(p[0], p[1], p[2]);
                    return 1;
                }
            }
            if (a == null) return Meta.arithArg(L, 1, "CFrame");
            return Meta.arithArg(L, 2, "Vector3");
        });
        TYPE.meta("__add", L -> {
            RbxCFrame a = to(L, 1);
            LuaVector v = L.lua_tovector(2);
            if (a == null) return Meta.arithArg(L, 1, "CFrame");
            if (v == null) return Meta.arithArg(L, 2, "Vector3");
            a.add(v).push(L);
            return 1;
        });
        TYPE.meta("__sub", L -> {
            RbxCFrame a = to(L, 1);
            LuaVector v = L.lua_tovector(2);
            if (a == null) return Meta.arithArg(L, 1, "CFrame");
            if (v == null) return Meta.arithArg(L, 2, "Vector3");
            a.sub(v).push(L);
            return 1;
        });
    }

    private static int ctorNew(LuaState L) {
        int n = L.lua_gettop();
        if (n == 2 && L.lua_tovector(1) == null && L.lua_type(1) == com.roblocraft.luau.vm.Lua.LUA_TNUMBER) L.luaL_error("invalid argument #1 to 'new' (Vector3 expected, got number)");
        if (n == 1 && L.lua_tovector(1) == null && L.lua_type(1) == com.roblocraft.luau.vm.Lua.LUA_TNUMBER) {
            L.luaL_errorPlain("Invalid number of arguments: %d", n);
        }
        switch (n) {
            case 0 -> IDENTITY.push(L);
            case 1 -> {
                LuaVector p = RbxVector3.check(L, 1);
                new RbxCFrame(p.x, p.y, p.z).push(L);
            }
            case 2 -> {
                LuaVector p = RbxVector3.check(L, 1);
                LuaVector t = RbxVector3.check(L, 2);
                lookAtLegacy(p, t).push(L);
            }
            case 3 -> new RbxCFrame(Meta.loose(L, 1), Meta.loose(L, 2), Meta.loose(L, 3)).push(L);
            case 7 -> {
                float[] a = new float[7];
                for (int i = 0; i < 7; i++) a[i] = Meta.loose(L, i + 1);
                fromQuaternion(a[0], a[1], a[2], a[3], a[4], a[5], a[6]).push(L);
            }
            case 12 -> {
                float[] a = new float[12];
                for (int i = 0; i < 12; i++) a[i] = Meta.loose(L, i + 1);
                new RbxCFrame(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11]).push(L);
            }
            default -> L.luaL_errorPlain("Invalid number of arguments: %d", n);
        }
        return 1;
    }

    private static int euler(LuaState L, int order) {
        fromEulerAngles(Meta.optNum(L, 1, 0f), Meta.optNum(L, 2, 0f), Meta.optNum(L, 3, 0f), order).push(L);
        return 1;
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 16);
        Meta.reg(L, "new", RbxCFrame::ctorNew);
        Meta.reg(L, "lookAt", l -> {
            LuaVector at = RbxVector3.check(l, 1);
            LuaVector target = RbxVector3.check(l, 2);
            LuaVector up = RbxVector3.opt(l, 3, RbxVector3.Y_AXIS);
            lookAt(at, target, up).push(l);
            return 1;
        });
        Meta.reg(L, "lookAlong", l -> {
            LuaVector at = RbxVector3.check(l, 1);
            LuaVector dir = RbxVector3.check(l, 2);
            LuaVector up = RbxVector3.opt(l, 3, RbxVector3.Y_AXIS);
            lookAt(at, RbxVector3.add(at, dir), up).push(l);
            return 1;
        });
        Meta.reg(L, "fromRotationBetweenVectors", l -> {
            fromRotationBetweenVectors(RbxVector3.check(l, 1), RbxVector3.check(l, 2)).push(l);
            return 1;
        });
        Meta.reg(L, "fromEulerAnglesXYZ", l -> euler(l, 0));
        Meta.reg(L, "Angles", l -> euler(l, 0));
        Meta.reg(L, "fromEulerAnglesYXZ", l -> euler(l, 3));
        Meta.reg(L, "fromOrientation", l -> euler(l, 3));
        Meta.reg(L, "fromEulerAngles", l -> euler(l, rotationOrder(l, 4)));
        Meta.reg(L, "fromAxisAngle", l -> {
            LuaVector v = RbxVector3.check(l, 1);
            fromAxisAngle(v, Meta.num(l, 2)).push(l);
            return 1;
        });
        Meta.reg(L, "fromMatrix", l -> {
            LuaVector p = RbxVector3.check(l, 1);
            LuaVector vx = RbxVector3.check(l, 2);
            LuaVector vy = RbxVector3.check(l, 3);
            LuaVector vz = l.lua_isnoneornil(4) ? RbxVector3.unit(RbxVector3.cross(vx, vy)) : RbxVector3.check(l, 4);
            fromColumns(p, vx, vy, vz).push(l);
            return 1;
        });
        IDENTITY.push(L);
        L.lua_setfield(-2, "identity");
        Meta.global(L, "CFrame");
    }
}
