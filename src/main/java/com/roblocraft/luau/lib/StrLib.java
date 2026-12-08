package com.roblocraft.luau.lib;

import static com.roblocraft.luau.vm.Lua.*;

import com.roblocraft.luau.vm.CFormat;
import com.roblocraft.luau.vm.LVM;
import com.roblocraft.luau.vm.LuaCallbacks;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaStrbuf;

public final class StrLib {
    private StrLib() {}

    private static final int MAXSSIZE = 1 << 30;

    private static int at(String s, int i) {
        return i >= 0 && i < s.length() ? s.charAt(i) : 0;
    }

    private static int str_len(LuaState L) {
        String s = L.luaL_checklstring(1);
        L.lua_pushinteger(s.length());
        return 1;
    }

    private static int posrelat(int pos, int len) {
        if (pos < 0) pos += len + 1;
        return pos >= 0 ? pos : 0;
    }

    private static int str_sub(LuaState L) {
        String s = L.luaL_checklstring(1);
        int l = s.length();
        int start = posrelat(L.luaL_checkinteger(2), l);
        int end = posrelat(L.luaL_optinteger(3, -1), l);
        if (start < 1) start = 1;
        if (end > l) end = l;
        if (start <= end) L.lua_pushlstring(s.substring(start - 1, end));
        else L.lua_pushliteral("");
        return 1;
    }

    private static int str_reverse(LuaState L) {
        String s = L.luaL_checklstring(1);
        L.lua_pushlstring(new StringBuilder(s).reverse().toString());
        return 1;
    }

    private static int str_lower(LuaState L) {
        String s = L.luaL_checklstring(1);
        int l = s.length();
        StringBuilder sb = new StringBuilder(l);
        for (int i = 0; i < l; i++) sb.append((char) tolower(s.charAt(i)));
        L.lua_pushlstring(sb.toString());
        return 1;
    }

    private static int str_upper(LuaState L) {
        String s = L.luaL_checklstring(1);
        int l = s.length();
        StringBuilder sb = new StringBuilder(l);
        for (int i = 0; i < l; i++) sb.append((char) toupper(s.charAt(i)));
        L.lua_pushlstring(sb.toString());
        return 1;
    }

    private static int str_rep(LuaState L) {
        String s = L.luaL_checklstring(1);
        int l = s.length();
        int n = L.luaL_checkinteger(2);

        if (n <= 0) {
            L.lua_pushliteral("");
            return 1;
        }

        if (l > (long) MAXSSIZE / n) L.luaL_error("resulting string too large");

        L.lua_pushlstring(s.repeat(n));
        return 1;
    }

    private static int str_byte(LuaState L) {
        String s = L.luaL_checklstring(1);
        int l = s.length();
        int posi = posrelat(L.luaL_optinteger(2, 1), l);
        int pose = posrelat(L.luaL_optinteger(3, posi), l);
        int n, i;
        if (posi <= 0) posi = 1;
        if (Integer.toUnsignedLong(pose) > l) pose = l;
        if (posi > pose) return 0;
        n = pose - posi + 1;
        if (posi + n <= pose) L.luaL_error("string slice too long");
        L.luaL_checkstack(n, "string slice too long");
        for (i = 0; i < n; i++) L.lua_pushinteger(s.charAt(posi + i - 1));
        return n;
    }

    private static int str_char(LuaState L) {
        int n = L.lua_gettop();

        StringBuilder sb = new StringBuilder(n);

        for (int i = 1; i <= n; i++) {
            int c = L.luaL_checkinteger(i);
            L.luaL_argcheck((c & 0xFF) == c, i, "invalid value");

            sb.append((char) (c & 0xFF));
        }
        L.lua_pushlstring(sb.toString());
        return 1;
    }

    private static final int CAP_UNFINISHED = -1;
    private static final int CAP_POSITION = -2;

    private static final class MatchState {
        int matchdepth;
        String src;
        int src_init;
        int src_end;
        String pat;
        int p_end;
        LuaState L;
        int level;
        final int[] captureInit = new int[LUA_MAXCAPTURES];
        final int[] captureLen = new int[LUA_MAXCAPTURES];
    }

    private static final int L_ESC = '%';
    private static final String SPECIALS = "^$*+?.([%-";

