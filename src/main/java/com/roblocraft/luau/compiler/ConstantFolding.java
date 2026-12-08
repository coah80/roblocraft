package com.roblocraft.luau.compiler;

import com.roblocraft.luau.ast.Ast;
import com.roblocraft.luau.ast.AstNameTable;
import com.roblocraft.luau.bytecode.Bytecode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public class ConstantFolding {
    private static final int kConstantFoldStringLimit = 4096;

    private ConstantFolding() {
    }

    public static class Constant {
        public enum Type {
            Type_Unknown,
            Type_Nil,
            Type_Boolean,
            Type_Number,
            Type_Integer,
            Type_Vectorf,
            Type_Vectord,
            Type_String,
            Type_Table
        }

        public Type type = Type.Type_Unknown;
        public int stringLength = 0;
        public boolean valueBoolean;
        public double valueNumber;
        public long valueInteger64;
        public float[] valueVectorf = new float[4];
        public double[] valueVectord = new double[4];
        public int valueTable;
        public String valueString = null;

        public Constant() {
        }

        public Constant copy() {
            Constant c = new Constant();
            c.type = type;
            c.stringLength = stringLength;
            c.valueBoolean = valueBoolean;
            c.valueNumber = valueNumber;
            c.valueInteger64 = valueInteger64;
            System.arraycopy(valueVectorf, 0, c.valueVectorf, 0, 4);
            System.arraycopy(valueVectord, 0, c.valueVectord, 0, 4);
            c.valueTable = valueTable;
            c.valueString = valueString;
            return c;
        }

        public boolean isTruthful() {
            return type != Type.Type_Nil && !(type == Type.Type_Boolean && !valueBoolean);
        }

        public String getString() {
            if (type != Type.Type_String) {
                throw new IllegalStateException();
            }
            if (valueString == null || stringLength == 0) {
                return "";
            }
            if (valueString.length() == stringLength) {
                return valueString;
            }
            return valueString.substring(0, stringLength);
        }
    }

    public enum TableConstantKind {
        ConstantTable,
        NotConstant
    }

    public static class ExprConstantChange {
        public Ast.AstExpr key = null;
        public Constant oldValue = new Constant();
        public boolean wasAbsent = false;
    }

    public static class LocalConstantChange {
        public Ast.AstLocal key = null;
        public Constant oldValue = new Constant();
        public boolean wasAbsent = false;
    }

    public static void buildTableConstantMap(IdentityHashMap<Ast.AstLocal, TableConstantKind> result, IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables, Ast.AstNode root) {
        TableMutationTracker tracker = new TableMutationTracker(variables);
        root.visit(tracker);
        for (var entry : variables.entrySet()) {
            Ast.AstLocal local = entry.getKey();
            ValueTracking.Variable variable = entry.getValue();
            if (variable.written) {
                continue;
            }
            if (variable.init == null || unwrapExprOfType(variable.init, Ast.AstExprTable.class) == null) {
                continue;
            }
            if (!tracker.escaped.contains(local)) {
                result.put(local, TableConstantKind.ConstantTable);
            }
        }
    }

    public static void undoChanges(IdentityHashMap<Ast.AstExpr, Constant> constants, List<ExprConstantChange> changes) {
        for (int i = changes.size() - 1; i >= 0; i--) {
            ExprConstantChange it = changes.get(i);
            if (it.wasAbsent) {
                Constant old = constants.get(it.key);
                if (old != null) {
                    old.type = Constant.Type.Type_Unknown;
                }
            } else {
                constants.put(it.key, it.oldValue.copy());
            }
        }
    }

    public static void undoChangesLocals(IdentityHashMap<Ast.AstLocal, Constant> locals, List<LocalConstantChange> changes) {
        for (int i = changes.size() - 1; i >= 0; i--) {
            LocalConstantChange it = changes.get(i);
            if (it.wasAbsent) {
                Constant old = locals.get(it.key);
                if (old != null) {
                    old.type = Constant.Type.Type_Unknown;
                }
            } else {
                locals.put(it.key, it.oldValue.copy());
            }
        }
    }

    public static void foldConstants(
        IdentityHashMap<Ast.AstExpr, Constant> constants,
        IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables,
        IdentityHashMap<Ast.AstLocal, Constant> locals,
        IdentityHashMap<Ast.AstExprCall, Integer> builtins,
        boolean foldLibraryK,
        boolean vectorDoublePrecision,
        CompileOptions.LibraryMemberConstantCallback libraryMemberConstantCb,
        Ast.AstNode root,
        AstNameTable stringTable,
        IdentityHashMap<Ast.AstLocal, TableConstantKind> tableConstants,
        List<ExprConstantChange> exprChangeLog,
        List<LocalConstantChange> localChangeLog
    ) {
        ConstantVisitor visitor = new ConstantVisitor(constants, variables, locals, builtins, foldLibraryK, vectorDoublePrecision, libraryMemberConstantCb, stringTable, tableConstants, exprChangeLog, localChangeLog);
        root.visit(visitor);
    }

    public static void foldConstants(
        IdentityHashMap<Ast.AstExpr, Constant> constants,
        IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables,
        IdentityHashMap<Ast.AstLocal, Constant> locals,
        IdentityHashMap<Ast.AstExprCall, Integer> builtins,
        boolean foldLibraryK,
        boolean vectorDoublePrecision,
        CompileOptions.LibraryMemberConstantCallback libraryMemberConstantCb,
        Ast.AstNode root,
        AstNameTable stringTable,
        IdentityHashMap<Ast.AstLocal, TableConstantKind> tableConstants
    ) {
        foldConstants(constants, variables, locals, builtins, foldLibraryK, vectorDoublePrecision, libraryMemberConstantCb, root, stringTable, tableConstants, null, null);
    }

    public static boolean isConstantTrue(IdentityHashMap<Ast.AstExpr, Constant> constants, Ast.AstExpr node) {
        Constant cv = constants.get(node);
        return cv != null && cv.type != Constant.Type.Type_Unknown && cv.isTruthful();
    }

    public static boolean isConstantFalse(IdentityHashMap<Ast.AstExpr, Constant> constants, Ast.AstExpr node) {
        Constant cv = constants.get(node);
        return cv != null && cv.type != Constant.Type.Type_Unknown && !cv.isTruthful();
    }

    public static boolean alwaysTerminates(IdentityHashMap<Ast.AstExpr, Constant> constants, Ast.AstStat node) {
        Ast.AstStatBlock block = node.as(Ast.AstStatBlock.class);
        if (block != null) {
            for (int i = 0; i < block.body.size(); i++) {
                if (alwaysTerminates(constants, block.body.get(i))) {
                    return true;
                }
            }
            return false;
        }
        if (node.is(Ast.AstStatReturn.class)) {
            return true;
        }
        if (node.is(Ast.AstStatBreak.class) || node.is(Ast.AstStatContinue.class)) {
            return true;
        }
        Ast.AstStatIf stat = node.as(Ast.AstStatIf.class);
        if (stat != null) {
            if (isConstantTrue(constants, stat.condition)) {
                return alwaysTerminates(constants, stat.thenbody);
            }
            if (isConstantFalse(constants, stat.condition) && stat.elsebody != null) {
                return alwaysTerminates(constants, stat.elsebody);
            }
            return stat.elsebody != null && alwaysTerminates(constants, stat.thenbody) && alwaysTerminates(constants, stat.elsebody);
        }
        return false;
    }

    public static <T extends Ast.AstExpr> T unwrapExprOfType(Ast.AstExpr node, Class<T> type) {
        if (type.isInstance(node)) {
            return type.cast(node);
        }
        Ast.AstExprGroup group = node.as(Ast.AstExprGroup.class);
        if (group != null) {
            return unwrapExprOfType(group.expr, type);
        }
        Ast.AstExprTypeAssertion assertion = node.as(Ast.AstExprTypeAssertion.class);
        if (assertion != null) {
            return unwrapExprOfType(assertion.expr, type);
        }
        return null;
    }

    private static boolean nameIs(String name, String literal) {
        return name != null && name.equals(literal);
    }

    private static boolean sameBytes(Constant la, Constant ra) {
        if (la.stringLength != ra.stringLength) {
            return false;
        }
        int n = la.stringLength;
        if (n == 0) {
            return true;
        }
        String a = la.valueString;
        String b = ra.valueString;
        for (int i = 0; i < n; i++) {
            if (a.charAt(i) != b.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static void copyInto(Constant dst, Constant src) {
        dst.type = src.type;
        dst.stringLength = src.stringLength;
        dst.valueBoolean = src.valueBoolean;
        dst.valueNumber = src.valueNumber;
        dst.valueInteger64 = src.valueInteger64;
        System.arraycopy(src.valueVectorf, 0, dst.valueVectorf, 0, 4);
        System.arraycopy(src.valueVectord, 0, dst.valueVectord, 0, 4);
        dst.valueTable = src.valueTable;
        dst.valueString = src.valueString;
    }

    private static boolean constantsEqual(Constant la, Constant ra) {
        switch (la.type) {
            case Type_Nil:
                return ra.type == Constant.Type.Type_Nil;
            case Type_Boolean:
                return ra.type == Constant.Type.Type_Boolean && la.valueBoolean == ra.valueBoolean;
            case Type_Number:
                return ra.type == Constant.Type.Type_Number && la.valueNumber == ra.valueNumber;
            case Type_Vectorf:
                return ra.type == Constant.Type.Type_Vectorf && la.valueVectorf[0] == ra.valueVectorf[0] && la.valueVectorf[1] == ra.valueVectorf[1] && la.valueVectorf[2] == ra.valueVectorf[2] && la.valueVectorf[3] == ra.valueVectorf[3];
            case Type_Vectord:
                return ra.type == Constant.Type.Type_Vectord && la.valueVectord[0] == ra.valueVectord[0] && la.valueVectord[1] == ra.valueVectord[1] && la.valueVectord[2] == ra.valueVectord[2] && la.valueVectord[3] == ra.valueVectord[3];
            case Type_String:
                return ra.type == Constant.Type.Type_String && sameBytes(la, ra);
            case Type_Table:
                return ra.type == Constant.Type.Type_Table && la.valueTable == ra.valueTable;
            case Type_Integer:
            default:
                return false;
        }
    }

    private static boolean vectorsDifferOnlyInW(Constant la, Constant ra) {
        if (la.type == Constant.Type.Type_Vectorf && ra.type == Constant.Type.Type_Vectorf) {
            return la.valueVectorf[0] == ra.valueVectorf[0] && la.valueVectorf[1] == ra.valueVectorf[1] && la.valueVectorf[2] == ra.valueVectorf[2] && la.valueVectorf[3] != ra.valueVectorf[3];
        }
        if (la.type == Constant.Type.Type_Vectord && ra.type == Constant.Type.Type_Vectord) {
            return la.valueVectord[0] == ra.valueVectord[0] && la.valueVectord[1] == ra.valueVectord[1] && la.valueVectord[2] == ra.valueVectord[2] && la.valueVectord[3] != ra.valueVectord[3];
        }
        return false;
    }

    static final long kDefaultNaNBits = 0xfff8000000000000L;
    static final int kDefaultNaNBitsF = 0xffc00000;

    static double nanResult(double first, double second) {
        if (first != first)
            return first;
        if (second != second)
            return second;
        return Double.longBitsToDouble(kDefaultNaNBits);
    }

    static float nanResultF(float first, float second) {
        if (first != first)
            return first;
        if (second != second)
            return second;
        return Float.intBitsToFloat(kDefaultNaNBitsF);
    }

    static double numAdd(double a, double b) {
        double r = a + b;
        return r != r ? nanResult(b, a) : r;
    }

    static double numSub(double a, double b) {
        double r = a - b;
        return r != r ? nanResult(a, b) : r;
    }

    static double numMul(double a, double b) {
        double r = a * b;
        return r != r ? nanResult(b, a) : r;
    }

    static double numMulLeftFirst(double a, double b) {
        double r = a * b;
        return r != r ? nanResult(a, b) : r;
    }

    static double numDiv(double a, double b) {
        double r = a / b;
        return r != r ? nanResult(a, b) : r;
    }

    static double numNeg(double a) {
        return Double.longBitsToDouble(Double.doubleToRawLongBits(a) ^ 0x8000000000000000L);
    }

    static double numFloor(double a) {
        if (a != a)
            return a;
        return Math.floor(a);
    }

    static double numMod(double a, double b) {
        return numSub(a, numMul(numFloor(numDiv(a, b)), b));
    }

    static boolean isOddInteger(double y) {
        double ay = Math.abs(y);
        if (!(ay < 9007199254740992.0) || Math.floor(ay) != ay)
            return false;
        return ((long) ay & 1) != 0;
    }

    static double numPow(double x, double y) {
        if (y == 0.0)
            return 1.0;
        if (x == 1.0)
            return 1.0;
        if (y != y)
            return x != x ? x : y;
        if (x != x)
            return isOddInteger(y) ? Double.longBitsToDouble(Double.doubleToRawLongBits(x) & 0x7fffffffffffffffL) : x;
        double r = com.roblocraft.luau.vm.CMath.pow(x, y);
        return r != r ? Double.longBitsToDouble(kDefaultNaNBits) : r;
    }

    static float fltAdd(float a, float b) {
        float r = a + b;
        return r != r ? nanResultF(b, a) : r;
    }

    static float fltSub(float a, float b) {
        float r = a - b;
        return r != r ? nanResultF(a, b) : r;
    }

    static float fltMul(float a, float b) {
        float r = a * b;
        return r != r ? nanResultF(b, a) : r;
    }

    static float fltDiv(float a, float b) {
        float r = a / b;
        return r != r ? nanResultF(a, b) : r;
    }

    static float fltNeg(float a) {
        return Float.intBitsToFloat(Float.floatToRawIntBits(a) ^ 0x80000000);
    }

    private static void setVF(Constant result, float x, float y, float z, float w) {
        result.type = Constant.Type.Type_Vectorf;
        result.valueVectorf[0] = x;
        result.valueVectorf[1] = y;
        result.valueVectorf[2] = z;
        result.valueVectorf[3] = w;
    }

    private static void setVD(Constant result, double x, double y, double z, double w) {
        result.type = Constant.Type.Type_Vectord;
        result.valueVectord[0] = x;
        result.valueVectord[1] = y;
        result.valueVectord[2] = z;
        result.valueVectord[3] = w;
    }

    private static float floorF(float a, float b) {
        float q = fltDiv(a, b);
        if (q != q)
            return q;
        return (float) Math.floor(q);
    }

    private static double floorD(double a, double b) {
        return numFloor(numDiv(a, b));
    }

    private static void foldUnary(Constant result, Ast.AstExprUnary.Op op, Constant arg) {
        switch (op) {
            case Not:
                if (arg.type != Constant.Type.Type_Unknown) {
                    result.type = Constant.Type.Type_Boolean;
                    result.valueBoolean = !arg.isTruthful();
                }
                break;
            case Minus:
                if (arg.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Number;
                    result.valueNumber = numNeg(arg.valueNumber);
                } else if (arg.type == Constant.Type.Type_Vectorf) {
                    setVF(result, fltNeg(arg.valueVectorf[0]), fltNeg(arg.valueVectorf[1]), fltNeg(arg.valueVectorf[2]), fltNeg(arg.valueVectorf[3]));
                } else if (arg.type == Constant.Type.Type_Vectord) {
                    setVD(result, numNeg(arg.valueVectord[0]), numNeg(arg.valueVectord[1]), numNeg(arg.valueVectord[2]), numNeg(arg.valueVectord[3]));
                }
                break;
            case Len:
                if (arg.type == Constant.Type.Type_String) {
                    result.type = Constant.Type.Type_Number;
                    result.valueNumber = (double) arg.stringLength;
                }
                break;
            default:
                break;
        }
    }

    private static void foldBinary(Constant result, Ast.AstExprBinary.Op op, Constant la, Constant ra, AstNameTable stringTable) {
        switch (op) {
            case Add:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Number;
                    result.valueNumber = numAdd(la.valueNumber, ra.valueNumber);
                } else if (la.type == Constant.Type.Type_Vectorf && ra.type == Constant.Type.Type_Vectorf) {
                    setVF(result, fltAdd(la.valueVectorf[0], ra.valueVectorf[0]), fltAdd(la.valueVectorf[1], ra.valueVectorf[1]), fltAdd(la.valueVectorf[2], ra.valueVectorf[2]), fltAdd(la.valueVectorf[3], ra.valueVectorf[3]));
                } else if (la.type == Constant.Type.Type_Vectord && ra.type == Constant.Type.Type_Vectord) {
                    setVD(result, numAdd(la.valueVectord[0], ra.valueVectord[0]), numAdd(la.valueVectord[1], ra.valueVectord[1]), numAdd(la.valueVectord[2], ra.valueVectord[2]), numAdd(la.valueVectord[3], ra.valueVectord[3]));
                }
                break;
            case Sub:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Number;
                    result.valueNumber = numSub(la.valueNumber, ra.valueNumber);
                } else if (la.type == Constant.Type.Type_Vectorf && ra.type == Constant.Type.Type_Vectorf) {
                    setVF(result, fltSub(la.valueVectorf[0], ra.valueVectorf[0]), fltSub(la.valueVectorf[1], ra.valueVectorf[1]), fltSub(la.valueVectorf[2], ra.valueVectorf[2]), fltSub(la.valueVectorf[3], ra.valueVectorf[3]));
                } else if (la.type == Constant.Type.Type_Vectord && ra.type == Constant.Type.Type_Vectord) {
                    setVD(result, numSub(la.valueVectord[0], ra.valueVectord[0]), numSub(la.valueVectord[1], ra.valueVectord[1]), numSub(la.valueVectord[2], ra.valueVectord[2]), numSub(la.valueVectord[3], ra.valueVectord[3]));
                }
                break;
            case Mul:
                foldMulDiv(result, la, ra, false, false);
                break;
            case Div:
                foldMulDiv(result, la, ra, true, false);
                break;
            case FloorDiv:
                foldMulDiv(result, la, ra, true, true);
                break;
            case Mod:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Number;
                    result.valueNumber = numMod(la.valueNumber, ra.valueNumber);
                }
                break;
            case Pow:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Number;
                    result.valueNumber = numPow(la.valueNumber, ra.valueNumber);
                }
                break;
            case Concat:
                if (la.type == Constant.Type.Type_String && ra.type == Constant.Type.Type_String && (long) la.stringLength + ra.stringLength <= kConstantFoldStringLimit) {
                    result.type = Constant.Type.Type_String;
                    result.stringLength = la.stringLength + ra.stringLength;
                    if (la.stringLength == 0) {
                        result.valueString = ra.valueString;
                    } else if (ra.stringLength == 0) {
                        result.valueString = la.valueString;
                    } else {
                        String tmp = la.getString() + ra.getString();
                        result.valueString = stringTable.getOrAdd(tmp);
                    }
                }
                break;
            case CompareNe:
                if (la.type != Constant.Type.Type_Unknown && ra.type != Constant.Type.Type_Unknown && !vectorsDifferOnlyInW(la, ra)) {
                    result.type = Constant.Type.Type_Boolean;
                    result.valueBoolean = !constantsEqual(la, ra);
                }
                break;
            case CompareEq:
                if (la.type != Constant.Type.Type_Unknown && ra.type != Constant.Type.Type_Unknown && !vectorsDifferOnlyInW(la, ra)) {
                    result.type = Constant.Type.Type_Boolean;
                    result.valueBoolean = constantsEqual(la, ra);
                }
                break;
            case CompareLt:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Boolean;
                    result.valueBoolean = la.valueNumber < ra.valueNumber;
                }
                break;
            case CompareLe:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Boolean;
                    result.valueBoolean = la.valueNumber <= ra.valueNumber;
                }
                break;
            case CompareGt:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Boolean;
                    result.valueBoolean = la.valueNumber > ra.valueNumber;
                }
                break;
            case CompareGe:
                if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
                    result.type = Constant.Type.Type_Boolean;
                    result.valueBoolean = la.valueNumber >= ra.valueNumber;
                }
                break;
            case And:
                if (la.type != Constant.Type.Type_Unknown) {
                    copyInto(result, la.isTruthful() ? ra : la);
                }
                break;
            case Or:
                if (la.type != Constant.Type.Type_Unknown) {
                    copyInto(result, la.isTruthful() ? la : ra);
                }
                break;
            default:
                break;
        }
    }

    private static void foldMulDiv(Constant result, Constant la, Constant ra, boolean div, boolean floor) {
        if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Number) {
            if (!div) {
                result.type = Constant.Type.Type_Number;
                result.valueNumber = numMul(la.valueNumber, ra.valueNumber);
            } else if (!floor) {
                result.type = Constant.Type.Type_Number;
                result.valueNumber = numDiv(la.valueNumber, ra.valueNumber);
            } else {
                result.type = Constant.Type.Type_Number;
                result.valueNumber = floorD(la.valueNumber, ra.valueNumber);
            }
            return;
        }
        if (la.type == Constant.Type.Type_Vectorf && ra.type == Constant.Type.Type_Vectorf) {
            boolean hadW = la.valueVectorf[3] != 0.0f || ra.valueVectorf[3] != 0.0f;
            float x = combF(la.valueVectorf[0], ra.valueVectorf[0], div, floor);
            float y = combF(la.valueVectorf[1], ra.valueVectorf[1], div, floor);
            float z = combF(la.valueVectorf[2], ra.valueVectorf[2], div, floor);
            float w = combF(la.valueVectorf[3], ra.valueVectorf[3], div, floor);
            if (w == 0.0f || hadW) {
                setVF(result, x, y, z, w);
            }
            return;
        }
        if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Vectorf) {
            float s = (float) la.valueNumber;
            boolean hadW = ra.valueVectorf[3] != 0.0f;
            float x = combF(s, ra.valueVectorf[0], div, floor);
            float y = combF(s, ra.valueVectorf[1], div, floor);
            float z = combF(s, ra.valueVectorf[2], div, floor);
            float w = combF(s, ra.valueVectorf[3], div, floor);
            if (w == 0.0f || hadW) {
                setVF(result, x, y, z, w);
            }
            return;
        }
        if (la.type == Constant.Type.Type_Vectorf && ra.type == Constant.Type.Type_Number) {
            float s = (float) ra.valueNumber;
            boolean hadW = la.valueVectorf[3] != 0.0f;
            float x = combF(la.valueVectorf[0], s, div, floor);
            float y = combF(la.valueVectorf[1], s, div, floor);
            float z = combF(la.valueVectorf[2], s, div, floor);
            float w = combF(la.valueVectorf[3], s, div, floor);
            if (w == 0.0f || hadW) {
                setVF(result, x, y, z, w);
            }
            return;
        }
        if (la.type == Constant.Type.Type_Vectord && ra.type == Constant.Type.Type_Vectord) {
            boolean hadW = la.valueVectord[3] != 0.0 || ra.valueVectord[3] != 0.0;
            double x = combD(la.valueVectord[0], ra.valueVectord[0], div, floor);
            double y = combD(la.valueVectord[1], ra.valueVectord[1], div, floor);
            double z = combD(la.valueVectord[2], ra.valueVectord[2], div, floor);
            double w = combD(la.valueVectord[3], ra.valueVectord[3], div, floor);
            if (w == 0.0 || hadW) {
                setVD(result, x, y, z, w);
            }
            return;
        }
        if (la.type == Constant.Type.Type_Number && ra.type == Constant.Type.Type_Vectord) {
            boolean hadW = ra.valueVectord[3] != 0.0;
            double x = combD(la.valueNumber, ra.valueVectord[0], div, floor);
            double y = combD(la.valueNumber, ra.valueVectord[1], div, floor);
            double z = combD(la.valueNumber, ra.valueVectord[2], div, floor);
            double w = combD(la.valueNumber, ra.valueVectord[3], div, floor);
            if (w == 0.0 || hadW) {
                setVD(result, x, y, z, w);
            }
            return;
        }
        if (la.type == Constant.Type.Type_Vectord && ra.type == Constant.Type.Type_Number) {
            boolean hadW = la.valueVectord[3] != 0.0;
            double x = combD(la.valueVectord[0], ra.valueNumber, div, floor);
            double y = combD(la.valueVectord[1], ra.valueNumber, div, floor);
            double z = combD(la.valueVectord[2], ra.valueNumber, div, floor);
            double w = combD(la.valueVectord[3], ra.valueNumber, div, floor);
            if (w == 0.0 || hadW) {
                setVD(result, x, y, z, w);
            }
        }
    }

    private static float combF(float a, float b, boolean div, boolean floor) {
        if (!div) {
            return fltMul(a, b);
        }
        if (!floor) {
            return fltDiv(a, b);
        }
        return floorF(a, b);
    }

    private static double combD(double a, double b, boolean div, boolean floor) {
        if (!div) {
            return numMul(a, b);
        }
        if (!floor) {
            return numDiv(a, b);
        }
        return floorD(a, b);
    }

    private static void foldInterpString(Constant result, Ast.AstExprInterpString expr, IdentityHashMap<Ast.AstExpr, Constant> constants, AstNameTable stringTable) {
        long resultLength = 0;
        for (int index = 0; index < expr.strings.size(); index++) {
            resultLength += expr.strings.get(index).length();
            if (index < expr.expressions.size()) {
                Constant c = constants.get(expr.expressions.get(index));
                resultLength += c.stringLength;
            }
        }
        if (resultLength > kConstantFoldStringLimit) {
            return;
        }
        result.type = Constant.Type.Type_String;
        result.stringLength = (int) resultLength;
        if (resultLength == 0) {
            result.valueString = "";
            return;
        }
        StringBuilder tmp = new StringBuilder((int) resultLength);
        for (int index = 0; index < expr.strings.size(); index++) {
            tmp.append(expr.strings.get(index));
            if (index < expr.expressions.size()) {
                Constant c = constants.get(expr.expressions.get(index));
                tmp.append(c.valueString, 0, c.stringLength);
            }
        }
        result.type = Constant.Type.Type_String;
        result.stringLength = (int) resultLength;
        result.valueString = stringTable.getOrAdd(tmp.toString());
    }

    private static final class TableMutationTracker extends Ast.AstVisitor {
        final IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables;
        final Set<Ast.AstLocal> escaped = Collections.newSetFromMap(new IdentityHashMap<>());

        TableMutationTracker(IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables) {
            this.variables = variables;
        }

        void markEscaped(Ast.AstExpr expr) {
            for (;;) {
                Ast.AstExprLocal local = expr.as(Ast.AstExprLocal.class);
                if (local != null) {
                    escaped.add(local.local);
                    return;
                }
                Ast.AstExprGroup group = expr.as(Ast.AstExprGroup.class);
                if (group != null) {
                    expr = group.expr;
                    continue;
                }
                Ast.AstExprTypeAssertion assertion = expr.as(Ast.AstExprTypeAssertion.class);
                if (assertion != null) {
                    expr = assertion.expr;
                    continue;
                }
                Ast.AstExprInstantiate inst = expr.as(Ast.AstExprInstantiate.class);
                if (inst != null) {
                    expr = inst.expr;
                    continue;
                }
                Ast.AstExprIfElse ifElse = expr.as(Ast.AstExprIfElse.class);
                if (ifElse != null) {
                    markEscaped(ifElse.trueExpr);
                    expr = ifElse.falseExpr;
                    continue;
                }
                Ast.AstExprBinary bin = expr.as(Ast.AstExprBinary.class);
                if (bin != null && (bin.op == Ast.AstExprBinary.Op.And || bin.op == Ast.AstExprBinary.Op.Or)) {
                    markEscaped(bin.left);
                    expr = bin.right;
                    continue;
                }
                return;
            }
        }

        void markEscapedTableIndex(Ast.AstExpr expr, boolean isLvalue) {
            Ast.AstExprIndexName idxName = expr.as(Ast.AstExprIndexName.class);
            if (idxName != null) {
                markEscaped(idxName.expr);
                return;
            }
            Ast.AstExprIndexExpr idx = expr.as(Ast.AstExprIndexExpr.class);
            if (idx != null) {
                markEscaped(idx.expr);
                if (isLvalue) {
                    markEscaped(idx.index);
                }
            }
        }

        @Override
        public boolean visit(Ast.AstExprCall node) {
            for (Ast.AstExpr arg : node.args) {
                markEscaped(arg);
            }
            if (node.self) {
                markEscapedTableIndex(node.func, false);
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstExprTable node) {
            for (Ast.AstExprTable.Item item : node.items) {
                if (item.key != null) {
                    markEscaped(item.key);
                }
                markEscaped(item.value);
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatLocal node) {
            int n = Math.min(node.values.size(), node.vars.size());
            for (int i = 0; i < n; i++) {
                markEscaped(node.values.get(i));
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatAssign node) {
            for (Ast.AstExpr rhs : node.values) {
                markEscaped(rhs);
            }
            for (Ast.AstExpr lhs : node.vars) {
                markEscapedTableIndex(lhs, true);
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatCompoundAssign node) {
            markEscapedTableIndex(node.var, true);
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatFunction node) {
            markEscapedTableIndex(node.name, true);
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatForIn node) {
            for (Ast.AstExpr expr : node.values) {
                markEscaped(expr);
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatReturn node) {
            for (Ast.AstExpr expr : node.list) {
                markEscaped(expr);
            }
            return true;
        }
    }

    private static final class ConstantVisitor extends Ast.AstVisitor {
        final IdentityHashMap<Ast.AstExpr, Constant> constants;
        final IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables;
        final IdentityHashMap<Ast.AstLocal, Constant> locals;
        final IdentityHashMap<Ast.AstExprCall, Integer> builtins;
        final boolean foldLibraryK;
        final boolean vectorDoublePrecision;
        final CompileOptions.LibraryMemberConstantCallback libraryMemberConstantCb;
        final AstNameTable stringTable;
        final ArrayList<HashMap<String, Constant>> constantTables = new ArrayList<>();
        final boolean wasEmpty;
        final ArrayList<Constant> builtinArgs = new ArrayList<>();
        final IdentityHashMap<Ast.AstLocal, TableConstantKind> constantTableLocals;
        final IdentityHashMap<Ast.AstLocal, Constant> tableLocals = new IdentityHashMap<>();
        final List<ExprConstantChange> exprChangeLog;
        final List<LocalConstantChange> localChangeLog;

        ConstantVisitor(
            IdentityHashMap<Ast.AstExpr, Constant> constants,
            IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables,
            IdentityHashMap<Ast.AstLocal, Constant> locals,
            IdentityHashMap<Ast.AstExprCall, Integer> builtins,
            boolean foldLibraryK,
            boolean vectorDoublePrecision,
            CompileOptions.LibraryMemberConstantCallback libraryMemberConstantCb,
            AstNameTable stringTable,
            IdentityHashMap<Ast.AstLocal, TableConstantKind> constantTableLocals,
            List<ExprConstantChange> exprChangeLog,
            List<LocalConstantChange> localChangeLog
        ) {
            this.constants = constants;
            this.variables = variables;
            this.locals = locals;
            this.builtins = builtins;
            this.foldLibraryK = foldLibraryK;
            this.vectorDoublePrecision = vectorDoublePrecision;
            this.libraryMemberConstantCb = libraryMemberConstantCb;
            this.stringTable = stringTable;
            this.constantTableLocals = constantTableLocals;
            this.exprChangeLog = exprChangeLog;
            this.localChangeLog = localChangeLog;
            this.wasEmpty = constants.isEmpty() && locals.isEmpty();
        }

        Constant analyze(Ast.AstExpr node) {
            Constant result = new Constant();
            Ast.AstExprGroup group = node.as(Ast.AstExprGroup.class);
            if (group != null) {
                result = analyze(group.expr);
            } else if (node.is(Ast.AstExprConstantNil.class)) {
                result.type = Constant.Type.Type_Nil;
            } else if (node.as(Ast.AstExprConstantBool.class) instanceof Ast.AstExprConstantBool expr) {
                result.type = Constant.Type.Type_Boolean;
                result.valueBoolean = expr.value;
            } else if (node.as(Ast.AstExprConstantNumber.class) instanceof Ast.AstExprConstantNumber expr) {
                result.type = Constant.Type.Type_Number;
                result.valueNumber = expr.value;
            } else if (node.as(Ast.AstExprConstantInteger.class) instanceof Ast.AstExprConstantInteger expr) {
                result.type = Constant.Type.Type_Integer;
                result.valueInteger64 = expr.value;
            } else if (node.as(Ast.AstExprConstantString.class) instanceof Ast.AstExprConstantString expr) {
                result.type = Constant.Type.Type_String;
                result.valueString = expr.value;
                result.stringLength = expr.value.length();
            } else if (node.as(Ast.AstExprLocal.class) instanceof Ast.AstExprLocal expr) {
                Constant l = locals.get(expr.local);
                if (l != null) {
                    result = l.copy();
                } else {
                    Constant t = tableLocals.get(expr.local);
                    if (t != null) {
                        result = t.copy();
                    }
                }
            } else if (node.is(Ast.AstExprGlobal.class) || node.is(Ast.AstExprVarargs.class)) {
            } else if (node.as(Ast.AstExprCall.class) instanceof Ast.AstExprCall expr) {
                analyze(expr.func);
                Integer bfid = builtins != null ? builtins.get(expr) : null;
                if (bfid != null && bfid != Bytecode.LBF_NONE) {
                    int offset = builtinArgs.size();
                    boolean canFold = true;
                    for (int i = 0; i < expr.args.size(); i++) {
                        Constant ac = analyze(expr.args.get(i));
                        if (ac.type == Constant.Type.Type_Unknown || ac.type == Constant.Type.Type_Table) {
                            canFold = false;
                        } else {
                            builtinArgs.add(ac);
                        }
                    }
                    if (canFold) {
                        Constant[] slice = new Constant[expr.args.size()];
                        for (int i = 0; i < slice.length; i++) {
                            slice[i] = builtinArgs.get(offset + i);
                        }
                        result = BuiltinFolding.foldBuiltin(stringTable, bfid, slice, expr.args.size(), vectorDoublePrecision);
                    }
                    while (builtinArgs.size() > offset) {
                        builtinArgs.remove(builtinArgs.size() - 1);
                    }
                } else {
                    for (int i = 0; i < expr.args.size(); i++) {
                        analyze(expr.args.get(i));
                    }
                }
            } else if (node.as(Ast.AstExprIndexName.class) instanceof Ast.AstExprIndexName expr) {
                Constant value = analyze(expr.expr);
                if (value.type == Constant.Type.Type_Table) {
                    if (value.valueTable < constantTables.size()) {
                        HashMap<String, Constant> props = constantTables.get(value.valueTable);
                        Constant prop = props.get(expr.index);
                        if (prop != null) {
                            result = prop.copy();
                        }
                    }
                } else if (value.type == Constant.Type.Type_Vectorf) {
                    if (nameIs(expr.index, "x") || nameIs(expr.index, "X")) {
                        result.type = Constant.Type.Type_Number;
                        result.valueNumber = value.valueVectorf[0];
                    } else if (nameIs(expr.index, "y") || nameIs(expr.index, "Y")) {
                        result.type = Constant.Type.Type_Number;
                        result.valueNumber = value.valueVectorf[1];
                    } else if (nameIs(expr.index, "z") || nameIs(expr.index, "Z")) {
                        result.type = Constant.Type.Type_Number;
                        result.valueNumber = value.valueVectorf[2];
                    }
                } else if (value.type == Constant.Type.Type_Vectord) {
                    if (nameIs(expr.index, "x") || nameIs(expr.index, "X")) {
                        result.type = Constant.Type.Type_Number;
                        result.valueNumber = value.valueVectord[0];
                    } else if (nameIs(expr.index, "y") || nameIs(expr.index, "Y")) {
                        result.type = Constant.Type.Type_Number;
                        result.valueNumber = value.valueVectord[1];
                    } else if (nameIs(expr.index, "z") || nameIs(expr.index, "Z")) {
                        result.type = Constant.Type.Type_Number;
                        result.valueNumber = value.valueVectord[2];
                    }
                } else if (foldLibraryK) {
                    Ast.AstExprGlobal eg = expr.expr.as(Ast.AstExprGlobal.class);
                    if (eg != null) {
                        if (nameIs(eg.name, "math")) {
                            result = BuiltinFolding.foldBuiltinMath(expr.index);
                        }
                        if (libraryMemberConstantCb != null && result.type == Constant.Type.Type_Unknown) {
                            libraryMemberConstantCb.libraryMemberConstant(eg.name, expr.index, new CompileConstant(result));
                            if (vectorDoublePrecision && result.type == Constant.Type.Type_Vectorf) {
                                Constant copy = result.copy();
                                result.type = Constant.Type.Type_Vectord;
                                result.valueVectord[0] = copy.valueVectorf[0];
                                result.valueVectord[1] = copy.valueVectorf[1];
                                result.valueVectord[2] = copy.valueVectorf[2];
                                result.valueVectord[3] = copy.valueVectorf[3];
                            } else if (!vectorDoublePrecision && result.type == Constant.Type.Type_Vectord) {
                                Constant copy = result.copy();
                                result.type = Constant.Type.Type_Vectorf;
                                result.valueVectorf[0] = (float) copy.valueVectord[0];
                                result.valueVectorf[1] = (float) copy.valueVectord[1];
                                result.valueVectorf[2] = (float) copy.valueVectord[2];
                                result.valueVectorf[3] = (float) copy.valueVectord[3];
                            }
                        }
                    }
                }
            } else if (node.as(Ast.AstExprIndexExpr.class) instanceof Ast.AstExprIndexExpr expr) {
                Constant indexVal = analyze(expr.index);
                Constant tableVal = analyze(expr.expr);
                if (tableVal.type == Constant.Type.Type_Table && indexVal.type == Constant.Type.Type_String) {
                    if (tableVal.valueTable < constantTables.size() && indexVal.stringLength != 0) {
                        HashMap<String, Constant> props = constantTables.get(tableVal.valueTable);
                        String indexName = stringTable.getOrAdd(indexVal.valueString, indexVal.stringLength);
                        Constant prop = props.get(indexName);
                        if (prop != null) {
                            result = prop.copy();
                        }
                    }
                }
            } else if (node.as(Ast.AstExprFunction.class) instanceof Ast.AstExprFunction expr) {
                expr.body.visit(this);
            } else if (node.as(Ast.AstExprTable.class) instanceof Ast.AstExprTable expr) {
                HashMap<String, Constant> props = new HashMap<>();
                for (int i = 0; i < expr.items.size(); i++) {
                    Ast.AstExprTable.Item item = expr.items.get(i);
                    Constant valueVal = analyze(item.value);
                    if (item.key != null) {
                        Constant keyVal = analyze(item.key);
                        if (keyVal.type == Constant.Type.Type_String && valueVal.type != Constant.Type.Type_Unknown && valueVal.type != Constant.Type.Type_Table && keyVal.stringLength != 0) {
                            String constKey = stringTable.getOrAdd(keyVal.valueString, keyVal.stringLength);
                            props.put(constKey, valueVal.copy());
                        }
                    }
                }
                if (props.size() == expr.items.size()) {
                    result.type = Constant.Type.Type_Table;
                    result.valueTable = constantTables.size();
                    constantTables.add(props);
                }
            } else if (node.as(Ast.AstExprUnary.class) instanceof Ast.AstExprUnary expr) {
                Constant arg = analyze(expr.expr);
                if (arg.type != Constant.Type.Type_Unknown) {
                    foldUnary(result, expr.op, arg);
                }
            } else if (node.as(Ast.AstExprBinary.class) instanceof Ast.AstExprBinary expr) {
                Constant left = analyze(expr.left);
                Constant right = analyze(expr.right);
                if (left.type != Constant.Type.Type_Unknown) {
                    foldBinary(result, expr.op, left, right, stringTable);
                }
            } else if (node.as(Ast.AstExprTypeAssertion.class) instanceof Ast.AstExprTypeAssertion expr) {
                result = analyze(expr.expr);
            } else if (node.as(Ast.AstExprIfElse.class) instanceof Ast.AstExprIfElse expr) {
                Constant cond = analyze(expr.condition);
                Constant trueExpr = analyze(expr.trueExpr);
                Constant falseExpr = analyze(expr.falseExpr);
                if (cond.type != Constant.Type.Type_Unknown) {
                    result = cond.isTruthful() ? trueExpr : falseExpr;
                }
            } else if (node.as(Ast.AstExprInterpString.class) instanceof Ast.AstExprInterpString expr) {
                boolean onlyConstantSubExpr = true;
                for (Ast.AstExpr expression : expr.expressions) {
                    if (analyze(expression).type != Constant.Type.Type_String) {
                        onlyConstantSubExpr = false;
                    }
                }
                if (onlyConstantSubExpr) {
                    foldInterpString(result, expr, constants, stringTable);
                }
            } else if (node.as(Ast.AstExprInstantiate.class) instanceof Ast.AstExprInstantiate expr) {
                result = analyze(expr.expr);
            }
            recordExpr(node, result);
            return result;
        }

        void recordExpr(Ast.AstExpr key, Constant value) {
            if (value.type == Constant.Type.Type_Table) {
                return;
            }
            if (value.type != Constant.Type.Type_Unknown) {
                logExpr(key, null);
                constants.put(key, value.copy());
            } else if (!wasEmpty) {
                Constant old = constants.get(key);
                if (old != null) {
                    logExpr(key, old);
                    old.type = Constant.Type.Type_Unknown;
                }
            }
        }

        void recordLocalConst(Ast.AstLocal key, Constant value) {
            if (value.type == Constant.Type.Type_Table) {
                return;
            }
            if (value.type != Constant.Type.Type_Unknown) {
                logLocal(key, null);
                locals.put(key, value.copy());
            } else if (!wasEmpty) {
                Constant old = locals.get(key);
                if (old != null) {
                    logLocal(key, old);
                    old.type = Constant.Type.Type_Unknown;
                }
            }
        }

        void logExpr(Ast.AstExpr key, Constant existing) {
            if (exprChangeLog == null) {
                return;
            }
            Constant old = existing != null ? existing : constants.get(key);
            ExprConstantChange change = new ExprConstantChange();
            change.key = key;
            change.oldValue = old != null ? old.copy() : new Constant();
            change.wasAbsent = old == null;
            exprChangeLog.add(change);
        }

        void logLocal(Ast.AstLocal key, Constant existing) {
            if (localChangeLog == null) {
                return;
            }
            Constant old = existing != null ? existing : locals.get(key);
            LocalConstantChange change = new LocalConstantChange();
            change.key = key;
            change.oldValue = old != null ? old.copy() : new Constant();
            change.wasAbsent = old == null;
            localChangeLog.add(change);
        }

        void recordValue(Ast.AstLocal local, Constant value) {
            ValueTracking.Variable v = variables.get(local);
            if (v == null) {
                throw new IllegalStateException();
            }
            if (!v.written) {
                if (value.type == Constant.Type.Type_Table) {
                    v.constant = false;
                    tableLocals.put(local, value.copy());
                } else {
                    v.constant = value.type != Constant.Type.Type_Unknown;
                    recordLocalConst(local, value);
                }
            }
        }

        @Override
        public boolean visit(Ast.AstExpr node) {
            analyze(node);
            return false;
        }

        void recordLocal(Ast.AstLocal local, Ast.AstExpr value) {
            Constant arg = analyze(value);
            if (arg.type == Constant.Type.Type_Table) {
                TableConstantKind kind = constantTableLocals.get(local);
                if (kind == TableConstantKind.ConstantTable) {
                    recordValue(local, arg);
                } else {
                    recordValue(local, new Constant());
                }
            } else {
                recordValue(local, arg);
            }
        }

        @Override
        public boolean visit(Ast.AstStatLocal node) {
            int n = Math.min(node.vars.size(), node.values.size());
            for (int i = 0; i < n; i++) {
                Ast.AstExpr rhs = node.values.get(i);
                Constant arg = analyze(rhs);
                if (arg.type == Constant.Type.Type_Table) {
                    Ast.AstLocal local = node.vars.get(i);
                    TableConstantKind kind = constantTableLocals.get(local);
                    if (kind == TableConstantKind.ConstantTable) {
                        recordValue(local, arg);
                    } else {
                        recordValue(local, new Constant());
                    }
                } else {
                    recordValue(node.vars.get(i), arg);
                }
            }
            if (node.vars.size() > node.values.size()) {
                Ast.AstExpr last = node.values.isEmpty() ? null : node.values.get(node.values.size() - 1);
                boolean multRet = last != null && (last.is(Ast.AstExprCall.class) || last.is(Ast.AstExprVarargs.class));
                if (!multRet) {
                    for (int i = node.values.size(); i < node.vars.size(); i++) {
                        Constant nil = new Constant();
                        nil.type = Constant.Type.Type_Nil;
                        recordValue(node.vars.get(i), nil);
                    }
                }
            } else {
                for (int i = node.vars.size(); i < node.values.size(); i++) {
                    analyze(node.values.get(i));
                }
            }
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatIf node) {
            if (node.conditionLocal != null) {
                recordLocal(node.conditionLocal, node.condition);
                node.thenbody.visit(this);
                if (node.elsebody != null) {
                    node.elsebody.visit(this);
                }
                return false;
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstExprIfElse node) {
            if (node.conditionLocal != null) {
                recordLocal(node.conditionLocal, node.condition);
            }
            analyze(node);
            return false;
        }
    }
}
