package com.roblocraft.luau.vm;

public final class NumPrint {
    private NumPrint() {}

    private static final int kPow10TableMin = -292;
    private static final int kPow10TableMax = 324;

    private static final long[] kPow5Table = {
        0x8000000000000000L, 0xa000000000000000L, 0xc800000000000000L, 0xfa00000000000000L, 0x9c40000000000000L, 0xc350000000000000L,
        0xf424000000000000L, 0x9896800000000000L, 0xbebc200000000000L, 0xee6b280000000000L, 0x9502f90000000000L, 0xba43b74000000000L,
        0xe8d4a51000000000L, 0x9184e72a00000000L, 0xb5e620f480000000L, 0xe35fa931a0000000L,
    };

    private static final long[][] kPow10Table = {
        {0xff77b1fcbebcdc4fL, 0x25e8e89c13bb0f7bL, 0x333443443333443bL}, {0x8dd01fad907ffc3bL, 0xae3da7d97f6792e4L, 0xbbb3ab3cb3ba3cbcL},
        {0x9d71ac8fada6c9b5L, 0x6f773fc3603db4aaL, 0x4ba4bc4bb4bb4bccL}, {0xaecc49914078536dL, 0x58fae9f773886e19L, 0x3ba3bc33b43b43bbL},
        {0xc21094364dfb5636L, 0x985915fc12f542e5L, 0x33b43b43a33b33cbL}, {0xd77485cb25823ac7L, 0x7d633293366b828cL, 0x34b44c444343443cL},
        {0xef340a98172aace4L, 0x86fb897116c87c35L, 0x333343333343334bL}, {0x84c8d4dfd2c63f3bL, 0x29ecd9f40041e074L, 0xccaccbbcbcbb4bbcL},
        {0x936b9fcebb25c995L, 0xcab10dd900beec35L, 0x3ab3ab3ab3bb3bbbL}, {0xa3ab66580d5fdaf5L, 0xc13e60d0d2e0ebbbL, 0x4cc3dc4db4db4dbbL},
        {0xb5b5ada8aaff80b8L, 0x0d819992132456bbL, 0x33b33a34c33b34abL}, {0xc9bcff6034c13052L, 0xfc89b393dd02f0b6L, 0x33c33b44b43c34bcL},
        {0xdff9772470297ebdL, 0x59787e2b93bc56f8L, 0x43b444444443434cL}, {0xf8a95fcf88747d94L, 0x75a44c6397ce912bL, 0x443334343443343bL},
        {0x8a08f0f8bf0f156bL, 0x1b8e9ecb641b5900L, 0xbbabab3aa3ab4cccL}, {0x993fe2c6d07b7fabL, 0xe546a8038efe402aL, 0x4cb4bc4db4db4bccL},
        {0xaa242499697392d2L, 0xdde50bd1d5d0b9eaL, 0x3ba3ba3bb33b33bcL}, {0xbce5086492111aeaL, 0x88f4bb1ca6bcf585L, 0x44b44c44c44c43cbL},
        {0xd1b71758e219652bL, 0xd3c36113404ea4a9L, 0x44c44c44c444443bL}, {0xe8d4a51000000000L, 0x0000000000000000L, 0x444444444444444cL},
        {0x813f3978f8940984L, 0x4000000000000000L, 0xccccccccccccccccL}, {0x8f7e32ce7bea5c6fL, 0xe4820023a2000000L, 0xbba3bc4cc4cc4cccL},
        {0x9f4f2726179a2245L, 0x01d762422c946591L, 0x4aa3bb3aa3ba3babL}, {0xb0de65388cc8ada8L, 0x3b25a55f43294bccL, 0x3ca33b33b44b43bcL},
        {0xc45d1df942711d9aL, 0x3ba5d0bd324f8395L, 0x44c44c34c44b44cbL}, {0xda01ee641a708de9L, 0xe80e6f4820cc9496L, 0x33b33b343333333cL},
        {0xf209787bb47d6b84L, 0xc0678c5dbd23a49bL, 0x443444444443443bL}, {0x865b86925b9bc5c2L, 0x0b8a2392ba45a9b3L, 0xdbccbcccb4cb3bbbL},
        {0x952ab45cfa97a0b2L, 0xdd945a747bf26184L, 0x3bc4bb4ab3ca3cbcL}, {0xa59bc234db398c25L, 0x43fab9837e699096L, 0x3bb3ac3ab3bb33acL},
        {0xb7dcbf5354e9beceL, 0x0c11ed6d538aeb30L, 0x33b43b43b34c34dcL}, {0xcc20ce9bd35c78a5L, 0x31ec038df7b441f5L, 0x34c44c43c44b44cbL},
        {0xe2a0b5dc971f303aL, 0x2e44ae64840fd61eL, 0x333333333333333cL}, {0xfb9b7cd9a4a7443cL, 0x169840ef017da3b2L, 0x433344443333344cL},
        {0x8bab8eefb6409c1aL, 0x1ad089b6c2f7548fL, 0xdcbdcc3cc4cc4bcbL}, {0x9b10a4e5e9913128L, 0xca7cf2b4191c8327L, 0x3ab3cb3bc3bb4bbbL},
        {0xac2820d9623bf429L, 0x546345fa9fbdcd45L, 0x3bb3cc43c43c43cbL}, {0xbf21e44003acdd2cL, 0xe0470a63e6bd56c4L, 0x44b34a43b44c44bcL},
        {0xd433179d9c8cb841L, 0x5fa60692a46151ecL, 0x43a33a33a333333cL},
    };

