package com.roblocraft.luau.compiler;

import com.roblocraft.luau.ast.Ast;
import com.roblocraft.luau.bytecode.Bytecode;

import java.util.IdentityHashMap;

public class CostModel {
    private CostModel() {
    }

    public static long modelCost(
        Ast.AstNode root,
        Ast.AstLocal[] vars,
        int varCount,
        IdentityHashMap<Ast.AstExprCall, Integer> builtins,
        IdentityHashMap<Ast.AstExpr, ConstantFolding.Constant> constants
    ) {
        CostVisitor visitor = new CostVisitor(builtins, constants);
        for (int i = 0; i < varCount && i < 7; i++) {
            visitor.vars.put(vars[i], 0xffL << (i * 8 + 8));
        }
        root.visit(visitor);
        return visitor.result.model;
    }

    public static long modelCost(Ast.AstNode root, Ast.AstLocal[] vars, int varCount) {
        return modelCost(root, vars, varCount, new IdentityHashMap<>(), new IdentityHashMap<>());
    }

    public static int computeCost(long model, boolean[] varsConst, int varCount) {
        int cost = (int) (model & 0x7f);
        if (cost == 0x7f) {
            return cost;
        }
        for (int i = 0; i < varCount && i < 7; i++) {
            cost -= (int) ((model >>> (i * 8 + 8)) & 0x7f) * (varsConst[i] ? 1 : 0);
        }
        return cost;
    }

    public static int getTripCount(double from, double to, double step) {
        int fromi = (from >= -32767 && from <= 32767 && (double) (int) from == from) ? (int) from : Integer.MIN_VALUE;
        int toi = (to >= -32767 && to <= 32767 && (double) (int) to == to) ? (int) to : Integer.MIN_VALUE;
        int stepi = (step >= -32767 && step <= 32767 && (double) (int) step == step) ? (int) step : Integer.MIN_VALUE;
        if (fromi == Integer.MIN_VALUE || toi == Integer.MIN_VALUE || stepi == Integer.MIN_VALUE || stepi == 0) {
            return -1;
        }
        if ((stepi < 0 && toi > fromi) || (stepi > 0 && toi < fromi)) {
            return 0;
        }
        return (toi - fromi) / stepi + 1;
    }

    private static long parallelAddSat(long x, long y) {
        long r = x + y;
        long s = r & 0x8080808080808080L;
        return (r ^ s) | (s - (s >>> 7));
    }

    private static long parallelMulSat(long a, int b) {
        int bs = (b < 127) ? b : 127;
        long l = (long) bs * ((a >>> 0) & 0x007f007f007f007fL);
        long h = (long) bs * ((a >>> 8) & 0x007f007f007f007fL);
        long ls = l + 0x7f807f807f807f80L;
        long hs = h + 0x7f807f807f807f80L;
        long s = (hs & 0x8000800080008000L) | ((ls & 0x8000800080008000L) >>> 8);
        long r = ((h & 0x007f007f007f007fL) << 8) | (l & 0x007f007f007f007fL);
        return r | (s - (s >>> 7));
    }

    private static final class Cost {
        static final long kLiteral = ~0L;
        long model;
        long constant;

        Cost() {
        }

        Cost(int cost, long constant) {
            this.model = cost < 0x7f ? cost : 0x7f;
            this.constant = constant;
        }

        Cost(int cost) {
            this(cost, 0);
        }

        static Cost plus(Cost x, Cost y) {
            Cost result = new Cost();
            result.model = parallelAddSat(x.model, y.model);
            return result;
        }

        void add(Cost other) {
            model = parallelAddSat(model, other.model);
            constant = 0;
        }

        static Cost times(Cost x, int other) {
            Cost result = new Cost();
            result.model = parallelMulSat(x.model, other);
            return result;
        }

        static Cost fold(Cost x, Cost y) {
            long newmodel = parallelAddSat(x.model, y.model);
            long newconstant = x.constant & y.constant;
            long extra = (newconstant == kLiteral) ? 0 : (1L | (0x0101010101010101L & newconstant));
            Cost result = new Cost();
            result.model = parallelAddSat(newmodel, extra);
            result.constant = newconstant;
            return result;
        }
    }

