package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.LVM;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;

public final class BufLib {
    private BufLib() {}

    private static boolean isoutofbounds(int offset, int len, int accessize) {
        return Integer.toUnsignedLong(offset) + Integer.toUnsignedLong(accessize) > Integer.toUnsignedLong(len);
    }

    private static int buffer_create(LuaState L) {
        int size = L.luaL_checkinteger(1);
        L.luaL_argcheck(size >= 0, 1, "size");
        L.lua_newbuffer(size);
        return 1;
    }

    private static int buffer_fromstring(LuaState L) {
        String val = L.luaL_checklstring(1);
        int len = val.length();
        byte[] data = L.lua_newbuffer(len);
        for (int i = 0; i < len; i++) data[i] = (byte) val.charAt(i);
        return 1;
    }

    private static String bytesToString(byte[] data, int offset, int size) {
        char[] c = new char[size];
        for (int i = 0; i < size; i++) c[i] = (char) (data[offset + i] & 0xFF);
        return new String(c);
    }

    private static int buffer_tostring(LuaState L) {
        byte[] data = L.luaL_checkbuffer(1);
        L.lua_pushlstring(bytesToString(data, 0, data.length));
        return 1;
    }

    private static void bounds(LuaState L, int offset, int len, int access) {
        if (isoutofbounds(offset, len, access)) L.luaL_error("buffer access out of bounds");
    }

    private static int u8(byte[] b, int i) {
        return b[i] & 0xFF;
    }

    private static int readI8(byte[] b, int o) {
        return b[o];
    }

    private static int readU8(byte[] b, int o) {
        return b[o] & 0xFF;
    }

    private static int readI16(byte[] b, int o) {
        return (short) (u8(b, o) | (u8(b, o + 1) << 8));
    }

    private static int readU16(byte[] b, int o) {
        return u8(b, o) | (u8(b, o + 1) << 8);
    }

    private static int readI32(byte[] b, int o) {
        return u8(b, o) | (u8(b, o + 1) << 8) | (u8(b, o + 2) << 16) | (u8(b, o + 3) << 24);
    }

    private static void writeI8(byte[] b, int o, int v) {
        b[o] = (byte) v;
    }

