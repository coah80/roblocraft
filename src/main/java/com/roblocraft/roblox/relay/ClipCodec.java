package com.roblocraft.roblox.relay;

import static com.roblocraft.roblox.relay.BundleCodec.check;
import static com.roblocraft.roblox.relay.RelayLimits.*;

import com.roblocraft.client.avatar.RigClip;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

public final class ClipCodec {
    private ClipCodec() {}

    private static final byte[] MAGIC = {'R', 'B', 'A', 'C'};
    private static final int VERSION = 1;
    private static final int KEYFRAMES = 0, CURVES = 1;
    private static final int TICKS_PER_SECOND = 2400;
    private static final int MAX_TICK = MAX_CLIP_SECONDS * TICKS_PER_SECOND;
    private static final Pattern NAME = Pattern.compile("[\\x20-\\x7e]{0,64}");
    private static final Pattern JOINT = Pattern.compile("[A-Za-z0-9_. \\-]{1,64}");

    public record Info(int keys, int joints, int faces, float length, int rawBytes, boolean curves) {}

    private static int style(byte value) { return value < 0 || value > 5 ? 0 : value; }
    private static int direction(byte value) { return value < 0 || value > 2 ? 0 : value; }
    private static int mode(byte value) { return value < 0 || value > 2 ? 2 : value; }

    public static byte[] encode(RigClip clip) throws BundleException {
        var raw = clip.raw();
        var payload = new ByteArrayOutputStream(1 << 14);
        try (var out = new DataOutputStream(payload)) {
            boolean curves = !raw.curveJoints().isEmpty() || !raw.curveFaces().isEmpty();
            out.writeByte(curves ? CURVES : KEYFRAMES);
            out.writeUTF(sanitize(raw.name()));
            out.writeBoolean(raw.loop());
            out.writeFloat(raw.length());
            out.writeByte(raw.priority());
            if (!curves) {
                var joints = new ArrayList<>(raw.keyJoints());
                joints.sort(Comparator.comparing(RigClip.KeyJoint::part));
                out.writeShort(joints.size());
                for (var j : joints) {
                    out.writeUTF(j.part());
                    int n = j.times().length;
                    out.writeInt(n);
                    for (float v : j.times()) out.writeFloat(v);
                    for (float v : j.pos()) out.writeFloat(v);
                    for (float v : j.rot()) out.writeFloat(v);
                    for (byte v : j.style()) out.writeByte(style(v));
                    for (byte v : j.direction()) out.writeByte(direction(v));
                    for (float v : j.weight()) out.writeFloat(Float.isFinite(v) ? Math.clamp(v, 0f, MAX_CLIP_WEIGHT) : 1f);
                }
                var faces = new ArrayList<>(raw.keyFaces());
                faces.sort(Comparator.comparing(RigClip.KeyFace::control));
                out.writeShort(faces.size());
                for (var f : faces) {
                    out.writeUTF(f.control());
                    out.writeInt(f.times().length);
                    for (float v : f.times()) out.writeFloat(v);
                    for (float v : f.values()) out.writeFloat(v);
                    for (byte v : f.style()) out.writeByte(style(v));
                    for (byte v : f.direction()) out.writeByte(direction(v));
                }
            } else {
                var joints = new ArrayList<>(raw.curveJoints());
                joints.sort(Comparator.comparing(RigClip.CurveJoint::part));
                out.writeShort(joints.size());
                for (var j : joints) {
                    out.writeUTF(j.part());
                    out.writeByte(j.order());
                    int mask = 0;
                    for (int i = 0; i < 3; i++) { if (j.position()[i] != null) mask |= 1 << i; if (j.euler()[i] != null) mask |= 8 << i; }
                    if (j.quat() != null) mask |= 64;
                    out.writeByte(mask);
                    for (int i = 0; i < 3; i++) if (j.position()[i] != null) curve(out, j.position()[i]);
                    for (int i = 0; i < 3; i++) if (j.euler()[i] != null) curve(out, j.euler()[i]);
                    if (j.quat() != null) curve(out, j.quat());
                }
                var faces = new ArrayList<>(raw.curveFaces());
                faces.sort(Comparator.comparing(RigClip.CurveFace::control));
                out.writeShort(faces.size());
                for (var f : faces) { out.writeUTF(f.control()); curve(out, f.curve()); }
            }
        } catch (IOException e) {
            throw new BundleException("Could not encode clip: " + e.getMessage());
        }
        var wire = new ByteArrayOutputStream(payload.size() / 2 + 16);
        wire.write(MAGIC, 0, MAGIC.length);
        wire.write(VERSION);
        try (var deflater = new DeflaterOutputStream(wire, new Deflater(9))) {
            deflater.write(payload.toByteArray());
        } catch (IOException e) {
            throw new BundleException("Could not compress clip: " + e.getMessage());
        }
        byte[] bytes = wire.toByteArray();
        check(bytes.length <= CLIP_MAX_WIRE, "Clip over " + CLIP_MAX_WIRE + " bytes");
        parse(bytes);
        return bytes;
    }

