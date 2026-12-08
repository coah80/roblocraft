package com.roblocraft.luau.vm;

public final class LObject {
    private LObject() {}

    public static int ttype(Object o) {
        if (o == null) return Lua.LUA_TNIL;
        if (o instanceof Double) return Lua.LUA_TNUMBER;
        if (o instanceof String) return Lua.LUA_TSTRING;
        if (o instanceof Boolean) return Lua.LUA_TBOOLEAN;
        if (o instanceof LuaTable) return Lua.LUA_TTABLE;
        if (o instanceof Closure) return Lua.LUA_TFUNCTION;
        if (o instanceof Userdata) return Lua.LUA_TUSERDATA;
        if (o instanceof LuaVector) return Lua.LUA_TVECTOR;
        if (o instanceof LuaState) return Lua.LUA_TTHREAD;
        if (o instanceof LuaBuffer) return Lua.LUA_TBUFFER;
        if (o instanceof LightUserdata) return Lua.LUA_TLIGHTUSERDATA;
        return Lua.LUA_TNONE;
    }

    public static boolean isfalse(Object o) {
        return o == null || o == Boolean.FALSE || (o instanceof Boolean b && !b);
    }

    public static boolean rawequal(Object a, Object b) {
        if (a instanceof Double x) return b instanceof Double y && x.doubleValue() == y.doubleValue();
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof Double x) return b instanceof Double y && x.doubleValue() == y.doubleValue();
        if (a instanceof String s) return b instanceof String t && s.equals(t);
        if (a instanceof Boolean x) return b instanceof Boolean y && x.booleanValue() == y.booleanValue();
        if (a instanceof LuaVector v) return b instanceof LuaVector w && v.veceq(w);
        if (a instanceof LightUserdata l) return l.equals(b);
        return false;
    }

    public static String num2str(double n) {
        return NumPrint.num2str(n);
    }

    private static boolean isspace(char c) {
        return c == ' ' || (c >= 9 && c <= 13);
    }

    private static int hexval(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    public static double strtod(String s, int start, int[] end) {
        int n = s.length();
        int i = start;
        while (i < n && isspace(s.charAt(i))) i++;
        int signStart = i;
        boolean neg = false;
        if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            neg = s.charAt(i) == '-';
            i++;
        }
        if (i < n) {
            char c = s.charAt(i);
            if (c == 'i' || c == 'I') {
                if (s.regionMatches(true, i, "infinity", 0, 8)) {
                    end[0] = i + 8;
                    return neg ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
                }
                if (s.regionMatches(true, i, "inf", 0, 3)) {
                    end[0] = i + 3;
                    return neg ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
                }
            } else if (c == 'n' || c == 'N') {
                if (s.regionMatches(true, i, "nan", 0, 3)) {
                    int j = i + 3;
                    if (j < n && s.charAt(j) == '(') {
                        int k = j + 1;
                        while (k < n && (Character.isLetterOrDigit(s.charAt(k)) || s.charAt(k) == '_')) k++;
                        if (k < n && s.charAt(k) == ')') j = k + 1;
                    }
                    end[0] = j;
                    return Double.NaN;
                }
            }
        }
        if (i + 1 < n && s.charAt(i) == '0' && (s.charAt(i + 1) == 'x' || s.charAt(i + 1) == 'X')) {
            int j = i + 2;
            int digitsStart = j;
            boolean any = false;
            while (j < n && hexval(s.charAt(j)) >= 0) {
                j++;
                any = true;
            }
            int intEnd = j;
            int fracStart = j;
            int fracEnd = j;
            if (j < n && s.charAt(j) == '.') {
                int k = j + 1;
                while (k < n && hexval(s.charAt(k)) >= 0) {
                    k++;
                    any = true;
                }
                if (any) {
                    fracStart = j + 1;
                    fracEnd = k;
                    j = k;
                }
            }
            if (any) {
                int expPart = 0;
                boolean hasExp = false;
                if (j < n && (s.charAt(j) == 'p' || s.charAt(j) == 'P')) {
                    int k = j + 1;
                    boolean eneg = false;
                    if (k < n && (s.charAt(k) == '+' || s.charAt(k) == '-')) {
                        eneg = s.charAt(k) == '-';
                        k++;
                    }
                    int ds = k;
                    long ev = 0;
                    while (k < n && s.charAt(k) >= '0' && s.charAt(k) <= '9') {
                        if (ev < 100000) ev = ev * 10 + (s.charAt(k) - '0');
                        k++;
                    }
                    if (k > ds) {
                        expPart = (int) (eneg ? -ev : ev);
                        hasExp = true;
                        j = k;
                    }
                }
                StringBuilder lit = new StringBuilder("0x");
                lit.append(intEnd > digitsStart ? s.substring(digitsStart, intEnd) : "0");
                if (fracEnd > fracStart) lit.append('.').append(s, fracStart, fracEnd);
                lit.append('p').append(hasExp ? expPart : 0);
                double v;
                try {
                    v = Double.parseDouble(lit.toString());
                } catch (NumberFormatException e) {
                    v = 0;
                }
                end[0] = j;
                return neg ? -v : v;
            }
            end[0] = i + 1;
            return neg ? -0.0 : 0.0;
        }
        int j = i;
        boolean any = false;
        while (j < n && s.charAt(j) >= '0' && s.charAt(j) <= '9') {
            j++;
            any = true;
        }
        if (j < n && s.charAt(j) == '.') {
            int k = j + 1;
            while (k < n && s.charAt(k) >= '0' && s.charAt(k) <= '9') {
                k++;
                any = true;
            }
            if (any) j = k;
        }
        if (!any) {
            end[0] = start;
            return 0;
        }
        if (j < n && (s.charAt(j) == 'e' || s.charAt(j) == 'E')) {
            int k = j + 1;
            if (k < n && (s.charAt(k) == '+' || s.charAt(k) == '-')) k++;
            int ds = k;
            while (k < n && s.charAt(k) >= '0' && s.charAt(k) <= '9') k++;
            if (k > ds) j = k;
        }
        end[0] = j;
        double v;
        try {
            v = Double.parseDouble(s.substring(signStart, j));
        } catch (NumberFormatException e) {
            v = 0;
        }
        return v;
    }

    public static boolean str2d(String s, double[] result) {
        int[] end = new int[1];
        double v = strtod(s, 0, end);
        if (end[0] == 0 && !startsWithNumber(s)) return false;
        int e = end[0];
        if (e == 0) return false;
        result[0] = v;
        int n = s.length();
        while (e < n && isspace(s.charAt(e))) e++;
        return e == n;
    }

    private static boolean startsWithNumber(String s) {
        return !s.isEmpty();
    }

    public static Double str2num(String s) {
        double[] r = new double[1];
        if (s.indexOf('\0') >= 0) {
            int[] end = new int[1];
            double v = strtod(s, 0, end);
            if (end[0] == 0) return null;
            int z = s.indexOf('\0');
            if (end[0] != z) {
                int e = end[0];
                while (e < z && isspace(s.charAt(e))) e++;
                if (e != z) return null;
            }
            return v;
        }
        return str2d(s, r) ? r[0] : null;
    }

    public static String chunkid(String source) {
        final int buflen = Lua.LUA_IDSIZE;
        int srclen = source.length();
        if (srclen > 0 && source.charAt(0) == '=') {
            if (srclen <= buflen) return source.substring(1);
            return source.substring(1, buflen);
        } else if (srclen > 0 && source.charAt(0) == '@') {
            if (srclen <= buflen) return source.substring(1);
            return "..." + source.substring(srclen - (buflen - 4));
        } else {
            int len = 0;
            while (len < srclen && source.charAt(len) != '\n' && source.charAt(len) != '\r') len++;
            int bl = buflen - 15;
            if (len > bl) len = bl;
            StringBuilder sb = new StringBuilder("[string \"");
            if (len < srclen) {
                sb.append(source, 0, len);
                sb.append("...");
            } else {
                sb.append(source);
            }
            sb.append("\"]");
            return sb.toString();
        }
    }

    public static String objtypename(LuaState L, Object o) {
        if (o instanceof Userdata u && u.tag != Lua.UTAG_PROXY && u.metatable != null) {
            Object type = u.metatable.getstr(L.global.tmname[Lua.TM_TYPE]);
            if (type instanceof String s) return s;
            return Lua.luaT_typenames[Lua.LUA_TUSERDATA];
        }
        if (o instanceof LightUserdata lu) {
            if (lu.tag >= 0 && lu.tag < Lua.LUA_LUTAG_LIMIT) {
                String name = L.global.lightuserdataname[lu.tag];
                if (name != null) return name;
            }
        }
        int t = ttype(o);
        if (t < 0) t = 0;
        LuaTable mt = L.global.mt[t];
        if (mt != null) {
            Object type = mt.getstr(L.global.tmname[Lua.TM_TYPE]);
            if (type instanceof String s) return s;
        }
        return Lua.luaT_typenames[t];
    }

    public static String vfstring(String fmt, Object... args) {
        String s = CFormat.sprintf(fmt, args);
        int nul = s.indexOf(' ');
        int end = Math.min(nul < 0 ? s.length() : nul, Lua.LUA_BUFFERSIZE - 1);
        return end < s.length() ? s.substring(0, end) : s;
    }

    public static String format(String fmt, Object... args) {
        return CFormat.sprintf(fmt, args);
    }
}
