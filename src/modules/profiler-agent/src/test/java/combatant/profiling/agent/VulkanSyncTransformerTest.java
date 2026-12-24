/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

class VulkanSyncTransformerTest {
    @Test void nativeSubmissionAndResultArePreservedWithoutLoadingVulkan() {
        String descriptor = "(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkSubmitInfo2$Buffer;J)I";
        ClassNode tree = new ClassNode(ASM9);
        tree.version = V17;
        tree.name = "combatant/client/profilertest/SubmitFixture";
        tree.superName = "java/lang/Object";
        tree.access = ACC_PUBLIC;
        MethodNode method = new MethodNode(ACC_PUBLIC | ACC_STATIC, "submit", descriptor, null, null);
        tree.methods.add(method);
        method.maxLocals = 4;
        method.instructions.add(new VarInsnNode(ALOAD, 0));
        method.instructions.add(new VarInsnNode(ALOAD, 1));
        method.instructions.add(new VarInsnNode(LLOAD, 2));
        var nativeCall = new MethodInsnNode(INVOKESTATIC, "org/lwjgl/vulkan/KHRSynchronization2", "vkQueueSubmit2KHR", descriptor, false);
        method.instructions.add(nativeCall);
        method.instructions.add(new InsnNode(IRETURN));
        assertEquals(1, VulkanSyncTransformer.instrument(tree));
        var calls = Arrays.stream(method.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
                .map(MethodInsnNode.class::cast).toList();
        assertEquals(4, calls.size());
        assertEquals("begin", calls.get(0).name);
        assertEquals("nanoTime", calls.get(1).name);
        assertSame(nativeCall, calls.get(2));
        assertEquals("submitted", calls.get(3).name);
        assertEquals("(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkSubmitInfo2$Buffer;JILjava/lang/Object;IJJ)V", calls.get(3).desc);
        assertEquals(DUP, nativeCall.getNext().getOpcode());
        assertEquals(IRETURN, method.instructions.getLast().getOpcode());
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        tree.accept(writer);
        assertTrue(writer.toByteArray().length > 0);
    }
    @Test void commandRecordingHooksPreserveActualMinecraftDescriptors() {
        String vk = "Lorg/lwjgl/vulkan/", device = vk + "VkDevice;", commands = vk + "VkCommandBuffer;";
        String alloc = vk + "VkAllocationCallbacks;", pointer = "Lorg/lwjgl/PointerBuffer;";
        String poolInfo = vk + "VkCommandPoolCreateInfo;", bufferInfo = vk + "VkCommandBufferAllocateInfo;";
        String beginInfo = vk + "VkCommandBufferBeginInfo;";
        record Site(String nativeName, String nativeDesc, String hook, String hookDesc) {}
        var sites = java.util.List.of(
                new Site("vkCreateCommandPool", "("+device+poolInfo+alloc+"Ljava/nio/LongBuffer;)I", "poolCreated", "("+device+poolInfo+"Ljava/nio/LongBuffer;I)V"),
                new Site("vkAllocateCommandBuffers", "("+device+bufferInfo+pointer+")I", "buffersAllocated", "("+device+bufferInfo+pointer+"I)V"),
                new Site("vkBeginCommandBuffer", "("+commands+beginInfo+")I", "recordingBegan", "("+commands+beginInfo+"I)V"),
                new Site("vkEndCommandBuffer", "("+commands+")I", "recordingEnded", "("+commands+"I)V"),
                new Site("vkResetCommandBuffer", "("+commands+"I)I", "recordingReset", "("+commands+"I)V"),
                new Site("vkFreeCommandBuffers", "("+device+"J"+pointer+")V", "buffersFreed", "("+device+"J"+pointer+")V"),
                new Site("vkResetCommandPool", "("+device+"JI)I", "poolReset", "("+device+"JI)V"),
                new Site("vkDestroyCommandPool", "("+device+"J"+alloc+")V", "poolDestroyed", "("+device+"J)V"));
        for (Site site : sites) {
            var tree = new ClassNode(ASM9);
            tree.version = V17; tree.name = "combatant/client/profilertest/RecordingFixture";
            tree.superName = "java/lang/Object"; tree.access = ACC_PUBLIC;
            var m = new MethodNode(ACC_PUBLIC | ACC_STATIC, "call", site.nativeDesc, null, null);
            tree.methods.add(m);
            int slot = 0;
            for (var argument : org.objectweb.asm.Type.getArgumentTypes(site.nativeDesc)) {
                m.instructions.add(new VarInsnNode(argument.getOpcode(ILOAD), slot));
                slot += argument.getSize();
            }
            m.maxLocals = slot;
            m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/vulkan/VK12", site.nativeName, site.nativeDesc, false));
            m.instructions.add(new InsnNode(org.objectweb.asm.Type.getReturnType(site.nativeDesc).getOpcode(IRETURN)));
            assertEquals(1, VulkanSyncTransformer.instrument(tree), site.nativeName);
            var calls = Arrays.stream(m.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
                    .map(MethodInsnNode.class::cast).toList();
            assertEquals(2, calls.size());
            assertEquals("combatant/client/profiling/VulkanRecordingQueries", calls.getLast().owner);
            assertEquals(site.hook, calls.getLast().name);
            assertEquals(site.hookDesc, calls.getLast().desc);
            var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            tree.accept(writer);
            assertTrue(writer.toByteArray().length > 0);
        }
    }

}
