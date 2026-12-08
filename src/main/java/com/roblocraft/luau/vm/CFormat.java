package com.roblocraft.luau.vm;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

public final class CFormat {
    private CFormat() {}

    public static String sprintf(String fmt, Object... args) {
        StringBuilder out = new StringBuilder(fmt.length() + 16);
        int ai = 0;
        int n = fmt.length();
        for (int i = 0; i < n; i++) {
            char c = fmt.charAt(i);
            if (c != '%') {
                out.append(c);
                continue;
            }
            i++;
            if (i >= n) break;
            if (fmt.charAt(i) == '%') {
                out.append('%');
                continue;
            }
            boolean left = false, plus = false, space = false, alt = false, zero = false;
            for (; i < n; i++) {
                char f = fmt.charAt(i);
                if (f == '-') left = true;
                else if (f == '+') plus = true;
                else if (f == ' ') space = true;
                else if (f == '#') alt = true;
                else if (f == '0') zero = true;
                else break;
            }
            int width = 0;
            if (i < n && fmt.charAt(i) == '*') {
                width = ((Number) args[ai++]).intValue();
                if (width < 0) {
                    left = true;
                    width = -width;
                }
                i++;
            } else {
                while (i < n && Character.isDigit(fmt.charAt(i))) width = width * 10 + (fmt.charAt(i++) - '0');
            }
            int prec = -1;
            if (i < n && fmt.charAt(i) == '.') {
                i++;
                prec = 0;
                if (i < n && fmt.charAt(i) == '*') {
                    prec = ((Number) args[ai++]).intValue();
                    i++;
                } else {
                    while (i < n && Character.isDigit(fmt.charAt(i))) prec = prec * 10 + (fmt.charAt(i++) - '0');
                }
            }
            boolean longArg = false;
            while (i < n && "hlLzjtq".indexOf(fmt.charAt(i)) >= 0) {
                if (fmt.charAt(i) == 'l' || fmt.charAt(i) == 'z' || fmt.charAt(i) == 'j' || fmt.charAt(i) == 't' || fmt.charAt(i) == 'q') longArg = true;
                i++;
            }
            if (i >= n) break;
            char conv = fmt.charAt(i);
            String body;
            String prefix = "";
            switch (conv) {
                case 'd', 'i' -> {
                    long v = ((Number) args[ai++]).longValue();
                    boolean neg = v < 0;
                    String digits = neg ? (v == Long.MIN_VALUE ? "9223372036854775808" : Long.toString(-v)) : Long.toString(v);
                    if (prec >= 0) {
                        while (digits.length() < prec) digits = "0" + digits;
                        if (prec == 0 && v == 0) digits = "";
                        zero = false;
                    }
                    prefix = neg ? "-" : plus ? "+" : space ? " " : "";
                    body = digits;
                }
                case 'u', 'x', 'X', 'o' -> {
                    Object a = args[ai++];
                    long v = ((Number) a).longValue();
                    boolean wide = longArg || a instanceof Long;
                    if (!wide) v &= 0xffffffffL;
                    String digits = conv == 'u' ? Long.toUnsignedString(v) : conv == 'o' ? Long.toOctalString(v) : Long.toHexString(v);
                    if (conv == 'X') digits = digits.toUpperCase();
                    if (prec >= 0) {
                        while (digits.length() < prec) digits = "0" + digits;
                        if (prec == 0 && v == 0) digits = "";
                        zero = false;
                    }
                    if (alt && v != 0) {
                        if (conv == 'x') prefix = "0x";
                        else if (conv == 'X') prefix = "0X";
                        else if (conv == 'o' && !digits.startsWith("0")) digits = "0" + digits;
                    }
                    body = digits;
                }
                case 'c' -> {
                    Object a = args[ai++];
                    int v = a instanceof Character ch ? ch : ((Number) a).intValue();
                    body = String.valueOf((char) (v & 0xff));
                    zero = false;
                }
                case 's' -> {
                    Object a = args[ai++];
                    String s = a == null ? "(null)" : a.toString();
                    if (prec >= 0 && prec < s.length()) s = s.substring(0, prec);
                    body = s;
                    zero = false;
                }
                case 'p' -> {
                    Object a = args[ai++];
                    long v = a instanceof Number num ? num.longValue() : System.identityHashCode(a);
                    body = "0x" + Long.toHexString(v);
                    zero = false;
                }
                case 'e', 'E', 'f', 'F', 'g', 'G', 'a', 'A' -> {
                    double v = ((Number) args[ai++]).doubleValue();
                    boolean upper = Character.isUpperCase(conv);
                    boolean neg = (Double.doubleToRawLongBits(v) >>> 63) != 0;
                    if (Double.isNaN(v) || Double.isInfinite(v)) {
                        if (Double.isNaN(v)) {
                            long bits = Double.doubleToRawLongBits(v);
                            long mant = bits & 0x000FFFFFFFFFFFFFL;
                            body = "nan";
                            if ((mant & 0x0008000000000000L) == 0) body = "nan(snan)";
                            else if (neg && mant == 0x0008000000000000L) body = "nan(ind)";
                        } else {
                            body = "inf";
                        }
                        if (upper) body = body.toUpperCase();
                        zero = false;
                        prefix = neg ? "-" : plus ? "+" : space ? " " : "";
                    } else {
                        double av = Math.abs(v);
                        String digits = formatFloat(av, Character.toLowerCase(conv), prec, alt);
                        if (upper) digits = digits.toUpperCase();
                        body = digits;
                        prefix = neg ? "-" : plus ? "+" : space ? " " : "";
                    }
                }
                default -> {
                    body = "%" + conv;
                    zero = false;
                }
            }
            int len = prefix.length() + body.length();
            if (len >= width) {
                out.append(prefix).append(body);
            } else if (left) {
                out.append(prefix).append(body);
                for (int k = len; k < width; k++) out.append(' ');
            } else if (zero) {
                out.append(prefix);
                for (int k = len; k < width; k++) out.append('0');
                out.append(body);
            } else {
                for (int k = len; k < width; k++) out.append(' ');
                out.append(prefix).append(body);
            }
        }
        return out.toString();
    }

