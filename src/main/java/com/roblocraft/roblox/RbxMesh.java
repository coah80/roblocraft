package com.roblocraft.roblox;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

public record RbxMesh(float[][] vertices, int[][] faces, Skin skin, Facs facs) {
    /** Bone weights of a skinned mesh (versions 4 to 7): bone names with their bind CFrames in mesh space (12 floats), parent bone indices (-1 for the root), and per vertex four global bone indices and weights. */
    public record Skin(String[] names, float[][] bind, int[][] bones, float[][] weights, int[] parents) {}
    /** The FACS block of a dynamic head: driven bone names, control names (the mesh's short names such as c_JD or l_LCP), and six joints x poses matrices (tx, ty, tz, then rx, ry, rz in degrees) where a pose is a control, a two control corrective or a three control corrective. */
    public record Facs(String[] joints, String[] controls, int poses, float[][] matrices, int[][] pairs, int[][] triples) {}
    public RbxMesh(float[][] vertices, int[][] faces) { this(vertices, faces, null, null); }
    public RbxMesh(float[][] vertices, int[][] faces, Skin skin) { this(vertices, faces, skin, null); }
    public static class UnsupportedMeshException extends IOException {
        public UnsupportedMeshException(String message) { super(message); }
    }

    public static RbxMesh parse(byte[] data) throws IOException {
        if (data.length > 8 * 1024 * 1024) throw new IOException("Mesh exceeds 8 MB");
        try {
            int nl = 0;
            while (nl < data.length && data[nl] != '\n') nl++;
            if (nl == data.length || nl < 12 || !new String(data, 0, 8, StandardCharsets.US_ASCII).equals("version "))
                throw new IOException("Invalid mesh header");
            String version = new String(data, 8, 4, StandardCharsets.US_ASCII);
            if (version.equals("1.00") || version.equals("1.01")) return text(data, nl + 1, version);
            ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            b.position(nl + 1);
            float[][] vertices = null;
            int[][] faces = null;
            int[] lods = new int[0];
            Skin skin = null; Facs facs = null; ByteBuffer skinChunk = null;
            if (version.equals("6.00") || version.equals("7.00")) {
                while (b.hasRemaining()) {
                    require(b, 16);
                    byte[] kind = new byte[8]; b.get(kind);
                    int cv = b.getInt(), size = count(b, data.length);
                    require(b, size);
                    ByteBuffer c = b.slice().order(ByteOrder.LITTLE_ENDIAN); c.limit(size);
                    b.position(b.position() + size);
                    String type = new String(kind, StandardCharsets.US_ASCII);
                    if (type.equals("COREMESH")) {
                        if (cv == 2) {
                            int length=count(c,8*1024*1024);require(c,length);byte[] draco=new byte[length];c.get(draco);
                            RbxMesh decoded=draco(draco);vertices=decoded.vertices();faces=decoded.faces();continue;
                        }
                        if (cv != 1) throw new UnsupportedMeshException("Unsupported COREMESH version " + cv);
                        vertices = vertices(c, count(c, 200_000), 40);
                        faces = faces(c, count(c, 400_000));
                    } else if (type.equals("LODS\0\0\0\0") && cv == 1) {
                        require(c, 7); c.getShort(); c.get(); lods = lods(c, count(c, 400_001));
                    } else if (type.equals("SKINNING") && cv == 1) {
                        skinChunk = c;
                    } else if (type.equals("FACS\0\0\0\0") && cv == 1) {
                        try { facs = facs(c); } catch (IOException | RuntimeException e) { facs = null; }
                    }
                }
                if (skinChunk != null && vertices != null) {
                    try {
                        int nSkin = count(skinChunk, 200_000); if (nSkin < vertices.length) throw new IOException("Short skin table"); require(skinChunk, nSkin * 8L); byte[] envelope = new byte[nSkin * 8]; skinChunk.get(envelope);
                        int bones = count(skinChunk, 4096); require(skinChunk, bones * 60L + 4);
                        int bonesAt = skinChunk.position(); skinChunk.position(bonesAt + bones * 60); int nameBytes = count(skinChunk, 1 << 20); skinChunk.position(bonesAt);
                        skin = skin(skinChunk, vertices.length, bones, nameBytes, -1, envelope);
                    } catch (IOException | RuntimeException e) { skin = null; }
                }
            } else {
                int start = b.position();
                require(b, 4);
                int hs = Short.toUnsignedInt(b.getShort()), stride, nv, nf, nLod = 0, bones = 0, nameBytes = 0, subsetCount = 0, facsBytes = 0;
                int minimum;
                if (version.equals("2.00") || version.equals("3.00") || version.equals("3.01")) {
                    minimum = version.equals("2.00") ? 12 : 16;
                    stride = Byte.toUnsignedInt(b.get());
                    if (Byte.toUnsignedInt(b.get()) != 12 || stride < 32) throw new IOException("Invalid mesh stride");
                    if (minimum == 16) {
                        if (Short.toUnsignedInt(b.getShort()) != 4) throw new IOException("Invalid LOD stride");
                        nLod = Short.toUnsignedInt(b.getShort());
                    }
                    nv = count(b, 200_000); nf = count(b, 400_000);
                } else if (version.equals("4.00") || version.equals("4.01") || version.equals("5.00")) {
                    minimum = version.equals("5.00") ? 32 : 24;
                    stride = 40; b.getShort(); nv = count(b, 200_000); nf = count(b, 400_000);
                    nLod = Short.toUnsignedInt(b.getShort()); bones = Short.toUnsignedInt(b.getShort());
                    nameBytes = b.getInt(); subsetCount = Short.toUnsignedInt(b.getShort());
                    if (version.equals("5.00")) { b.position(start + 24); b.getInt(); facsBytes = b.getInt(); }
                } else throw new UnsupportedMeshException("Unsupported mesh version " + version);
                if (hs < minimum || (long) start + hs > data.length) throw new IOException("Invalid mesh header size");
                b.position(start + hs);
                vertices = vertices(b, nv, stride);
                byte[] envelope = null;
                if (bones > 0) { require(b, nv * 8L); envelope = new byte[nv * 8]; b.get(envelope); }
                faces = faces(b, nf); lods = lods(b, nLod);
                if (bones > 0) { try { skin = skin(b, nv, bones, nameBytes, subsetCount, envelope); } catch (IOException | RuntimeException e) { skin = null; } }
                if (facsBytes > 0 && skin != null && b.remaining() >= facsBytes) { try { byte[] block = new byte[facsBytes]; b.get(block); facs = facs(ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)); } catch (IOException | RuntimeException e) { facs = null; } }
            }
            if (vertices == null || faces == null) throw new IOException("Missing COREMESH");
            for (int[] f : faces) for (int i : f) if (i < 0 || i >= vertices.length) throw new IOException("Invalid face index");
            for (int i : lods) if (i < 0 || i > faces.length) throw new IOException("Invalid LOD offset");
            if (lods.length >= 2 && lods[1] > lods[0]) faces = Arrays.copyOfRange(faces, lods[0], lods[1]);
            return new RbxMesh(vertices, withoutNonFinite(vertices, faces), skin, facs);
        } catch (java.nio.BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new IOException("Truncated or invalid mesh", e);
        }
    }

    /** Bones (60 bytes each), the bone name table, and the subsets that map a vertex's local bone slots to global bone indices. */
    private static Skin skin(ByteBuffer b, int nv, int bones, int nameBytes, int subsetCount, byte[] envelope) throws IOException {
        if (subsetCount >= 0) require(b, bones * 60L + nameBytes + subsetCount * 72L);
        int[] nameIndex = new int[bones], parents = new int[bones]; float[][] bind = new float[bones][12];
        for (int i = 0; i < bones; i++) {
            nameIndex[i] = b.getInt(); int parent = Short.toUnsignedInt(b.getShort()); parents[i] = parent == 0xffff || parent >= bones ? -1 : parent; b.getShort(); b.getFloat();
            float[] m = new float[12]; for (int j = 0; j < 12; j++) m[j] = b.getFloat();
            // stored as r00 r01 r02 r10 r11 r12 r20 r21 r22 x y z; CFrame order is x y z then the rotation rows
            float[] cf = new float[12]; cf[0] = m[9]; cf[1] = m[10]; cf[2] = m[11]; System.arraycopy(m, 0, cf, 3, 9); bind[i] = cf;
        }
        if (subsetCount < 0) b.getInt();
        byte[] table = new byte[nameBytes]; b.get(table);
        String[] names = new String[bones];
        for (int i = 0; i < bones; i++) { int s = Math.min(nameIndex[i], nameBytes), e = s; while (e < nameBytes && table[e] != 0) e++; names[i] = new String(table, s, e - s, StandardCharsets.US_ASCII); }
        if (subsetCount < 0) subsetCount = count(b, 4096);
        require(b, subsetCount * 72L);
        int[][] ids = new int[nv][4]; float[][] weights = new float[nv][4];
        for (int s = 0; s < subsetCount; s++) {
            b.getInt(); b.getInt(); int vb = b.getInt(), vl = b.getInt(); int nb = b.getInt(); int[] map = new int[26]; for (int j = 0; j < 26; j++) map[j] = Short.toUnsignedInt(b.getShort());
            for (int v = vb; v < Math.min(nv, (long) vb + vl); v++) for (int k = 0; k < 4; k++) {
                int slot = Byte.toUnsignedInt(envelope[v * 8 + k]), w = Byte.toUnsignedInt(envelope[v * 8 + 4 + k]);
                ids[v][k] = slot < 26 ? Math.min(map[slot], bones - 1) : 0; weights[v][k] = w / 255f;
            }
        }
        return new Skin(names, bind, ids, weights, parents);
    }

    /** FACS block: u32 bone-name bytes, u32 control-name bytes, u64 matrix bytes, u32 pair bytes, u32 triple bytes, then the NUL separated names, six matrices (a tag byte of 1 is raw float32, 2 is uint16 quantised between a stored min and max), corrective index pairs and triples. */
    private static Facs facs(ByteBuffer b) throws IOException {
        require(b, 24);
        long jointBytes = Integer.toUnsignedLong(b.getInt()), controlBytes = Integer.toUnsignedLong(b.getInt()), matrixBytes = b.getLong(), pairBytes = Integer.toUnsignedLong(b.getInt()), tripleBytes = Integer.toUnsignedLong(b.getInt());
        if (jointBytes > 1 << 16 || controlBytes > 1 << 16 || matrixBytes < 0 || matrixBytes > 8 << 20 || pairBytes > 1 << 16 || tripleBytes > 1 << 16 || pairBytes % 4 != 0 || tripleBytes % 6 != 0) throw new IOException("Invalid FACS header");
        require(b, jointBytes + controlBytes + matrixBytes + pairBytes + tripleBytes);
        String[] joints = names(b, (int) jointBytes), controls = names(b, (int) controlBytes);
        ByteBuffer m = b.slice().order(ByteOrder.LITTLE_ENDIAN); m.limit((int) matrixBytes); b.position(b.position() + (int) matrixBytes);
        int pairs = (int) pairBytes / 4, triples = (int) tripleBytes / 6, poses = controls.length + pairs + triples;
        float[][] matrices = new float[6][];
        for (int k = 0; k < 6; k++) {
            require(m, 10); int tag = Byte.toUnsignedInt(m.get()); m.get(); int rows = m.getInt(), cols = m.getInt();
            if (rows != joints.length || cols != poses) throw new IOException("FACS matrix shape does not match its names");
            float[] values = new float[rows * cols];
            if (tag == 2) {
                require(m, 8 + 2L * values.length); float min = m.getFloat(), max = m.getFloat(), step = Math.abs(max - min) <= 1e-10f ? 0 : (max - min) / 65535f;
                for (int i = 0; i < values.length; i++) values[i] = Short.toUnsignedInt(m.getShort()) * step + min;
            } else if (tag == 1) { require(m, 4L * values.length); for (int i = 0; i < values.length; i++) values[i] = m.getFloat(); }
            else throw new IOException("Unknown FACS matrix tag");
            for (float v : values) if (!Float.isFinite(v)) throw new IOException("FACS matrix element is not finite");
            matrices[k] = values;
        }
        int[][] pairIndex = new int[pairs][2], tripleIndex = new int[triples][3];
        for (int[] p : pairIndex) for (int j = 0; j < 2; j++) p[j] = Short.toUnsignedInt(b.getShort());
        for (int[] t : tripleIndex) for (int j = 0; j < 3; j++) t[j] = Short.toUnsignedInt(b.getShort());
        for (int[] p : pairIndex) for (int j : p) if (j >= controls.length) throw new IOException("FACS corrective index out of range");
        for (int[] t : tripleIndex) for (int j : t) if (j >= controls.length) throw new IOException("FACS corrective index out of range");
        return new Facs(joints, controls, poses, matrices, pairIndex, tripleIndex);
    }
    private static String[] names(ByteBuffer b, int length) {
        byte[] bytes = new byte[length]; b.get(bytes); var out = new java.util.ArrayList<String>();
        for (int s = 0, e = 0; e <= length; e++) if (e == length || bytes[e] == 0) { if (e > s) out.add(new String(bytes, s, e - s, StandardCharsets.US_ASCII)); s = e + 1; }
        return out.toArray(new String[0]);
    }

    /** Some uploads carry NaN or infinite values (hats, jackets): zero a bad normal or UV and drop only the faces that touch a vertex with a bad position. */
    private static int[][] withoutNonFinite(float[][] vertices, int[][] faces) {
        boolean[] bad = new boolean[vertices.length]; boolean any = false;
        for (int i = 0; i < vertices.length; i++) for (int j = 0; j < 9; j++) if (!Float.isFinite(vertices[i][j]) || Math.abs(vertices[i][j]) > 1e9f) { vertices[i][j] = 0; if (j < 3) { bad[i] = true; any = true; } }
        if (!any) return faces;
        return Arrays.stream(faces).filter(f -> !bad[f[0]] && !bad[f[1]] && !bad[f[2]]).toArray(int[][]::new);
    }

    private static RbxMesh text(byte[] data, int offset, String version) throws IOException {
        String body = new String(data, offset, data.length - offset, StandardCharsets.US_ASCII);
        int end = body.indexOf('\n');
        if (end < 0) throw new IOException("Missing text mesh face count");
        int nf;
        try { nf = Integer.parseInt(body.substring(0, end).trim()); }
        catch (NumberFormatException e) { throw new IOException("Invalid face count", e); }
        if (nf < 0 || nf > 200_000 / 3) throw new IOException("Text mesh vertex limit exceeded");
        float[][] v = new float[nf * 3][9]; int[][] f = new int[nf][3];
        var matcher = Pattern.compile("\\[\\s*([-+0-9.eE]+)\\s*,\\s*([-+0-9.eE]+)\\s*,\\s*([-+0-9.eE]+)\\s*\\]").matcher(body.substring(end));
        int trip = 0;
        try {
            while (matcher.find()) {
                if (trip >= nf * 9) throw new IOException("Excess text mesh vertices");
                for (int j = 0; j < 3; j++) v[trip / 3][trip % 3 * 3 + j] = Float.parseFloat(matcher.group(j + 1));
                trip++;
            }
        } catch (NumberFormatException e) { throw new IOException("Invalid mesh number", e); }
        if (trip != nf * 9) throw new IOException("Truncated text mesh");
        for (int i = 0; i < v.length; i++) {
            if (version.equals("1.00")) for (int j = 0; j < 3; j++) v[i][j] *= 0.5f;
            v[i][7] = 1 - v[i][7];
            f[i / 3][i % 3] = i;
        }
        return new RbxMesh(v, f);
    }

    private static RbxMesh draco(byte[] bytes) throws IOException {
        preflightDraco(bytes);
        try {
            var cloud=com.openize.drako.Draco.decode(bytes);
            if(!(cloud instanceof com.openize.drako.DracoMesh mesh))throw new UnsupportedMeshException("Draco point cloud is unsupported");
            int nv=mesh.getNumPoints(),nf=mesh.getNumFaces();if(nv<0||nv>200000||nf<0||nf>400000)throw new IOException("Draco mesh count exceeds limit");
            com.openize.drako.PointAttribute position=mesh.getNamedAttribute(com.openize.drako.AttributeType.POSITION),normal=mesh.getNamedAttribute(com.openize.drako.AttributeType.NORMAL),uv=mesh.getNamedAttribute(com.openize.drako.AttributeType.TEX_COORD);
            if(normal==null)normal=genericNormal(mesh);
            if(position==null||position.getComponentsCount()!=3)throw new IOException("Draco positions missing");
            float[][] v=new float[nv][9];int[][] f=new int[nf][3];
            for(int i=0;i<nv;i++){float[] p=new float[3];position.getValue(position.mappedIndex(i),p);System.arraycopy(p,0,v[i],0,3);if(normal!=null){normal.getValue(normal.mappedIndex(i),p);System.arraycopy(p,0,v[i],3,3);}if(uv!=null){float[] t=new float[2];uv.getValue(uv.mappedIndex(i),t);v[i][6]=t[0];v[i][7]=t[1];}}
            for(int i=0;i<nf;i++)mesh.readFace(i,f[i]);return new RbxMesh(v,f);
        }catch(com.openize.drako.DrakoException|RuntimeException e){throw new UnsupportedMeshException("Unsupported Draco bitstream");}
    }

    private static com.openize.drako.PointAttribute genericNormal(com.openize.drako.DracoMesh mesh) {
        for(int i=0;i<mesh.getNumAttributes();i++){var a=mesh.attribute(i);if(a.getAttributeType()==com.openize.drako.AttributeType.GENERIC&&a.getComponentsCount()==3&&a.getDataType()==com.openize.drako.DataType.FLOAT32)return a;}
        return null;
    }

    private static void preflightDraco(byte[] bytes) throws IOException {
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);require(b,11);
        for(byte c:"DRACO".getBytes(StandardCharsets.US_ASCII))if(b.get()!=c)throw new IOException("Invalid Draco header");
        int version=Byte.toUnsignedInt(b.get())*10+Byte.toUnsignedInt(b.get()),geometry=Byte.toUnsignedInt(b.get()),method=Byte.toUnsignedInt(b.get()),flags=Short.toUnsignedInt(b.getShort());
        if(geometry!=1||method>1)throw new UnsupportedMeshException("Unsupported Draco geometry");
        if((flags&0x8000)!=0){int attributes=varint(b,256);for(int i=0;i<attributes;i++){varint(b,Integer.MAX_VALUE);metadata(b,0);}metadata(b,0);}
        int nv,nf;
        if(method==0){nf=dracoCount(b,version,400000);nv=dracoCount(b,version,200000);}
        else {require(b,1);if(Byte.toUnsignedInt(b.get())>2)throw new UnsupportedMeshException("Unsupported Draco traversal");if(version<22)dracoCount(b,version,200000);nv=dracoCount(b,version,200000);nf=dracoCount(b,version,400000);}
        if(nv==0&&nf!=0)throw new IOException("Invalid Draco counts");
    }
    private static int dracoCount(ByteBuffer b,int version,int max) throws IOException {return version<20?count(b,max):varint(b,max);}
    private static int varint(ByteBuffer b,int max) throws IOException {
        long value=0;for(int shift=0;shift<=28;shift+=7){require(b,1);int c=Byte.toUnsignedInt(b.get());value|=(long)(c&127)<<shift;if((c&128)==0){if(value>max)throw new IOException("Draco count exceeds limit");return (int)value;}}throw new IOException("Invalid Draco varint");
    }
    private static void metadata(ByteBuffer b,int depth) throws IOException {
        if(depth>64)throw new IOException("Draco metadata nesting exceeds limit");
        int entries=varint(b,10000);for(int i=0;i<entries;i++){skipDracoBlob(b);skipDracoBlob(b);}int children=varint(b,10000);for(int i=0;i<children;i++){skipDracoBlob(b);metadata(b,depth+1);}
    }
    private static void skipDracoBlob(ByteBuffer b) throws IOException {int length=varint(b,8*1024*1024);require(b,length);b.position(b.position()+length);}

    private static float[][] vertices(ByteBuffer b, int n, int stride) throws IOException {
        require(b, (long) n * stride);
        float[][] result = new float[n][9];
        for (float[] v : result) {
            int start = b.position();
            for (int j = 0; j < 8; j++) v[j] = b.getFloat();
            b.position(start + stride);
        }
        return result;
    }

    private static int[][] faces(ByteBuffer b, int n) throws IOException {
        require(b, (long) n * 12); int[][] result = new int[n][3];
        for (int[] f : result) for (int j = 0; j < 3; j++) f[j] = b.getInt();
        return result;
    }

    private static int[] lods(ByteBuffer b, int n) throws IOException {
        require(b, (long) n * 4); int[] result = new int[n];
        for (int i = 0; i < n; i++) result[i] = b.getInt();
        return result;
    }

    private static int count(ByteBuffer b, int max) throws IOException {
        require(b, 4); int n = b.getInt();
        if (n < 0 || n > max) throw new IOException("Mesh count exceeds limit");
        return n;
    }

    private static void require(ByteBuffer b, long n) throws IOException {
        if (n < 0 || n > b.remaining()) throw new IOException("Truncated mesh");
    }
}