    private static void writeI16(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >>> 8);
    }

    private static void writeI32(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >>> 8);
        b[o + 2] = (byte) (v >>> 16);
        b[o + 3] = (byte) (v >>> 24);
    }

    private static int readint(LuaState L, int nbytes, boolean signed) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        bounds(L, offset, buf.length, nbytes);
        double val;
        if (nbytes == 1) val = signed ? readI8(buf, offset) : readU8(buf, offset);
        else if (nbytes == 2) val = signed ? readI16(buf, offset) : readU16(buf, offset);
        else {
            int bits = readI32(buf, offset);
            val = signed ? bits : Integer.toUnsignedLong(bits);
        }
        L.lua_pushnumber(val);
        return 1;
    }

    private static int writeint(LuaState L, int nbytes) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        int value = L.luaL_checkunsigned(3);
        bounds(L, offset, buf.length, nbytes);
        if (nbytes == 1) writeI8(buf, offset, value);
        else if (nbytes == 2) writeI16(buf, offset, value);
        else writeI32(buf, offset, value);
        return 0;
    }

    private static int buffer_readi8(LuaState L) {
        return readint(L, 1, true);
    }

    private static int buffer_readu8(LuaState L) {
        return readint(L, 1, false);
    }

    private static int buffer_readi16(LuaState L) {
        return readint(L, 2, true);
    }

    private static int buffer_readu16(LuaState L) {
        return readint(L, 2, false);
    }

    private static int buffer_readi32(LuaState L) {
        return readint(L, 4, true);
    }

    private static int buffer_readu32(LuaState L) {
        return readint(L, 4, false);
    }

    private static int buffer_writei8(LuaState L) {
        return writeint(L, 1);
    }

    private static int buffer_writeu8(LuaState L) {
        return writeint(L, 1);
    }

    private static int buffer_writei16(LuaState L) {
        return writeint(L, 2);
    }

    private static int buffer_writeu16(LuaState L) {
        return writeint(L, 2);
    }

    private static int buffer_writei32(LuaState L) {
        return writeint(L, 4);
    }

    private static int buffer_writeu32(LuaState L) {
        return writeint(L, 4);
    }

    private static int buffer_readf32(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        bounds(L, offset, buf.length, 4);
        L.lua_pushnumber(Float.intBitsToFloat(readI32(buf, offset)));
        return 1;
    }

    private static int buffer_readf64(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        bounds(L, offset, buf.length, 8);
        long bits = 0;
        for (int i = 0; i < 8; i++) bits |= (buf[offset + i] & 0xFFL) << (8 * i);
        L.lua_pushnumber(Double.longBitsToDouble(bits));
        return 1;
    }

    private static int buffer_writef32(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        double value = L.luaL_checknumber(3);
        bounds(L, offset, buf.length, 4);
        writeI32(buf, offset, Float.floatToRawIntBits((float) value));
        return 0;
    }

    private static int buffer_writef64(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        double value = L.luaL_checknumber(3);
        bounds(L, offset, buf.length, 8);
        long bits = Double.doubleToRawLongBits(value);
        for (int i = 0; i < 8; i++) buf[offset + i] = (byte) (bits >>> (8 * i));
        return 0;
    }

    private static int buffer_readstring(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        int size = L.luaL_checkinteger(3);
        L.luaL_argcheck(size >= 0, 3, "size");
        bounds(L, offset, buf.length, size);
        L.lua_pushlstring(bytesToString(buf, offset, size));
        return 1;
    }

    private static int buffer_writestring(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        String val = L.luaL_checklstring(3);
        int size = val.length();
        int count = L.luaL_optinteger(4, size);
        L.luaL_argcheck(count >= 0, 4, "count");
        if (Integer.compareUnsigned(count, size) > 0) L.luaL_error("string length overflow");
        bounds(L, offset, buf.length, count);
        for (int i = 0; i < count; i++) buf[offset + i] = (byte) val.charAt(i);
        return 0;
    }

    private static int buffer_len(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        L.lua_pushnumber((double) Integer.toUnsignedLong(buf.length));
        return 1;
    }

    private static int buffer_copy(LuaState L) {
        byte[] tbuf = L.luaL_checkbuffer(1);
        int toffset = L.luaL_checkinteger(2);
        byte[] sbuf = L.luaL_checkbuffer(3);
        int soffset = L.luaL_optinteger(4, 0);
        int size = L.luaL_optinteger(5, sbuf.length - soffset);
        if (size < 0) L.luaL_error("buffer access out of bounds");
        bounds(L, soffset, sbuf.length, size);
        bounds(L, toffset, tbuf.length, size);
        System.arraycopy(sbuf, soffset, tbuf, toffset, size);
        return 0;
    }

    private static int buffer_fill(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        int offset = L.luaL_checkinteger(2);
        int value = L.luaL_checkunsigned(3);
        int size = L.luaL_optinteger(4, buf.length - offset);
        if (size < 0) L.luaL_error("buffer access out of bounds");
        bounds(L, offset, buf.length, size);
        byte b = (byte) (value & 0xff);
        for (int i = 0; i < size; i++) buf[offset + i] = b;
        return 0;
    }

    private static long loadle(byte[] buf, int start, int n) {
        long data = 0;
        for (int i = 0; i < n; i++) data |= (buf[start + i] & 0xFFL) << (8 * i);
        return data;
    }

    private static void storele(byte[] buf, int start, int n, long data) {
        for (int i = 0; i < n; i++) buf[start + i] = (byte) (data >>> (8 * i));
    }

    private static int buffer_readbits(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        long bitoffset = LVM.num2long(L.luaL_checknumber(2));
        int bitcount = L.luaL_checkinteger(3);
        if (bitoffset < 0) L.luaL_error("buffer access out of bounds");
        if (Integer.compareUnsigned(bitcount, 32) > 0) L.luaL_error("bit count is out of range of [0; 32]");
        if (Long.compareUnsigned(bitoffset + (long) bitcount, (long) buf.length * 8L) > 0) L.luaL_error("buffer access out of bounds");
        int startbyte = (int) (bitoffset / 8);
        int endbyte = (int) ((bitoffset + bitcount + 7) / 8);
        long data = loadle(buf, startbyte, endbyte - startbyte);
        long subbyteoffset = bitoffset & 7;
        long mask = (1L << bitcount) - 1;
        L.lua_pushunsigned((int) ((data >>> subbyteoffset) & mask));
        return 1;
    }

    private static int buffer_writebits(LuaState L) {
        byte[] buf = L.luaL_checkbuffer(1);
        long bitoffset = LVM.num2long(L.luaL_checknumber(2));
        int bitcount = L.luaL_checkinteger(3);
        int value = L.luaL_checkunsigned(4);
        if (bitoffset < 0) L.luaL_error("buffer access out of bounds");
        if (Integer.compareUnsigned(bitcount, 32) > 0) L.luaL_error("bit count is out of range of [0; 32]");
        if (Long.compareUnsigned(bitoffset + (long) bitcount, (long) buf.length * 8L) > 0) L.luaL_error("buffer access out of bounds");
        int startbyte = (int) (bitoffset / 8);
        int endbyte = (int) ((bitoffset + bitcount + 7) / 8);
        int nbytes = endbyte - startbyte;
        long data = loadle(buf, startbyte, nbytes);
        long subbyteoffset = bitoffset & 7;
        long mask = ((1L << bitcount) - 1) << subbyteoffset;
        data = (data & ~mask) | ((Integer.toUnsignedLong(value) << subbyteoffset) & mask);
        storele(buf, startbyte, nbytes, data);
        return 0;
    }

    private static final LuaReg[] bufferlib = {
        new LuaReg("create", BufLib::buffer_create),
        new LuaReg("fromstring", BufLib::buffer_fromstring),
        new LuaReg("tostring", BufLib::buffer_tostring),
        new LuaReg("readi8", BufLib::buffer_readi8),
        new LuaReg("readu8", BufLib::buffer_readu8),
        new LuaReg("readi16", BufLib::buffer_readi16),
        new LuaReg("readu16", BufLib::buffer_readu16),
        new LuaReg("readi32", BufLib::buffer_readi32),
        new LuaReg("readu32", BufLib::buffer_readu32),
        new LuaReg("readf32", BufLib::buffer_readf32),
        new LuaReg("readf64", BufLib::buffer_readf64),
        new LuaReg("writei8", BufLib::buffer_writei8),
        new LuaReg("writeu8", BufLib::buffer_writeu8),
        new LuaReg("writei16", BufLib::buffer_writei16),
        new LuaReg("writeu16", BufLib::buffer_writeu16),
        new LuaReg("writei32", BufLib::buffer_writei32),
        new LuaReg("writeu32", BufLib::buffer_writeu32),
        new LuaReg("writef32", BufLib::buffer_writef32),
        new LuaReg("writef64", BufLib::buffer_writef64),
        new LuaReg("readstring", BufLib::buffer_readstring),
        new LuaReg("writestring", BufLib::buffer_writestring),
        new LuaReg("len", BufLib::buffer_len),
        new LuaReg("copy", BufLib::buffer_copy),
        new LuaReg("fill", BufLib::buffer_fill),
        new LuaReg("readbits", BufLib::buffer_readbits),
        new LuaReg("writebits", BufLib::buffer_writebits),
    };

    public static int luaopen_buffer(LuaState L) {
        L.luaL_register("buffer", bufferlib);
        return 1;
    }
}
