/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import combatant.client.mixininterface.IGlBackendInfo;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.EXTCalibratedTimestamps;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCalibratedTimestampInfoEXT;

/** Device-clock anchor sampled on the GPU owner thread outside individual command regions. */
record GpuClockCalibration(long gpuTicks, long cpuNanos, long sampleUncertaintyNanos, String source) {
    static GpuClockCalibration sample(GpuDeviceBackend backend) {
        if (backend instanceof IGlBackendInfo) {
            long before = System.nanoTime();
            long ticks = GL33C.glGetInteger64(GL33C.GL_TIMESTAMP);
            long after = System.nanoTime();
            return anchor(ticks, before, after, 0, "GL_TIMESTAMP");
        }
        if (backend instanceof VulkanDevice vk
                && vk.vkDevice().getCapabilities().VK_EXT_calibrated_timestamps) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var infos = VkCalibratedTimestampInfoEXT.calloc(1, stack);
                infos.get(0).sType$Default().timeDomain(EXTCalibratedTimestamps.VK_TIME_DOMAIN_DEVICE_EXT);
                var ticks = stack.callocLong(1);
                var deviation = stack.callocLong(1);
                long before = System.nanoTime();
                int result = EXTCalibratedTimestamps.vkGetCalibratedTimestampsEXT(vk.vkDevice(), infos, ticks, deviation);
                long after = System.nanoTime();
                if (result != VK12.VK_SUCCESS) return null;
                return anchor(ticks.get(0), before, after, deviation.get(0), "VK_EXT_calibrated_timestamps/device");
            }
        }
        return null;
    }

    private static GpuClockCalibration anchor(long ticks, long before, long after, long deviation, String source) {
        long latency = after - before;
        if (latency < 0 || deviation < 0 || deviation > Long.MAX_VALUE - latency) return null;
        return new GpuClockCalibration(ticks, before + latency / 2, latency - latency / 2 + deviation, source);
    }

    // Relative conversion avoids losing low bits of a large absolute device timestamp in double arithmetic.
    Long estimate(long ticks, int validBits, double period, long resolvedAt) {
        long elapsed = resolvedAt - cpuNanos;
        double halfWrap = Math.scalb(period, validBits - 1);
        if (elapsed < 0 || elapsed + (double) sampleUncertaintyNanos >= halfWrap) return null;
        long delta = relativeTicks(ticks, gpuTicks, validBits);
        double offset = delta * period;
        if (!Double.isFinite(offset) || Math.abs(offset) >= Long.MAX_VALUE) return null;
        // A result outside the bracket formed by the anchor and observation is not a valid single-anchor mapping.
        if (offset < -sampleUncertaintyNanos || offset > elapsed + (double) sampleUncertaintyNanos) return null;
        return cpuNanos + Math.round(offset);
    }

    private static long relativeTicks(long ticks, long reference, int validBits) {
        long delta = ticks - reference;
        return validBits == 64 ? delta : delta << (64 - validBits) >> (64 - validBits);
    }

    record Mapping(Long begin, Long end, Long anchorDeltaNanos, String status) {}

    static Mapping map(GpuClockCalibration first, GpuClockCalibration second,
                       long start, long end, int validBits, double period, long observedAt) {
        if (first == null) return new Mapping(null, null, null, "no anchor at issue");
        Long begin = first.estimate(start, validBits, period, observedAt);
        Long finish = first.estimate(end, validBits, period, observedAt);
        if (begin == null || finish == null || finish - begin < 0)
            return new Mapping(null, null, null, "single-anchor mapping rejected");
        if (second == null || second == first || !first.source.equals(second.source))
            return new Mapping(begin, finish, null, "single anchor: " + first.source);
        long cpuSpan = second.cpuNanos - first.cpuNanos;
        if (cpuSpan <= 0 || observedAt - second.cpuNanos < 0
                || cpuSpan + (double) first.sampleUncertaintyNanos + second.sampleUncertaintyNanos >= Math.scalb(period, validBits - 1))
            return new Mapping(begin, finish, null, "single anchor: second anchor outside unambiguous window");
        long deviceTicks = relativeTicks(second.gpuTicks, first.gpuTicks, validBits);
        double deviceSpan = deviceTicks * period;
        if (deviceTicks <= 0 || !Double.isFinite(deviceSpan) || deviceSpan >= Long.MAX_VALUE)
            return new Mapping(null, null, null, "second anchor device clock invalid");
        double disagreement = cpuSpan - deviceSpan;
        long delta = Math.round(disagreement);
        // Sample uncertainty is a bracket estimate, not a bound on nonlinear device-clock drift.
        double tolerance = 1_000_000.0 + first.sampleUncertaintyNanos + (double) second.sampleUncertaintyNanos;
        if (Math.abs(disagreement) > tolerance)
            return new Mapping(null, null, delta, "anchor disagreement exceeds tolerance");
        long startTicks = relativeTicks(start, first.gpuTicks, validBits);
        long endTicks = relativeTicks(end, first.gpuTicks, validBits);
        if (startTicks < 0 || endTicks < startTicks || endTicks > deviceTicks)
            return new Mapping(begin, finish, delta, "single anchor: second anchor checked, interval not bracketed");
        long mappedStart = first.cpuNanos + Math.round((double) startTicks / deviceTicks * cpuSpan);
        long mappedEnd = first.cpuNanos + Math.round((double) endTicks / deviceTicks * cpuSpan);
        if (mappedEnd - mappedStart < 0 || observedAt - mappedEnd < 0)
            return new Mapping(null, null, delta, "two-anchor interpolation rejected");
        return new Mapping(mappedStart, mappedEnd, delta, "two-anchor interpolation: " + first.source);
    }
}
