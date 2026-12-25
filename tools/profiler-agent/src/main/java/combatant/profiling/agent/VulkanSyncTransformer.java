/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

final class VulkanSyncTransformer implements ClassFileTransformer {
    private static final String HOOK = "combatant/client/profiling/VulkanSyncHooks";
    private static final String RECORDING_HOOK = "combatant/client/profiling/VulkanRecordingQueries";
    private static final String VK = "Lorg/lwjgl/vulkan/";
    private static final String DEVICE = VK + "VkDevice;", QUEUE = VK + "VkQueue;";
    private static final String COMMAND = VK + "VkCommandBuffer;", POINTER = "Lorg/lwjgl/PointerBuffer;";
    private static final String POOL_CREATE = VK + "VkCommandPoolCreateInfo;", BUFFER_ALLOC = VK + "VkCommandBufferAllocateInfo;", BUFFER_BEGIN = VK + "VkCommandBufferBeginInfo;";
    private static final String ALLOC = VK + "VkAllocationCallbacks;";
    private static final String CREATE = VK + "VkSemaphoreCreateInfo;";
    private static final String SUBMIT = VK + "VkSubmitInfo2$Buffer;";
    private static final String PRESENT = VK + "VkPresentInfoKHR;";
    private static final String WAIT = VK + "VkSemaphoreWaitInfo;", SIGNAL = VK + "VkSemaphoreSignalInfo;";
    private static final byte[] VULKAN_REFERENCE = "org/lwjgl/vulkan/".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final String RP_DEVICE = "com/mojang/renderpearl/backend/vulkan/VulkanDevice";
    private static final String BUILDER = "com/mojang/renderpearl/backend/vulkan/VulkanQueue$Submission";
    private static final String BUILDER_QUEUE = "com/mojang/renderpearl/backend/vulkan/VulkanQueue";
    private record Site(String hook, String descriptor, int[] args, boolean timed) {}

