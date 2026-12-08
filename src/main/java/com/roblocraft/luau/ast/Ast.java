package com.roblocraft.luau.ast;

import java.util.ArrayList;
import java.util.List;

public final class Ast {
    private Ast() {
    }

    public enum ConstantNumberParseResult {
        Ok,
        Imprecise,
        Malformed,
        BinOverflow,
        HexOverflow,
        IntOverflow
    }

    public enum AstTableAccess {
        Read(0b01),
        Write(0b10),
        ReadWrite(0b11);

        public final int value;

        AstTableAccess(int value) {
            this.value = value;
        }
    }

    public static final class AstTypeOrPack {
        public AstType type;
        public AstTypePack typePack;

        public AstTypeOrPack() {
        }

        public AstTypeOrPack(AstType type, AstTypePack typePack) {
            this.type = type;
            this.typePack = typePack;
        }
    }

    public static final class AstArgumentName {
        public String name;
        public Location location;

        public AstArgumentName(String name, Location location) {
            this.name = name;
            this.location = location == null ? null : location.copy();
        }
    }

    public static final class AstTypeList {
        public List<AstType> types = new ArrayList<>();
        public AstTypePack tailType;

        public AstTypeList() {
        }

        public AstTypeList(List<AstType> types, AstTypePack tailType) {
            this.types = list(types);
            this.tailType = tailType;
        }
    }

    public static final class AstDeclaredExternTypeProperty {
        public String name;
        public Location nameLocation;
        public AstType ty;
        public boolean isMethod;
        public Location location;
        public AstTableAccess access = AstTableAccess.ReadWrite;

        public AstDeclaredExternTypeProperty() {
        }
    }

    public static final class AstClassProperty {
        public Location qualifierLocation;
        public String name;
        public Location nameLocation;
        public Location typeColonLocation;
        public AstType ty;
    }

    public static final class AstClassMethod {
        public Location qualifierLocation;
        public Location keywordLocation;
        public String functionName;
        public Location nameLocation;
        public AstExprFunction function;
    }

    public static final class AstClassMember {
        public final AstClassProperty property;
        public final AstClassMethod method;

        private AstClassMember(AstClassProperty property, AstClassMethod method) {
            this.property = property;
            this.method = method;
        }

        public static AstClassMember of(AstClassProperty property) {
            return new AstClassMember(property, null);
        }

        public static AstClassMember of(AstClassMethod method) {
            return new AstClassMember(null, method);
        }
    }

    public static final class AstTableIndexer {
        public AstType indexType;
        public AstType resultType;
        public Location location;
        public AstTableAccess access = AstTableAccess.ReadWrite;
        public Location accessLocation;
    }

    public static final class AstTableProp {
        public String name;
        public Location location;
        public AstType type;
        public AstTableAccess access = AstTableAccess.ReadWrite;
        public Location accessLocation;
    }

    public static final class AstLocal {
        public String name;
        public Location location;
        public AstLocal shadow;
        public int functionDepth;
        public int loopDepth;
        public boolean isConst;
        public boolean isExported;
        public AstType annotation;

        public AstLocal(String name, Location location, AstLocal shadow, int functionDepth, int loopDepth, AstType annotation, boolean isConst) {
            this.name = name;
            this.location = location.copy();
            this.shadow = shadow;
            this.functionDepth = functionDepth;
            this.loopDepth = loopDepth;
            this.isConst = isConst;
            this.isExported = false;
            this.annotation = annotation;
        }
    }

    public static class AstVisitor {
        public boolean visit(AstNode node) {
            return true;
        }

        public boolean visit(AstAttr node) {
            return visit((AstNode) node);
        }

        public boolean visit(AstGenericType node) {
            return visit((AstNode) node);
        }

        public boolean visit(AstGenericTypePack node) {
            return visit((AstNode) node);
        }

        public boolean visit(AstExpr node) {
            return visit((AstNode) node);
        }

        public boolean visit(AstExprGroup node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprConstantNil node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprConstantBool node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprConstantNumber node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprConstantInteger node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprConstantString node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprLocal node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprGlobal node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprVarargs node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprCall node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprIndexName node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprIndexExpr node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprFunction node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprTable node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprUnary node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprBinary node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprTypeAssertion node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprIfElse node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprInterpString node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprInstantiate node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstExprError node) {
            return visit((AstExpr) node);
        }

        public boolean visit(AstStat node) {
            return visit((AstNode) node);
        }

        public boolean visit(AstStatBlock node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatIf node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatWhile node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatRepeat node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatBreak node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatContinue node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatReturn node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatExpr node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatLocal node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatFor node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatForIn node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatAssign node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatCompoundAssign node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatFunction node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatLocalFunction node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatTypeAlias node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatTypeFunction node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatDeclareFunction node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatDeclareGlobal node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatClass node) {
            throw new IllegalStateException();
        }

        public boolean visit(AstStatDeclareExternType node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstStatError node) {
            return visit((AstStat) node);
        }

        public boolean visit(AstType node) {
            return false;
        }

        public boolean visit(AstTypeReference node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeTable node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeFunction node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeTypeof node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeOptional node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeUnion node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeIntersection node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeSingletonBool node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeSingletonString node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeGroup node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypeError node) {
            return visit((AstType) node);
        }

        public boolean visit(AstTypePack node) {
            return false;
        }

        public boolean visit(AstTypePackExplicit node) {
            return visit((AstTypePack) node);
        }

