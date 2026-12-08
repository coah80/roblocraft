package com.roblocraft.luau.ast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FragmentParseResumeSettings {
    Map<String, Ast.AstLocal> localMap = new HashMap<>();
    List<Ast.AstLocal> localStack = new ArrayList<>();
    Position resumePosition = new Position(0, 0);
}

public final class ParseOptions {
    public enum Mode {
        NoCheck,
        Nonstrict,
        Strict,
        Definition
    }

    public boolean allowDeclarationSyntax = false;
    public boolean captureComments = false;
    FragmentParseResumeSettings parseFragment = null;
    public boolean storeCstData = false;
    public boolean noErrorLimit = false;
}
