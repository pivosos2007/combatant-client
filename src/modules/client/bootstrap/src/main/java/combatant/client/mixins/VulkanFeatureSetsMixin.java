/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import org.lwjgl.vulkan.VkPhysicalDeviceCustomBorderColorFeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceCubicWeightsFeaturesQCOM;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Set;

@Mixin(VulkanFeatureSets.class)
public abstract class VulkanFeatureSetsMixin {
    // RenderPearl 26.3 never requests samplerFilterMinmax. Physical support alone does not
    // enable it on VkDevice. Extend its optional feature selection before device creation so
    // unsupported hardware follows Mojang's normal admission path instead of failing startup.
    @Inject(method = "optionalFeatureSets()Ljava/util/Set;", at = @At("RETURN"), cancellable = true, require = 1)
    private static void combatant$addOptionalSamplerFeatures(CallbackInfoReturnable<Set<FeatureSet>> cir) {
        var optional = new HashSet<>(cir.getReturnValue());
        optional.add(new FeatureSet("Combatant sampler min/max", Set.of(),
                Set.of(new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "samplerFilterMinmax"))));
        // RenderPearl has no cubic filter enum and does not request this device extension.
        // Request it independently: min/max support must not depend on cubic availability.
        optional.add(new FeatureSet("Combatant cubic sampling", Set.of("VK_EXT_filter_cubic"), Set.of()));
        // IMG is a separate extension. Its 2D cubic path does not require the EXT view query.
        optional.add(new FeatureSet("Combatant IMG cubic sampling", Set.of("VK_IMG_filter_cubic"), Set.of()));
        // Request the dependency and selectable kernel feature together; EXT cubic alone remains usable.
        optional.add(new FeatureSet("Combatant cubic weights", Set.of("VK_EXT_filter_cubic", "VK_QCOM_filter_cubic_weights"),
                Set.of(new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceCubicWeightsFeaturesQCOM.class),
                        "selectableCubicWeights"))));
        // The core 1.2 mirror-clamp feature is optional. Do not equate API version with enablement.
        optional.add(new FeatureSet("Combatant mirror clamp", Set.of(),
                Set.of(new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "samplerMirrorClampToEdge"))));
        optional.add(new FeatureSet("Combatant mirror clamp KHR", Set.of("VK_KHR_sampler_mirror_clamp_to_edge"), Set.of()));
        // Custom colors use explicit VkFormat; formatless custom borders are not required.
        optional.add(new FeatureSet("Combatant custom border colors", Set.of("VK_EXT_custom_border_color"),
                Set.of(new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceCustomBorderColorFeaturesEXT.class),
                        "customBorderColors"))));
        cir.setReturnValue(optional);
    }
}
