package com.roblocraft.luau.ast;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

public final class Parser {
    static final int LUAU_RECURSION_LIMIT = 1000;
    static final int LUAU_TYPE_LENGTH_LIMIT = 1000;
    static final int LUAU_PARSE_ERROR_LIMIT = 100;

    private static final BigInteger ULLONG_MAX = new BigInteger("18446744073709551615");
    private static final BigInteger TWO_53 = BigInteger.ONE.shiftLeft(53);
    private static final double ULLONG_MAX_AS_DOUBLE = 18446744073709551616.0;

    private static final class Name {
        final String name;
        final Location location;

        Name(String name, Location location) {
            this.name = name;
            this.location = location;
        }
    }

    private static final class Binding {
        final Name name;
        final Ast.AstType annotation;
        final boolean isConst;

        Binding(Name name, Ast.AstType annotation, boolean isConst) {
            this.name = name;
            this.annotation = annotation;
            this.isConst = isConst;
        }
    }

    private static final class MatchLexeme {
        final int type;
        final Position position;

        MatchLexeme(Lexeme lexeme) {
            this.type = lexeme.type;
            this.position = lexeme.location.begin.copy();
        }

        MatchLexeme(int type, Position position) {
            this.type = type;
            this.position = position.copy();
        }
    }

    private static final class Function {
        boolean vararg;
        int loopDepth;
    }

    private static final class Generics {
        final List<Ast.AstGenericType> types;
        final List<Ast.AstGenericTypePack> packs;

        Generics(List<Ast.AstGenericType> types, List<Ast.AstGenericTypePack> packs) {
            this.types = types;
            this.packs = packs;
        }
    }

    private static final class TypeOrPack {
        final Ast.AstType type;
        final Ast.AstTypePack typePack;

        TypeOrPack(Ast.AstType type, Ast.AstTypePack typePack) {
            this.type = type;
            this.typePack = typePack;
        }
    }

    private static final class BindingList {
        final boolean vararg;
        final Location varargLocation;
        final Ast.AstTypePack varargAnnotation;

        BindingList(boolean vararg, Location varargLocation, Ast.AstTypePack varargAnnotation) {
            this.vararg = vararg;
            this.varargLocation = varargLocation;
            this.varargAnnotation = varargAnnotation;
        }
    }

    private static final class FuncBody {
        final Ast.AstExprFunction func;
        final Ast.AstLocal var;

        FuncBody(Ast.AstExprFunction func, Ast.AstLocal var) {
            this.func = func;
            this.var = var;
        }
    }

    private static final class CallList {
        final List<Ast.AstExpr> args;
        final Location argLocation;

        CallList(List<Ast.AstExpr> args, Location argLocation) {
            this.args = args;
            this.argLocation = argLocation;
        }
    }

    private static final int[][] BINARY_PRIORITY = {
        {6, 6},
        {6, 6},
        {7, 7},
        {7, 7},
        {7, 7},
        {7, 7},
        {10, 9},
        {5, 4},
        {3, 3},
        {3, 3},
        {3, 3},
        {3, 3},
        {3, 3},
        {3, 3},
        {2, 2},
        {1, 1}
    };

    private final ParseOptions options;
    private final Lexer lexer;
    private final AstNameTable names;
    private final String source;
    private final List<Comment> commentLocations = new ArrayList<>();
    private final List<HotComment> hotcomments = new ArrayList<>();
    private boolean hotcommentHeader = true;
    private int recursionCounter;
    private final String nameSelf;
    private final String nameNumber;
    private final String nameError;
    private final String nameNil;
    private MatchLexeme endMismatchSuspect;
    private final ArrayList<Function> functionStack = new ArrayList<>();
    private int typeFunctionDepth;
    private HashMap<String, Ast.AstLocal> localMap = new HashMap<>();
    private ArrayList<Ast.AstLocal> localStack = new ArrayList<>();
    private final ArrayList<ParseError> parseErrors = new ArrayList<>();
    private final int[] matchRecoveryStopOnToken = new int[Lexeme.Type.Reserved_END];

    public static ParseResult parse(String source, AstNameTable names, ParseOptions options) {
        Parser parser = new Parser(source, names, options);
        try {
            Ast.AstStatBlock root = parser.parseChunk();
            int lines = parser.lexer.current().location.end.line + ((source.length() > 0 && source.charAt(source.length() - 1) != '\n') ? 1 : 0);
            return new ParseResult(root, lines, parser.hotcomments, parser.parseErrors, parser.commentLocations);
        } catch (ParseError err) {
            parser.parseErrors.add(err);
            return new ParseResult(null, 0, new ArrayList<>(), parser.parseErrors, new ArrayList<>());
        }
    }

    public static ParseResult parse(String source, AstNameTable names) {
        return parse(source, names, new ParseOptions());
    }

    public static ParseNodeResult<Ast.AstExpr> parseExpr(String source, AstNameTable names, ParseOptions options) {
        return runParse(source, names, options, parser -> parser.parseExpr());
    }

    public static ParseNodeResult<Ast.AstType> parseType(String source, AstNameTable names, ParseOptions options) {
        return runParse(source, names, options, parser -> parser.parseType());
    }

    private interface ParseFn<Node> {
        Node apply(Parser parser);
    }

    private static <Node> ParseNodeResult<Node> runParse(String source, AstNameTable names, ParseOptions options, ParseFn<Node> fn) {
        Parser parser = new Parser(source, names, options);
        try {
            Node expr = fn.apply(parser);
            int lines = parser.lexer.current().location.end.line + ((source.length() > 0 && source.charAt(source.length() - 1) != '\n') ? 1 : 0);
            Lexeme eof = parser.lexer.next();
            if (eof.type != Lexeme.Type.Eof) {
                expr = null;
                parser.parseErrors.add(new ParseError(eof.location, "Expected end of file"));
            }
            return new ParseNodeResult<>(expr, lines, parser.hotcomments, parser.parseErrors, parser.commentLocations);
        } catch (ParseError err) {
            parser.parseErrors.add(err);
            return new ParseNodeResult<>(null, 0, new ArrayList<>(), parser.parseErrors, new ArrayList<>());
        }
    }

    private Parser(String source, AstNameTable names, ParseOptions options) {
        this.options = options;
        this.names = names;
        this.source = source;
        Position start = options.parseFragment != null ? options.parseFragment.resumePosition : new Position(0, 0);
        this.lexer = new Lexer(source, source.length(), names, start);
        this.recursionCounter = 0;
        this.endMismatchSuspect = new MatchLexeme(new Lexeme(new Location(), Lexeme.Type.Eof));
        Function top = new Function();
        top.vararg = true;
        functionStack.add(top);
        nameSelf = names.getOrAdd("self");
        nameNumber = names.getOrAdd("number");
        nameError = names.getOrAdd(ParseResult.kParseNameError);
        nameNil = names.getOrAdd("nil");
        matchRecoveryStopOnToken[Lexeme.Type.Eof] = 1;
        lexer.setSkipComments(true);
        nextLexeme();
        hotcommentHeader = false;
        if (options.parseFragment != null) {
            localMap = new HashMap<>(options.parseFragment.localMap);
            localStack = new ArrayList<>(options.parseFragment.localStack);
        }
    }

    private boolean blockFollow(Lexeme lexeme) {
        return lexeme.type == Lexeme.Type.Eof || lexeme.type == Lexeme.Type.ReservedElse || lexeme.type == Lexeme.Type.ReservedElseif
            || lexeme.type == Lexeme.Type.ReservedEnd || lexeme.type == Lexeme.Type.ReservedUntil;
    }

    private Ast.AstStatBlock parseChunk() {
        Ast.AstStatBlock result = parseBlock();
        if (lexer.current().type != Lexeme.Type.Eof) {
            expectAndConsumeFail(Lexeme.Type.Eof, null);
        }
        return result;
    }

    private Ast.AstStatBlock parseBlock() {
        int localsBegin = saveLocals();
        Ast.AstStatBlock result = parseBlockNoScope();
        restoreLocals(localsBegin);
        return result;
    }

    private static boolean isStatLast(Ast.AstStat stat) {
        return stat instanceof Ast.AstStatBreak || stat instanceof Ast.AstStatContinue || stat instanceof Ast.AstStatReturn;
    }

    private Ast.AstStatBlock parseBlockNoScope() {
        ArrayList<Ast.AstStat> body = new ArrayList<>();
        Position prevPosition = lexer.previousLocation().end.copy();
        while (!blockFollow(lexer.current())) {
            int oldRecursionCount = recursionCounter;
            incrementRecursionCounter("block");
            Ast.AstStat stat = parseStat();
            recursionCounter = oldRecursionCount;
            if (lexer.current().type == ';') {
                nextLexeme();
                stat.hasSemicolon = true;
                stat.location.end = lexer.previousLocation().end.copy();
            }
            body.add(stat);
            if (isStatLast(stat)) {
                break;
            }
        }
        Location location = new Location(prevPosition, lexer.current().location.begin);
        return new Ast.AstStatBlock(location, body);
    }

    private Ast.AstStat parseStat() {
        switch (lexer.current().type) {
            case Lexeme.Type.ReservedIf:
                return parseIf();
            case Lexeme.Type.ReservedWhile:
                return parseWhile();
            case Lexeme.Type.ReservedDo:
                return parseDo();
            case Lexeme.Type.ReservedFor:
                return parseFor();
            case Lexeme.Type.ReservedRepeat:
                return parseRepeat();
            case Lexeme.Type.ReservedFunction:
                return parseFunctionStat(new ArrayList<>());
            case Lexeme.Type.ReservedLocal: {
                Location start = lexer.current().location;
                return parseLocal(start, start.begin, new ArrayList<>(), false);
            }
            case Lexeme.Type.ReservedReturn:
                return parseReturn();
            case Lexeme.Type.ReservedBreak:
                return parseBreak();
            case Lexeme.Type.Attribute:
            case Lexeme.Type.AttributeOpen:
                return parseAttributeStat();
            default:
                break;
        }
        Location start = lexer.current().location;
        Ast.AstExpr expr = parsePrimaryExpr(true);
        if (expr instanceof Ast.AstExprCall) {
            return new Ast.AstStatExpr(expr.location, expr);
        }
        if (lexer.current().type == ',' || lexer.current().type == '=') {
            return parseAssignment(expr);
        }
        Ast.AstExprBinary.Op compound = parseCompoundOp(lexer.current());
        if (compound != null) {
            return parseCompoundAssignment(expr, compound);
        }
        String ident = Ast.getIdentifier(expr);
        if ("type".equals(ident)) {
            return parseTypeAlias(expr.location, false, expr.location.begin);
        }
        if ("export".equals(ident)) {
            if (lexer.current().type == Lexeme.Type.Name && "type".equals(lexer.current().name)) {
                Position typeKeywordPosition = lexer.current().location.begin.copy();
                nextLexeme();
                return parseTypeAlias(expr.location, true, typeKeywordPosition);
            }
        }
        if ("continue".equals(ident)) {
            return parseContinue(expr.location);
        }
        if ("const".equals(ident)) {
            return parseLocal(expr.location, expr.location.begin, new ArrayList<>(), true);
        }
        if (options.allowDeclarationSyntax && "declare".equals(ident)) {
            return parseDeclaration(expr.location, new ArrayList<>());
        }
        if (start.equals(lexer.current().location)) {
            nextLexeme();
        }
        return reportStatError(expr.location, list(expr), new ArrayList<>(), "Incomplete statement: expected assignment or a function call");
    }

    private Ast.AstStat parseIf() {
        Location start = lexer.current().location;
        nextLexeme();
        Ast.AstExpr cond = parseExpr();
        Lexeme matchThen = lexer.current();
        Location thenLocation = null;
        if (expectAndConsume(Lexeme.Type.ReservedThen, "if statement")) {
            thenLocation = matchThen.location;
        }
        Ast.AstStatBlock thenbody = parseBlock();
        Location[] endBox = new Location[] {start};
        Location[] elseLocation = new Location[] {null};
        Ast.AstStat elsebody = parseElseBody(matchThen, thenbody, endBox, elseLocation);
        return new Ast.AstStatIf(new Location(start, endBox[0]), cond, thenbody, elsebody, thenLocation, elseLocation[0]);
    }

    private Ast.AstStat parseElseBody(Lexeme matchThen, Ast.AstStatBlock thenbody, Location[] endBox, Location[] elseLocation) {
        Ast.AstStat elsebody = null;
        elseLocation[0] = null;
        if (lexer.current().type == Lexeme.Type.ReservedElseif) {
            thenbody.hasEnd = true;
            int oldRecursionCount = recursionCounter;
            incrementRecursionCounter("elseif");
            elseLocation[0] = lexer.current().location;
            elsebody = parseIf();
            endBox[0] = elsebody.location;
            recursionCounter = oldRecursionCount;
        } else {
            MatchLexeme matchThenElse = new MatchLexeme(matchThen);
            if (lexer.current().type == Lexeme.Type.ReservedElse) {
                thenbody.hasEnd = true;
                elseLocation[0] = lexer.current().location;
                Position elseEnd = lexer.current().location.end.copy();
                matchThenElse = new MatchLexeme(lexer.current());
                nextLexeme();
                elsebody = parseBlock();
                elsebody.location.begin = elseEnd;
            }
            endBox[0] = lexer.current().location;
            boolean hasEnd = expectMatchEndAndConsume(Lexeme.Type.ReservedEnd, matchThenElse);
            if (elsebody instanceof Ast.AstStatBlock elseBlock) {
                elseBlock.hasEnd = hasEnd;
            } else if (elsebody == null) {
                thenbody.hasEnd = hasEnd;
            }
        }
        return elsebody;
    }

    private Ast.AstStat parseWhile() {
        Location start = lexer.current().location;
        nextLexeme();
        Ast.AstExpr cond = parseExpr();
        Lexeme matchDo = lexer.current();
        boolean hasDo = expectAndConsume(Lexeme.Type.ReservedDo, "while loop");
        functionStack.get(functionStack.size() - 1).loopDepth++;
        Ast.AstStatBlock body = parseBlock();
        functionStack.get(functionStack.size() - 1).loopDepth--;
        Location end = lexer.current().location;
        boolean hasEnd = expectMatchEndAndConsume(Lexeme.Type.ReservedEnd, new MatchLexeme(matchDo));
        body.hasEnd = hasEnd;
        return new Ast.AstStatWhile(new Location(start, end), cond, body, hasDo, matchDo.location);
    }

