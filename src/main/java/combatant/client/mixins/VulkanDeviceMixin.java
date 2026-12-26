/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import combatant.client.render.engine.rhi.backend.vulkan.VulkanShaderCache;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceLimits;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2;
import org.lwjgl.vulkan.VkPhysicalDeviceCustomBorderColorFeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceCubicWeightsFeaturesQCOM;
import org.lwjgl.vulkan.VkPhysicalDeviceCustomBorderColorPropertiesEXT;
import combatant.client.render.engine.rhi.resource.RhiCustomBorderBudget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanRenderStateBridge;
import combatant.client.mixininterface.IVulkanBackendInfo;
import combatant.client.util.logging.DebugLog;

import static org.lwjgl.vulkan.VK12.*;

@Mixin(VulkanDevice.class)
public abstract class VulkanDeviceMixin implements IVulkanBackendInfo {
    @Unique private VkDevice combatant$vkDevice;
    @Unique private long combatant$vma;
    @Unique private VulkanPhysicalDevice combatant$physicalDevice;
    @Unique private long combatant$minStorageBufferOffsetAlignment = 1L;
    @Unique private long combatant$maxStorageBufferRange;
    @Unique private boolean combatant$samplerAnisotropyEnabled;
    @Unique private boolean combatant$samplerFilterMinmaxEnabled;
    @Unique private boolean combatant$filterCubicEnabled;
    @Unique private boolean combatant$filterCubicImgEnabled;
    @Unique private boolean combatant$selectableCubicWeightsEnabled;
    @Unique private boolean combatant$mirrorClampEnabled;
    @Unique private RhiCustomBorderBudget combatant$customBorderBudget = new RhiCustomBorderBudget(0);
    @Unique private float combatant$maxSamplerLodBias;
    @Unique private String combatant$shaderCacheKey = "";

    @Override
    public VkDevice combatant$vkDevice() {
        return combatant$vkDevice;
    }

    @Override
    public long combatant$vma() {
        return combatant$vma;
    }

    @Override
    public VulkanPhysicalDevice combatant$physicalDevice() {
        return combatant$physicalDevice;
    }

    @Override
    public long combatant$minStorageBufferOffsetAlignment() {
        return combatant$minStorageBufferOffsetAlignment;
    }

    @Override
    public long combatant$maxStorageBufferRange() {
        return combatant$maxStorageBufferRange;
    }


    @Override
    public boolean combatant$samplerAnisotropyEnabled() {
        return combatant$samplerAnisotropyEnabled;
    }

    @Override
    public boolean combatant$samplerFilterMinmaxEnabled() {
        return combatant$samplerFilterMinmaxEnabled;
    }

    @Override
    public boolean combatant$filterCubicEnabled() {
        return combatant$filterCubicEnabled;
    }

    @Override
    public boolean combatant$filterCubicImgEnabled() { return combatant$filterCubicImgEnabled; }

    @Override
    public boolean combatant$selectableCubicWeightsEnabled() { return combatant$selectableCubicWeightsEnabled; }

    @Override
    public boolean combatant$mirrorClampEnabled() { return combatant$mirrorClampEnabled; }

    @Override
    public RhiCustomBorderBudget combatant$customBorderBudget() { return combatant$customBorderBudget; }

    @Override
    public float combatant$maxSamplerLodBias() {
        return combatant$maxSamplerLodBias;
    }