    private static long mul192hi(long xhi, long xlo, long y, long[] hi) {
        long z2 = Math.unsignedMultiplyHigh(xhi, y);
        long z1 = xhi * y;
        long z1c = Math.unsignedMultiplyHigh(xlo, y);
        z1 += z1c;
        if (Long.compareUnsigned(z1, z1c) < 0) z2++;
        hi[0] = z2;
        return z1;
    }

    private static long roundodd(long ghi, long glo, long cp) {
        long xhi = Math.unsignedMultiplyHigh(glo, cp);
        long ylo = ghi * cp;
        long yhi = Math.unsignedMultiplyHigh(ghi, cp);
        long z = ylo + xhi;
        long carry = Long.compareUnsigned(z, xhi) < 0 ? 1 : 0;
        long gt1 = Long.compareUnsigned(z, 1) > 0 ? 1 : 0;
        return (yhi + carry) | gt1;
    }

    private static void schubfach(int exponent, long fraction, long[] outS, int[] outK) {
        long c = fraction;
        int q = exponent - 1023 - 51;

        if (exponent != 0) {
            c |= (1L << 52);
            q--;
        }

        if (Integer.compareUnsigned(-q, 53) < 0 && (c & ((1L << (-q)) - 1)) == 0) {
            outS[0] = c >>> (-q);
            outK[0] = 0;
            return;
        }

        int irr = (c == (1L << 52) && q != -1074) ? 1 : 0;
        int out = (int) (c & 1);

        long cbl = 4 * c - 2 + irr;
        long cb = 4 * c;
        long cbr = 4 * c + 2;

        final int Q = 20;
        final int C = 315652;
        final int A = -131008;
        final int C2 = 3483294;
        int k = (q * C + (irr != 0 ? A : 0)) >> Q;
        int h = q + ((-k * C2) >> Q) + 1;

        int gtoff = -k - kPow10TableMin;
        long[] gt = kPow10Table[gtoff >> 4];

        long[] hi = new long[1];
        long glo = mul192hi(gt[0], gt[1], kPow5Table[gtoff & 15], hi);
        long ghi = hi[0];

        int gterr = (int) ((gt[2] >>> ((gtoff & 15) * 4)) & 15);
        int gtscale = gterr >> 3;

        ghi <<= gtscale;
        ghi += (glo >>> 63) & gtscale;
        glo <<= gtscale;
        glo -= (gterr & 7) - 4;

        long vbl = roundodd(ghi, glo, cbl << h);
        long vb = roundodd(ghi, glo, cb << h);
        long vbr = roundodd(ghi, glo, cbr << h);

        long s = vb >>> 2;

        if (Long.compareUnsigned(s, 10) >= 0) {
            long sp = Long.divideUnsigned(s, 10);

            boolean upin = Long.compareUnsigned(vbl + out, 40 * sp) <= 0;
            boolean wpin = Long.compareUnsigned(vbr, 40 * sp + 40 + out) >= 0;

            if (upin != wpin) {
                outS[0] = sp + (wpin ? 1 : 0);
                outK[0] = k + 1;
                return;
            }
        }

        boolean uin = Long.compareUnsigned(vbl + out, 4 * s) <= 0;
        boolean win = Long.compareUnsigned(4 * s + 4 + out, vbr) <= 0;
        boolean rup = Long.compareUnsigned(vb, 4 * s + 2 + 1 - (s & 1)) >= 0;

        outS[0] = s + ((uin != win) ? (win ? 1 : 0) : (rup ? 1 : 0));
        outK[0] = k;
    }

    private static String trimzero(StringBuilder sb) {
        int end = sb.length();
        while (sb.charAt(end - 1) == '0') end--;
        sb.setLength(end);
        return sb.toString();
    }

    public static String num2str(double n) {
        long bits = Double.doubleToRawLongBits(n);
        int sign = (int) (bits >>> 63);
        int exponent = (int) (bits >>> 52) & 2047;
        long fraction = bits & ((1L << 52) - 1);

        if (exponent == 0x7ff) {
            if (fraction == 0) return sign != 0 ? "-inf" : "inf";
            return "nan";
        }

        StringBuilder buf = new StringBuilder(32);
        if (sign != 0) buf.append('-');

        if (exponent == 0 && fraction == 0) {
            buf.append('0');
            return buf.toString();
        }

        long[] s = new long[1];
        int[] kk = new int[1];
        schubfach(exponent, fraction, s, kk);
        String dec = Long.toString(s[0]);
        int declen = dec.length();
        int dot = declen + kk[0];

        if (dot >= -5 && dot <= 21) {
            if (dot <= 0) {
                buf.append("0.");
                for (int i = 0; i < -dot; i++) buf.append('0');
                buf.append(dec);
                return trimzero(buf);
            } else if (dot == declen) {
                buf.append(dec);
                return buf.toString();
            } else if (dot < declen) {
                buf.append(dec, 0, dot);
                buf.append('.');
                buf.append(dec, dot, declen);
                return trimzero(buf);
            } else {
                buf.append(dec);
                for (int i = 0; i < dot - declen; i++) buf.append('0');
                return buf.toString();
            }
        } else {
            buf.append(dec.charAt(0));
            buf.append('.');
            buf.append(dec, 1, declen);
            while (buf.charAt(buf.length() - 1) == '0') buf.setLength(buf.length() - 1);
            if (buf.charAt(buf.length() - 1) == '.') buf.setLength(buf.length() - 1);
            int num = dot - 1;
            buf.append('e');
            buf.append(num < 0 ? '-' : '+');
            int v = num < 0 ? -num : num;
            if (v >= 100) {
                buf.append((char) ('0' + v / 100));
                v %= 100;
            }
            buf.append((char) ('0' + v / 10));
            buf.append((char) ('0' + v % 10));
            return buf.toString();
        }
    }
}
