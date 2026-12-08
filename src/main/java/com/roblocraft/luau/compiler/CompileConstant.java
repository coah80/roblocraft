package com.roblocraft.luau.compiler;

public class CompileConstant {
    public final ConstantFolding.Constant constant;

    public CompileConstant(ConstantFolding.Constant constant) {
        this.constant = constant;
    }

    public static void setCompileConstantNil(CompileConstant constant) {
        constant.constant.type = ConstantFolding.Constant.Type.Type_Nil;
    }

    public static void setCompileConstantBoolean(CompileConstant constant, boolean b) {
        constant.constant.type = ConstantFolding.Constant.Type.Type_Boolean;
        constant.constant.valueBoolean = b;
    }

    public static void setCompileConstantNumber(CompileConstant constant, double n) {
        constant.constant.type = ConstantFolding.Constant.Type.Type_Number;
        constant.constant.valueNumber = n;
    }

    public static void setCompileConstantVector(CompileConstant constant, float x, float y, float z, float w) {
        ConstantFolding.Constant target = constant.constant;
        target.type = ConstantFolding.Constant.Type.Type_Vectorf;
        target.valueVectorf[0] = x;
        target.valueVectorf[1] = y;
        target.valueVectorf[2] = z;
        target.valueVectorf[3] = w;
    }

    public static void setCompileConstantVectord(CompileConstant constant, double x, double y, double z, double w) {
        ConstantFolding.Constant target = constant.constant;
        target.type = ConstantFolding.Constant.Type.Type_Vectord;
        target.valueVectord[0] = x;
        target.valueVectord[1] = y;
        target.valueVectord[2] = z;
        target.valueVectord[3] = w;
    }

    public static void setCompileConstantString(CompileConstant constant, String s, long l) {
        if (l < 0 || l > 0xffffffffL) {
            CompileError.raise(new com.roblocraft.luau.ast.Location(), "Exceeded custom string constant length limit");
        }
        ConstantFolding.Constant target = constant.constant;
        target.type = ConstantFolding.Constant.Type.Type_String;
        target.stringLength = (int) l;
        if (s == null || l == 0) {
            target.valueString = "";
        } else if (s.length() == l) {
            target.valueString = s;
        } else {
            target.valueString = s.substring(0, (int) l);
        }
    }
}
