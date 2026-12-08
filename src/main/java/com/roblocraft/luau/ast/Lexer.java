package com.roblocraft.luau.ast;

import java.util.ArrayList;

public final class Lexer {
    public enum BraceType {
        InterpolatedString,
        Normal
    }

    private final String buffer;
    private final int bufferSize;
    private int offset;
    private int line;
    private int lineOffset;
    private Lexeme lexeme;
    private Location prevLocation = new Location();
    private final AstNameTable names;
    private boolean skipComments;
    private boolean readNames = true;
    private final ArrayList<BraceType> braceStack = new ArrayList<>();

    public Lexer(String buffer, int bufferSize, AstNameTable names, Position startPosition) {
        this.buffer = buffer;
        this.bufferSize = bufferSize;
        this.offset = 0;
        this.line = startPosition.line;
        this.lineOffset = -startPosition.column;
        this.lexeme = new Lexeme(new Location(new Position(startPosition.line, startPosition.column), 0), Lexeme.Type.Eof);
        this.names = names;
        this.skipComments = false;
        this.readNames = true;
    }

    public Lexer(String buffer, AstNameTable names) {
        this(buffer, buffer.length(), names, new Position(0, 0));
    }

    public void setSkipComments(boolean skip) {
        skipComments = skip;
    }

    public void setReadNames(boolean read) {
        readNames = read;
    }

    public Location previousLocation() {
        return prevLocation;
    }

    public Lexeme next() {
        return next(skipComments, true);
    }

    public Lexeme next(boolean skipComments, boolean updatePrevLocation) {
        do {
            while (isSpace(peekch())) {
                consumeAny();
            }
            if (updatePrevLocation) {
                prevLocation = lexeme.location.copy();
            }
            lexeme = readNext();
            updatePrevLocation = false;
        } while (skipComments && (lexeme.type == Lexeme.Type.Comment || lexeme.type == Lexeme.Type.BlockComment));
        return lexeme;
    }

    public void nextline() {
        while (peekch() != 0 && peekch() != '\r' && !isNewline(peekch())) {
            consume();
        }
        next();
    }

    public Lexeme lookahead() {
        int currentOffset = offset;
        int currentLine = line;
        int currentLineOffset = lineOffset;
        Lexeme currentLexeme = lexeme;
        Location currentPrevLocation = prevLocation;
        int currentBraceStackSize = braceStack.size();
        BraceType currentBraceType = braceStack.isEmpty() ? BraceType.Normal : braceStack.get(braceStack.size() - 1);

        Lexeme result = next();

        offset = currentOffset;
        line = currentLine;
        lineOffset = currentLineOffset;
        lexeme = currentLexeme;
        prevLocation = currentPrevLocation;

        if (braceStack.size() < currentBraceStackSize) {
            braceStack.add(currentBraceType);
        } else if (braceStack.size() > currentBraceStackSize) {
            braceStack.remove(braceStack.size() - 1);
        }
        return result;
    }

    public Lexeme current() {
        return lexeme;
    }

    public static boolean isReserved(String word) {
        for (int i = 0; i < Lexeme.kReserved.length; i++) {
            if (word.equals(Lexeme.kReserved[i])) {
                return true;
            }
        }
        return false;
    }

