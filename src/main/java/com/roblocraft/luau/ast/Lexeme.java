package com.roblocraft.luau.ast;

public final class Lexeme {
    public static final class Type {
        public static final int Eof = 0;
        public static final int Char_END = 256;
        public static final int Equal = 257;
        public static final int LessEqual = 258;
        public static final int GreaterEqual = 259;
        public static final int NotEqual = 260;
        public static final int Dot2 = 261;
        public static final int Dot3 = 262;
        public static final int SkinnyArrow = 263;
        public static final int DoubleColon = 264;
        public static final int FloorDiv = 265;
        public static final int InterpStringBegin = 266;
        public static final int InterpStringMid = 267;
        public static final int InterpStringEnd = 268;
        public static final int InterpStringSimple = 269;
        public static final int AddAssign = 270;
        public static final int SubAssign = 271;
        public static final int MulAssign = 272;
        public static final int DivAssign = 273;
        public static final int FloorDivAssign = 274;
        public static final int ModAssign = 275;
        public static final int PowAssign = 276;
        public static final int ConcatAssign = 277;
        public static final int RawString = 278;
        public static final int QuotedString = 279;
        public static final int Number = 280;
        public static final int Name = 281;
        public static final int Comment = 282;
        public static final int BlockComment = 283;
        public static final int Attribute = 284;
        public static final int AttributeOpen = 285;
        public static final int BrokenString = 286;
        public static final int BrokenComment = 287;
        public static final int BrokenUnicode = 288;
        public static final int BrokenInterpDoubleBrace = 289;
        public static final int Error = 290;
        public static final int Reserved_BEGIN = 291;
        public static final int ReservedAnd = 291;
        public static final int ReservedBreak = 292;
        public static final int ReservedDo = 293;
        public static final int ReservedElse = 294;
        public static final int ReservedElseif = 295;
        public static final int ReservedEnd = 296;
        public static final int ReservedFalse = 297;
        public static final int ReservedFor = 298;
        public static final int ReservedFunction = 299;
        public static final int ReservedIf = 300;
        public static final int ReservedIn = 301;
        public static final int ReservedLocal = 302;
        public static final int ReservedNil = 303;
        public static final int ReservedNot = 304;
        public static final int ReservedOr = 305;
        public static final int ReservedRepeat = 306;
        public static final int ReservedReturn = 307;
        public static final int ReservedThen = 308;
        public static final int ReservedTrue = 309;
        public static final int ReservedUntil = 310;
        public static final int ReservedWhile = 311;
        public static final int Reserved_END = 312;

        private Type() {
        }
    }

    public enum QuoteStyle {
        Single,
        Double
    }

    static final String[] kReserved = {
        "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "if", "in",
        "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while"
    };

    public final int type;
    public final Location location;
    public final String data;
    public final int length;
    public final String name;
    public int codepoint;
    final String buffer;
    final int dataOffset;

    public Lexeme(Location location, int type) {
        this.type = type;
        this.location = location.copy();
        this.length = 0;
        this.data = null;
        this.name = null;
        this.codepoint = 0;
        this.buffer = null;
        this.dataOffset = 0;
    }

    public Lexeme(Location location, char character) {
        this(location, character & 0xFF);
    }

    public Lexeme(Location location, int type, String buffer, int dataOffset, int size) {
        this.type = type;
        this.location = location.copy();
        this.length = size;
        this.buffer = buffer;
        this.dataOffset = dataOffset;
        this.data = buffer == null ? null : buffer.substring(dataOffset, dataOffset + size);
        this.name = null;
        this.codepoint = 0;
    }

    public Lexeme(Location location, int type, String name) {
        this.type = type;
        this.location = location.copy();
        this.length = 0;
        this.data = name;
        this.name = name;
        this.codepoint = 0;
        this.buffer = null;
        this.dataOffset = 0;
    }

    public int getLength() {
        return length;
    }

    public int getBlockDepth() {
        int depth = 0;
        do {
            depth++;
        } while (buffer.charAt(dataOffset + length + depth) != ']');
        return depth - 1;
    }

    public QuoteStyle getQuoteStyle() {
        char quote = buffer.charAt(dataOffset + length);
        if (quote == '\'') {
            return QuoteStyle.Single;
        }
        if (quote == '"') {
            return QuoteStyle.Double;
        }
        throw new IllegalStateException();
    }

    public String toString() {
        switch (type) {
            case Type.Eof:
                return "<eof>";
            case Type.Equal:
                return "'=='";
            case Type.LessEqual:
                return "'<='";
            case Type.GreaterEqual:
                return "'>='";
            case Type.NotEqual:
                return "'~='";
            case Type.Dot2:
                return "'..'";
            case Type.Dot3:
                return "'...'";
            case Type.SkinnyArrow:
                return "'->'";
            case Type.DoubleColon:
                return "'::'";
            case Type.FloorDiv:
                return "'//'";
            case Type.AddAssign:
                return "'+='";
            case Type.SubAssign:
                return "'-='";
            case Type.MulAssign:
                return "'*='";
            case Type.DivAssign:
                return "'/='";
            case Type.FloorDivAssign:
                return "'//='";
            case Type.ModAssign:
                return "'%='";
            case Type.PowAssign:
                return "'^='";
            case Type.ConcatAssign:
                return "'..='";
            case Type.RawString:
            case Type.QuotedString:
                return data != null ? "\"" + data + "\"" : "string";
            case Type.InterpStringBegin:
                return data != null ? "`" + data + "{" : "the beginning of an interpolated string";
            case Type.InterpStringMid:
                return data != null ? "}" + data + "{" : "the middle of an interpolated string";
            case Type.InterpStringEnd:
                return data != null ? "}" + data + "`" : "the end of an interpolated string";
            case Type.InterpStringSimple:
                return data != null ? "`" + data + "`" : "interpolated string";
            case Type.Number:
                return data != null ? "'" + data + "'" : "number";
            case Type.Name:
                return name != null ? "'" + name + "'" : "identifier";
            case Type.Comment:
                return "comment";
            case Type.Attribute:
                return name != null ? "'" + name + "'" : "attribute";
            case Type.AttributeOpen:
                return "'@['";
            case Type.BrokenString:
                return "malformed string";
            case Type.BrokenComment:
                return "unfinished comment";
            case Type.BrokenInterpDoubleBrace:
                return "'{{', which is invalid (did you mean '\\{'?)";
            case Type.BrokenUnicode:
                if (codepoint != 0) {
                    String confusable = Confusables.findConfusable(codepoint);
                    if (confusable != null)
                        return "Unicode character U+" + Integer.toHexString(codepoint) + " (did you mean '" + confusable + "'?)";

                    return "Unicode character U+" + Integer.toHexString(codepoint);
                }
                return "invalid UTF-8 sequence";
            default:
                if (type < Type.Char_END) {
                    return "'" + (char) type + "'";
                }
                if (type >= Type.Reserved_BEGIN && type < Type.Reserved_END) {
                    return "'" + kReserved[type - Type.Reserved_BEGIN] + "'";
                }
                return "<unknown>";
        }
    }
}
