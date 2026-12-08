package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.util.Locale;

public record RbxDateTime(long milliseconds) {
    static final Meta.Type<RbxDateTime> TYPE = new Meta.Type<>("DateTime", 46, RbxDateTime.class);
    private static final String FIELDS = "Error interpreting year, month, day, hour, minute, second as a precise point in time. Fields out of range.";
    private static final long MIN_SECONDS = -17987443200L, MAX_SECONDS = 253402300799L;
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);
    public Object toLua() { return TYPE.wrap(this); }
    static {
        TYPE.props("UnixTimestamp", "UnixTimestampMillis").tostring(v -> Long.toString(v.milliseconds));
        TYPE.getter((L, value, key) -> {
            if (key.equals("UnixTimestamp")) L.lua_pushnumber(Math.floorDiv(value.milliseconds, 1000));
            else if (key.equals("UnixTimestampMillis")) L.lua_pushnumber(value.milliseconds);
            else return false;
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.method((L, value) -> { L.lua_pushstring(ISO.format(Instant.ofEpochMilli(value.milliseconds))); return 1; }, "ToIsoDate");
        TYPE.method((L, value) -> parts(L, value, ZoneOffset.UTC), "ToUniversalTime");
        TYPE.method((L, value) -> parts(L, value, ZoneId.systemDefault()), "ToLocalTime");
        TYPE.method((L, value) -> format(L, value, ZoneOffset.UTC), "FormatUniversalTime");
        TYPE.method((L, value) -> format(L, value, ZoneId.systemDefault()), "FormatLocalTime");
    }
    static int parts(LuaState L, RbxDateTime value, ZoneId zone) {
        var date = Instant.ofEpochMilli(value.milliseconds).atZone(zone);
        L.lua_createtable(0, 7);
        String[] keys = {"Year", "Month", "Day", "Hour", "Minute", "Second", "Millisecond"};
        int[] fields = {date.getYear(), date.getMonthValue(), date.getDayOfMonth(), date.getHour(), date.getMinute(), date.getSecond(), date.getNano() / 1000000};
        for (int i = 0; i < keys.length; i++) { L.lua_pushnumber(fields[i]); L.lua_setfield(-2, keys[i]); }
        return 1;
    }
    private static String stringArg(LuaState L, int idx) {
        if (L.lua_isnone(idx)) L.luaL_error("missing argument #%d (string expected)", idx + 1);
        String text = L.lua_tolstring(idx);
        if (text == null) L.luaL_error("invalid argument #%d (string expected, got %s)", idx + 1, L.luaL_typename(idx));
        return text;
    }
    static int format(LuaState L, RbxDateTime value, ZoneId zone) {
        String pattern = stringArg(L, 1), locale = stringArg(L, 2);
        Locale language = Locale.forLanguageTag(locale.replace('_', '-'));
        L.lua_pushstring(render(pattern, Instant.ofEpochMilli(value.milliseconds).atZone(zone), language));
        return 1;
    }
    private static String pad(int number, int width) {
        return String.format(Locale.ROOT, "%0" + width + "d", number);
    }
    private static String meridiem(ZonedDateTime date, Locale language) {
        if (language.getLanguage().equals("en") || language.getLanguage().isEmpty()) return date.getHour() < 12 ? "AM" : "PM";
        return DateTimeFormatter.ofPattern("a", language).format(date);
    }
    private static String composite(String token, ZonedDateTime date, Locale language) {
        if (language.getLanguage().equals("en") || language.getLanguage().isEmpty()) {
            return render(switch (token) {
                case "L" -> "MM/DD/YYYY";
                case "LL" -> "MMMM D, YYYY";
                case "LLL" -> "MMMM D, YYYY h:mm A";
                case "LLLL" -> "dddd, MMMM D, YYYY h:mm A";
                case "l" -> "M/D/YYYY";
                case "ll" -> "MMM D, YYYY";
                case "lll" -> "MMM D, YYYY h:mm A";
                case "llll" -> "ddd, MMM D, YYYY h:mm A";
                case "LT" -> "h:mm A";
                default -> "h:mm:ss A";
            }, date, language);
        }
        DateTimeFormatter time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(language);
        return switch (token) {
            case "L", "l" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(language).format(date);
            case "LL" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(language).format(date);
            case "ll" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(language).format(date);
            case "LLL" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(language).format(date) + " " + time.format(date);
            case "lll" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(language).format(date) + " " + time.format(date);
            case "LLLL", "llll" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(language).format(date) + " " + time.format(date);
            case "LT" -> time.format(date);
            default -> DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(language).format(date);
        };
    }
    static String render(String pattern, ZonedDateTime date, Locale language) {
        StringBuilder out = new StringBuilder();
        int i = 0, length = pattern.length();
        while (i < length) {
            char c = pattern.charAt(i);
            if (c == '[') {
                int end = pattern.indexOf(']', i);
                if (end > 0) {
                    out.append(pattern, i + 1, end);
                    i = end + 1;
                    continue;
                }
            }
            if (pattern.startsWith("LTS", i)) { out.append(composite("LTS", date, language)); i += 3; continue; }
            if (pattern.startsWith("LT", i)) { out.append(composite("LT", date, language)); i += 2; continue; }
            int run = 1;
            while (i + run < length && pattern.charAt(i + run) == c) run++;
            int used = run;
            switch (c) {
                case 'Y' -> {
                    if (run >= 4) { used = 4; out.append(pad(date.getYear(), 4)); }
                    else if (run >= 2) { used = 2; out.append(pad(Math.floorMod(date.getYear(), 100), 2)); }
                    else out.append('Y');
                }
                case 'M' -> {
                    used = Math.min(run, 4);
                    switch (used) {
                        case 1 -> out.append(date.getMonthValue());
                        case 2 -> out.append(pad(date.getMonthValue(), 2));
                        case 3 -> out.append(date.getMonth().getDisplayName(TextStyle.SHORT, language));
                        default -> out.append(date.getMonth().getDisplayName(TextStyle.FULL, language));
                    }
                }
                case 'D' -> {
                    used = Math.min(run, 4);
                    switch (used) {
                        case 1 -> out.append(date.getDayOfMonth());
                        case 2 -> out.append(pad(date.getDayOfMonth(), 2));
                        case 3 -> out.append(date.getDayOfYear());
                        default -> out.append(pad(date.getDayOfYear(), 3));
                    }
                }
                case 'd' -> {
                    used = Math.min(run, 4);
                    String full = date.getDayOfWeek().getDisplayName(TextStyle.FULL, language);
                    switch (used) {
                        case 1 -> out.append(date.getDayOfWeek().getValue() % 7);
                        case 2 -> out.append(full, 0, Math.min(2, full.length()));
                        case 3 -> out.append(date.getDayOfWeek().getDisplayName(TextStyle.SHORT, language));
                        default -> out.append(full);
                    }
                }
                case 'H' -> { used = Math.min(run, 2); out.append(used == 1 ? String.valueOf(date.getHour()) : pad(date.getHour(), 2)); }
                case 'h' -> {
                    used = Math.min(run, 2);
                    int hour = date.getHour() % 12 == 0 ? 12 : date.getHour() % 12;
                    out.append(used == 1 ? String.valueOf(hour) : pad(hour, 2));
                }
                case 'm' -> { used = Math.min(run, 2); out.append(used == 1 ? String.valueOf(date.getMinute()) : pad(date.getMinute(), 2)); }
                case 's' -> { used = Math.min(run, 2); out.append(used == 1 ? String.valueOf(date.getSecond()) : pad(date.getSecond(), 2)); }
                case 'S' -> {
                    String digits = pad(date.getNano() / 1000000, 3);
                    for (int k = 0; k < run; k++) out.append(k < 3 ? digits.charAt(k) : '0');
                }
                case 'A' -> { used = 1; out.append(meridiem(date, language)); }
                case 'a' -> { used = 1; out.append(meridiem(date, language).toLowerCase(language)); }
                case 'L', 'l' -> { used = Math.min(run, 4); out.append(composite(String.valueOf(c).repeat(used), date, language)); }
                default -> { used = 1; out.append(c); }
            }
            i += used;
        }
        return out.toString();
    }
    static void open(LuaState L) {
        TYPE.install(L); L.lua_createtable(0, 6);
        Meta.reg(L, "now", l -> { l.pushvalueRaw(new RbxDateTime(System.currentTimeMillis()).toLua()); return 1; });
        Meta.reg(L, "fromUnixTimestamp", l -> {
            long seconds = (long) l.luaL_checknumber(1);
            if (seconds < MIN_SECONDS || seconds > MAX_SECONDS) l.luaL_errorPlain("Error interpreting timestamp as a precise point in time. Fields out of range. UnixTimestamp should be between -17987443200 and 253402300799.");
            l.pushvalueRaw(new RbxDateTime(seconds * 1000).toLua());
            return 1;
        });
        Meta.reg(L, "fromUnixTimestampMillis", l -> {
            long millis = (long) l.luaL_checknumber(1);
            if (millis < MIN_SECONDS * 1000 || millis > MAX_SECONDS * 1000 + 999) l.luaL_errorPlain("Error interpreting timestampMillis as a precise point in time. Fields out of range. UnixTimestampMillis should be between -17987443200000 and 253402300799999.");
            l.pushvalueRaw(new RbxDateTime(millis).toLua());
            return 1;
        });
        Meta.reg(L, "fromIsoDate", l -> {
            Long millis = iso(l.luaL_checkstring(1));
            if (millis == null) l.lua_pushnil();
            else l.pushvalueRaw(new RbxDateTime(millis).toLua());
            return 1;
        });
        Meta.reg(L, "fromUniversalTime", l -> construct(l, ZoneOffset.UTC));
        Meta.reg(L, "fromLocalTime", l -> construct(l, ZoneId.systemDefault()));
        Meta.global(L, "DateTime");
    }
    private static Long iso(String text) {
        try { return OffsetDateTime.parse(text).toInstant().toEpochMilli(); } catch (DateTimeException ignored) {}
        try { return LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli(); } catch (DateTimeException ignored) {}
        try { return LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(); } catch (DateTimeException ignored) {}
        return null;
    }
    static int construct(LuaState L, ZoneId zone) {
        int year = L.luaL_optinteger(1, 1970), month = L.luaL_optinteger(2, 1), day = L.luaL_optinteger(3, 1);
        long hour = L.luaL_optinteger(4, 0), minute = L.luaL_optinteger(5, 0), second = L.luaL_optinteger(6, 0), milli = L.luaL_optinteger(7, 0);
        if (year > 9999) L.luaL_errorPlain("Over the max DateTime supported: 9999-12-31T23:59:59Z");
        long base = 0;
        try {
            if (year < 1400) throw new DateTimeException("year");
            base = LocalDate.of(year, month, day).atStartOfDay(zone).toInstant().toEpochMilli();
        } catch (DateTimeException ex) { L.luaL_errorPlain(FIELDS); }
        long millis = base + hour * 3600000L + minute * 60000L + second * 1000L + milli;
        if (millis > MAX_SECONDS * 1000 + 999) L.luaL_errorPlain("Over the max DateTime supported: 9999-12-31T23:59:59Z");
        L.pushvalueRaw(new RbxDateTime(millis).toLua());
        return 1;
    }
}