    private static Site site(MethodInsnNode c) {
        if (c.getOpcode() != INVOKESTATIC || !c.owner.startsWith("org/lwjgl/vulkan/")) return null;
        return switch (c.name) {
            case "vkCreateCommandPool" -> exact(c, "("+DEVICE+POOL_CREATE+ALLOC+"Ljava/nio/LongBuffer;)I",
                    new Site("poolCreated", "("+DEVICE+POOL_CREATE+"Ljava/nio/LongBuffer;I)V", new int[]{0,1,3}, false));
            case "vkAllocateCommandBuffers" -> exact(c, "("+DEVICE+BUFFER_ALLOC+POINTER+")I",
                    new Site("buffersAllocated", "("+DEVICE+BUFFER_ALLOC+POINTER+"I)V", new int[]{0,1,2}, false));
            case "vkBeginCommandBuffer" -> exact(c, "("+COMMAND+BUFFER_BEGIN+")I",
                    new Site("recordingBegan", "("+COMMAND+BUFFER_BEGIN+"I)V", new int[]{0,1}, false));
            case "vkEndCommandBuffer" -> exact(c, "("+COMMAND+")I",
                    new Site("recordingEnded", "("+COMMAND+"I)V", new int[]{0}, false));
            case "vkResetCommandBuffer" -> exact(c, "("+COMMAND+"I)I",
                    new Site("recordingReset", "("+COMMAND+"I)V", new int[]{0}, false));
            case "vkFreeCommandBuffers" -> c.desc.equals("("+DEVICE+"J"+COMMAND+")V")
                    ? new Site("bufferFreed", c.desc, new int[]{0,1,2}, false)
                    : exact(c, "("+DEVICE+"J"+POINTER+")V", new Site("buffersFreed", c.desc, new int[]{0,1,2}, false));
            case "vkResetCommandPool" -> exact(c, "("+DEVICE+"JI)I",
                    new Site("poolReset", "("+DEVICE+"JI)V", new int[]{0,1}, false));
            case "vkDestroyCommandPool" -> exact(c, "("+DEVICE+"J"+ALLOC+")V",
                    new Site("poolDestroyed", "("+DEVICE+"J)V", new int[]{0,1}, false));
            case "vkGetDeviceQueue" -> exact(c, "("+DEVICE+"IILorg/lwjgl/PointerBuffer;)V",
                    new Site("queueRetrieved", "("+DEVICE+"IILorg/lwjgl/PointerBuffer;)V", new int[]{0,1,2,3}, false));
            case "vkCreateSemaphore" -> exact(c, "("+DEVICE+CREATE+ALLOC+"Ljava/nio/LongBuffer;)I",
                    new Site("created", "("+DEVICE+CREATE+"Ljava/nio/LongBuffer;I)V", new int[]{0,1,3}, false));
            case "vkDestroySemaphore" -> exact(c, "("+DEVICE+"J"+ALLOC+")V", new Site("destroyed", "("+DEVICE+"J)V", new int[]{0,1}, false));
            case "vkDestroyDevice" -> exact(c, "("+DEVICE+ALLOC+")V", new Site("deviceDestroyed", "("+DEVICE+")V", new int[]{0}, false));
            case "vkQueueSubmit2", "vkQueueSubmit2KHR" -> exact(c, "("+QUEUE+SUBMIT+"J)I",
                    new Site("submitted", "("+QUEUE+SUBMIT+"JILjava/lang/Object;IJJ)V", new int[]{0,1,2}, true));
            case "vkAcquireNextImageKHR" -> exact(c, "("+DEVICE+"JJJJLjava/nio/IntBuffer;)I",
                    new Site("acquired", "("+DEVICE+"JJJLjava/nio/IntBuffer;IJJ)V", new int[]{0,1,3,4,5}, true));
            case "vkQueuePresentKHR" -> exact(c, "("+QUEUE+PRESENT+")I", new Site("presented", "("+QUEUE+PRESENT+"IJJ)V", new int[]{0,1}, true));
            case "vkWaitSemaphores", "vkWaitSemaphoresKHR" -> exact(c, "("+DEVICE+WAIT+"J)I", new Site("hostWait", "("+DEVICE+WAIT+"IJJ)V", new int[]{0,1}, true));
            case "vkSignalSemaphore", "vkSignalSemaphoreKHR" -> exact(c, "("+DEVICE+SIGNAL+")I", new Site("hostSignal", "("+DEVICE+SIGNAL+"IJJ)V", new int[]{0,1}, true));
            default -> null;
        };
    }
    private static boolean recordingSite(Site site) {
        return switch (site.hook) {
            case "poolCreated", "buffersAllocated", "recordingBegan", "recordingEnded", "recordingReset",
                    "bufferFreed", "buffersFreed", "poolReset", "poolDestroyed" -> true;
            default -> false;
        };
    }
    private static boolean unsupportedRecording(MethodInsnNode c) {
        if (c.getOpcode() != INVOKESTATIC || !c.owner.startsWith("org/lwjgl/vulkan/")) return false;
        String n = c.name.startsWith("nvk") ? c.name.substring(1) : c.name;
        return n.equals("vkCreateCommandPool") || n.equals("vkAllocateCommandBuffers") || n.equals("vkBeginCommandBuffer")
                || n.equals("vkEndCommandBuffer") || n.equals("vkResetCommandBuffer") || n.equals("vkFreeCommandBuffers")
                || n.equals("vkResetCommandPool") || n.equals("vkDestroyCommandPool") || n.equals("vkDestroyDevice")
                || n.startsWith("vkQueueSubmit");
    }
    private static boolean unsupported(MethodInsnNode c) {
        if (c.getOpcode() != INVOKESTATIC || !c.owner.startsWith("org/lwjgl/vulkan/")) return false;
        String n = c.name.startsWith("nvk") ? c.name.substring(1) : c.name;
        return n.startsWith("vkImportSemaphore") || n.startsWith("vkGetSemaphoreFd")
                || n.startsWith("vkGetSemaphoreWin32Handle") || n.startsWith("vkGetSemaphoreZirconHandle")
                || n.startsWith("vkQueueSubmit") || n.startsWith("vkQueueBindSparse") || n.startsWith("vkAcquireNextImage")
                || n.startsWith("vkQueuePresent") || n.startsWith("vkCreateSemaphore") || n.startsWith("vkDestroySemaphore")
                || n.startsWith("vkSignalSemaphore") || n.startsWith("vkWaitSemaphores") || n.equals("vkDestroyDevice");
    }
    private static Site exact(MethodInsnNode c, String descriptor, Site site) { return descriptor.equals(c.desc) ? site : null; }
    @Override public byte[] transform(Module module, ClassLoader loader, String owner, Class<?> redefining,
                                     ProtectionDomain domain, byte[] bytes) {
        if (loader == null || !GpuCallSites.eligible(owner) || (!RP_DEVICE.equals(owner) && !hasVulkanReference(bytes))) return null;
        try {
            var reader = new ClassReader(bytes);
            var tree = new ClassNode(ASM9);
            reader.accept(tree, 0);
            if (instrument(tree) == 0) return null;
            var writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            tree.accept(writer);
            return writer.toByteArray();
        } catch (RuntimeException | LinkageError failure) {
            System.err.println("Combatant Vulkan sync hooks unavailable for " + owner + ": " + failure);
            return null;
        }
    }
    private static boolean hasVulkanReference(byte[] bytes) {
        for (int i = 0; i <= bytes.length - VULKAN_REFERENCE.length; i++) {
            if (bytes[i] != VULKAN_REFERENCE[0]) continue;
            int j = 1;
            while (j < VULKAN_REFERENCE.length && bytes[i + j] == VULKAN_REFERENCE[j]) j++;
            if (j == VULKAN_REFERENCE.length) return true;
        }
        return false;
    }