        public boolean visit(AstTypePackVariadic node) {
            return visit((AstTypePack) node);
        }

        public boolean visit(AstTypePackGeneric node) {
            return visit((AstTypePack) node);
        }
    }

    public static abstract class AstNode {
        public Location location;

        public AstNode(Location location) {
            this.location = location.copy();
        }

        public abstract void visit(AstVisitor visitor);

        public AstExpr asExpr() {
            return null;
        }

        public AstStat asStat() {
            return null;
        }

        public AstType asType() {
            return null;
        }

        public AstAttr asAttr() {
            return null;
        }

        public final boolean is(Class<?> type) {
            return type.isInstance(this);
        }

        public final <T> T as(Class<T> type) {
            return type.isInstance(this) ? type.cast(this) : null;
        }
    }

    public static class AstAttr extends AstNode {
        public enum Type {
            Checked,
            Native,
            Deprecated,
            DebugNoinline,
            Unknown
        }

        public static final class DeprecatedInfo {
            public boolean deprecated;
            public String use;
            public String reason;
        }

        public Type type;
        public List<AstExpr> args;
        public String name;

        public AstAttr(Location location, Type type, List<AstExpr> args) {
            super(location);
            this.type = type;
            this.args = list(args);
            this.name = null;
        }

        public AstAttr(Location location, Type type, List<AstExpr> args, String name) {
            super(location);
            this.type = type;
            this.args = list(args);
            this.name = name;
        }

        @Override
        public AstAttr asAttr() {
            return this;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }

        public DeprecatedInfo deprecatedInfo() {
            DeprecatedInfo info = new DeprecatedInfo();
            info.deprecated = type == Type.Deprecated;
            if (info.deprecated && !args.isEmpty() && args.get(0) instanceof AstExprTable table) {
                AstExpr useValue = table.getRecord("use");
                if (useValue instanceof AstExprConstantString use) {
                    info.use = use.value;
                }
                AstExpr reasonValue = table.getRecord("reason");
                if (reasonValue instanceof AstExprConstantString reason) {
                    info.reason = reason.value;
                }
            }
            return info;
        }
    }

    public static abstract class AstExpr extends AstNode {
        public AstExpr(Location location) {
            super(location);
        }

        @Override
        public AstExpr asExpr() {
            return this;
        }
    }

    public static abstract class AstStat extends AstNode {
        public boolean hasSemicolon;

        public AstStat(Location location) {
            super(location);
            this.hasSemicolon = false;
        }

        @Override
        public AstStat asStat() {
            return this;
        }
    }

    public static class AstGenericType extends AstNode {
        public String name;
        public AstType defaultValue;

