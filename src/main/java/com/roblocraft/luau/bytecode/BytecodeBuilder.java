package com.roblocraft.luau.bytecode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

public class BytecodeBuilder {
    public static final int kMaxRegisterCount = 255;
    public static final int kMaxUpvalueCount = 200;
    public static final int kMaxLocalCount = 200;
    public static final int kMaxInstructionCount = 1000000000;
    public static final int kInvalidReg = 255;
    public static final int kMaxConstantCount = 1 << 23;
    public static final int kMaxClosureCount = 1 << 15;
    public static final int kMaxJumpDistance = 1 << 23;

    private static final int kMaxJumpDistanceConservative = 32767 / 3;

    public static final class TableShape {
        public static final int kMaxLength = 32;
        public final int[] keys = new int[kMaxLength];
        public final int[] constants = new int[kMaxLength];
        public int length;
        public boolean hasConstants;

        public TableShape copy() {
            TableShape copy = new TableShape();
            copy.length = length;
            copy.hasConstants = hasConstants;
            System.arraycopy(keys, 0, copy.keys, 0, length);
            if (hasConstants)
                System.arraycopy(constants, 0, copy.constants, 0, length);
            return copy;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (!(o instanceof TableShape other))
                return false;
            if (length != other.length || hasConstants != other.hasConstants)
                return false;
            for (int i = 0; i < length; i++) {
                if (keys[i] != other.keys[i])
                    return false;
                if (hasConstants && constants[i] != other.constants[i])
                    return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            int hash = (int) 2166136261L;
            for (int i = 0; i < length; i++) {
                hash ^= keys[i];
                hash *= 16777619;
                if (hasConstants) {
                    hash ^= constants[i];
                    hash *= 16777619;
                }
            }
            return hash;
        }
    }

    public static final class ClassShape {
        public int className;
        public final ArrayList<Integer> propertyNames = new ArrayList<Integer>();
        public final ArrayList<Integer> methodNames = new ArrayList<Integer>();
    }

    public static final class Constant {
        public static final int Type_Nil = 0;
        public static final int Type_Boolean = 1;
        public static final int Type_Number = 2;
        public static final int Type_Integer = 3;
        public static final int Type_Vectorf = 4;
        public static final int Type_Vectord = 5;
        public static final int Type_String = 6;
        public static final int Type_Import = 7;
        public static final int Type_Table = 8;
        public static final int Type_Closure = 9;
        public static final int Type_ClassShape = 10;

        public int type;
        public boolean valueBoolean;
        public double valueNumber;
        public long valueInteger64;
        public float[] valueVectorf;
        public double[] valueVectord;
        public int valueString;
        public int valueImport;
        public int valueTable;
        public int valueClosure;
        public int valueClassShape;
    }

