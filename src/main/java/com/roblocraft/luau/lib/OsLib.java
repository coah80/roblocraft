package com.roblocraft.luau.lib;

import static com.roblocraft.luau.vm.Lua.*;

import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaStrbuf;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.TimeZone;

public final class OsLib {
    private OsLib() {}

    private static final String LUA_STRFTIMEOPTIONS = "aAbBcdHIjmMpSUwWxXyYzZ%";

    private static final String[] WDAY_ABBR = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    private static final String[] WDAY_FULL = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
    private static final String[] MON_ABBR = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
    private static final String[] MON_FULL = {
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"
    };

    private static final class Tm {
        int tm_sec;
        int tm_min;
        int tm_hour;
        int tm_mday;
        int tm_mon;
        int tm_year;
        int tm_wday;
        int tm_yday;
        int tm_isdst;
        int gmtoff;
        String zone = "GMT";
    }

    private static Tm tmFrom(ZonedDateTime z, boolean utc) {
        Tm tm = new Tm();
        tm.tm_sec = z.getSecond();
        tm.tm_min = z.getMinute();
        tm.tm_hour = z.getHour();
        tm.tm_mday = z.getDayOfMonth();
        tm.tm_mon = z.getMonthValue() - 1;
        tm.tm_year = z.getYear() - 1900;
        tm.tm_wday = z.getDayOfWeek().getValue() % 7;
        tm.tm_yday = z.getDayOfYear() - 1;
        if (utc) {
            tm.tm_isdst = 0;
            tm.gmtoff = 0;
            tm.zone = "GMT";
        } else {
            boolean dst = z.getZone().getRules().isDaylightSavings(z.toInstant());
            tm.tm_isdst = dst ? 1 : 0;
            tm.gmtoff = z.getOffset().getTotalSeconds();
            tm.zone = TimeZone.getTimeZone(z.getZone()).getDisplayName(dst, TimeZone.SHORT, Locale.ENGLISH);
        }
        return tm;
    }

    private static Tm gmtime_r(long t) {
        try {
            return tmFrom(Instant.ofEpochSecond(t).atZone(ZoneOffset.UTC), true);
        } catch (DateTimeException | ArithmeticException e) {
            return null;
        }
    }

    private static Tm localtime_r(long t) {
        try {
            return tmFrom(Instant.ofEpochSecond(t).atZone(ZoneId.systemDefault()), false);
        } catch (DateTimeException | ArithmeticException e) {
            return null;
        }
    }

    private static long os_timegm(int tm_sec, int tm_min, int tm_hour, int tm_mday, int tm_mon, int tm_year) {
        int day = tm_mday;
        int month = tm_mon + 1;
        int year = tm_year + 1900;

        int a = tm_mon % 12 < 2 ? 1 : 0;

        a -= tm_mon / 12;

        int y = year + 4800 - a;
        int m = month + (12 * a) - 3;

        int julianday = day + ((153 * m + 2) / 5) + (365 * y) + (y / 4) - (y / 100) + (y / 400) - 32045;

        final int utcstartasjulianday = 2440588;
        final long utcstartasjuliansecond = utcstartasjulianday * 86400L;

        if (julianday < utcstartasjulianday) return -1L;

        long daysecond = tm_hour * 3600L + tm_min * 60L + tm_sec;
        long julianseconds = (long) julianday * 86400L + daysecond;

        if (julianseconds < utcstartasjuliansecond) return -1L;

        return julianseconds - utcstartasjuliansecond;
    }

    private static long time() {
        return Math.floorDiv(System.currentTimeMillis(), 1000L);
    }

    private static int os_clock(LuaState L) {
        L.lua_pushnumber(LuaState.lua_clock());
        return 1;
    }

    private static void setfield(LuaState L, String key, int value) {
        L.lua_pushinteger(value);
        L.lua_setfield(-2, key);
    }

    private static void setboolfield(LuaState L, String key, int value) {
        if (value < 0) return;
        L.lua_pushboolean(value != 0);
        L.lua_setfield(-2, key);
    }

    private static int getboolfield(LuaState L, String key) {
        int res;
        L.lua_rawgetfield(-1, key);
        res = L.lua_isnil(-1) ? -1 : (L.lua_toboolean(-1) ? 1 : 0);
        L.lua_pop(1);
        return res;
    }

    private static int getfield(LuaState L, String key, int d) {
        int res;
        L.lua_rawgetfield(-1, key);
        if (L.lua_isnumber(-1)) {
            res = L.lua_tointeger(-1);
        } else {
            if (d < 0) L.luaL_error("field '%s' missing in date table", key);
            res = d;
        }
        L.lua_pop(1);
        return res;
    }

