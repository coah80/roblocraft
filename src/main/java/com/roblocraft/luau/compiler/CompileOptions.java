package com.roblocraft.luau.compiler;

public class CompileOptions {
    public int optimizationLevel = 1;
    public int debugLevel = 1;
    public int typeInfoLevel = 0;
    public int coverageLevel = 0;
    public String vectorLib = null;
    public String vectorCtor = null;
    public String vectorType = null;
    public int vectorPrecision = 0;
    public String[] mutableGlobals = null;
    public String[] userdataTypes = null;
    public String[] librariesWithKnownMembers = null;
    public LibraryMemberTypeCallback libraryMemberTypeCb = null;
    public LibraryMemberConstantCallback libraryMemberConstantCb = null;
    public String[] disabledBuiltins = null;

    @FunctionalInterface
    public interface LibraryMemberTypeCallback {
        int libraryMemberType(String library, String member);
    }

    @FunctionalInterface
    public interface LibraryMemberConstantCallback {
        void libraryMemberConstant(String library, String member, CompileConstant constant);
    }
}
