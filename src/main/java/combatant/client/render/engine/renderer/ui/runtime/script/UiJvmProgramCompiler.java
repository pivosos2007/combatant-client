/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.invoke.MethodHandles;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiVm.*;

/** Lowers {@link UiProgram} IR into JVM bytecode classes executed by the JVM. */
final class UiJvmProgramCompiler {
    private static final String PKG = "combatant/client/render/engine/renderer/ui/runtime/script/";
    private static final String RUNTIME = PKG + "UiCompiledRuntime";
    private static final String FRAME = PKG + "UiJvmFrame";
    private static final String CLOSURE = PKG + "UiJvmClosure";
    private static final String VM = PKG + "UiVm";
    private static final String CODE_INTERFACE = PKG + "UiJvmCode";
    private static final String FN_DESC = "(L" + RUNTIME + ";L" + FRAME + ";[Ljava/lang/Object;Ljava/util/Map;)Ljava/lang/Object;";
    private static final String INVOKE_DESC = "(L" + RUNTIME + ";IL" + FRAME + ";[Ljava/lang/Object;Ljava/util/Map;)Ljava/lang/Object;";
    private static final java.util.WeakHashMap<UiProgram, Class<? extends UiJvmCode>> CLASS_CACHE =
            new java.util.WeakHashMap<>();

    private UiJvmProgramCompiler() { }

    @SuppressWarnings("unchecked")
    static UiJvmCode compile(UiProgram program) {
        Class<? extends UiJvmCode> generated;
        synchronized (CLASS_CACHE) {
            generated = CLASS_CACHE.get(program);
        }
        if (generated == null) {
            String internal = PKG + "UiJvmProgramHidden";
            byte[] bytes = generate(program, internal);
            try {
                MethodHandles.Lookup hidden = MethodHandles.lookup().defineHiddenClass(bytes, true);
                generated = (Class<? extends UiJvmCode>) hidden.lookupClass();
            } catch (IllegalAccessException | IllegalArgumentException failure) {
                throw new IllegalStateException("Cannot define compiled UI JVM class", failure);
            }
            synchronized (CLASS_CACHE) {
                Class<? extends UiJvmCode> existing = CLASS_CACHE.putIfAbsent(program, generated);
                if (existing != null) generated = existing;
            }
        }
        try {
            java.lang.reflect.Constructor<? extends UiJvmCode> constructor = generated.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            throw new IllegalStateException("Cannot instantiate compiled UI JVM class", failure);
        }
    }