    private static String formatFloat(double av, char conv, int prec, boolean alt) {
        switch (conv) {
            case 'f': {
                if (prec < 0) prec = 6;
                String s = new BigDecimal(av).setScale(prec, RoundingMode.HALF_EVEN).toPlainString();
                if (prec == 0 && alt) s += ".";
                return s;
            }
            case 'e':
                return formatExp(av, prec < 0 ? 6 : prec, alt);
            case 'g': {
                int p = prec < 0 ? 6 : prec == 0 ? 1 : prec;
                if (av == 0) {
                    String s = "0";
                    if (alt) s = "0." + "0".repeat(p - 1);
                    return s;
                }
                BigDecimal bd = new BigDecimal(av).round(new MathContext(p, RoundingMode.HALF_EVEN));
                int x = bd.precision() - bd.scale() - 1;
                String s;
                if (x < -4 || x >= p) {
                    s = formatExp(av, p - 1, alt);
                    if (!alt) {
                        int e = s.indexOf('e');
                        String mant = s.substring(0, e);
                        if (mant.indexOf('.') >= 0) {
                            mant = mant.replaceAll("0+$", "");
                            if (mant.endsWith(".")) mant = mant.substring(0, mant.length() - 1);
                        }
                        s = mant + s.substring(e);
                    }
                } else {
                    s = new BigDecimal(av).setScale(p - 1 - x, RoundingMode.HALF_EVEN).toPlainString();
                    if (!alt && s.indexOf('.') >= 0) {
                        s = s.replaceAll("0+$", "");
                        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
                    }
                }
                return s;
            }
            default: {
                String h = Double.toHexString(av);
                int pi = h.indexOf('p');
                String mant = h.substring(0, pi);
                String exp = h.substring(pi + 1);
                if (mant.endsWith(".0")) mant = mant.substring(0, mant.length() - 2);
                if (prec >= 0) {
                    int dot = mant.indexOf('.');
                    String frac = dot >= 0 ? mant.substring(dot + 1) : "";
                    String ip = dot >= 0 ? mant.substring(0, dot) : mant;
                    if (frac.length() < prec) frac = frac + "0".repeat(prec - frac.length());
                    else frac = frac.substring(0, prec);
                    mant = prec == 0 ? ip : ip + "." + frac;
                }
                int ev = Integer.parseInt(exp);
                return mant + "p" + (ev < 0 ? "-" : "+") + Math.abs(ev);
            }
        }
    }

    private static String formatExp(double av, int prec, boolean alt) {
        if (av == 0) {
            StringBuilder sb = new StringBuilder("0");
            if (prec > 0) {
                sb.append('.');
                for (int i = 0; i < prec; i++) sb.append('0');
            } else if (alt) sb.append('.');
            sb.append("e+00");
            return sb.toString();
        }
        BigDecimal bd = new BigDecimal(av).round(new MathContext(prec + 1, RoundingMode.HALF_EVEN));
        int exp = bd.precision() - bd.scale() - 1;
        String digits = bd.unscaledValue().toString();
        while (digits.length() < prec + 1) digits = digits + "0";
        if (digits.length() > prec + 1) digits = digits.substring(0, prec + 1);
        StringBuilder sb = new StringBuilder();
        sb.append(digits.charAt(0));
        if (prec > 0) {
            sb.append('.').append(digits, 1, digits.length());
        } else if (alt) sb.append('.');
        sb.append('e').append(exp < 0 ? '-' : '+');
        int ae = Math.abs(exp);
        if (ae < 10) sb.append('0');
        sb.append(ae);
        return sb.toString();
    }
}