    static int instrument(ClassNode tree) {
        int count = 0;
        for (MethodNode m : tree.methods) for (AbstractInsnNode insn : m.instructions.toArray()) {
            if (tree.name.equals(RP_DEVICE) && m.name.equals("<init>") && insn.getOpcode() == RETURN) {
                InsnList register = new InsnList();
                register.add(new VarInsnNode(ALOAD, 0));
                register.add(new MethodInsnNode(INVOKESTATIC, HOOK, "registeredDevice", "(L"+RP_DEVICE+";)V", false));
                m.instructions.insertBefore(insn, register);
                count++;
            }
            if (!(insn instanceof MethodInsnNode call)) continue;
            Site site = site(call);
            if (site == null) {
                if (unsupportedRecording(call)) {
                    m.instructions.insertBefore(call, new MethodInsnNode(INVOKESTATIC, RECORDING_HOOK, "unsupported", "()V", false));
                    count++;
                }
                if (unsupported(call)) {
                    m.instructions.insertBefore(call, new MethodInsnNode(INVOKESTATIC, HOOK, "unsupported", "()V", false));
                    count++;
                }
                continue;
            }
            Type[] args = Type.getArgumentTypes(call.desc);
            int[] slots = new int[args.length];
            InsnList before = new InsnList();
            for (int i = args.length - 1; i >= 0; i--) {
                slots[i] = m.maxLocals; m.maxLocals += args[i].getSize();
                before.add(new VarInsnNode(args[i].getOpcode(ISTORE), slots[i]));
            }
            if (site.hook.equals("deviceDestroyed")) {
                before.add(new VarInsnNode(ALOAD, slots[0]));
                before.add(new MethodInsnNode(INVOKESTATIC, RECORDING_HOOK, "beforeDeviceDestroyed", "("+DEVICE+")V", false));
            }
            int capture = -1, start = -1;
            if (site.timed) {
                capture = m.maxLocals; m.maxLocals += 2;
                start = m.maxLocals; m.maxLocals += 2;
                before.add(new MethodInsnNode(INVOKESTATIC, HOOK, "begin", "()J", false));
                before.add(new VarInsnNode(LSTORE, capture));
                before.add(new MethodInsnNode(INVOKESTATIC, "java/lang/System", "nanoTime", "()J", false));
                before.add(new VarInsnNode(LSTORE, start));
            }
            for (int i = 0; i < args.length; i++) before.add(new VarInsnNode(args[i].getOpcode(ILOAD), slots[i]));
            m.instructions.insertBefore(call, before);
            InsnList after = new InsnList();
            int result = -1;
            if (Type.getReturnType(call.desc).getSort() == Type.INT) {
                result = m.maxLocals++;
                after.add(new InsnNode(DUP)); after.add(new VarInsnNode(ISTORE, result));
            }
            for (int i : site.args) after.add(new VarInsnNode(args[i].getOpcode(ILOAD), slots[i]));
            if (result >= 0) after.add(new VarInsnNode(ILOAD, result));
            if (site.hook.equals("submitted")) {
                if (tree.name.equals(BUILDER) && m.name.equals("close") && m.desc.equals("()V")) {
                    after.add(new VarInsnNode(ALOAD, 0));
                    after.add(new VarInsnNode(ALOAD, 0));
                    after.add(new FieldInsnNode(GETFIELD, BUILDER, "this$0", "L"+BUILDER_QUEUE+";"));
                    after.add(new MethodInsnNode(INVOKEVIRTUAL, BUILDER_QUEUE, "queueFamilyIndex", "()I", false));
                } else { after.add(new InsnNode(ACONST_NULL)); after.add(new InsnNode(ICONST_M1)); }
            }
            if (site.timed) { after.add(new VarInsnNode(LLOAD, capture)); after.add(new VarInsnNode(LLOAD, start)); }
            after.add(new MethodInsnNode(INVOKESTATIC, recordingSite(site) ? RECORDING_HOOK : HOOK, site.hook, site.descriptor, false));
            m.instructions.insert(call, after);
            count++;
        }
        return count;
    }
}