    private static String sanitize(String name) {
        var sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < MAX_CLIP_NAME; i++) { char c = name.charAt(i); sb.append(c >= 0x20 && c <= 0x7e ? c : '_'); }
        return sb.toString();
    }

    private static void curve(DataOutputStream out, RigClip.Curve c) throws IOException {
        out.writeInt(c.ticks().length);
        for (int v : c.ticks()) out.writeInt(v);
        for (byte v : c.mode()) out.writeByte(mode(v));
        for (float v : c.value()) out.writeFloat(v);
        for (float v : c.left()) out.writeFloat(v);
        for (float v : c.right()) out.writeFloat(v);
    }

    public static RigClip parse(byte[] wire) throws BundleException { return RigClip.fromRaw(read(wire).raw()); }

    public static Info validate(byte[] wire) throws BundleException { return read(wire).info(); }

    private record Read(RigClip.Raw raw, Info info) {}

    private static Read read(byte[] wire) throws BundleException {
        check(wire.length >= MIN_WIRE && wire.length <= CLIP_MAX_WIRE, "Clip size out of range");
        for (int i = 0; i < MAGIC.length; i++) check(wire[i] == MAGIC[i], "Not a clip");
        check(wire[4] == VERSION, "Unsupported clip version");
        var inflater = new Inflater();
        try {
            var stream = new InflaterInputStream(new ByteArrayInputStream(wire, 5, wire.length - 5), inflater, 1 << 16);
            var in = new BundleCodec.Reader(new BufferedInputStream(stream, 1 << 16), CLIP_MAX_RAW);
            var result = read(in);
            check(in.in.read() == -1, "Trailing data");
            return new Read(result, info(result, (int) (in.limit - in.budget)));
        } catch (BundleException e) { throw e; }
        catch (IOException | RuntimeException e) { throw new BundleException("Malformed clip: " + e.getClass().getSimpleName()); }
        finally { inflater.end(); }
    }

    private static Info info(RigClip.Raw raw, int rawBytes) {
        long keys = 0;
        for (var j : raw.keyJoints()) keys += j.times().length;
        for (var f : raw.keyFaces()) keys += f.times().length;
        for (var j : raw.curveJoints()) {
            for (var c : j.position()) if (c != null) keys += c.ticks().length;
            for (var c : j.euler()) if (c != null) keys += c.ticks().length;
            if (j.quat() != null) keys += j.quat().ticks().length;
        }
        for (var f : raw.curveFaces()) keys += f.curve().ticks().length;
        return new Info((int) keys, raw.keyJoints().size() + raw.curveJoints().size(), raw.keyFaces().size() + raw.curveFaces().size(), raw.length(), rawBytes, !raw.curveJoints().isEmpty() || !raw.curveFaces().isEmpty());
    }

    private static final class Budget {
        int keys = MAX_CLIP_KEYS;
        int maxTick;
        float maxTime;
        void spend(int n) throws BundleException {
            check(n >= 1 && n <= MAX_CLIP_TRACK_KEYS, "Track key count out of range");
            keys -= n;
            check(keys >= 0, "Clip has more than " + MAX_CLIP_KEYS + " keys");
        }
    }

    private static RigClip.Raw read(BundleCodec.Reader in) throws IOException {
        int kind = in.u8();
        check(kind == KEYFRAMES || kind == CURVES, "Bad clip kind");
        String name = in.utf(MAX_CLIP_NAME);
        check(NAME.matcher(name).matches(), "Bad clip name");
        boolean loop = in.bool();
        float length = in.f32();
        check(length >= 0 && length <= MAX_CLIP_SECONDS, "Clip length out of range");
        int priority = in.i8();
        check(priority >= -1 && priority <= 5, "Bad priority");
        var budget = new Budget();
        List<RigClip.KeyJoint> keyJoints = new ArrayList<>();
        List<RigClip.KeyFace> keyFaces = new ArrayList<>();
        List<RigClip.CurveJoint> curveJoints = new ArrayList<>();
        List<RigClip.CurveFace> curveFaces = new ArrayList<>();
        int joints = in.u16();
        check(joints <= MAX_CLIP_JOINTS, "Too many joints");
        var names = new HashSet<String>();
        for (int i = 0; i < joints; i++) {
            String part = in.utf(MAX_CLIP_NAME);
            check(JOINT.matcher(part).matches() && names.add(part), "Bad or repeated joint name");
            if (kind == KEYFRAMES) keyJoints.add(keyJoint(in, part, budget));
            else curveJoints.add(curveJoint(in, part, budget));
        }
        int faces = in.u16();
        check(faces <= MAX_CLIP_FACE, "Too many face controls");
        names.clear();
        for (int i = 0; i < faces; i++) {
            String control = in.utf(MAX_CLIP_NAME);
            check(JOINT.matcher(control).matches() && names.add(control), "Bad or repeated face control name");
            if (kind == KEYFRAMES) keyFaces.add(keyFace(in, control, budget));
            else curveFaces.add(new RigClip.CurveFace(control, curve(in, budget, 1, 0)));
        }
        if (kind == KEYFRAMES) check(budget.maxTime <= length + 1e-3f, "Keys past the clip length");
        else check(budget.maxTick <= length * TICKS_PER_SECOND + 3, "Keys past the clip length");
        if (kind == CURVES) check(!curveJoints.isEmpty() || !curveFaces.isEmpty(), "Curve clip without curves");
        return new RigClip.Raw(name, loop, length, priority, List.copyOf(keyJoints), List.copyOf(keyFaces), List.copyOf(curveJoints), List.copyOf(curveFaces));
    }

    private static float[] times(BundleCodec.Reader in, int n, Budget budget) throws IOException {
        float[] times = new float[n];
        float last = 0;
        for (int i = 0; i < n; i++) {
            float t = in.f32();
            check(t >= 0 && t <= MAX_CLIP_SECONDS && t >= last, "Key times out of order or range");
            times[i] = last = t;
        }
        budget.maxTime = Math.max(budget.maxTime, last);
        return times;
    }

    private static float[] floats(BundleCodec.Reader in, int count, float lo, float hi) throws IOException {
        float[] values = new float[count];
        for (int i = 0; i < count; i++) {
            float v = in.f32();
            check(v >= lo && v <= hi, "Value out of range");
            values[i] = v;
        }
        return values;
    }

    private static byte[] enums(BundleCodec.Reader in, int n, int max) throws IOException {
        byte[] values = new byte[n];
        for (int i = 0; i < n; i++) {
            int v = in.u8();
            check(v <= max, "Enum out of range");
            values[i] = (byte) v;
        }
        return values;
    }

    private static RigClip.KeyJoint keyJoint(BundleCodec.Reader in, String part, Budget budget) throws IOException {
        int n = in.i32();
        budget.spend(n);
        float[] times = times(in, n, budget);
        float[] pos = floats(in, n * 3, -MAX_CLIP_OFFSET, MAX_CLIP_OFFSET);
        float[] rot = floats(in, n * 4, -1f, 1f);
        for (int i = 0; i < n; i++) {
            float length = rot[i * 4] * rot[i * 4] + rot[i * 4 + 1] * rot[i * 4 + 1] + rot[i * 4 + 2] * rot[i * 4 + 2] + rot[i * 4 + 3] * rot[i * 4 + 3];
            check(length > .98f && length < 1.02f, "Rotation is not a unit quaternion");
        }
        byte[] style = enums(in, n, 5);
        byte[] direction = enums(in, n, 2);
        float[] weight = floats(in, n, 0f, MAX_CLIP_WEIGHT);
        return new RigClip.KeyJoint(part, times, pos, rot, style, direction, weight);
    }

    private static RigClip.KeyFace keyFace(BundleCodec.Reader in, String control, Budget budget) throws IOException {
        int n = in.i32();
        budget.spend(n);
        float[] times = times(in, n, budget);
        float[] values = floats(in, n, 0f, 1f);
        byte[] style = enums(in, n, 5);
        byte[] direction = enums(in, n, 2);
        return new RigClip.KeyFace(control, times, values, style, direction);
    }

    private static RigClip.CurveJoint curveJoint(BundleCodec.Reader in, String part, Budget budget) throws IOException {
        int order = in.u8();
        check(order <= 5, "Bad rotation order");
        int mask = in.u8();
        check(mask != 0 && (mask & 0x80) == 0 && !((mask & 64) != 0 && (mask & 56) != 0), "Bad curve mask");
        var position = new RigClip.Curve[3];
        var euler = new RigClip.Curve[3];
        RigClip.Curve quat = null;
        for (int i = 0; i < 3; i++) if ((mask & (1 << i)) != 0) position[i] = curve(in, budget, 1, MAX_CLIP_OFFSET);
        for (int i = 0; i < 3; i++) if ((mask & (8 << i)) != 0) euler[i] = curve(in, budget, 1, MAX_CLIP_ANGLE);
        if ((mask & 64) != 0) quat = curve(in, budget, 4, 1f);
        return new RigClip.CurveJoint(part, position, euler, order, quat);
    }

    private static RigClip.Curve curve(BundleCodec.Reader in, Budget budget, int width, float limit) throws IOException {
        int n = in.i32();
        budget.spend(n);
        int[] ticks = new int[n];
        int last = 0;
        for (int i = 0; i < n; i++) {
            int tick = in.i32();
            check(tick >= 0 && tick <= MAX_TICK && tick >= last, "Curve ticks out of order or range");
            ticks[i] = last = tick;
        }
        budget.maxTick = Math.max(budget.maxTick, last);
        byte[] mode = enums(in, n, 2);
        float bound = width == 4 ? 1f : limit > 0 ? limit : MAX_CLIP_VALUE;
        float[] value = floats(in, n * width, -bound, bound);
        float[] left = floats(in, n, -MAX_CLIP_TANGENT, MAX_CLIP_TANGENT);
        float[] right = floats(in, n, -MAX_CLIP_TANGENT, MAX_CLIP_TANGENT);
        if (width == 4) {
            for (int i = 0; i < n; i++) {
                float length = value[i * 4] * value[i * 4] + value[i * 4 + 1] * value[i * 4 + 1] + value[i * 4 + 2] * value[i * 4 + 2] + value[i * 4 + 3] * value[i * 4 + 3];
                check(length > .98f && length < 1.02f, "Rotation is not a unit quaternion");
            }
        } else if (limit > 0) {
            for (int i = 1; i < n; i++) {
                if (mode[i - 1] != 2) continue;
                float dt = (ticks[i] - ticks[i - 1]) / (float) TICKS_PER_SECOND;
                float reach = Math.max(Math.abs(value[i - 1]), Math.abs(value[i])) + .15f * dt * (Math.abs(right[i - 1]) + Math.abs(left[i]));
                check(reach <= limit * 2, "Curve overshoots its range");
            }
        }
        return new RigClip.Curve(ticks, mode, value, left, right);
    }
}
