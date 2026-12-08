package com.roblocraft.luau.compiler;

import com.roblocraft.luau.ast.Ast;
import com.roblocraft.luau.ast.AstNameTable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ValueTracking {
    public enum Global {
        Default,
        Mutable,
        Written
    }

    public static class Variable {
        public Ast.AstExpr init = null;
        public Ast.AstStatBlock owner = null;
        public Ast.AstExprLocal lastUsed = null;
        public boolean written = false;
        public boolean constant = false;
        public boolean nonLexicalUse = false;
    }

    public static void assignMutable(Map<String, Global> globals, AstNameTable names, String[] mutableGlobals) {
        String global = names.get("_G");
        if (global != null) {
            globals.put(global, Global.Mutable);
        }
        if (mutableGlobals != null) {
            for (String entry : mutableGlobals) {
                if (entry == null) {
                    break;
                }
                String name = names.get(entry);
                if (name != null) {
                    globals.put(name, Global.Mutable);
                }
            }
        }
    }

    public static void trackValues(
        Map<String, Global> globals,
        IdentityHashMap<Ast.AstLocal, Variable> variables,
        Map<String, Ast.AstLocal> classLocals,
        Set<Ast.AstLocal> exportedFunctions,
        List<Ast.AstLocal> exportedVariables,
        Ast.AstNode root
    ) {
        ValueVisitor visitor = new ValueVisitor(globals, variables, classLocals, exportedFunctions, exportedVariables);
        root.visit(visitor);
    }

    public static void trackValues_DEPRECATED(
        Map<String, Global> globals,
        IdentityHashMap<Ast.AstLocal, Variable> variables,
        Map<String, Ast.AstLocal> classLocals,
        Ast.AstNode root
    ) {
        ValueVisitor visitor = new ValueVisitor(globals, variables, classLocals, null, null);
        root.visit(visitor);
    }

    public static Global getGlobalState(Map<String, Global> globals, String name) {
        Global it = globals.get(name);
        return it != null ? it : Global.Default;
    }

    static Variable ensure(IdentityHashMap<Ast.AstLocal, Variable> variables, Ast.AstLocal local) {
        Variable variable = variables.get(local);
        if (variable == null) {
            variable = new Variable();
            variables.put(local, variable);
        }
        return variable;
    }

    private static final class ValueVisitor extends Ast.AstVisitor {
        final Map<String, Global> globals;
        final IdentityHashMap<Ast.AstLocal, Variable> variables;
        final Map<String, Ast.AstLocal> classLocals;
        final Set<Ast.AstLocal> exportedFunctions;
        final List<Ast.AstLocal> exportedVariables;
        final ArrayList<Ast.AstStatBlock> blockOwnerStack = new ArrayList<>();

        ValueVisitor(
            Map<String, Global> globals,
            IdentityHashMap<Ast.AstLocal, Variable> variables,
            Map<String, Ast.AstLocal> classLocals,
            Set<Ast.AstLocal> exportedFunctions,
            List<Ast.AstLocal> exportedVariables
        ) {
            this.globals = globals;
            this.variables = variables;
            this.classLocals = classLocals;
            this.exportedFunctions = exportedFunctions;
            this.exportedVariables = exportedVariables;
        }

        void assign(Ast.AstExpr var) {
            Ast.AstExprLocal lv = var.as(Ast.AstExprLocal.class);
            if (lv != null) {
                Variable variable = ensure(variables, lv.local);
                variable.written = true;
                variable.lastUsed = lv;
                if (lv.upvalue || lv.local.isExported) {
                    variable.nonLexicalUse = true;
                }
            } else {
                Ast.AstExprGlobal gv = var.as(Ast.AstExprGlobal.class);
                if (gv != null) {
                    globals.put(gv.name, Global.Written);
                } else {
                    var.visit(this);
                }
            }
        }

        @Override
        public boolean visit(Ast.AstExprLocal node) {
            Variable variable = ensure(variables, node.local);
            variable.lastUsed = node;
            if (node.upvalue || node.local.isExported) {
                variable.nonLexicalUse = true;
            }
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatLocal node) {
            int n = Math.min(node.vars.size(), node.values.size());
            for (int i = 0; i < n; i++) {
                ensure(variables, node.vars.get(i)).init = node.values.get(i);
            }
            for (int i = node.values.size(); i < node.vars.size(); i++) {
                ensure(variables, node.vars.get(i)).init = null;
            }
            if (exportedVariables != null) {
                for (int i = 0; i < node.vars.size(); i++) {
                    Ast.AstLocal local = node.vars.get(i);
                    if (local.isExported) {
                        exportedVariables.add(local);
                    }
                }
            }
            if (blockOwnerStack.isEmpty()) {
                throw new IllegalStateException();
            }
            Ast.AstStatBlock owner = blockOwnerStack.get(blockOwnerStack.size() - 1);
            for (int i = 0; i < node.vars.size(); i++) {
                ensure(variables, node.vars.get(i)).owner = owner;
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatIf node) {
            if (node.conditionLocal != null) {
                ensure(variables, node.conditionLocal).init = node.condition;
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstExprIfElse node) {
            if (node.conditionLocal != null) {
                ensure(variables, node.conditionLocal).init = node.condition;
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatAssign node) {
            for (int i = 0; i < node.vars.size(); i++) {
                assign(node.vars.get(i));
            }
            for (int i = 0; i < node.values.size(); i++) {
                node.values.get(i).visit(this);
            }
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatCompoundAssign node) {
            assign(node.var);
            node.value.visit(this);
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatLocalFunction node) {
            Variable variable = ensure(variables, node.name);
            variable.init = node.func;
            if (blockOwnerStack.isEmpty()) {
                throw new IllegalStateException();
            }
            variable.owner = blockOwnerStack.get(blockOwnerStack.size() - 1);
            if (node.name.isExported) {
                variable.nonLexicalUse = true;
            }
            if (exportedFunctions != null && node.name.isExported) {
                exportedFunctions.add(node.name);
                exportedVariables.add(node.name);
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatFunction node) {
            assign(node.name);
            node.func.visit(this);
            return false;
        }

        @Override
        public boolean visit(Ast.AstExprFunction node) {
            for (Ast.AstLocal arg : node.args) {
                ensure(variables, arg).init = null;
            }
            return true;
        }

        @Override
        public boolean visit(Ast.AstStatClass node) {
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatBlock block) {
            blockOwnerStack.add(block);
            for (Ast.AstStat stat : block.body) {
                stat.visit(this);
            }
            blockOwnerStack.remove(blockOwnerStack.size() - 1);
            return false;
        }
    }
}