    public static boolean fixupQuotedString(StringBuilder data) {
        if (data.length() == 0 || indexOf(data, '\\') < 0) {
            return true;
        }
        int size = data.length();
        int write = 0;
        for (int i = 0; i < size;) {
            if (data.charAt(i) != '\\') {
                data.setCharAt(write++, data.charAt(i));
                i++;
                continue;
            }
            if (i + 1 == size) {
                return false;
            }
            char escape = data.charAt(i + 1);
            i += 2;
            switch (escape) {
                case '\n':
                    data.setCharAt(write++, '\n');
                    break;
                case '\r':
                    data.setCharAt(write++, '\n');
                    if (i < size && data.charAt(i) == '\n') {
                        i++;
                    }
                    break;
                case 0:
                    return false;
                case 'x': {
                    if (i + 2 > size) {
                        return false;
                    }
                    int code = 0;
                    for (int j = 0; j < 2; j++) {
                        char ch = data.charAt(i + j);
                        if (!isHexDigit(ch)) {
                            return false;
                        }
                        code = 16 * code + (isDigit(ch) ? ch - '0' : (ch | ' ') - 'a' + 10);
                    }
                    data.setCharAt(write++, (char) code);
                    i += 2;
                    break;
                }
                case 'z':
                    while (i < size && isSpace(data.charAt(i))) {
                        i++;
                    }
                    break;
                case 'u': {
                    if (i + 3 > size) {
                        return false;
                    }
                    if (data.charAt(i) != '{') {
                        return false;
                    }
                    i++;
                    if (data.charAt(i) == '}') {
                        return false;
                    }
                    int code = 0;
                    for (int j = 0; j < 16; j++) {
                        if (i == size) {
                            return false;
                        }
                        char ch = data.charAt(i);
                        if (ch == '}') {
                            break;
                        }
                        if (!isHexDigit(ch)) {
                            return false;
                        }
                        code = 16 * code + (isDigit(ch) ? ch - '0' : (ch | ' ') - 'a' + 10);
                        i++;
                    }
                    if (i == size || data.charAt(i) != '}') {
                        return false;
                    }
                    i++;
                    int utf8 = toUtf8(data, write, code);
                    if (utf8 == 0) {
                        return false;
                    }
                    write += utf8;
                    break;
                }
                default:
                    if (isDigit(escape)) {
                        int code = escape - '0';
                        for (int j = 0; j < 2; j++) {
                            if (i == size || !isDigit(data.charAt(i))) {
                                break;
                            }
                            code = 10 * code + (data.charAt(i) - '0');
                            i++;
                        }
                        if (code > 0xFF) {
                            return false;
                        }
                        data.setCharAt(write++, (char) code);
                    } else {
                        data.setCharAt(write++, unescape(escape));
                    }
                    break;
            }
        }
        data.setLength(write);
        return true;
    }

    public static void fixupMultilineString(StringBuilder data) {
        if (data.length() == 0) {
            return;
        }
        int src = 0;
        int dst = 0;
        if (src < data.length() && data.charAt(src) == '\r' && src + 1 < data.length() && data.charAt(src + 1) == '\n') {
            src += 2;
        } else if (src < data.length() && data.charAt(src) == '\n') {
            src += 1;
        }
        while (src < data.length()) {
            if (data.charAt(src) == '\r' && src + 1 < data.length() && data.charAt(src + 1) == '\n') {
                data.setCharAt(dst++, '\n');
                src += 2;
            } else {
                data.setCharAt(dst++, data.charAt(src));
                src += 1;
            }
        }
        data.setLength(dst);
    }

    public int getOffset() {
        return offset;
    }

    public BraceType peekBraceStackTop() {
        if (braceStack.isEmpty()) {
            return null;
        }
        return braceStack.get(braceStack.size() - 1);
    }

    public static boolean isSpace(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n' || ch == '\u000B' || ch == '\f';
    }

    private char peekch() {
        return offset < bufferSize ? buffer.charAt(offset) : 0;
    }

    private char peekch(int lookahead) {
        int index = offset + lookahead;
        return index < bufferSize ? buffer.charAt(index) : 0;
    }

    private Position position() {
        return new Position(line, offset - lineOffset);
    }

    private void consume() {
        offset++;
    }

    private void consumeAny() {
        if (offset < bufferSize && isNewline(buffer.charAt(offset))) {
            line++;
            lineOffset = offset + 1;
        }
        offset++;
    }

    private Lexeme readCommentBody() {
        Position start = position();
        consume();
        consume();
        int startOffset = offset;
        if (peekch() == '[') {
            int sep = skipLongSeparator();
            if (sep >= 0) {
                return readLongString(start, sep, Lexeme.Type.BlockComment, Lexeme.Type.BrokenComment);
            }
        }
        while (peekch() != 0 && peekch() != '\r' && !isNewline(peekch())) {
            consume();
        }
        return new Lexeme(new Location(start, position()), Lexeme.Type.Comment, buffer, startOffset, offset - startOffset);
    }

    private int skipLongSeparator() {
        char start = peekch();
        consume();
        int count = 0;
        while (peekch() == '=') {
            consume();
            count++;
        }
        return (start == peekch()) ? count : (-count) - 1;
    }