    private static String pad(int v, int width, char fill) {
        String s = Integer.toString(v);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < width; i++) sb.append(fill);
        return sb.append(s).toString();
    }

    private static String strftime(char c, Tm tm) {
        switch (c) {
            case 'a':
                return WDAY_ABBR[tm.tm_wday];
            case 'A':
                return WDAY_FULL[tm.tm_wday];
            case 'b':
                return MON_ABBR[tm.tm_mon];
            case 'B':
                return MON_FULL[tm.tm_mon];
            case 'c':
                return WDAY_ABBR[tm.tm_wday] + " " + MON_ABBR[tm.tm_mon] + " " + pad(tm.tm_mday, 2, ' ') + " " + pad(tm.tm_hour, 2, '0') + ":"
                    + pad(tm.tm_min, 2, '0') + ":" + pad(tm.tm_sec, 2, '0') + " " + Integer.toString(tm.tm_year + 1900);
            case 'd':
                return pad(tm.tm_mday, 2, '0');
            case 'H':
                return pad(tm.tm_hour, 2, '0');
            case 'I':
                return pad(tm.tm_hour % 12 == 0 ? 12 : tm.tm_hour % 12, 2, '0');
            case 'j':
                return pad(tm.tm_yday + 1, 3, '0');
            case 'm':
                return pad(tm.tm_mon + 1, 2, '0');
            case 'M':
                return pad(tm.tm_min, 2, '0');
            case 'p':
                return tm.tm_hour < 12 ? "AM" : "PM";
            case 'S':
                return pad(tm.tm_sec, 2, '0');
            case 'U':
                return pad((tm.tm_yday + 7 - tm.tm_wday) / 7, 2, '0');
            case 'w':
                return Integer.toString(tm.tm_wday);
            case 'W':
                return pad((tm.tm_yday + 7 - ((tm.tm_wday + 6) % 7)) / 7, 2, '0');
            case 'x':
                return pad(tm.tm_mon + 1, 2, '0') + "/" + pad(tm.tm_mday, 2, '0') + "/" + pad(Math.floorMod(tm.tm_year + 1900, 100), 2, '0');
            case 'X':
                return pad(tm.tm_hour, 2, '0') + ":" + pad(tm.tm_min, 2, '0') + ":" + pad(tm.tm_sec, 2, '0');
            case 'y':
                return pad(Math.floorMod(tm.tm_year + 1900, 100), 2, '0');
            case 'Y':
                return Integer.toString(tm.tm_year + 1900);
            case 'z': {
                int off = tm.gmtoff;
                char sign = off < 0 ? '-' : '+';
                off = Math.abs(off) / 60;
                return sign + pad(off / 60, 2, '0') + pad(off % 60, 2, '0');
            }
            case 'Z':
                return tm.zone;
            case '%':
                return "%";
            default:
                return "";
        }
    }

    private static int os_date(LuaState L) {
        String s = L.luaL_optstring(1, "%c");
        int nul = s.indexOf('\0');
        if (nul >= 0) s = s.substring(0, nul);
        long t = L.lua_isnoneornil(2) ? time() : (long) L.luaL_checknumber(2);

        Tm stm;
        int p = 0;
        if (s.length() > 0 && s.charAt(0) == '!') {
            stm = t < -43200L || t > 32536850399L ? null : gmtime_r(t);
            if (stm != null && t < 0) stm.tm_wday = 4;
            p++;
        } else {
            stm = t < 0 || t > 32536850399L ? null : localtime_r(t);
        }

        if (stm == null) {
            L.lua_pushnil();
        } else if (s.substring(p).equals("*t")) {
            L.lua_createtable(0, 9);
            setfield(L, "sec", stm.tm_sec);
            setfield(L, "min", stm.tm_min);
            setfield(L, "hour", stm.tm_hour);
            setfield(L, "day", stm.tm_mday);
            setfield(L, "month", stm.tm_mon + 1);
            setfield(L, "year", stm.tm_year + 1900);
            setfield(L, "wday", stm.tm_wday + 1);
            setfield(L, "yday", stm.tm_yday + 1);
            setboolfield(L, "isdst", stm.tm_isdst);
        } else {
            LuaStrbuf b = L.luaL_buffinit();
            int n = s.length();
            for (; p < n; p++) {
                char ch = s.charAt(p);
                if (ch != '%' || p + 1 >= n) {
                    b.luaL_addchar(ch);
                } else if (LUA_STRFTIMEOPTIONS.indexOf(s.charAt(p + 1)) < 0) {
                    L.luaL_argerror(1, "invalid conversion specifier");
                } else {
                    b.luaL_addlstring(strftime(s.charAt(++p), stm));
                }
            }
            b.luaL_pushresult();
        }
        return 1;
    }

    private static int os_time(LuaState L) {
        long t;
        if (L.lua_isnoneornil(1)) {
            t = time();
        } else {
            L.luaL_checktype(1, LUA_TTABLE);
            L.lua_settop(1);
            int tm_sec = getfield(L, "sec", 0);
            int tm_min = getfield(L, "min", 0);
            int tm_hour = getfield(L, "hour", 12);
            int tm_mday = getfield(L, "day", -1);
            int tm_mon = getfield(L, "month", -1) - 1;
            int tm_year = getfield(L, "year", -1) - 1900;
            getboolfield(L, "isdst");

            t = os_timegm(tm_sec, tm_min, tm_hour, tm_mday, tm_mon, tm_year);
        }
        if (t == -1L) L.lua_pushnil();
        else L.lua_pushnumber((double) t);
        return 1;
    }

    private static int os_difftime(LuaState L) {
        long b = com.roblocraft.luau.vm.LVM.num2long(L.luaL_optnumber(2, 0));
        long a = com.roblocraft.luau.vm.LVM.num2long(L.luaL_checknumber(1));
        L.lua_pushnumber((double) (a - b));
        return 1;
    }

    private static final LuaReg[] syslib = {
        new LuaReg("clock", OsLib::os_clock),
        new LuaReg("date", OsLib::os_date),
        new LuaReg("difftime", OsLib::os_difftime),
        new LuaReg("time", OsLib::os_time),
    };

    public static int luaopen_os(LuaState L) {
        L.luaL_register("os", syslib);
        return 1;
    }
}
