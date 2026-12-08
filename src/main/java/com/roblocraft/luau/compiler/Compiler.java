package com.roblocraft.luau.compiler;

import static com.roblocraft.luau.bytecode.Bytecode.*;

import com.roblocraft.luau.ast.Ast.*;
import com.roblocraft.luau.ast.AstNameTable;
import com.roblocraft.luau.ast.HotComment;
import com.roblocraft.luau.ast.Location;
import com.roblocraft.luau.ast.ParseError;
import com.roblocraft.luau.ast.ParseErrors;
import com.roblocraft.luau.ast.ParseOptions;
import com.roblocraft.luau.ast.ParseResult;
import com.roblocraft.luau.ast.Parser;
import com.roblocraft.luau.ast.Position;
import com.roblocraft.luau.bytecode.BytecodeBuilder;
import com.roblocraft.luau.compiler.Builtins.Builtin;
import com.roblocraft.luau.compiler.Builtins.BuiltinInfo;
import com.roblocraft.luau.compiler.ConstantFolding.Constant;
import com.roblocraft.luau.compiler.ConstantFolding.ExprConstantChange;
import com.roblocraft.luau.compiler.ConstantFolding.LocalConstantChange;
import com.roblocraft.luau.compiler.ConstantFolding.TableConstantKind;
import com.roblocraft.luau.compiler.ValueTracking.Global;
import com.roblocraft.luau.compiler.ValueTracking.Variable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Compiler {
    private static final int kDefaultAllocPc = -1;
    private static final int kMaxRegisterCount = 255;
    private static final int kMaxUpvalueCount = 200;
    private static final int kMaxLocalCount = 200;
    private static final int kMaxInstructionCount = 1_000_000_000;
    private static final int kInvalidReg = 255;

    private static final int LuauCompileLoopUnrollThreshold = 25;
    private static final int LuauCompileLoopUnrollThresholdMaxBoost = 300;
    private static final int LuauCompileInlineThreshold = 25;
    private static final int LuauCompileInlineThresholdMaxBoost = 300;
    private static final int LuauCompileInlineDepth = 5;

    private static int u8(long v) {
        return (int) (v & 0xFF);
    }

    private static int s16(int v) {
        return (short) v;
    }

    private static String sref(String name) {
        assert name != null;
        return name;
    }

    private static void escapeAndAppend(StringBuilder buffer, String str) {
        if (str.indexOf('%') >= 0) {
            for (int characterIndex = 0; characterIndex < str.length(); ++characterIndex) {
                char character = str.charAt(characterIndex);
                buffer.append(character);

                if (character == '%')
                    buffer.append('%');
            }
        } else
            buffer.append(str);
    }

    public Compiler(BytecodeBuilder bytecode, CompileOptions options, AstNameTable names) {
        this.bytecode = bytecode;
        this.options = options;
        this.builtinTypes = new Types.BuiltinAstTypes(options.vectorType);
        this.names = names;
    }

    boolean atTopLevel() {
        return currentFunction != null && currentFunction.functionDepth == 0 && loops.isEmpty();
    }

    void checkConstant(int constant, Location location) {
        if (constant < 0)
            CompileError.raise(location, "Exceeded constant limit; simplify the code to compile");
    }

    int getLocalReg(AstLocal local) {
        Local l = locals.get(local);

        return l != null && l.allocated ? l.reg : -1;
    }

    int getUpval(AstLocal local) {
        for (int uid = 0; uid < upvals.size(); ++uid)
            if (upvals.get(uid) == local)
                return u8(uid);

        if (upvals.size() >= kMaxUpvalueCount)
            CompileError.raise(
                local.location, "Out of upvalue registers when trying to allocate %s: exceeded limit %d", local.name, kMaxUpvalueCount
            );

        Variable v = variables.get(local);

        if (v != null && v.written) {
            Local l = locals.computeIfAbsent(local, k -> new Local());
            l.captured = true;

            if (l.allocated)
                regCaptured[l.reg] = true;
        }

        upvals.add(local);

        return u8(upvals.size() - 1);
    }

    boolean alwaysTerminates(AstStat node) {
        return ConstantFolding.alwaysTerminates(constants, node);
    }

    void emitLoadK(int target, int cid) {
        assert cid >= 0;

        if (cid < 32768) {
            bytecode.emitAD(LOP_LOADK, target, s16(cid));
        } else {
            bytecode.emitAD(LOP_LOADKX, target, 0);
            bytecode.emitAux(cid);
        }
    }

    AstExpr tryIndexConstantTable(AstExprIndexName expr) {
        AstExprLocal tableLocal = ConstantFolding.unwrapExprOfType(expr.expr, AstExprLocal.class);
        if (tableLocal == null)
            return null;

        Variable lv = variables.get(tableLocal.local);
        if (lv == null || lv.written || lv.init == null)
            return null;

        TableConstantKind tableKind = tableConstants.get(tableLocal.local);
        if (tableKind == null || tableKind != TableConstantKind.ConstantTable)
            return null;

        AstExprTable table = ConstantFolding.unwrapExprOfType(lv.init, AstExprTable.class);
        if (table == null)
            return null;

        AstExpr match = null;

        for (AstExprTable.Item item : table.items) {
            if (item.kind == AstExprTable.Item.Kind.Record || item.kind == AstExprTable.Item.Kind.General) {
                Constant keyConstant = constants.get(item.key);

                if (keyConstant == null) {
                    match = null;
                } else if (keyConstant.type == Constant.Type.Type_String && keyConstant.stringLength != 0) {
                    String keyName = names.getOrAdd(keyConstant.getString());

                    if (keyName.equals(expr.index))
                        match = item.value;
                }
            }
        }

        return match;
    }

    AstExprFunction getFunctionExpr(AstExpr node) {
        if (node instanceof AstExprLocal expr) {
            Variable lv = variables.get(expr.local);

            if (lv == null || lv.written || lv.init == null)
                return null;

            return getFunctionExpr(lv.init);
        } else if (node instanceof AstExprIndexName expr) {
            AstExpr value = tryIndexConstantTable(expr);
            if (value != null)
                return getFunctionExpr(value);

            return null;
        } else if (node instanceof AstExprGroup expr)
            return getFunctionExpr(expr.expr);
        else if (node instanceof AstExprTypeAssertion expr)
            return getFunctionExpr(expr.expr);
        else if (node instanceof AstExprInstantiate expr)
            return getFunctionExpr(expr.expr);
        else
            return node instanceof AstExprFunction f ? f : null;
    }

    int compileFunction(AstExprFunction func, int[] protoflags) {
        assert !functions.containsKey(func);
        assert regTop == 0 && stackSize == 0 && localStack.isEmpty() && upvals.isEmpty();

        try (RegScope rs = new RegScope(this)) {
            int self = func.self != null ? 1 : 0;
            int fid = bytecode.beginFunction(u8(self + func.args.size()), func.vararg);

            setDebugLine(func);

            if (func.vararg)
                bytecode.emitABC(LOP_PREPVARARGS, u8(self + func.args.size()), 0, 0);

            int args = allocReg(func, self + func.args.size());

            if (func.self != null)
                pushLocal(func.self, args, kDefaultAllocPc);

            for (int i = 0; i < func.args.size(); ++i)
                pushLocal(func.args.get(i), u8(args + self + i), kDefaultAllocPc);

            argCount = localStack.size();

            AstStatBlock stat = func.body;

            boolean terminatesEarly = false;
            currentFunction = func;

            for (int i = 0; i < stat.body.size(); ++i) {
                AstStat bodyStat = stat.body.get(i);

                popStatLocals(stat, bodyStat, 0);

                compileStat(bodyStat);

                if (alwaysTerminates(bodyStat)) {
                    terminatesEarly = true;
                    break;
                }
            }

            if (!terminatesEarly) {
                setDebugLineEnd(stat);
                closeLocals(0);

                bytecode.emitABC(LOP_RETURN, 0, 1, 0);
            }

            if (options.optimizationLevel >= 1 && options.debugLevel >= 2)
                gatherConstUpvals(func);

            bytecode.setDebugFunctionLineDefined(func.location.begin.line + 1);

            if (options.debugLevel >= 1 && func.debugname != null)
                bytecode.setDebugFunctionName(sref(func.debugname));

            if (options.debugLevel >= 2 && !upvals.isEmpty()) {
                for (AstLocal l : upvals)
                    bytecode.pushDebugUpval(sref(l.name));
            }

            if (options.typeInfoLevel >= 1) {
                for (AstLocal l : upvals) {
                    int ty = LBC_TYPE_ANY;

                    Integer recordedTy = localTypes.get(l);
                    if (recordedTy != null)
                        ty = recordedTy;

                    bytecode.pushUpvalTypeInfo(ty);
                }
            }

            if (options.optimizationLevel >= 1)
                bytecode.foldJumps();

            boolean[] hasLongJumpError = {false};
            bytecode.expandJumps(hasLongJumpError);

            if (hasLongJumpError[0])
                CompileError.raise(func.location, "Exceeded jump distance limit; simplify the code to compile");

            popLocals(0);

            if (bytecode.getInstructionCount() > kMaxInstructionCount)
                CompileError.raise(func.location, "Exceeded function instruction limit; split the function into parts to compile");

            String funcType = functionTypes.get(func);
            if (funcType != null)
                bytecode.setFunctionTypeInfo(funcType);

            if (func.functionDepth == 0 && !hasLoops)
                protoflags[0] |= LPF_NATIVE_COLD;

            if (func.hasNativeAttribute())
                protoflags[0] |= LPF_NATIVE_FUNCTION;

            if (hasTypeExports && !terminatesEarly && func.functionDepth == 0)
                protoflags[0] |= LPF_USES_EXPORT;

            long costModel = 0;

            bytecode.endFunction(u8(stackSize), u8(upvals.size()), protoflags[0], costModel);

            Function f = functions.computeIfAbsent(func, k -> new Function());
            f.id = fid;
            f.upvals = new ArrayList<>(upvals);

            if (options.optimizationLevel >= 2 && !func.vararg && func.self == null && !getfenvUsed && !setfenvUsed) {
                f.canInline = true;
                f.stackSize = stackSize;
                f.costModel = costModel == 0 ? CostModel.modelCost(func.body, func.args.toArray(new AstLocal[0]), func.args.size(), builtins, constants) : costModel;

                if (alwaysTerminates(func.body)) {
                    ReturnVisitor returnVisitor = new ReturnVisitor(this, func);
                    stat.visit(returnVisitor);
                    f.returnsOne = returnVisitor.returnsOne;

                    f.returnKind = returnVisitor.returnKind;
                    f.returnLocal = returnVisitor.returnLocal;

                    if (f.returnLocal != null) {
                        Local lc = locals.get(f.returnLocal);
                        if (lc != null && lc.captured)
                            f.returnLocalCaptured = true;
                    }
                }
            }

            upvals.clear();
            stackSize = 0;

            freeLocalRegs.clear();

            argCount = 0;

            hasLoops = false;
            hasMultiRet = false;
            currentFunction = null;

            return fid;
        }
    }

    boolean isExprMultRet(AstExpr node) {
        if (!(node instanceof AstExprCall expr))
            return node instanceof AstExprVarargs;

        if (options.optimizationLevel <= 1)
            return true;

        if (isConstant(expr))
            return false;

        if (options.optimizationLevel >= 2) {
            Integer bfid = builtins.get(expr);
            if (bfid != null && bfid != LBF_NONE)
                return Builtins.getBuiltinInfo(bfid).results != 1;
        }

        AstExprFunction func = getFunctionExpr(expr.func);
        Function fi = func != null ? functions.get(func) : null;

        if (fi != null && fi.returnsOne)
            return false;

        return true;
    }

    boolean compileExprTempMultRet(AstExpr node, int target) {
        if (node instanceof AstExprCall expr) {
            if (options.optimizationLevel >= 2 && !isExprMultRet(node)) {
                compileExprTemp(node, target);
                return false;
            }

            try (RegScope rs = new RegScope(this, target)) {
                compileExprCall(expr, target, 0, true, true);
                return true;
            }
        } else if (node instanceof AstExprVarargs expr) {
            try (RegScope rs = new RegScope(this, target)) {
                compileExprVarargs(expr, target, 0, true);
                return true;
            }
        } else {
            compileExprTemp(node, target);
            return false;
        }
    }

    void compileExprTempTop(AstExpr node, int target) {
        try (RegScope rs = new RegScope(this, target + 1)) {
            compileExprTemp(node, target);
        }
    }

    void compileExprVarargs(AstExprVarargs expr, int target, int targetCount) {
        compileExprVarargs(expr, target, targetCount, false);
    }

    void compileExprVarargs(AstExprVarargs expr, int target, int targetCount, boolean multRet) {
        assert targetCount < 255;
        assert !multRet || target + targetCount == regTop;

        setDebugLine(expr);

        bytecode.emitABC(LOP_GETVARARGS, target, multRet ? 0 : u8(targetCount + 1), 0);
    }

    void compileExprSelectVararg(AstExprCall expr, int target, int targetCount, boolean targetTop, boolean multRet, int regs) {
        assert targetCount == 1;
        assert !expr.self;
        assert expr.args.size() == 2 && expr.args.get(1) instanceof AstExprVarargs;

        AstExpr arg = expr.args.get(0);

        int argreg;

        int reg = getExprLocalReg(arg);
        if (reg >= 0)
            argreg = u8(reg);
        else {
            argreg = u8(regs + 1);
            compileExprTempTop(arg, argreg);
        }

        int fastcallLabel = bytecode.emitLabel();

        bytecode.emitABC(LOP_FASTCALL1, LBF_SELECT_VARARG, argreg, 0);

        compileExprTemp(expr.func, regs);

        if (argreg != regs + 1)
            bytecode.emitABC(LOP_MOVE, u8(regs + 1), argreg, 0);

        bytecode.emitABC(LOP_GETVARARGS, u8(regs + 2), 0, 0);

        int callLabel = bytecode.emitLabel();
        if (!bytecode.patchSkipC(fastcallLabel, callLabel))
            CompileError.raise(expr.func.location, "Exceeded jump distance limit; simplify the code to compile");

        bytecode.emitABC(LOP_CALL, regs, 0, multRet ? 0 : u8(targetCount + 1));

        if (!targetTop) {
            for (int i = 0; i < targetCount; ++i)
                bytecode.emitABC(LOP_MOVE, u8(target + i), u8(regs + i), 0);
        }
    }

    void compileExprFastcallN(AstExprCall expr, int target, int targetCount, boolean targetTop, boolean multRet, int regs, int bfid) {
        compileExprFastcallN(expr, target, targetCount, targetTop, multRet, regs, bfid, -1);
    }

    void compileExprFastcallN(AstExprCall expr, int target, int targetCount, boolean targetTop, boolean multRet, int regs, int bfid, int bfK) {
        assert !expr.self;
        assert expr.args.size() >= 1;
        assert expr.args.size() <= 3;
        assert bfid == LBF_BIT32_EXTRACTK ? bfK >= 0 : bfK < 0;
        assert targetCount < 255;

        int opc = LOP_NOP;

        if (expr.args.size() == 1)
            opc = LOP_FASTCALL1;
        else if (bfK >= 0 || (expr.args.size() == 2 && isConstant(expr.args.get(1))))
            opc = LOP_FASTCALL2K;
        else if (expr.args.size() == 2)
            opc = LOP_FASTCALL2;
        else
            opc = LOP_FASTCALL3;

        int[] args = new int[3];

        for (int i = 0; i < expr.args.size(); ++i) {
            if (i > 0 && opc == LOP_FASTCALL2K) {
                int cid = getConstantIndex(expr.args.get(i));
                if (cid < 0)
                    CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

                args[i] = cid;
            } else {
                int reg = getExprLocalReg(expr.args.get(i));
                if (reg >= 0) {
                    args[i] = u8(reg);
                } else {
                    args[i] = u8(regs + 1 + i);

                    try (RegScope rs = new RegScope(this, args[i] + 1)) {
                        args[i] = compileExprAutoTemp(expr.args.get(i), u8(args[i]));
                    }
                }
            }
        }

        int fastcallLabel = bytecode.emitLabel();

        bytecode.emitABC(opc, u8(bfid), u8(args[0]), 0);

        if (opc == LOP_FASTCALL3) {
            assert bfK < 0;
            bytecode.emitAux(args[1] | (args[2] << 8));
        } else if (opc != LOP_FASTCALL1) {
            bytecode.emitAux(bfK >= 0 ? bfK : args[1]);
        }

        for (int i = 0; i < expr.args.size(); ++i) {
            if (i > 0 && opc == LOP_FASTCALL2K)
                emitLoadK(u8(regs + 1 + i), args[i]);
            else if (args[i] != regs + 1 + i)
                bytecode.emitABC(LOP_MOVE, u8(regs + 1 + i), u8(args[i]), 0);
        }

        compileExprTemp(expr.func, regs);

        int callLabel = bytecode.emitLabel();

        if (!bytecode.patchSkipC(fastcallLabel, callLabel))
            CompileError.raise(expr.func.location, "Exceeded jump distance limit; simplify the code to compile");

        bytecode.emitABC(LOP_CALL, regs, u8(expr.args.size() + 1), multRet ? 0 : u8(targetCount + 1));

        if (!targetTop) {
            for (int i = 0; i < targetCount; ++i)
                bytecode.emitABC(LOP_MOVE, u8(target + i), u8(regs + i), 0);
        }
    }

    boolean tryCompileInlinedCall(
        AstExprCall expr,
        AstExprFunction func,
        int target,
        int targetCount,
        boolean multRet,
        int thresholdBase,
        int thresholdMaxBoost,
        int depthLimit
    ) {
        Function fi = functions.get(func);
        assert fi != null;

        if (regTop > 128 || fi.stackSize > 32) {
            return false;
        }

        if (inlineFrames.size() >= depthLimit) {
            return false;
        }

        for (InlineFrame frame : inlineFrames)
            if (frame.func == func) {
                return false;
            }

        if (multRet) {
            return false;
        }

        boolean[] varc = new boolean[8];
        boolean hasConstant = false;
        for (int i = 0; i < func.args.size() && i < expr.args.size() && i < 8; ++i) {
            if (isConstant(expr.args.get(i))) {
                varc[i] = true;
                hasConstant = true;
            }
        }

        if (expr.args.size() != 0 && !isExprMultRet(expr.args.get(expr.args.size() - 1))) {
            for (int i = expr.args.size(); i < func.args.size() && i < 8; ++i) {
                varc[i] = true;
                hasConstant = true;
            }
        }

        long callCostModel = fi.costModel;

        if (hasConstant)
            callCostModel = costModelInlinedCall(expr, func);

        int inlinedCost = CostModel.computeCost(callCostModel, varc, Math.min(func.args.size(), 8));
        int baselineCost = CostModel.computeCost(fi.costModel, null, 0) + 3;
        int inlineProfit = (inlinedCost == 0) ? thresholdMaxBoost : Math.min(thresholdMaxBoost, 100 * baselineCost / inlinedCost);

        int threshold = thresholdBase * inlineProfit / 100;
        boolean isIife = ConstantFolding.unwrapExprOfType(expr.func, AstExprFunction.class) != null;

        if (inlinedCost > threshold && !isIife) {
            return false;
        }

        compileInlinedCall(expr, func, target, targetCount);
        return true;
    }

    long costModelInlinedCall(AstExprCall expr, AstExprFunction func) {
        for (int i = 0; i < func.args.size(); ++i) {
            AstLocal var = func.args.get(i);
            AstExpr arg = i < expr.args.size() ? expr.args.get(i) : null;

            if (i + 1 == expr.args.size() && func.args.size() > expr.args.size() && isExprMultRet(arg))
                break;

            Variable vv = variables.get(var);
            if (vv != null && vv.written)
                continue;

            if (arg == null)
                locstants.put(var, newConstant(Constant.Type.Type_Nil));
            else {
                Constant cv = constants.get(arg);
                if (cv != null && cv.type != Constant.Type.Type_Unknown)
                    locstants.put(var, copyConstant(cv));
            }
        }

        exprChanges.clear();
        localChanges.clear();

        ConstantFolding.foldConstants(
            constants,
            variables,
            locstants,
            builtinsFold,
            builtinsFoldLibraryK,
            options.vectorPrecision == 1,
            options.libraryMemberConstantCb,
            func.body,
            names,
            tableConstants,
            exprChanges,
            localChanges
        );

        long cost = CostModel.modelCost(func.body, func.args.toArray(new AstLocal[0]), func.args.size(), builtins, constants);

        for (int i = 0; i < func.args.size(); ++i) {
            Constant var = locstants.get(func.args.get(i));
            if (var != null)
                var.type = Constant.Type.Type_Unknown;
        }

        ConstantFolding.undoChanges(constants, exprChanges);
        ConstantFolding.undoChangesLocals(locstants, localChanges);

        return cost;
    }

    static final class FindRegisterUseByLocal extends AstVisitor {
        FindRegisterUseByLocal(Compiler self, int reg) {
            this.self = self;
            this.reg = reg;
        }

        @Override
        public boolean visit(AstExprLocal node) {
            if (self.getLocalReg(node.local) == reg)
                used = true;

            return !used;
        }

        Compiler self = null;
        int reg = 0;
        boolean used = false;
    }

    boolean isRegisterUsedInCallArguments(AstExprCall expr, int startArg, int reg) {
        FindRegisterUseByLocal visitor = new FindRegisterUseByLocal(this, reg);

        for (int i = startArg; i < expr.args.size() && !visitor.used; ++i)
            expr.args.get(i).visit(visitor);

        return visitor.used;
    }

    void compileInlinedCall(AstExprCall expr, AstExprFunction func, int target, int targetCount) {
        Function fi = functions.get(func);

        boolean noTargetMoveElision = fi.returnLocalCaptured || targetCount == 0 || regCaptured[target];

        try (RegScope rs = new RegScope(this)) {
            int oldLocals = localStack.size();

            ArrayList<InlineArg> args = new ArrayList<>(func.args.size());

            for (int i = 0; i < func.args.size(); ++i) {
                AstLocal var = func.args.get(i);
                AstExpr arg = i < expr.args.size() ? expr.args.get(i) : null;
                boolean canUseParameterTarget = fi.returnKind == ReturnKind.Parameter && fi.returnLocal == var && !noTargetMoveElision;

                Variable vv = variables.get(var);

                if (i + 1 == expr.args.size() && func.args.size() > expr.args.size() && isExprMultRet(arg)) {
                    int tail = (func.args.size() - expr.args.size()) + 1;
                    int reg = allocReg(arg, tail);
                    int allocpc = bytecode.getDebugPC();

                    if (arg instanceof AstExprCall callArg)
                        compileExprCall(callArg, reg, tail, true);
                    else if (arg instanceof AstExprVarargs varargsArg)
                        compileExprVarargs(varargsArg, reg, tail);
                    else
                        throw new IllegalStateException("Unexpected expression type");

                    for (int j = i; j < func.args.size(); ++j)
                        args.add(new InlineArg(func.args.get(j), u8(reg + (j - i)), newConstant(Constant.Type.Type_Unknown), allocpc, null));

                    break;
                } else if (vv != null && vv.written) {
                    if (canUseParameterTarget && !isRegisterUsedInCallArguments(expr, i + 1, target)) {
                        if (arg != null)
                            compileExprTemp(arg, target);
                        else
                            bytecode.emitABC(LOP_LOADNIL, target, 0, 0);

                        args.add(new InlineArg(var, target, newConstant(Constant.Type.Type_Unknown), kDefaultAllocPc, null));
                    } else {
                        int reg = allocReg(arg, 1);
                        int allocpc = bytecode.getDebugPC();

                        if (arg != null)
                            compileExprTemp(arg, reg);
                        else
                            bytecode.emitABC(LOP_LOADNIL, reg, 0, 0);

                        args.add(new InlineArg(var, reg, newConstant(Constant.Type.Type_Unknown), allocpc, null));
                    }
                } else if (arg == null) {
                    args.add(new InlineArg(var, kInvalidReg, newConstant(Constant.Type.Type_Nil), 0, null));
                } else {
                    Constant cv = constants.get(arg);
                    if (cv != null && cv.type != Constant.Type.Type_Unknown) {
                        args.add(new InlineArg(var, kInvalidReg, copyConstant(cv), 0, null));
                    } else {
                        AstExprLocal le = getExprLocal(arg);
                        Variable lv = le != null ? variables.get(le.local) : null;

                        int reg = le != null ? getExprLocalReg(le) : -1;
                        if (reg >= 0 && (lv == null || !lv.written)) {
                            args.add(new InlineArg(var, u8(reg), newConstant(Constant.Type.Type_Unknown), kDefaultAllocPc, lv != null ? lv.init : null));
                        } else if (canUseParameterTarget && !isRegisterUsedInCallArguments(expr, i + 1, target)) {
                            compileExprTemp(arg, target);

                            args.add(new InlineArg(var, target, newConstant(Constant.Type.Type_Unknown), kDefaultAllocPc, null));
                        } else {
                            int temp = allocReg(arg, 1);
                            int allocpc = bytecode.getDebugPC();

                            temp = compileExprAutoTemp(arg, temp, target);

                            args.add(new InlineArg(var, temp, newConstant(Constant.Type.Type_Unknown), allocpc, arg));
                        }
                    }
                }
            }

            for (int i = func.args.size(); i < expr.args.size(); ++i)
                compileExprSide(expr.args.get(i));

            for (InlineArg arg : args) {
                if (arg.value.type == Constant.Type.Type_Unknown) {
                    pushLocal(arg.local, arg.reg, arg.allocpc);

                    if (arg.init != null) {
                        Variable lv = variables.get(arg.local);
                        if (lv != null)
                            lv.init = arg.init;
                    }
                } else {
                    locstants.put(arg.local, arg.value);
                }
            }

            AstLocal resultLocal = fi.returnKind == ReturnKind.Local && !noTargetMoveElision ? fi.returnLocal : null;

            inlineFrames.add(new InlineFrame(func, oldLocals, target, targetCount, resultLocal));

            Builtins.analyzeBuiltins(inlineBuiltins, globals, variables, options, func.body, names);

            if (!inlineBuiltins.isEmpty()) {
                for (Map.Entry<AstExprCall, Integer> entry : inlineBuiltins.entrySet()) {
                    AstExprCall callExpr = entry.getKey();
                    int bfid = entry.getValue();

                    Integer existing = builtins.get(callExpr);
                    if (existing == null) {
                        existing = 0;
                        builtins.put(callExpr, 0);
                    }
                    int builtin = existing;

                    if (bfid != builtin) {
                        inlineBuiltinsBackup.put(callExpr, builtin);
                        builtins.put(callExpr, bfid);
                    }
                }

                inlineBuiltins.clear();
            }

            exprChanges.clear();
            localChanges.clear();

            ConstantFolding.foldConstants(
                constants,
                variables,
                locstants,
                builtinsFold,
                builtinsFoldLibraryK,
                options.vectorPrecision == 1,
                options.libraryMemberConstantCb,
                func.body,
                names,
                tableConstants,
                exprChanges,
                localChanges
            );

            boolean terminatesEarly = false;

            for (int i = 0; i < func.body.body.size(); ++i) {
                AstStat stat = func.body.body.get(i);

                popStatLocals(func.body, stat, oldLocals);

                compileStat(stat);

                if (alwaysTerminates(stat)) {
                    terminatesEarly = true;

                    InlineFrame currFrame = inlineFrames.get(inlineFrames.size() - 1);
                    if (!currFrame.returnJumps.isEmpty() && currFrame.returnJumps.get(currFrame.returnJumps.size() - 1) == bytecode.emitLabel() - 1) {
                        bytecode.undoEmit(LOP_JUMP);
                        currFrame.returnJumps.remove(currFrame.returnJumps.size() - 1);
                    }
                    break;
                }
            }

            if (!terminatesEarly) {
                for (int i = 0; i < targetCount; ++i)
                    bytecode.emitABC(LOP_LOADNIL, u8(target + i), 0, 0);

                closeLocals(oldLocals);
            }

            popLocals(oldLocals);

            int returnLabel = bytecode.emitLabel();
            patchJumps(expr, inlineFrames.get(inlineFrames.size() - 1).returnJumps, returnLabel);

            inlineFrames.remove(inlineFrames.size() - 1);

            for (int i = 0; i < func.args.size(); ++i) {
                AstLocal local = func.args.get(i);

                Constant var = locstants.get(local);
                if (var != null)
                    var.type = Constant.Type.Type_Unknown;

                Variable lv = variables.get(local);
                if (lv != null)
                    lv.init = null;
            }

            if (!inlineBuiltinsBackup.isEmpty()) {
                for (Map.Entry<AstExprCall, Integer> entry : inlineBuiltinsBackup.entrySet())
                    builtins.put(entry.getKey(), entry.getValue());

                inlineBuiltinsBackup.clear();
            }

            ConstantFolding.undoChanges(constants, exprChanges);
            ConstantFolding.undoChangesLocals(locstants, localChanges);
        }
    }

    void compileExprCall(AstExprCall expr, int target, int targetCount) {
        compileExprCall(expr, target, targetCount, false, false);
    }

    void compileExprCall(AstExprCall expr, int target, int targetCount, boolean targetTop) {
        compileExprCall(expr, target, targetCount, targetTop, false);
    }

    void compileExprCall(AstExprCall expr, int target, int targetCount, boolean targetTop, boolean multRet) {
        assert targetCount < 255;
        assert !targetTop || target + targetCount == regTop;

        setDebugLine(expr);

        if (options.optimizationLevel >= 2 && !expr.self) {
            AstExprFunction func = getFunctionExpr(expr.func);
            Function fi = func != null ? functions.get(func) : null;

            if (fi != null
                && fi.canInline
                && tryCompileInlinedCall(
                    expr,
                    func,
                    target,
                    targetCount,
                    multRet,
                    LuauCompileInlineThreshold,
                    LuauCompileInlineThresholdMaxBoost,
                    LuauCompileInlineDepth
                ))
                return;
        }

        try (RegScope rs = new RegScope(this)) {
            int regCount = Math.max(1 + (expr.self ? 1 : 0) + expr.args.size(), targetCount);

            int regs = targetTop ? u8(allocReg(expr, regCount - targetCount) - targetCount) : allocReg(expr, regCount);

            int selfreg = 0;

            int bfid = -1;

            if (options.optimizationLevel >= 1 && !expr.self) {
                Integer id = builtins.get(expr);
                if (id != null && id != LBF_NONE)
                    bfid = id;
            }

            if (bfid == LBF_SELECT_VARARG) {
                if (multRet == false && targetCount == 1) {
                    compileExprSelectVararg(expr, target, targetCount, targetTop, multRet, regs);
                    return;
                } else
                    bfid = -1;
            }

            if (bfid == LBF_BIT32_EXTRACT && expr.args.size() == 3 && isConstant(expr.args.get(1)) && isConstant(expr.args.get(2))) {
                Constant fc = getConstant(expr.args.get(1));
                Constant wc = getConstant(expr.args.get(2));

                int fi = fc.type == Constant.Type.Type_Number ? com.roblocraft.luau.vm.CMath.num2int(fc.valueNumber) : -1;
                int wi = wc.type == Constant.Type.Type_Number ? com.roblocraft.luau.vm.CMath.num2int(wc.valueNumber) : -1;

                if (fi >= 0 && wi > 0 && fi + wi <= 32) {
                    int fwp = fi | ((wi - 1) << 5);
                    int cid = bytecode.addConstantNumber(fwp);
                    if (cid < 0)
                        CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

                    compileExprFastcallN(expr, target, targetCount, targetTop, multRet, regs, LBF_BIT32_EXTRACTK, cid);
                    return;
                }
            }

            int maxFastcallArgs = 2;

            if (bfid >= 0 && expr.args.size() == 3) {
                for (int i = 0; i < expr.args.size(); ++i) {
                    int reg = getExprLocalReg(expr.args.get(i));
                    if (reg >= 0) {
                        maxFastcallArgs = 3;
                        break;
                    }
                }
            }

            if (bfid >= 0 && expr.args.size() >= 1 && expr.args.size() <= maxFastcallArgs) {
                if (!isExprMultRet(expr.args.get(expr.args.size() - 1))) {
                    compileExprFastcallN(expr, target, targetCount, targetTop, multRet, regs, bfid);
                    return;
                } else if (options.optimizationLevel >= 2) {
                    BuiltinInfo info = Builtins.getBuiltinInfo(bfid);
                    if (expr.args.size() == info.params && (info.flags & BuiltinInfo.Flag_NoneSafe) != 0) {
                        compileExprFastcallN(expr, target, targetCount, targetTop, multRet, regs, bfid);
                        return;
                    }
                }
            }

            int fastPcallId = -1;
            if (options.optimizationLevel >= 1 && !expr.self) {
                if (expr.func instanceof AstExprGlobal g && canImport(g)) {
                    if (g.name.equals("pcall") && expr.args.size() >= 1)
                        fastPcallId = 0;
                    else if (g.name.equals("xpcall") && expr.args.size() >= 2)
                        fastPcallId = 1;
                }
            }

            if (expr.self) {
                AstExprIndexName fi = (AstExprIndexName) expr.func;
                assert fi != null;

                int reg = getExprLocalReg(fi.expr);
                if (reg >= 0) {
                    selfreg = u8(reg);
                } else {
                    selfreg = regs;

                    compileExprTempTop(fi.expr, selfreg);
                }
            } else if (bfid < 0 && fastPcallId < 0) {
                compileExprTempTop(expr.func, regs);
            }

            boolean multCall = false;

            for (int i = 0; i < expr.args.size(); ++i)
                if (i + 1 == expr.args.size())
                    multCall = compileExprTempMultRet(expr.args.get(i), u8(regs + 1 + (expr.self ? 1 : 0) + i));
                else
                    compileExprTempTop(expr.args.get(i), u8(regs + 1 + (expr.self ? 1 : 0) + i));

            setDebugLineEnd(expr.func);

            if (expr.self) {
                AstExprIndexName fi = (AstExprIndexName) expr.func;
                assert fi != null;

                setDebugLine(fi.indexLocation);

                String iname = sref(fi.index);
                int cid = bytecode.addConstantString(iname);
                if (cid < 0)
                    CompileError.raise(fi.location, "Exceeded constant limit; simplify the code to compile");

                bytecode.emitABC(LOP_NAMECALL, regs, selfreg, u8(BytecodeBuilder.getStringHash(iname)));
                bytecode.emitAux(cid);

                hintTemporaryExprRegType(fi.expr, selfreg, LBC_TYPE_TABLE, 2);
            } else if (bfid >= 0 || fastPcallId >= 0) {
                int fastcallLabel = bytecode.emitLabel();

                if (fastPcallId >= 0) {
                    int explicitArgs = u8(expr.args.size() - (multCall ? 1 : 0));
                    bytecode.emitABC(LOP_FASTPCALL, u8(fastPcallId), explicitArgs, 0);
                } else {
                    bytecode.emitABC(LOP_FASTCALL, u8(bfid), 0, 0);
                }

                compileExprTemp(expr.func, regs);

                int callLabel = bytecode.emitLabel();

                if (!bytecode.patchSkipC(fastcallLabel, callLabel))
                    CompileError.raise(expr.func.location, "Exceeded jump distance limit; simplify the code to compile");
            }

            bytecode.emitABC(LOP_CALL, regs, multCall ? 0 : u8((expr.self ? 1 : 0) + expr.args.size() + 1), multRet ? 0 : u8(targetCount + 1));

            if (!targetTop) {
                for (int i = 0; i < targetCount; ++i)
                    bytecode.emitABC(LOP_MOVE, u8(target + i), u8(regs + i), 0);
            }
        }
    }

    boolean shouldShareClosure(AstExprFunction func) {
        Function f = functions.get(func);
        if (f == null)
            return false;

        for (AstLocal uv : f.upvals) {
            Variable ul = variables.get(uv);

            if (ul == null)
                return false;

            if (ul.written)
                return false;

            if (uv.functionDepth != 0 || uv.loopDepth != 0) {
                AstExprFunction uf = ul.init instanceof AstExprFunction ufn ? ufn : null;
                if (uf == null)
                    return false;

                if (uf != func && !shouldShareClosure(uf))
                    return false;
            }
        }

        return true;
    }

    void compileExprFunction(AstExprFunction expr, int target) {
        try (RegScope rs = new RegScope(this)) {
            Function f = functions.get(expr);
            assert f != null;

            int pid = bytecode.addChildFunction(f.id);
            if (pid < 0)
                CompileError.raise(expr.location, "Exceeded closure limit; simplify the code to compile");

            captures.clear();

            for (AstLocal uv : f.upvals) {
                assert uv.functionDepth < expr.functionDepth;

                int reg = getLocalReg(uv);
                Constant uc = locstants.get(uv);
                if (reg >= 0) {
                    Variable ul = variables.get(uv);
                    boolean immutable = ul == null || !ul.written;

                    captures.add(new Capture(immutable ? LCT_VAL : LCT_REF, u8(reg)));
                } else if (uc != null && uc.type != Constant.Type.Type_Unknown) {
                    int creg = allocReg(expr, 1);
                    compileExprConstant(expr, uc, creg);

                    captures.add(new Capture(LCT_VAL, creg));
                } else {
                    assert uv.functionDepth < expr.functionDepth - 1;

                    int uid = getUpval(uv);

                    captures.add(new Capture(LCT_UPVAL, uid));
                }
            }

            int shared = -1;

            if (options.optimizationLevel >= 1 && shouldShareClosure(expr) && !setfenvUsed) {
                int cid = bytecode.addConstantClosure(f.id);

                if (cid >= 0 && cid < 32768)
                    shared = s16(cid);
            }

            if (shared >= 0)
                bytecode.emitAD(LOP_DUPCLOSURE, target, shared);
            else
                bytecode.emitAD(LOP_NEWCLOSURE, target, pid);

            for (Capture c : captures) {
                bytecode.emitABC(LOP_CAPTURE, u8(c.type), c.data, 0);
            }
        }
    }

    int getUnaryOp(AstExprUnary.Op op) {
        switch (op) {
            case Not:
                return LOP_NOT;

            case Minus:
                return LOP_MINUS;

            case Len:
                return LOP_LENGTH;

            default:
                throw new IllegalStateException("Unexpected unary operation");
        }
    }

    int getBinaryOpArith(AstExprBinary.Op op) {
        return getBinaryOpArith(op, false);
    }

    int getBinaryOpArith(AstExprBinary.Op op, boolean k) {
        switch (op) {
            case Add:
                return k ? LOP_ADDK : LOP_ADD;

            case Sub:
                return k ? LOP_SUBK : LOP_SUB;

            case Mul:
                return k ? LOP_MULK : LOP_MUL;

            case Div:
                return k ? LOP_DIVK : LOP_DIV;

            case FloorDiv:
                return k ? LOP_IDIVK : LOP_IDIV;

            case Mod:
                return k ? LOP_MODK : LOP_MOD;

            case Pow:
                return k ? LOP_POWK : LOP_POW;

            default:
                throw new IllegalStateException("Unexpected binary operation");
        }
    }

    int getJumpOpCompare(AstExprBinary.Op op) {
        return getJumpOpCompare(op, false);
    }

    int getJumpOpCompare(AstExprBinary.Op op, boolean not_) {
        switch (op) {
            case CompareNe:
                return not_ ? LOP_JUMPIFEQ : LOP_JUMPIFNOTEQ;

            case CompareEq:
                return not_ ? LOP_JUMPIFNOTEQ : LOP_JUMPIFEQ;

            case CompareLt:
            case CompareGt:
                return not_ ? LOP_JUMPIFNOTLT : LOP_JUMPIFLT;

            case CompareLe:
            case CompareGe:
                return not_ ? LOP_JUMPIFNOTLE : LOP_JUMPIFLE;

            default:
                throw new IllegalStateException("Unexpected binary operation");
        }
    }

    boolean isConstant(AstExpr node) {
        Constant cv = constants.get(node);

        return cv != null && cv.type != Constant.Type.Type_Unknown;
    }

    boolean isConstantTrue(AstExpr node) {
        return ConstantFolding.isConstantTrue(constants, node);
    }

    boolean isConstantFalse(AstExpr node) {
        return ConstantFolding.isConstantFalse(constants, node);
    }

    boolean isConstantVector(AstExpr node) {
        Constant cv = constants.get(node);

        return cv != null && (cv.type == Constant.Type.Type_Vectorf || cv.type == Constant.Type.Type_Vectord);
    }

    Constant getConstant(AstExpr node) {
        Constant cv = constants.get(node);

        return cv != null ? cv : newConstant(Constant.Type.Type_Unknown);
    }

    int compileCompareJump(AstExprBinary expr) {
        return compileCompareJump(expr, false);
    }

    int compileCompareJump(AstExprBinary expr, boolean not_) {
        try (RegScope rs = new RegScope(this)) {
            boolean isEq = (expr.op == AstExprBinary.Op.CompareEq || expr.op == AstExprBinary.Op.CompareNe);
            AstExpr left = expr.left;
            AstExpr right = expr.right;

            boolean operandIsConstant = isConstant(right);
            if (isEq && !operandIsConstant) {
                operandIsConstant = isConstant(left);
                if (operandIsConstant) {
                    AstExpr swap = left;
                    left = right;
                    right = swap;
                }
            }

            if (operandIsConstant && isConstantVector(right))
                operandIsConstant = false;

            int rl = compileExprAuto(left, rs);

            if (isEq && operandIsConstant) {
                Constant cv = constants.get(right);
                assert cv != null && cv.type != Constant.Type.Type_Unknown;

                int opc = LOP_NOP;
                int cid = -1;
                int flip = (expr.op == AstExprBinary.Op.CompareEq) == not_ ? 0x80000000 : 0;

                switch (cv.type) {
                    case Type_Nil:
                        opc = LOP_JUMPXEQKNIL;
                        cid = 0;
                        break;

                    case Type_Boolean:
                        opc = LOP_JUMPXEQKB;
                        cid = cv.valueBoolean ? 1 : 0;
                        break;

                    case Type_Number:
                        opc = LOP_JUMPXEQKN;
                        cid = getConstantIndex(right);
                        break;

                    case Type_String:
                        opc = LOP_JUMPXEQKS;
                        cid = getConstantIndex(right);
                        break;

                    default:
                        throw new IllegalStateException("Unexpected constant type");
                }

                if (cid < 0)
                    CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

                int jumpLabel = bytecode.emitLabel();

                bytecode.emitAD(opc, rl, 0);
                bytecode.emitAux(cid | flip);

                return jumpLabel;
            } else {
                int opc = getJumpOpCompare(expr.op, not_);

                int rr = compileExprAuto(right, rs);

                int jumpLabel = bytecode.emitLabel();

                if (expr.op == AstExprBinary.Op.CompareGt || expr.op == AstExprBinary.Op.CompareGe) {
                    bytecode.emitAD(opc, rr, 0);
                    bytecode.emitAux(rl);
                } else {
                    bytecode.emitAD(opc, rl, 0);
                    bytecode.emitAux(rr);
                }

                return jumpLabel;
            }
        }
    }

    int getConstantNumber(AstExpr node) {
        Constant c = constants.get(node);

        if (c != null && c.type == Constant.Type.Type_Number) {
            int cid = bytecode.addConstantNumber(c.valueNumber);
            if (cid < 0)
                CompileError.raise(node.location, "Exceeded constant limit; simplify the code to compile");

            return cid;
        }

        return -1;
    }

    int getConstantIndex(AstExpr node) {
        Constant c = constants.get(node);

        if (c == null || c.type == Constant.Type.Type_Unknown)
            return -1;

        int cid = -1;

        switch (c.type) {
            case Type_Nil:
                cid = bytecode.addConstantNil();
                break;

            case Type_Boolean:
                cid = bytecode.addConstantBoolean(c.valueBoolean);
                break;

            case Type_Number:
                cid = bytecode.addConstantNumber(c.valueNumber);
                break;

            case Type_Vectorf:
                cid = bytecode.addConstantVectorf(c.valueVectorf[0], c.valueVectorf[1], c.valueVectorf[2], c.valueVectorf[3]);
                break;

            case Type_Vectord:
                cid = bytecode.addConstantVectord(c.valueVectord[0], c.valueVectord[1], c.valueVectord[2], c.valueVectord[3]);
                break;

            case Type_String:
                cid = bytecode.addConstantString(sref(c.getString()));
                break;

            default:
                return -1;
        }

        if (cid < 0)
            CompileError.raise(node.location, "Exceeded constant limit; simplify the code to compile");

        return cid;
    }

    void compileConditionValue(AstExpr node, Integer target, List<Integer> skipJump, boolean onlyTruth) {
        Constant cv = constants.get(node);
        if (cv != null && cv.type != Constant.Type.Type_Unknown) {
            if (cv.isTruthful() == onlyTruth) {
                if (target != null)
                    compileExprTemp(node, target);

                skipJump.add(bytecode.emitLabel());
                bytecode.emitAD(LOP_JUMP, 0, 0);
            }
            return;
        }

        if (node instanceof AstExprBinary expr) {
            switch (expr.op) {
                case And:
                case Or: {
                    if (onlyTruth == (expr.op == AstExprBinary.Op.And)) {
                        ArrayList<Integer> elseJump = new ArrayList<>();
                        compileConditionValue(expr.left, null, elseJump, !onlyTruth);

                        compileConditionValue(expr.right, target, skipJump, onlyTruth);

                        int elseLabel = bytecode.emitLabel();

                        patchJumps(expr, elseJump, elseLabel);
                    } else {
                        compileConditionValue(expr.left, target, skipJump, onlyTruth);

                        compileConditionValue(expr.right, target, skipJump, onlyTruth);
                    }
                    return;
                }

                case CompareNe:
                case CompareEq:
                case CompareLt:
                case CompareLe:
                case CompareGt:
                case CompareGe: {
                    if (target != null) {
                        bytecode.emitABC(LOP_LOADB, target, onlyTruth ? 1 : 0, 0);
                    }

                    int jumpLabel = compileCompareJump(expr, !onlyTruth);

                    skipJump.add(jumpLabel);
                    return;
                }

                default:
                    break;
            }
        }

        if (node instanceof AstExprUnary expr) {
            if (target == null && expr.op == AstExprUnary.Op.Not) {
                compileConditionValue(expr.expr, target, skipJump, !onlyTruth);
                return;
            }
        }

        if (node instanceof AstExprGroup expr) {
            compileConditionValue(expr.expr, target, skipJump, onlyTruth);
            return;
        }

        try (RegScope rs = new RegScope(this)) {
            int reg;

            if (target != null) {
                reg = target;
                compileExprTemp(node, reg);
            } else {
                reg = compileExprAuto(node, rs);
            }

            skipJump.add(bytecode.emitLabel());
            bytecode.emitAD(onlyTruth ? LOP_JUMPIF : LOP_JUMPIFNOT, reg, 0);
        }
    }

    boolean isConditionFast(AstExpr node) {
        Constant cv = constants.get(node);

        if (cv != null && cv.type != Constant.Type.Type_Unknown)
            return true;

        if (node instanceof AstExprBinary expr) {
            switch (expr.op) {
                case And:
                case Or:
                    return true;

                case CompareNe:
                case CompareEq:
                case CompareLt:
                case CompareLe:
                case CompareGt:
                case CompareGe:
                    return true;

                default:
                    return false;
            }
        }

        if (node instanceof AstExprGroup expr)
            return isConditionFast(expr.expr);

        return false;
    }

    void compileExprAndOr(AstExprBinary expr, int target, boolean targetTemp) {
        boolean and_ = (expr.op == AstExprBinary.Op.And);

        try (RegScope rs = new RegScope(this)) {
            Constant cl = constants.get(expr.left);
            if (cl != null && cl.type != Constant.Type.Type_Unknown) {
                compileExpr(and_ == cl.isTruthful() ? expr.right : expr.left, target, targetTemp);
                return;
            }

            if (!isConditionFast(expr.left)) {
                int reg = getExprLocalReg(expr.right);
                if (reg >= 0) {
                    int lr = compileExprAuto(expr.left, rs);
                    int rr = u8(reg);

                    bytecode.emitABC(and_ ? LOP_AND : LOP_OR, target, lr, rr);
                    return;
                }

                int cid = getConstantIndex(expr.right);

                if (cid >= 0 && cid <= 255) {
                    int lr = compileExprAuto(expr.left, rs);

                    bytecode.emitABC(and_ ? LOP_ANDK : LOP_ORK, target, lr, u8(cid));
                    return;
                }
            }

            int reg = targetTemp ? target : allocReg(expr, 1);

            ArrayList<Integer> skipJump = new ArrayList<>();
            compileConditionValue(expr.left, reg, skipJump, !and_);

            compileExprTemp(expr.right, reg);

            int moveLabel = bytecode.emitLabel();

            patchJumps(expr, skipJump, moveLabel);

            if (target != reg)
                bytecode.emitABC(LOP_MOVE, target, reg, 0);
        }
    }

    void compileExprUnary(AstExprUnary expr, int target) {
        try (RegScope rs = new RegScope(this)) {
            int re = compileExprAuto(expr.expr, rs);

            bytecode.emitABC(getUnaryOp(expr.op), target, re, 0);
        }
    }

    static void unrollConcats(ArrayList<AstExpr> args) {
        for (;;) {
            AstExpr last = args.get(args.size() - 1);

            if (!(last instanceof AstExprBinary be) || be.op != AstExprBinary.Op.Concat)
                break;

            args.set(args.size() - 1, be.left);
            args.add(be.right);
        }
    }

    void compileExprBinary(AstExprBinary expr, int target, boolean targetTemp) {
        try (RegScope rs = new RegScope(this)) {
            switch (expr.op) {
                case Add:
                case Sub:
                case Mul:
                case Div:
                case FloorDiv:
                case Mod:
                case Pow: {
                    int rc = getConstantNumber(expr.right);

                    if (rc >= 0 && rc <= 255) {
                        int rl = compileExprAuto(expr.left, rs);

                        bytecode.emitABC(getBinaryOpArith(expr.op, true), target, rl, u8(rc));

                        hintTemporaryExprRegType(expr.left, rl, LBC_TYPE_NUMBER, 1);
                    } else {
                        if (expr.op == AstExprBinary.Op.Sub || expr.op == AstExprBinary.Op.Div) {
                            int lc = getConstantNumber(expr.left);

                            if (lc >= 0 && lc <= 255) {
                                int rr = compileExprAuto(expr.right, rs);
                                int op = (expr.op == AstExprBinary.Op.Sub) ? LOP_SUBRK : LOP_DIVRK;

                                bytecode.emitABC(op, target, u8(lc), u8(rr));

                                hintTemporaryExprRegType(expr.right, rr, LBC_TYPE_NUMBER, 1);
                                return;
                            }
                        } else if (options.optimizationLevel >= 2 && (expr.op == AstExprBinary.Op.Add || expr.op == AstExprBinary.Op.Mul)) {
                            Integer ty = exprTypes.get(expr);
                            if (ty != null) {
                                if (ty == LBC_TYPE_NUMBER || (ty == LBC_TYPE_VECTOR && expr.op == AstExprBinary.Op.Mul)) {
                                    int lc = getConstantNumber(expr.left);

                                    if (lc >= 0 && lc <= 255) {
                                        int rr = compileExprAuto(expr.right, rs);

                                        bytecode.emitABC(getBinaryOpArith(expr.op, true), target, rr, u8(lc));

                                        hintTemporaryExprRegType(expr.right, rr, LBC_TYPE_NUMBER, 1);
                                        return;
                                    }
                                }
                            }
                        }

                        int rl = compileExprAuto(expr.left, rs);
                        int rr = compileExprAuto(expr.right, rs);

                        bytecode.emitABC(getBinaryOpArith(expr.op), target, rl, rr);

                        hintTemporaryExprRegType(expr.left, rl, LBC_TYPE_NUMBER, 1);
                        hintTemporaryExprRegType(expr.right, rr, LBC_TYPE_NUMBER, 1);
                    }
                }
                break;

                case Concat: {
                    ArrayList<AstExpr> args = new ArrayList<>();
                    args.add(expr.left);
                    args.add(expr.right);

                    unrollConcats(args);

                    int regs = allocReg(expr, args.size());

                    for (int i = 0; i < args.size(); ++i)
                        compileExprTempTop(args.get(i), u8(regs + i));

                    bytecode.emitABC(LOP_CONCAT, target, regs, u8(regs + args.size() - 1));
                }
                break;

                case CompareNe:
                case CompareEq:
                case CompareLt:
                case CompareLe:
                case CompareGt:
                case CompareGe: {
                    int jumpLabel = compileCompareJump(expr);

                    bytecode.emitABC(LOP_LOADB, target, 0, 1);

                    int thenLabel = bytecode.emitLabel();

                    bytecode.emitABC(LOP_LOADB, target, 1, 0);

                    patchJump(expr, jumpLabel, thenLabel);
                }
                break;

                case And:
                case Or: {
                    compileExprAndOr(expr, target, targetTemp);
                }
                break;

                default:
                    throw new IllegalStateException("Unexpected binary operation");
            }
        }
    }

    void compileExprIfElseAndOr(boolean and_, int creg, AstExpr other, int target) {
        int cid = getConstantIndex(other);

        if (cid >= 0 && cid <= 255) {
            bytecode.emitABC(and_ ? LOP_ANDK : LOP_ORK, target, creg, u8(cid));
        } else {
            try (RegScope rs = new RegScope(this)) {
                int oreg = compileExprAuto(other, rs);

                bytecode.emitABC(and_ ? LOP_AND : LOP_OR, target, creg, oreg);
            }
        }
    }

    void compileExprIfElse(AstExprIfElse expr, int target, boolean targetTemp) {
        if (isConstant(expr.condition)) {
            if (isConstantTrue(expr.condition)) {
                compileExpr(expr.trueExpr, target, targetTemp);
            } else {
                compileExpr(expr.falseExpr, target, targetTemp);
            }
        } else {
            int creg = getExprLocalReg(expr.condition);
            if (creg >= 0) {
                if (creg == getExprLocalReg(expr.trueExpr) && (getExprLocalReg(expr.falseExpr) >= 0 || isConstant(expr.falseExpr))) {
                    compileExprIfElseAndOr(false, u8(creg), expr.falseExpr, target);
                    return;
                } else if (creg == getExprLocalReg(expr.falseExpr) && (getExprLocalReg(expr.trueExpr) >= 0 || isConstant(expr.trueExpr))) {
                    compileExprIfElseAndOr(true, u8(creg), expr.trueExpr, target);
                    return;
                }
            }

            ArrayList<Integer> elseJump = new ArrayList<>();
            compileConditionValue(expr.condition, null, elseJump, false);
            compileExpr(expr.trueExpr, target, targetTemp);

            int thenLabel = bytecode.emitLabel();
            bytecode.emitAD(LOP_JUMP, 0, 0);

            int elseLabel = bytecode.emitLabel();
            compileExpr(expr.falseExpr, target, targetTemp);
            int endLabel = bytecode.emitLabel();

            patchJumps(expr, elseJump, elseLabel);
            patchJump(expr, thenLabel, endLabel);
        }
    }

    void compileExprInterpString(AstExprInterpString expr, int target, boolean targetTemp) {
        int skippedSubExpr = 0;
        for (int index = 0; index < expr.expressions.size(); ++index) {
            Constant c = constants.get(expr.expressions.get(index));
            if (c != null && c.type == Constant.Type.Type_String) {
                skippedSubExpr++;
            }
        }

        StringBuilder formatString = new StringBuilder();

        assert expr.strings.size() == expr.expressions.size() + 1;
        for (int idx = 0; idx < expr.strings.size(); idx++) {
            String string = expr.strings.get(idx);
            escapeAndAppend(formatString, string);

            if (idx < expr.expressions.size()) {
                Constant c = constants.get(expr.expressions.get(idx));
                if (c != null && c.type == Constant.Type.Type_String)
                    escapeAndAppend(formatString, c.getString());
                else
                    formatString.append("%*");
            }
        }

        int formatStringIndex = -1;

        if (formatString.length() == 0) {
            formatStringIndex = bytecode.addConstantString("");
        } else {
            String interned = names.getOrAdd(formatString.toString());
            formatStringIndex = bytecode.addConstantString(sref(interned));
        }

        if (formatStringIndex < 0)
            CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

        try (RegScope rs = new RegScope(this)) {
            int regCount = 2 + expr.expressions.size() - skippedSubExpr;

            boolean targetTop = targetTemp && target == regTop - 1;
            int baseReg = targetTop ? u8(allocReg(expr, regCount - 1) - 1) : allocReg(expr, regCount);

            emitLoadK(baseReg, formatStringIndex);

            int skipped = 0;
            for (int index = 0; index < expr.expressions.size(); ++index) {
                AstExpr subExpr = expr.expressions.get(index);
                Constant c = constants.get(subExpr);
                if (c == null || c.type != Constant.Type.Type_String)
                    compileExprTempTop(subExpr, u8(baseReg + 2 + index - skipped));
                else
                    skipped++;
            }

            String formatMethod = sref("format");

            int formatMethodIndex = bytecode.addConstantString(formatMethod);
            if (formatMethodIndex < 0)
                CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

            bytecode.emitABC(LOP_NAMECALL, baseReg, baseReg, u8(BytecodeBuilder.getStringHash(formatMethod)));
            bytecode.emitAux(formatMethodIndex);
            bytecode.emitABC(LOP_CALL, baseReg, u8(expr.expressions.size() + 2 - skippedSubExpr), 2);
            if (target != baseReg)
                bytecode.emitABC(LOP_MOVE, target, baseReg, 0);
        }
    }

    static int encodeHashSize(int hashSize) {
        int hashSizeLog2 = 0;
        while (Integer.compareUnsigned(1 << hashSizeLog2, hashSize) < 0)
            hashSizeLog2++;

        return hashSize == 0 ? 0 : u8(hashSizeLog2 + 1);
    }

    void compileExprTable(AstExprTable expr, int target, boolean targetTemp) {
        if (expr.items.size() == 0) {
            TableShape shape = tableShapes.get(expr);
            if (shape == null)
                shape = new TableShape();

            bytecode.emitABC(LOP_NEWTABLE, target, encodeHashSize(shape.hashSize), 0);
            bytecode.emitAux(shape.arraySize);
            return;
        }

        int arraySize = 0;
        int hashSize = 0;
        int recordSize = 0;
        int indexSize = 0;

        for (int i = 0; i < expr.items.size(); ++i) {
            AstExprTable.Item item = expr.items.get(i);

            arraySize += (item.kind == AstExprTable.Item.Kind.List) ? 1 : 0;
            hashSize += (item.kind != AstExprTable.Item.Kind.List) ? 1 : 0;
            recordSize += (item.kind == AstExprTable.Item.Kind.Record) ? 1 : 0;
        }

        if (arraySize == 0 && hashSize > 0) {
            for (int i = 0; i < expr.items.size(); ++i) {
                AstExprTable.Item item = expr.items.get(i);
                assert item.key != null;

                Constant ckey = constants.get(item.key);

                indexSize += (ckey != null && ckey.type == Constant.Type.Type_Number && ckey.valueNumber == (double) (indexSize + 1)) ? 1 : 0;
            }

            if (hashSize == recordSize + indexSize)
                hashSize = recordSize;
            else
                indexSize = 0;
        }

        int encodedHashSize = encodeHashSize(hashSize);

        try (RegScope rs = new RegScope(this)) {
            int reg = targetTemp ? target : allocReg(expr, 1);

            LinkedHashMap<Integer, Integer> lastKeyVal = new LinkedHashMap<>();
            if (arraySize == 0 && indexSize == 0 && hashSize == recordSize && recordSize >= 1 && recordSize <= BytecodeBuilder.TableShape.kMaxLength) {
                BytecodeBuilder.TableShape shape = new BytecodeBuilder.TableShape();

                for (int i = 0; i < expr.items.size(); ++i) {
                    AstExprTable.Item item = expr.items.get(i);
                    assert item.kind == AstExprTable.Item.Kind.Record;

                    AstExprConstantString ckey = (AstExprConstantString) item.key;
                    assert ckey != null;

                    int keyCid = bytecode.addConstantString(sref(ckey.value));
                    if (keyCid < 0)
                        CompileError.raise(ckey.location, "Exceeded constant limit; simplify the code to compile");

                    int valueCid = getConstantIndex(item.value);
                    Integer prev = lastKeyVal.get(keyCid);
                    if (prev != null && prev == -1)
                        continue;

                    lastKeyVal.put(keyCid, valueCid);
                }

                for (Map.Entry<Integer, Integer> entry : lastKeyVal.entrySet()) {
                    int keyCid = entry.getKey();
                    int valueCid = entry.getValue();

                    assert shape.length < BytecodeBuilder.TableShape.kMaxLength;

                    int idx = shape.length;
                    shape.keys[idx] = keyCid;

                    shape.constants[idx] = valueCid;
                    if (valueCid >= 0) {
                        shape.hasConstants = true;
                    }

                    shape.length++;
                }

                int tid = bytecode.addConstantTable(shape);
                if (tid < 0)
                    CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

                if (tid < 32768) {
                    bytecode.emitAD(LOP_DUPTABLE, reg, s16(tid));
                } else {
                    shape.hasConstants = false;
                    lastKeyVal.clear();

                    bytecode.emitABC(LOP_NEWTABLE, reg, u8(encodedHashSize), 0);
                    bytecode.emitAux(0);
                }
            } else {
                AstExprTable.Item last = expr.items.size() > 0 ? expr.items.get(expr.items.size() - 1) : null;

                boolean trailingVarargs = last != null && last.kind == AstExprTable.Item.Kind.List && last.value instanceof AstExprVarargs;
                assert !trailingVarargs || arraySize > 0;

                int arrayAllocation = arraySize - (trailingVarargs ? 1 : 0) + indexSize;

                bytecode.emitABC(LOP_NEWTABLE, reg, u8(encodedHashSize), 0);
                bytecode.emitAux(arrayAllocation);
            }

            int arrayChunkSize = Math.min(16, arraySize);
            int arrayChunkReg = allocReg(expr, arrayChunkSize);
            int arrayChunkCurrent = 0;

            int arrayIndex = 1;
            boolean multRet = false;

            for (int i = 0; i < expr.items.size(); ++i) {
                AstExprTable.Item item = expr.items.get(i);

                AstExpr key = item.key;
                AstExpr value = item.value;

                if (lastKeyVal.size() > 0 && key != null && key instanceof AstExprConstantString) {
                    AstExprConstantString ckey = (AstExprConstantString) item.key;
                    assert ckey != null;

                    int keyCid = bytecode.addConstantString(sref(ckey.value));
                    Integer valueCid = lastKeyVal.get(keyCid);
                    if (valueCid != null) {
                        if (valueCid >= 0) {
                            continue;
                        }
                    }
                }

                setDebugLine(value);

                if (options.coverageLevel >= 2) {
                    bytecode.emitABC(LOP_COVERAGE, 0, 0, 0);
                }

                if (arrayChunkCurrent > 0 && (key != null || arrayChunkCurrent == arrayChunkSize)) {
                    bytecode.emitABC(LOP_SETLIST, reg, arrayChunkReg, u8(arrayChunkCurrent + 1));
                    bytecode.emitAux(arrayIndex);
                    arrayIndex += arrayChunkCurrent;
                    arrayChunkCurrent = 0;
                }

                if (key != null) {
                    try (RegScope rsi = new RegScope(this)) {
                        LValue lv = compileLValueIndex(reg, key, rsi);
                        int rv = compileExprAuto(value, rsi);

                        compileAssign(lv, rv, null);
                    }
                } else {
                    int temp = u8(arrayChunkReg + arrayChunkCurrent);

                    if (i + 1 == expr.items.size())
                        multRet = compileExprTempMultRet(value, temp);
                    else
                        compileExprTempTop(value, temp);

                    arrayChunkCurrent++;
                }
            }

            if (arrayChunkCurrent != 0) {
                bytecode.emitABC(LOP_SETLIST, reg, arrayChunkReg, multRet ? 0 : u8(arrayChunkCurrent + 1));
                bytecode.emitAux(arrayIndex);
            }

            if (target != reg)
                bytecode.emitABC(LOP_MOVE, target, reg, 0);
        }
    }

    boolean canImport(AstExprGlobal expr) {
        return options.optimizationLevel >= 1 && ValueTracking.getGlobalState(globals, expr.name) != Global.Written;
    }

    boolean canImportChain(AstExprGlobal expr) {
        return options.optimizationLevel >= 1 && ValueTracking.getGlobalState(globals, expr.name) == Global.Default;
    }

    void compileExprIndexName(AstExprIndexName expr, int target) {
        compileExprIndexName(expr, target, false);
    }

    void compileExprIndexName(AstExprIndexName expr, int target, boolean targetTemp) {
        setDebugLine(expr);

        AstExprGlobal importRoot = null;
        AstExprIndexName import1 = null;
        AstExprIndexName import2 = null;

        if (expr.expr instanceof AstExprIndexName index) {
            importRoot = index.expr instanceof AstExprGlobal g1 ? g1 : null;
            import1 = index;
            import2 = expr;
        } else {
            importRoot = expr.expr instanceof AstExprGlobal g2 ? g2 : null;
            import1 = expr;
        }

        if (importRoot != null && canImportChain(importRoot)) {
            int id0 = bytecode.addConstantString(sref(importRoot.name));
            int id1 = bytecode.addConstantString(sref(import1.index));
            int id2 = import2 != null ? bytecode.addConstantString(sref(import2.index)) : -1;

            if (id0 < 0 || id1 < 0 || (import2 != null && id2 < 0))
                CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

            if (id0 < 1024 && id1 < 1024 && id2 < 1024) {
                int iid = import2 != null ? BytecodeBuilder.getImportId(id0, id1, id2) : BytecodeBuilder.getImportId(id0, id1);
                int cid = bytecode.addImport(iid);

                if (cid >= 0 && cid < 32768) {
                    bytecode.emitAD(LOP_GETIMPORT, target, s16(cid));
                    bytecode.emitAux(iid);
                    return;
                }
            }
        }

        try (RegScope rs = new RegScope(this)) {
            int reg = target;

            int localReg = getExprLocalReg(expr.expr);
            if (localReg >= 0)
                reg = u8(localReg);
            else if (targetTemp)
                reg = compileExprAutoTemp(expr.expr, target);
            else
                reg = compileExprAuto(expr.expr, rs);

            setDebugLine(expr.indexLocation);

            String iname = sref(expr.index);
            int cid = bytecode.addConstantString(iname);
            if (cid < 0)
                CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

            bytecode.emitABC(LOP_GETTABLEKS, target, reg, u8(BytecodeBuilder.getStringHash(iname)));
            bytecode.emitAux(cid);

            hintTemporaryExprRegType(expr.expr, reg, LBC_TYPE_TABLE, 2);
        }
    }

    void compileExprIndexExpr(AstExprIndexExpr expr, int target) {
        try (RegScope rs = new RegScope(this)) {
            Constant cv = getConstant(expr.index);

            if (cv.type == Constant.Type.Type_Number && cv.valueNumber >= 1 && cv.valueNumber <= 256 && (double) (int) cv.valueNumber == cv.valueNumber) {
                int i = u8((int) cv.valueNumber - 1);

                int rt = compileExprAuto(expr.expr, rs);

                setDebugLine(expr.index);

                bytecode.emitABC(LOP_GETTABLEN, target, rt, i);

                hintTemporaryExprRegType(expr.expr, rt, LBC_TYPE_TABLE, 1);
            } else if (cv.type == Constant.Type.Type_String) {
                String iname = sref(cv.getString());
                int cid = bytecode.addConstantString(iname);
                if (cid < 0)
                    CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

                int rt = compileExprAuto(expr.expr, rs);

                setDebugLine(expr.index);

                bytecode.emitABC(LOP_GETTABLEKS, target, rt, u8(BytecodeBuilder.getStringHash(iname)));
                bytecode.emitAux(cid);

                hintTemporaryExprRegType(expr.expr, rt, LBC_TYPE_TABLE, 2);
            } else {
                int rt = compileExprAuto(expr.expr, rs);
                int ri = compileExprAuto(expr.index, rs);

                bytecode.emitABC(LOP_GETTABLE, target, rt, ri);

                hintTemporaryExprRegType(expr.expr, rt, LBC_TYPE_TABLE, 1);
                hintTemporaryExprRegType(expr.index, ri, LBC_TYPE_NUMBER, 1);
            }
        }
    }

    void compileExprGlobal(AstExprGlobal expr, int target) {
        if (canImport(expr)) {
            int id0 = bytecode.addConstantString(sref(expr.name));
            if (id0 < 0)
                CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

            if (id0 < 1024) {
                int iid = BytecodeBuilder.getImportId(id0);
                int cid = bytecode.addImport(iid);

                if (cid >= 0 && cid < 32768) {
                    bytecode.emitAD(LOP_GETIMPORT, target, s16(cid));
                    bytecode.emitAux(iid);
                    return;
                }
            }
        }

        String gname = sref(expr.name);
        int cid = bytecode.addConstantString(gname);
        if (cid < 0)
            CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

        bytecode.emitABC(LOP_GETGLOBAL, target, 0, u8(BytecodeBuilder.getStringHash(gname)));
        bytecode.emitAux(cid);
    }

    void compileExprConstant(AstExpr node, Constant cv, int target) {
        switch (cv.type) {
            case Type_Nil:
                bytecode.emitABC(LOP_LOADNIL, target, 0, 0);
                break;

            case Type_Boolean:
                bytecode.emitABC(LOP_LOADB, target, cv.valueBoolean ? 1 : 0, 0);
                break;

            case Type_Number: {
                double d = cv.valueNumber;

                if (d >= Short.MIN_VALUE && d <= Short.MAX_VALUE && (double) (short) d == d && !(d == 0.0 && Double.doubleToRawLongBits(d) < 0)) {
                    bytecode.emitAD(LOP_LOADN, target, s16((int) d));
                } else {
                    int cid = bytecode.addConstantNumber(d);
                    if (cid < 0)
                        CompileError.raise(node.location, "Exceeded constant limit; simplify the code to compile");

                    emitLoadK(target, cid);
                }
            }
            break;

            case Type_Vectorf: {
                int cid = bytecode.addConstantVectorf(cv.valueVectorf[0], cv.valueVectorf[1], cv.valueVectorf[2], cv.valueVectorf[3]);
                if (cid < 0)
                    CompileError.raise(node.location, "Exceeded constant limit; simplify the code to compile");

                emitLoadK(target, cid);
            }
            break;

            case Type_Vectord: {
                int cid = bytecode.addConstantVectord(cv.valueVectord[0], cv.valueVectord[1], cv.valueVectord[2], cv.valueVectord[3]);
                if (cid < 0)
                    CompileError.raise(node.location, "Exceeded constant limit; simplify the code to compile");

                emitLoadK(target, cid);
            }
            break;

            case Type_String: {
                int cid = bytecode.addConstantString(sref(cv.getString()));
                if (cid < 0)
                    CompileError.raise(node.location, "Exceeded constant limit; simplify the code to compile");

                emitLoadK(target, cid);
            }
            break;

            default:
                throw new IllegalStateException("Unexpected constant type");
        }
    }

    void compileExpr(AstExpr node, int target) {
        compileExpr(node, target, false);
    }

    void compileExpr(AstExpr node, int target, boolean targetTemp) {
        setDebugLine(node);

        if (options.coverageLevel >= 2 && needsCoverage(node)) {
            bytecode.emitABC(LOP_COVERAGE, 0, 0, 0);
        }

        Constant cv = constants.get(node);
        if (cv != null && cv.type != Constant.Type.Type_Unknown) {
            compileExprConstant(node, cv, target);
            return;
        }

        if (node instanceof AstExprGroup expr) {
            compileExpr(expr.expr, target, targetTemp);
        } else if (node instanceof AstExprConstantNil) {
            bytecode.emitABC(LOP_LOADNIL, target, 0, 0);
        } else if (node instanceof AstExprConstantBool expr) {
            bytecode.emitABC(LOP_LOADB, target, expr.value ? 1 : 0, 0);
        } else if (node instanceof AstExprConstantNumber expr) {
            int cid = bytecode.addConstantNumber(expr.value);
            if (cid < 0)
                CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

            emitLoadK(target, cid);
        } else if (node instanceof AstExprConstantString expr) {
            int cid = bytecode.addConstantString(sref(expr.value));
            if (cid < 0)
                CompileError.raise(expr.location, "Exceeded constant limit; simplify the code to compile");

            emitLoadK(target, cid);
        } else if (node instanceof AstExprLocal expr) {
            int reg = getExprLocalReg(expr);
            if (reg >= 0) {
                if (options.optimizationLevel == 0 || target != reg)
                    bytecode.emitABC(LOP_MOVE, target, u8(reg), 0);
            } else {
                assert expr.upvalue;
                int uid = getUpval(expr.local);

                bytecode.emitABC(LOP_GETUPVAL, target, uid, 0);
            }
        } else if (node instanceof AstExprGlobal expr) {
            compileExprGlobal(expr, target);
        } else if (node instanceof AstExprVarargs expr) {
            compileExprVarargs(expr, target, 1);
        } else if (node instanceof AstExprCall expr) {
            if (targetTemp && target == regTop - 1)
                compileExprCall(expr, target, 1, true);
            else
                compileExprCall(expr, target, 1);
        } else if (node instanceof AstExprIndexName expr) {
            compileExprIndexName(expr, target, targetTemp);
        } else if (node instanceof AstExprIndexExpr expr) {
            compileExprIndexExpr(expr, target);
        } else if (node instanceof AstExprFunction expr) {
            compileExprFunction(expr, target);
        } else if (node instanceof AstExprTable expr) {
            compileExprTable(expr, target, targetTemp);
        } else if (node instanceof AstExprUnary expr) {
            compileExprUnary(expr, target);
        } else if (node instanceof AstExprBinary expr) {
            compileExprBinary(expr, target, targetTemp);
        } else if (node instanceof AstExprTypeAssertion expr) {
            compileExpr(expr.expr, target, targetTemp);
        } else if (node instanceof AstExprIfElse expr) {
            compileExprIfElse(expr, target, targetTemp);
        } else if (node instanceof AstExprInterpString interpString) {
            compileExprInterpString(interpString, target, targetTemp);
        } else if (node instanceof AstExprInstantiate expr) {
            compileExpr(expr.expr, target, targetTemp);
        } else {
            throw new IllegalStateException("Unknown expression type");
        }
    }

    void compileExprTemp(AstExpr node, int target) {
        compileExpr(node, target, true);
    }

    int compileExprAutoTemp(AstExpr node, int target) {
        return compileExprAutoTemp(node, target, kInvalidReg);
    }

    int compileExprAutoTemp(AstExpr node, int target, int forbiddenSourceReg) {
        if (options.optimizationLevel == 0) {
            compileExprTemp(node, target);
            return target;
        }

        int marker = bytecode.emitLabel();
        compileExprTemp(node, target);

        if (bytecode.emitLabel() == marker + 1) {
            int insn = bytecode.lastInstruction();

            if (LUAU_INSN_OP(insn) == LOP_MOVE && LUAU_INSN_A(insn) == target) {
                int src = LUAU_INSN_B(insn);

                if (!regCaptured[src] && src != forbiddenSourceReg) {
                    bytecode.undoEmit(LOP_MOVE);
                    target = src;
                }
            }
        }

        return target;
    }

    int compileExprAuto(AstExpr node, RegScope rs) {
        int reg = getExprLocalReg(node);
        if (reg >= 0)
            return u8(reg);

        int allocated = allocReg(node, 1);

        return compileExprAutoTemp(node, allocated);
    }

    void compileExprSide(AstExpr node) {
        if (node instanceof AstExprLocal || node instanceof AstExprGlobal || node instanceof AstExprVarargs || node instanceof AstExprFunction || isConstant(node))
            return;

        try (RegScope rsi = new RegScope(this)) {
            compileExprAuto(node, rsi);
        }
    }

    void compileExprTempN(AstExpr node, int target, int targetCount, boolean targetTop) {
        assert !targetTop || target + targetCount == regTop;

        if (targetCount == 255)
            CompileError.raise(node.location, "Exceeded result count limit; simplify the code to compile");

        if (node instanceof AstExprCall expr) {
            compileExprCall(expr, target, targetCount, targetTop);
        } else if (node instanceof AstExprVarargs expr) {
            compileExprVarargs(expr, target, targetCount);
        } else {
            compileExprTemp(node, target);

            for (int i = 1; i < targetCount; ++i)
                bytecode.emitABC(LOP_LOADNIL, u8(target + i), 0, 0);
        }
    }

    void compileExprListTemp(List<AstExpr> list, int target, int targetCount, boolean targetTop) {
        assert !targetTop || target + targetCount == regTop;

        if (list.size() == targetCount) {
            for (int i = 0; i < list.size(); ++i)
                compileExprTemp(list.get(i), u8(target + i));
        } else if (list.size() > targetCount) {
            for (int i = 0; i < targetCount; ++i)
                compileExprTemp(list.get(i), u8(target + i));

            for (int i = targetCount; i < list.size(); ++i)
                compileExprSide(list.get(i));
        } else if (list.size() > 0) {
            for (int i = 0; i < list.size() - 1; ++i)
                compileExprTemp(list.get(i), u8(target + i));

            compileExprTempN(list.get(list.size() - 1), u8(target + list.size() - 1), u8(targetCount - (list.size() - 1)), targetTop);
        } else {
            for (int i = 0; i < targetCount; ++i)
                bytecode.emitABC(LOP_LOADNIL, u8(target + i), 0, 0);
        }
    }

    static final class LValue {
        enum Kind {
            Kind_Local,
            Kind_Upvalue,
            Kind_Global,
            Kind_IndexName,
            Kind_IndexNumber,
            Kind_IndexExpr,
        }

        Kind kind;
        int reg;
        int upval;
        int index;
        int number;
        String name;
        Location location;

        LValue() {
        }

        LValue(Kind kind) {
            this.kind = kind;
        }
    }

    LValue compileLValueIndex(int reg, AstExpr index, RegScope rs) {
        Constant cv = getConstant(index);

        if (cv.type == Constant.Type.Type_Number && cv.valueNumber >= 1 && cv.valueNumber <= 256 && (double) (int) cv.valueNumber == cv.valueNumber) {
            LValue result = new LValue(LValue.Kind.Kind_IndexNumber);
            result.reg = reg;
            result.number = u8((int) cv.valueNumber - 1);
            result.location = index.location;

            return result;
        } else if (cv.type == Constant.Type.Type_String) {
            LValue result = new LValue(LValue.Kind.Kind_IndexName);
            result.reg = reg;
            result.name = sref(cv.getString());
            result.location = index.location;

            return result;
        } else {
            LValue result = new LValue(LValue.Kind.Kind_IndexExpr);
            result.reg = reg;
            result.index = compileExprAuto(index, rs);
            result.location = index.location;

            return result;
        }
    }

    LValue compileLValue(AstExpr node, RegScope rs) {
        setDebugLine(node);

        if (node instanceof AstExprLocal expr) {
            int reg = getExprLocalReg(expr);
            if (reg >= 0) {
                LValue result = new LValue(LValue.Kind.Kind_Local);
                result.reg = u8(reg);
                result.location = node.location;

                return result;
            } else {
                assert expr.upvalue;

                LValue result = new LValue(LValue.Kind.Kind_Upvalue);
                result.upval = getUpval(expr.local);
                result.location = node.location;

                return result;
            }
        } else if (node instanceof AstExprGlobal expr) {
            LValue result = new LValue(LValue.Kind.Kind_Global);
            result.name = sref(expr.name);
            result.location = node.location;

            return result;
        } else if (node instanceof AstExprIndexName expr) {
            LValue result = new LValue(LValue.Kind.Kind_IndexName);
            result.reg = compileExprAuto(expr.expr, rs);
            result.name = sref(expr.index);
            result.location = node.location;

            return result;
        } else if (node instanceof AstExprIndexExpr expr) {
            int reg = compileExprAuto(expr.expr, rs);

            return compileLValueIndex(reg, expr.index, rs);
        } else {
            throw new IllegalStateException("Unknown assignment expression");
        }
    }

    void compileLValueUse(LValue lv, int reg, boolean set, AstExpr targetExpr) {
        setDebugLine(lv.location);

        switch (lv.kind) {
            case Kind_Local:
                if (set)
                    bytecode.emitABC(LOP_MOVE, lv.reg, reg, 0);
                else
                    bytecode.emitABC(LOP_MOVE, reg, lv.reg, 0);
                break;

            case Kind_Upvalue:
                bytecode.emitABC(set ? LOP_SETUPVAL : LOP_GETUPVAL, reg, lv.upval, 0);
                break;

            case Kind_Global: {
                int cid = bytecode.addConstantString(lv.name);
                if (cid < 0)
                    CompileError.raise(lv.location, "Exceeded constant limit; simplify the code to compile");

                bytecode.emitABC(set ? LOP_SETGLOBAL : LOP_GETGLOBAL, reg, 0, u8(BytecodeBuilder.getStringHash(lv.name)));
                bytecode.emitAux(cid);
            }
            break;

            case Kind_IndexName: {
                int cid = bytecode.addConstantString(lv.name);
                if (cid < 0)
                    CompileError.raise(lv.location, "Exceeded constant limit; simplify the code to compile");

                bytecode.emitABC(set ? LOP_SETTABLEKS : LOP_GETTABLEKS, reg, lv.reg, u8(BytecodeBuilder.getStringHash(lv.name)));
                bytecode.emitAux(cid);

                if (targetExpr != null) {
                    if (targetExpr instanceof AstExprIndexName targetExprIndexName)
                        hintTemporaryExprRegType(targetExprIndexName.expr, lv.reg, LBC_TYPE_TABLE, 2);
                }
            }
            break;

            case Kind_IndexNumber:
                bytecode.emitABC(set ? LOP_SETTABLEN : LOP_GETTABLEN, reg, lv.reg, lv.number);

                if (targetExpr != null) {
                    if (targetExpr instanceof AstExprIndexExpr targetExprIndexExpr)
                        hintTemporaryExprRegType(targetExprIndexExpr.expr, lv.reg, LBC_TYPE_TABLE, 1);
                }
                break;

            case Kind_IndexExpr:
                bytecode.emitABC(set ? LOP_SETTABLE : LOP_GETTABLE, reg, lv.reg, lv.index);

                if (targetExpr != null) {
                    if (targetExpr instanceof AstExprIndexExpr targetExprIndexExpr) {
                        hintTemporaryExprRegType(targetExprIndexExpr.expr, lv.reg, LBC_TYPE_TABLE, 1);
                        hintTemporaryExprRegType(targetExprIndexExpr.index, lv.index, LBC_TYPE_NUMBER, 1);
                    }
                }
                break;

            default:
                throw new IllegalStateException("Unknown lvalue kind");
        }
    }

    void compileAssign(LValue lv, int source, AstExpr targetExpr) {
        compileLValueUse(lv, source, true, targetExpr);
    }

    AstExprLocal getExprLocal(AstExpr node) {
        return ConstantFolding.unwrapExprOfType(node, AstExprLocal.class);
    }

    int getExprLocalReg(AstExpr node) {
        AstExprLocal expr = getExprLocal(node);
        if (expr != null) {
            Local l = locals.get(expr.local);

            return l != null && l.allocated ? l.reg : -1;
        }
        return -1;
    }

    boolean isStatBreak(AstStat node) {
        if (node instanceof AstStatBlock stat)
            return stat.body.size() == 1 && stat.body.get(0) instanceof AstStatBreak;

        return node instanceof AstStatBreak;
    }

    AstStatContinue extractStatContinue(AstStatBlock block) {
        if (block.body.size() == 1)
            return block.body.get(0) instanceof AstStatContinue c ? c : null;
        else
            return null;
    }

    void compileStatIf(AstStatIf stat) {
        if (isConstantFalse(stat.condition)) {
            if (stat.elsebody != null)
                compileStat(stat.elsebody);
            return;
        }

        if (stat.condition instanceof AstExprBinary cand && cand.op == AstExprBinary.Op.And && isConstantFalse(cand.right)) {
            compileExprSide(cand.left);
            if (stat.elsebody != null)
                compileStat(stat.elsebody);
            return;
        }

        if (stat.elsebody == null && isStatBreak(stat.thenbody) && !areLocalsCaptured(loops.get(loops.size() - 1).localOffset)) {
            ArrayList<Integer> elseJump = new ArrayList<>();
            compileConditionValue(stat.condition, null, elseJump, true);

            for (int jump : elseJump)
                loopJumps.add(new LoopJump(LoopJump.Type.Break, jump));
            return;
        }

        AstStatContinue continueStatement = extractStatContinue(stat.thenbody);

        if (stat.elsebody == null && continueStatement != null && !areLocalsCaptured(loops.get(loops.size() - 1).localOffsetContinue)) {
            if (loops.get(loops.size() - 1).continueUsed == null)
                loops.get(loops.size() - 1).continueUsed = continueStatement;

            ArrayList<Integer> elseJump = new ArrayList<>();
            compileConditionValue(stat.condition, null, elseJump, true);

            for (int jump : elseJump)
                loopJumps.add(new LoopJump(LoopJump.Type.Continue, jump));
            return;
        }

        ArrayList<Integer> elseJump = new ArrayList<>();
        compileConditionValue(stat.condition, null, elseJump, false);

        compileStat(stat.thenbody);

        if (stat.elsebody != null && elseJump.size() > 0) {
            if (alwaysTerminates(stat.thenbody)) {
                int elseLabel = bytecode.emitLabel();

                compileStat(stat.elsebody);

                patchJumps(stat, elseJump, elseLabel);
            } else {
                int thenLabel = bytecode.emitLabel();

                bytecode.emitAD(LOP_JUMP, 0, 0);

                int elseLabel = bytecode.emitLabel();

                compileStat(stat.elsebody);

                int endLabel = bytecode.emitLabel();

                patchJumps(stat, elseJump, elseLabel);
                patchJump(stat, thenLabel, endLabel);
            }
        } else {
            int endLabel = bytecode.emitLabel();

            patchJumps(stat, elseJump, endLabel);
        }
    }

    void compileStatWhile(AstStatWhile stat) {
        if (isConstantFalse(stat.condition))
            return;

        int oldJumps = loopJumps.size();
        int oldLocals = localStack.size();

        loops.add(new Loop(oldLocals, oldLocals, null));
        hasLoops = true;

        int loopLabel = bytecode.emitLabel();

        ArrayList<Integer> elseJump = new ArrayList<>();
        compileConditionValue(stat.condition, null, elseJump, false);

        compileStat(stat.body);

        int contLabel = bytecode.emitLabel();

        int backLabel = bytecode.emitLabel();

        setDebugLine(stat.condition);

        bytecode.emitAD(LOP_JUMPBACK, 0, 0);

        int endLabel = bytecode.emitLabel();

        patchJump(stat, backLabel, loopLabel);
        patchJumps(stat, elseJump, endLabel);

        patchLoopJumps(stat, oldJumps, endLabel, contLabel);
        resizeLoopJumps(oldJumps);

        loops.remove(loops.size() - 1);
    }

    void resizeLoopJumps(int size) {
        while (loopJumps.size() > size)
            loopJumps.remove(loopJumps.size() - 1);
    }

    void compileStatRepeat(AstStatRepeat stat) {
        int oldJumps = loopJumps.size();
        int oldLocals = localStack.size();

        loops.add(new Loop(oldLocals, oldLocals, null));
        hasLoops = true;

        int loopLabel = bytecode.emitLabel();

        AstStatBlock body = stat.body;

        try (RegScope rs = new RegScope(this)) {
            boolean continueValidated = false;
            int conditionLocals = 0;

            for (int i = 0; i < body.body.size(); ++i) {
                popStatLocals(body, body.body.get(i), oldLocals);

                compileStat(body.body.get(i));

                Loop backLoop = loops.get(loops.size() - 1);

                if (backLoop.continueUsed == null)
                    backLoop.localOffsetContinue = localStack.size();

                if (backLoop.continueUsed != null && !continueValidated) {
                    validateContinueUntil(backLoop.continueUsed, stat.condition, body, i + 1);
                    continueValidated = true;
                    conditionLocals = localStack.size();
                }
            }

            if (continueValidated) {
                setDebugLineEnd(body.body.get(body.body.size() - 1));

                closeLocals(conditionLocals);

                popLocals(conditionLocals);
            }

            int contLabel = bytecode.emitLabel();

            int endLabel;

            setDebugLine(stat.condition);

            if (isConstantTrue(stat.condition)) {
                closeLocals(oldLocals);

                endLabel = bytecode.emitLabel();
            } else {
                ArrayList<Integer> skipJump = new ArrayList<>();
                compileConditionValue(stat.condition, null, skipJump, true);

                closeLocals(oldLocals);

                int backLabel = bytecode.emitLabel();

                bytecode.emitAD(LOP_JUMPBACK, 0, 0);

                int skipLabel = bytecode.emitLabel();

                closeLocals(oldLocals);

                endLabel = bytecode.emitLabel();

                patchJump(stat, backLabel, loopLabel);
                patchJumps(stat, skipJump, skipLabel);
            }

            popLocals(oldLocals);

            patchLoopJumps(stat, oldJumps, endLabel, contLabel);
            resizeLoopJumps(oldJumps);

            loops.remove(loops.size() - 1);
        }
    }

    void compileInlineReturn(AstStatReturn stat, boolean fallthrough) {
        setDebugLine(stat);

        InlineFrame frame = inlineFrames.get(inlineFrames.size() - 1);

        compileExprListTemp(stat.list, frame.target, frame.targetCount, false);

        closeLocals(frame.localOffset);

        int jumpLabel = bytecode.emitLabel();
        bytecode.emitAD(LOP_JUMP, 0, 0);

        inlineFrames.get(inlineFrames.size() - 1).returnJumps.add(jumpLabel);
    }

    void compileStatReturn(AstStatReturn stat) {
        if (stat.list.size() >= 255)
            CompileError.raise(stat.location, "Exceeded return count limit; simplify the code to compile");

        try (RegScope rs = new RegScope(this)) {
            int temp = 0;
            boolean consecutive = false;
            boolean multRet = false;

            int firstReg = stat.list.size() > 0 ? getExprLocalReg(stat.list.get(0)) : -1;
            if (firstReg >= 0) {
                temp = u8(firstReg);
                consecutive = true;

                for (int i = 1; i < stat.list.size(); ++i)
                    if (getExprLocalReg(stat.list.get(i)) != temp + i) {
                        consecutive = false;
                        break;
                    }
            }

            if (!consecutive && stat.list.size() > 1) {
                List<AstExpr> list = stat.list;
                boolean allLocals = true;

                for (AstExpr expr : list) {
                    if (getExprLocalReg(expr) == -1)
                        allLocals = false;
                }

                if (allLocals) {
                    int base = u8(getExprLocalReg(list.get(0)));
                    int prefix = 1;

                    while (prefix < list.size() && getExprLocalReg(list.get(prefix)) == base + prefix)
                        prefix++;

                    if (base + prefix == regTop) {
                        int tail = allocReg(stat, list.size() - prefix);
                        assert tail == base + prefix;

                        for (int i = prefix; i < list.size(); i++)
                            bytecode.emitABC(LOP_MOVE, u8(base + i), u8(getExprLocalReg(list.get(i))), 0);

                        temp = base;
                        consecutive = true;
                    }
                }
            }

            if (!consecutive && stat.list.size() == 1 && !isExprMultRet(stat.list.get(0))) {
                temp = allocReg(stat, 1);
                temp = compileExprAutoTemp(stat.list.get(0), temp);
            } else if (!consecutive && stat.list.size() > 0) {
                temp = allocReg(stat, stat.list.size());

                for (int i = 0; i < stat.list.size(); ++i)
                    if (i + 1 == stat.list.size())
                        multRet = compileExprTempMultRet(stat.list.get(i), u8(temp + i));
                    else
                        compileExprTempTop(stat.list.get(i), u8(temp + i));
            }

            closeLocals(0);

            if (multRet)
                hasMultiRet = true;

            bytecode.emitABC(LOP_RETURN, u8(temp), multRet ? 0 : u8(stat.list.size() + 1), 0);
        }
    }

    boolean areLocalsRedundant(AstStatLocal stat) {
        if (stat.values.size() > stat.vars.size())
            return false;

        for (AstLocal local : stat.vars) {
            Variable v = variables.get(local);
            if (v == null || !v.constant)
                return false;
        }

        return true;
    }

    void compileStatLocal(AstStatLocal stat) {
        if (options.optimizationLevel >= 1 && options.debugLevel <= 1 && areLocalsRedundant(stat))
            return;

        if (options.optimizationLevel >= 1 && stat.vars.size() == 1 && stat.values.size() == 1) {
            AstExprLocal re = getExprLocal(stat.values.get(0));
            if (re != null) {
                Variable lv = variables.get(stat.vars.get(0));
                Variable rv = variables.get(re.local);

                int reg = getExprLocalReg(re);
                if (reg >= 0 && (lv == null || !lv.written) && (rv == null || !rv.written)) {
                    pushLocal(stat.vars.get(0), u8(reg), kDefaultAllocPc);
                    return;
                }
            }

            if (!inlineFrames.isEmpty() && inlineFrames.get(inlineFrames.size() - 1).resultLocal == stat.vars.get(0)) {
                compileExprTemp(stat.values.get(0), inlineFrames.get(inlineFrames.size() - 1).target);

                for (int i = stat.vars.size(); i < stat.values.size(); ++i)
                    compileExprSide(stat.values.get(i));

                pushLocal(stat.vars.get(0), inlineFrames.get(inlineFrames.size() - 1).target, kDefaultAllocPc);
                return;
            }

            int[] reuseTarget = {kInvalidReg};
            if (tryReuseLocalReg(stat.vars.get(0), reuseTarget)) {
                int allocpc = bytecode.getDebugPC();
                compileExprTemp(stat.values.get(0), reuseTarget[0]);
                pushLocal(stat.vars.get(0), reuseTarget[0], allocpc);
                return;
            }
        }

        int vars = allocReg(stat, stat.vars.size());
        int allocpc = bytecode.getDebugPC();

        compileExprListTemp(stat.values, vars, u8(stat.vars.size()), true);

        for (int i = 0; i < stat.vars.size(); ++i) {
            AstLocal local = stat.vars.get(i);

            pushLocal(local, u8(vars + i), allocpc);
        }
    }

    boolean tryCompileUnrolledFor(AstStatFor stat, int thresholdBase, int thresholdMaxBoost) {
        Constant one = newConstant(Constant.Type.Type_Number);
        one.valueNumber = 1.0;

        Constant fromc = getConstant(stat.from);
        Constant toc = getConstant(stat.to);
        Constant stepc = stat.step != null ? getConstant(stat.step) : one;

        int tripCount = (fromc.type == Constant.Type.Type_Number && toc.type == Constant.Type.Type_Number && stepc.type == Constant.Type.Type_Number)
            ? CostModel.getTripCount(fromc.valueNumber, toc.valueNumber, stepc.valueNumber)
            : -1;

        if (tripCount < 0) {
            return false;
        }

        if (tripCount == 0) {
            return true;
        }

        if (tripCount > thresholdBase) {
            return false;
        }

        Variable lv = variables.get(stat.var);
        if (lv != null && lv.written) {
            return false;
        }

        AstLocal var = stat.var;
        long costModel = CostModel.modelCost(stat.body, new AstLocal[] {var}, 1, builtins, constants);

        boolean[] varc = {true};
        int unrolledCost = CostModel.computeCost(costModel, varc, 1) * tripCount;
        int baselineCost = (CostModel.computeCost(costModel, null, 0) + 1) * tripCount;
        int unrollProfit = (unrolledCost == 0) ? thresholdMaxBoost : Math.min(thresholdMaxBoost, 100 * baselineCost / unrolledCost);

        int threshold = thresholdBase * unrollProfit / 100;

        if (unrolledCost > threshold) {
            return false;
        }

        compileUnrolledFor(stat, tripCount, fromc.valueNumber, stepc.valueNumber);
        return true;
    }

    void compileUnrolledFor(AstStatFor stat, int tripCount, double from, double step) {
        AstLocal var = stat.var;

        int oldLocals = localStack.size();
        int oldJumps = loopJumps.size();

        loops.add(new Loop(oldLocals, oldLocals, null));

        exprChanges.clear();
        localChanges.clear();

        for (int iv = 0; iv < tripCount; ++iv) {
            Constant loopConstant = locstants.computeIfAbsent(var, k -> newConstant(Constant.Type.Type_Unknown));
            loopConstant.type = Constant.Type.Type_Number;
            loopConstant.valueNumber = from + iv * step;

            if (iv == 0)
                ConstantFolding.foldConstants(
                    constants,
                    variables,
                    locstants,
                    builtinsFold,
                    builtinsFoldLibraryK,
                    options.vectorPrecision == 1,
                    options.libraryMemberConstantCb,
                    stat,
                    names,
                    tableConstants,
                    exprChanges,
                    localChanges
                );
            else
                ConstantFolding.foldConstants(
                    constants,
                    variables,
                    locstants,
                    builtinsFold,
                    builtinsFoldLibraryK,
                    options.vectorPrecision == 1,
                    options.libraryMemberConstantCb,
                    stat,
                    names,
                    tableConstants,
                    null,
                    null
                );

            int iterJumps = loopJumps.size();

            compileStat(stat.body);

            int contLabel = bytecode.emitLabel();

            for (int i = iterJumps; i < loopJumps.size(); ++i)
                if (loopJumps.get(i).type == LoopJump.Type.Continue)
                    patchJump(stat, loopJumps.get(i).label, contLabel);
        }

        int endLabel = bytecode.emitLabel();

        for (int i = oldJumps; i < loopJumps.size(); ++i)
            if (loopJumps.get(i).type == LoopJump.Type.Break)
                patchJump(stat, loopJumps.get(i).label, endLabel);

        resizeLoopJumps(oldJumps);

        loops.remove(loops.size() - 1);

        locstants.computeIfAbsent(var, k -> newConstant(Constant.Type.Type_Unknown)).type = Constant.Type.Type_Unknown;

        ConstantFolding.undoChanges(constants, exprChanges);
        ConstantFolding.undoChangesLocals(locstants, localChanges);
    }

    void compileStatFor(AstStatFor stat) {
        try (RegScope rs = new RegScope(this)) {
            if (options.optimizationLevel >= 2 && isConstant(stat.to) && isConstant(stat.from) && (stat.step == null || isConstant(stat.step)))
                if (tryCompileUnrolledFor(stat, LuauCompileLoopUnrollThreshold, LuauCompileLoopUnrollThresholdMaxBoost))
                    return;

            int oldLocals = localStack.size();
            int oldJumps = loopJumps.size();

            loops.add(new Loop(oldLocals, oldLocals, null));
            hasLoops = true;

            int regs = allocReg(stat, 3);

            int varreg = regs + 2;
            int varregallocpc = bytecode.getDebugPC();

            Variable il = variables.get(stat.var);
            if (il != null && il.written)
                varreg = allocReg(stat, 1);

            compileExprTemp(stat.from, u8(regs + 2));
            compileExprTemp(stat.to, u8(regs + 0));

            if (stat.step != null)
                compileExprTemp(stat.step, u8(regs + 1));
            else
                bytecode.emitABC(LOP_LOADN, u8(regs + 1), 1, 0);

            int forLabel = bytecode.emitLabel();

            bytecode.emitAD(LOP_FORNPREP, regs, 0);

            int loopLabel = bytecode.emitLabel();

            if (varreg != regs + 2)
                bytecode.emitABC(LOP_MOVE, varreg, regs + 2, 0);

            pushLocal(stat.var, varreg, varregallocpc);

            compileStat(stat.body);

            closeLocals(oldLocals);
            popLocals(oldLocals);

            setDebugLine(stat);

            int contLabel = bytecode.emitLabel();

            int backLabel = bytecode.emitLabel();

            bytecode.emitAD(LOP_FORNLOOP, regs, 0);

            int endLabel = bytecode.emitLabel();

            patchJump(stat, forLabel, endLabel);
            patchJump(stat, backLabel, loopLabel);

            patchLoopJumps(stat, oldJumps, endLabel, contLabel);
            resizeLoopJumps(oldJumps);

            loops.remove(loops.size() - 1);
        }
    }

    void compileStatForIn(AstStatForIn stat) {
        try (RegScope rs = new RegScope(this)) {
            int oldLocals = localStack.size();
            int oldJumps = loopJumps.size();

            loops.add(new Loop(oldLocals, oldLocals, null));
            hasLoops = true;

            int regs = allocReg(stat, 3);

            compileExprListTemp(stat.values, regs, 3, true);

            int vars = allocReg(stat, Math.max(stat.vars.size(), 2));
            assert vars == regs + 3;
            int varsallocpc = bytecode.getDebugPC();

            int skipOp = LOP_FORGPREP;

            if (options.optimizationLevel >= 1 && stat.vars.size() <= 2) {
                if (stat.values.size() == 1 && stat.values.get(0) instanceof AstExprCall valueCall) {
                    Builtin builtin = Builtins.getBuiltin(valueCall.func, globals, variables);

                    if (builtin.isGlobal("ipairs"))
                        skipOp = LOP_FORGPREP_INEXT;
                    else if (builtin.isGlobal("pairs"))
                        skipOp = LOP_FORGPREP_NEXT;
                } else if (stat.values.size() == 2 && (!getfenvUsed && !setfenvUsed)) {
                    Builtin builtin = Builtins.getBuiltin(stat.values.get(0), globals, variables);

                    if (builtin.isGlobal("next"))
                        skipOp = LOP_FORGPREP_NEXT;
                }
            }

            int skipLabel = bytecode.emitLabel();

            bytecode.emitAD(skipOp, regs, 0);

            int loopLabel = bytecode.emitLabel();

            for (int i = 0; i < stat.vars.size(); ++i)
                pushLocal(stat.vars.get(i), u8(vars + i), varsallocpc);

            compileStat(stat.body);

            closeLocals(oldLocals);
            popLocals(oldLocals);

            setDebugLine(stat);

            int contLabel = bytecode.emitLabel();

            int backLabel = bytecode.emitLabel();

            bytecode.emitAD(LOP_FORGLOOP, regs, 0);
            bytecode.emitAux((skipOp == LOP_FORGPREP_INEXT ? 0x80000000 : 0) | stat.vars.size());

            int endLabel = bytecode.emitLabel();

            patchJump(stat, skipLabel, backLabel);
            patchJump(stat, backLabel, loopLabel);

            patchLoopJumps(stat, oldJumps, endLabel, contLabel);
            resizeLoopJumps(oldJumps);

            loops.remove(loops.size() - 1);
        }
    }

    static final class Assignment {
        LValue lvalue;

        int conflictReg = kInvalidReg;
        int valueReg = kInvalidReg;
    }

    void resolveAssignConflicts(AstStat stat, List<Assignment> vars, List<AstExpr> values) {
        final class Visitor extends AstVisitor {
            Compiler self;

            boolean[] conflict = new boolean[256];
            boolean[] assigned = new boolean[256];

            Visitor(Compiler self) {
                this.self = self;
            }

            @Override
            public boolean visit(AstExprLocal node) {
                int reg = self.getLocalReg(node.local);

                if (reg >= 0 && assigned[reg])
                    conflict[reg] = true;

                return true;
            }
        }

        Visitor visitor = new Visitor(this);

        for (int i = 0; i < vars.size(); ++i) {
            LValue li = vars.get(i).lvalue;

            if (li.kind == LValue.Kind.Kind_Local) {
                if (i < values.size())
                    values.get(i).visit(visitor);

                visitor.assigned[li.reg] = true;
            }
        }

        for (int i = 0; i < vars.size(); ++i) {
            LValue li = vars.get(i).lvalue;

            if (li.kind != LValue.Kind.Kind_Local && i < values.size())
                values.get(i).visit(visitor);
        }

        for (int i = vars.size(); i < values.size(); ++i)
            values.get(i).visit(visitor);

        for (Assignment var : vars) {
            LValue li = var.lvalue;

            if ((li.kind == LValue.Kind.Kind_IndexName || li.kind == LValue.Kind.Kind_IndexNumber || li.kind == LValue.Kind.Kind_IndexExpr)
                && visitor.assigned[li.reg])
                visitor.conflict[li.reg] = true;

            if (li.kind == LValue.Kind.Kind_IndexExpr && visitor.assigned[li.index])
                visitor.conflict[li.index] = true;
        }

        for (Assignment var : vars) {
            LValue li = var.lvalue;

            if (li.kind == LValue.Kind.Kind_Local && visitor.conflict[li.reg])
                var.conflictReg = allocReg(stat, 1);
        }
    }

    void compileStatAssign(AstStatAssign stat) {
        try (RegScope rs = new RegScope(this)) {
            if (stat.vars.size() == 1 && stat.values.size() == 1) {
                LValue var = compileLValue(stat.vars.get(0), rs);

                if (var.kind == LValue.Kind.Kind_Local) {
                    compileExpr(stat.values.get(0), var.reg);
                } else {
                    int reg = compileExprAuto(stat.values.get(0), rs);

                    setDebugLine(stat.vars.get(0));
                    compileAssign(var, reg, stat.vars.get(0));
                }
                return;
            }

            ArrayList<Assignment> vars = new ArrayList<>(stat.vars.size());
            for (int i = 0; i < stat.vars.size(); ++i)
                vars.add(new Assignment());

            for (int i = 0; i < stat.vars.size(); ++i)
                vars.get(i).lvalue = compileLValue(stat.vars.get(i), rs);

            resolveAssignConflicts(stat, vars, stat.values);

            for (int i = 0; i < stat.vars.size() && i < stat.values.size(); ++i) {
                AstExpr value = stat.values.get(i);

                if (i + 1 == stat.values.size() && stat.vars.size() > stat.values.size()) {
                    int rest = stat.vars.size() - stat.values.size() + 1;
                    int temp = allocReg(stat, rest);

                    compileExprTempN(value, temp, u8(rest), true);

                    for (int j = i; j < stat.vars.size(); ++j)
                        vars.get(j).valueReg = u8(temp + (j - i));
                } else {
                    Assignment var = vars.get(i);

                    if (var.lvalue.kind == LValue.Kind.Kind_Local) {
                        var.valueReg = (var.conflictReg == kInvalidReg) ? var.lvalue.reg : var.conflictReg;

                        compileExpr(stat.values.get(i), var.valueReg);
                    } else {
                        var.valueReg = compileExprAuto(stat.values.get(i), rs);
                    }
                }
            }

            for (int i = stat.vars.size(); i < stat.values.size(); ++i)
                compileExprSide(stat.values.get(i));

            int varPos = 0;
            for (Assignment var : vars) {
                assert var.valueReg != kInvalidReg;

                if (var.lvalue.kind != LValue.Kind.Kind_Local) {
                    setDebugLine(var.lvalue.location);

                    if (varPos < stat.vars.size())
                        compileAssign(var.lvalue, var.valueReg, stat.vars.get(varPos));
                    else
                        compileAssign(var.lvalue, var.valueReg, null);
                }

                varPos++;
            }

            for (Assignment var : vars) {
                if (var.lvalue.kind == LValue.Kind.Kind_Local && var.valueReg != var.lvalue.reg)
                    bytecode.emitABC(LOP_MOVE, var.lvalue.reg, var.valueReg, 0);
            }
        }
    }

    void compileStatCompoundAssign(AstStatCompoundAssign stat) {
        try (RegScope rs = new RegScope(this)) {
            LValue var = compileLValue(stat.var, rs);

            int target = (var.kind == LValue.Kind.Kind_Local) ? var.reg : allocReg(stat, 1);

            switch (stat.op) {
                case Add:
                case Sub:
                case Mul:
                case Div:
                case FloorDiv:
                case Mod:
                case Pow: {
                    if (var.kind != LValue.Kind.Kind_Local)
                        compileLValueUse(var, target, false, stat.var);

                    int rc = getConstantNumber(stat.value);

                    if (rc >= 0 && rc <= 255) {
                        bytecode.emitABC(getBinaryOpArith(stat.op, true), target, target, u8(rc));
                    } else {
                        int rr = compileExprAuto(stat.value, rs);

                        bytecode.emitABC(getBinaryOpArith(stat.op), target, target, rr);

                        if (var.kind != LValue.Kind.Kind_Local)
                            hintTemporaryRegType(stat.var, target, LBC_TYPE_NUMBER, 1);

                        hintTemporaryExprRegType(stat.value, rr, LBC_TYPE_NUMBER, 1);
                    }
                }
                break;

                case Concat: {
                    ArrayList<AstExpr> args = new ArrayList<>();
                    args.add(stat.value);

                    unrollConcats(args);

                    int regs = allocReg(stat, 1 + args.size());

                    compileLValueUse(var, regs, false, stat.var);

                    for (int i = 0; i < args.size(); ++i)
                        compileExprTempTop(args.get(i), u8(regs + 1 + i));

                    bytecode.emitABC(LOP_CONCAT, target, regs, u8(regs + args.size()));
                }
                break;

                default:
                    throw new IllegalStateException("Unexpected compound assignment operation");
            }

            if (var.kind != LValue.Kind.Kind_Local)
                compileAssign(var, target, stat.var);
        }
    }

    void compileStatFunction(AstStatFunction stat) {
        int nameReg = getExprLocalReg(stat.name);
        if (nameReg >= 0) {
            compileExpr(stat.func, u8(nameReg));
            return;
        }

        try (RegScope rs = new RegScope(this)) {
            int reg = allocReg(stat, 1);

            compileExprTemp(stat.func, reg);

            LValue var = compileLValue(stat.name, rs);
            compileAssign(var, reg, stat.name);
        }
    }

    void compileStat(AstStat node) {
        setDebugLine(node);

        if (options.coverageLevel >= 1 && needsCoverage(node)) {
            bytecode.emitABC(LOP_COVERAGE, 0, 0, 0);
        }

        if (node instanceof AstStatBlock stat) {
            try (RegScope rs = new RegScope(this)) {
                int oldLocals = localStack.size();

                boolean terminatesEarly = false;

                for (int i = 0; i < stat.body.size(); ++i) {
                    AstStat bodyStat = stat.body.get(i);

                    popStatLocals(stat, bodyStat, 0);

                    compileStat(bodyStat);

                    if (alwaysTerminates(bodyStat)) {
                        terminatesEarly = true;
                        break;
                    }
                }

                if (!terminatesEarly)
                    closeLocals(oldLocals);

                popLocals(oldLocals);
            }
        } else if (node instanceof AstStatIf stat) {
            compileStatIf(stat);
        } else if (node instanceof AstStatWhile stat) {
            compileStatWhile(stat);
        } else if (node instanceof AstStatRepeat stat) {
            compileStatRepeat(stat);
        } else if (node instanceof AstStatBreak) {
            assert !loops.isEmpty();

            closeLocals(loops.get(loops.size() - 1).localOffset);

            int label = bytecode.emitLabel();

            bytecode.emitAD(LOP_JUMP, 0, 0);

            loopJumps.add(new LoopJump(LoopJump.Type.Break, label));
        } else if (node instanceof AstStatContinue stat) {
            assert !loops.isEmpty();

            if (loops.get(loops.size() - 1).continueUsed == null)
                loops.get(loops.size() - 1).continueUsed = stat;

            closeLocals(loops.get(loops.size() - 1).localOffsetContinue);

            int label = bytecode.emitLabel();

            bytecode.emitAD(LOP_JUMP, 0, 0);

            loopJumps.add(new LoopJump(LoopJump.Type.Continue, label));
        } else if (node instanceof AstStatReturn stat) {
            if (options.optimizationLevel >= 2 && !inlineFrames.isEmpty())
                compileInlineReturn(stat, false);
            else
                compileStatReturn(stat);
        } else if (node instanceof AstStatExpr stat) {
            if (stat.expr instanceof AstExprCall expr) {
                int target = u8(regTop);

                compileExprCall(expr, target, 0);
            } else {
                compileExprSide(stat.expr);
            }
        } else if (node instanceof AstStatLocal stat) {
            compileStatLocal(stat);
        } else if (node instanceof AstStatFor stat) {
            compileStatFor(stat);
        } else if (node instanceof AstStatForIn stat) {
            compileStatForIn(stat);
        } else if (node instanceof AstStatAssign stat) {
            compileStatAssign(stat);
        } else if (node instanceof AstStatCompoundAssign stat) {
            compileStatCompoundAssign(stat);
        } else if (node instanceof AstStatFunction stat) {
            compileStatFunction(stat);
        } else if (node instanceof AstStatLocalFunction stat) {
            int[] varRef = {kInvalidReg};

            if (!tryReuseLocalReg(stat.name, varRef))
                varRef[0] = allocReg(stat, 1);

            int var = varRef[0];

            pushLocal(stat.name, var, kDefaultAllocPc);
            compileExprFunction(stat.func, var);

            Local l = locals.get(stat.name);

            l.debugpc = bytecode.getDebugPC();
        } else if (node instanceof AstStatTypeAlias alias) {
            if (alias.exported && atTopLevel())
                hasTypeExports = true;
        } else if (node instanceof AstStatTypeFunction) {
        } else {
        }
    }

    void validateContinueUntil(AstStat cont, AstExpr condition, AstStatBlock body, int start) {
        UndefinedLocalVisitor visitor = new UndefinedLocalVisitor(this);

        for (int i = start; i < body.body.size(); ++i) {
            if (body.body.get(i) instanceof AstStatLocal stat) {
                for (AstLocal local : stat.vars)
                    visitor.locals.add(local);
            } else if (body.body.get(i) instanceof AstStatLocalFunction stat) {
                visitor.locals.add(stat.name);
            }
        }

        condition.visit(visitor);

        if (visitor.undef != null)
            CompileError.raise(
                condition.location,
                "Local %s used in the repeat..until condition is undefined because continue statement on line %d jumps over it",
                visitor.undef.name,
                cont.location.begin.line + 1
            );
    }

    void gatherConstUpvals(AstExprFunction func) {
        ConstUpvalueVisitor visitor = new ConstUpvalueVisitor(this);
        func.body.visit(visitor);

        for (AstLocal local : visitor.upvals)
            getUpval(local);
    }

    void pushLocal(AstLocal local, int reg, int allocpc) {
        if (localStack.size() >= kMaxLocalCount)
            CompileError.raise(
                local.location, "Out of local registers when trying to allocate %s: exceeded limit %d", local.name, kMaxLocalCount
            );

        localStack.add(local);

        Local l = locals.computeIfAbsent(local, k -> new Local());

        assert !l.allocated;

        l.reg = reg;
        l.allocated = true;
        l.debugpc = bytecode.getDebugPC();
        l.allocpc = allocpc == kDefaultAllocPc ? l.debugpc : allocpc;

        regCaptured[reg] = l.captured;

        localUses[reg]++;
    }

    boolean areLocalsCaptured(int start) {
        assert start <= localStack.size();

        for (int i = start; i < localStack.size(); ++i) {
            Local l = locals.get(localStack.get(i));
            assert l != null;

            if (l.captured)
                return true;
        }

        return false;
    }

    void closeLocals(int start) {
        assert start <= localStack.size();

        boolean captured = false;
        int captureReg = 255;

        for (int i = start; i < localStack.size(); ++i) {
            Local l = locals.get(localStack.get(i));
            assert l != null;

            if (l.captured) {
                captured = true;
                captureReg = Math.min(captureReg, l.reg);
            }
        }

        if (captured) {
            bytecode.emitABC(LOP_CLOSEUPVALS, captureReg, 0, 0);
        }
    }

    static final class Local {
        int reg = 0;
        boolean allocated = false;
        boolean captured = false;
        boolean reused = false;
        int debugpc = 0;
        int allocpc = 0;

        Local copy() {
            Local c = new Local();
            c.reg = reg;
            c.allocated = allocated;
            c.captured = captured;
            c.reused = reused;
            c.debugpc = debugpc;
            c.allocpc = allocpc;
            return c;
        }
    }

    void recordLocalDebugInfo(AstLocal astLocal, Local l, boolean isArgument, int endpc) {
        if (options.debugLevel >= 2) {
            bytecode.pushDebugLocal(sref(astLocal.name), l.reg, l.debugpc, endpc);
        }

        if (options.typeInfoLevel >= 1 && !isArgument) {
            int ty = LBC_TYPE_ANY;

            Integer recordedTy = localTypes.get(astLocal);
            if (recordedTy != null)
                ty = recordedTy;

            bytecode.pushLocalTypeInfo(ty, l.reg, l.allocpc, endpc);
        }
    }

    boolean releaseLocal(Local l) {
        l.allocated = false;

        regCaptured[l.reg] = false;

        assert localUses[l.reg] != 0;
        localUses[l.reg]--;
        return localUses[l.reg] == 0;
    }

    int freeLocalLowerBound(int reg) {
        int lo = 0;
        int hi = freeLocalRegs.size();

        while (lo < hi) {
            int mid = (lo + hi) >>> 1;

            if (freeLocalRegs.get(mid).reg < reg)
                lo = mid + 1;
            else
                hi = mid;
        }

        return lo;
    }

    void popLocals(int start) {
        assert start <= localStack.size();

        for (int i = start; i < localStack.size(); ++i) {
            Local l = locals.get(localStack.get(i));
            assert l != null;

            if (l.reused) {
                int it = freeLocalLowerBound(l.reg);
                if (it != freeLocalRegs.size() && freeLocalRegs.get(it).reg == l.reg) {
                    FreeLocal found = freeLocalRegs.get(it);
                    recordLocalDebugInfo(found.astLocal, found.local, found.isArgument, bytecode.getDebugPC());
                    freeLocalRegs.remove(it);
                }

                l.allocated = false;
                l.reused = false;
            } else if (l.allocated) {
                releaseLocal(l);
                recordLocalDebugInfo(localStack.get(i), l, i < argCount, bytecode.getDebugPC());
            }
        }

        while (localStack.size() > start)
            localStack.remove(localStack.size() - 1);
    }

    void popStatLocals(AstStatBlock owner, AstStat beforeStat, int start) {
        if (options.optimizationLevel == 0)
            return;

        assert start <= localStack.size();

        for (int i = start; i < localStack.size(); ++i) {
            Local l = locals.get(localStack.get(i));
            assert l != null;

            if (!l.allocated || l.reused)
                continue;

            if (l.captured)
                continue;

            Variable var = variables.get(localStack.get(i));

            if (var == null)
                continue;

            if (var.owner != owner || var.nonLexicalUse)
                continue;

            Position statStart = beforeStat.location.begin;

            boolean dead;
            if (var.lastUsed == null) {
                dead = true;
            } else {
                Position localEnd = var.lastUsed.location.end;
                dead = statStart.line > localEnd.line || (statStart.line == localEnd.line && statStart.column > localEnd.column);
            }

            if (dead) {
                if (releaseLocal(l)) {
                    FreeLocal free = new FreeLocal();
                    free.reg = l.reg;
                    free.local = l.copy();
                    free.astLocal = localStack.get(i);
                    free.isArgument = i < argCount;

                    int it = freeLocalLowerBound(l.reg);
                    freeLocalRegs.add(it, free);

                    l.reused = true;
                } else {
                    recordLocalDebugInfo(localStack.get(i), l, i < argCount, bytecode.getDebugPC());
                }
            }
        }
    }

    void patchJump(AstNode node, int label, int target) {
        if (!bytecode.patchJumpD(label, target))
            CompileError.raise(node.location, "Exceeded jump distance limit; simplify the code to compile");
    }

    void patchJumps(AstNode node, List<Integer> labels, int target) {
        for (int l : labels)
            patchJump(node, l, target);
    }

    void patchLoopJumps(AstNode node, int oldJumps, int endLabel, int contLabel) {
        assert oldJumps <= loopJumps.size();

        for (int i = oldJumps; i < loopJumps.size(); ++i) {
            LoopJump lj = loopJumps.get(i);

            switch (lj.type) {
                case Break:
                    patchJump(node, lj.label, endLabel);
                    break;

                case Continue:
                    patchJump(node, lj.label, contLabel);
                    break;

                default:
                    throw new IllegalStateException("Unknown loop jump type");
            }
        }
    }

    int allocReg(AstNode node, int count) {
        int top = regTop;
        if (top + count > kMaxRegisterCount)
            CompileError.raise(node.location, "Out of registers when trying to allocate %d registers: exceeded limit %d", count, kMaxRegisterCount);

        regTop += count;
        stackSize = Math.max(stackSize, regTop);

        return u8(top);
    }

    boolean tryReuseLocalReg(AstLocal local, int[] reg) {
        if (freeLocalRegs.isEmpty())
            return false;

        Variable lv = variables.get(local);

        if (lv == null)
            return false;

        Local l = locals.get(local);

        if (l != null && l.captured)
            return false;

        FreeLocal free = freeLocalRegs.remove(freeLocalRegs.size() - 1);

        recordLocalDebugInfo(free.astLocal, free.local, free.isArgument, bytecode.getDebugPC());
        reg[0] = free.reg;

        assert reg[0] < regTop;
        return true;
    }

    void setDebugLine(AstNode node) {
        if (options.debugLevel >= 1)
            bytecode.setDebugLine(node.location.begin.line + 1);
    }

    void setDebugLine(Location location) {
        if (options.debugLevel >= 1)
            bytecode.setDebugLine(location.begin.line + 1);
    }

    void setDebugLineEnd(AstNode node) {
        if (options.debugLevel >= 1)
            bytecode.setDebugLine(node.location.end.line + 1);
    }

    boolean needsCoverage(AstNode node) {
        return !(node instanceof AstStatBlock) && !(node instanceof AstStatTypeAlias);
    }

    void hintTemporaryRegType(AstExpr expr, int reg, int expectedType, int instLength) {
        Integer ty = exprTypes.get(expr);
        if (ty != null) {
            if (ty != expectedType)
                bytecode.pushLocalTypeInfo(ty, reg, bytecode.getDebugPC() - instLength, bytecode.getDebugPC());
        }
    }

    void hintTemporaryExprRegType(AstExpr expr, int reg, int expectedType, int instLength) {
        if (getExprLocal(expr) == null)
            hintTemporaryRegType(expr, reg, expectedType, instLength);
    }

    static final class FenvVisitor extends AstVisitor {
        Compiler compiler;

        FenvVisitor(Compiler compiler) {
            this.compiler = compiler;
        }

        @Override
        public boolean visit(AstExprGlobal node) {
            if (node.name.equals("getfenv"))
                compiler.getfenvUsed = true;
            if (node.name.equals("setfenv"))
                compiler.setfenvUsed = true;

            return false;
        }
    }

    static final class FunctionVisitor extends AstVisitor {
        List<AstExprFunction> functions;
        boolean hasTypes = false;
        boolean hasNativeFunction = false;

        FunctionVisitor(List<AstExprFunction> functions) {
            this.functions = functions;
        }

        @Override
        public boolean visit(AstExprFunction node) {
            node.body.visit(this);

            for (AstLocal arg : node.args)
                hasTypes |= arg.annotation != null;

            assert !functions.contains(node);
            functions.add(node);

            if (!hasNativeFunction && node.hasNativeAttribute())
                hasNativeFunction = true;

            return false;
        }

        @Override
        public boolean visit(AstStatTypeFunction node) {
            return false;
        }
    }

    static final class UndefinedLocalVisitor extends AstVisitor {
        UndefinedLocalVisitor(Compiler self) {
            this.self = self;
            this.undef = null;
        }

        void check(AstLocal local) {
            if (undef == null && locals.contains(local))
                undef = local;
        }

        @Override
        public boolean visit(AstExprLocal node) {
            if (!node.upvalue)
                check(node.local);

            return false;
        }

        @Override
        public boolean visit(AstExprFunction node) {
            Function f = self.functions.get(node);
            assert f != null;

            for (AstLocal uv : f.upvals) {
                assert uv.functionDepth < node.functionDepth;

                if (uv.functionDepth == node.functionDepth - 1)
                    check(uv);
            }

            return false;
        }

        Compiler self;
        AstLocal undef;
        java.util.Set<AstLocal> locals = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    }

    static final class ConstUpvalueVisitor extends AstVisitor {
        ConstUpvalueVisitor(Compiler self) {
            this.self = self;
        }

        @Override
        public boolean visit(AstExprLocal node) {
            if (node.upvalue && self.isConstant(node)) {
                upvals.add(node.local);
            }

            return false;
        }

        @Override
        public boolean visit(AstExprFunction node) {
            return false;
        }

        Compiler self;
        ArrayList<AstLocal> upvals = new ArrayList<>();
    }

    enum ReturnKind {
        None,
        Expression,
        Parameter,
        Local,

        Unknown
    }

    static final class ReturnVisitor extends AstVisitor {
        Compiler self = null;
        AstExprFunction func = null;

        boolean returnsOne = true;
        ReturnKind returnKind = ReturnKind.None;
        AstLocal returnLocal = null;

        ReturnVisitor(Compiler self, AstExprFunction func) {
            this.self = self;
            this.func = func;
        }

        @Override
        public boolean visit(AstExpr expr) {
            return false;
        }

        @Override
        public boolean visit(AstStatReturn stat) {
            if (stat.list.size() == 1 && !self.isExprMultRet(stat.list.get(0))) {
                AstExprLocal exprLocal = ConstantFolding.unwrapExprOfType(stat.list.get(0), AstExprLocal.class);
                if (exprLocal != null) {
                    ReturnKind kind = ReturnKind.Local;
                    AstLocal local = exprLocal.local;

                    for (AstLocal el : func.args) {
                        if (el == local) {
                            kind = ReturnKind.Parameter;
                            break;
                        }
                    }

                    if (exprLocal.upvalue) {
                        kind = ReturnKind.Expression;
                        local = null;
                    }

                    if (returnKind == ReturnKind.None) {
                        returnKind = kind;
                        returnLocal = local;
                    } else if (returnKind != kind || returnLocal != local) {
                        returnKind = ReturnKind.Unknown;
                        returnLocal = null;
                    }
                } else {
                    if (returnKind == ReturnKind.None) {
                        returnKind = ReturnKind.Expression;
                    } else if (returnKind != ReturnKind.Expression) {
                        returnKind = ReturnKind.Unknown;
                        returnLocal = null;
                    }
                }
            } else {
                returnsOne = false;
                returnKind = ReturnKind.Unknown;
                returnLocal = null;
            }

            return false;
        }
    }

    static final class RegScope implements AutoCloseable {
        RegScope(Compiler self) {
            this.self = self;
            this.oldTop = self.regTop;
        }

        RegScope(Compiler self, int top) {
            this.self = self;
            this.oldTop = self.regTop;

            assert top <= self.regTop;
            self.regTop = top;
        }

        @Override
        public void close() {
            self.regTop = oldTop;
        }

        Compiler self;
        int oldTop;
    }

    static final class Function {
        int id;
        List<AstLocal> upvals = new ArrayList<>();

        long costModel = 0;
        int stackSize = 0;
        boolean canInline = false;
        boolean returnsOne = false;

        ReturnKind returnKind = ReturnKind.None;
        AstLocal returnLocal = null;
        boolean returnLocalCaptured = false;
    }

    static final class LoopJump {
        enum Type {
            Break,
            Continue
        }

        Type type;
        int label;

        LoopJump(Type type, int label) {
            this.type = type;
            this.label = label;
        }
    }

    static final class Loop {
        int localOffset;
        int localOffsetContinue;

        AstStatContinue continueUsed;

        Loop(int localOffset, int localOffsetContinue, AstStatContinue continueUsed) {
            this.localOffset = localOffset;
            this.localOffsetContinue = localOffsetContinue;
            this.continueUsed = continueUsed;
        }
    }

    static final class InlineArg {
        AstLocal local;

        int reg;
        Constant value;
        int allocpc;

        AstExpr init;

        InlineArg(AstLocal local, int reg, Constant value, int allocpc, AstExpr init) {
            this.local = local;
            this.reg = reg;
            this.value = value;
            this.allocpc = allocpc;
            this.init = init;
        }
    }

    static final class InlineFrame {
        AstExprFunction func;

        int localOffset;

        int target;
        int targetCount;

        AstLocal resultLocal = null;

        ArrayList<Integer> returnJumps = new ArrayList<>();

        InlineFrame(AstExprFunction func, int localOffset, int target, int targetCount, AstLocal resultLocal) {
            this.func = func;
            this.localOffset = localOffset;
            this.target = target;
            this.targetCount = targetCount;
            this.resultLocal = resultLocal;
        }
    }

    static final class Capture {
        int type;
        int data;

        Capture(int type, int data) {
            this.type = type;
            this.data = data;
        }
    }

    static final class FreeLocal {
        int reg = 0;

        Local local;
        AstLocal astLocal = null;
        boolean isArgument = false;
    }

    final BytecodeBuilder bytecode;

    CompileOptions options;

    final IdentityHashMap<AstExprFunction, Function> functions = new IdentityHashMap<>();
    final IdentityHashMap<AstLocal, Local> locals = new IdentityHashMap<>();
    final HashMap<String, Global> globals = new HashMap<>();
    final IdentityHashMap<AstLocal, Variable> variables = new IdentityHashMap<>();
    final IdentityHashMap<AstExpr, Constant> constants = new IdentityHashMap<>();
    final IdentityHashMap<AstLocal, Constant> locstants = new IdentityHashMap<>();
    final IdentityHashMap<AstLocal, TableConstantKind> tableConstants = new IdentityHashMap<>();
    final IdentityHashMap<AstExprTable, TableShape> tableShapes = new IdentityHashMap<>();
    final IdentityHashMap<AstExprCall, Integer> builtins = new IdentityHashMap<>();
    final HashMap<String, Integer> userdataTypes = new HashMap<>();
    final IdentityHashMap<AstExprFunction, String> functionTypes = new IdentityHashMap<>();
    final IdentityHashMap<AstLocal, Integer> localTypes = new IdentityHashMap<>();
    final IdentityHashMap<AstExpr, Integer> exprTypes = new IdentityHashMap<>();

    final IdentityHashMap<AstExprCall, Integer> inlineBuiltins = new IdentityHashMap<>();
    final IdentityHashMap<AstExprCall, Integer> inlineBuiltinsBackup = new IdentityHashMap<>();

    final ArrayList<ExprConstantChange> exprChanges = new ArrayList<>();
    final ArrayList<LocalConstantChange> localChanges = new ArrayList<>();

    final Types.BuiltinAstTypes builtinTypes;
    final AstNameTable names;

    IdentityHashMap<AstExprCall, Integer> builtinsFold = null;
    boolean builtinsFoldLibraryK = false;

    int regTop = 0;
    int stackSize = 0;
    int argCount = 0;
    boolean hasLoops = false;
    boolean hasMultiRet = false;
    AstExprFunction currentFunction = null;

    boolean getfenvUsed = false;
    boolean setfenvUsed = false;

    final ArrayList<AstLocal> localStack = new ArrayList<>(16);
    final boolean[] regCaptured = new boolean[kMaxRegisterCount];
    final ArrayList<AstLocal> upvals = new ArrayList<>(16);
    final ArrayList<LoopJump> loopJumps = new ArrayList<>();
    final ArrayList<Loop> loops = new ArrayList<>();
    final ArrayList<InlineFrame> inlineFrames = new ArrayList<>();
    final ArrayList<Capture> captures = new ArrayList<>();

    final int[] localUses = new int[kMaxRegisterCount];
    final ArrayList<FreeLocal> freeLocalRegs = new ArrayList<>();

    boolean hasTypeExports = false;

    static Constant newConstant(Constant.Type type) {
        Constant c = new Constant();
        c.type = type;
        return c;
    }

    static Constant copyConstant(Constant c) {
        return c.copy();
    }

    private static void setCompileOptionsForNativeCompilation(CompileOptions options) {
        options.optimizationLevel = 2;
        options.typeInfoLevel = 1;
    }

    private static int atoi(String s) {
        int i = 0;
        int n = s.length();

        while (i < n && (s.charAt(i) == ' ' || (s.charAt(i) >= '\t' && s.charAt(i) <= '\r')))
            i++;

        boolean negative = false;
        if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            negative = s.charAt(i) == '-';
            i++;
        }

        long value = 0;
        while (i < n && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            value = value * 10 + (s.charAt(i) - '0');
            if (value > Integer.MAX_VALUE + 1L)
                value = Integer.MAX_VALUE + 1L;
            i++;
        }

        if (negative)
            value = -value;

        if (value > Integer.MAX_VALUE)
            return Integer.MAX_VALUE;
        if (value < Integer.MIN_VALUE)
            return Integer.MIN_VALUE;
        return (int) value;
    }

    public static void compileOrThrow(BytecodeBuilder bytecode, ParseResult parseResult, AstNameTable names, CompileOptions inputOptions) {
        assert parseResult.root != null;
        assert parseResult.errors.isEmpty();

        CompileOptions options = copyOptions(inputOptions);
        int[] mainFlags = {0};

        for (HotComment hc : parseResult.hotcomments) {
            if (hc.header && hc.content.startsWith("optimize "))
                options.optimizationLevel = Math.max(0, Math.min(2, atoi(hc.content.substring(9))));

            if (hc.header && hc.content.equals("native")) {
                mainFlags[0] |= LPF_NATIVE_MODULE;
                setCompileOptionsForNativeCompilation(options);
            }
        }

        AstStatBlock root = parseResult.root;

        ArrayList<AstExprFunction> functions = new ArrayList<>(16);
        FunctionVisitor functionVisitor = new FunctionVisitor(functions);
        root.visit(functionVisitor);

        if (functionVisitor.hasNativeFunction)
            setCompileOptionsForNativeCompilation(options);

        Compiler compiler = new Compiler(bytecode, options, names);

        ValueTracking.assignMutable(compiler.globals, names, options.mutableGlobals);

        ValueTracking.trackValues(compiler.globals, compiler.variables, new HashMap<String, AstLocal>(), null, null, root);

        if (options.optimizationLevel >= 1 && (names.get("getfenv") != null || names.get("setfenv") != null)) {
            FenvVisitor fenvVisitor = new FenvVisitor(compiler);
            root.visit(fenvVisitor);
        }

        if (options.optimizationLevel >= 2 && (!compiler.getfenvUsed && !compiler.setfenvUsed)) {
            compiler.builtinsFold = compiler.builtins;

            String math = names.get("math");
            if (math != null && ValueTracking.getGlobalState(compiler.globals, math) == Global.Default) {
                compiler.builtinsFoldLibraryK = true;
            } else if (options.librariesWithKnownMembers != null) {
                for (String libName : options.librariesWithKnownMembers) {
                    String name = names.get(libName);
                    if (name != null && ValueTracking.getGlobalState(compiler.globals, name) == Global.Default) {
                        compiler.builtinsFoldLibraryK = true;
                        break;
                    }
                }
            }
        }

        if (options.optimizationLevel >= 1) {
            Builtins.analyzeBuiltins(compiler.builtins, compiler.globals, compiler.variables, options, root, names);

            ConstantFolding.buildTableConstantMap(compiler.tableConstants, compiler.variables, root);

            ConstantFolding.foldConstants(
                compiler.constants,
                compiler.variables,
                compiler.locstants,
                compiler.builtinsFold,
                compiler.builtinsFoldLibraryK,
                options.vectorPrecision == 1,
                options.libraryMemberConstantCb,
                root,
                names,
                compiler.tableConstants
            );

            TableShape.predictTableShapes(compiler.tableShapes, root);
        }

        if (options.userdataTypes != null) {
            int userdataCount = 0;

            for (String userdataType : options.userdataTypes) {
                if (userdataType == null)
                    break;

                String name = names.get(userdataType);
                if (name != null)
                    compiler.userdataTypes.put(name, bytecode.addUserdataType(name));

                userdataCount++;
            }

            if (userdataCount > (LBC_TYPE_TAGGED_USERDATA_END - LBC_TYPE_TAGGED_USERDATA_BASE))
                CompileError.raise(root.location, "Exceeded userdata type limit in the compilation options");
        }

        if (options.typeInfoLevel >= 1 || options.optimizationLevel >= 2)
            Types.buildTypeMap(
                compiler.functionTypes,
                compiler.localTypes,
                compiler.exprTypes,
                root,
                options.vectorType,
                compiler.userdataTypes,
                compiler.builtinTypes,
                compiler.builtins,
                compiler.globals,
                options.libraryMemberTypeCb,
                bytecode
            );

        for (AstExprFunction expr : functions) {
            int[] protoflags = {0};
            compiler.compileFunction(expr, protoflags);

            if ((protoflags[0] & LPF_NATIVE_FUNCTION) != 0 && (mainFlags[0] & LPF_NATIVE_MODULE) == 0)
                mainFlags[0] |= LPF_NATIVE_FUNCTION;
        }

        AstExprFunction main = new AstExprFunction(
            root.location,
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            null,
            new ArrayList<>(),
            true,
            new Location(),
            root,
            0,
            null,
            null,
            null,
            null
        );
        int mainid = compiler.compileFunction(main, mainFlags);

        Function mainf = compiler.functions.get(main);
        assert mainf != null && mainf.upvals.isEmpty();

        bytecode.setMainFunction(mainid);
        bytecode.finalize();
    }

    public static void compileOrThrow(BytecodeBuilder bytecode, String source, CompileOptions options, ParseOptions parseOptions) {
        AstNameTable names = new AstNameTable();
        ParseResult result = Parser.parse(source, names, parseOptions);

        if (!result.errors.isEmpty())
            throw new ParseErrors(result.errors);

        compileOrThrow(bytecode, result, names, options);
    }

    public static byte[] compile(String source, CompileOptions options) {
        return compile(source, options, new ParseOptions());
    }

    public static byte[] compile(String source, CompileOptions options, ParseOptions parseOptions) {
        AstNameTable names = new AstNameTable();
        ParseResult result = Parser.parse(source, names, parseOptions);

        if (!result.errors.isEmpty()) {
            ParseError parseError = result.errors.get(0);
            String error = ":" + (parseError.getLocation().begin.line + 1) + ": " + parseError.what();

            return BytecodeBuilder.getError(error);
        }

        try {
            BytecodeBuilder bcb = new BytecodeBuilder();
            compileOrThrow(bcb, result, names, options);

            return bcb.getBytecode();
        } catch (CompileError e) {
            String error = ":" + (e.getLocation().begin.line + 1) + ": " + e.what();
            return BytecodeBuilder.getError(error);
        }
    }

    public static void setCompileConstantNil(CompileConstant constant) {
        CompileConstant.setCompileConstantNil(constant);
    }

    public static void setCompileConstantBoolean(CompileConstant constant, boolean b) {
        CompileConstant.setCompileConstantBoolean(constant, b);
    }

    public static void setCompileConstantNumber(CompileConstant constant, double n) {
        CompileConstant.setCompileConstantNumber(constant, n);
    }

    public static void setCompileConstantVector(CompileConstant constant, float x, float y, float z, float w) {
        CompileConstant.setCompileConstantVector(constant, x, y, z, w);
    }

    public static void setCompileConstantVectord(CompileConstant constant, double x, double y, double z, double w) {
        CompileConstant.setCompileConstantVectord(constant, x, y, z, w);
    }

    public static void setCompileConstantString(CompileConstant constant, String s, long l) {
        CompileConstant.setCompileConstantString(constant, s, l);
    }

    public static void setCompileConstantString(CompileConstant constant, String s) {
        CompileConstant.setCompileConstantString(constant, s, s.length());
    }

    private static CompileOptions copyOptions(CompileOptions src) {
        CompileOptions c = new CompileOptions();
        c.optimizationLevel = src.optimizationLevel;
        c.debugLevel = src.debugLevel;
        c.typeInfoLevel = src.typeInfoLevel;
        c.coverageLevel = src.coverageLevel;
        c.vectorLib = src.vectorLib;
        c.vectorCtor = src.vectorCtor;
        c.vectorType = src.vectorType;
        c.vectorPrecision = src.vectorPrecision;
        c.mutableGlobals = src.mutableGlobals;
        c.userdataTypes = src.userdataTypes;
        c.librariesWithKnownMembers = src.librariesWithKnownMembers;
        c.libraryMemberTypeCb = src.libraryMemberTypeCb;
        c.libraryMemberConstantCb = src.libraryMemberConstantCb;
        c.disabledBuiltins = src.disabledBuiltins;
        return c;
    }
}