    public static final class ConstantKey {
        public int type;
        public long value;
        public long extra1;
        public long extra2;
        public long extra3;

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof ConstantKey key))
                return false;
            return type == key.type && value == key.value && extra1 == key.extra1 && extra2 == key.extra2 && extra3 == key.extra3;
        }

        @Override
        public int hashCode() {
            int h = type;
            h = h * 31 + Long.hashCode(value);
            h = h * 31 + Long.hashCode(extra1);
            h = h * 31 + Long.hashCode(extra2);
            h = h * 31 + Long.hashCode(extra3);
            return h;
        }
    }

    private static final class Function {
        byte[] data = new byte[0];
        int maxstacksize;
        int numparams;
        int numupvalues;
        boolean isvararg;
        int debugname;
        int debuglinedefined;
        String typeinfo = "";
    }

    private static final class DebugLocal {
        int name;
        int reg;
        int startpc;
        int endpc;
    }

    private static final class DebugUpval {
        int name;
    }

    private static final class TypedLocal {
        int type;
        int reg;
        int startpc;
        int endpc;
    }

    private static final class TypedUpval {
        int type;
    }

    private static final class UserdataType {
        String name;
        int nameRef;
        boolean used;
    }

    private static final class Jump {
        int source;
        int target;

        Jump(int source, int target) {
            this.source = source;
            this.target = target;
        }
    }

    private static final class FeedbackSlot {
        int kind;
        int pc;
    }

    private static final class IntBuf {
        private int[] data = new int[32];
        private int size;

        int size() {
            return size;
        }

        void add(int v) {
            if (size == data.length)
                data = Arrays.copyOf(data, data.length * 2);
            data[size++] = v;
        }

        int get(int i) {
            return data[i];
        }

        void set(int i, int v) {
            data[i] = v;
        }

        void pop() {
            size--;
        }

        void clear() {
            size = 0;
        }

        void swap(IntBuf other) {
            int[] td = data;
            data = other.data;
            other.data = td;
            int ts = size;
            size = other.size;
            other.size = ts;
        }
    }

    private static final class Buf {
        private byte[] data = new byte[64];
        private int size;

        void write(int b) {
            if (size == data.length)
                data = Arrays.copyOf(data, data.length * 2);
            data[size++] = (byte) b;
        }

        void writeInt(int v) {
            write(v);
            write(v >>> 8);
            write(v >>> 16);
            write(v >>> 24);
        }

        void writeLong(long v) {
            writeInt((int) v);
            writeInt((int) (v >>> 32));
        }

        void writeFloat(float v) {
            writeInt(Float.floatToRawIntBits(v));
        }

        void writeDouble(double v) {
            writeLong(Double.doubleToRawLongBits(v));
        }

        void writeVarInt(long value) {
            while (true) {
                int b = (int) (value & 127L);
                value >>>= 7;
                if (value != 0)
                    b |= 128;
                write(b);
                if (value == 0)
                    break;
            }
        }

        void writeVarU32(int value) {
            writeVarInt(value & 0xffffffffL);
        }

        void writeVarI32(int value) {
            writeVarInt(value);
        }

        void writeLatin1(String s) {
            for (int i = 0; i < s.length(); i++)
                write(s.charAt(i));
        }

        void writeBytes(byte[] b) {
            for (byte v : b)
                write(v);
        }

        byte[] toByteArray() {
            return Arrays.copyOf(data, size);
        }

        int size() {
            return size;
        }
    }

    private final ArrayList<Function> functions = new ArrayList<Function>();
    private int currentFunction = -1;
    private int mainFunction = -1;
    private int totalInstructionCount;
    private final IntBuf insns = new IntBuf();
    private final IntBuf lines = new IntBuf();
    private final ArrayList<Constant> constants = new ArrayList<Constant>();
    private final ArrayList<Integer> protos = new ArrayList<Integer>();
    private final ArrayList<Jump> jumps = new ArrayList<Jump>();
    private final ArrayList<TableShape> tableShapes = new ArrayList<TableShape>();
    private final ArrayList<ClassShape> classShapes = new ArrayList<ClassShape>();
    private final ArrayList<FeedbackSlot> fbSlots = new ArrayList<FeedbackSlot>();
    private final ArrayList<Integer> fbSlotsDeprecated = new ArrayList<Integer>();
    private boolean hasLongJumps;
    private final HashMap<ConstantKey, Integer> constantMap = new HashMap<ConstantKey, Integer>();
    private final HashMap<TableShape, Integer> tableShapeMap = new HashMap<TableShape, Integer>();
    private final HashMap<Integer, Integer> protoMap = new HashMap<Integer, Integer>();
    private int debugLine;
    private final ArrayList<DebugLocal> debugLocals = new ArrayList<DebugLocal>();
    private final ArrayList<DebugUpval> debugUpvals = new ArrayList<DebugUpval>();
    private final ArrayList<TypedLocal> typedLocals = new ArrayList<TypedLocal>();
    private final ArrayList<TypedUpval> typedUpvals = new ArrayList<TypedUpval>();
    private final ArrayList<UserdataType> userdataTypes = new ArrayList<UserdataType>();
    private final HashMap<String, Integer> stringTable = new HashMap<String, Integer>();
    private final ArrayList<String> stringOrder = new ArrayList<String>();
    private byte[] bytecode;

    public BytecodeBuilder() {
    }

    public int beginFunction(int numparams) {
        return beginFunction(numparams, false);
    }

    public int beginFunction(int numparams, boolean isvararg) {
        if (currentFunction != -1)
            throw new IllegalStateException();
        int id = functions.size();
        Function func = new Function();
        func.numparams = numparams & 0xff;
        func.isvararg = isvararg;
        functions.add(func);
        currentFunction = id;
        hasLongJumps = false;
        debugLine = 0;
        return id;
    }

    public void endFunction(int maxstacksize, int numupvalues) {
        endFunction(maxstacksize, numupvalues, 0, 0L);
    }

    public void endFunction(int maxstacksize, int numupvalues, int flags) {
        endFunction(maxstacksize, numupvalues, flags, 0L);
    }

    public void endFunction(int maxstacksize, int numupvalues, int flags, long cost) {
        if (currentFunction == -1)
            throw new IllegalStateException();
        Function func = functions.get(currentFunction);
        func.maxstacksize = maxstacksize & 0xff;
        func.numupvalues = numupvalues & 0xff;
        Buf body = new Buf();
        writeFunction(body, currentFunction, flags & 0xff, cost);
        func.data = body.toByteArray();
        currentFunction = -1;
        totalInstructionCount += insns.size();
        insns.clear();
        lines.clear();
        constants.clear();
        protos.clear();
        jumps.clear();
        fbSlotsDeprecated.clear();
        tableShapes.clear();
        debugLocals.clear();
        debugUpvals.clear();
        typedLocals.clear();
        typedUpvals.clear();
        constantMap.clear();
        tableShapeMap.clear();
        protoMap.clear();
    }

    public void setMainFunction(int fid) {
        if (fid < 0 || fid >= functions.size())
            throw new IllegalStateException();
        mainFunction = fid;
    }

    public int addConstantNil() {
        Constant c = new Constant();
        c.type = Constant.Type_Nil;
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Nil;
        return addConstant(k, c);
    }

    public int addConstantBoolean(boolean value) {
        Constant c = new Constant();
        c.type = Constant.Type_Boolean;
        c.valueBoolean = value;
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Boolean;
        k.value = value ? 1L : 0L;
        return addConstant(k, c);
    }

    public int addConstantNumber(double value) {
        Constant c = new Constant();
        c.type = Constant.Type_Number;
        c.valueNumber = value;
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Number;
        k.value = Double.doubleToRawLongBits(value);
        return addConstant(k, c);
    }

    public int addConstantInteger(long value) {
        Constant c = new Constant();
        c.type = Constant.Type_Integer;
        c.valueInteger64 = value;
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Integer;
        k.value = value;
        return addConstant(k, c);
    }

    public int addConstantVectorf(float x, float y, float z, float w) {
        Constant c = new Constant();
        c.type = Constant.Type_Vectorf;
        c.valueVectorf = new float[] {x, y, z, w};
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Vectorf;
        k.value = packFloats(x, y);
        k.extra1 = packFloats(z, w);
        return addConstant(k, c);
    }

    public int addConstantVectord(double x, double y, double z, double w) {
        Constant c = new Constant();
        c.type = Constant.Type_Vectord;
        c.valueVectord = new double[] {x, y, z, w};
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Vectord;
        k.value = Double.doubleToRawLongBits(x);
        k.extra1 = Double.doubleToRawLongBits(y);
        k.extra2 = Double.doubleToRawLongBits(z);
        k.extra3 = Double.doubleToRawLongBits(w);
        return addConstant(k, c);
    }

    public int addConstantString(String value) {
        int index = addStringTableEntry(value);
        Constant c = new Constant();
        c.type = Constant.Type_String;
        c.valueString = index;
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_String;
        k.value = index & 0xffffffffL;
        return addConstant(k, c);
    }

    public int addImport(int iid) {
        Constant c = new Constant();
        c.type = Constant.Type_Import;
        c.valueImport = iid;
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Import;
        k.value = iid & 0xffffffffL;
        return addConstant(k, c);
    }

    public int addConstantTable(TableShape shape) {
        Integer cached = tableShapeMap.get(shape);
        if (cached != null)
            return cached;
        int id = constants.size();
        if (id >= kMaxConstantCount)
            return -1;
        TableShape copy = shape.copy();
        Constant value = new Constant();
        value.type = Constant.Type_Table;
        value.valueTable = tableShapes.size();
        tableShapeMap.put(copy, id);
        tableShapes.add(copy);
        constants.add(value);
        return id;
    }

    public int addConstantClosure(int fid) {
        Constant c = new Constant();
        c.type = Constant.Type_Closure;
        c.valueClosure = fid;
        ConstantKey k = new ConstantKey();
        k.type = Constant.Type_Closure;
        k.value = fid & 0xffffffffL;
        return addConstant(k, c);
    }

    public int addFbSlot_DEPRECATED(int t) {
        return addFbSlot_DEPRECATED(t, getDebugPC());
    }

    public int addFbSlot_DEPRECATED(int t, int pc) {
        if (t != Bytecode.LFT_CALLTARGET)
            throw new IllegalStateException();
        fbSlotsDeprecated.add(pc);
        return fbSlotsDeprecated.size() - 1;
    }

    public int addCallTargetSlot(int pc) {
        FeedbackSlot slot = new FeedbackSlot();
        slot.kind = Bytecode.LFT_CALLTARGET;
        slot.pc = pc;
        fbSlots.add(slot);
        return fbSlots.size() - 1;
    }

    public int addChildFunction(int fid) {
        Integer cached = protoMap.get(fid);
        if (cached != null)
            return cached;
        int id = protos.size();
        if (id >= kMaxClosureCount)
            return -1;
        protoMap.put(fid, id);
        protos.add(fid);
        return id;
    }

    public int addClassShape(ClassShape shape) {
        int id = constants.size();
        if (id >= kMaxConstantCount)
            return -1;
        Constant c = new Constant();
        c.type = Constant.Type_ClassShape;
        c.valueClassShape = classShapes.size();
        ClassShape copy = new ClassShape();
        copy.className = shape.className;
        copy.propertyNames.addAll(shape.propertyNames);
        copy.methodNames.addAll(shape.methodNames);
        classShapes.add(copy);
        constants.add(c);
        return id;
    }

    public void emitABC(int op, int a, int b, int c) {
        int insn = (op & 0xff) | ((a & 0xff) << 8) | ((b & 0xff) << 16) | ((c & 0xff) << 24);
        insns.add(insn);
        lines.add(debugLine);
    }

    public void emitAD(int op, int a, int d) {
        int insn = (op & 0xff) | ((a & 0xff) << 8) | ((d & 0xffff) << 16);
        insns.add(insn);
        lines.add(debugLine);
    }

    public void emitE(int op, int e) {
        int insn = (op & 0xff) | (e << 8);
        insns.add(insn);
        lines.add(debugLine);
    }

    public void emitAux(int aux) {
        insns.add(aux);
        lines.add(debugLine);
    }

    public void undoEmit(int op) {
        if (insns.size() == 0)
            throw new IllegalStateException();
        if ((insns.get(insns.size() - 1) & 0xff) != (op & 0xff))
            throw new IllegalStateException();
        for (int i = 0; i < debugLocals.size();) {
            DebugLocal l = debugLocals.get(i);
            if (l.startpc == insns.size()) {
                debugLocals.remove(i);
                continue;
            }
            if (l.endpc == insns.size())
                l.endpc--;
            i++;
        }
        for (int i = 0; i < typedLocals.size();) {
            TypedLocal l = typedLocals.get(i);
            if (l.startpc == insns.size()) {
                typedLocals.remove(i);
                continue;
            }
            if (l.endpc == insns.size())
                l.endpc--;
            i++;
        }
        insns.pop();
        lines.pop();
    }

    public int lastInstruction() {
        if (insns.size() == 0)
            throw new IllegalStateException();
        return insns.get(insns.size() - 1);
    }

    public int emitLabel() {
        return insns.size();
    }

    public boolean patchJumpD(int jumpLabel, int targetLabel) {
        if (jumpLabel < 0 || jumpLabel >= insns.size())
            throw new IllegalStateException();
        int jumpInsn = insns.get(jumpLabel);
        if (!Bytecode.isJumpD(Bytecode.LUAU_INSN_OP(jumpInsn)))
            throw new IllegalStateException();
        if (Bytecode.LUAU_INSN_D(jumpInsn) != 0)
            throw new IllegalStateException();
        if (targetLabel < 0 || targetLabel > insns.size())
            throw new IllegalStateException();
        int offset = targetLabel - jumpLabel - 1;
        if ((short) offset == offset)
            insns.set(jumpLabel, jumpInsn | ((offset & 0xffff) << 16));
        else if (absInt(offset) < kMaxJumpDistance)
            hasLongJumps = true;
        else
            return false;
        jumps.add(new Jump(jumpLabel, targetLabel));
        return true;
    }

    public boolean patchSkipC(int jumpLabel, int targetLabel) {
        if (jumpLabel < 0 || jumpLabel >= insns.size())
            throw new IllegalStateException();
        int jumpInsn = insns.get(jumpLabel);
        int op = Bytecode.LUAU_INSN_OP(jumpInsn);
        if (!Bytecode.isSkipC(op) && !Bytecode.isFastCall(op))
            throw new IllegalStateException();
        if (Bytecode.LUAU_INSN_C(jumpInsn) != 0)
            throw new IllegalStateException();
        int offset = targetLabel - jumpLabel - 1;
        if ((offset & 0xff) != offset)
            return false;
        insns.set(jumpLabel, jumpInsn | (offset << 24));
        return true;
    }

    public void patchAux(int targetAux, int newValue) {
        if (targetAux < 0 || targetAux >= insns.size())
            throw new IllegalStateException();
        insns.set(targetAux, newValue);
    }

    public void foldJumps() {
        if (hasLongJumps)
            return;
        for (Jump jump : jumps) {
            int jumpLabel = jump.source;
            int jumpInsn = insns.get(jumpLabel);
            int targetLabel = jumpLabel + 1 + Bytecode.LUAU_INSN_D(jumpInsn);
            if (targetLabel < 0 || targetLabel >= insns.size())
                throw new IllegalStateException();
            int targetInsn = insns.get(targetLabel);
            while (Bytecode.LUAU_INSN_OP(targetInsn) == Bytecode.LOP_JUMP && Bytecode.LUAU_INSN_D(targetInsn) >= 0) {
                targetLabel = targetLabel + 1 + Bytecode.LUAU_INSN_D(targetInsn);
                if (targetLabel < 0 || targetLabel >= insns.size())
                    throw new IllegalStateException();
                targetInsn = insns.get(targetLabel);
            }
            int offset = targetLabel - jumpLabel - 1;
            if (Bytecode.LUAU_INSN_OP(jumpInsn) == Bytecode.LOP_JUMP && Bytecode.LUAU_INSN_OP(targetInsn) == Bytecode.LOP_RETURN) {
                insns.set(jumpLabel, targetInsn);
            } else if ((short) offset == offset) {
                int insn = insns.get(jumpLabel) & 0xffff;
                insn |= (offset & 0xffff) << 16;
                insns.set(jumpLabel, insn);
            }
            jump.target = targetLabel;
        }
    }

    public int[] expandJumps(boolean[] hasLongJumpError) {
        if (!hasLongJumps)
            return new int[0];
        jumps.sort((lhs, rhs) -> Integer.compare(lhs.source, rhs.source));
        int[] remap = new int[insns.size()];
        IntBuf newinsns = new IntBuf();
        IntBuf newlines = new IntBuf();
        int currentJump = 0;
        int pendingTrampolines = 0;
        for (int i = 0; i < insns.size();) {
            int op = Bytecode.LUAU_INSN_OP(insns.get(i));
            if (op >= Bytecode.LOP__COUNT)
                throw new IllegalStateException();
            if (currentJump < jumps.size() && jumps.get(currentJump).source == i) {
                int offset = jumps.get(currentJump).target - jumps.get(currentJump).source - 1;
                if (absInt(offset) >= kMaxJumpDistanceConservative) {
                    newinsns.add(Bytecode.LOP_JUMP | (1 << 16));
                    newinsns.add(Bytecode.LOP_JUMPX);
                    newlines.add(lines.get(i));
                    newlines.add(lines.get(i));
                    pendingTrampolines++;
                }
                currentJump++;
            }
            int oplen = Bytecode.getOpLength(op);
            for (int j = 0; j < oplen; j++) {
                remap[i] = newinsns.size();
                newinsns.add(insns.get(i));
                newlines.add(lines.get(i));
                i++;
            }
        }
        if (currentJump != jumps.size())
            throw new IllegalStateException();
        if (pendingTrampolines == 0)
            throw new IllegalStateException();
        for (Jump jump : jumps) {
            int offset = jump.target - jump.source - 1;
            int mappedTarget = mapPc(remap, jump.target, newinsns.size());
            int newoffset = mappedTarget - remap[jump.source] - 1;
            long distance = newoffset < 0 ? -(long) newoffset : newoffset;
            if (distance + 1 >= kMaxJumpDistance) {
                hasLongJumpError[0] = true;
                return new int[0];
            } else if (absInt(offset) >= kMaxJumpDistanceConservative) {
                int insnt = newinsns.get(remap[jump.source] - 1);
                int insnj = newinsns.get(remap[jump.source]);
                if (Bytecode.LUAU_INSN_OP(insnt) != Bytecode.LOP_JUMPX)
                    throw new IllegalStateException();
                insnt = (insnt & 0xff) | ((newoffset + 1) << 8);
                newinsns.set(remap[jump.source] - 1, insnt);
                insnj = (insnj & 0xffff) | ((-2 & 0xffff) << 16);
                newinsns.set(remap[jump.source], insnj);
                pendingTrampolines--;
            } else {
                int insn = newinsns.get(remap[jump.source]);
                if (Bytecode.LUAU_INSN_D(insn) != offset)
                    throw new IllegalStateException();
                if ((short) newoffset != newoffset)
                    throw new IllegalStateException();
                insn = (insn & 0xffff) | ((newoffset & 0xffff) << 16);
                newinsns.set(remap[jump.source], insn);
            }
        }
        if (pendingTrampolines != 0)
            throw new IllegalStateException();
        insns.swap(newinsns);
        lines.swap(newlines);
        for (DebugLocal debugLocal : debugLocals) {
            if (debugLocal.startpc != debugLocal.endpc)
                debugLocal.endpc = remap[debugLocal.endpc - 1] + 1;
            else
                debugLocal.endpc = mapPc(remap, debugLocal.endpc, insns.size());
            debugLocal.startpc = mapPc(remap, debugLocal.startpc, insns.size());
        }
        for (TypedLocal typedLocal : typedLocals) {
            if (typedLocal.startpc != typedLocal.endpc)
                typedLocal.endpc = remap[typedLocal.endpc - 1] + 1;
            else
                typedLocal.endpc = mapPc(remap, typedLocal.endpc, insns.size());
            typedLocal.startpc = mapPc(remap, typedLocal.startpc, insns.size());
        }
        return remap;
    }

    public void setFunctionTypeInfo(String value) {
        functions.get(currentFunction).typeinfo = value;
    }

    public void pushLocalTypeInfo(int type, int reg, int startpc, int endpc) {
        TypedLocal local = new TypedLocal();
        local.type = type;
        local.reg = reg & 0xff;
        local.startpc = startpc;
        local.endpc = endpc;
        typedLocals.add(local);
    }

    public void pushUpvalTypeInfo(int type) {
        TypedUpval upval = new TypedUpval();
        upval.type = type;
        typedUpvals.add(upval);
    }

    public int addUserdataType(String name) {
        UserdataType ty = new UserdataType();
        ty.name = name;
        userdataTypes.add(ty);
        return userdataTypes.size() - 1;
    }

    public void useUserdataType(int index) {
        userdataTypes.get(index).used = true;
    }

    public void setDebugFunctionName(String name) {
        functions.get(currentFunction).debugname = addStringTableEntry(name);
    }

    public void setDebugFunctionLineDefined(int line) {
        functions.get(currentFunction).debuglinedefined = line;
    }

    public void setDebugLine(int line) {
        debugLine = line;
    }

    public void pushDebugLocal(String name, int reg, int startpc, int endpc) {
        DebugLocal local = new DebugLocal();
        local.name = addStringTableEntry(name);
        local.reg = reg & 0xff;
        local.startpc = startpc;
        local.endpc = endpc;
        debugLocals.add(local);
    }

    public void pushDebugUpval(String name) {
        DebugUpval upval = new DebugUpval();
        upval.name = addStringTableEntry(name);
        debugUpvals.add(upval);
    }

    public int getInstructionCount() {
        return insns.size();
    }

    public int getTotalInstructionCount() {
        return totalInstructionCount;
    }

    public int getDebugPC() {
        return insns.size();
    }

    public void addDebugRemark(String format, Object... args) {
    }

    public boolean needsDebugRemarks() {
        return false;
    }

    @SuppressWarnings("removal")
    public void finalize() {
        if (bytecode != null)
            throw new IllegalStateException();
        for (UserdataType ty : userdataTypes) {
            if (ty.used)
                ty.nameRef = addStringTableEntry(ty.name);
        }
        Buf out = new Buf();
        int version = getVersion();
        out.write(version);
        int typesversion = getTypeEncodingVersion();
        out.write(typesversion);
        writeStringTable(out);
        for (int i = 0; i < userdataTypes.size(); i++) {
            if (userdataTypes.get(i).used) {
                out.write(i + 1);
                out.writeVarU32(userdataTypes.get(i).nameRef);
            }
        }
        out.write(0);
        out.writeVarU32(functions.size());
        for (Function func : functions) {
            out.writeVarU32(func.data.length);
            out.writeBytes(func.data);
        }
        if (mainFunction < 0 || mainFunction >= functions.size())
            throw new IllegalStateException();
        out.writeVarU32(mainFunction);
        bytecode = out.toByteArray();
    }

    public byte[] getBytecode() {
        if (bytecode == null)
            throw new IllegalStateException();
        return bytecode;
    }

    public byte[] getFunctionData(int id) {
        return functions.get(id).data;
    }

    public int getFunctionCount() {
        return functions.size();
    }

    public List<String> getStringTable() {
        return new ArrayList<String>(stringOrder);
    }

    public void clearStrings() {
        stringTable.clear();
        stringOrder.clear();
    }

    public static int getImportId(int id0) {
        return (1 << 30) | (id0 << 20);
    }

    public static int getImportId(int id0, int id1) {
        return (2 << 30) | (id0 << 20) | (id1 << 10);
    }

    public static int getImportId(int id0, int id1, int id2) {
        return (3 << 30) | (id0 << 20) | (id1 << 10) | id2;
    }

    public static int decomposeImportId(int ids, int[] id0, int[] id1, int[] id2) {
        int count = ids >>> 30;
        id0[0] = count > 0 ? (ids >>> 20) & 1023 : -1;
        id1[0] = count > 1 ? (ids >>> 10) & 1023 : -1;
        id2[0] = count > 2 ? ids & 1023 : -1;
        return count;
    }

    public static int getStringHash(String key) {
        int len = key.length();
        int h = len;
        for (int i = len; i > 0; i--)
            h ^= (h << 5) + (h >>> 2) + (key.charAt(i - 1) & 0xff);
        return h;
    }

    public static byte[] getError(String message) {
        byte[] result = new byte[1 + message.length()];
        result[0] = 0;
        for (int i = 0; i < message.length(); i++)
            result[i + 1] = (byte) message.charAt(i);
        return result;
    }

    public static int getVersion() {
        return 14;
    }

    public static int getTypeEncodingVersion() {
        return Bytecode.LBC_TYPE_VERSION_TARGET;
    }

    public int addStringTableEntry(String value) {
        Integer index = stringTable.get(value);
        if (index == null) {
            index = stringTable.size() + 1;
            stringTable.put(value, index);
            stringOrder.add(value);
        }
        return index;
    }

    private int addConstant(ConstantKey key, Constant value) {
        Integer cached = constantMap.get(key);
        if (cached != null)
            return cached;
        int id = constants.size();
        if (id >= kMaxConstantCount)
            return -1;
        constantMap.put(key, id);
        constants.add(value);
        return id;
    }

    private void writeFunction(Buf ss, int id, int flags, long cost) {
        Function func = functions.get(id);
        ss.write(func.maxstacksize);
        ss.write(func.numparams);
        ss.write(func.numupvalues);
        ss.write(func.isvararg ? 1 : 0);
        ss.write(flags);
        if (!func.typeinfo.isEmpty() || !typedUpvals.isEmpty() || !typedLocals.isEmpty()) {
            Buf temp = new Buf();
            temp.writeVarU32(func.typeinfo.length());
            temp.writeVarU32(typedUpvals.size());
            temp.writeVarU32(typedLocals.size());
            temp.writeLatin1(func.typeinfo);
            for (TypedUpval l : typedUpvals)
                temp.write(l.type);
            for (TypedLocal l : typedLocals) {
                temp.write(l.type);
                temp.write(l.reg);
                temp.writeVarU32(l.startpc);
                temp.writeVarU32(l.endpc - l.startpc);
            }
            ss.writeVarU32(temp.size());
            ss.writeBytes(temp.toByteArray());
        } else {
            ss.writeVarInt(0);
        }
        ss.writeVarU32(insns.size());
        for (int i = 0; i < insns.size(); i++)
            ss.writeInt(insns.get(i));
        ss.writeVarU32(constants.size());
        for (Constant c : constants) {
            switch (c.type) {
            case Constant.Type_Nil:
                ss.write(Bytecode.LBC_CONSTANT_NIL);
                break;
            case Constant.Type_Boolean:
                ss.write(Bytecode.LBC_CONSTANT_BOOLEAN);
                ss.write(c.valueBoolean ? 1 : 0);
                break;
            case Constant.Type_Number:
                ss.write(Bytecode.LBC_CONSTANT_NUMBER);
                ss.writeDouble(c.valueNumber);
                break;
            case Constant.Type_Integer:
                ss.write(Bytecode.LBC_CONSTANT_INTEGER);
                if (c.valueInteger64 < 0) {
                    ss.write(1);
                    ss.writeVarInt(~c.valueInteger64 + 1L);
                } else {
                    ss.write(0);
                    ss.writeVarInt(c.valueInteger64);
                }
                break;
            case Constant.Type_Vectorf:
                ss.write(Bytecode.LBC_CONSTANT_VECTOR);
                ss.writeFloat(c.valueVectorf[0]);
                ss.writeFloat(c.valueVectorf[1]);
                ss.writeFloat(c.valueVectorf[2]);
                ss.writeFloat(c.valueVectorf[3]);
                break;
            case Constant.Type_Vectord:
                ss.write(Bytecode.LBC_CONSTANT_VECTORD);
                ss.writeDouble(c.valueVectord[0]);
                ss.writeDouble(c.valueVectord[1]);
                ss.writeDouble(c.valueVectord[2]);
                ss.writeDouble(c.valueVectord[3]);
                break;
            case Constant.Type_String:
                ss.write(Bytecode.LBC_CONSTANT_STRING);
                ss.writeVarU32(c.valueString);
                break;
            case Constant.Type_Import:
                ss.write(Bytecode.LBC_CONSTANT_IMPORT);
                ss.writeInt(c.valueImport);
                break;
            case Constant.Type_Table:
                TableShape shape = tableShapes.get(c.valueTable);
                if (shape.hasConstants) {
                    ss.write(Bytecode.LBC_CONSTANT_TABLE_WITH_CONSTANTS);
                    ss.writeVarU32(shape.length);
                    for (int i = 0; i < shape.length; i++) {
                        ss.writeVarI32(shape.keys[i]);
                        ss.writeInt(shape.constants[i]);
                    }
                } else {
                    ss.write(Bytecode.LBC_CONSTANT_TABLE);
                    ss.writeVarU32(shape.length);
                    for (int i = 0; i < shape.length; i++)
                        ss.writeVarI32(shape.keys[i]);
                }
                break;
            case Constant.Type_Closure:
                ss.write(Bytecode.LBC_CONSTANT_CLOSURE);
                ss.writeVarU32(c.valueClosure);
                break;
            case Constant.Type_ClassShape:
                ss.write(Bytecode.LBC_CONSTANT_CLASS_SHAPE);
                writeClassShape(ss, classShapes.get(c.valueClassShape));
                break;
            default:
                throw new IllegalStateException();
            }
        }
        ss.writeVarU32(protos.size());
        for (int child : protos)
            ss.writeVarU32(child);
        ss.writeVarI32(func.debuglinedefined);
        ss.writeVarU32(func.debugname);
        boolean hasLines = true;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i) == 0) {
                hasLines = false;
                break;
            }
        }
        if (hasLines) {
            ss.write(1);
            writeLineInfo(ss);
        } else {
            ss.write(0);
        }
        boolean hasDebug = !debugLocals.isEmpty() || !debugUpvals.isEmpty();
        if (hasDebug) {
            ss.write(1);
            ss.writeVarU32(debugLocals.size());
            for (DebugLocal l : debugLocals) {
                ss.writeVarU32(l.name);
                ss.writeVarU32(l.startpc);
                ss.writeVarU32(l.endpc);
                ss.write(l.reg);
            }
            ss.writeVarU32(debugUpvals.size());
            for (DebugUpval l : debugUpvals)
                ss.writeVarU32(l.name);
        } else {
            ss.write(0);
        }
        ss.writeVarInt(0);
        if ((flags & Bytecode.LPF_INLINABLE) != 0)
            ss.writeVarInt(cost);
    }

    private void writeClassShape(Buf ss, ClassShape cs) {
        ss.writeVarI32(cs.className);
        ss.writeVarU32(cs.propertyNames.size());
        ss.writeVarU32(cs.methodNames.size());
        for (int propName : cs.propertyNames)
            ss.writeVarI32(propName);
        for (int methodName : cs.methodNames)
            ss.writeVarI32(methodName);
    }

    private void writeLineInfo(Buf ss) {
        if (lines.size() == 0)
            throw new IllegalStateException();
        int span = 1 << 24;
        for (int offset = 0; offset < lines.size(); offset += span) {
            int next = offset;
            int min = lines.get(offset);
            int max = lines.get(offset);
            for (; next < lines.size() && next < offset + span; next++) {
                int line = lines.get(next);
                if (line < min)
                    min = line;
                if (line > max)
                    max = line;
                if (max - min > 255)
                    break;
            }
            if (next < lines.size() && next - offset < span)
                span = 1 << log2(next - offset);
        }
        int baselineSize = (lines.size() - 1) / span + 1;
        int[] baseline = new int[baselineSize];
        for (int offset = 0; offset < lines.size(); offset += span) {
            int min = lines.get(offset);
            for (int next = offset; next < lines.size() && next < offset + span; next++) {
                int line = lines.get(next);
                if (line < min)
                    min = line;
            }
            baseline[offset / span] = min;
        }
        int logspan = log2(span);
        ss.write(logspan);
        int lastOffset = 0;
        for (int i = 0; i < lines.size(); i++) {
            int delta = lines.get(i) - baseline[i >> logspan];
            if (delta < 0 || delta > 255)
                throw new IllegalStateException();
            ss.write((delta - lastOffset) & 0xff);
            lastOffset = delta & 0xff;
        }
        int lastLine = 0;
        for (int i = 0; i < baselineSize; i++) {
            ss.writeInt(baseline[i] - lastLine);
            lastLine = baseline[i];
        }
    }

    private void writeStringTable(Buf ss) {
        ss.writeVarU32(stringOrder.size());
        for (String s : stringOrder) {
            ss.writeVarU32(s.length());
            ss.writeLatin1(s);
        }
    }

    private static int mapPc(int[] remap, int pc, int newCount) {
        if (pc == remap.length)
            return newCount;
        return remap[pc];
    }

    private static int log2(int v) {
        int r = 0;
        while (v >= (2 << r))
            r++;
        return r;
    }

    private static int absInt(int offset) {
        return offset < 0 ? -offset : offset;
    }

    private static long packFloats(float a, float b) {
        return (Float.floatToRawIntBits(a) & 0xffffffffL) | ((long) Float.floatToRawIntBits(b) << 32);
    }
}