        public AstGenericType(Location location, String name, AstType defaultValue) {
            super(location);
            this.name = name;
            this.defaultValue = defaultValue;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this) && defaultValue != null) {
                defaultValue.visit(visitor);
            }
        }
    }

    public static class AstGenericTypePack extends AstNode {
        public String name;
        public AstTypePack defaultValue;

        public AstGenericTypePack(Location location, String name, AstTypePack defaultValue) {
            super(location);
            this.name = name;
            this.defaultValue = defaultValue;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this) && defaultValue != null) {
                defaultValue.visit(visitor);
            }
        }
    }

    public static class AstExprGroup extends AstExpr {
        public AstExpr expr;

        public AstExprGroup(Location location, AstExpr expr) {
            super(location);
            this.expr = expr;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
            }
        }
    }

    public static class AstExprConstantNil extends AstExpr {
        public AstExprConstantNil(Location location) {
            super(location);
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstExprConstantBool extends AstExpr {
        public boolean value;

        public AstExprConstantBool(Location location, boolean value) {
            super(location);
            this.value = value;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstExprConstantNumber extends AstExpr {
        public double value;
        public ConstantNumberParseResult parseResult;

        public AstExprConstantNumber(Location location, double value, ConstantNumberParseResult parseResult) {
            super(location);
            this.value = value;
            this.parseResult = parseResult;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstExprConstantInteger extends AstExpr {
        public long value;
        public ConstantNumberParseResult parseResult;

        public AstExprConstantInteger(Location location, long value, ConstantNumberParseResult parseResult) {
            super(location);
            this.value = value;
            this.parseResult = parseResult;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstExprConstantString extends AstExpr {
        public enum QuoteStyle {
            QuotedSimple,
            QuotedSingle,
            QuotedRaw,
            Unquoted
        }

        public String value;
        public QuoteStyle quoteStyle;

        public AstExprConstantString(Location location, String value, QuoteStyle quoteStyle) {
            super(location);
            this.value = value;
            this.quoteStyle = quoteStyle;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }

        public boolean isQuoted() {
            return quoteStyle == QuoteStyle.QuotedSimple || quoteStyle == QuoteStyle.QuotedRaw;
        }
    }

    public static class AstExprLocal extends AstExpr {
        public AstLocal local;
        public boolean upvalue;

        public AstExprLocal(Location location, AstLocal local, boolean upvalue) {
            super(location);
            this.local = local;
            this.upvalue = upvalue;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstExprGlobal extends AstExpr {
        public String name;

        public AstExprGlobal(Location location, String name) {
            super(location);
            this.name = name;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstExprVarargs extends AstExpr {
        public AstExprVarargs(Location location) {
            super(location);
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstExprCall extends AstExpr {
        public AstExpr func;
        public List<AstTypeOrPack> typeArguments;
        public List<AstExpr> args;
        public boolean self;
        public Location argLocation;

        public AstExprCall(Location location, AstExpr func, List<AstExpr> args, boolean self, List<AstTypeOrPack> explicitTypes, Location argLocation) {
            super(location);
            this.func = func;
            this.typeArguments = list(explicitTypes);
            this.args = list(args);
            this.self = self;
            this.argLocation = argLocation.copy();
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                func.visit(visitor);
                for (AstExpr arg : args) {
                    arg.visit(visitor);
                }
            }
        }
    }

    public static class AstExprIndexName extends AstExpr {
        public AstExpr expr;
        public String index;
        public Location indexLocation;
        public Position opPosition;
        public char op = '.';

        public AstExprIndexName(Location location, AstExpr expr, String index, Location indexLocation, Position opPosition, char op) {
            super(location);
            this.expr = expr;
            this.index = index;
            this.indexLocation = indexLocation.copy();
            this.opPosition = opPosition.copy();
            this.op = op;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
            }
        }
    }

    public static class AstExprIndexExpr extends AstExpr {
        public AstExpr expr;
        public AstExpr index;

        public AstExprIndexExpr(Location location, AstExpr expr, AstExpr index) {
            super(location);
            this.expr = expr;
            this.index = index;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
                index.visit(visitor);
            }
        }
    }

    public static class AstExprFunction extends AstExpr {
        public List<AstAttr> attributes;
        public List<AstGenericType> generics;
        public List<AstGenericTypePack> genericPacks;
        public AstLocal self;
        public List<AstLocal> args;
        public AstTypePack returnAnnotation;
        public boolean vararg;
        public Location varargLocation;
        public AstTypePack varargAnnotation;
        public AstStatBlock body;
        public int functionDepth;
        public String debugname;
        public Location argLocation;

        public AstExprFunction(
            Location location,
            List<AstAttr> attributes,
            List<AstGenericType> generics,
            List<AstGenericTypePack> genericPacks,
            AstLocal self,
            List<AstLocal> args,
            boolean vararg,
            Location varargLocation,
            AstStatBlock body,
            int functionDepth,
            String debugname,
            AstTypePack returnAnnotation,
            AstTypePack varargAnnotation,
            Location argLocation
        ) {
            super(location);
            this.attributes = list(attributes);
            this.generics = list(generics);
            this.genericPacks = list(genericPacks);
            this.self = self;
            this.args = list(args);
            this.returnAnnotation = returnAnnotation;
            this.vararg = vararg;
            this.varargLocation = varargLocation.copy();
            this.varargAnnotation = varargAnnotation;
            this.body = body;
            this.functionDepth = functionDepth;
            this.debugname = debugname;
            this.argLocation = argLocation == null ? null : argLocation.copy();
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstLocal arg : args) {
                    if (arg.annotation != null) {
                        arg.annotation.visit(visitor);
                    }
                }
                if (varargAnnotation != null) {
                    varargAnnotation.visit(visitor);
                }
                if (returnAnnotation != null) {
                    returnAnnotation.visit(visitor);
                }
                body.visit(visitor);
            }
        }

        public boolean hasNativeAttribute() {
            for (AstAttr attribute : attributes) {
                if (attribute.type == AstAttr.Type.Native) {
                    return true;
                }
            }
            return false;
        }

        public boolean hasAttribute(AstAttr.Type attributeType) {
            return getAttribute(attributeType) != null;
        }

        public AstAttr getAttribute(AstAttr.Type attributeType) {
            return findAttribute(attributes, attributeType);
        }
    }

    public static class AstExprTable extends AstExpr {
        public static final class Item {
            public enum Kind {
                List,
                Record,
                General
            }

            public Kind kind;
            public AstExpr key;
            public AstExpr value;

            public Item(Kind kind, AstExpr key, AstExpr value) {
                this.kind = kind;
                this.key = key;
                this.value = value;
            }
        }

        public List<Item> items;

        public AstExprTable(Location location, List<Item> items) {
            super(location);
            this.items = list(items);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (Item item : items) {
                    if (item.key != null) {
                        item.key.visit(visitor);
                    }
                    item.value.visit(visitor);
                }
            }
        }

        public AstExpr getRecord(String key) {
            for (Item item : items) {
                if (item.kind == Item.Kind.Record) {
                    AstExprConstantString stringKey = item.key.as(AstExprConstantString.class);
                    if (stringKey != null && cstrEq(stringKey.value, key)) {
                        return item.value;
                    }
                }
            }
            return null;
        }
    }

    public static class AstExprUnary extends AstExpr {
        public enum Op {
            Not,
            Minus,
            Len
        }

        public Op op;
        public AstExpr expr;

        public AstExprUnary(Location location, Op op, AstExpr expr) {
            super(location);
            this.op = op;
            this.expr = expr;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
            }
        }
    }

    public static class AstExprBinary extends AstExpr {
        public enum Op {
            Add,
            Sub,
            Mul,
            Div,
            FloorDiv,
            Mod,
            Pow,
            Concat,
            CompareNe,
            CompareEq,
            CompareLt,
            CompareLe,
            CompareGt,
            CompareGe,
            And,
            Or,
            Op__Count
        }

        public Op op;
        public AstExpr left;
        public AstExpr right;

        public AstExprBinary(Location location, Op op, AstExpr left, AstExpr right) {
            super(location);
            this.op = op;
            this.left = left;
            this.right = right;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                left.visit(visitor);
                right.visit(visitor);
            }
        }
    }

    public static class AstExprTypeAssertion extends AstExpr {
        public AstExpr expr;
        public AstType annotation;

        public AstExprTypeAssertion(Location location, AstExpr expr, AstType annotation) {
            super(location);
            this.expr = expr;
            this.annotation = annotation;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
                annotation.visit(visitor);
            }
        }
    }

    public static class AstExprIfElse extends AstExpr {
        public AstExpr condition;
        public boolean hasThen;
        public AstExpr trueExpr;
        public boolean hasElse;
        public AstExpr falseExpr;
        public AstLocal conditionLocal;
        public boolean conditionIsConst;
        public Location conditionKeywordLocation;
        public Location conditionEqualsLocation;

        public AstExprIfElse(Location location, AstExpr condition, boolean hasThen, AstExpr trueExpr, boolean hasElse, AstExpr falseExpr) {
            super(location);
            this.condition = condition;
            this.hasThen = hasThen;
            this.trueExpr = trueExpr;
            this.hasElse = hasElse;
            this.falseExpr = falseExpr;
        }

        public AstExprIfElse(
            Location location,
            AstExpr condition,
            boolean hasThen,
            AstExpr trueExpr,
            boolean hasElse,
            AstExpr falseExpr,
            AstLocal conditionLocal,
            boolean conditionIsConst,
            Location conditionKeywordLocation,
            Location conditionEqualsLocation
        ) {
            this(location, condition, hasThen, trueExpr, hasElse, falseExpr);
            this.conditionLocal = conditionLocal;
            this.conditionIsConst = conditionIsConst;
            this.conditionKeywordLocation = copyLoc(conditionKeywordLocation);
            this.conditionEqualsLocation = copyLoc(conditionEqualsLocation);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                condition.visit(visitor);
                trueExpr.visit(visitor);
                falseExpr.visit(visitor);
            }
        }
    }

    public static class AstExprInterpString extends AstExpr {
        public List<String> strings;
        public List<AstExpr> expressions;

        public AstExprInterpString(Location location, List<String> strings, List<AstExpr> expressions) {
            super(location);
            this.strings = list(strings);
            this.expressions = list(expressions);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstExpr expr : expressions) {
                    expr.visit(visitor);
                }
            }
        }
    }

    public static class AstExprInstantiate extends AstExpr {
        public AstExpr expr;
        public List<AstTypeOrPack> typeArguments;

        public AstExprInstantiate(Location location, AstExpr expr, List<AstTypeOrPack> types) {
            super(location);
            this.expr = expr;
            this.typeArguments = list(types);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
                visitTypeOrPacks(visitor, typeArguments);
            }
        }
    }

    public static class AstExprError extends AstExpr {
        public List<AstExpr> expressions;
        public int messageIndex;

        public AstExprError(Location location, List<AstExpr> expressions, int messageIndex) {
            super(location);
            this.expressions = list(expressions);
            this.messageIndex = messageIndex;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstExpr expression : expressions) {
                    expression.visit(visitor);
                }
            }
        }
    }

    public static class AstStatBlock extends AstStat {
        public List<AstStat> body;
        public boolean hasEnd;

        public AstStatBlock(Location location, List<AstStat> body) {
            this(location, body, true);
        }

        public AstStatBlock(Location location, List<AstStat> body, boolean hasEnd) {
            super(location);
            this.body = list(body);
            this.hasEnd = hasEnd;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstStat stat : body) {
                    stat.visit(visitor);
                }
            }
        }
    }

    public static class AstStatIf extends AstStat {
        public AstExpr condition;
        public AstStatBlock thenbody;
        public AstStat elsebody;
        public Location thenLocation;
        public Location elseLocation;
        public AstLocal conditionLocal;
        public boolean conditionIsConst;
        public Location conditionKeywordLocation;
        public Location conditionEqualsLocation;

        public AstStatIf(Location location, AstExpr condition, AstStatBlock thenbody, AstStat elsebody, Location thenLocation, Location elseLocation) {
            super(location);
            this.condition = condition;
            this.thenbody = thenbody;
            this.elsebody = elsebody;
            this.thenLocation = copyLoc(thenLocation);
            this.elseLocation = copyLoc(elseLocation);
        }

        public AstStatIf(
            Location location,
            AstExpr condition,
            AstStatBlock thenbody,
            AstStat elsebody,
            Location thenLocation,
            Location elseLocation,
            AstLocal conditionLocal,
            boolean conditionIsConst,
            Location conditionKeywordLocation,
            Location conditionEqualsLocation
        ) {
            this(location, condition, thenbody, elsebody, thenLocation, elseLocation);
            this.conditionLocal = conditionLocal;
            this.conditionIsConst = conditionIsConst;
            this.conditionKeywordLocation = copyLoc(conditionKeywordLocation);
            this.conditionEqualsLocation = copyLoc(conditionEqualsLocation);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                condition.visit(visitor);
                thenbody.visit(visitor);
                if (elsebody != null) {
                    elsebody.visit(visitor);
                }
            }
        }
    }

    public static class AstStatWhile extends AstStat {
        public AstExpr condition;
        public AstStatBlock body;
        public boolean hasDo;
        public Location doLocation;

        public AstStatWhile(Location location, AstExpr condition, AstStatBlock body, boolean hasDo, Location doLocation) {
            super(location);
            this.condition = condition;
            this.body = body;
            this.hasDo = hasDo;
            this.doLocation = doLocation.copy();
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                condition.visit(visitor);
                body.visit(visitor);
            }
        }
    }

    public static class AstStatRepeat extends AstStat {
        public AstExpr condition;
        public AstStatBlock body;
        public boolean DEPRECATED_hasUntil;

        public AstStatRepeat(Location location, AstExpr condition, AstStatBlock body, boolean deprecatedHasUntil) {
            super(location);
            this.condition = condition;
            this.body = body;
            this.DEPRECATED_hasUntil = deprecatedHasUntil;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                body.visit(visitor);
                condition.visit(visitor);
            }
        }
    }

    public static class AstStatBreak extends AstStat {
        public AstStatBreak(Location location) {
            super(location);
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstStatContinue extends AstStat {
        public AstStatContinue(Location location) {
            super(location);
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstStatReturn extends AstStat {
        public List<AstExpr> list;

        public AstStatReturn(Location location, List<AstExpr> list) {
            super(location);
            this.list = list(list);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstExpr expr : list) {
                    expr.visit(visitor);
                }
            }
        }
    }

    public static class AstStatExpr extends AstStat {
        public AstExpr expr;

        public AstStatExpr(Location location, AstExpr expr) {
            super(location);
            this.expr = expr;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
            }
        }
    }

    public static class AstStatLocal extends AstStat {
        public List<AstLocal> vars;
        public List<AstExpr> values;
        public boolean isConst;
        public boolean isExported;
        public Location keywordLocation;
        public Location equalsSignLocation;

        public AstStatLocal(Location location, List<AstLocal> vars, List<AstExpr> values, Location equalsSignLocation, boolean isConst) {
            super(location);
            this.vars = list(vars);
            this.values = list(values);
            this.isConst = isConst;
            this.isExported = false;
            this.equalsSignLocation = copyLoc(equalsSignLocation);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstLocal var : vars) {
                    if (var.annotation != null) {
                        var.annotation.visit(visitor);
                    }
                }
                for (AstExpr expr : values) {
                    expr.visit(visitor);
                }
            }
        }
    }

    public static class AstStatFor extends AstStat {
        public AstLocal var;
        public AstExpr from;
        public AstExpr to;
        public AstExpr step;
        public AstStatBlock body;
        public boolean hasDo;
        public Location doLocation;

        public AstStatFor(Location location, AstLocal var, AstExpr from, AstExpr to, AstExpr step, AstStatBlock body, boolean hasDo, Location doLocation) {
            super(location);
            this.var = var;
            this.from = from;
            this.to = to;
            this.step = step;
            this.body = body;
            this.hasDo = hasDo;
            this.doLocation = doLocation.copy();
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                if (var.annotation != null) {
                    var.annotation.visit(visitor);
                }
                from.visit(visitor);
                to.visit(visitor);
                if (step != null) {
                    step.visit(visitor);
                }
                body.visit(visitor);
            }
        }
    }

    public static class AstStatForIn extends AstStat {
        public List<AstLocal> vars;
        public List<AstExpr> values;
        public AstStatBlock body;
        public boolean hasIn;
        public Location inLocation;
        public boolean hasDo;
        public Location doLocation;

        public AstStatForIn(
            Location location,
            List<AstLocal> vars,
            List<AstExpr> values,
            AstStatBlock body,
            boolean hasIn,
            Location inLocation,
            boolean hasDo,
            Location doLocation
        ) {
            super(location);
            this.vars = list(vars);
            this.values = list(values);
            this.body = body;
            this.hasIn = hasIn;
            this.inLocation = inLocation.copy();
            this.hasDo = hasDo;
            this.doLocation = doLocation.copy();
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstLocal var : vars) {
                    if (var.annotation != null) {
                        var.annotation.visit(visitor);
                    }
                }
                for (AstExpr expr : values) {
                    expr.visit(visitor);
                }
                body.visit(visitor);
            }
        }
    }

    public static class AstStatAssign extends AstStat {
        public List<AstExpr> vars;
        public List<AstExpr> values;

        public AstStatAssign(Location location, List<AstExpr> vars, List<AstExpr> values) {
            super(location);
            this.vars = list(vars);
            this.values = list(values);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstExpr lvalue : vars) {
                    lvalue.visit(visitor);
                }
                for (AstExpr expr : values) {
                    expr.visit(visitor);
                }
            }
        }
    }

    public static class AstStatCompoundAssign extends AstStat {
        public AstExprBinary.Op op;
        public AstExpr var;
        public AstExpr value;

        public AstStatCompoundAssign(Location location, AstExprBinary.Op op, AstExpr var, AstExpr value) {
            super(location);
            this.op = op;
            this.var = var;
            this.value = value;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                var.visit(visitor);
                value.visit(visitor);
            }
        }
    }

    public static class AstStatFunction extends AstStat {
        public AstExpr name;
        public AstExprFunction func;

        public AstStatFunction(Location location, AstExpr name, AstExprFunction func) {
            super(location);
            this.name = name;
            this.func = func;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                name.visit(visitor);
                func.visit(visitor);
            }
        }
    }

    public static class AstStatLocalFunction extends AstStat {
        public AstLocal name;
        public AstExprFunction func;
        public boolean isConst;
        public Position constKeywordBegin;

        public AstStatLocalFunction(Location location, AstLocal name, AstExprFunction func, boolean isConst, Position constKeywordBegin) {
            super(location);
            this.name = name;
            this.func = func;
            this.isConst = isConst;
            this.constKeywordBegin = constKeywordBegin.copy();
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                func.visit(visitor);
            }
        }
    }

    public static class AstStatTypeAlias extends AstStat {
        public String name;
        public Location nameLocation;
        public List<AstGenericType> generics;
        public List<AstGenericTypePack> genericPacks;
        public AstType type;
        public boolean exported;

        public AstStatTypeAlias(
            Location location,
            String name,
            Location nameLocation,
            List<AstGenericType> generics,
            List<AstGenericTypePack> genericPacks,
            AstType type,
            boolean exported
        ) {
            super(location);
            this.name = name;
            this.nameLocation = nameLocation.copy();
            this.generics = list(generics);
            this.genericPacks = list(genericPacks);
            this.type = type;
            this.exported = exported;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstGenericType el : generics) {
                    el.visit(visitor);
                }
                for (AstGenericTypePack el : genericPacks) {
                    el.visit(visitor);
                }
                type.visit(visitor);
            }
        }
    }

    public static class AstStatTypeFunction extends AstStat {
        public String name;
        public Location nameLocation;
        public AstExprFunction body;
        public boolean exported;
        public boolean hasErrors;

        public AstStatTypeFunction(Location location, String name, Location nameLocation, AstExprFunction body, boolean exported, boolean hasErrors) {
            super(location);
            this.name = name;
            this.nameLocation = nameLocation.copy();
            this.body = body;
            this.exported = exported;
            this.hasErrors = hasErrors;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                body.visit(visitor);
            }
        }
    }

    public static class AstStatDeclareGlobal extends AstStat {
        public String name;
        public Location nameLocation;
        public AstType type;

        public AstStatDeclareGlobal(Location location, String name, Location nameLocation, AstType type) {
            super(location);
            this.name = name;
            this.nameLocation = nameLocation.copy();
            this.type = type;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                type.visit(visitor);
            }
        }
    }

    public static class AstStatDeclareFunction extends AstStat {
        public List<AstAttr> attributes;
        public String name;
        public Location nameLocation;
        public List<AstGenericType> generics;
        public List<AstGenericTypePack> genericPacks;
        public AstTypeList params;
        public List<AstArgumentName> paramNames;
        public boolean vararg;
        public Location varargLocation;
        public AstTypePack retTypes;

        public AstStatDeclareFunction(
            Location location,
            String name,
            Location nameLocation,
            List<AstGenericType> generics,
            List<AstGenericTypePack> genericPacks,
            AstTypeList params,
            List<AstArgumentName> paramNames,
            boolean vararg,
            Location varargLocation,
            AstTypePack retTypes
        ) {
            this(location, new ArrayList<>(), name, nameLocation, generics, genericPacks, params, paramNames, vararg, varargLocation, retTypes);
        }

        public AstStatDeclareFunction(
            Location location,
            List<AstAttr> attributes,
            String name,
            Location nameLocation,
            List<AstGenericType> generics,
            List<AstGenericTypePack> genericPacks,
            AstTypeList params,
            List<AstArgumentName> paramNames,
            boolean vararg,
            Location varargLocation,
            AstTypePack retTypes
        ) {
            super(location);
            this.attributes = list(attributes);
            this.name = name;
            this.nameLocation = nameLocation.copy();
            this.generics = list(generics);
            this.genericPacks = list(genericPacks);
            this.params = params;
            this.paramNames = list(paramNames);
            this.vararg = vararg;
            this.varargLocation = varargLocation.copy();
            this.retTypes = retTypes;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                visitTypeList(visitor, params);
                retTypes.visit(visitor);
            }
        }

        public boolean isCheckedFunction() {
            for (AstAttr attr : attributes) {
                if (attr.type == AstAttr.Type.Checked) {
                    return true;
                }
            }
            return false;
        }

        public boolean hasAttribute(AstAttr.Type attributeType) {
            return getAttribute(attributeType) != null;
        }

        public AstAttr getAttribute(AstAttr.Type attributeType) {
            return findAttribute(attributes, attributeType);
        }
    }

    public static class AstStatClass extends AstStat {
        public AstLocal name;
        public AstExpr superClass;
        public List<AstClassMember> members;
        public boolean exported;
        public boolean open;

        public AstStatClass(Location location, AstLocal name, AstExpr superClass, List<AstClassMember> members, boolean exported, boolean open) {
            super(location);
            throw new IllegalStateException();
        }

        @Override
        public void visit(AstVisitor visitor) {
            throw new IllegalStateException();
        }
    }

    public static class AstStatDeclareExternType extends AstStat {
        public String name;
        public String superName;
        public boolean hasSuperName;
        public List<AstDeclaredExternTypeProperty> props;
        public AstTableIndexer indexer;

        public AstStatDeclareExternType(Location location, String name, String superName, boolean hasSuperName, List<AstDeclaredExternTypeProperty> props, AstTableIndexer indexer) {
            super(location);
            this.name = name;
            this.superName = superName;
            this.hasSuperName = hasSuperName;
            this.props = list(props);
            this.indexer = indexer;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstDeclaredExternTypeProperty prop : props) {
                    prop.ty.visit(visitor);
                }
            }
        }
    }

    public static class AstStatError extends AstStat {
        public List<AstExpr> expressions;
        public List<AstStat> statements;
        public int messageIndex;

        public AstStatError(Location location, List<AstExpr> expressions, List<AstStat> statements, int messageIndex) {
            super(location);
            this.expressions = list(expressions);
            this.statements = list(statements);
            this.messageIndex = messageIndex;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstExpr expression : expressions) {
                    expression.visit(visitor);
                }
                for (AstStat statement : statements) {
                    statement.visit(visitor);
                }
            }
        }
    }

    public static abstract class AstType extends AstNode {
        public AstType(Location location) {
            super(location);
        }

        @Override
        public AstType asType() {
            return this;
        }
    }

    public static class AstTypeReference extends AstType {
        public boolean hasParameterList;
        public String prefix;
        public boolean hasPrefix;
        public Location prefixLocation;
        public AstLocal prefixLocal;
        public String name;
        public Location nameLocation;
        public List<AstTypeOrPack> parameters;

        public AstTypeReference(
            Location location,
            String prefix,
            boolean hasPrefix,
            String name,
            Location prefixLocation,
            Location nameLocation,
            boolean hasParameterList,
            List<AstTypeOrPack> parameters,
            AstLocal prefixLocal
        ) {
            super(location);
            this.hasParameterList = hasParameterList;
            this.prefix = prefix;
            this.hasPrefix = hasPrefix;
            this.prefixLocation = copyLoc(prefixLocation);
            this.prefixLocal = prefixLocal;
            this.name = name;
            this.nameLocation = nameLocation.copy();
            this.parameters = list(parameters);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                visitTypeOrPacks(visitor, parameters);
            }
        }
    }

    public static class AstTypeTable extends AstType {
        public List<AstTableProp> props;
        public AstTableIndexer indexer;
        public boolean isExact;

        public AstTypeTable(Location location, List<AstTableProp> props, AstTableIndexer indexer, boolean isExact) {
            super(location);
            this.props = list(props);
            this.indexer = indexer;
            this.isExact = isExact;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstTableProp prop : props) {
                    prop.type.visit(visitor);
                }
                if (indexer != null) {
                    indexer.indexType.visit(visitor);
                    indexer.resultType.visit(visitor);
                }
            }
        }
    }

    public static class AstTypeFunction extends AstType {
        public List<AstAttr> attributes;
        public List<AstGenericType> generics;
        public List<AstGenericTypePack> genericPacks;
        public AstTypeList argTypes;
        public List<AstArgumentName> argNames;
        public AstTypePack returnTypes;

        public AstTypeFunction(
            Location location,
            List<AstGenericType> generics,
            List<AstGenericTypePack> genericPacks,
            AstTypeList argTypes,
            List<AstArgumentName> argNames,
            AstTypePack returnTypes
        ) {
            this(location, new ArrayList<>(), generics, genericPacks, argTypes, argNames, returnTypes);
        }

        public AstTypeFunction(
            Location location,
            List<AstAttr> attributes,
            List<AstGenericType> generics,
            List<AstGenericTypePack> genericPacks,
            AstTypeList argTypes,
            List<AstArgumentName> argNames,
            AstTypePack returnTypes
        ) {
            super(location);
            this.attributes = list(attributes);
            this.generics = list(generics);
            this.genericPacks = list(genericPacks);
            this.argTypes = argTypes;
            this.argNames = list(argNames);
            this.returnTypes = returnTypes;
            if (!(this.argNames.isEmpty() || this.argNames.size() == argTypes.types.size())) {
                throw new IllegalStateException();
            }
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                visitTypeList(visitor, argTypes);
                returnTypes.visit(visitor);
            }
        }

        public boolean isCheckedFunction() {
            for (AstAttr attr : attributes) {
                if (attr.type == AstAttr.Type.Checked) {
                    return true;
                }
            }
            return false;
        }

        public boolean hasAttribute(AstAttr.Type attributeType) {
            return getAttribute(attributeType) != null;
        }

        public AstAttr getAttribute(AstAttr.Type attributeType) {
            return findAttribute(attributes, attributeType);
        }
    }

    public static class AstTypeTypeof extends AstType {
        public AstExpr expr;

        public AstTypeTypeof(Location location, AstExpr expr) {
            super(location);
            this.expr = expr;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                expr.visit(visitor);
            }
        }
    }

    public static class AstTypeOptional extends AstType {
        public AstTypeOptional(Location location) {
            super(location);
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstTypeUnion extends AstType {
        public List<AstType> types;

        public AstTypeUnion(Location location, List<AstType> types) {
            super(location);
            this.types = list(types);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstType type : types) {
                    type.visit(visitor);
                }
            }
        }
    }

    public static class AstTypeIntersection extends AstType {
        public List<AstType> types;

        public AstTypeIntersection(Location location, List<AstType> types) {
            super(location);
            this.types = list(types);
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstType type : types) {
                    type.visit(visitor);
                }
            }
        }
    }

    public static class AstTypeError extends AstType {
        public List<AstType> types;
        public boolean isMissing;
        public int messageIndex;

        public AstTypeError(Location location, List<AstType> types, boolean isMissing, int messageIndex) {
            super(location);
            this.types = list(types);
            this.isMissing = isMissing;
            this.messageIndex = messageIndex;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstType type : types) {
                    type.visit(visitor);
                }
            }
        }
    }

    public static class AstTypeSingletonBool extends AstType {
        public boolean value;

        public AstTypeSingletonBool(Location location, boolean value) {
            super(location);
            this.value = value;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstTypeSingletonString extends AstType {
        public final String value;

        public AstTypeSingletonString(Location location, String value) {
            super(location);
            this.value = value;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static class AstTypeGroup extends AstType {
        public AstType type;

        public AstTypeGroup(Location location, AstType type) {
            super(location);
            this.type = type;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                type.visit(visitor);
            }
        }
    }

    public static abstract class AstTypePack extends AstNode {
        public AstTypePack(Location location) {
            super(location);
        }
    }

    public static class AstTypePackExplicit extends AstTypePack {
        public AstTypeList typeList;

        public AstTypePackExplicit(Location location, AstTypeList typeList) {
            super(location);
            this.typeList = typeList;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                for (AstType type : typeList.types) {
                    type.visit(visitor);
                }
                if (typeList.tailType != null) {
                    typeList.tailType.visit(visitor);
                }
            }
        }
    }

    public static class AstTypePackVariadic extends AstTypePack {
        public AstType variadicType;

        public AstTypePackVariadic(Location location, AstType variadicType) {
            super(location);
            this.variadicType = variadicType;
        }

        @Override
        public void visit(AstVisitor visitor) {
            if (visitor.visit(this)) {
                variadicType.visit(visitor);
            }
        }
    }

    public static class AstTypePackGeneric extends AstTypePack {
        public String genericName;

        public AstTypePackGeneric(Location location, String name) {
            super(location);
            this.genericName = name;
        }

        @Override
        public void visit(AstVisitor visitor) {
            visitor.visit(this);
        }
    }

    public static String toString(AstExprUnary.Op op) {
        switch (op) {
            case Minus:
                return "-";
            case Not:
                return "not";
            case Len:
                return "#";
            default:
                throw new IllegalStateException();
        }
    }

    public static String toString(AstExprBinary.Op op) {
        switch (op) {
            case Add:
                return "+";
            case Sub:
                return "-";
            case Mul:
                return "*";
            case Div:
                return "/";
            case FloorDiv:
                return "//";
            case Mod:
                return "%";
            case Pow:
                return "^";
            case Concat:
                return "..";
            case CompareNe:
                return "~=";
            case CompareEq:
                return "==";
            case CompareLt:
                return "<";
            case CompareLe:
                return "<=";
            case CompareGt:
                return ">";
            case CompareGe:
                return ">=";
            case And:
                return "and";
            case Or:
                return "or";
            default:
                throw new IllegalStateException();
        }
    }

    public static boolean isLValue(AstExpr expr) {
        return expr instanceof AstExprLocal || expr instanceof AstExprGlobal || expr instanceof AstExprIndexName || expr instanceof AstExprIndexExpr;
    }

    public static boolean isConstantLiteral(AstExpr expr) {
        return expr instanceof AstExprConstantNil || expr instanceof AstExprConstantBool || expr instanceof AstExprConstantNumber
            || expr instanceof AstExprConstantString;
    }

    public static boolean isLiteralTable(AstExpr expr) {
        if (!(expr instanceof AstExprTable table)) {
            return false;
        }
        for (AstExprTable.Item item : table.items) {
            switch (item.kind) {
                case General:
                    return false;
                case Record:
                case List:
                    if (!isConstantLiteral(item.value) && !isLiteralTable(item.value)) {
                        return false;
                    }
                    break;
            }
        }
        return true;
    }

    public static String getIdentifier(AstExpr node) {
        if (node instanceof AstExprGlobal expr) {
            return expr.name;
        }
        if (node instanceof AstExprLocal expr) {
            return expr.local.name;
        }
        return null;
    }

    public static Location getLocation(AstTypeList typeList) {
        Location result = new Location();
        if (!typeList.types.isEmpty()) {
            result = new Location(typeList.types.get(0).location, typeList.types.get(typeList.types.size() - 1).location);
        }
        if (typeList.tailType != null) {
            result.end = typeList.tailType.location.end.copy();
        }
        return result;
    }

    public static Location getLocation(List<? extends AstNode> array) {
        if (array.isEmpty()) {
            return new Location();
        }
        return new Location(array.get(0).location.begin, array.get(array.size() - 1).location.end);
    }

    private static AstAttr findAttribute(List<AstAttr> attributes, AstAttr.Type attributeType) {
        for (AstAttr attribute : attributes) {
            if (attribute.type == attributeType) {
                return attribute;
            }
        }
        return null;
    }

    private static void visitTypeList(AstVisitor visitor, AstTypeList list) {
        for (AstType ty : list.types) {
            ty.visit(visitor);
        }
        if (list.tailType != null) {
            list.tailType.visit(visitor);
        }
    }

    private static void visitTypeOrPacks(AstVisitor visitor, List<AstTypeOrPack> arrayOfTypeOrPack) {
        for (AstTypeOrPack param : arrayOfTypeOrPack) {
            if (param.type != null) {
                param.type.visit(visitor);
            } else {
                param.typePack.visit(visitor);
            }
        }
    }

    private static boolean cstrEq(String data, String key) {
        int i = 0;
        int dl = data.length();
        int kl = key.length();
        while (i < dl && i < kl) {
            char a = data.charAt(i);
            char b = key.charAt(i);
            if (a == 0 || b == 0) {
                return a == 0 && b == 0;
            }
            if (a != b) {
                return false;
            }
            i++;
        }
        boolean aEnd = i >= dl || data.charAt(i) == 0;
        boolean bEnd = i >= kl || key.charAt(i) == 0;
        return aEnd && bEnd;
    }

    private static Location copyLoc(Location location) {
        return location == null ? null : location.copy();
    }

    static <T> List<T> list(List<T> src) {
        return src == null ? new ArrayList<>() : new ArrayList<>(src);
    }
}