    private Ast.AstStat parseRepeat() {
        Location start = lexer.current().location;
        Lexeme matchRepeat = lexer.current();
        nextLexeme();
        int localsBegin = saveLocals();
        functionStack.get(functionStack.size() - 1).loopDepth++;
        Ast.AstStatBlock body = parseBlockNoScope();
        functionStack.get(functionStack.size() - 1).loopDepth--;
        boolean hasUntil = expectMatchEndAndConsume(Lexeme.Type.ReservedUntil, new MatchLexeme(matchRepeat));
        body.hasEnd = hasUntil;
        Ast.AstExpr cond = parseExpr();
        restoreLocals(localsBegin);
        return new Ast.AstStatRepeat(new Location(start, cond.location), cond, body, hasUntil);
    }

    private Ast.AstStat parseDo() {
        Location start = lexer.current().location;
        Lexeme matchDo = lexer.current();
        nextLexeme();
        Ast.AstStatBlock body = parseBlock();
        body.location.begin = start.begin.copy();
        Location endLocation = lexer.current().location;
        body.hasEnd = expectMatchEndAndConsume(Lexeme.Type.ReservedEnd, new MatchLexeme(matchDo));
        if (body.hasEnd) {
            body.location.end = endLocation.end.copy();
        }
        return body;
    }

    private Ast.AstStat parseBreak() {
        Location start = lexer.current().location;
        nextLexeme();
        if (functionStack.get(functionStack.size() - 1).loopDepth == 0) {
            return reportStatError(start, new ArrayList<>(), listStat(new Ast.AstStatBreak(start)), "break statement must be inside a loop");
        }
        return new Ast.AstStatBreak(start);
    }

    private Ast.AstStat parseContinue(Location start) {
        if (functionStack.get(functionStack.size() - 1).loopDepth == 0) {
            return reportStatError(start, new ArrayList<>(), listStat(new Ast.AstStatContinue(start)), "continue statement must be inside a loop");
        }
        return new Ast.AstStatContinue(start);
    }

