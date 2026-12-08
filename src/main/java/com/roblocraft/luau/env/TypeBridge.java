package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxColor3;

final class TypeBridge {
    private TypeBridge() {}

    static void registerValueTypes(RbxEnv env, ClassDesc valueBase) {
        ValueInstance.register(env, valueBase, "CFrameValue", "CFrame", (e, p, v) -> ((RbxCFrame) PartClasses.CFRAME.convert(e, p, v)).toLua(),
            RbxCFrame.IDENTITY.toLua());
        ValueInstance.register(env, valueBase, "Color3Value", "Color3", (e, p, v) -> ((RbxColor3) PartClasses.COLOR3.convert(e, p, v)).toLua(),
            new RbxColor3(0, 0, 0).toLua());
        ValueInstance.register(env, valueBase, "BrickColorValue", "BrickColor",
            (e, p, v) -> ((RbxBrickColor) PartClasses.BRICKCOLOR.convert(e, p, v)).toLua(), RbxBrickColor.byNumber(194).toLua());
    }
}
