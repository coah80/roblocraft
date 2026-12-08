package com.roblocraft.luau.vm;

import static com.roblocraft.luau.bytecode.Bytecode.*;

import java.nio.charset.StandardCharsets;

public final class LuaLoad {
    private LuaLoad() {}

    private static final class Reader {
        final byte[] d;
        int off;

        Reader(byte[] d) {
            this.d = d;
        }

        int u8() {
            return d[off++] & 0xff;
        }

        int i32() {
            int v = (d[off] & 0xff) | ((d[off + 1] & 0xff) << 8) | ((d[off + 2] & 0xff) << 16) | ((d[off + 3] & 0xff) << 24);
            off += 4;
            return v;
        }

        double f64() {
            long lo = i32() & 0xffffffffL;
            long hi = i32() & 0xffffffffL;
            return Double.longBitsToDouble(lo | (hi << 32));
        }

        float f32() {
            return Float.intBitsToFloat(i32());
        }

        int varint() {
            int result = 0;
            int shift = 0;
            int b;
            do {
                b = u8();
                result |= (b & 127) << shift;
                shift += 7;
            } while ((b & 128) != 0);
            return result;
        }

        long varint64() {
            long result = 0;
            int shift = 0;
            int b;
            do {
                b = u8();
                result |= ((long) (b & 127)) << shift;
                shift += 7;
            } while ((b & 128) != 0);
            return result;
        }

        String string(String[] strings) {
            int id = varint();
            return id == 0 ? null : strings[id - 1];
        }
    }

    private static Object resolveImportSafe(LuaState L, Object[] k, int id) {
        if (!L.gt.safeenv) return null;
        final int oldTop = L.top;
        final Object[] result = new Object[1];
        int status = LDo.luaD_pcall(L, l -> {
            LDo.luaD_checkstack(l, 1);
            l.stack[l.top] = null;
            l.top++;
            result[0] = LVM.luaV_getimport(l, l.gt, k, id, true);
        }, oldTop, 0);
        L.top = oldTop;
        return status == 0 ? result[0] : null;
    }

    public static int luau_load(LuaState L, String chunkname, byte[] data, int env) {
        try {
            return loadsafe(L, chunkname, data, env);
        } catch (IndexOutOfBoundsException | NegativeArraySizeException e) {
            L.lua_pushlstring(LObject.chunkid(chunkname) + ": bytecode is malformed");
            return 1;
        }
    }