    @Override
    public String combatant$shaderCacheKey() {
        return combatant$shaderCacheKey;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void combatant$flushShaderCache(CallbackInfo ci) {
        VulkanShaderCache.close((VulkanDevice) (Object) this);
    }

    // DeviceInfo exposes physical limits, not the enabled logical features. Capture the effective
    // sampler restrictions at creation, including portability subset's samplerMipLodBias and
    // the optional sampler features and cubic extensions enabled by VulkanFeatureSetsMixin.
    @Inject(method = "<init>", at = @At("RETURN"))
    private void combatant$captureDeviceState(VulkanInstance instance,
                                                   VulkanPhysicalDevice physicalDevice,
                                                   FeatureSet enabledFeatures,
                                                   VkDevice device,
                                                   long vma,
                                                   CheckpointExtension checkpointExtension,
                                                   CallbackInfo ci) {
        combatant$vkDevice = device;
        combatant$vma = vma;
        combatant$physicalDevice = physicalDevice;
        // Record logical-device extension admission, not physical extension availability.
        combatant$filterCubicEnabled = enabledFeatures != null && enabledFeatures.extensions().contains("VK_EXT_filter_cubic");
        combatant$filterCubicImgEnabled = enabledFeatures != null && enabledFeatures.extensions().contains("VK_IMG_filter_cubic");
        combatant$selectableCubicWeightsEnabled = combatant$filterCubicEnabled
                && enabledFeatures.extensions().contains("VK_QCOM_filter_cubic_weights")
                && enabledFeatures.features().stream().anyMatch(feature ->
                        feature.struct().pNextStructClass() == VkPhysicalDeviceCubicWeightsFeaturesQCOM.class
                                && feature.name().equals("selectableCubicWeights"));
        combatant$samplerFilterMinmaxEnabled = enabledFeatures != null && enabledFeatures.features().stream().anyMatch(feature ->
                feature.struct().equals(VulkanFeatureSets.VK12_FEATURES_STRUCT) && feature.name().equals("samplerFilterMinmax"));
        combatant$mirrorClampEnabled = enabledFeatures != null && (enabledFeatures.extensions().contains("VK_KHR_sampler_mirror_clamp_to_edge")
                || enabledFeatures.features().stream().anyMatch(feature -> feature.struct().equals(VulkanFeatureSets.VK12_FEATURES_STRUCT)
                        && feature.name().equals("samplerMirrorClampToEdge")));
        VulkanRenderStateBridge.configureAdvancedShaderCapabilities(false, false, false, false);
        if (physicalDevice == null) return;

        // RenderPearl exposes no custom-border quota. Capture the limit only for the enabled
        // feature; never retain native-backed properties beyond this stack frame.
        boolean customBorder = enabledFeatures != null && enabledFeatures.extensions().contains("VK_EXT_custom_border_color")
                && enabledFeatures.features().stream().anyMatch(feature ->
                        feature.struct().pNextStructClass() == VkPhysicalDeviceCustomBorderColorFeaturesEXT.class
                                && feature.name().equals("customBorderColors"));
        if (customBorder) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var border = VkPhysicalDeviceCustomBorderColorPropertiesEXT.calloc(stack).sType$Default();
                var properties = VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(border.address());
                vkGetPhysicalDeviceProperties2(physicalDevice.vkPhysicalDevice(), properties);
                combatant$customBorderBudget = new RhiCustomBorderBudget(Integer.toUnsignedLong(border.maxCustomBorderColorSamplers()));
            } catch (RuntimeException | LinkageError failure) {
                // Optional feature cannot prevent startup when the properties query is unavailable.
                DebugLog.warnOnce("rhi.sampler.customBorder.query", "[RHI] Custom border limit unavailable: %s", failure.getMessage());
            }
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            // Copy the limits we need while querying the VkPhysicalDevice directly. The LWJGL
            // structs exposed by Mojang are native-backed views and must not become long-lived
            // configuration state for Combatant.
            VkPhysicalDeviceProperties deviceProperties = VkPhysicalDeviceProperties.calloc(stack);
            vkGetPhysicalDeviceProperties(physicalDevice.vkPhysicalDevice(), deviceProperties);
            combatant$shaderCacheKey = VulkanShaderCache.deviceFingerprint(deviceProperties);
            VkPhysicalDeviceLimits limits = deviceProperties.limits();
            combatant$minStorageBufferOffsetAlignment = Math.max(1L, limits.minStorageBufferOffsetAlignment());
            combatant$maxStorageBufferRange = Integer.toUnsignedLong(limits.maxStorageBufferRange());
            combatant$samplerAnisotropyEnabled = combatant$featureEnabled(enabledFeatures, "samplerAnisotropy");
            boolean portability = enabledFeatures == null || enabledFeatures.extensions().contains("VK_KHR_portability_subset");
            boolean biasEnabled = enabledFeatures != null && enabledFeatures.features().stream().anyMatch(feature ->
                    feature.struct().equals(VulkanFeatureSets.PORTABILITY_SUBSET_FEATURES_STRUCT)
                            && feature.name().equals("samplerMipLodBias"));
            combatant$maxSamplerLodBias = !portability || biasEnabled ? limits.maxSamplerLodBias() : 0f;
            VulkanRenderStateBridge.configureAdvancedShaderCapabilities(
                    physicalDevice.computeQueueFamilyAndIndex() != null,
                    combatant$featureEnabled(enabledFeatures, "tessellationShader"),
                    combatant$featureEnabled(enabledFeatures, "geometryShader"),
                    combatant$maxStorageBufferRange > 0L
            );
        } catch (Throwable t) {
            VulkanRenderStateBridge.configureAdvancedShaderCapabilities(false, false, false, false);
            DebugLog.warnOnChange(
                    "vulkan.shader.capabilities.failed",
                    t.getClass().getSimpleName() + "|" + t.getMessage(),
                    "[Vulkan/RHI] shader capability query failed: %s: %s",
                    t.getClass().getSimpleName(),
                    t.getMessage()
            );
        }
    }

    @Unique
    private static boolean combatant$featureEnabled(FeatureSet enabledFeatures, String name) {
        // Physical-device support does not enable an optional feature on the logical device.
        return enabledFeatures != null && enabledFeatures.features().stream().anyMatch(feature ->
                feature.struct().equals(VulkanFeatureSets.VK10_FEATURES_STRUCT) && feature.name().equals(name));
    }

}
