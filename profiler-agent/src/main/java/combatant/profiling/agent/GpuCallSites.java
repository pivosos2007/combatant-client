/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

final class GpuCallSites {
    private static final String BRIDGE = "combatant/profiling/agent/TraceBridge";
    private static final String VK_COMMAND_BUFFER = "Lorg/lwjgl/vulkan/VkCommandBuffer;";

    static boolean eligible(String owner) {
        return owner != null && !owner.contains("/profiling/") && !owner.contains("/ProfilerCommand")
                && (owner.startsWith("com/mojang/renderpearl/") || owner.startsWith("com/mojang/blaze3d/")
                || owner.startsWith("net/minecraft/client/") || owner.startsWith("combatant/client/")
                || owner.startsWith("net/caffeinemc/mods/sodium/") || owner.startsWith("net/irisshaders/iris/"));
    }

    static boolean drawMethod(String name) {
        return name.startsWith("draw") || name.startsWith("multiDraw");
    }

    static boolean cpuBoundary(String owner, String name, String descriptor) {
        if (owner.startsWith("com/mojang/renderpearl/")) {
            return name.equals("submit") || name.equals("present") || name.equals("acquireNextTexture")
                    || name.equals("awaitCompletion") || name.equals("awaitSubmit") || name.equals("awaitSubmitCompletion")
                    || name.equals("waitIdle") || name.equals("presentTexture")
                    || name.equals("createRenderPass") || name.equals("submitRenderPass")
                    || name.equals("pushDescriptors") || name.equals("setPipeline")
                    || (owner.endsWith("VulkanQueue$Submission") && name.equals("close"));
        }
        return owner.equals("combatant/client/render/engine/core/CombatantRenderSystem")
                && name.equals("onFramePresented") && descriptor.equals("()V");
    }

    private static String canonical(String name) {
        return name.startsWith("ngl") || name.startsWith("nvk") ? name.substring(1) : name;
    }

    private static boolean gl(MethodInsnNode call) { return call.owner.startsWith("org/lwjgl/opengl/"); }
    private static boolean vk(MethodInsnNode call) { return call.owner.startsWith("org/lwjgl/vulkan/"); }

    private static boolean work(MethodInsnNode call) {
        String name = canonical(call.name);
        if (gl(call)) {
            return ((name.startsWith("glDraw") && !name.startsWith("glDrawBuffer")) || name.startsWith("glMultiDraw")
                    || name.startsWith("glDispatchCompute") || name.equals("glClear") || name.startsWith("glClearBuffer")
                    || name.startsWith("glClearNamedFramebuffer") || name.startsWith("glClearTex")
                    || name.startsWith("glBlit") || name.startsWith("glCopyImage") || name.startsWith("glCopyTex")
                    || name.startsWith("glCopyBuffer") || name.startsWith("glCopyNamedBuffer")
                    || name.startsWith("glTexSubImage") || name.startsWith("glTextureSubImage")
                    || name.startsWith("glBufferSubData") || name.startsWith("glNamedBufferSubData")
                    || name.startsWith("glMemoryBarrier"));
        }
        return vk(call) && call.desc.startsWith("(" + VK_COMMAND_BUFFER)
                && (name.startsWith("vkCmdDraw") || name.startsWith("vkCmdDispatch") || name.startsWith("vkCmdCopy")
                || name.startsWith("vkCmdClear") || name.startsWith("vkCmdBlit") || name.startsWith("vkCmdResolve")
                || name.startsWith("vkCmdPipelineBarrier") || name.startsWith("vkCmdBeginRendering")
                || name.startsWith("vkCmdEndRendering") || name.startsWith("vkCmdBeginRenderPass")
                || name.startsWith("vkCmdEndRenderPass") || name.startsWith("vkCmdNextSubpass"));
    }

    private static boolean cpuWait(MethodInsnNode call) {
        String name = canonical(call.name);
        if (gl(call)) return name.equals("glFinish") || name.equals("glFlush") || name.equals("glClientWaitSync")
                || name.equals("glWaitSync") || name.startsWith("glGetQueryObject") || name.startsWith("glMapBuffer")
                || name.startsWith("glMapNamedBuffer") || name.startsWith("glGetBufferSubData") || name.startsWith("glReadPixels");
        return vk(call) && (name.startsWith("vkQueueSubmit") || name.startsWith("vkWaitForFences")
                || name.startsWith("vkWaitSemaphores") || name.equals("vkQueueWaitIdle") || name.equals("vkDeviceWaitIdle")
                || name.startsWith("vkAcquireNextImage") || name.startsWith("vkQueuePresent") || name.equals("vkGetQueryPoolResults"));
    }