    private Lexeme readLongString(Position start, int sep, int ok, int broken) {
        consume();
        int startOffset = offset;
        while (peekch() != 0) {
            if (peekch() == ']') {
                if (skipLongSeparator() == sep) {
                    consume();
                    int endOffset = offset - sep - 2;
                    return new Lexeme(new Location(start, position()), ok, buffer, startOffset, endOffset - startOffset);
                }
            } else {
                consumeAny();
            }
        }
        return new Lexeme(new Location(start, position()), broken);
    }

    private void readBackslashInString() {
        consume();
        switch (peekch()) {
            case '\r':
                consume();
                if (peekch() == '\n') {
                    consumeAny();
                }
                break;
            case 0:
                break;
            case 'z':
                consume();
                while (isSpace(peekch())) {
                    consumeAny();
                }
                break;
            default:
                consumeAny();
        }
    }

    private Lexeme readQuotedString() {
        Position start = position();
        char delimiter = peekch();
        consume();
        int startOffset = offset;
        while (peekch() != delimiter) {
            switch (peekch()) {
                case 0:
                case '\r':
                case '\n':
                    return new Lexeme(new Location(start, position()), Lexeme.Type.BrokenString);
                case '\\':
                    readBackslashInString();
                    break;
                default:
                    consume();
            }
        }
        consume();
        return new Lexeme(new Location(start, position()), Lexeme.Type.QuotedString, buffer, startOffset, offset - startOffset - 1);
    }

    private Lexeme readInterpolatedStringBegin() {
        Position start = position();
        consume();
        return readInterpolatedStringSection(start, Lexeme.Type.InterpStringBegin, Lexeme.Type.InterpStringSimple);
    }

    private Lexeme readInterpolatedStringSection(Position start, int formatType, int endType) {
        int startOffset = offset;
        while (peekch() != '`') {
            switch (peekch()) {
                case 0:
                case '\r':
                case '\n':
                    return new Lexeme(new Location(start, position()), Lexeme.Type.BrokenString);
                case '\\':
                    if (peekch(1) == 'u' && peekch(2) == '{') {
                        consume();
                        consume();
                        consume();
                        break;
                    }
                    readBackslashInString();
                    break;
                case '{':
                    braceStack.add(BraceType.InterpolatedString);
                    if (peekch(1) == '{') {
                        Lexeme brokenDoubleBrace = new Lexeme(new Location(start, position()), Lexeme.Type.BrokenInterpDoubleBrace, buffer, startOffset, offset - startOffset);
                        consume();
                        consume();
                        return brokenDoubleBrace;
                    }
                    consume();
                    return new Lexeme(new Location(start, position()), formatType, buffer, startOffset, offset - startOffset - 1);
                default:
                    consume();
            }
        }
        consume();
        return new Lexeme(new Location(start, position()), endType, buffer, startOffset, offset - startOffset - 1);
    }

    private Lexeme readNumber(Position start, int startOffset) {
        do {
            consume();
        } while (isDigit(peekch()) || peekch() == '.' || peekch() == '_');
        if (peekch() == 'e' || peekch() == 'E') {
            consume();
            if (peekch() == '+' || peekch() == '-') {
                consume();
            }
        }
        while (isAlpha(peekch()) || isDigit(peekch()) || peekch() == '_') {
            consume();
        }
        return new Lexeme(new Location(start, position()), Lexeme.Type.Number, buffer, startOffset, offset - startOffset);
    }

    private AstNameTable.NameAndType readName() {
        int startOffset = offset;
        do {
            consume();
        } while (isAlpha(peekch()) || isDigit(peekch()) || peekch() == '_');
        if (readNames) {
            return names.getOrAddWithType(buffer.substring(startOffset, offset), offset - startOffset);
        }
        return names.getWithType(buffer.substring(startOffset, offset), offset - startOffset);
    }

