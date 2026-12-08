package com.roblocraft.luau.compiler;

import static com.roblocraft.luau.bytecode.Bytecode.*;

import com.roblocraft.luau.ast.Ast.*;
import com.roblocraft.luau.ast.Location;
import com.roblocraft.luau.bytecode.BytecodeBuilder;
import com.roblocraft.luau.compiler.ValueTracking.Global;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Types {
    private Types() {}

    static final boolean LuauCompileRecursiveAliases = true;
    static final boolean LuauIntegerFastcalls = false;

    public static final class BuiltinAstTypes {
        final AstTypeReference booleanType = builtinRef("boolean");
        final AstTypeReference numberType = builtinRef("number");
        final AstTypeReference integerType = builtinRef("integer");
        final AstTypeReference stringType = builtinRef("string");
        final AstTypeReference vectorType = builtinRef("vector");

        final AstTypeReference hostVectorType;

        public BuiltinAstTypes(String hostVectorType) {
            this.hostVectorType = builtinRef(hostVectorType);
        }

        static AstTypeReference builtinRef(String name) {
            return new AstTypeReference(new Location(), null, false, name, null, new Location(), false, new ArrayList<>(), null);
        }

        boolean isBuiltin(AstTypeReference ref) {
            return ref == booleanType || ref == numberType || ref == integerType || ref == stringType || ref == vectorType || ref == hostVectorType;
        }
    }

    static boolean isGeneric(String name, List<AstGenericType> generics) {
        for (AstGenericType gt : generics)
            if (namesEqual(gt.name, name))
                return true;

        return false;
    }

    static boolean namesEqual(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    static int getPrimitiveType(String name) {
        if (name == null)
            return LBC_TYPE_INVALID;
        if (name.equals("nil"))
            return LBC_TYPE_NIL;
        else if (name.equals("boolean"))
            return LBC_TYPE_BOOLEAN;
        else if (name.equals("number"))
            return LBC_TYPE_NUMBER;
        else if (name.equals("integer"))
            return LBC_TYPE_INTEGER;
        else if (name.equals("string"))
            return LBC_TYPE_STRING;
        else if (name.equals("thread"))
            return LBC_TYPE_THREAD;
        else if (name.equals("buffer"))
            return LBC_TYPE_BUFFER;
        else if (name.equals("vector"))
            return LBC_TYPE_VECTOR;
        else if (name.equals("any") || name.equals("unknown"))
            return LBC_TYPE_ANY;
        else
            return LBC_TYPE_INVALID;
    }

    static int getType(
        AstType ty,
        List<AstGenericType> generics,
        Map<String, AstStatTypeAlias> typeAliases,
        String hostVectorType,
        Map<String, Integer> userdataTypes,
        BytecodeBuilder bytecode,
        Set<String> seenAliases,
        BuiltinAstTypes builtinTypes
    ) {
        if (ty instanceof AstTypeReference ref) {
            if (ref.hasPrefix)
                return LBC_TYPE_ANY;

            AstStatTypeAlias alias = builtinTypes.isBuiltin(ref) ? null : typeAliases.get(ref.name);
            if (alias != null) {
                if (seenAliases.contains(alias.name)) {
                    if (!LuauCompileRecursiveAliases)
                        seenAliases.clear();

                    return LBC_TYPE_ANY;
                } else if (LuauCompileRecursiveAliases) {
                    seenAliases.add(ref.name);
                    int type = getType(alias.type, alias.generics, typeAliases, hostVectorType, userdataTypes, bytecode, seenAliases, builtinTypes);
                    seenAliases.remove(ref.name);
                    return type;
                } else {
                    seenAliases.add(ref.name);
                    return getType(alias.type, alias.generics, typeAliases, hostVectorType, userdataTypes, bytecode, seenAliases, builtinTypes);
                }
            }

            if (isGeneric(ref.name, generics))
                return LBC_TYPE_ANY;

            if (hostVectorType != null && hostVectorType.equals(ref.name))
                return LBC_TYPE_VECTOR;

            int prim = getPrimitiveType(ref.name);
            if (prim != LBC_TYPE_INVALID)
                return prim;

            Integer userdataIndex = builtinTypes.isBuiltin(ref) ? null : userdataTypes.get(ref.name);
            if (userdataIndex != null) {
                bytecode.useUserdataType(userdataIndex);
                return LBC_TYPE_TAGGED_USERDATA_BASE + userdataIndex;
            }

            return LBC_TYPE_USERDATA;
        } else if (ty instanceof AstTypeTable) {
            return LBC_TYPE_TABLE;
        } else if (ty instanceof AstTypeFunction) {
            return LBC_TYPE_FUNCTION;
        } else if (ty instanceof AstTypeUnion un) {
            boolean optional = false;
            int type = LBC_TYPE_INVALID;

            for (AstType ety : un.types) {
                int et = getType(ety, generics, typeAliases, hostVectorType, userdataTypes, bytecode, seenAliases, builtinTypes);

                if (et == LBC_TYPE_NIL) {
                    optional = true;
                    continue;
                }

                if (type == LBC_TYPE_INVALID) {
                    type = et;
                    continue;
                }

                if (type != et)
                    return LBC_TYPE_ANY;
            }

            if (type == LBC_TYPE_INVALID)
                return LBC_TYPE_ANY;

            return type | ((optional && (type != LBC_TYPE_ANY)) ? LBC_TYPE_OPTIONAL_BIT : 0);
        } else if (ty instanceof AstTypeIntersection) {
            return LBC_TYPE_ANY;
        } else if (ty instanceof AstTypeGroup group) {
            return getType(group.type, generics, typeAliases, hostVectorType, userdataTypes, bytecode, seenAliases, builtinTypes);
        } else if (ty instanceof AstTypeOptional) {
            return LBC_TYPE_NIL;
        } else if (ty instanceof AstTypeSingletonBool) {
            return LBC_TYPE_BOOLEAN;
        } else if (ty instanceof AstTypeSingletonString) {
            return LBC_TYPE_STRING;
        }

        return LBC_TYPE_ANY;
    }

    static String getFunctionType(
        AstExprFunction func,
        Map<String, AstStatTypeAlias> typeAliases,
        String hostVectorType,
        Map<String, Integer> userdataTypes,
        BytecodeBuilder bytecode,
        BuiltinAstTypes builtinTypes
    ) {
        boolean self = func.self != null;

        StringBuilder typeInfo = new StringBuilder(func.args.size() + (self ? 1 : 0) + 2);

        typeInfo.append((char) LBC_TYPE_FUNCTION);
        typeInfo.append((char) ((self ? 1 : 0) + func.args.size() & 0xFF));

        if (self)
            typeInfo.append((char) LBC_TYPE_TABLE);

        boolean haveNonAnyParam = false;
        for (AstLocal arg : func.args) {
            Set<String> seenAliases = new HashSet<>();
            int ty = arg.annotation != null
                ? getType(arg.annotation, func.generics, typeAliases, hostVectorType, userdataTypes, bytecode, seenAliases, builtinTypes)
                : LBC_TYPE_ANY;

            if (ty != LBC_TYPE_ANY)
                haveNonAnyParam = true;

            typeInfo.append((char) (ty & 0xFF));
        }

        if (!haveNonAnyParam)
            return "";

        return typeInfo.toString();
    }

    static boolean isMatchingGlobal(Map<String, Global> globals, AstExpr node, String name) {
        if (node instanceof AstExprGlobal expr)
            return ValueTracking.getGlobalState(globals, expr.name) == Global.Default && name.equals(expr.name);

        return false;
    }

    static boolean isMatchingGlobalMember(Map<String, Global> globals, AstExprIndexName expr, String library, String member) {
        if (expr.expr instanceof AstExprGlobal object)
            return ValueTracking.getGlobalState(globals, object.name) == Global.Default && library.equals(object.name) && member.equals(expr.index);

        return false;
    }

    static final class TypeMapVisitor extends AstVisitor {
        final IdentityHashMap<AstExprFunction, String> functionTypes;
        final IdentityHashMap<AstLocal, Integer> localTypes;
        final IdentityHashMap<AstExpr, Integer> exprTypes;
        final String hostVectorType;
        final Map<String, Integer> userdataTypes;
        final BuiltinAstTypes builtinTypes;
        final Map<AstExprCall, Integer> builtinCalls;
        final Map<String, Global> globals;
        final CompileOptions.LibraryMemberTypeCallback libraryMemberTypeCb;
        final BytecodeBuilder bytecode;

        final HashMap<String, AstStatTypeAlias> typeAliases = new HashMap<>();
        final ArrayList<Map.Entry<String, AstStatTypeAlias>> typeAliasStack = new ArrayList<>();
        final IdentityHashMap<AstLocal, AstType> resolvedLocals = new IdentityHashMap<>();
        final IdentityHashMap<AstExpr, AstType> resolvedExprs = new IdentityHashMap<>();
        final IdentityHashMap<AstLocal, AstType> functionReturnTypes = new IdentityHashMap<>();

        TypeMapVisitor(
            IdentityHashMap<AstExprFunction, String> functionTypes,
            IdentityHashMap<AstLocal, Integer> localTypes,
            IdentityHashMap<AstExpr, Integer> exprTypes,
            String hostVectorType,
            Map<String, Integer> userdataTypes,
            BuiltinAstTypes builtinTypes,
            Map<AstExprCall, Integer> builtinCalls,
            Map<String, Global> globals,
            CompileOptions.LibraryMemberTypeCallback libraryMemberTypeCb,
            BytecodeBuilder bytecode
        ) {
            this.functionTypes = functionTypes;
            this.localTypes = localTypes;
            this.exprTypes = exprTypes;
            this.hostVectorType = hostVectorType;
            this.userdataTypes = userdataTypes;
            this.builtinTypes = builtinTypes;
            this.builtinCalls = builtinCalls;
            this.globals = globals;
            this.libraryMemberTypeCb = libraryMemberTypeCb;
            this.bytecode = bytecode;
        }

        int pushTypeAliases(AstStatBlock block) {
            int aliasStackTop = typeAliasStack.size();

            for (AstStat stat : block.body)
                if (stat instanceof AstStatTypeAlias alias) {
                    AstStatTypeAlias prevAlias = typeAliases.get(alias.name);

                    typeAliasStack.add(new java.util.AbstractMap.SimpleEntry<>(alias.name, prevAlias));
                    typeAliases.put(alias.name, alias);
                }

            return aliasStackTop;
        }

        void popTypeAliases(int aliasStackTop) {
            while (typeAliasStack.size() > aliasStackTop) {
                Map.Entry<String, AstStatTypeAlias> top = typeAliasStack.get(typeAliasStack.size() - 1);

                typeAliases.put(top.getKey(), top.getValue());
                typeAliasStack.remove(typeAliasStack.size() - 1);
            }
        }

        AstType resolveAliases_DEPRECATED(AstType ty) {
            if (ty instanceof AstTypeReference ref) {
                if (ref.hasPrefix)
                    return ty;

                AstStatTypeAlias alias = builtinTypes.isBuiltin(ref) ? null : typeAliases.get(ref.name);
                if (alias != null)
                    return alias.type;
            }

            return ty;
        }

        AstTableIndexer tryGetTableIndexer(AstExpr expr) {
            AstType type = resolvedExprs.get(expr);
            if (type != null) {
                if (type instanceof AstTypeTable tableTy)
                    return tableTy.indexer;
            }

            return null;
        }

        int recordResolvedType(AstExpr expr, AstType ty) {
            ty = resolveAliases_DEPRECATED(ty);

            resolvedExprs.put(expr, ty);

            Set<String> seenAliases = new HashSet<>();
            int bty = getType(ty, List.of(), typeAliases, hostVectorType, userdataTypes, bytecode, seenAliases, builtinTypes);
            exprTypes.put(expr, bty);
            return bty;
        }

        int recordResolvedType(AstLocal local, AstType ty) {
            ty = resolveAliases_DEPRECATED(ty);

            resolvedLocals.put(local, ty);

            Set<String> seenAliases = new HashSet<>();
            int bty = getType(ty, List.of(), typeAliases, hostVectorType, userdataTypes, bytecode, seenAliases, builtinTypes);

            if (bty != LBC_TYPE_ANY)
                localTypes.put(local, bty);

            return bty;
        }

        @Override
        public boolean visit(AstStatBlock node) {
            int aliasStackTop = pushTypeAliases(node);

            for (AstStat stat : node.body)
                stat.visit(this);

            popTypeAliases(aliasStackTop);

            return false;
        }

        @Override
        public boolean visit(AstStatRepeat node) {
            int aliasStackTop = pushTypeAliases(node.body);

            for (AstStat stat : node.body.body)
                stat.visit(this);

            node.condition.visit(this);

            popTypeAliases(aliasStackTop);

            return false;
        }

        @Override
        public boolean visit(AstStatFor node) {
            recordResolvedType(node.var, builtinTypes.numberType);

            return true;
        }

        @Override
        public boolean visit(AstStatForIn node) {
            for (AstExpr expr : node.values)
                expr.visit(this);

            if (node.vars.size() == 2 && node.values.size() == 1) {
                AstExpr value0 = node.values.get(0);
                if (value0 instanceof AstExprCall call && call.args.size() == 1) {
                    AstExpr func = call.func;
                    AstExpr arg = call.args.get(0);

                    if (isMatchingGlobal(globals, func, "ipairs")) {
                        AstTableIndexer indexer = tryGetTableIndexer(arg);
                        if (indexer != null) {
                            recordResolvedType(node.vars.get(0), builtinTypes.numberType);
                            recordResolvedType(node.vars.get(1), indexer.resultType);
                        }
                    } else if (isMatchingGlobal(globals, func, "pairs")) {
                        AstTableIndexer indexer = tryGetTableIndexer(arg);
                        if (indexer != null) {
                            recordResolvedType(node.vars.get(0), indexer.indexType);
                            recordResolvedType(node.vars.get(1), indexer.resultType);
                        }
                    }
                } else {
                    AstTableIndexer indexer = tryGetTableIndexer(value0);
                    if (indexer != null) {
                        recordResolvedType(node.vars.get(0), indexer.indexType);
                        recordResolvedType(node.vars.get(1), indexer.resultType);
                    }
                }
            }

            for (int i = 0; i < node.vars.size(); i++) {
                AstLocal var = node.vars.get(i);

                AstType annotation = var.annotation;
                if (annotation != null)
                    recordResolvedType(var, annotation);
            }

            node.body.visit(this);

            return false;
        }

        @Override
        public boolean visit(AstStatLocalFunction node) {
            if (node.func.returnAnnotation != null) {
                if (node.func.returnAnnotation instanceof AstTypePackExplicit type) {
                    if (type.typeList.types.size() >= 1)
                        functionReturnTypes.put(node.name, type.typeList.types.get(0));
                }
            }

            return true;
        }

        @Override
        public boolean visit(AstExprFunction node) {
            String type = getFunctionType(node, typeAliases, hostVectorType, userdataTypes, bytecode, builtinTypes);

            if (!type.isEmpty())
                functionTypes.put(node, type);

            return true;
        }

        @Override
        public boolean visit(AstExprLocal node) {
            AstLocal local = node.local;

            AstType annotation = local.annotation;
            if (annotation != null) {
                int ty = recordResolvedType(node, annotation);

                if (ty != LBC_TYPE_ANY)
                    localTypes.put(local, ty);
            } else {
                AstType type = resolvedLocals.get(local);
                if (type != null)
                    localTypes.put(local, recordResolvedType(node, type));
            }

            return false;
        }

        @Override
        public boolean visit(AstStatLocal node) {
            for (AstExpr expr : node.values)
                expr.visit(this);

            for (int i = 0; i < node.vars.size(); i++) {
                AstLocal var = node.vars.get(i);

                if (var.annotation == null) {
                    if (i < node.values.size()) {
                        AstType type = resolvedExprs.get(node.values.get(i));
                        if (type != null)
                            resolvedLocals.put(var, type);
                    }
                }
            }

            return false;
        }

        @Override
        public boolean visit(AstStatIf node) {
            if (node.conditionLocal != null && node.conditionLocal.annotation == null) {
                node.condition.visit(this);

                AstType type = resolvedExprs.get(node.condition);
                if (type != null)
                    resolvedLocals.put(node.conditionLocal, type);

                node.thenbody.visit(this);

                if (node.elsebody != null)
                    node.elsebody.visit(this);

                return false;
            }

            return true;
        }

        @Override
        public boolean visit(AstExprIndexExpr node) {
            node.expr.visit(this);
            node.index.visit(this);

            AstTableIndexer indexer = tryGetTableIndexer(node.expr);
            if (indexer != null)
                recordResolvedType(node, indexer.resultType);

            return false;
        }

        @Override
        public boolean visit(AstExprIndexName node) {
            node.expr.visit(this);

            AstType type = resolvedExprs.get(node.expr);
            if (type != null) {
                if (type instanceof AstTypeTable tableTy) {
                    for (AstTableProp prop : tableTy.props) {
                        if (namesEqual(prop.name, node.index)) {
                            recordResolvedType(node, prop.type);
                            return false;
                        }
                    }
                }
            }

            Integer typeBc = exprTypes.get(node.expr);
            if (typeBc != null) {
                if (typeBc == LBC_TYPE_VECTOR) {
                    if ("X".equals(node.index) || "Y".equals(node.index) || "Z".equals(node.index)) {
                        recordResolvedType(node, builtinTypes.numberType);
                        return false;
                    } else if ("x".equals(node.index) || "y".equals(node.index) || "z".equals(node.index)) {
                        recordResolvedType(node, builtinTypes.numberType);
                        return false;
                    }
                }
            }

            if (isMatchingGlobalMember(globals, node, "vector", "zero") || isMatchingGlobalMember(globals, node, "vector", "one")) {
                recordResolvedType(node, builtinTypes.vectorType);
                return false;
            }

            if (libraryMemberTypeCb != null) {
                if (node.expr instanceof AstExprGlobal object) {
                    int ty = libraryMemberTypeCb.libraryMemberType(object.name, node.index);
                    if (ty != LBC_TYPE_ANY) {
                        switch (ty) {
                            case LBC_TYPE_BOOLEAN:
                                resolvedExprs.put(node, builtinTypes.booleanType);
                                break;
                            case LBC_TYPE_NUMBER:
                                resolvedExprs.put(node, builtinTypes.numberType);
                                break;
                            case LBC_TYPE_INTEGER:
                                resolvedExprs.put(node, builtinTypes.integerType);
                                break;
                            case LBC_TYPE_STRING:
                                resolvedExprs.put(node, builtinTypes.stringType);
                                break;
                            case LBC_TYPE_VECTOR:
                                resolvedExprs.put(node, builtinTypes.vectorType);
                                break;
                            default:
                                break;
                        }

                        exprTypes.put(node, ty);
                        return false;
                    }
                }
            }

            return false;
        }

        @Override
        public boolean visit(AstExprUnary node) {
            node.expr.visit(this);

            switch (node.op) {
                case Not:
                    recordResolvedType(node, builtinTypes.booleanType);
                    break;
                case Minus: {
                    AstType type = resolvedExprs.get(node.expr);
                    Integer bcType = exprTypes.get(node.expr);

                    if (type == null || bcType == null)
                        return false;

                    if (bcType == LBC_TYPE_VECTOR)
                        recordResolvedType(node, type);
                    else if (bcType == LBC_TYPE_NUMBER)
                        recordResolvedType(node, type);

                    break;
                }
                case Len:
                    recordResolvedType(node, builtinTypes.numberType);
                    break;
            }

            return false;
        }

        @Override
        public boolean visit(AstExprBinary node) {
            node.left.visit(this);
            node.right.visit(this);

            if (node.op == AstExprBinary.Op.CompareNe || node.op == AstExprBinary.Op.CompareEq || node.op == AstExprBinary.Op.CompareLt
                || node.op == AstExprBinary.Op.CompareLe || node.op == AstExprBinary.Op.CompareGt || node.op == AstExprBinary.Op.CompareGe) {
                recordResolvedType(node, builtinTypes.booleanType);
                return false;
            }

            if (node.op == AstExprBinary.Op.Concat || node.op == AstExprBinary.Op.And || node.op == AstExprBinary.Op.Or)
                return false;

            AstType leftType = resolvedExprs.get(node.left);
            Integer leftBcType = exprTypes.get(node.left);

            if (leftType == null || leftBcType == null)
                return false;

            AstType rightType = resolvedExprs.get(node.right);
            Integer rightBcType = exprTypes.get(node.right);

            if (rightType == null || rightBcType == null)
                return false;

            if (leftBcType == LBC_TYPE_VECTOR)
                recordResolvedType(node, leftType);
            else if (rightBcType == LBC_TYPE_VECTOR)
                recordResolvedType(node, rightType);
            else if (leftBcType == LBC_TYPE_NUMBER && rightBcType == LBC_TYPE_NUMBER)
                recordResolvedType(node, leftType);

            return false;
        }

        @Override
        public boolean visit(AstExprGroup node) {
            node.expr.visit(this);

            AstType type = resolvedExprs.get(node.expr);
            if (type != null)
                recordResolvedType(node, type);

            return false;
        }

        @Override
        public boolean visit(AstExprTypeAssertion node) {
            node.expr.visit(this);

            recordResolvedType(node, node.annotation);

            return false;
        }

        @Override
        public boolean visit(AstExprConstantBool node) {
            recordResolvedType(node, builtinTypes.booleanType);

            return false;
        }

        @Override
        public boolean visit(AstExprConstantNumber node) {
            recordResolvedType(node, builtinTypes.numberType);

            return false;
        }

        @Override
        public boolean visit(AstExprConstantInteger node) {
            recordResolvedType(node, builtinTypes.integerType);

            return false;
        }

        @Override
        public boolean visit(AstExprConstantString node) {
            recordResolvedType(node, builtinTypes.stringType);

            return false;
        }

        @Override
        public boolean visit(AstExprInterpString node) {
            recordResolvedType(node, builtinTypes.stringType);

            return false;
        }

        @Override
        public boolean visit(AstExprIfElse node) {
            node.condition.visit(this);

            if (node.conditionLocal != null && node.conditionLocal.annotation == null) {
                AstType type = resolvedExprs.get(node.condition);
                if (type != null)
                    resolvedLocals.put(node.conditionLocal, type);
            }

            node.trueExpr.visit(this);
            node.falseExpr.visit(this);

            AstType trueType = resolvedExprs.get(node.trueExpr);
            Integer trueBcType = exprTypes.get(node.trueExpr);
            Integer falseBcType = exprTypes.get(node.falseExpr);

            if (trueType != null && trueBcType != null && falseBcType != null && trueBcType.intValue() == falseBcType.intValue())
                recordResolvedType(node, trueType);

            return false;
        }

        @Override
        public boolean visit(AstExprCall node) {
            Integer bfid = builtinCalls.get(node);
            if (bfid != null) {
                switch (bfid) {
                    case LBF_NONE:
                    case LBF_ASSERT:
                    case LBF_RAWSET:
                    case LBF_RAWGET:
                    case LBF_TABLE_INSERT:
                    case LBF_TABLE_UNPACK:
                    case LBF_SELECT_VARARG:
                    case LBF_GETMETATABLE:
                    case LBF_SETMETATABLE:
                    case LBF_BUFFER_WRITEU8:
                    case LBF_BUFFER_WRITEU16:
                    case LBF_BUFFER_WRITEU32:
                    case LBF_BUFFER_WRITEF32:
                    case LBF_BUFFER_WRITEF64:
                    case LBF_BUFFER_WRITEINTEGER:
                        break;
                    case LBF_MATH_ABS:
                    case LBF_MATH_ACOS:
                    case LBF_MATH_ASIN:
                    case LBF_MATH_ATAN2:
                    case LBF_MATH_ATAN:
                    case LBF_MATH_CEIL:
                    case LBF_MATH_COSH:
                    case LBF_MATH_COS:
                    case LBF_MATH_DEG:
                    case LBF_MATH_EXP:
                    case LBF_MATH_FLOOR:
                    case LBF_MATH_FMOD:
                    case LBF_MATH_FREXP:
                    case LBF_MATH_LDEXP:
                    case LBF_MATH_LOG10:
                    case LBF_MATH_LOG:
                    case LBF_MATH_MAX:
                    case LBF_MATH_MIN:
                    case LBF_MATH_MODF:
                    case LBF_MATH_POW:
                    case LBF_MATH_RAD:
                    case LBF_MATH_SINH:
                    case LBF_MATH_SIN:
                    case LBF_MATH_SQRT:
                    case LBF_MATH_TANH:
                    case LBF_MATH_TAN:
                    case LBF_BIT32_ARSHIFT:
                    case LBF_BIT32_BAND:
                    case LBF_BIT32_BNOT:
                    case LBF_BIT32_BOR:
                    case LBF_BIT32_BXOR:
                    case LBF_BIT32_BTEST:
                    case LBF_BIT32_EXTRACT:
                    case LBF_BIT32_LROTATE:
                    case LBF_BIT32_LSHIFT:
                    case LBF_BIT32_REPLACE:
                    case LBF_BIT32_RROTATE:
                    case LBF_BIT32_RSHIFT:
                    case LBF_STRING_BYTE:
                    case LBF_STRING_LEN:
                    case LBF_MATH_CLAMP:
                    case LBF_MATH_SIGN:
                    case LBF_MATH_ROUND:
                    case LBF_BIT32_COUNTLZ:
                    case LBF_BIT32_COUNTRZ:
                    case LBF_RAWLEN:
                    case LBF_BIT32_EXTRACTK:
                    case LBF_TONUMBER:
                    case LBF_BIT32_BYTESWAP:
                    case LBF_BUFFER_READI8:
                    case LBF_BUFFER_READU8:
                    case LBF_BUFFER_READI16:
                    case LBF_BUFFER_READU16:
                    case LBF_BUFFER_READI32:
                    case LBF_BUFFER_READU32:
                    case LBF_BUFFER_READF32:
                    case LBF_BUFFER_READF64:
                    case LBF_VECTOR_MAGNITUDE:
                    case LBF_VECTOR_DOT:
                    case LBF_MATH_LERP:
                        recordResolvedType(node, builtinTypes.numberType);
                        break;

                    case LBF_TYPE:
                    case LBF_STRING_CHAR:
                    case LBF_TYPEOF:
                    case LBF_STRING_SUB:
                    case LBF_TOSTRING:
                        recordResolvedType(node, builtinTypes.stringType);
                        break;

                    case LBF_MATH_ISNAN:
                    case LBF_MATH_ISINF:
                    case LBF_MATH_ISFINITE:
                    case LBF_RAWEQUAL:
                        recordResolvedType(node, builtinTypes.booleanType);
                        break;

                    case LBF_VECTOR:
                    case LBF_VECTOR_NORMALIZE:
                    case LBF_VECTOR_CROSS:
                    case LBF_VECTOR_FLOOR:
                    case LBF_VECTOR_CEIL:
                    case LBF_VECTOR_ABS:
                    case LBF_VECTOR_SIGN:
                    case LBF_VECTOR_CLAMP:
                    case LBF_VECTOR_MIN:
                    case LBF_VECTOR_MAX:
                    case LBF_VECTOR_LERP:
                        recordResolvedType(node, builtinTypes.vectorType);
                        break;

                    case LBF_INTEGER_ADD:
                    case LBF_INTEGER_SUB:
                    case LBF_INTEGER_MOD:
                    case LBF_INTEGER_MUL:
                    case LBF_INTEGER_DIV:
                    case LBF_INTEGER_IDIV:
                    case LBF_INTEGER_UDIV:
                    case LBF_INTEGER_REM:
                    case LBF_INTEGER_UREM:
                    case LBF_INTEGER_MAX:
                    case LBF_INTEGER_MIN:
                    case LBF_INTEGER_BAND:
                    case LBF_INTEGER_BOR:
                    case LBF_INTEGER_BNOT:
                    case LBF_INTEGER_BXOR:
                    case LBF_INTEGER_LSHIFT:
                    case LBF_INTEGER_RSHIFT:
                    case LBF_INTEGER_ARSHIFT:
                    case LBF_INTEGER_LROTATE:
                    case LBF_INTEGER_RROTATE:
                    case LBF_INTEGER_EXTRACT:
                    case LBF_INTEGER_COUNTLZ:
                    case LBF_INTEGER_COUNTRZ:
                    case LBF_INTEGER_BSWAP:
                    case LBF_INTEGER_CLAMP:
                    case LBF_INTEGER_NEG:
                    case LBF_INTEGER_CREATE:
                    case LBF_BUFFER_READINTEGER:
                        if (!LuauIntegerFastcalls)
                            return true;
                        recordResolvedType(node, builtinTypes.integerType);
                        break;

                    case LBF_INTEGER_TONUMBER:
                        if (!LuauIntegerFastcalls)
                            return true;
                        recordResolvedType(node, builtinTypes.numberType);
                        break;

                    case LBF_INTEGER_LT:
                    case LBF_INTEGER_LE:
                    case LBF_INTEGER_GT:
                    case LBF_INTEGER_GE:
                    case LBF_INTEGER_ULT:
                    case LBF_INTEGER_ULE:
                    case LBF_INTEGER_UGT:
                    case LBF_INTEGER_UGE:
                    case LBF_INTEGER_BTEST:
                        if (!LuauIntegerFastcalls)
                            return true;
                        recordResolvedType(node, builtinTypes.booleanType);
                        break;

                    default:
                        break;
                }
            } else {
                if (node.func instanceof AstExprLocal local) {
                    AstType type = functionReturnTypes.get(local.local);
                    if (type != null)
                        recordResolvedType(node, type);
                }
            }

            return true;
        }
    }

    public static void buildTypeMap(
        IdentityHashMap<AstExprFunction, String> functionTypes,
        IdentityHashMap<AstLocal, Integer> localTypes,
        IdentityHashMap<AstExpr, Integer> exprTypes,
        AstNode root,
        String hostVectorType,
        Map<String, Integer> userdataTypes,
        BuiltinAstTypes builtinTypes,
        Map<AstExprCall, Integer> builtinCalls,
        Map<String, Global> globals,
        CompileOptions.LibraryMemberTypeCallback libraryMemberTypeCb,
        BytecodeBuilder bytecode
    ) {
        TypeMapVisitor visitor = new TypeMapVisitor(
            functionTypes, localTypes, exprTypes, hostVectorType, userdataTypes, builtinTypes, builtinCalls, globals, libraryMemberTypeCb, bytecode
        );
        root.visit(visitor);
    }
}