    private static boolean isalpha(int c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isdigit(int c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isalnum(int c) {
        return isalpha(c) || isdigit(c);
    }

    private static boolean iscntrl(int c) {
        return (c >= 0 && c < 32) || c == 127;
    }

    private static boolean isgraph(int c) {
        return c > 32 && c < 127;
    }

    private static boolean islower(int c) {
        return c >= 'a' && c <= 'z';
    }

    private static boolean isupper(int c) {
        return c >= 'A' && c <= 'Z';
    }

    private static boolean ispunct(int c) {
        return isgraph(c) && !isalnum(c);
    }

    private static boolean isspace(int c) {
        return (c >= 9 && c <= 13) || c == 32;
    }

    private static boolean isxdigit(int c) {
        return isdigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static int tolower(int c) {
        return isupper(c) ? c + 32 : c;
    }

    private static int toupper(int c) {
        return islower(c) ? c - 32 : c;
    }

    private static int check_capture(MatchState ms, int l) {
        l -= '1';
        if (l < 0 || l >= ms.level || ms.captureLen[l] == CAP_UNFINISHED) ms.L.luaL_error("invalid capture index %%%d", l + 1);
        return l;
    }

    private static int capture_to_close(MatchState ms) {
        int level = ms.level;
        for (level--; level >= 0; level--) if (ms.captureLen[level] == CAP_UNFINISHED) return level;
        ms.L.luaL_error("invalid pattern capture");
        return -1;
    }

    private static int classend(MatchState ms, int p) {
        switch (at(ms.pat, p++)) {
            case L_ESC: {
                if (p == ms.p_end) ms.L.luaL_error("malformed pattern (ends with '%%')");
                return p + 1;
            }
            case '[': {
                if (at(ms.pat, p) == '^') p++;
                do {
                    if (p == ms.p_end) ms.L.luaL_error("malformed pattern (missing ']')");
                    if (at(ms.pat, p++) == L_ESC && p < ms.p_end) p++;
                } while (at(ms.pat, p) != ']');
                return p + 1;
            }
            default: {
                return p;
            }
        }
    }

    private static boolean match_class(int c, int cl) {
        boolean res;
        switch (tolower(cl)) {
            case 'a':
                res = isalpha(c);
                break;
            case 'c':
                res = iscntrl(c);
                break;
            case 'd':
                res = isdigit(c);
                break;
            case 'g':
                res = isgraph(c);
                break;
            case 'l':
                res = islower(c);
                break;
            case 'p':
                res = ispunct(c);
                break;
            case 's':
                res = isspace(c);
                break;
            case 'u':
                res = isupper(c);
                break;
            case 'w':
                res = isalnum(c);
                break;
            case 'x':
                res = isxdigit(c);
                break;
            case 'z':
                res = c == 0;
                break;
            default:
                return cl == c;
        }
        return islower(cl) ? res : !res;
    }

    private static boolean matchbracketclass(MatchState ms, int c, int p, int ec) {
        boolean sig = true;
        if (at(ms.pat, p + 1) == '^') {
            sig = false;
            p++;
        }
        while (++p < ec) {
            if (at(ms.pat, p) == L_ESC) {
                p++;
                if (match_class(c, at(ms.pat, p))) return sig;
            } else if (at(ms.pat, p + 1) == '-' && p + 2 < ec) {
                p += 2;
                if (at(ms.pat, p - 2) <= c && c <= at(ms.pat, p)) return sig;
            } else if (at(ms.pat, p) == c) return sig;
        }
        return !sig;
    }

    private static boolean singlematch(MatchState ms, int s, int p, int ep) {
        if (s >= ms.src_end) return false;
        int c = at(ms.src, s);
        switch (at(ms.pat, p)) {
            case '.':
                return true;
            case L_ESC:
                return match_class(c, at(ms.pat, p + 1));
            case '[':
                return matchbracketclass(ms, c, p, ep - 1);
            default:
                return at(ms.pat, p) == c;
        }
    }

    private static int matchbalance(MatchState ms, int s, int p) {
        if (p >= ms.p_end - 1) ms.L.luaL_error("malformed pattern (missing arguments to '%%b')");
        if (at(ms.src, s) != at(ms.pat, p)) return -1;
        int b = at(ms.pat, p);
        int e = at(ms.pat, p + 1);
        int cont = 1;
        while (++s < ms.src_end) {
            int c = at(ms.src, s);
            if (c == e) {
                if (--cont == 0) return s + 1;
            } else if (c == b) cont++;
        }
        return -1;
    }

    private static int max_expand(MatchState ms, int s, int p, int ep) {
        int i = 0;
        while (singlematch(ms, s + i, p, ep)) i++;
        while (i >= 0) {
            int res = match(ms, s + i, ep + 1);
            if (res != -1) return res;
            i--;
        }
        return -1;
    }

    private static int min_expand(MatchState ms, int s, int p, int ep) {
        for (; ; ) {
            int res = match(ms, s, ep + 1);
            if (res != -1) return res;
            else if (singlematch(ms, s, p, ep)) s++;
            else return -1;
        }
    }

    private static int start_capture(MatchState ms, int s, int p, int what) {
        int res;
        int level = ms.level;
        if (level >= LUA_MAXCAPTURES) ms.L.luaL_error("too many captures");
        ms.captureInit[level] = s;
        ms.captureLen[level] = what;
        ms.level = level + 1;
        if ((res = match(ms, s, p)) == -1) ms.level--;
        return res;
    }

    private static int end_capture(MatchState ms, int s, int p) {
        int l = capture_to_close(ms);
        int res;
        ms.captureLen[l] = s - ms.captureInit[l];
        if ((res = match(ms, s, p)) == -1) ms.captureLen[l] = CAP_UNFINISHED;
        return res;
    }

    private static int match_capture(MatchState ms, int s, int l) {
        l = check_capture(ms, l);
        int len = ms.captureLen[l];
        if (len >= 0 && ms.src_end - s >= len && ms.src.regionMatches(ms.captureInit[l], ms.src, s, len)) return s + len;
        return -1;
    }

    private static int match(MatchState ms, int s, int p) {
        if (ms.matchdepth-- == 0) ms.L.luaL_error("pattern too complex");

        LuaState L = ms.L;
        LuaCallbacks.Interrupt interrupt = L.global.cb.interrupt;

        if (interrupt != null) {
            L.nCcalls++;
            interrupt.call(L, -1);
            L.nCcalls--;
        }

        init:
        while (true) {
            if (p != ms.p_end) {
                boolean dflt = false;
                switch (at(ms.pat, p)) {
                    case '(': {
                        if (at(ms.pat, p + 1) == ')') s = start_capture(ms, s, p + 2, CAP_POSITION);
                        else s = start_capture(ms, s, p + 1, CAP_UNFINISHED);
                        break;
                    }
                    case ')': {
                        s = end_capture(ms, s, p + 1);
                        break;
                    }
                    case '$': {
                        if (p + 1 != ms.p_end) {
                            dflt = true;
                            break;
                        }
                        s = s == ms.src_end ? s : -1;
                        break;
                    }
                    case L_ESC: {
                        switch (at(ms.pat, p + 1)) {
                            case 'b': {
                                s = matchbalance(ms, s, p + 2);
                                if (s != -1) {
                                    p += 4;
                                    continue init;
                                }
                                break;
                            }
                            case 'f': {
                                int ep;
                                int previous;
                                p += 2;
                                if (at(ms.pat, p) != '[') ms.L.luaL_error("missing '[' after '%%f' in pattern");
                                ep = classend(ms, p);
                                previous = s == ms.src_init ? 0 : at(ms.src, s - 1);
                                if (!matchbracketclass(ms, previous, p, ep - 1) && matchbracketclass(ms, at(ms.src, s), p, ep - 1)) {
                                    p = ep;
                                    continue init;
                                }
                                s = -1;
                                break;
                            }
                            case '0':
                            case '1':
                            case '2':
                            case '3':
                            case '4':
                            case '5':
                            case '6':
                            case '7':
                            case '8':
                            case '9': {
                                s = match_capture(ms, s, at(ms.pat, p + 1));
                                if (s != -1) {
                                    p += 2;
                                    continue init;
                                }
                                break;
                            }
                            default:
                                dflt = true;
                        }
                        break;
                    }
                    default:
                        dflt = true;
                }
                if (dflt) {
                    int ep = classend(ms, p);
                    if (!singlematch(ms, s, p, ep)) {
                        int epc = at(ms.pat, ep);
                        if (epc == '*' || epc == '?' || epc == '-') {
                            p = ep + 1;
                            continue init;
                        } else s = -1;
                    } else {
                        switch (at(ms.pat, ep)) {
                            case '?': {
                                int res;
                                if ((res = match(ms, s + 1, ep + 1)) != -1) s = res;
                                else {
                                    p = ep + 1;
                                    continue init;
                                }
                                break;
                            }
                            case '+':
                                s++;
                            case '*':
                                s = max_expand(ms, s, p, ep);
                                break;
                            case '-':
                                s = min_expand(ms, s, p, ep);
                                break;
                            default:
                                s++;
                                p = ep;
                                continue init;
                        }
                    }
                }
            }
            break;
        }
        ms.matchdepth++;
        return s;
    }

    private static void push_onecapture(MatchState ms, int i, int s, int e) {
        if (i >= ms.level) {
            if (i == 0) ms.L.lua_pushlstring(ms.src.substring(s, e));
            else ms.L.luaL_error("invalid capture index");
        } else {
            int l = ms.captureLen[i];
            if (l == CAP_UNFINISHED) ms.L.luaL_error("unfinished capture");
            if (l == CAP_POSITION) ms.L.lua_pushinteger(ms.captureInit[i] - ms.src_init + 1);
            else ms.L.lua_pushlstring(ms.src.substring(ms.captureInit[i], ms.captureInit[i] + l));
        }
    }

    private static int push_captures(MatchState ms, int s, int e) {
        int i;
        int nlevels = ms.level == 0 && s != -1 ? 1 : ms.level;
        ms.L.luaL_checkstack(nlevels, "too many captures");
        for (i = 0; i < nlevels; i++) push_onecapture(ms, i, s, e);
        return nlevels;
    }

    private static boolean nospecials(String p, int l) {
        for (int i = 0; i < l; i++) if (SPECIALS.indexOf(p.charAt(i)) >= 0) return false;
        return true;
    }

    private static void prepstate(MatchState ms, LuaState L, String s, int ls, String p, int pstart, int lp) {
        ms.L = L;
        ms.matchdepth = LUAI_MAXCCALLS;
        ms.src = s;
        ms.src_init = 0;
        ms.src_end = ls;
        ms.pat = p;
        ms.p_end = pstart + lp;
    }

    private static void reprepstate(MatchState ms) {
        ms.level = 0;
    }

    private static int str_find_aux(LuaState L, boolean find) {
        String s = L.luaL_checklstring(1);
        int ls = s.length();
        String p = L.luaL_checklstring(2);
        int lp = p.length();
        int init = posrelat(L.luaL_optinteger(3, 1), ls);
        if (init < 1) init = 1;
        else if (init > ls + 1) {
            L.lua_pushnil();
            return 1;
        }
        if (find && (L.lua_toboolean(4) || nospecials(p, lp))) {
            int s2 = s.indexOf(p, init - 1);
            if (s2 >= 0) {
                L.lua_pushinteger(s2 + 1);
                L.lua_pushinteger(s2 + lp);
                return 2;
            }
        } else {
            MatchState ms = new MatchState();
            int s1 = init - 1;
            boolean anchor = at(p, 0) == '^';
            int pstart = 0;
            if (anchor) {
                pstart++;
                lp--;
            }
            prepstate(ms, L, s, ls, p, pstart, lp);
            do {
                int res;
                reprepstate(ms);
                if ((res = match(ms, s1, pstart)) != -1) {
                    if (find) {
                        L.lua_pushinteger(s1 + 1);
                        L.lua_pushinteger(res);
                        return push_captures(ms, -1, 0) + 2;
                    } else return push_captures(ms, s1, res);
                }
            } while (s1++ < ms.src_end && !anchor);
        }
        L.lua_pushnil();
        return 1;
    }

    private static int str_find(LuaState L) {
        return str_find_aux(L, true);
    }

    private static int str_match(LuaState L) {
        return str_find_aux(L, false);
    }

    private static int gmatch_aux(LuaState L) {
        MatchState ms = new MatchState();
        String s = L.lua_tolstring(lua_upvalueindex(1));
        int ls = s.length();
        String p = L.lua_tolstring(lua_upvalueindex(2));
        int lp = p.length();
        int src;
        prepstate(ms, L, s, ls, p, 0, lp);
        for (src = L.lua_tointeger(lua_upvalueindex(3)); src <= ms.src_end; src++) {
            int e;
            reprepstate(ms);
            if ((e = match(ms, src, 0)) != -1) {
                int newstart = e;
                if (e == src) newstart++;
                L.lua_pushinteger(newstart);
                L.lua_replace(lua_upvalueindex(3));
                return push_captures(ms, src, e);
            }
        }
        return 0;
    }

    private static int gmatch(LuaState L) {
        L.luaL_checkstring(1);
        L.luaL_checkstring(2);
        L.lua_settop(2);
        L.lua_pushinteger(0);
        L.lua_pushcclosurek(StrLib::gmatch_aux, null, 3, null);
        return 1;
    }

    private static void add_s(MatchState ms, LuaStrbuf b, int s, int e) {
        String news = ms.L.lua_tolstring(3);
        int l = news.length();
        int i;

        for (i = 0; i < l; i++) {
            if (news.charAt(i) != L_ESC) b.luaL_addchar(news.charAt(i));
            else {
                i++;
                int c = at(news, i);
                if (!isdigit(c)) {
                    if (c != L_ESC) ms.L.luaL_error("invalid use of '%c' in replacement string", L_ESC);
                    b.luaL_addchar((char) c);
                } else if (c == '0') b.luaL_addlstring(ms.src, s, e - s);
                else {
                    push_onecapture(ms, c - '1', s, e);
                    b.luaL_addvalue();
                }
            }
        }
    }

    private static void add_value(MatchState ms, LuaStrbuf b, int s, int e, int tr) {
        LuaState L = ms.L;
        switch (tr) {
            case LUA_TFUNCTION: {
                int n;
                L.lua_pushvalue(3);
                n = push_captures(ms, s, e);
                L.lua_call(n, 1);
                break;
            }
            case LUA_TTABLE: {
                push_onecapture(ms, 0, s, e);
                L.lua_gettable(3);
                break;
            }
            default: {
                add_s(ms, b, s, e);
                return;
            }
        }
        if (!L.lua_toboolean(-1)) {
            L.lua_pop(1);
            L.lua_pushlstring(ms.src.substring(s, e));
        } else if (!L.lua_isstring(-1)) L.luaL_error("invalid replacement value (a %s)", L.luaL_typename(-1));
        b.luaL_addvalue();
    }

    private static int str_gsub(LuaState L) {
        String src = L.luaL_checklstring(1);
        int srcl = src.length();
        String p = L.luaL_checklstring(2);
        int lp = p.length();
        int tr = L.lua_type(3);
        int max_s = L.luaL_optinteger(4, srcl + 1);
        boolean anchor = at(p, 0) == '^';
        int n = 0;
        MatchState ms = new MatchState();
        L.luaL_argexpected(tr == LUA_TNUMBER || tr == LUA_TSTRING || tr == LUA_TFUNCTION || tr == LUA_TTABLE, 3, "string/function/table");
        LuaStrbuf b = L.luaL_buffinit();
        int pstart = 0;
        if (anchor) {
            pstart++;
            lp--;
        }
        prepstate(ms, L, src, srcl, p, pstart, lp);

        int si = 0;
        while (n < max_s) {
            int e;
            reprepstate(ms);
            e = match(ms, si, pstart);
            if (e != -1) {
                n++;
                add_value(ms, b, si, e, tr);
            }
            if (e != -1 && e > si) si = e;
            else if (si < ms.src_end) b.luaL_addchar(src.charAt(si++));
            else break;
            if (anchor) break;
        }
        b.luaL_addlstring(src, si, ms.src_end - si);
        b.luaL_pushresult();
        L.lua_pushinteger(n);
        return 2;
    }

    private static final String FLAGS = "-+ #0";

    private static void addquoted(LuaState L, LuaStrbuf b, int arg) {
        String s = L.luaL_checklstring(arg);
        int l = s.length();

        b.luaL_addchar('"');
        for (int i = 0; i < l; i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                case '\\':
                case '\n': {
                    b.luaL_addchar('\\');
                    b.luaL_addchar(c);
                    break;
                }
                case '\r': {
                    b.luaL_addlstring("\\r");
                    break;
                }
                case '\0': {
                    b.luaL_addlstring("\\000");
                    break;
                }
                default: {
                    b.luaL_addchar(c);
                    break;
                }
            }
        }
        b.luaL_addchar('"');
    }

    private static int scanformat(LuaState L, String f, int strfrmt) {
        int p = strfrmt;
        while (at(f, p) != 0 && FLAGS.indexOf(f.charAt(p)) >= 0) p++;
        if (p - strfrmt >= FLAGS.length() + 1) L.luaL_error("invalid format (repeated flags)");
        if (isdigit(at(f, p))) p++;
        if (isdigit(at(f, p))) p++;
        if (at(f, p) == '.') {
            p++;
            if (isdigit(at(f, p))) p++;
            if (isdigit(at(f, p))) p++;
        }
        if (isdigit(at(f, p))) L.luaL_error("invalid format (width or precision too long)");
        return p;
    }

    private static long d2u64(double d) {
        if (d < 0) return LVM.num2long(d);
        if (d < 9.223372036854775808E18) return (long) d;
        if (d < 1.8446744073709551616E19) return ((long) (d - 9.223372036854775808E18)) ^ Long.MIN_VALUE;
        return Long.MIN_VALUE;
    }

    private static int str_format(LuaState L) {
        int top = L.lua_gettop();
        int arg = 1;
        String f = L.luaL_checklstring(arg);
        int strfrmt = 0;
        int strfrmt_end = f.length();
        LuaStrbuf b = L.luaL_buffinit();
        while (strfrmt < strfrmt_end) {
            if (f.charAt(strfrmt) != L_ESC) b.luaL_addchar(f.charAt(strfrmt++));
            else if (at(f, ++strfrmt) == L_ESC) b.luaL_addchar(f.charAt(strfrmt++));
            else if (at(f, strfrmt) == '*') {
                strfrmt++;
                if (++arg > top) L.luaL_error("missing argument #%d", arg);

                b.luaL_addvalueany(arg);
            } else {
                if (++arg > top) L.luaL_error("missing argument #%d", arg);
                int specStart = strfrmt;
                strfrmt = scanformat(L, f, strfrmt);
                String spec = f.substring(specStart, strfrmt);
                int formatIndicator = at(f, strfrmt++);
                String out;
                switch (formatIndicator) {
                    case 'c': {
                        out = CFormat.sprintf("%" + spec + "c", LVM.num2int(L.luaL_checknumber(arg)));
                        b.luaL_addlstring(out);
                        continue;
                    }
                    case 'd':
                    case 'i': {
                        long value = LVM.num2long(L.luaL_checknumber(arg));
                        out = CFormat.sprintf("%" + spec + "ll" + (char) formatIndicator, value);
                        break;
                    }
                    case 'o':
                    case 'u':
                    case 'x':
                    case 'X': {
                        long v = d2u64(L.luaL_checknumber(arg));
                        out = CFormat.sprintf("%" + spec + "ll" + (char) formatIndicator, v);
                        break;
                    }
                    case 'e':
                    case 'E':
                    case 'f':
                    case 'g':
                    case 'G': {
                        out = CFormat.sprintf("%" + spec + (char) formatIndicator, L.luaL_checknumber(arg));
                        break;
                    }
                    case 'q': {
                        addquoted(L, b, arg);
                        continue;
                    }
                    case 's': {
                        String s = L.luaL_checklstring(arg);
                        int l = s.length();
                        if (spec.isEmpty() || (spec.indexOf('.') < 0 && l >= 100)) {
                            b.luaL_addlstring(s);
                            continue;
                        } else {
                            int z = s.indexOf('\0');
                            String cs = z >= 0 ? s.substring(0, z) : s;
                            out = CFormat.sprintf("%" + spec + "s", cs);
                            break;
                        }
                    }
                    case '*': {
                        L.luaL_error("'%%*' does not take a form");
                        continue;
                    }
                    default: {
                        L.luaL_error("invalid option '%%%c' to 'format'", formatIndicator);
                        continue;
                    }
                }
                int z = out.indexOf('\0');
                b.luaL_addlstring(z >= 0 ? out.substring(0, z) : out);
            }
        }
        b.luaL_pushresult();
        return 1;
    }

    private static int str_split(LuaState L) {
        String haystack = L.luaL_checklstring(1);
        int haystackLen = haystack.length();
        String needle = L.luaL_optlstring(2, ",");
        int needleLen = needle.length();

        int begin = 0;
        int end = haystackLen;
        int spanStart = begin;
        int numMatches = 0;

        L.lua_createtable(0, 0);

        if (needleLen == 0) begin++;

        for (int iter = begin; iter <= end - needleLen; iter++) {
            if (haystack.startsWith(needle, iter)) {
                L.lua_pushinteger(++numMatches);
                L.lua_pushlstring(haystack.substring(spanStart, iter));
                L.lua_settable(-3);

                spanStart = iter + needleLen;
                if (needleLen > 0) iter += needleLen - 1;
            }
        }

        if (needleLen > 0) {
            L.lua_pushinteger(++numMatches);
            L.lua_pushlstring(haystack.substring(spanStart, end));
            L.lua_settable(-3);
        }

        return 1;
    }

    private static final int MAXINTSIZE = 16;
    private static final int NB = 8;
    private static final int MC = (1 << NB) - 1;
    private static final int SZINT = 8;
    private static final boolean NATIVE_LITTLE = true;
    private static final int MAXALIGN = 8;

    private static final class Header {
        LuaState L;
        String fmt;
        int pos;
        boolean islittle;
        int maxalign;
    }

    private static final int Kint = 0;
    private static final int Kuint = 1;
    private static final int Kfloat = 2;
    private static final int Kchar = 3;
    private static final int Kstring = 4;
    private static final int Kzstr = 5;
    private static final int Kpadding = 6;
    private static final int Kpaddalign = 7;
    private static final int Knop = 8;

    private static boolean digit(int c) {
        return '0' <= c && c <= '9';
    }

    private static int getnum(Header h, int df) {
        if (!digit(at(h.fmt, h.pos))) return df;
        int a = 0;
        do {
            a = a * 10 + (at(h.fmt, h.pos++) - '0');
        } while (digit(at(h.fmt, h.pos)) && a <= (Integer.MAX_VALUE - 9) / 10);
        if (a > MAXSSIZE || digit(at(h.fmt, h.pos))) h.L.luaL_error("size specifier is too large");
        return a;
    }

    private static int getnumlimit(Header h, int df) {
        int sz = getnum(h, df);
        if (sz > MAXINTSIZE || sz <= 0) h.L.luaL_error("integral size (%d) out of limits [1,%d]", sz, MAXINTSIZE);
        return sz;
    }

    private static void initheader(LuaState L, Header h, String fmt) {
        h.L = L;
        h.fmt = fmt;
        h.pos = 0;
        h.islittle = NATIVE_LITTLE;
        h.maxalign = 1;
    }

    private static int getoption(Header h, int[] size) {
        int opt = at(h.fmt, h.pos++);
        size[0] = 0;
        switch (opt) {
            case 'b':
                size[0] = 1;
                return Kint;
            case 'B':
                size[0] = 1;
                return Kuint;
            case 'h':
                size[0] = 2;
                return Kint;
            case 'H':
                size[0] = 2;
                return Kuint;
            case 'l':
                size[0] = 8;
                return Kint;
            case 'L':
                size[0] = 8;
                return Kuint;
            case 'j':
                size[0] = 4;
                return Kint;
            case 'J':
                size[0] = 4;
                return Kuint;
            case 'T':
                size[0] = 4;
                return Kuint;
            case 'f':
                size[0] = 4;
                return Kfloat;
            case 'd':
                size[0] = 8;
                return Kfloat;
            case 'n':
                size[0] = 8;
                return Kfloat;
            case 'i':
                size[0] = getnumlimit(h, 4);
                return Kint;
            case 'I':
                size[0] = getnumlimit(h, 4);
                return Kuint;
            case 's':
                size[0] = getnumlimit(h, 4);
                return Kstring;
            case 'c':
                size[0] = getnum(h, -1);
                if (size[0] == -1) h.L.luaL_error("missing size for format option 'c'");
                return Kchar;
            case 'z':
                return Kzstr;
            case 'x':
                size[0] = 1;
                return Kpadding;
            case 'X':
                return Kpaddalign;
            case ' ':
                break;
            case '<':
                h.islittle = true;
                break;
            case '>':
                h.islittle = false;
                break;
            case '=':
                h.islittle = NATIVE_LITTLE;
                break;
            case '!':
                h.maxalign = getnumlimit(h, MAXALIGN);
                break;
            default:
                h.L.luaL_error("invalid format option '%c'", opt);
        }
        return Knop;
    }

    private static int getdetails(Header h, long totalsize, int[] psize, int[] ntoalign) {
        int opt = getoption(h, psize);
        int align = psize[0];
        if (opt == Kpaddalign) {
            int[] a = new int[1];
            if (at(h.fmt, h.pos) == 0 || getoption(h, a) == Kchar || a[0] == 0) h.L.luaL_argerror(1, "invalid next option for option 'X'");
            align = a[0];
        }
        if (align <= 1 || opt == Kchar) ntoalign[0] = 0;
        else {
            if (align > h.maxalign) align = h.maxalign;
            if ((align & (align - 1)) != 0) h.L.luaL_argerror(1, "format asks for alignment not power of 2");
            ntoalign[0] = (align - (int) (totalsize & (align - 1))) & (align - 1);
        }
        return opt;
    }

    private static void packint(LuaStrbuf b, long n, boolean islittle, int size, boolean neg) {
        char[] buff = new char[MAXINTSIZE];
        int i;
        buff[islittle ? 0 : size - 1] = (char) (n & MC);
        for (i = 1; i < size; i++) {
            n >>>= NB;
            buff[islittle ? i : size - 1 - i] = (char) (n & MC);
        }
        if (neg && size > SZINT) {
            for (i = SZINT; i < size; i++) buff[islittle ? i : size - 1 - i] = (char) MC;
        }
        b.luaL_addlstring(new String(buff, 0, size));
    }

    private static int str_pack(LuaState L) {
        Header h = new Header();
        String fmt = L.luaL_checkstring(1);
        int arg = 1;
        long totalsize = 0;
        initheader(L, h, fmt);
        L.lua_pushnil();
        LuaStrbuf b = L.luaL_buffinit();
        int[] sz = new int[1];
        int[] nta = new int[1];
        while (at(h.fmt, h.pos) != 0) {
            int size, ntoalign;
            int opt = getdetails(h, totalsize, sz, nta);
            size = sz[0];
            ntoalign = nta[0];
            totalsize += ntoalign + size;
            while (ntoalign-- > 0) b.luaL_addchar((char) 0);
            arg++;
            switch (opt) {
                case Kint: {
                    long n = LVM.num2long(L.luaL_checknumber(arg));
                    if (size < SZINT) {
                        long lim = 1L << ((size * NB) - 1);
                        L.luaL_argcheck(-lim <= n && n < lim, arg, "integer overflow");
                    }
                    packint(b, n, h.islittle, size, n < 0);
                    break;
                }
                case Kuint: {
                    long n = LVM.num2long(L.luaL_checknumber(arg));
                    if (size < SZINT) L.luaL_argcheck(Long.compareUnsigned(n, 1L << (size * NB)) < 0, arg, "unsigned overflow");
                    packint(b, n, h.islittle, size, false);
                    break;
                }
                case Kfloat: {
                    double n = L.luaL_checknumber(arg);
                    long bits;
                    if (size == 4) bits = Float.floatToRawIntBits((float) n) & 0xFFFFFFFFL;
                    else bits = Double.doubleToRawLongBits(n);
                    packint(b, bits, h.islittle, size, false);
                    break;
                }
                case Kchar: {
                    String s = L.luaL_checklstring(arg);
                    int len = s.length();
                    L.luaL_argcheck(len <= size, arg, "string longer than given size");
                    b.luaL_addlstring(s);
                    while (len++ < size) b.luaL_addchar((char) 0);
                    break;
                }
                case Kstring: {
                    String s = L.luaL_checklstring(arg);
                    long len = s.length();
                    L.luaL_argcheck(size >= 8 || len < (1L << (size * NB)), arg, "string length does not fit in given size");
                    packint(b, len, h.islittle, size, false);
                    b.luaL_addlstring(s);
                    totalsize += len;
                    break;
                }
                case Kzstr: {
                    String s = L.luaL_checklstring(arg);
                    int len = s.length();
                    L.luaL_argcheck(s.indexOf('\0') < 0, arg, "string contains zeros");
                    b.luaL_addlstring(s);
                    b.luaL_addchar((char) 0);
                    totalsize += len + 1;
                    break;
                }
                case Kpadding:
                    b.luaL_addchar((char) 0);
                    arg--;
                    break;
                case Kpaddalign:
                case Knop:
                    arg--;
                    break;
            }
        }
        b.luaL_pushresult();
        return 1;
    }

    private static int str_packsize(LuaState L) {
        Header h = new Header();
        String fmt = L.luaL_checkstring(1);
        int totalsize = 0;
        initheader(L, h, fmt);
        int[] sz = new int[1];
        int[] nta = new int[1];
        while (at(h.fmt, h.pos) != 0) {
            int size;
            int opt = getdetails(h, totalsize, sz, nta);
            L.luaL_argcheck(opt != Kstring && opt != Kzstr, 1, "variable-length format");
            size = sz[0] + nta[0];
            L.luaL_argcheck(totalsize <= MAXSSIZE - size, 1, "format result too large");
            totalsize += size;
        }
        L.lua_pushinteger(totalsize);
        return 1;
    }

    private static long unpackint(LuaState L, String str, int off, boolean islittle, int size, boolean issigned) {
        long res = 0;
        int i;
        int limit = size <= SZINT ? size : SZINT;
        for (i = limit - 1; i >= 0; i--) {
            res <<= NB;
            res |= str.charAt(off + (islittle ? i : size - 1 - i)) & 0xFF;
        }
        if (size < SZINT) {
            if (issigned) {
                long mask = 1L << (size * NB - 1);
                res = (res ^ mask) - mask;
            }
        } else if (size > SZINT) {
            int mask = !issigned || res >= 0 ? 0 : MC;
            for (i = limit; i < size; i++) {
                if ((str.charAt(off + (islittle ? i : size - 1 - i)) & 0xFF) != mask)
                    L.luaL_error("%d-byte integer does not fit into Lua Integer", size);
            }
        }
        return res;
    }

    private static double u64ToDouble(long v) {
        if (v >= 0) return (double) v;
        double d = (double) ((v >>> 1) | (v & 1));
        return d * 2;
    }

    private static int str_unpack(LuaState L) {
        Header h = new Header();
        String fmt = L.luaL_checkstring(1);
        String data = L.luaL_checklstring(2);
        int ld = data.length();
        int pos = posrelat(L.luaL_optinteger(3, 1), ld) - 1;
        if (pos < 0) pos = 0;
        int n = 0;
        L.luaL_argcheck(Integer.toUnsignedLong(pos) <= ld, 3, "initial position out of string");
        initheader(L, h, fmt);
        int[] sz = new int[1];
        int[] nta = new int[1];
        while (at(h.fmt, h.pos) != 0) {
            int size, ntoalign;
            int opt = getdetails(h, pos, sz, nta);
            size = sz[0];
            ntoalign = nta[0];
            L.luaL_argcheck((long) ntoalign + size <= (long) ld - pos, 2, "data string too short");
            pos += ntoalign;
            L.luaL_checkstack(2, "too many results");
            n++;
            switch (opt) {
                case Kint: {
                    long res = unpackint(L, data, pos, h.islittle, size, true);
                    L.lua_pushnumber((double) res);
                    break;
                }
                case Kuint: {
                    long res = unpackint(L, data, pos, h.islittle, size, false);
                    L.lua_pushnumber(u64ToDouble(res));
                    break;
                }
                case Kfloat: {
                    long bits = 0;
                    for (int i = size - 1; i >= 0; i--) {
                        bits <<= NB;
                        bits |= data.charAt(pos + (h.islittle ? i : size - 1 - i)) & 0xFF;
                    }
                    double num;
                    if (size == 4) num = (double) Float.intBitsToFloat((int) bits);
                    else num = Double.longBitsToDouble(bits);
                    L.lua_pushnumber(num);
                    break;
                }
                case Kchar: {
                    L.lua_pushlstring(data.substring(pos, pos + size));
                    break;
                }
                case Kstring: {
                    long len = unpackint(L, data, pos, h.islittle, size, false);
                    L.luaL_argcheck(Long.compareUnsigned(len, (long) ld - pos - size) <= 0, 2, "data string too short");
                    L.lua_pushlstring(data.substring(pos + size, pos + size + (int) len));
                    pos += (int) len;
                    break;
                }
                case Kzstr: {
                    int z = data.indexOf('\0', pos);
                    int len = (z >= 0 ? z : ld) - pos;
                    L.luaL_argcheck((long) pos + len < ld, 2, "unfinished string for format 'z'");
                    L.lua_pushlstring(data.substring(pos, pos + len));
                    pos += len + 1;
                    break;
                }
                case Kpaddalign:
                case Kpadding:
                case Knop:
                    n--;
                    break;
            }
            pos += size;
        }
        L.lua_pushinteger(pos + 1);
        return n + 1;
    }

    private static final LuaReg[] strlib = {
        new LuaReg("byte", StrLib::str_byte),
        new LuaReg("char", StrLib::str_char),
        new LuaReg("find", StrLib::str_find),
        new LuaReg("format", StrLib::str_format),
        new LuaReg("gmatch", StrLib::gmatch),
        new LuaReg("gsub", StrLib::str_gsub),
        new LuaReg("len", StrLib::str_len),
        new LuaReg("lower", StrLib::str_lower),
        new LuaReg("match", StrLib::str_match),
        new LuaReg("rep", StrLib::str_rep),
        new LuaReg("reverse", StrLib::str_reverse),
        new LuaReg("sub", StrLib::str_sub),
        new LuaReg("upper", StrLib::str_upper),
        new LuaReg("split", StrLib::str_split),
        new LuaReg("pack", StrLib::str_pack),
        new LuaReg("packsize", StrLib::str_packsize),
        new LuaReg("unpack", StrLib::str_unpack),
    };

    private static void createmetatable(LuaState L) {
        L.lua_createtable(0, 1);
        L.lua_pushliteral("");
        L.lua_pushvalue(-2);
        L.lua_setmetatable(-2);
        L.lua_pop(1);
        L.lua_pushvalue(-2);
        L.lua_setfield(-2, "__index");
        L.lua_pop(1);
    }

    public static int luaopen_string(LuaState L) {
        L.luaL_register("string", strlib);
        createmetatable(L);

        return 1;
    }
}