    private Lexeme readNext() {
        Position start = position();
        switch (peekch()) {
            case 0:
                return new Lexeme(new Location(start, 0), Lexeme.Type.Eof);
            case '-':
                if (peekch(1) == '>') {
                    consume();
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.SkinnyArrow);
                } else if (peekch(1) == '=') {
                    consume();
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.SubAssign);
                } else if (peekch(1) == '-') {
                    return readCommentBody();
                } else {
                    consume();
                    return new Lexeme(new Location(start, 1), '-');
                }
            case '[': {
                int sep = skipLongSeparator();
                if (sep >= 0) {
                    return readLongString(start, sep, Lexeme.Type.RawString, Lexeme.Type.BrokenString);
                } else if (sep == -1) {
                    return new Lexeme(new Location(start, 1), '[');
                } else {
                    return new Lexeme(new Location(start, position()), Lexeme.Type.BrokenString);
                }
            }
            case '{':
                consume();
                if (!braceStack.isEmpty()) {
                    braceStack.add(BraceType.Normal);
                }
                return new Lexeme(new Location(start, 1), '{');
            case '}': {
                consume();
                if (braceStack.isEmpty()) {
                    return new Lexeme(new Location(start, 1), '}');
                }
                BraceType braceStackTop = braceStack.remove(braceStack.size() - 1);
                if (braceStackTop != BraceType.InterpolatedString) {
                    return new Lexeme(new Location(start, 1), '}');
                }
                return readInterpolatedStringSection(start, Lexeme.Type.InterpStringMid, Lexeme.Type.InterpStringEnd);
            }
            case '=':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.Equal);
                }
                return new Lexeme(new Location(start, 1), '=');
            case '<':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.LessEqual);
                }
                return new Lexeme(new Location(start, 1), '<');
            case '>':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.GreaterEqual);
                }
                return new Lexeme(new Location(start, 1), '>');
            case '~':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.NotEqual);
                }
                return new Lexeme(new Location(start, 1), '~');
            case '"':
            case '\'':
                return readQuotedString();
            case '`':
                return readInterpolatedStringBegin();
            case '.':
                consume();
                if (peekch() == '.') {
                    consume();
                    if (peekch() == '.') {
                        consume();
                        return new Lexeme(new Location(start, 3), Lexeme.Type.Dot3);
                    } else if (peekch() == '=') {
                        consume();
                        return new Lexeme(new Location(start, 3), Lexeme.Type.ConcatAssign);
                    }
                    return new Lexeme(new Location(start, 2), Lexeme.Type.Dot2);
                }
                if (isDigit(peekch())) {
                    return readNumber(start, offset - 1);
                }
                return new Lexeme(new Location(start, 1), '.');
            case '+':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.AddAssign);
                }
                return new Lexeme(new Location(start, 1), '+');
            case '/': {
                consume();
                char ch = peekch();
                if (ch == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.DivAssign);
                } else if (ch == '/') {
                    consume();
                    if (peekch() == '=') {
                        consume();
                        return new Lexeme(new Location(start, 3), Lexeme.Type.FloorDivAssign);
                    }
                    return new Lexeme(new Location(start, 2), Lexeme.Type.FloorDiv);
                }
                return new Lexeme(new Location(start, 1), '/');
            }
            case '*':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.MulAssign);
                }
                return new Lexeme(new Location(start, 1), '*');
            case '%':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.ModAssign);
                }
                return new Lexeme(new Location(start, 1), '%');
            case '^':
                consume();
                if (peekch() == '=') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.PowAssign);
                }
                return new Lexeme(new Location(start, 1), '^');
            case ':':
                consume();
                if (peekch() == ':') {
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.DoubleColon);
                }
                return new Lexeme(new Location(start, 1), ':');
            case '(':
            case ')':
            case ']':
            case ';':
            case ',':
            case '#':
            case '?':
            case '&':
            case '|': {
                char ch = peekch();
                consume();
                return new Lexeme(new Location(start, 1), ch);
            }
            case '@':
                if (peekch(1) == '[') {
                    consume();
                    consume();
                    return new Lexeme(new Location(start, 2), Lexeme.Type.AttributeOpen);
                }
                consume();
                if (isAlpha(peekch()) || peekch() == '_') {
                    AstNameTable.NameAndType attribute = readName();
                    return new Lexeme(new Location(start, position()), Lexeme.Type.Attribute, attribute.name);
                }
                return new Lexeme(new Location(start, position()), Lexeme.Type.Attribute, "");
            default:
                if (isDigit(peekch())) {
                    return readNumber(start, offset);
                } else if (isAlpha(peekch()) || peekch() == '_') {
                    AstNameTable.NameAndType name = readName();
                    return new Lexeme(new Location(start, position()), name.type, name.name);
                } else if ((peekch() & 0x80) != 0) {
                    return readUtf8Error();
                } else {
                    char ch = peekch();
                    consume();
                    return new Lexeme(new Location(start, 1), ch);
                }
        }
    }

    private Lexeme readUtf8Error() {
        Position start = position();
        int codepoint = 0;
        int size = 0;
        int ch = peekch() & 0xFF;
        if ((ch & 0b10000000) == 0b00000000) {
            size = 1;
            codepoint = ch & 0x7F;
        } else if ((ch & 0b11100000) == 0b11000000) {
            size = 2;
            codepoint = ch & 0b11111;
        } else if ((ch & 0b11110000) == 0b11100000) {
            size = 3;
            codepoint = ch & 0b1111;
        } else if ((ch & 0b11111000) == 0b11110000) {
            size = 4;
            codepoint = ch & 0b111;
        } else {
            consume();
            return new Lexeme(new Location(start, position()), Lexeme.Type.BrokenUnicode);
        }
        consume();
        for (int i = 1; i < size; i++) {
            int next = peekch() & 0xFF;
            if ((next & 0b11000000) != 0b10000000) {
                return new Lexeme(new Location(start, position()), Lexeme.Type.BrokenUnicode);
            }
            codepoint = codepoint << 6;
            codepoint |= (next & 0b00111111);
            consume();
        }
        Lexeme result = new Lexeme(new Location(start, position()), Lexeme.Type.BrokenUnicode);
        result.codepoint = codepoint;
        return result;
    }

    private static int toUtf8(StringBuilder data, int write, int code) {
        if (code < 0x80) {
            data.setCharAt(write, (char) code);
            return 1;
        } else if (code < 0x800) {
            ensure(data, write + 2);
            data.setCharAt(write, (char) (0xC0 | (code >> 6)));
            data.setCharAt(write + 1, (char) (0x80 | (code & 0x3F)));
            return 2;
        } else if (code < 0x10000) {
            ensure(data, write + 3);
            data.setCharAt(write, (char) (0xE0 | (code >> 12)));
            data.setCharAt(write + 1, (char) (0x80 | ((code >> 6) & 0x3F)));
            data.setCharAt(write + 2, (char) (0x80 | (code & 0x3F)));
            return 3;
        } else if (code < 0x110000) {
            ensure(data, write + 4);
            data.setCharAt(write, (char) (0xF0 | (code >> 18)));
            data.setCharAt(write + 1, (char) (0x80 | ((code >> 12) & 0x3F)));
            data.setCharAt(write + 2, (char) (0x80 | ((code >> 6) & 0x3F)));
            data.setCharAt(write + 3, (char) (0x80 | (code & 0x3F)));
            return 4;
        }
        return 0;
    }

    private static void ensure(StringBuilder data, int needed) {
        while (data.length() < needed) {
            data.append('\0');
        }
    }

    private static int indexOf(StringBuilder data, char ch) {
        for (int i = 0; i < data.length(); i++) {
            if (data.charAt(i) == ch) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isAlpha(char ch) {
        return Integer.compareUnsigned((ch | ' ') - 'a', 26) < 0;
    }

    private static boolean isDigit(char ch) {
        return Integer.compareUnsigned(ch - '0', 10) < 0;
    }

    private static boolean isHexDigit(char ch) {
        return Integer.compareUnsigned(ch - '0', 10) < 0 || Integer.compareUnsigned((ch | ' ') - 'a', 6) < 0;
    }

    private static boolean isNewline(char ch) {
        return ch == '\n';
    }

    private static char unescape(char ch) {
        switch (ch) {
            case 'a':
                return '\u0007';
            case 'b':
                return '\b';
            case 'f':
                return '\f';
            case 'n':
                return '\n';
            case 'r':
                return '\r';
            case 't':
                return '\t';
            case 'v':
                return '\u000B';
            default:
                return ch;
        }
    }
}