    private static final class CostVisitor extends Ast.AstVisitor {
        final IdentityHashMap<Ast.AstExprCall, Integer> builtins;
        final IdentityHashMap<Ast.AstExpr, ConstantFolding.Constant> constants;
        final IdentityHashMap<Ast.AstLocal, Long> vars = new IdentityHashMap<>();
        Cost result = new Cost();

        CostVisitor(IdentityHashMap<Ast.AstExprCall, Integer> builtins, IdentityHashMap<Ast.AstExpr, ConstantFolding.Constant> constants) {
            this.builtins = builtins;
            this.constants = constants;
        }

        Cost model(Ast.AstExpr node) {
            if (constants.get(node) != null) {
                return new Cost(0, Cost.kLiteral);
            }
            Ast.AstExprGroup group = node.as(Ast.AstExprGroup.class);
            if (group != null) {
                return model(group.expr);
            }
            if (node.is(Ast.AstExprConstantNil.class) || node.is(Ast.AstExprConstantBool.class) || node.is(Ast.AstExprConstantNumber.class) || node.is(Ast.AstExprConstantString.class) || node.is(Ast.AstExprConstantInteger.class)) {
                return new Cost(0, Cost.kLiteral);
            }
            Ast.AstExprLocal local = node.as(Ast.AstExprLocal.class);
            if (local != null) {
                Long i = vars.get(local.local);
                return new Cost(0, i != null ? i : 0L);
            }
            if (node.is(Ast.AstExprGlobal.class)) {
                return new Cost(1);
            }
            if (node.is(Ast.AstExprVarargs.class)) {
                return new Cost(3);
            }
            Ast.AstExprCall call = node.as(Ast.AstExprCall.class);
            if (call != null) {
                Integer bfid = builtins.get(call);
                boolean builtin = bfid != null && bfid != Bytecode.LBF_NONE;
                boolean builtinShort = builtin && call.args.size() <= 3;
                Cost cost = new Cost(builtin ? 2 : 3);
                if (!builtin) {
                    cost.add(model(call.func));
                }
                for (int i = 0; i < call.args.size(); i++) {
                    Cost ac = model(call.args.get(i));
                    cost.add(ac.model == 0 && !builtinShort ? new Cost(1) : ac);
                }
                return cost;
            }
            Ast.AstExprIndexName indexName = node.as(Ast.AstExprIndexName.class);
            if (indexName != null) {
                return Cost.plus(model(indexName.expr), new Cost(1));
            }
            Ast.AstExprIndexExpr indexExpr = node.as(Ast.AstExprIndexExpr.class);
            if (indexExpr != null) {
                return Cost.plus(Cost.plus(model(indexExpr.expr), model(indexExpr.index)), new Cost(1));
            }
            if (node.is(Ast.AstExprFunction.class)) {
                return new Cost(10);
            }
            Ast.AstExprTable table = node.as(Ast.AstExprTable.class);
            if (table != null) {
                Cost cost = new Cost(10);
                for (int i = 0; i < table.items.size(); i++) {
                    Ast.AstExprTable.Item item = table.items.get(i);
                    if (item.key != null) {
                        cost.add(model(item.key));
                    }
                    cost.add(model(item.value));
                    cost.add(new Cost(1));
                }
                return cost;
            }
            Ast.AstExprUnary unary = node.as(Ast.AstExprUnary.class);
            if (unary != null) {
                return Cost.fold(model(unary.expr), new Cost(0, Cost.kLiteral));
            }
            Ast.AstExprBinary binary = node.as(Ast.AstExprBinary.class);
            if (binary != null) {
                return Cost.fold(model(binary.left), model(binary.right));
            }
            Ast.AstExprTypeAssertion assertion = node.as(Ast.AstExprTypeAssertion.class);
            if (assertion != null) {
                return model(assertion.expr);
            }
            Ast.AstExprIfElse ifElse = node.as(Ast.AstExprIfElse.class);
            if (ifElse != null) {
                Cost cond = model(ifElse.condition);
                if (ifElse.conditionLocal != null && cond.constant != 0) {
                    vars.put(ifElse.conditionLocal, cond.constant);
                }
                return Cost.plus(Cost.plus(Cost.plus(cond, model(ifElse.trueExpr)), model(ifElse.falseExpr)), new Cost(2));
            }
            Ast.AstExprInterpString interp = node.as(Ast.AstExprInterpString.class);
            if (interp != null) {
                Cost cost = new Cost(3);
                for (Ast.AstExpr inner : interp.expressions) {
                    cost.add(model(inner));
                }
                return cost;
            }
            Ast.AstExprInstantiate instantiate = node.as(Ast.AstExprInstantiate.class);
            if (instantiate != null) {
                return model(instantiate.expr);
            }
            return new Cost();
        }