    private Ast.AstStat parseFor() {
        Location start = lexer.current().location;
        nextLexeme();
        Binding varname = parseBinding(false);
        if (lexer.current().type == '=') {
            nextLexeme();
            Ast.AstExpr from = parseExpr();
            expectAndConsume(',', "index range");
            Ast.AstExpr to = parseExpr();
            Ast.AstExpr step = null;
            if (lexer.current().type == ',') {
                nextLexeme();
                step = parseExpr();
            }
            Lexeme matchDo = lexer.current();
            boolean hasDo = expectAndConsume(Lexeme.Type.ReservedDo, "for loop");
            int localsBegin = saveLocals();
            functionStack.get(functionStack.size() - 1).loopDepth++;
            Ast.AstLocal var = pushLocal(varname);
            Ast.AstStatBlock body = parseBlock();
            functionStack.get(functionStack.size() - 1).loopDepth--;
            restoreLocals(localsBegin);
            Location end = lexer.current().location;
            body.hasEnd = expectMatchEndAndConsume(Lexeme.Type.ReservedEnd, new MatchLexeme(matchDo));
            return new Ast.AstStatFor(new Location(start, end), var, from, to, step, body, hasDo, matchDo.location);
        }
        ArrayList<Binding> names = new ArrayList<>();
        names.add(varname);
        if (lexer.current().type == ',') {
            nextLexeme();
            parseBindingList(names, false, false);
        }
        Location inLocation = lexer.current().location;
        boolean hasIn = expectAndConsume(Lexeme.Type.ReservedIn, "for loop");
        ArrayList<Ast.AstExpr> values = new ArrayList<>();
        parseExprList(values);
        Lexeme matchDo = lexer.current();
        boolean hasDo = expectAndConsume(Lexeme.Type.ReservedDo, "for loop");
        int localsBegin = saveLocals();
        functionStack.get(functionStack.size() - 1).loopDepth++;
        ArrayList<Ast.AstLocal> vars = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            vars.add(pushLocal(names.get(i)));
        }
        Ast.AstStatBlock body = parseBlock();
        functionStack.get(functionStack.size() - 1).loopDepth--;
        restoreLocals(localsBegin);
        Location end = lexer.current().location;
        body.hasEnd = expectMatchEndAndConsume(Lexeme.Type.ReservedEnd, new MatchLexeme(matchDo));
        return new Ast.AstStatForIn(new Location(start, end), vars, values, body, hasIn, inLocation, hasDo, matchDo.location);
    }

    private Ast.AstExpr parseFunctionName(boolean[] hasself, String[] debugname) {
        if (lexer.current().type == Lexeme.Type.Name) {
            debugname[0] = lexer.current().name;
        }
        Ast.AstExpr expr = parseNameExpr("function name");
        int oldRecursionCount = recursionCounter;
        while (lexer.current().type == '.') {
            Position opPosition = lexer.current().location.begin.copy();
            nextLexeme();
            Name name = parseName("field name");
            debugname[0] = name.name;
            expr = new Ast.AstExprIndexName(new Location(expr.location, name.location), expr, name.name, name.location, opPosition, '.');
            incrementRecursionCounter("function name");
        }
        recursionCounter = oldRecursionCount;
        if (lexer.current().type == ':') {
            Position opPosition = lexer.current().location.begin.copy();
            nextLexeme();
            Name name = parseName("method name");
            debugname[0] = name.name;
            expr = new Ast.AstExprIndexName(new Location(expr.location, name.location), expr, name.name, name.location, opPosition, ':');
            hasself[0] = true;
        }
        return expr;
    }

    private boolean isExprLValue(Ast.AstExpr expr) {
        if (expr instanceof Ast.AstExprLocal local) {
            return !local.local.isConst;
        }
        return expr instanceof Ast.AstExprGlobal || expr instanceof Ast.AstExprIndexExpr || expr instanceof Ast.AstExprIndexName;
    }

    private Ast.AstStatFunction parseFunctionStat(List<Ast.AstAttr> attributes) {
        Location start = attributes.isEmpty() ? lexer.current().location : attributes.get(0).location;
        Lexeme matchFunction = lexer.current();
        nextLexeme();
        boolean[] hasself = new boolean[] {false};
        String[] debugname = new String[] {null};
        Ast.AstExpr expr = parseFunctionName(hasself, debugname);
        if (!isExprLValue(expr)) {
            expr = reportExprError(expr.location, list(expr), "Assigned expression must be a variable or a field");
        }
        matchRecoveryStopOnToken[Lexeme.Type.ReservedEnd]++;
        Ast.AstExprFunction body = parseFunctionBody(hasself[0], matchFunction, debugname[0], null, attributes, false).func;
        matchRecoveryStopOnToken[Lexeme.Type.ReservedEnd]--;
        return new Ast.AstStatFunction(new Location(start, body.location), expr, body);
    }

    private Ast.AstAttr.Type validateAttribute(Location loc, String attributeName, List<Ast.AstAttr> attributes, List<Ast.AstExpr> args) {
        Ast.AstAttr.Type type = null;
        boolean deprecated = false;
        if ("checked".equals(attributeName)) {
            type = Ast.AstAttr.Type.Checked;
        } else if ("native".equals(attributeName)) {
            type = Ast.AstAttr.Type.Native;
        } else if ("deprecated".equals(attributeName)) {
            type = Ast.AstAttr.Type.Deprecated;
            deprecated = true;
        }
        if (type == null) {
            if (attributeName == null || attributeName.isEmpty()) {
                report(loc, "Attribute name is missing");
            } else {
                report(loc, "Invalid attribute '@%s'", attributeName);
            }
        } else {
            for (Ast.AstAttr attr : attributes) {
                if (attr.type == type) {
                    report(loc, "Cannot duplicate attribute '@%s'", attributeName);
                }
            }
            if (deprecated) {
                validateDeprecated(loc, args);
            }
        }
        return type;
    }

    private void validateDeprecated(Location attrLoc, List<Ast.AstExpr> args) {
        if (args.isEmpty()) {
            return;
        }
        if (args.size() > 1) {
            report(attrLoc, "@deprecated can be parametrized only by 1 argument");
            return;
        }
        if (!(args.get(0) instanceof Ast.AstExprTable)) {
            report(args.get(0).location, "Unknown argument type for @deprecated");
            return;
        }
        Ast.AstExprTable table = (Ast.AstExprTable) args.get(0);
        for (Ast.AstExprTable.Item item : table.items) {
            if (item.kind == Ast.AstExprTable.Item.Kind.Record) {
                String key = ((Ast.AstExprConstantString) item.key).value;
                if (!"use".equals(key) && !"reason".equals(key)) {
                    report(item.key.location, "Unknown argument '%s' for @deprecated. Only string constants for 'use' and 'reason' are allowed", key);
                } else if (!(item.value instanceof Ast.AstExprConstantString)) {
                    report(item.value.location, "Only constant string allowed as value for '%s'", key);
                }
            } else {
                report(item.value.location, "Only constants keys 'use' and 'reason' are allowed for @deprecated attribute");
            }
        }
    }

    private void parseAttrList(List<Ast.AstAttr> attributes) {
        Lexeme open = lexer.current();
        nextLexeme();
        List<Ast.AstExpr> empty = new ArrayList<>();
        if (lexer.current().type != ']') {
            while (true) {
                Name name = parseName("attribute name");
                Location nameLoc = name.location;
                String attrName = name.name == null ? "" : name.name;
                int argOpenType = lexer.current().type;
                if (argOpenType == Lexeme.Type.RawString || argOpenType == Lexeme.Type.QuotedString || argOpenType == '{' || argOpenType == '(') {
                    CallList call = parseCallList();
                    for (Ast.AstExpr arg : call.args) {
                        if (!Ast.isConstantLiteral(arg) && !Ast.isLiteralTable(arg)) {
                            report(call.argLocation, "Only literals can be passed as arguments for attributes");
                        }
                    }
                    Ast.AstAttr.Type type = validateAttribute(nameLoc, attrName, attributes, call.args);
                    attributes.add(new Ast.AstAttr(new Location(nameLoc, call.argLocation), type == null ? Ast.AstAttr.Type.Unknown : type, call.args, attrName));
                } else {
                    Ast.AstAttr.Type type = validateAttribute(nameLoc, attrName, attributes, empty);
                    attributes.add(new Ast.AstAttr(nameLoc, type == null ? Ast.AstAttr.Type.Unknown : type, empty, attrName));
                }
                if (lexer.current().type == ',') {
                    nextLexeme();
                } else {
                    break;
                }
            }
        } else {
            report(new Location(open.location, lexer.current().location), "Attribute list cannot be empty");
            attributes.add(new Ast.AstAttr(new Location(open.location, lexer.current().location), Ast.AstAttr.Type.Unknown, empty, nameError));
        }
        expectMatchAndConsume(']', new MatchLexeme(open), false);
    }

    private void parseAttribute(List<Ast.AstAttr> attributes) {
        List<Ast.AstExpr> empty = new ArrayList<>();
        Location loc = lexer.current().location;
        String name = lexer.current().name == null ? "" : lexer.current().name;
        Ast.AstAttr.Type type = validateAttribute(loc, name, attributes, empty);
        nextLexeme();
        attributes.add(new Ast.AstAttr(loc, type == null ? Ast.AstAttr.Type.Unknown : type, empty, name));
    }

    private List<Ast.AstAttr> parseAttributes() {
        ArrayList<Ast.AstAttr> attributes = new ArrayList<>();
        while (lexer.current().type == Lexeme.Type.Attribute || lexer.current().type == Lexeme.Type.AttributeOpen) {
            if (lexer.current().type == Lexeme.Type.Attribute) {
                parseAttribute(attributes);
            } else {
                parseAttrList(attributes);
            }
        }
        return attributes;
    }

    private Location attributeStart(List<Ast.AstAttr> attributes, Location fallback) {
        if (!attributes.isEmpty()) {
            return attributes.get(0).location;
        }
        return fallback;
    }

    private Ast.AstStat parseAttributeStat() {
        Location startLocation = lexer.current().location;
        List<Ast.AstAttr> attributes = parseAttributes();
        int type = lexer.current().type;
        if (type == Lexeme.Type.ReservedFunction) {
            return parseFunctionStat(attributes);
        }
        if (type == Lexeme.Type.ReservedLocal) {
            return parseLocal(attributeStart(attributes, startLocation), lexer.current().location.begin, attributes, false);
        }
        if (type == Lexeme.Type.Name) {
            if ("const".equals(lexer.current().data)) {
                Location keywordLoc = lexer.current().location;
                nextLexeme();
                return parseLocal(attributeStart(attributes, startLocation), keywordLoc.begin, attributes, true);
            }
            if (options.allowDeclarationSyntax && "declare".equals(lexer.current().data)) {
                Ast.AstExpr expr = parsePrimaryExpr(true);
                return parseDeclaration(expr.location, attributes);
            }
        }
        return reportStatError(
            lexer.current().location,
            new ArrayList<>(),
            new ArrayList<>(),
            "Expected 'function', 'local function', 'const function', 'declare function' or a function type declaration after attribute, but got %s instead",
            lexer.current().toString()
        );
    }

    private static boolean isEnoughValues(List<Ast.AstExpr> values, int expected) {
        if (!values.isEmpty()) {
            Ast.AstExpr last = values.get(values.size() - 1);
            if (last instanceof Ast.AstExprCall || last instanceof Ast.AstExprVarargs) {
                return true;
            }
        }
        return values.size() == expected;
    }

    private Ast.AstStat parseLocal(Location start, Position keywordPosition, List<Ast.AstAttr> attributes, boolean isConst) {
        if (!isConst) {
            nextLexeme();
        }
        if (lexer.current().type == Lexeme.Type.ReservedFunction) {
            Lexeme matchFunction = lexer.current();
            nextLexeme();
            Location patched = matchFunction.location.copy();
            if (patched.begin.line == start.begin.line) {
                patched.begin.column = start.begin.column;
            }
            Lexeme matchPatched = new Lexeme(patched, Lexeme.Type.ReservedFunction, matchFunction.name);
            Name name = parseName("variable name");
            matchRecoveryStopOnToken[Lexeme.Type.ReservedEnd]++;
            FuncBody parsed = parseFunctionBody(false, matchPatched, name.name, name, attributes, isConst);
            matchRecoveryStopOnToken[Lexeme.Type.ReservedEnd]--;
            Location location = new Location(start.begin, parsed.func.location.end);
            return new Ast.AstStatLocalFunction(location, parsed.var, parsed.func, isConst, isConst ? keywordPosition.copy() : Position.missing());
        }
        if (!attributes.isEmpty()) {
            return reportStatError(
                lexer.current().location,
                new ArrayList<>(),
                new ArrayList<>(),
                "Expected 'function' after local declaration with attribute, but got %s instead",
                lexer.current().toString()
            );
        }
        matchRecoveryStopOnToken['=']++;
        ArrayList<Binding> names = new ArrayList<>();
        parseBindingList(names, false, isConst);
        matchRecoveryStopOnToken['=']--;
        ArrayList<Ast.AstExpr> values = new ArrayList<>();
        Location equalsSignLocation = null;
        if (lexer.current().type == '=') {
            equalsSignLocation = lexer.current().location;
            nextLexeme();
            parseExprList(values);
        }
        ArrayList<Ast.AstLocal> vars = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            vars.add(pushLocal(names.get(i)));
        }
        Location end = values.isEmpty() ? lexer.previousLocation() : values.get(values.size() - 1).location;
        Ast.AstStatLocal node = new Ast.AstStatLocal(new Location(start, end), vars, values, equalsSignLocation, isConst);
        if (isConst && !isEnoughValues(values, vars.size())) {
            report(node.location, "Missing initializer in const declaration");
        }
        return node;
    }

    private Ast.AstStat parseReturn() {
        Location start = lexer.current().location;
        nextLexeme();
        ArrayList<Ast.AstExpr> list = new ArrayList<>();
        if (!blockFollow(lexer.current()) && lexer.current().type != ';') {
            parseExprList(list);
        }
        Location end = list.isEmpty() ? start : list.get(list.size() - 1).location;
        return new Ast.AstStatReturn(new Location(start, end), list);
    }

    private Ast.AstStat parseTypeAlias(Location start, boolean exported, Position typeKeywordPosition) {
        if (lexer.current().type == Lexeme.Type.ReservedFunction) {
            return parseTypeFunction(start, exported);
        }
        Name name = parseNameOpt("type name");
        if (name == null) {
            name = new Name(nameError, lexer.current().location);
        }
        Generics generics = parseGenericTypeList(true);
        expectAndConsume('=', "type alias");
        Ast.AstType type = parseType();
        return new Ast.AstStatTypeAlias(new Location(start, type.location), name.name, name.location, generics.types, generics.packs, type, exported);
    }

    private Ast.AstStat parseTypeFunction(Location start, boolean exported) {
        Lexeme matchFn = lexer.current();
        nextLexeme();
        int errorsAtStart = parseErrors.size();
        Name fnName = parseNameOpt("type function name");
        if (fnName == null) {
            fnName = new Name(nameError, lexer.current().location);
        }
        matchRecoveryStopOnToken[Lexeme.Type.ReservedEnd]++;
        int oldTypeFunctionDepth = typeFunctionDepth;
        typeFunctionDepth = functionStack.size();
        Ast.AstExprFunction body = parseFunctionBody(false, matchFn, fnName.name, null, new ArrayList<>(), false).func;
        typeFunctionDepth = oldTypeFunctionDepth;
        matchRecoveryStopOnToken[Lexeme.Type.ReservedEnd]--;
        boolean hasErrors = parseErrors.size() > errorsAtStart;
        return new Ast.AstStatTypeFunction(new Location(start, body.location), fnName.name, fnName.location, body, exported, hasErrors);
    }

    private Ast.AstDeclaredExternTypeProperty parseDeclaredExternTypeMethod(List<Ast.AstAttr> attributes) {
        Location start = lexer.current().location;
        nextLexeme();
        Name fnName = parseName("function name");
        MatchLexeme matchParen = new MatchLexeme(lexer.current());
        expectAndConsume('(', "function parameter list start");
        ArrayList<Binding> args = new ArrayList<>();
        boolean vararg = false;
        Ast.AstTypePack varargAnnotation = null;
        if (lexer.current().type != ')') {
            BindingList parsed = parseBindingList(args, true, false);
            vararg = parsed.vararg;
            varargAnnotation = parsed.varargAnnotation;
        }
        expectMatchAndConsume(')', matchParen, false);
        Ast.AstTypePack retTypes = parseOptionalReturnType();
        if (retTypes == null) {
            retTypes = new Ast.AstTypePackExplicit(lexer.current().location, new Ast.AstTypeList());
        }
        Location end = lexer.previousLocation();
        if (args.isEmpty() || !"self".equals(args.get(0).name.name) || args.get(0).annotation != null) {
            Ast.AstDeclaredExternTypeProperty prop = new Ast.AstDeclaredExternTypeProperty();
            prop.name = fnName.name;
            prop.nameLocation = fnName.location;
            prop.ty = reportTypeError(new Location(start, end), new ArrayList<>(), "'self' must be present as the unannotated first parameter");
            prop.isMethod = true;
            prop.location = new Location();
            return prop;
        }
        ArrayList<Ast.AstType> vars = new ArrayList<>();
        ArrayList<Ast.AstArgumentName> varNames = new ArrayList<>();
        for (int i = 1; i < args.size(); i++) {
            varNames.add(new Ast.AstArgumentName(args.get(i).name.name, args.get(i).name.location));
            if (args.get(i).annotation != null) {
                vars.add(args.get(i).annotation);
            } else {
                vars.add(reportTypeError(new Location(start, end), new ArrayList<>(), "All declaration parameters aside from 'self' must be annotated"));
            }
        }
        if (vararg && varargAnnotation == null) {
            report(start, "All declaration parameters aside from 'self' must be annotated");
        }
        Ast.AstType fnType = new Ast.AstTypeFunction(
            new Location(start, end),
            attributes,
            new ArrayList<>(),
            new ArrayList<>(),
            new Ast.AstTypeList(vars, varargAnnotation),
            varNames,
            retTypes
        );
        Ast.AstDeclaredExternTypeProperty prop = new Ast.AstDeclaredExternTypeProperty();
        prop.name = fnName.name;
        prop.nameLocation = fnName.location;
        prop.ty = fnType;
        prop.isMethod = true;
        prop.location = new Location(start, end);
        return prop;
    }

    private Ast.AstStat parseDeclaration(Location start, List<Ast.AstAttr> attributes) {
        if (!attributes.isEmpty() && lexer.current().type != Lexeme.Type.ReservedFunction) {
            return reportStatError(
                lexer.current().location,
                new ArrayList<>(),
                new ArrayList<>(),
                "Expected a function type declaration after attribute, but got %s instead",
                lexer.current().toString()
            );
        }
        if (lexer.current().type == Lexeme.Type.ReservedFunction) {
            nextLexeme();
            Name globalName = parseName("global function name");
            Generics generics = parseGenericTypeList(false);
            MatchLexeme matchParen = new MatchLexeme(lexer.current());
            expectAndConsume('(', "global function declaration");
            ArrayList<Binding> args = new ArrayList<>();
            boolean vararg = false;
            Location varargLocation = new Location();
            Ast.AstTypePack varargAnnotation = null;
            if (lexer.current().type != ')') {
                BindingList parsed = parseBindingList(args, true, false);
                vararg = parsed.vararg;
                varargLocation = parsed.varargLocation;
                varargAnnotation = parsed.varargAnnotation;
            }
            expectMatchAndConsume(')', matchParen, false);
            Ast.AstTypePack retTypes = parseOptionalReturnType();
            if (retTypes == null) {
                retTypes = new Ast.AstTypePackExplicit(lexer.current().location, new Ast.AstTypeList());
            }
            Location end = lexer.current().location;
            ArrayList<Ast.AstType> vars = new ArrayList<>();
            ArrayList<Ast.AstArgumentName> varNames = new ArrayList<>();
            for (int i = 0; i < args.size(); i++) {
                if (args.get(i).annotation == null) {
                    return reportStatError(new Location(start, end), new ArrayList<>(), new ArrayList<>(), "All declaration parameters must be annotated");
                }
                vars.add(args.get(i).annotation);
                varNames.add(new Ast.AstArgumentName(args.get(i).name.name, args.get(i).name.location));
            }
            if (vararg && varargAnnotation == null) {
                return reportStatError(new Location(start, end), new ArrayList<>(), new ArrayList<>(), "All declaration parameters must be annotated");
            }
            return new Ast.AstStatDeclareFunction(
                new Location(start, end),
                attributes,
                globalName.name,
                globalName.location,
                generics.types,
                generics.packs,
                new Ast.AstTypeList(vars, varargAnnotation),
                varNames,
                vararg,
                varargLocation,
                retTypes
            );
        } else if ("extern".equals(lexer.current().name)) {
            nextLexeme();
            if (!"type".equals(lexer.current().name)) {
                return reportStatError(
                    lexer.current().location,
                    new ArrayList<>(),
                    new ArrayList<>(),
                    "Expected `type` keyword after `extern`, but got %s instead",
                    lexer.current().name == null ? "" : lexer.current().name
                );
            }
            nextLexeme();
            Location classStart = lexer.current().location;
            Name className = parseName("type name");
            String superName = null;
            boolean hasSuperName = false;
            if ("extends".equals(lexer.current().name)) {
                nextLexeme();
                superName = parseName("supertype name").name;
                hasSuperName = true;
            }
            if (!"with".equals(lexer.current().name)) {
                report(
                    lexer.current().location,
                    "Expected `with` keyword before listing properties of the external type, but got %s instead",
                    lexer.current().name == null ? "" : lexer.current().name
                );
            } else {
                nextLexeme();
            }
            ArrayList<Ast.AstDeclaredExternTypeProperty> props = new ArrayList<>();
            Ast.AstTableIndexer indexer = null;
            while (lexer.current().type != Lexeme.Type.ReservedEnd) {
                List<Ast.AstAttr> methodAttributes = new ArrayList<>();
                if (lexer.current().type == Lexeme.Type.Attribute || lexer.current().type == Lexeme.Type.AttributeOpen) {
                    methodAttributes = parseAttributes();
                    if (lexer.current().type != Lexeme.Type.ReservedFunction) {
                        return reportStatError(
                            lexer.current().location,
                            new ArrayList<>(),
                            new ArrayList<>(),
                            "Expected a method type declaration after attribute, but got %s instead",
                            lexer.current().toString()
                        );
                    }
                }
                if (lexer.current().type == Lexeme.Type.ReservedFunction) {
                    props.add(parseDeclaredExternTypeMethod(methodAttributes));
                } else if (lexer.current().type == '[') {
                    Lexeme begin = lexer.current();
                    nextLexeme();
                    if ((lexer.current().type == Lexeme.Type.RawString || lexer.current().type == Lexeme.Type.QuotedString) && lexer.lookahead().type == ']') {
                        Location nameBegin = lexer.current().location;
                        String chars = parseCharArray();
                        Location nameEnd = lexer.previousLocation();
                        expectMatchAndConsume(']', new MatchLexeme(begin), false);
                        expectAndConsume(':', "property type annotation");
                        Ast.AstType propType = parseType();
                        if (chars != null && chars.indexOf('\0') < 0) {
                            Ast.AstDeclaredExternTypeProperty prop = new Ast.AstDeclaredExternTypeProperty();
                            prop.name = names.getOrAdd(chars);
                            prop.nameLocation = new Location(nameBegin, nameEnd);
                            prop.ty = propType;
                            prop.isMethod = false;
                            prop.location = new Location(begin.location, lexer.previousLocation());
                            props.add(prop);
                        } else {
                            report(begin.location, "String literal contains malformed escape sequence or \\0");
                        }
                    } else if (indexer != null) {
                        Ast.AstTableIndexer badIndexer = parseTableIndexer(Ast.AstTableAccess.ReadWrite, null, begin);
                        report(badIndexer.location, "Cannot have more than one indexer on an extern type");
                    } else {
                        indexer = parseTableIndexer(Ast.AstTableAccess.ReadWrite, null, begin);
                    }
                } else {
                    Ast.AstTableAccess access = Ast.AstTableAccess.ReadWrite;
                    if (lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type != ':') {
                        if ("read".equals(lexer.current().name)) {
                            access = Ast.AstTableAccess.Read;
                            lexer.next();
                        } else if ("write".equals(lexer.current().name)) {
                            access = Ast.AstTableAccess.Write;
                            lexer.next();
                        } else {
                            report(lexer.current().location, "Expected blank or 'read' or 'write' attribute, got '%s'", lexer.current().name);
                            lexer.next();
                        }
                    }
                    Location propStart = lexer.current().location;
                    Name propName = parseNameOpt("property name");
                    if (propName == null) {
                        break;
                    }
                    expectAndConsume(':', "property type annotation");
                    Ast.AstType propType = parseType();
                    Ast.AstDeclaredExternTypeProperty prop = new Ast.AstDeclaredExternTypeProperty();
                    prop.name = propName.name;
                    prop.nameLocation = propName.location;
                    prop.ty = propType;
                    prop.isMethod = false;
                    prop.location = new Location(propStart, lexer.previousLocation());
                    prop.access = access;
                    props.add(prop);
                }
            }
            Location classEnd = lexer.current().location;
            nextLexeme();
            return new Ast.AstStatDeclareExternType(new Location(classStart, classEnd), className.name, superName, hasSuperName, props, indexer);
        } else {
            Name globalName = parseNameOpt("global variable name");
            if (globalName != null) {
                expectAndConsume(':', "global variable declaration");
                Ast.AstType type = parseType(true);
                return new Ast.AstStatDeclareGlobal(new Location(start, type.location), globalName.name, globalName.location, type);
            }
            return reportStatError(start, new ArrayList<>(), new ArrayList<>(), "declare must be followed by an identifier, 'function', or 'extern type'");
        }
    }

    private Ast.AstStat parseAssignment(Ast.AstExpr initial) {
        if (!isExprLValue(initial)) {
            initial = reportExprError(initial.location, list(initial), "Assigned expression must be a variable or a field");
        }
        ArrayList<Ast.AstExpr> vars = new ArrayList<>();
        vars.add(initial);
        while (lexer.current().type == ',') {
            nextLexeme();
            Ast.AstExpr expr = parsePrimaryExpr(true);
            if (!isExprLValue(expr)) {
                expr = reportExprError(expr.location, list(expr), "Assigned expression must be a variable or a field");
            }
            vars.add(expr);
        }
        expectAndConsume('=', "assignment");
        ArrayList<Ast.AstExpr> values = new ArrayList<>();
        parseExprList(values);
        return new Ast.AstStatAssign(new Location(initial.location, values.get(values.size() - 1).location), vars, values);
    }

    private Ast.AstStat parseCompoundAssignment(Ast.AstExpr initial, Ast.AstExprBinary.Op op) {
        if (!isExprLValue(initial)) {
            initial = reportExprError(initial.location, list(initial), "Assigned expression must be a variable or a field");
        }
        nextLexeme();
        Ast.AstExpr value = parseExpr();
        return new Ast.AstStatCompoundAssign(new Location(initial.location, value.location), op, initial, value);
    }

    private FuncBody parseFunctionBody(boolean hasself, Lexeme matchFunction, String debugname, Name localName, List<Ast.AstAttr> attributes, boolean isConst) {
        Location start = matchFunction.location;
        if (!attributes.isEmpty()) {
            start = attributes.get(0).location;
        }
        Generics generics = parseGenericTypeList(false);
        MatchLexeme matchParen = new MatchLexeme(lexer.current());
        expectAndConsume('(', "function");
        matchRecoveryStopOnToken[')']++;
        ArrayList<Binding> args = new ArrayList<>();
        boolean vararg = false;
        Location varargLocation = new Location();
        Ast.AstTypePack varargAnnotation = null;
        if (lexer.current().type != ')') {
            BindingList parsed = parseBindingList(args, true, false);
            vararg = parsed.vararg;
            varargLocation = parsed.varargLocation;
            varargAnnotation = parsed.varargAnnotation;
        }
        Location argLocation = null;
        if (matchParen.type == '(' && lexer.current().type == ')') {
            argLocation = new Location(matchParen.position, lexer.current().location.end);
        }
        expectMatchAndConsume(')', matchParen, true);
        matchRecoveryStopOnToken[')']--;
        Ast.AstTypePack typelist = parseOptionalReturnType();
        Ast.AstLocal funLocal = null;
        if (localName != null) {
            funLocal = pushLocal(new Binding(localName, null, isConst));
        }
        int localsBegin = saveLocals();
        Function fun = new Function();
        fun.vararg = vararg;
        functionStack.add(fun);
        Ast.AstLocal self = null;
        if (hasself) {
            self = pushLocal(new Binding(new Name(nameSelf, start), null, false));
        }
        ArrayList<Ast.AstLocal> vars = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            vars.add(pushLocal(args.get(i)));
        }
        Ast.AstStatBlock body = parseBlock();
        functionStack.remove(functionStack.size() - 1);
        restoreLocals(localsBegin);
        Location end = lexer.current().location;
        body.hasEnd = expectMatchEndAndConsume(Lexeme.Type.ReservedEnd, new MatchLexeme(matchFunction));
        Ast.AstExprFunction node = new Ast.AstExprFunction(
            new Location(start, end),
            attributes,
            generics.types,
            generics.packs,
            self,
            vars,
            vararg,
            varargLocation,
            body,
            functionStack.size(),
            debugname,
            typelist,
            varargAnnotation,
            argLocation
        );
        return new FuncBody(node, funLocal);
    }

    private void parseExprList(List<Ast.AstExpr> result) {
        result.add(parseExpr());
        while (lexer.current().type == ',') {
            nextLexeme();
            if (lexer.current().type == ')') {
                report(lexer.current().location, "Expected expression after ',' but got ')' instead");
                break;
            }
            result.add(parseExpr());
        }
    }

    private Binding parseBinding(boolean isConst) {
        Name name = parseNameOpt("variable name");
        if (name == null) {
            name = new Name(nameError, lexer.current().location);
        }
        Ast.AstType annotation = parseOptionalType();
        return new Binding(name, annotation, isConst);
    }

    private BindingList parseBindingList(List<Binding> result, boolean allowDot3, boolean isConst) {
        while (true) {
            if (lexer.current().type == Lexeme.Type.Dot3 && allowDot3) {
                Location varargLocation = lexer.current().location;
                nextLexeme();
                Ast.AstTypePack tailAnnotation = null;
                if (lexer.current().type == ':') {
                    nextLexeme();
                    tailAnnotation = parseVariadicArgumentTypePack();
                }
                return new BindingList(true, varargLocation, tailAnnotation);
            }
            result.add(parseBinding(isConst));
            if (lexer.current().type != ',') {
                break;
            }
            nextLexeme();
        }
        return new BindingList(false, new Location(), null);
    }

    private Ast.AstType parseOptionalType() {
        if (lexer.current().type == ':') {
            nextLexeme();
            return parseType();
        }
        return null;
    }

    private Ast.AstTypePack parseTypeList(List<Ast.AstType> result, List<Ast.AstArgumentName> resultNames) {
        while (true) {
            if (shouldParseTypePack()) {
                return parseTypePack();
            }
            if (lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type == ':') {
                while (resultNames.size() < result.size()) {
                    resultNames.add(null);
                }
                resultNames.add(new Ast.AstArgumentName(lexer.current().name, lexer.current().location));
                nextLexeme();
                expectAndConsume(':');
            } else if (!resultNames.isEmpty()) {
                resultNames.add(null);
            }
            result.add(parseType());
            if (lexer.current().type != ',') {
                break;
            }
            nextLexeme();
            if (lexer.current().type == ')') {
                report(lexer.current().location, "Expected type after ',' but got ')' instead");
                break;
            }
        }
        return null;
    }

    private Ast.AstTypePack parseOptionalReturnType() {
        if (lexer.current().type == ':' || lexer.current().type == Lexeme.Type.SkinnyArrow) {
            if (lexer.current().type == Lexeme.Type.SkinnyArrow) {
                report(lexer.current().location, "Function return type annotations are written after ':' instead of '->'");
            }
            nextLexeme();
            int oldRecursionCount = recursionCounter;
            Ast.AstTypePack result = parseReturnType();
            if (lexer.current().type == ',') {
                report(lexer.current().location, "Expected a statement, got ','; did you forget to wrap the list of return types in parentheses?");
                nextLexeme();
            }
            recursionCounter = oldRecursionCount;
            return result;
        }
        return null;
    }

    private static boolean isTypeFollow(int c) {
        return c == '|' || c == '?' || c == '&';
    }

    private Ast.AstTypePack parseReturnType() {
        incrementRecursionCounter("type annotation");
        Lexeme begin = lexer.current();
        if (lexer.current().type != '(') {
            if (shouldParseTypePack()) {
                return parseTypePack();
            }
            Ast.AstType type = parseType();
            return new Ast.AstTypePackExplicit(type.location, new Ast.AstTypeList(listType(type), null));
        }
        nextLexeme();
        matchRecoveryStopOnToken[Lexeme.Type.SkinnyArrow]++;
        ArrayList<Ast.AstType> result = new ArrayList<>();
        ArrayList<Ast.AstArgumentName> resultNames = new ArrayList<>();
        Ast.AstTypePack varargAnnotation = null;
        if (lexer.current().type != ')') {
            varargAnnotation = parseTypeList(result, resultNames);
        }
        Location location = new Location(begin.location, lexer.current().location);
        expectMatchAndConsume(')', new MatchLexeme(begin), true);
        matchRecoveryStopOnToken[Lexeme.Type.SkinnyArrow]--;
        if (lexer.current().type != Lexeme.Type.SkinnyArrow && resultNames.isEmpty()) {
            if (result.size() == 1) {
                Ast.AstType inner;
                if (varargAnnotation == null && isTypeFollow(lexer.current().type)) {
                    inner = new Ast.AstTypeGroup(location, result.get(0));
                } else {
                    inner = result.get(0);
                }
                Ast.AstType returnType = parseTypeSuffix(inner, begin.location);
                return new Ast.AstTypePackExplicit(new Location(location.begin, location.end), new Ast.AstTypeList(listType(returnType), varargAnnotation));
            }
            return new Ast.AstTypePackExplicit(location, new Ast.AstTypeList(result, varargAnnotation));
        }
        Ast.AstType tail = parseFunctionTypeTail(begin, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), result, resultNames, varargAnnotation);
        return new Ast.AstTypePackExplicit(new Location(location, tail.location), new Ast.AstTypeList(listType(tail), null));
    }

    private Ast.AstTableIndexer parseTableIndexer(Ast.AstTableAccess access, Location accessLocation, Lexeme begin) {
        Ast.AstType index = parseType();
        expectMatchAndConsume(']', new MatchLexeme(begin), false);
        expectAndConsume(':', "table field");
        Ast.AstType result = parseType();
        Ast.AstTableIndexer indexer = new Ast.AstTableIndexer();
        indexer.indexType = index;
        indexer.resultType = result;
        indexer.location = new Location(begin.location, result.location);
        indexer.access = access;
        indexer.accessLocation = accessLocation;
        return indexer;
    }

    private Ast.AstType parseTableType(boolean inDeclarationContext) {
        incrementRecursionCounter("type annotation");
        ArrayList<Ast.AstTableProp> props = new ArrayList<>();
        Ast.AstTableIndexer indexer = null;
        Location start = lexer.current().location;
        MatchLexeme matchBrace = new MatchLexeme(lexer.current());
        expectAndConsume('{', "table type");
        while (lexer.current().type != '}') {
            Ast.AstTableAccess access = Ast.AstTableAccess.ReadWrite;
            Location accessLocation = null;
            if (lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type != ':') {
                if ("read".equals(lexer.current().name)) {
                    accessLocation = lexer.current().location;
                    access = Ast.AstTableAccess.Read;
                    lexer.next();
                } else if ("write".equals(lexer.current().name)) {
                    accessLocation = lexer.current().location;
                    access = Ast.AstTableAccess.Write;
                    lexer.next();
                }
            }
            if (lexer.current().type == '[') {
                Lexeme begin = lexer.current();
                nextLexeme();
                if ((lexer.current().type == Lexeme.Type.RawString || lexer.current().type == Lexeme.Type.QuotedString) && lexer.lookahead().type == ']') {
                    String chars = parseCharArray();
                    expectMatchAndConsume(']', new MatchLexeme(begin), false);
                    expectAndConsume(':', "table field");
                    Ast.AstType propType = parseType();
                    if (chars != null && chars.indexOf('\0') < 0) {
                        Ast.AstTableProp prop = new Ast.AstTableProp();
                        prop.name = names.getOrAdd(chars);
                        prop.location = begin.location;
                        prop.type = propType;
                        prop.access = access;
                        prop.accessLocation = accessLocation;
                        props.add(prop);
                    } else {
                        report(begin.location, "String literal contains malformed escape sequence or \\0");
                    }
                } else if (indexer != null) {
                    Ast.AstTableIndexer bad = parseTableIndexer(access, accessLocation, begin);
                    report(bad.location, "Cannot have more than one table indexer");
                } else {
                    indexer = parseTableIndexer(access, accessLocation, begin);
                }
            } else if (props.isEmpty() && indexer == null && !(lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type == ':')) {
                Ast.AstType propType = parseType();
                Location nullTypeLocation = new Location(start.begin, 0);
                Ast.AstType index = new Ast.AstTypeReference(nullTypeLocation, null, false, nameNumber, null, nullTypeLocation, false, new ArrayList<>(), null);
                indexer = new Ast.AstTableIndexer();
                indexer.indexType = index;
                indexer.resultType = propType;
                indexer.location = propType.location;
                indexer.access = access;
                indexer.accessLocation = accessLocation;
                break;
            } else {
                Name name = parseNameOpt("table field");
                if (name == null) {
                    break;
                }
                expectAndConsume(':', "table field");
                Ast.AstType propType = parseType(inDeclarationContext);
                Ast.AstTableProp prop = new Ast.AstTableProp();
                prop.name = name.name;
                prop.location = name.location;
                prop.type = propType;
                prop.access = access;
                prop.accessLocation = accessLocation;
                props.add(prop);
            }
            if (lexer.current().type == ',' || lexer.current().type == ';') {
                nextLexeme();
            } else if (lexer.current().type != '}') {
                break;
            }
        }
        Location end = lexer.current().location;
        if (!expectMatchAndConsume('}', matchBrace, true)) {
            end = lexer.previousLocation();
        }
        return new Ast.AstTypeTable(new Location(start, end), props, indexer, false);
    }

    private TypeOrPack parseFunctionType(boolean allowPack, List<Ast.AstAttr> attributes) {
        incrementRecursionCounter("type annotation");
        boolean forceFunctionType = lexer.current().type == '<';
        Lexeme begin = lexer.current();
        Generics generics = parseGenericTypeList(false);
        Lexeme parameterStart = lexer.current();
        expectAndConsume('(', "function parameters");
        matchRecoveryStopOnToken[Lexeme.Type.SkinnyArrow]++;
        ArrayList<Ast.AstType> params = new ArrayList<>();
        ArrayList<Ast.AstArgumentName> namesList = new ArrayList<>();
        Ast.AstTypePack varargAnnotation = null;
        if (lexer.current().type != ')') {
            varargAnnotation = parseTypeList(params, namesList);
        }
        Location closeArgsLocation = lexer.current().location;
        expectMatchAndConsume(')', new MatchLexeme(parameterStart), true);
        matchRecoveryStopOnToken[Lexeme.Type.SkinnyArrow]--;
        if (!namesList.isEmpty()) {
            forceFunctionType = true;
        }
        boolean returnTypeIntroducer = lexer.current().type == Lexeme.Type.SkinnyArrow || lexer.current().type == ':';
        if (params.size() == 1 && varargAnnotation == null && !forceFunctionType && !returnTypeIntroducer) {
            if (allowPack) {
                return new TypeOrPack(null, new Ast.AstTypePackExplicit(begin.location, new Ast.AstTypeList(params, null)));
            }
            return new TypeOrPack(new Ast.AstTypeGroup(new Location(parameterStart.location, closeArgsLocation), params.get(0)), null);
        }
        if (!forceFunctionType && !returnTypeIntroducer && allowPack) {
            return new TypeOrPack(null, new Ast.AstTypePackExplicit(begin.location, new Ast.AstTypeList(params, varargAnnotation)));
        }
        Ast.AstType node = parseFunctionTypeTail(begin, attributes, generics.types, generics.packs, params, namesList, varargAnnotation);
        return new TypeOrPack(node, null);
    }

    private Ast.AstType parseFunctionTypeTail(
        Lexeme begin,
        List<Ast.AstAttr> attributes,
        List<Ast.AstGenericType> generics,
        List<Ast.AstGenericTypePack> genericPacks,
        List<Ast.AstType> params,
        List<Ast.AstArgumentName> paramNames,
        Ast.AstTypePack varargAnnotation
    ) {
        incrementRecursionCounter("type annotation");
        if (lexer.current().type == ':') {
            report(lexer.current().location, "Return types in function type annotations are written after '->' instead of ':'");
            lexer.next();
        } else if (lexer.current().type != Lexeme.Type.SkinnyArrow && generics.isEmpty() && genericPacks.isEmpty() && params.isEmpty()) {
            report(new Location(begin.location, lexer.previousLocation()), "Expected '->' after '()' when parsing function type; did you mean 'nil'?");
            return new Ast.AstTypeReference(begin.location, null, false, nameNil, null, begin.location, false, new ArrayList<>(), null);
        } else {
            expectAndConsume(Lexeme.Type.SkinnyArrow, "function type");
        }
        Ast.AstTypePack returnType = parseReturnType();
        return new Ast.AstTypeFunction(
            new Location(begin.location, returnType.location),
            attributes,
            generics,
            genericPacks,
            new Ast.AstTypeList(params, varargAnnotation),
            paramNames,
            returnType
        );
    }

    private Ast.AstType parseTypeSuffix(Ast.AstType type, Location begin) {
        ArrayList<Ast.AstType> parts = new ArrayList<>();
        if (type != null) {
            parts.add(type);
        }
        incrementRecursionCounter("type annotation");
        boolean isUnion = false;
        boolean isIntersection = false;
        int optionalCount = 0;
        Location location = begin.copy();
        while (true) {
            int c = lexer.current().type;
            if (c == '|') {
                nextLexeme();
                int oldRecursionCount = recursionCounter;
                parts.add(parseSimpleType(false, false).type);
                recursionCounter = oldRecursionCount;
                isUnion = true;
            } else if (c == '?') {
                Location loc = lexer.current().location;
                nextLexeme();
                parts.add(new Ast.AstTypeOptional(loc));
                optionalCount++;
                isUnion = true;
            } else if (c == '&') {
                nextLexeme();
                int oldRecursionCount = recursionCounter;
                parts.add(parseSimpleType(false, false).type);
                recursionCounter = oldRecursionCount;
                isIntersection = true;
            } else if (c == Lexeme.Type.Dot3) {
                report(lexer.current().location, "Unexpected '...' after type annotation");
                nextLexeme();
            } else {
                break;
            }
            if (parts.size() > LUAU_TYPE_LENGTH_LIMIT + optionalCount) {
                ParseError.raise(parts.get(parts.size() - 1).location, "Exceeded allowed type length; simplify your type annotation to make the code compile");
            }
        }
        if (parts.size() == 1 && !isUnion && !isIntersection) {
            return parts.get(0);
        }
        if (isUnion && isIntersection) {
            return reportTypeError(new Location(begin, parts.get(parts.size() - 1).location), parts, "Mixing union and intersection types is not allowed; consider wrapping in parentheses.");
        }
        location.end = parts.get(parts.size() - 1).location.end.copy();
        if (isUnion) {
            return new Ast.AstTypeUnion(location, parts);
        }
        if (isIntersection) {
            return new Ast.AstTypeIntersection(location, parts);
        }
        ParseError.raise(begin, "Composite type was not an intersection or union.");
        return null;
    }

    private TypeOrPack parseSimpleTypeOrPack() {
        int oldRecursionCount = recursionCounter;
        Location begin = lexer.current().location;
        TypeOrPack parsed = parseSimpleType(true, false);
        if (parsed.typePack != null) {
            return new TypeOrPack(null, parsed.typePack);
        }
        recursionCounter = oldRecursionCount;
        return new TypeOrPack(parseTypeSuffix(parsed.type, begin), null);
    }

    private Ast.AstType parseType() {
        return parseType(false);
    }

    private Ast.AstType parseType(boolean inDeclarationContext) {
        int oldRecursionCount = recursionCounter;
        Location begin = lexer.current().location;
        Ast.AstType type = null;
        int c = lexer.current().type;
        if (c != '|' && c != '&') {
            type = parseSimpleType(false, inDeclarationContext).type;
            recursionCounter = oldRecursionCount;
        }
        Ast.AstType typeWithSuffix = parseTypeSuffix(type, begin);
        recursionCounter = oldRecursionCount;
        return typeWithSuffix;
    }

    private TypeOrPack parseSimpleType(boolean allowPack, boolean inDeclarationContext) {
        incrementRecursionCounter("type annotation");
        Location start = lexer.current().location;
        if (lexer.current().type == Lexeme.Type.Attribute || lexer.current().type == Lexeme.Type.AttributeOpen) {
            if (!inDeclarationContext) {
                return new TypeOrPack(reportTypeError(start, new ArrayList<>(), "attributes are not allowed in declaration context"), null);
            }
            List<Ast.AstAttr> attributes = parseAttributes();
            return parseFunctionType(allowPack, attributes);
        }
        if (lexer.current().type == Lexeme.Type.ReservedNil) {
            nextLexeme();
            return new TypeOrPack(new Ast.AstTypeReference(start, null, false, nameNil, null, start, false, new ArrayList<>(), null), null);
        }
        if (lexer.current().type == Lexeme.Type.ReservedTrue) {
            nextLexeme();
            return new TypeOrPack(new Ast.AstTypeSingletonBool(start, true), null);
        }
        if (lexer.current().type == Lexeme.Type.ReservedFalse) {
            nextLexeme();
            return new TypeOrPack(new Ast.AstTypeSingletonBool(start, false), null);
        }
        if (lexer.current().type == Lexeme.Type.RawString || lexer.current().type == Lexeme.Type.QuotedString) {
            String value = parseCharArray();
            if (value != null) {
                return new TypeOrPack(new Ast.AstTypeSingletonString(start, value), null);
            }
            return new TypeOrPack(reportTypeError(start, new ArrayList<>(), "String literal contains malformed escape sequence"), null);
        }
        if (lexer.current().type == Lexeme.Type.InterpStringBegin || lexer.current().type == Lexeme.Type.InterpStringSimple) {
            parseInterpString();
            return new TypeOrPack(reportTypeError(start, new ArrayList<>(), "Interpolated string literals cannot be used as types"), null);
        }
        if (lexer.current().type == Lexeme.Type.BrokenString) {
            nextLexeme();
            return new TypeOrPack(reportTypeError(start, new ArrayList<>(), "Malformed string; did you forget to finish it?"), null);
        }
        if (lexer.current().type == Lexeme.Type.Name) {
            String prefix = null;
            boolean hasPrefix = false;
            Location prefixLocation = null;
            Ast.AstLocal prefixLocal = null;
            Name name = parseName("type name");
            if (lexer.current().type == '.') {
                Position prefixPoint = lexer.current().location.begin.copy();
                nextLexeme();
                prefix = name.name;
                hasPrefix = true;
                prefixLocation = name.location;
                prefixLocal = localMap.get(name.name);
                name = parseIndexName("field name", prefixPoint);
            } else if (lexer.current().type == Lexeme.Type.Dot3) {
                report(lexer.current().location, "Unexpected '...' after type name; type pack is not allowed in this context");
                nextLexeme();
            } else if ("typeof".equals(name.name)) {
                Lexeme typeofBegin = lexer.current();
                expectAndConsume('(', "typeof type");
                Ast.AstExpr expr = parseExpr();
                Location end = lexer.current().location;
                expectMatchAndConsume(')', new MatchLexeme(typeofBegin), false);
                return new TypeOrPack(new Ast.AstTypeTypeof(new Location(start, end), expr), null);
            }
            boolean hasParameters = false;
            List<Ast.AstTypeOrPack> parameters = new ArrayList<>();
            if (lexer.current().type == '<') {
                hasParameters = true;
                parameters = parseTypeParams();
            }
            Location end = lexer.previousLocation();
            return new TypeOrPack(
                new Ast.AstTypeReference(new Location(start, end), prefix, hasPrefix, name.name, prefixLocation, name.location, hasParameters, parameters, prefixLocal),
                null
            );
        }
        if (lexer.current().type == '{') {
            return new TypeOrPack(parseTableType(inDeclarationContext), null);
        }
        if (lexer.current().type == '(' || lexer.current().type == '<') {
            return parseFunctionType(allowPack, new ArrayList<>());
        }
        if (lexer.current().type == Lexeme.Type.ReservedFunction) {
            nextLexeme();
            return new TypeOrPack(
                reportTypeError(
                    start,
                    new ArrayList<>(),
                    "Using 'function' as a type annotation is not supported, consider replacing with a function type annotation e.g. '(...any) -> ...any'"
                ),
                null
            );
        }
        Location astErrorLocation = new Location(lexer.previousLocation().end, start.begin);
        Location parseErrorLocation = new Location(lexer.previousLocation().end, start.end);
        return new TypeOrPack(reportMissingTypeError(parseErrorLocation, astErrorLocation, "Expected type, got %s", lexer.current().toString()), null);
    }

    private Ast.AstTypePack parseVariadicArgumentTypePack() {
        if (lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type == Lexeme.Type.Dot3) {
            Name name = parseName("generic name");
            Location end = lexer.current().location;
            expectAndConsume(Lexeme.Type.Dot3, "generic type pack annotation");
            return new Ast.AstTypePackGeneric(new Location(name.location, end), name.name);
        }
        Ast.AstType variadicAnnotation = parseType();
        return new Ast.AstTypePackVariadic(variadicAnnotation.location, variadicAnnotation);
    }

    private Ast.AstTypePack parseTypePack() {
        if (lexer.current().type == Lexeme.Type.Dot3) {
            Location start = lexer.current().location;
            nextLexeme();
            Ast.AstType varargTy = parseType();
            return new Ast.AstTypePackVariadic(new Location(start, varargTy.location), varargTy);
        }
        if (lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type == Lexeme.Type.Dot3) {
            Name name = parseName("generic name");
            Location end = lexer.current().location;
            expectAndConsume(Lexeme.Type.Dot3, "generic type pack annotation");
            return new Ast.AstTypePackGeneric(new Location(name.location, end), name.name);
        }
        throw new IllegalStateException();
    }

    private static boolean shouldParseTypePack(Lexer lexer) {
        if (lexer.current().type == Lexeme.Type.Dot3) {
            return true;
        }
        return lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type == Lexeme.Type.Dot3;
    }

    private boolean shouldParseTypePack() {
        return shouldParseTypePack(lexer);
    }

    private Ast.AstExprUnary.Op parseUnaryOp(Lexeme lexeme) {
        if (lexeme.type == Lexeme.Type.ReservedNot) {
            return Ast.AstExprUnary.Op.Not;
        }
        if (lexeme.type == '-') {
            return Ast.AstExprUnary.Op.Minus;
        }
        if (lexeme.type == '#') {
            return Ast.AstExprUnary.Op.Len;
        }
        return null;
    }

    private Ast.AstExprBinary.Op parseBinaryOp(Lexeme lexeme) {
        if (lexeme.type == '+') return Ast.AstExprBinary.Op.Add;
        if (lexeme.type == '-') return Ast.AstExprBinary.Op.Sub;
        if (lexeme.type == '*') return Ast.AstExprBinary.Op.Mul;
        if (lexeme.type == '/') return Ast.AstExprBinary.Op.Div;
        if (lexeme.type == Lexeme.Type.FloorDiv) return Ast.AstExprBinary.Op.FloorDiv;
        if (lexeme.type == '%') return Ast.AstExprBinary.Op.Mod;
        if (lexeme.type == '^') return Ast.AstExprBinary.Op.Pow;
        if (lexeme.type == Lexeme.Type.Dot2) return Ast.AstExprBinary.Op.Concat;
        if (lexeme.type == Lexeme.Type.NotEqual) return Ast.AstExprBinary.Op.CompareNe;
        if (lexeme.type == Lexeme.Type.Equal) return Ast.AstExprBinary.Op.CompareEq;
        if (lexeme.type == '<') return Ast.AstExprBinary.Op.CompareLt;
        if (lexeme.type == Lexeme.Type.LessEqual) return Ast.AstExprBinary.Op.CompareLe;
        if (lexeme.type == '>') return Ast.AstExprBinary.Op.CompareGt;
        if (lexeme.type == Lexeme.Type.GreaterEqual) return Ast.AstExprBinary.Op.CompareGe;
        if (lexeme.type == Lexeme.Type.ReservedAnd) return Ast.AstExprBinary.Op.And;
        if (lexeme.type == Lexeme.Type.ReservedOr) return Ast.AstExprBinary.Op.Or;
        return null;
    }

    private Ast.AstExprBinary.Op parseCompoundOp(Lexeme lexeme) {
        if (lexeme.type == Lexeme.Type.AddAssign) return Ast.AstExprBinary.Op.Add;
        if (lexeme.type == Lexeme.Type.SubAssign) return Ast.AstExprBinary.Op.Sub;
        if (lexeme.type == Lexeme.Type.MulAssign) return Ast.AstExprBinary.Op.Mul;
        if (lexeme.type == Lexeme.Type.DivAssign) return Ast.AstExprBinary.Op.Div;
        if (lexeme.type == Lexeme.Type.FloorDivAssign) return Ast.AstExprBinary.Op.FloorDiv;
        if (lexeme.type == Lexeme.Type.ModAssign) return Ast.AstExprBinary.Op.Mod;
        if (lexeme.type == Lexeme.Type.PowAssign) return Ast.AstExprBinary.Op.Pow;
        if (lexeme.type == Lexeme.Type.ConcatAssign) return Ast.AstExprBinary.Op.Concat;
        return null;
    }

    private Ast.AstExprUnary.Op checkUnaryConfusables() {
        if (lexer.current().type != '!') {
            return null;
        }
        report(lexer.current().location, "Unexpected '!'; did you mean 'not'?");
        return Ast.AstExprUnary.Op.Not;
    }

    private Ast.AstExprBinary.Op checkBinaryConfusables(int limit) {
        Lexeme curr = lexer.current();
        if (curr.type != '&' && curr.type != '|' && curr.type != '!') {
            return null;
        }
        Location start = curr.location;
        Lexeme next = lexer.lookahead();
        if (curr.type == '&' && next.type == '&' && curr.location.end.equals(next.location.begin) && BINARY_PRIORITY[Ast.AstExprBinary.Op.And.ordinal()][0] > limit) {
            nextLexeme();
            report(new Location(start, next.location), "Unexpected '&&'; did you mean 'and'?");
            return Ast.AstExprBinary.Op.And;
        }
        if (curr.type == '|' && next.type == '|' && curr.location.end.equals(next.location.begin) && BINARY_PRIORITY[Ast.AstExprBinary.Op.Or.ordinal()][0] > limit) {
            nextLexeme();
            report(new Location(start, next.location), "Unexpected '||'; did you mean 'or'?");
            return Ast.AstExprBinary.Op.Or;
        }
        if (curr.type == '!' && next.type == '=' && curr.location.end.equals(next.location.begin) && BINARY_PRIORITY[Ast.AstExprBinary.Op.CompareNe.ordinal()][0] > limit) {
            nextLexeme();
            report(new Location(start, next.location), "Unexpected '!='; did you mean '~='?");
            return Ast.AstExprBinary.Op.CompareNe;
        }
        return null;
    }

    private Ast.AstExpr parseExpr() {
        return parseExpr(0);
    }

    private Ast.AstExpr parseExpr(int limit) {
        int oldRecursionCount = recursionCounter;
        incrementRecursionCounter("expression");
        int unaryPriority = 8;
        Location start = lexer.current().location;
        Ast.AstExpr expr;
        Ast.AstExprUnary.Op uop = parseUnaryOp(lexer.current());
        if (uop == null) {
            uop = checkUnaryConfusables();
        }
        if (uop != null) {
            nextLexeme();
            Ast.AstExpr subexpr = parseExpr(unaryPriority);
            expr = new Ast.AstExprUnary(new Location(start, subexpr.location), uop, subexpr);
        } else {
            expr = parseAssertionExpr();
        }
        Ast.AstExprBinary.Op op = parseBinaryOp(lexer.current());
        if (op == null) {
            op = checkBinaryConfusables(limit);
        }
        while (op != null && BINARY_PRIORITY[op.ordinal()][0] > limit) {
            nextLexeme();
            Ast.AstExpr next = parseExpr(BINARY_PRIORITY[op.ordinal()][1]);
            expr = new Ast.AstExprBinary(new Location(start, next.location), op, expr, next);
            op = parseBinaryOp(lexer.current());
            if (op == null) {
                op = checkBinaryConfusables(limit);
            }
            incrementRecursionCounter("expression");
        }
        recursionCounter = oldRecursionCount;
        return expr;
    }

    private Ast.AstExpr parseNameExpr(String context) {
        Name name = parseNameOpt(context);
        if (name == null) {
            return new Ast.AstExprError(lexer.current().location, new ArrayList<>(), parseErrors.isEmpty() ? 0 : parseErrors.size() - 1);
        }
        Ast.AstLocal value = localMap.get(name.name);
        if (value != null) {
            if (value.functionDepth < typeFunctionDepth) {
                return reportExprError(lexer.current().location, new ArrayList<>(), "Type function cannot reference outer local '%s'", value.name);
            }
            return new Ast.AstExprLocal(name.location, value, value.functionDepth != functionStack.size() - 1);
        }
        return new Ast.AstExprGlobal(name.location, name.name);
    }

    private Ast.AstExpr parsePrefixExpr() {
        if (lexer.current().type == '(') {
            Position start = lexer.current().location.begin.copy();
            MatchLexeme matchParen = new MatchLexeme(lexer.current());
            nextLexeme();
            Ast.AstExpr expr = parseExpr();
            Position end = lexer.current().location.end.copy();
            if (lexer.current().type != ')') {
                String suggestion = lexer.current().type == '=' ? "; did you mean to use '{' when defining a table?" : null;
                expectMatchAndConsumeFail(')', matchParen, suggestion);
                end = lexer.previousLocation().end.copy();
            } else {
                nextLexeme();
            }
            return new Ast.AstExprGroup(new Location(start, end), expr);
        }
        return parseNameExpr("expression");
    }

    private Ast.AstExpr parsePrimaryExpr(boolean asStatement) {
        Position start = lexer.current().location.begin.copy();
        Ast.AstExpr expr = parsePrefixExpr();
        int oldRecursionCount = recursionCounter;
        while (true) {
            if (lexer.current().type == '.') {
                Position opPosition = lexer.current().location.begin.copy();
                nextLexeme();
                Name index = parseIndexName(null, opPosition);
                expr = new Ast.AstExprIndexName(new Location(start, index.location.end), expr, index.name, index.location, opPosition, '.');
            } else if (lexer.current().type == '[') {
                expr = parseIndexExpr(start, expr);
            } else if (lexer.current().type == ':') {
                expr = parseMethodCall(start, expr);
            } else if (lexer.current().type == '(') {
                if (!asStatement && expr.location.end.line != lexer.current().location.begin.line) {
                    reportAmbiguousCallError();
                    break;
                }
                expr = parseFunctionArgs(expr, false);
            } else if (lexer.current().type == '{' || lexer.current().type == Lexeme.Type.RawString || lexer.current().type == Lexeme.Type.QuotedString) {
                expr = parseFunctionArgs(expr, false);
            } else if (lexer.current().type == '<' && lexer.lookahead().type == '<') {
                expr = parseExplicitTypeInstantiationExpr(start, expr);
            } else {
                break;
            }
            incrementRecursionCounter("expression");
        }
        recursionCounter = oldRecursionCount;
        return expr;
    }

    private Ast.AstExpr parseIndexExpr(Position start, Ast.AstExpr expr) {
        MatchLexeme matchBracket = new MatchLexeme(lexer.current());
        nextLexeme();
        Ast.AstExpr index = parseExpr();
        Position end = lexer.current().location.end.copy();
        expectMatchAndConsume(']', matchBracket, false);
        return new Ast.AstExprIndexExpr(new Location(start, end), expr, index);
    }

    private Ast.AstExpr parseMethodCall(Position start, Ast.AstExpr expr) {
        Position opPosition = lexer.current().location.begin.copy();
        nextLexeme();
        Name index = parseIndexName("method name", opPosition);
        Ast.AstExpr func = new Ast.AstExprIndexName(new Location(start, index.location.end), expr, index.name, index.location, opPosition, ':');
        List<Ast.AstTypeOrPack> typeArguments = new ArrayList<>();
        if (lexer.current().type == '<' && lexer.lookahead().type == '<') {
            typeArguments = parseTypeInstantiationExpr(null);
        }
        expr = parseFunctionArgs(func, true);
        if (expr instanceof Ast.AstExprCall call && !typeArguments.isEmpty()) {
            call.typeArguments = typeArguments;
        }
        return expr;
    }

    private Ast.AstExpr parseAssertionExpr() {
        Location start = lexer.current().location;
        Ast.AstExpr expr = parseSimpleExpr();
        if (lexer.current().type == Lexeme.Type.DoubleColon) {
            nextLexeme();
            Ast.AstType annotation = parseType();
            return new Ast.AstExprTypeAssertion(new Location(start, annotation.location), expr, annotation);
        }
        return expr;
    }

    private Ast.AstExpr parseAttributedFunction(Location start) {
        List<Ast.AstAttr> attributes = parseAttributes();
        if (lexer.current().type != Lexeme.Type.ReservedFunction) {
            return reportExprError(start, new ArrayList<>(), "Expected 'function' declaration after attribute, but got %s instead", lexer.current().toString());
        }
        Lexeme matchFunction = lexer.current();
        nextLexeme();
        return parseFunctionBody(false, matchFunction, null, null, attributes, false).func;
    }

    private Ast.AstExpr parseSimpleExpr() {
        Location start = lexer.current().location;
        if (lexer.current().type == Lexeme.Type.Attribute || lexer.current().type == Lexeme.Type.AttributeOpen) {
            return parseAttributedFunction(start);
        }
        if (lexer.current().type == Lexeme.Type.ReservedNil) {
            nextLexeme();
            return new Ast.AstExprConstantNil(start);
        }
        if (lexer.current().type == Lexeme.Type.ReservedTrue) {
            nextLexeme();
            return new Ast.AstExprConstantBool(start, true);
        }
        if (lexer.current().type == Lexeme.Type.ReservedFalse) {
            nextLexeme();
            return new Ast.AstExprConstantBool(start, false);
        }
        if (lexer.current().type == Lexeme.Type.ReservedFunction) {
            Lexeme matchFunction = lexer.current();
            nextLexeme();
            return parseFunctionBody(false, matchFunction, null, null, new ArrayList<>(), false).func;
        }
        if (lexer.current().type == Lexeme.Type.Number) {
            return parseNumber();
        }
        if (lexer.current().type == Lexeme.Type.RawString || lexer.current().type == Lexeme.Type.QuotedString || lexer.current().type == Lexeme.Type.InterpStringSimple) {
            return parseString();
        }
        if (lexer.current().type == Lexeme.Type.InterpStringBegin) {
            return parseInterpString();
        }
        if (lexer.current().type == Lexeme.Type.BrokenString) {
            nextLexeme();
            return reportExprError(start, new ArrayList<>(), "Malformed string; did you forget to finish it?");
        }
        if (lexer.current().type == Lexeme.Type.BrokenInterpDoubleBrace) {
            nextLexeme();
            return reportExprError(start, new ArrayList<>(), "Double braces are not permitted within interpolated strings; did you mean '\\{'?");
        }
        if (lexer.current().type == Lexeme.Type.Dot3) {
            if (functionStack.get(functionStack.size() - 1).vararg) {
                nextLexeme();
                return new Ast.AstExprVarargs(start);
            }
            nextLexeme();
            return reportExprError(start, new ArrayList<>(), "Cannot use '...' outside of a vararg function");
        }
        if (lexer.current().type == '{') {
            return parseTableConstructor();
        }
        if (lexer.current().type == Lexeme.Type.ReservedIf) {
            return parseIfElseExpr();
        }
        return parsePrimaryExpr(false);
    }

    private CallList parseCallList() {
        if (lexer.current().type == '(') {
            Position argStart = lexer.current().location.end.copy();
            MatchLexeme matchParen = new MatchLexeme(lexer.current());
            nextLexeme();
            ArrayList<Ast.AstExpr> args = new ArrayList<>();
            if (lexer.current().type != ')') {
                parseExprList(args);
            }
            Position argEnd = lexer.current().location.end.copy();
            expectMatchAndConsume(')', matchParen, false);
            return new CallList(args, new Location(argStart, argEnd));
        }
        if (lexer.current().type == '{') {
            Position argStart = lexer.current().location.end.copy();
            Ast.AstExpr expr = parseTableConstructor();
            Position argEnd = lexer.previousLocation().end.copy();
            return new CallList(list(expr), new Location(argStart, argEnd));
        }
        Location argLocation = lexer.current().location;
        Ast.AstExpr expr = parseString();
        return new CallList(list(expr), argLocation);
    }

    private Ast.AstExpr parseFunctionArgs(Ast.AstExpr func, boolean self) {
        if (lexer.current().type == '(') {
            Position argStart = lexer.current().location.end.copy();
            if (func.location.end.line != lexer.current().location.begin.line) {
                reportAmbiguousCallError();
            }
            MatchLexeme matchParen = new MatchLexeme(lexer.current());
            nextLexeme();
            ArrayList<Ast.AstExpr> args = new ArrayList<>();
            if (lexer.current().type != ')') {
                parseExprList(args);
            }
            Location end = lexer.current().location;
            Position argEnd = end.end.copy();
            expectMatchAndConsume(')', matchParen, false);
            return new Ast.AstExprCall(new Location(func.location, end), func, args, self, new ArrayList<>(), new Location(argStart, argEnd));
        }
        if (lexer.current().type == '{') {
            Position argStart = lexer.current().location.end.copy();
            Ast.AstExpr expr = parseTableConstructor();
            Position argEnd = lexer.previousLocation().end.copy();
            return new Ast.AstExprCall(new Location(func.location, expr.location), func, list(expr), self, new ArrayList<>(), new Location(argStart, argEnd));
        }
        if (lexer.current().type == Lexeme.Type.RawString || lexer.current().type == Lexeme.Type.QuotedString) {
            Location argLocation = lexer.current().location;
            Ast.AstExpr expr = parseString();
            return new Ast.AstExprCall(new Location(func.location, expr.location), func, list(expr), self, new ArrayList<>(), argLocation);
        }
        return reportFunctionArgsError(func, self);
    }

    private Ast.AstExpr reportFunctionArgsError(Ast.AstExpr func, boolean self) {
        if (self && lexer.current().location.begin.line != func.location.end.line) {
            return reportExprError(func.location, list(func), "Expected function call arguments after '('");
        }
        return reportExprError(
            new Location(func.location.begin, lexer.current().location.begin),
            list(func),
            "Expected '(', '{' or <string> when parsing function call, got %s",
            lexer.current().toString()
        );
    }

    private void reportAmbiguousCallError() {
        report(
            lexer.current().location,
            "Ambiguous syntax: this looks like an argument list for a function call, but could also be a start of new statement; use ';' to separate statements"
        );
    }

    private Ast.AstExpr parseTableConstructor() {
        ArrayList<Ast.AstExprTable.Item> items = new ArrayList<>();
        Location start = lexer.current().location;
        MatchLexeme matchBrace = new MatchLexeme(lexer.current());
        expectAndConsume('{', "table literal");
        while (lexer.current().type != '}') {
            if (lexer.current().type == '[') {
                MatchLexeme matchLocationBracket = new MatchLexeme(lexer.current());
                nextLexeme();
                Ast.AstExpr key = parseExpr();
                expectMatchAndConsume(']', matchLocationBracket, false);
                expectAndConsume('=', "table field");
                Ast.AstExpr value = parseExpr();
                items.add(new Ast.AstExprTable.Item(Ast.AstExprTable.Item.Kind.General, key, value));
            } else if (lexer.current().type == Lexeme.Type.Name && lexer.lookahead().type == '=') {
                Name name = parseName("table field");
                expectAndConsume('=', "table field");
                Ast.AstExpr key = new Ast.AstExprConstantString(name.location, name.name, Ast.AstExprConstantString.QuoteStyle.Unquoted);
                Ast.AstExpr value = parseExpr();
                if (value instanceof Ast.AstExprFunction func) {
                    func.debugname = name.name;
                }
                items.add(new Ast.AstExprTable.Item(Ast.AstExprTable.Item.Kind.Record, key, value));
            } else {
                Ast.AstExpr expr = parseExpr();
                items.add(new Ast.AstExprTable.Item(Ast.AstExprTable.Item.Kind.List, null, expr));
            }
            if (lexer.current().type == ',' || lexer.current().type == ';') {
                nextLexeme();
            } else if (lexer.current().type == '[' || lexer.current().type == Lexeme.Type.Name) {
                report(lexer.current().location, "Expected ',' after table constructor element");
            } else if (lexer.current().type != '}') {
                break;
            }
        }
        Location end = lexer.current().location;
        if (!expectMatchAndConsume('}', matchBrace, false)) {
            end = lexer.previousLocation();
        }
        return new Ast.AstExprTable(new Location(start, end), items);
    }

    private Ast.AstExpr parseIfElseExpr() {
        Location start = lexer.current().location;
        nextLexeme();
        Ast.AstExpr condition = parseExpr();
        boolean hasThen = expectAndConsume(Lexeme.Type.ReservedThen, "if then else expression");
        Ast.AstExpr trueExpr = parseExpr();
        boolean[] hasElse = new boolean[1];
        boolean[] isElseIf = new boolean[1];
        Ast.AstExpr falseExpr = parseIfElseExprTail(hasElse, isElseIf);
        return new Ast.AstExprIfElse(new Location(start, falseExpr.location), condition, hasThen, trueExpr, hasElse[0], falseExpr);
    }

    private Ast.AstExpr parseIfElseExprTail(boolean[] hasElse, boolean[] isElseIf) {
        if (lexer.current().type == Lexeme.Type.ReservedElseif) {
            int oldRecursionCount = recursionCounter;
            incrementRecursionCounter("expression");
            hasElse[0] = true;
            Ast.AstExpr falseExpr = parseIfElseExpr();
            recursionCounter = oldRecursionCount;
            isElseIf[0] = true;
            return falseExpr;
        }
        hasElse[0] = expectAndConsume(Lexeme.Type.ReservedElse, "if then else expression");
        return parseExpr();
    }

    private Name parseNameOpt(String context) {
        if (lexer.current().type != Lexeme.Type.Name) {
            reportNameError(context);
            return null;
        }
        Name result = new Name(lexer.current().name, lexer.current().location);
        nextLexeme();
        return result;
    }

    private Name parseName(String context) {
        Name name = parseNameOpt(context);
        if (name != null) {
            return name;
        }
        Location location = lexer.current().location.copy();
        location.end = location.begin.copy();
        return new Name(nameError, location);
    }

    private Name parseIndexName(String context, Position previous) {
        Name name = parseNameOpt(context);
        if (name != null) {
            return name;
        }
        if (lexer.current().type >= Lexeme.Type.Reserved_BEGIN && lexer.current().type < Lexeme.Type.Reserved_END
            && lexer.current().location.begin.line == previous.line) {
            Name result = new Name(lexer.current().name, lexer.current().location);
            nextLexeme();
            return result;
        }
        Location location = lexer.current().location.copy();
        location.end = location.begin.copy();
        return new Name(nameError, location);
    }

    private Generics parseGenericTypeList(boolean withDefaultValues) {
        ArrayList<Ast.AstGenericType> genericTypes = new ArrayList<>();
        ArrayList<Ast.AstGenericTypePack> genericPacks = new ArrayList<>();
        if (lexer.current().type == '<') {
            Lexeme begin = lexer.current();
            nextLexeme();
            boolean seenPack = false;
            boolean seenDefault = false;
            while (true) {
                Location nameLocation = lexer.current().location;
                String name = parseName(null).name;
                if (lexer.current().type == Lexeme.Type.Dot3 || seenPack) {
                    seenPack = true;
                    if (lexer.current().type != Lexeme.Type.Dot3) {
                        report(lexer.current().location, "Generic types come before generic type packs");
                    } else {
                        nextLexeme();
                    }
                    if (withDefaultValues && lexer.current().type == '=') {
                        seenDefault = true;
                        nextLexeme();
                        Ast.AstTypePack typePack;
                        if (shouldParseTypePack()) {
                            typePack = parseTypePack();
                        } else {
                            TypeOrPack parsed = parseSimpleTypeOrPack();
                            if (parsed.type != null) {
                                report(parsed.type.location, "Expected type pack after '=', got type");
                            }
                            typePack = parsed.typePack;
                        }
                        genericPacks.add(new Ast.AstGenericTypePack(nameLocation, name, typePack));
                    } else {
                        if (seenDefault) {
                            report(lexer.current().location, "Expected default type pack after type pack name");
                        }
                        genericPacks.add(new Ast.AstGenericTypePack(nameLocation, name, null));
                    }
                } else if (withDefaultValues && lexer.current().type == '=') {
                    seenDefault = true;
                    nextLexeme();
                    Ast.AstType defaultType = parseType();
                    genericTypes.add(new Ast.AstGenericType(nameLocation, name, defaultType));
                } else {
                    if (seenDefault) {
                        report(lexer.current().location, "Expected default type after type name");
                    }
                    genericTypes.add(new Ast.AstGenericType(nameLocation, name, null));
                }
                if (lexer.current().type == ',') {
                    nextLexeme();
                    if (lexer.current().type == '>') {
                        report(lexer.current().location, "Expected type after ',' but got '>' instead");
                        break;
                    }
                } else {
                    break;
                }
            }
            expectMatchAndConsume('>', new MatchLexeme(begin), false);
        }
        return new Generics(genericTypes, genericPacks);
    }

    private List<Ast.AstTypeOrPack> parseTypeParams() {
        ArrayList<Ast.AstTypeOrPack> parameters = new ArrayList<>();
        if (lexer.current().type == '<') {
            Lexeme begin = lexer.current();
            nextLexeme();
            while (true) {
                if (shouldParseTypePack()) {
                    parameters.add(new Ast.AstTypeOrPack(null, parseTypePack()));
                } else if (lexer.current().type == '(') {
                    Location beginLoc = lexer.current().location;
                    TypeOrPack parsed = parseSimpleType(true, false);
                    if (parsed.typePack instanceof Ast.AstTypePackExplicit explicit
                        && explicit.typeList.tailType == null
                        && explicit.typeList.types.size() == 1
                        && isTypeFollow(lexer.current().type)) {
                        Ast.AstType parenthesized = explicit.typeList.types.get(0);
                        Ast.AstTypeGroup grouped = new Ast.AstTypeGroup(parenthesized.location, parenthesized);
                        parameters.add(new Ast.AstTypeOrPack(parseTypeSuffix(grouped, beginLoc), null));
                    } else if (parsed.typePack != null) {
                        parameters.add(new Ast.AstTypeOrPack(null, parsed.typePack));
                    } else {
                        parameters.add(new Ast.AstTypeOrPack(parseTypeSuffix(parsed.type, beginLoc), null));
                    }
                } else if (lexer.current().type == '>' && parameters.isEmpty()) {
                    break;
                } else {
                    parameters.add(new Ast.AstTypeOrPack(parseType(), null));
                }
                if (lexer.current().type == ',') {
                    nextLexeme();
                } else {
                    break;
                }
            }
            expectMatchAndConsume('>', new MatchLexeme(begin), false);
        }
        return parameters;
    }

    private String parseCharArray() {
        StringBuilder data = new StringBuilder(lexer.current().data == null ? "" : lexer.current().data);
        if (lexer.current().type == Lexeme.Type.QuotedString || lexer.current().type == Lexeme.Type.InterpStringSimple) {
            if (!Lexer.fixupQuotedString(data)) {
                nextLexeme();
                return null;
            }
        } else {
            Lexer.fixupMultilineString(data);
        }
        nextLexeme();
        return data.toString();
    }

    private Ast.AstExpr parseString() {
        Location location = lexer.current().location;
        Ast.AstExprConstantString.QuoteStyle style = lexer.current().type == Lexeme.Type.RawString
            ? Ast.AstExprConstantString.QuoteStyle.QuotedRaw
            : Ast.AstExprConstantString.QuoteStyle.QuotedSimple;
        String value = parseCharArray();
        if (value != null) {
            return new Ast.AstExprConstantString(location, value, style);
        }
        return reportExprError(location, new ArrayList<>(), "String literal contains malformed escape sequence");
    }

    private Ast.AstExpr parseInterpString() {
        ArrayList<String> strings = new ArrayList<>();
        ArrayList<Ast.AstExpr> expressions = new ArrayList<>();
        Location startLocation = lexer.current().location;
        Location endLocation;
        while (true) {
            Lexeme currentLexeme = lexer.current();
            endLocation = currentLexeme.location;
            StringBuilder data = new StringBuilder(currentLexeme.data == null ? "" : currentLexeme.data);
            if (!Lexer.fixupQuotedString(data)) {
                nextLexeme();
                return reportExprError(new Location(startLocation, endLocation), new ArrayList<>(), "Interpolated string literal contains malformed escape sequence");
            }
            nextLexeme();
            strings.add(data.toString());
            if (currentLexeme.type == Lexeme.Type.InterpStringEnd || currentLexeme.type == Lexeme.Type.InterpStringSimple) {
                break;
            }
            boolean errorWhileChecking = false;
            int section = lexer.current().type;
            if (section == Lexeme.Type.InterpStringMid || section == Lexeme.Type.InterpStringEnd) {
                errorWhileChecking = true;
                nextLexeme();
                expressions.add(reportExprError(endLocation, new ArrayList<>(), "Malformed interpolated string, expected expression inside '{}'"));
            } else if (section == Lexeme.Type.BrokenString) {
                errorWhileChecking = true;
                nextLexeme();
                expressions.add(reportExprError(endLocation, new ArrayList<>(), "Malformed interpolated string; did you forget to add a '`'?"));
            } else {
                expressions.add(parseExpr());
            }
            if (errorWhileChecking) {
                break;
            }
            int after = lexer.current().type;
            if (after == Lexeme.Type.InterpStringBegin || after == Lexeme.Type.InterpStringMid || after == Lexeme.Type.InterpStringEnd) {
                continue;
            }
            if (after == Lexeme.Type.BrokenInterpDoubleBrace) {
                nextLexeme();
                return reportExprError(endLocation, new ArrayList<>(), "Double braces are not permitted within interpolated strings; did you mean '\\{'?");
            }
            if (after == Lexeme.Type.BrokenString) {
                nextLexeme();
                after = Lexeme.Type.Eof;
            }
            if (after == Lexeme.Type.Eof || lexer.current().type == Lexeme.Type.Eof || lexer.current().type == Lexeme.Type.BrokenString) {
                Ast.AstExprInterpString node = new Ast.AstExprInterpString(new Location(startLocation, lexer.previousLocation()), strings, expressions);
                Lexer.BraceType top = lexer.peekBraceStackTop();
                if (top == Lexer.BraceType.InterpolatedString) {
                    report(lexer.previousLocation(), "Malformed interpolated string; did you forget to add a '}'?");
                } else {
                    report(lexer.previousLocation(), "Malformed interpolated string; did you forget to add a '`'?");
                }
                return node;
            }
            return reportExprError(endLocation, new ArrayList<>(), "Malformed interpolated string, got %s", lexer.current().toString());
        }
        return new Ast.AstExprInterpString(new Location(startLocation, endLocation), strings, expressions);
    }

    private List<Ast.AstTypeOrPack> parseTypeInstantiationExpr(Location[] endLocationOut) {
        Lexeme begin = lexer.current();
        lexer.next();
        List<Ast.AstTypeOrPack> typeOrPacks = parseTypeParams();
        if (endLocationOut != null) {
            endLocationOut[0] = lexer.current().location;
        }
        expectMatchAndConsume('>', new MatchLexeme(begin), false);
        return typeOrPacks;
    }

    private Ast.AstExpr parseExplicitTypeInstantiationExpr(Position start, Ast.AstExpr basedOnExpr) {
        Location[] endLocation = new Location[1];
        List<Ast.AstTypeOrPack> typesOrPacks = parseTypeInstantiationExpr(endLocation);
        return new Ast.AstExprInstantiate(new Location(start, endLocation[0].end), basedOnExpr, typesOrPacks);
    }

    private Ast.AstExpr parseNumber() {
        Location start = lexer.current().location;
        String raw = lexer.current().data == null ? "" : lexer.current().data;
        if (raw.indexOf('_') >= 0) {
            raw = raw.replace("_", "");
        }
        ParsedNumber parsed = parseDouble(raw);
        nextLexeme();
        if (parsed.result == Ast.ConstantNumberParseResult.Malformed) {
            return reportExprError(start, new ArrayList<>(), "Malformed number");
        }
        return new Ast.AstExprConstantNumber(start, parsed.value, parsed.result);
    }

    private Ast.AstLocal pushLocal(Binding binding) {
        Ast.AstLocal shadow = localMap.get(binding.name.name);
        Ast.AstLocal local = new Ast.AstLocal(
            binding.name.name,
            binding.name.location,
            shadow,
            functionStack.size() - 1,
            functionStack.get(functionStack.size() - 1).loopDepth,
            binding.annotation,
            binding.isConst
        );
        localMap.put(binding.name.name, local);
        localStack.add(local);
        return local;
    }

    private int saveLocals() {
        return localStack.size();
    }

    private void restoreLocals(int offset) {
        for (int i = localStack.size(); i > offset; i--) {
            Ast.AstLocal local = localStack.get(i - 1);
            localMap.put(local.name, local.shadow);
        }
        while (localStack.size() > offset) {
            localStack.remove(localStack.size() - 1);
        }
    }

    private boolean expectAndConsume(char value) {
        return expectAndConsume(value, null);
    }

    private boolean expectAndConsume(char value, String context) {
        return expectAndConsume(value & 0xFF, context);
    }

    private boolean expectAndConsume(int type, String context) {
        if (lexer.current().type != type) {
            return expectAndConsumeFailWithLookahead(type, context);
        }
        nextLexeme();
        return true;
    }

    private boolean expectAndConsumeFailWithLookahead(int type, String context) {
        expectAndConsumeFail(type, context);
        if (lexer.lookahead().type == type) {
            nextLexeme();
            nextLexeme();
        }
        return false;
    }

    private void expectAndConsumeFail(int type, String context) {
        String typeString = new Lexeme(new Location(new Position(0, 0), 0), type).toString();
        String currLexemeString = lexer.current().toString();
        if (context != null) {
            report(lexer.current().location, "Expected %s when parsing %s, got %s", typeString, context, currLexemeString);
        } else {
            report(lexer.current().location, "Expected %s, got %s", typeString, currLexemeString);
        }
    }

    private boolean expectMatchAndConsume(char value, MatchLexeme begin, boolean searchForMissing) {
        int type = value & 0xFF;
        if (lexer.current().type != type) {
            expectMatchAndConsumeFail(type, begin, null);
            return expectMatchAndConsumeRecover(value, begin, searchForMissing);
        }
        nextLexeme();
        return true;
    }

    private boolean expectMatchAndConsumeRecover(char value, MatchLexeme begin, boolean searchForMissing) {
        int type = value & 0xFF;
        if (searchForMissing) {
            int currentLine = lexer.previousLocation().end.line;
            int lexemeType = lexer.current().type;
            while (currentLine == lexer.current().location.begin.line && lexemeType != type && matchRecoveryStopOnToken[lexemeType] == 0) {
                nextLexeme();
                lexemeType = lexer.current().type;
            }
            if (lexemeType == type) {
                nextLexeme();
                return true;
            }
        } else if (lexer.lookahead().type == type) {
            nextLexeme();
            nextLexeme();
            return true;
        }
        return false;
    }

    private void expectMatchAndConsumeFail(int type, MatchLexeme begin, String extra) {
        String typeString = new Lexeme(new Location(new Position(0, 0), 0), type).toString();
        String matchString = new Lexeme(new Location(new Position(0, 0), 0), begin.type).toString();
        String suffix = extra == null ? "" : extra;
        if (lexer.current().location.begin.line == begin.position.line) {
            report(
                lexer.current().location,
                "Expected %s (to close %s at column %d), got %s%s",
                typeString,
                matchString,
                begin.position.column + 1,
                lexer.current().toString(),
                suffix
            );
        } else {
            report(
                lexer.current().location,
                "Expected %s (to close %s at line %d), got %s%s",
                typeString,
                matchString,
                begin.position.line + 1,
                lexer.current().toString(),
                suffix
            );
        }
    }

    private boolean expectMatchEndAndConsume(int type, MatchLexeme begin) {
        if (lexer.current().type != type) {
            return expectMatchEndAndConsumeFailWithLookahead(type, begin);
        }
        if (lexer.current().location.begin.line != begin.position.line && lexer.current().location.begin.column != begin.position.column
            && endMismatchSuspect.position.line < begin.position.line) {
            endMismatchSuspect = begin;
        }
        nextLexeme();
        return true;
    }

    private boolean expectMatchEndAndConsumeFailWithLookahead(int type, MatchLexeme begin) {
        if (endMismatchSuspect.type != Lexeme.Type.Eof && endMismatchSuspect.position.line > begin.position.line) {
            String matchString = new Lexeme(new Location(new Position(0, 0), 0), endMismatchSuspect.type).toString();
            String suggestion = format("; did you forget to close %s at line %d?", matchString, endMismatchSuspect.position.line + 1);
            expectMatchAndConsumeFail(type, begin, suggestion);
        } else {
            expectMatchAndConsumeFail(type, begin, null);
        }
        if (lexer.lookahead().type == type) {
            nextLexeme();
            nextLexeme();
            return true;
        }
        return false;
    }

    private void incrementRecursionCounter(String context) {
        recursionCounter++;
        if (recursionCounter > LUAU_RECURSION_LIMIT) {
            ParseError.raise(lexer.current().location, format("Exceeded allowed recursion depth; simplify your %s to make the code compile", context));
        }
    }

    private void report(Location location, String fmt, Object... args) {
        if (!parseErrors.isEmpty() && location.equals(parseErrors.get(parseErrors.size() - 1).getLocation())) {
            return;
        }
        String message = format(fmt, args);
        if (LUAU_PARSE_ERROR_LIMIT == 1) {
            throw new ParseError(location, message);
        }
        parseErrors.add(new ParseError(location, message));
        if (parseErrors.size() >= LUAU_PARSE_ERROR_LIMIT && !options.noErrorLimit) {
            ParseError.raise(location, format("Reached error limit (%d)", LUAU_PARSE_ERROR_LIMIT));
        }
    }

    private void reportNameError(String context) {
        if (context != null) {
            report(lexer.current().location, "Expected identifier when parsing %s, got %s", context, lexer.current().toString());
        } else {
            report(lexer.current().location, "Expected identifier, got %s", lexer.current().toString());
        }
    }

    private Ast.AstStatError reportStatError(Location location, List<Ast.AstExpr> expressions, List<Ast.AstStat> statements, String fmt, Object... args) {
        report(location, fmt, args);
        return new Ast.AstStatError(location, expressions, statements, parseErrors.isEmpty() ? 0 : parseErrors.size() - 1);
    }

    private Ast.AstExprError reportExprError(Location location, List<Ast.AstExpr> expressions, String fmt, Object... args) {
        report(location, fmt, args);
        return new Ast.AstExprError(location, expressions, parseErrors.isEmpty() ? 0 : parseErrors.size() - 1);
    }

    private Ast.AstTypeError reportTypeError(Location location, List<Ast.AstType> types, String fmt, Object... args) {
        report(location, fmt, args);
        return new Ast.AstTypeError(location, types, false, parseErrors.isEmpty() ? 0 : parseErrors.size() - 1);
    }

    private Ast.AstTypeError reportMissingTypeError(Location parseErrorLocation, Location astErrorLocation, String fmt, Object... args) {
        report(parseErrorLocation, fmt, args);
        return new Ast.AstTypeError(astErrorLocation, new ArrayList<>(), true, parseErrors.isEmpty() ? 0 : parseErrors.size() - 1);
    }

    private void nextLexeme() {
        int type = lexer.next(false, true).type;
        while (type == Lexeme.Type.BrokenComment || type == Lexeme.Type.Comment || type == Lexeme.Type.BlockComment) {
            Lexeme lexeme = lexer.current();
            if (options.captureComments) {
                commentLocations.add(new Comment(lexeme.type, lexeme.location));
            }
            if (lexeme.type == Lexeme.Type.BrokenComment) {
                return;
            }
            if (lexeme.type == Lexeme.Type.Comment && lexeme.getLength() > 0 && lexeme.data.charAt(0) == '!') {
                String text = lexeme.data;
                int end = lexeme.getLength();
                while (end > 0 && Lexer.isSpace(text.charAt(end - 1))) {
                    end--;
                }
                hotcomments.add(new HotComment(hotcommentHeader, lexeme.location, text.substring(1, end)));
            }
            type = lexer.next(false, false).type;
        }
    }

    private static List<Ast.AstExpr> list(Ast.AstExpr expr) {
        ArrayList<Ast.AstExpr> out = new ArrayList<>();
        out.add(expr);
        return out;
    }

    private static List<Ast.AstStat> listStat(Ast.AstStat stat) {
        ArrayList<Ast.AstStat> out = new ArrayList<>();
        out.add(stat);
        return out;
    }

    private static List<Ast.AstType> listType(Ast.AstType type) {
        ArrayList<Ast.AstType> out = new ArrayList<>();
        out.add(type);
        return out;
    }

    private static String format(String fmt, Object... args) {
        StringBuilder sb = new StringBuilder();
        int ai = 0;
        for (int i = 0; i < fmt.length(); i++) {
            char c = fmt.charAt(i);
            if (c == '%' && i + 1 < fmt.length()) {
                char spec = fmt.charAt(++i);
                if (spec == '%') {
                    sb.append('%');
                } else if (spec == 's') {
                    Object arg = args[ai++];
                    sb.append(arg == null ? "" : arg.toString());
                } else if (spec == 'd' || spec == 'i' || spec == 'u') {
                    sb.append(((Number) args[ai++]).intValue());
                } else {
                    sb.append('%').append(spec);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static final class ParsedNumber {
        double value;
        Ast.ConstantNumberParseResult result;

        ParsedNumber(double value, Ast.ConstantNumberParseResult result) {
            this.value = value;
            this.result = result;
        }
    }

    private static ParsedNumber parseDouble(String data) {
        if (data.length() > 2 && data.charAt(0) == '0' && (data.charAt(1) == 'b' || data.charAt(1) == 'B')) {
            return parseInteger(data.substring(2), 2);
        }
        if (data.length() > 2 && data.charAt(0) == '0' && (data.charAt(1) == 'x' || data.charAt(1) == 'X')) {
            return parseInteger(data, 16);
        }
        if (data.isEmpty()) {
            return new ParsedNumber(0, Ast.ConstantNumberParseResult.Ok);
        }
        int end = scanDecimal(data);
        if (end != data.length()) {
            return new ParsedNumber(0, Ast.ConstantNumberParseResult.Malformed);
        }
        double value;
        try {
            value = Double.parseDouble(data);
        } catch (NumberFormatException ex) {
            return new ParsedNumber(0, Ast.ConstantNumberParseResult.Malformed);
        }
        if (value >= (double) (1L << 53) && allDigits(data)) {
            String repr = String.format(Locale.US, "%.0f", value);
            if (!repr.equals(data)) {
                return new ParsedNumber(value, Ast.ConstantNumberParseResult.Imprecise);
            }
        }
        return new ParsedNumber(value, Ast.ConstantNumberParseResult.Ok);
    }

    private static ParsedNumber parseInteger(String data, int base) {
        if (base == 2 && data.length() >= 2 && data.charAt(0) == '0' && (data.charAt(1) == 'b' || data.charAt(1) == 'B')) {
            return new ParsedNumber(0, Ast.ConstantNumberParseResult.Malformed);
        }
        int i = 0;
        int n = data.length();
        while (i < n && Lexer.isSpace(data.charAt(i))) {
            i++;
        }
        if (i < n && (data.charAt(i) == '+' || data.charAt(i) == '-')) {
            i++;
        }
        int prefix = i;
        if (base == 16 && i + 1 < n && data.charAt(i) == '0' && (data.charAt(i + 1) == 'x' || data.charAt(i + 1) == 'X')) {
            int hex = i + 2;
            if (hex < n && hexValue(data.charAt(hex)) >= 0) {
                i = hex;
            }
        }
        int digitStart = i;
        BigInteger acc = BigInteger.ZERO;
        BigInteger b = BigInteger.valueOf(base);
        boolean any = false;
        boolean overflow = false;
        while (i < n) {
            int d = hexValue(data.charAt(i));
            if (d < 0 || d >= base) {
                break;
            }
            any = true;
            if (!overflow) {
                acc = acc.multiply(b).add(BigInteger.valueOf(d));
                if (acc.compareTo(ULLONG_MAX) > 0) {
                    overflow = true;
                }
            }
            i++;
        }
        if (!any || i != n) {
            return new ParsedNumber(0, Ast.ConstantNumberParseResult.Malformed);
        }
        double value = overflow ? ULLONG_MAX_AS_DOUBLE : acc.doubleValue();
        if (overflow) {
            return new ParsedNumber(value, base == 2 ? Ast.ConstantNumberParseResult.BinOverflow : Ast.ConstantNumberParseResult.HexOverflow);
        }
        if (acc.compareTo(TWO_53) >= 0) {
            BigInteger back = new BigDecimal(value).toBigInteger();
            if (!back.equals(acc)) {
                return new ParsedNumber(value, Ast.ConstantNumberParseResult.Imprecise);
            }
        }
        return new ParsedNumber(value, Ast.ConstantNumberParseResult.Ok);
    }

    private static int scanDecimal(String data) {
        int i = 0;
        int n = data.length();
        while (i < n && Lexer.isSpace(data.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < n && (data.charAt(i) == '+' || data.charAt(i) == '-')) {
            i++;
        }
        boolean digit = false;
        while (i < n && data.charAt(i) >= '0' && data.charAt(i) <= '9') {
            digit = true;
            i++;
        }
        if (i < n && data.charAt(i) == '.') {
            i++;
            while (i < n && data.charAt(i) >= '0' && data.charAt(i) <= '9') {
                digit = true;
                i++;
            }
        }
        if (!digit) {
            return start;
        }
        if (i < n && (data.charAt(i) == 'e' || data.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (data.charAt(j) == '+' || data.charAt(j) == '-')) {
                j++;
            }
            if (j < n && data.charAt(j) >= '0' && data.charAt(j) <= '9') {
                i = j;
                while (i < n && data.charAt(i) >= '0' && data.charAt(i) <= '9') {
                    i++;
                }
            }
        }
        return i;
    }

    private static boolean allDigits(String data) {
        for (int i = 0; i < data.length(); i++) {
            char c = data.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static int hexValue(char ch) {
        if (ch >= '0' && ch <= '9') {
            return ch - '0';
        }
        int lower = (ch | ' ');
        if (lower >= 'a' && lower <= 'f') {
            return lower - 'a' + 10;
        }
        return -1;
    }
}
