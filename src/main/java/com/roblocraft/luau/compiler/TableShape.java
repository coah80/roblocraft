package com.roblocraft.luau.compiler;

import com.roblocraft.luau.ast.Ast;

import java.util.HashSet;
import java.util.IdentityHashMap;

public class TableShape {
    public int arraySize = 0;
    public int hashSize = 0;

    public static void predictTableShapes(IdentityHashMap<Ast.AstExprTable, TableShape> shapes, Ast.AstNode root) {
        ShapeVisitor visitor = new ShapeVisitor(shapes);
        root.visit(visitor);
    }

    static TableShape ensure(IdentityHashMap<Ast.AstExprTable, TableShape> shapes, Ast.AstExprTable table) {
        TableShape shape = shapes.get(table);
        if (shape == null) {
            shape = new TableShape();
            shapes.put(table, shape);
        }
        return shape;
    }

    private static final int kMaxLoopBound = 16;

    private static Ast.AstExprTable getTableHint(Ast.AstExpr expr) {
        Ast.AstExprTable table = expr.as(Ast.AstExprTable.class);
        if (table != null) {
            return table;
        }
        Ast.AstExprCall call = expr.as(Ast.AstExprCall.class);
        if (call != null && !call.self && call.args.size() == 2) {
            Ast.AstExprGlobal func = call.func.as(Ast.AstExprGlobal.class);
            if (func != null && func.name != null && func.name.equals("setmetatable")) {
                return call.args.get(0).as(Ast.AstExprTable.class);
            }
        }
        return null;
    }

    private static final class ShapeVisitor extends Ast.AstVisitor {
        final IdentityHashMap<Ast.AstExprTable, TableShape> shapes;
        final IdentityHashMap<Ast.AstLocal, Ast.AstExprTable> tables = new IdentityHashMap<>();
        final IdentityHashMap<Ast.AstExprTable, HashSet<String>> fields = new IdentityHashMap<>();
        final IdentityHashMap<Ast.AstLocal, Integer> loops = new IdentityHashMap<>();

        ShapeVisitor(IdentityHashMap<Ast.AstExprTable, TableShape> shapes) {
            this.shapes = shapes;
        }

        void assignField(Ast.AstExpr expr, String index) {
            Ast.AstExprLocal lv = expr.as(Ast.AstExprLocal.class);
            if (lv == null) {
                return;
            }
            Ast.AstExprTable table = tables.get(lv.local);
            if (table == null) {
                return;
            }
            HashSet<String> seen = fields.get(table);
            if (seen == null) {
                seen = new HashSet<>();
                fields.put(table, seen);
            }
            if (seen.add(index)) {
                ensure(shapes, table).hashSize += 1;
            }
        }

        void assignField(Ast.AstExpr expr, Ast.AstExpr index) {
            Ast.AstExprLocal lv = expr.as(Ast.AstExprLocal.class);
            if (lv == null) {
                return;
            }
            Ast.AstExprTable table = tables.get(lv.local);
            if (table == null) {
                return;
            }
            Ast.AstExprConstantNumber number = index.as(Ast.AstExprConstantNumber.class);
            if (number != null) {
                TableShape shape = ensure(shapes, table);
                if (number.value == (double) (shape.arraySize + 1)) {
                    shape.arraySize += 1;
                }
            } else {
                Ast.AstExprLocal iter = index.as(Ast.AstExprLocal.class);
                if (iter != null) {
                    Integer bound = loops.get(iter.local);
                    if (bound != null) {
                        TableShape shape = ensure(shapes, table);
                        if (shape.arraySize == 0) {
                            shape.arraySize = bound;
                        }
                    }
                }
            }
        }

        void assign(Ast.AstExpr var) {
            Ast.AstExprIndexName indexName = var.as(Ast.AstExprIndexName.class);
            if (indexName != null) {
                assignField(indexName.expr, indexName.index);
            } else {
                Ast.AstExprIndexExpr indexExpr = var.as(Ast.AstExprIndexExpr.class);
                if (indexExpr != null) {
                    assignField(indexExpr.expr, indexExpr.index);
                }
            }
        }

        @Override
        public boolean visit(Ast.AstStatLocal node) {
            if (node.vars.size() == 1 && node.values.size() == 1) {
                Ast.AstExprTable table = getTableHint(node.values.get(0));
                if (table != null && table.items.isEmpty()) {
                    tables.put(node.vars.get(0), table);
                }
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
        public boolean visit(Ast.AstStatFunction node) {
            assign(node.name);
            node.func.visit(this);
            return false;
        }

        @Override
        public boolean visit(Ast.AstStatFor node) {
            Ast.AstExprConstantNumber from = node.from.as(Ast.AstExprConstantNumber.class);
            Ast.AstExprConstantNumber to = node.to.as(Ast.AstExprConstantNumber.class);
            if (from != null && to != null && from.value == 1.0 && to.value >= 1.0 && to.value <= (double) kMaxLoopBound && node.step == null) {
                loops.put(node.var, (int) to.value);
            }
            return true;
        }
    }
}