        void assign(Ast.AstExpr expr) {
            Ast.AstExprLocal lv = expr.as(Ast.AstExprLocal.class);
            if (lv != null && vars.containsKey(lv.local)) {
                vars.put(lv.local, 0L);
            }
        }

        void loop(Ast.AstStatBlock body, Cost iterCost, int factor) {
            Cost before = result;
            result = new Cost();
            body.visit(this);
            Cost bodyCost = result;
            result = Cost.plus(before, Cost.times(Cost.plus(bodyCost, iterCost), factor));
        }

        @Override
        public boolean visit(Ast.AstExpr node) {
            result.add(model(node));
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatFor node) {
            result.add(model(node.from));
            result.add(model(node.to));
            if (node.step != null) {
                result.add(model(node.step));
            }
            int tripCount = -1;
            double[] from = new double[1];
            double[] to = new double[1];
            double[] step = new double[] {1};
            if (getNumber(node.from, from) && getNumber(node.to, to) && (node.step == null || getNumber(node.step, step))) {
                tripCount = getTripCount(from[0], to[0], step[0]);
            }
            loop(node.body, new Cost(1), tripCount < 0 ? 3 : tripCount);
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatForIn node) {
            for (int i = 0; i < node.values.size(); i++) {
                result.add(model(node.values.get(i)));
            }
            loop(node.body, new Cost(1), 3);
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatWhile node) {
            Cost condition = model(node.condition);
            loop(node.body, condition, 3);
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatRepeat node) {
            Cost condition = model(node.condition);
            loop(node.body, condition, 3);
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatIf node) {
            if (node.conditionLocal != null) {
                Cost arg = model(node.condition);
                if (arg.constant != 0) {
                    vars.put(node.conditionLocal, arg.constant);
                }
            }
            if (ConstantFolding.isConstantFalse(constants, node.condition)) {
                if (node.elsebody != null) {
                    node.elsebody.visit(this);
                }
                return false;
            }
            if (ConstantFolding.isConstantTrue(constants, node.condition)) {
                node.thenbody.visit(this);
                return false;
            }
            int extra = 1;
            if (node.elsebody != null && !(node.elsebody instanceof Ast.AstStatIf)) {
                extra += 1;
            }
            result.add(new Cost(extra));
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatLocal node) {
            for (int i = 0; i < node.values.size(); i++) {
                Cost arg = model(node.values.get(i));
                if (arg.constant != 0 && i < node.vars.size()) {
                    vars.put(node.vars.get(i), arg.constant);
                }
                result.add(arg);
            }
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatAssign node) {
            for (int i = 0; i < node.vars.size(); i++) {
                assign(node.vars.get(i));
            }
            int n = Math.max(node.vars.size(), node.values.size());
            for (int i = 0; i < n; i++) {
                Cost ac = new Cost();
                if (i < node.vars.size()) {
                    ac.add(model(node.vars.get(i)));
                }
                if (i < node.values.size()) {
                    ac.add(model(node.values.get(i)));
                }
                result.add(ac.model == 0 ? new Cost(1) : ac);
            }
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatCompoundAssign node) {
            assign(node.var);
            result.add(node.var.is(Ast.AstExprLocal.class) ? new Cost(1) : new Cost(2));
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatBreak node) {
            result.add(new Cost(1));
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatContinue node) {
            result.add(new Cost(1));
            return false;
        }

        boolean getNumber(Ast.AstExpr node, double[] out) {
            ConstantFolding.Constant constant = constants.get(node);
            if (constant != null && constant.type == ConstantFolding.Constant.Type.Type_Number) {
                out[0] = constant.valueNumber;
                return true;
            }
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatBlock node) {
            for (int i = 0; i < node.body.size(); i++) {
                Ast.AstStat stat = node.body.get(i);
                stat.visit(this);
                if (ConstantFolding.alwaysTerminates(constants, stat)) {
                    break;
                }
            }
            return false;
        }
    }
}