    private static int loadsafe(LuaState L, String chunkname, byte[] data, int env) {
        Reader r = new Reader(data);

        int version = r.u8();

        if (version == 0) {
            String chunkid = LObject.chunkid(chunkname);
            L.lua_pushlstring(chunkid + new String(data, r.off, data.length - r.off, StandardCharsets.ISO_8859_1));
            return 1;
        }

        if (version < LBC_VERSION_MIN || version > LBC_VERSION_MAX) {
            String chunkid = LObject.chunkid(chunkname);
            L.lua_pushfstring("%s: bytecode version mismatch (expected [%d..%d], got %d)", chunkid, LBC_VERSION_MIN, LBC_VERSION_MAX, version);
            return 1;
        }

        int typesversion = 0;

        if (version >= 4) {
            typesversion = r.u8();
            if (typesversion < LBC_TYPE_VERSION_MIN || typesversion > LBC_TYPE_VERSION_MAX) {
                String chunkid = LObject.chunkid(chunkname);
                L.lua_pushfstring("%s: bytecode type version mismatch (expected [%d..%d], got %d)", chunkid, LBC_TYPE_VERSION_MIN,
                    LBC_TYPE_VERSION_MAX, typesversion);
                return 1;
            }
        }

        LuaTable envt = env == 0 ? L.gt : (LuaTable) L.luaA_toobject(env);

        int stringCount = r.varint();
        String[] strings = new String[stringCount];

        for (int i = 0; i < stringCount; ++i) {
            int length = r.varint();
            strings[i] = new String(data, r.off, length, StandardCharsets.ISO_8859_1);
            r.off += length;
        }

        if (typesversion == 3) {
            int index = r.u8();
            while (index != 0) {
                r.string(strings);
                index = r.u8();
            }
        }

        int protoCount = r.varint();
        Proto[] protos = new Proto[protoCount];

        for (int i = 0; i < protoCount; ++i) {
            int protoSize = 0;
            if (version >= 12) protoSize = r.varint();
            int protoStartOffset = r.off;
            Proto p = new Proto();
            p.source = chunkname;
            p.bytecodeid = i;
            p.funid = 0;

            p.maxstacksize = r.u8();
            p.numparams = r.u8();
            p.nups = r.u8();
            p.is_vararg = r.u8();

            if (version >= 4) {
                p.flags = r.u8();

                if (typesversion == 1 || typesversion == 2 || typesversion == 3) {
                    int typesize = r.varint();
                    r.off += typesize;
                }
            }

            int sizecode = r.varint();
            p.code = new int[sizecode];
            for (int j = 0; j < sizecode; ++j) p.code[j] = r.i32();

            int sizek = r.varint();
            p.k = new Object[sizek];

            for (int j = 0; j < sizek; ++j) {
                switch (r.u8()) {
                    case LBC_CONSTANT_NIL:
                        break;

                    case LBC_CONSTANT_BOOLEAN:
                        p.k[j] = r.u8() != 0 ? Boolean.TRUE : Boolean.FALSE;
                        break;

                    case LBC_CONSTANT_NUMBER:
                        p.k[j] = r.f64();
                        break;

                    case LBC_CONSTANT_VECTOR: {
                        float x = r.f32();
                        float y = r.f32();
                        float z = r.f32();
                        r.f32();
                        p.k[j] = new LuaVector(x, y, z);
                        break;
                    }

                    case LBC_CONSTANT_VECTORD: {
                        double x = r.f64();
                        double y = r.f64();
                        double z = r.f64();
                        r.f64();
                        p.k[j] = new LuaVector(x, y, z);
                        break;
                    }

                    case LBC_CONSTANT_STRING:
                        p.k[j] = r.string(strings);
                        break;

                    case LBC_CONSTANT_IMPORT: {
                        int iid = r.i32();
                        p.k[j] = resolveImportSafe(L, p.k, iid);
                        break;
                    }

                    case LBC_CONSTANT_TABLE: {
                        int keys = r.varint();
                        LuaTable h = new LuaTable(L, 0, keys);
                        for (int q = 0; q < keys; ++q) {
                            int key = r.varint();
                            h.set(L, p.k[key], 0.0);
                        }
                        p.k[j] = h;
                        break;
                    }

                    case LBC_CONSTANT_TABLE_WITH_CONSTANTS: {
                        int keys = r.varint();
                        LuaTable h = new LuaTable(L, 0, keys);
                        int[] nilKeys = new int[keys];
                        int nilKeysSize = 0;

                        for (int q = 0; q < keys; ++q) {
                            int key = r.varint();
                            int constantIdx = r.i32();
                            if (constantIdx >= 0) {
                                Object constant = p.k[constantIdx];
                                if (constant == null) {
                                    h.set(L, p.k[key], 0.0);
                                    nilKeys[nilKeysSize++] = key;
                                } else {
                                    h.set(L, p.k[key], constant);
                                }
                            } else {
                                h.set(L, p.k[key], 0.0);
                            }
                        }

                        for (int q = 0; q < nilKeysSize; q++) h.set(L, p.k[nilKeys[q]], null);

                        p.k[j] = h;
                        break;
                    }

                    case LBC_CONSTANT_CLOSURE: {
                        int fid = r.varint();
                        Closure cl = LFunc.luaF_newLclosure(L, protos[fid].nups, envt, protos[fid]);
                        cl.preload = cl.nupvalues > 0;
                        p.k[j] = cl;
                        break;
                    }

                    default:
                        L.lua_pushfstring("%s: unsupported bytecode constant kind", LObject.chunkid(chunkname));
                        return 1;
                }
            }

            int sizep = r.varint();
            p.p = new Proto[sizep];
            for (int j = 0; j < sizep; ++j) {
                int fid = r.varint();
                p.p[j] = protos[fid];
            }

            p.linedefined = r.varint();
            p.debugname = r.string(strings);

            int lineinfo = r.u8();

            if (lineinfo != 0) {
                p.linegaplog2 = r.u8();

                int intervals = ((sizecode - 1) >> p.linegaplog2) + 1;

                p.lineinfo = new byte[sizecode];
                p.abslineinfo = new int[intervals];

                int lastoffset = 0;
                for (int j = 0; j < sizecode; ++j) {
                    lastoffset = (lastoffset + r.u8()) & 0xff;
                    p.lineinfo[j] = (byte) lastoffset;
                }

                int lastline = 0;
                for (int j = 0; j < intervals; ++j) {
                    lastline += r.i32();
                    p.abslineinfo[j] = lastline;
                }
            }

            int debuginfo = r.u8();

            if (debuginfo != 0) {
                int sizelocvars = r.varint();
                p.locvars = new LocVar[sizelocvars];

                for (int j = 0; j < sizelocvars; ++j) {
                    LocVar lv = new LocVar();
                    lv.varname = r.string(strings);
                    lv.startpc = r.varint();
                    lv.endpc = r.varint();
                    lv.reg = r.u8();
                    p.locvars[j] = lv;
                }

                int sizeupvalues = r.varint();
                p.upvalues = new String[sizeupvalues];

                for (int j = 0; j < sizeupvalues; ++j) p.upvalues[j] = r.string(strings);
            }

            if (version >= 11) {
                int feedbackvecsize = r.varint();
                for (int j = 0; j < feedbackvecsize; j++) {
                    r.u8();
                    r.varint();
                }
            }

            if (version >= 12) {
                if ((p.flags & LPF_INLINABLE) != 0) r.varint64();
                r.off = protoStartOffset + protoSize;
            }

            L.global.alloc(64L + 4L * sizecode + 16L * sizek);
            protos[i] = p;
        }

        int mainid = r.varint();
        Proto main = protos[mainid];

        Closure cl = LFunc.luaF_newLclosure(L, 0, envt, main);
        L.pushvalueRaw(cl);

        return 0;
    }
}