    private static byte[] generate(UiProgram program, String internal) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override protected String getCommonSuperClass(String type1, String type2) {
                return "java/lang/Object";
            }
        };
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                internal, null, "java/lang/Object", new String[] { CODE_INTERFACE });
        emitConstructor(cw);
        emitInvoke(cw, internal, program);
        for (int i = 0; i < program.functionCount(); i++) {
            emitFunction(cw, internal, program, i);
        }
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void emitConstructor(ClassWriter cw) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }

    private static void emitInvoke(ClassWriter cw, String internal, UiProgram program) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "invoke", INVOKE_DESC, null, null);
        mv.visitCode();
        Label defaultLabel = new Label();
        int functionCount = program.functionCount();
        if (functionCount > 0) {
            Label[] cases = new Label[functionCount];
            for (int i = 0; i < functionCount; i++) cases[i] = new Label();
            mv.visitVarInsn(Opcodes.ILOAD, 2);
            mv.visitTableSwitchInsn(0, functionCount - 1, defaultLabel, cases);
            for (int i = 0; i < functionCount; i++) {
                UiProgram.Function function = program.function(i);
                mv.visitLabel(cases[i]);
                mv.visitVarInsn(Opcodes.ALOAD, 3);
                pushInt(mv, function.slots());
                pushInt(mv, function.params());
                mv.visitVarInsn(Opcodes.ALOAD, 4);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "frame",
                        "(L" + FRAME + ";II[Ljava/lang/Object;)L" + FRAME + ";", false);
                mv.visitVarInsn(Opcodes.ASTORE, 6);
                mv.visitVarInsn(Opcodes.ALOAD, 1);
                mv.visitVarInsn(Opcodes.ALOAD, 6);
                mv.visitVarInsn(Opcodes.ALOAD, 4);
                mv.visitVarInsn(Opcodes.ALOAD, 5);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, internal, "fn$" + i, FN_DESC, false);
                mv.visitInsn(Opcodes.ARETURN);
            }
        } else {
            mv.visitJumpInsn(Opcodes.GOTO, defaultLabel);
        }
        mv.visitLabel(defaultLabel);
        mv.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalArgumentException");
        mv.visitInsn(Opcodes.DUP);
        mv.visitLdcInsn("Unknown compiled UI function index");
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalArgumentException", "<init>", "(Ljava/lang/String;)V", false);
        mv.visitInsn(Opcodes.ATHROW);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }

    private static void emitFunction(ClassWriter cw, String internal, UiProgram program, int functionIndex) {
        try {
            emitFunctionBody(cw, internal, program, functionIndex);
        } catch (RuntimeException | java.lang.Error failure) {
            throw new IllegalStateException("Failed to JVM-compile function " + functionIndex + " "
                    + program.function(functionIndex).name(), failure);
        }
    }

    private static void emitFunctionBody(ClassWriter cw, String internal, UiProgram program, int functionIndex) {
        UiProgram.Function function = program.function(functionIndex);
        int[] code = function.code();
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "fn$" + functionIndex, FN_DESC, null, null);
        mv.visitCode();
        Label[] labels = new Label[code.length + 1];
        java.util.Set<Integer> handlerPcs = new java.util.HashSet<>();
        java.util.Deque<int[]> tryStack = new java.util.ArrayDeque<>();
        java.util.List<int[]> tryRegions = new java.util.ArrayList<>();
        for (int pc = 0; pc < code.length; ) {
            int opcode = code[pc];
            if (opcode >= JUMP && opcode <= JUMP_IF_UNDEFINED) {
                int target = code[pc + 1];
                if (target >= 0 && target <= code.length && labels[target] == null) labels[target] = new Label();
            } else if (opcode == TRY_BEGIN) {
                int handler = code[pc + 1];
                int start = pc + 2;
                if (labels[start] == null) labels[start] = new Label();
                if (labels[handler] == null) labels[handler] = new Label();
                handlerPcs.add(handler);
                tryStack.push(new int[] { start, handler });
            } else if (opcode == TRY_END) {
                if (labels[pc] == null) labels[pc] = new Label();
                int[] open = tryStack.pop();
                tryRegions.add(new int[] { open[0], pc, open[1] });
            }
            pc = instructionEnd(code, pc);
        }
        for (int[] region : tryRegions) {
            mv.visitTryCatchBlock(labels[region[0]], labels[region[1]], labels[region[2]], null);
        }
        int pc = 0;
        boolean terminated = false;
        while (pc < code.length) {
            int instructionPc = pc;
            if (labels[instructionPc] != null) mv.visitLabel(labels[instructionPc]);
            if (handlerPcs.contains(instructionPc)) {
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "caught",
                        "(Ljava/lang/Throwable;)Ljava/lang/Object;", false);
            }
            int opcode = code[pc++];
            terminated = false;
            switch (opcode) {
                case PUSH_NULL -> mv.visitInsn(Opcodes.ACONST_NULL);
                case PUSH_UNDEFINED -> mv.visitFieldInsn(Opcodes.GETSTATIC, VM, "UNDEFINED", "Ljava/lang/Object;");
                case PUSH_TRUE -> { mv.visitFieldInsn(Opcodes.GETSTATIC, "java/lang/Boolean", "TRUE", "Ljava/lang/Boolean;"); mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object"); }
                case PUSH_FALSE -> { mv.visitFieldInsn(Opcodes.GETSTATIC, "java/lang/Boolean", "FALSE", "Ljava/lang/Boolean;"); mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object"); }
                case PUSH_NUM -> {
                    mv.visitLdcInsn(program.number(code[pc++]));
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Double", "valueOf", "(D)Ljava/lang/Double;", false);
                    mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object");
                }
                case PUSH_STR -> { mv.visitLdcInsn(program.string(code[pc++])); mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object"); }
                case LOAD_LOCAL -> {
                    int depth = code[pc++], slot = code[pc++];
                    emitLocals(mv, depth);
                    pushInt(mv, slot);
                    mv.visitInsn(Opcodes.AALOAD);
                    mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object");
                }
                case STORE_LOCAL -> {
                    int depth = code[pc++], slot = code[pc++];
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    emitLocals(mv, depth);
                    pushInt(mv, slot);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitInsn(Opcodes.AASTORE);
                }
                case POP -> mv.visitInsn(Opcodes.POP);
                case DUP -> mv.visitInsn(Opcodes.DUP);
                case SWAP -> mv.visitInsn(Opcodes.SWAP);
                case NEW_OBJECT -> {
                    mv.visitTypeInsn(Opcodes.NEW, "java/util/LinkedHashMap");
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/LinkedHashMap", "<init>", "()V", false);
                    mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object");
                }
                case NEW_ARRAY -> {
                    mv.visitTypeInsn(Opcodes.NEW, "java/util/ArrayList");
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/ArrayList", "<init>", "()V", false);
                    mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object");
                }
                case OBJECT_SET -> {
                    String key = program.string(code[pc++]);
                    // stack: [..., map, value] -> keep map, call runtime.objectSet(map,key,value)
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitLdcInsn(key);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "objectSet", "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;)V", false);
                }
                case OBJECT_SET_INDEX -> {
                    // stack: [..., map, key, value]
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitVarInsn(Opcodes.ASTORE, 7);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 7);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "objectSetIndex", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V", false);
                }
                case OBJECT_EXTEND -> {
                    // stack: [..., map, source]
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "objectExtend", "(Ljava/lang/Object;Ljava/lang/Object;)V", false);
                }
                case ARRAY_PUSH -> {
                    // stack: [..., list, value]
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "arrayPush", "(Ljava/lang/Object;Ljava/lang/Object;)V", false);
                }
                case ARRAY_EXTEND -> {
                    // stack: [..., list, source]
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "arrayExtend", "(Ljava/lang/Object;Ljava/lang/Object;)V", false);
                }
                case GET_PROP -> {
                    String key = program.string(code[pc++]);
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitLdcInsn(key);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "property", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", false);
                }
                case GET_INDEX -> {
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "getIndex", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case SET_PROP -> {
                    String key = program.string(code[pc++]);
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitLdcInsn(key);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "setProperty", "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case SET_INDEX -> {
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ASTORE, 7);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 7);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "setIndex", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case UNARY -> {
                    int op = code[pc++];
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    pushInt(mv, op);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, VM, "unary", "(ILjava/lang/Object;)Ljava/lang/Object;", false);
                }
                case BINARY -> {
                    int op = code[pc++];
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    pushInt(mv, op);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, VM, "binary", "(ILjava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case JUMP -> {
                    int target = code[pc++];
                    mv.visitJumpInsn(Opcodes.GOTO, labels[target]);
                    terminated = true;
                }
                case JUMP_IF_FALSE -> {
                    int target = code[pc++];
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, VM, "truthy", "(Ljava/lang/Object;)Z", false);
                    mv.visitJumpInsn(Opcodes.IFEQ, labels[target]);
                }
                case JUMP_IF_TRUE -> {
                    int target = code[pc++];
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, VM, "truthy", "(Ljava/lang/Object;)Z", false);
                    mv.visitJumpInsn(Opcodes.IFNE, labels[target]);
                }
                case JUMP_IF_NULLISH -> {
                    int target = code[pc++];
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "isNullish", "(Ljava/lang/Object;)Z", false);
                    mv.visitJumpInsn(Opcodes.IFNE, labels[target]);
                }
                case JUMP_IF_NON_NULLISH -> {
                    int target = code[pc++];
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "isNullish", "(Ljava/lang/Object;)Z", false);
                    mv.visitJumpInsn(Opcodes.IFEQ, labels[target]);
                }
                case JUMP_IF_UNDEFINED -> {
                    int target = code[pc++];
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "isUndefined", "(Ljava/lang/Object;)Z", false);
                    mv.visitJumpInsn(Opcodes.IFNE, labels[target]);
                }
                case CALL -> {
                    int argc = code[pc++];
                    emitArgsArray(mv, argc);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 6);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "callValue",
                            "(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case CALL_METHOD -> {
                    String name = program.string(code[pc++]);
                    int argc = code[pc++];
                    emitArgsArray(mv, argc);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitLdcInsn(name);
                    mv.visitVarInsn(Opcodes.ALOAD, 6);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "callMethod",
                            "(Ljava/lang/Object;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case CALL_SPREAD -> {
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ASTORE, 7);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 7);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "listToArray",
                            "(Ljava/lang/Object;)[Ljava/lang/Object;", false);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "callValue",
                            "(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case CALL_METHOD_SPREAD -> {
                    String name = program.string(code[pc++]);
                    mv.visitVarInsn(Opcodes.ASTORE, 5);
                    mv.visitVarInsn(Opcodes.ASTORE, 7);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 7);
                    mv.visitLdcInsn(name);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 5);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "listToArray",
                            "(Ljava/lang/Object;)[Ljava/lang/Object;", false);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "callMethod",
                            "(Ljava/lang/Object;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;", false);
                }
                case RETURN -> { mv.visitInsn(Opcodes.ARETURN); terminated = true; }
                case MAKE_CLOSURE -> {
                    int index = code[pc++];
                    mv.visitTypeInsn(Opcodes.NEW, CLOSURE);
                    mv.visitInsn(Opcodes.DUP);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    pushInt(mv, index);
                    mv.visitVarInsn(Opcodes.ALOAD, 1);
                    mv.visitMethodInsn(Opcodes.INVOKESPECIAL, CLOSURE, "<init>", "(L" + RUNTIME + ";IL" + FRAME + ";)V", false);
                    mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Object");
                }
                case IMPORT -> {
                    String id = program.string(code[pc++]);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitLdcInsn(id);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "importValue", "(Ljava/lang/String;)Ljava/lang/Object;", false);
                }
                case EXPORT -> {
                    String name = program.string(code[pc++]);
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ALOAD, 3);
                    mv.visitLdcInsn(name);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "exportValue", "(Ljava/util/Map;Ljava/lang/String;Ljava/lang/Object;)V", false);
                }
                case EXPORT_DEFAULT -> {
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ALOAD, 3);
                    mv.visitLdcInsn("default");
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "exportValue", "(Ljava/util/Map;Ljava/lang/String;Ljava/lang/Object;)V", false);
                }
                case REST_OBJECT -> {
                    int count = code[pc++];
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    pushInt(mv, count);
                    mv.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/String");
                    for (int i = 0; i < count; i++) {
                        String key = program.string(code[pc++]);
                        mv.visitInsn(Opcodes.DUP);
                        pushInt(mv, i);
                        mv.visitLdcInsn(key);
                        mv.visitInsn(Opcodes.AASTORE);
                    }
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "restObject", "(Ljava/lang/Object;[Ljava/lang/String;)Ljava/lang/Object;", false);
                }
                case REST_ARRAY -> {
                    int start = code[pc++];
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    pushInt(mv, start);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "restArray", "(Ljava/lang/Object;I)Ljava/lang/Object;", false);
                }
                case THROW -> {
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, RUNTIME, "throwScript", "(Ljava/lang/Object;)Ljava/lang/RuntimeException;", false);
                    mv.visitInsn(Opcodes.ATHROW);
                    terminated = true;
                }
                case GET_GLOBAL -> {
                    String name = program.string(code[pc++]);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitLdcInsn(name);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "getGlobal", "(Ljava/lang/String;)Ljava/lang/Object;", false);
                }
                case DELETE_PROP -> {
                    String key = program.string(code[pc++]);
                    mv.visitVarInsn(Opcodes.ASTORE, 4);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitLdcInsn(key);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "deleteProperty", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;", false);
                }
                case REST_ARGS -> {
                    int start = code[pc++];
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.ALOAD, 2);
                    pushInt(mv, start);
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, RUNTIME, "restArgs", "([Ljava/lang/Object;I)Ljava/lang/Object;", false);
                }
                case TRY_BEGIN -> pc++; // Exception region metadata is emitted before the method body.
                case TRY_END -> { }
                default -> throw new IllegalArgumentException("Unknown compiled opcode " + opcode + " in " + function.name());
            }
            if (terminated) {
                // The compiler still emits a trailing return after some terminators; labels remain valid.
            }
        }
        if (!terminated) {
            mv.visitInsn(Opcodes.ACONST_NULL);
            mv.visitInsn(Opcodes.ARETURN);
        }
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }

    private static void emitLocals(MethodVisitor mv, int depth) {
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        for (int i = 0; i < depth; i++) {
            mv.visitFieldInsn(Opcodes.GETFIELD, FRAME, "parent", "L" + FRAME + ";");
        }
        mv.visitFieldInsn(Opcodes.GETFIELD, FRAME, "locals", "[Ljava/lang/Object;");
    }

    private static void emitArgsArray(MethodVisitor mv, int argc) {
        pushInt(mv, argc);
        mv.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
        mv.visitVarInsn(Opcodes.ASTORE, 6);
        for (int i = argc - 1; i >= 0; i--) {
            mv.visitVarInsn(Opcodes.ASTORE, 4);
            mv.visitVarInsn(Opcodes.ALOAD, 6);
            pushInt(mv, i);
            mv.visitVarInsn(Opcodes.ALOAD, 4);
            mv.visitInsn(Opcodes.AASTORE);
        }
    }

    private static void pushInt(MethodVisitor mv, int value) {
        if (value >= -1 && value <= 5) {
            mv.visitInsn(Opcodes.ICONST_0 + value);
        } else if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
            mv.visitIntInsn(Opcodes.BIPUSH, value);
        } else if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) {
            mv.visitIntInsn(Opcodes.SIPUSH, value);
        } else {
            mv.visitLdcInsn(value);
        }
    }
}