    private static boolean binding(MethodInsnNode call) {
        String name = canonical(call.name);
        return (gl(call) && (name.equals("glUseProgram") || name.equals("glBindProgramPipeline")) && call.desc.equals("(I)V"))
                || (vk(call) && name.equals("vkCmdBindPipeline") && call.desc.equals("(" + VK_COMMAND_BUFFER + "IJ)V"));
    }

    record Counts(int work, int bindings) {}

    static Counts instrument(ClassNode owner, long generation) {
        int sites = 0, bindings = 0;
        for (MethodNode method : owner.methods) {
            if (method.name.equals("<init>") || method.name.equals("<clinit>")
                    || (method.access & (ACC_NATIVE | ACC_ABSTRACT)) != 0) continue;
            int line = -1, callIndex = 0;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof LineNumberNode number) { line = number.line; continue; }
                if (!(instruction instanceof MethodInsnNode call) || call.getOpcode() != INVOKESTATIC) continue;
                callIndex++;
                if (binding(call)) {
                    weaveBinding(method, call, generation);
                    bindings++;
                } else if (work(call) || cpuWait(call)) {
                    boolean submitResult = owner.name.equals("com/mojang/renderpearl/backend/vulkan/VulkanQueue$Submission")
                            && method.name.equals("close") && method.desc.equals("()V")
                            && canonical(call.name).equals("vkQueueSubmit2KHR")
                            && call.desc.equals("(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkSubmitInfo2$Buffer;J)I");
                    weaveWork(method, call, generation, knownGraphicsOwner(owner.name), work(call), owner.name.replace('/', '.') + "#" + method.name + method.desc + ":" + line + "@" + callIndex, submitResult);
                    sites++;
                }
            }
        }
        return new Counts(sites, bindings);
    }

    private static boolean knownGraphicsOwner(String owner) {
        return owner.equals("com/mojang/renderpearl/backend/vulkan/VulkanRenderPass")
                || owner.equals("com/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder")
                || owner.equals("combatant/client/render/engine/rhi/backend/vulkan/VulkanAdvancedShaderBackend")
                || owner.equals("combatant/client/render/engine/rhi/backend/vulkan/VulkanStorageBuffer");
    }

    private static int[] spill(MethodNode method, Type[] args, InsnList before) {
        int[] slots = new int[args.length];
        for (int i = args.length - 1; i >= 0; i--) {
            slots[i] = method.maxLocals;
            method.maxLocals += args[i].getSize();
            before.add(new VarInsnNode(args[i].getOpcode(ISTORE), slots[i]));
        }
        return slots;
    }

    private static void reload(InsnList list, Type[] args, int[] slots) {
        for (int i = 0; i < args.length; i++) list.add(new VarInsnNode(args[i].getOpcode(ILOAD), slots[i]));
    }

    private static MethodInsnNode hook(String name, String descriptor) {
        return new MethodInsnNode(INVOKESTATIC, BRIDGE, name, descriptor, false);
    }

    private static void weaveBinding(MethodNode method, MethodInsnNode call, long generation) {
        Type[] args = Type.getArgumentTypes(call.desc);
        InsnList before = new InsnList();
        int[] slots = spill(method, args, before);
        reload(before, args, slots);
        method.instructions.insertBefore(call, before);
        InsnList after = new InsnList();
        after.add(new LdcInsnNode(generation));
        after.add(new LdcInsnNode(canonical(call.name)));
        if (vk(call)) {
            after.add(new VarInsnNode(ALOAD, slots[0]));
            after.add(new VarInsnNode(ILOAD, slots[1]));
            after.add(new VarInsnNode(LLOAD, slots[2]));
        } else {
            after.add(new InsnNode(ACONST_NULL)); after.add(new InsnNode(ICONST_0));
            after.add(new VarInsnNode(ILOAD, slots[0])); after.add(new InsnNode(I2L));
        }
        after.add(hook("gpuBinding", "(JLjava/lang/String;Ljava/lang/Object;IJ)V"));
        method.instructions.insert(call, after);
    }

    private static void weaveWork(MethodNode method, MethodInsnNode call, long generation, boolean graphicsQueue, boolean timestamp, String site, boolean submitResult) {
        Type[] args = Type.getArgumentTypes(call.desc);
        InsnList before = new InsnList();
        int[] slots = spill(method, args, before);
        int token = method.maxLocals++, error = method.maxLocals++;
        LabelNode inactive = new LabelNode(), reloadArgs = new LabelNode();
        before.add(new LdcInsnNode(generation));
        before.add(hook("gpuEnabled", "(J)Z"));
        before.add(new JumpInsnNode(IFEQ, inactive));
        before.add(new LdcInsnNode(generation)); before.add(new LdcInsnNode(site));
        before.add(new LdcInsnNode(call.owner.replace('/', '.') + "." + call.name + call.desc));
        if (timestamp && vk(call)) before.add(new VarInsnNode(ALOAD, slots[0])); else before.add(new InsnNode(ACONST_NULL));
        int integers = 0;
        for (Type arg : args) if (arg.getSort() == Type.INT) integers++;
        before.add(new LdcInsnNode(integers)); before.add(new IntInsnNode(NEWARRAY, T_INT));
        int index = 0;
        for (int i = 0; i < args.length; i++) {
            if (args[i].getSort() != Type.INT) continue;
            before.add(new InsnNode(DUP)); before.add(new LdcInsnNode(index++));
            before.add(new VarInsnNode(ILOAD, slots[i])); before.add(new InsnNode(IASTORE));
        }
        before.add(new InsnNode(graphicsQueue ? ICONST_1 : ICONST_0));
        before.add(new InsnNode(timestamp ? ICONST_1 : ICONST_0));
        before.add(hook("gpuEnter", "(JLjava/lang/String;Ljava/lang/String;Ljava/lang/Object;[IZZ)Ljava/lang/Object;"));
        before.add(new VarInsnNode(ASTORE, token));
        before.add(new JumpInsnNode(GOTO, reloadArgs));
        before.add(inactive); before.add(new InsnNode(ACONST_NULL)); before.add(new VarInsnNode(ASTORE, token));
        before.add(reloadArgs);
        reload(before, args, slots);
        LabelNode start = new LabelNode(), end = new LabelNode(), handler = new LabelNode(), done = new LabelNode();
        before.add(start);
        method.instructions.insertBefore(call, before);
        InsnList after = new InsnList();
        after.add(end);
        after.add(new VarInsnNode(ALOAD, token)); after.add(new InsnNode(ICONST_0));
        after.add(hook("gpuExit", "(Ljava/lang/Object;Z)V")); after.add(new JumpInsnNode(GOTO, done));
        after.add(handler); after.add(new VarInsnNode(ASTORE, error));
        after.add(new VarInsnNode(ALOAD, token)); after.add(new InsnNode(ICONST_1));
        after.add(hook("gpuExit", "(Ljava/lang/Object;Z)V"));
        after.add(new VarInsnNode(ALOAD, error)); after.add(new InsnNode(ATHROW)); after.add(done);
        if (submitResult) {
            int result = method.maxLocals++;
            after.add(new InsnNode(DUP)); after.add(new VarInsnNode(ISTORE, result));
            after.add(new LdcInsnNode(generation)); after.add(new VarInsnNode(ALOAD, 0));
            after.add(new VarInsnNode(ALOAD, 0));
            after.add(new FieldInsnNode(GETFIELD, "com/mojang/renderpearl/backend/vulkan/VulkanQueue$Submission",
                    "this$0", "Lcom/mojang/renderpearl/backend/vulkan/VulkanQueue;"));
            after.add(new VarInsnNode(ILOAD, result));
            after.add(hook("gpuSubmitResult", "(JLjava/lang/Object;Ljava/lang/Object;I)V"));
        }
        method.instructions.insert(call, after);
        // Catch the native invocation before surrounding handlers; rethrow inside their original protected range.
        method.tryCatchBlocks.add(0, new TryCatchBlockNode(start, end, handler, null));
    }
}
