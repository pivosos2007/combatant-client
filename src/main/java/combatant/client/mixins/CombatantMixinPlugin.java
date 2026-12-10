/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import combatant.client.util.logging.DebugLog;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public final class CombatantMixinPlugin implements IMixinConfigPlugin {
    // Sodium 26.2 uses Mojang RenderPipeline for terrain on both GL and Vulkan backends.
    private static final boolean STUB_SODIUM = false;
    private static final boolean STUB_IRIS = false;
    private static final Set<String> DISABLED_SODIUM_SHADOW_GRAPH_MIXINS = Set.of();
    private static final Set<String> OPTIONAL_SODIUM_MIXINS = Set.of(
            "combatant.client.mixins.sodium.SodiumArenaAggregatorStrideMixin",
            "combatant.client.mixins.sodium.SodiumBlockRendererMixin",
            "combatant.client.mixins.sodium.SodiumChunkMeshFormatsMixin",
            "combatant.client.mixins.sodium.SodiumChunkBuilderMeshingTaskMixin",
            "combatant.client.mixins.sodium.SodiumChunkVertexMixin",
            "combatant.client.mixins.sodium.SodiumDefaultFluidRendererMixin",
            "combatant.client.mixins.sodium.SodiumRenderRegionManagerMixin",
            "combatant.client.mixins.sodium.SodiumRenderSectionSurfaceMixin",
            "combatant.client.mixins.sodium.SodiumQueuedSectionStorageMixin",
            "combatant.client.mixins.sodium.SodiumRenderSectionManagerAccessor",
            "combatant.client.mixins.sodium.SodiumWorldRendererMixin",
            "combatant.client.mixins.sodium.SodiumSortedRenderListsInvoker",
            "combatant.client.mixins.sodium.SodiumShaderChunkRendererMixin",
            "combatant.client.mixins.sodium.SodiumVegetationWindRenderMixin",
            "combatant.client.mixins.sodium.SodiumVertexConsumerTrackerMixin",
            "combatant.client.mixins.sodium.gui.SodiumFlatButtonAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumCenteredWidgetAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumSearchWidgetAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumHeaderWidgetAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumStatefulControlAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumTooltipAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumPromptAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumScrollbarAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumPageModHeaderIconAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumOptionModHeaderIconAccessorMixin",
            "combatant.client.mixins.sodium.gui.SodiumOptionListInvokerMixin",
            "combatant.client.mixins.sodium.gui.SodiumVideoSettingsScreenMixin"
    );
    private static final Set<String> OPTIONAL_IRIS_MIXINS = Set.of(
            "combatant.client.mixins.iris.IrisClearPassMsaaMixin",
            "combatant.client.mixins.iris.IrisCommonUniformsMixin",
            "combatant.client.mixins.iris.IrisCustomUniformsMixin",
            "combatant.client.mixins.iris.IrisCompositePassMixin",
            "combatant.client.mixins.iris.IrisCompositeRendererMixin",
            "combatant.client.mixins.iris.IrisExtendedShaderGeometryMixin",
            "combatant.client.mixins.iris.IrisGlFramebufferMsaaMixin",
            "combatant.client.mixins.iris.IrisHandRendererAccessor",
            "combatant.client.mixins.iris.IrisHandRendererMixin",
            "combatant.client.mixins.iris.IrisIncludeProcessorMixin",
            "combatant.client.mixins.iris.IrisOptionMenuMixin",
            "combatant.client.mixins.iris.gui.IrisBaseOptionElementWidgetAccessorMixin",
            "combatant.client.mixins.iris.gui.IrisElementRowAccessorMixin",
            "combatant.client.mixins.iris.gui.IrisHeaderEntryAccessorMixin",
            "combatant.client.mixins.iris.gui.IrisLinkElementWidgetAccessorMixin",
            "combatant.client.mixins.iris.gui.IrisProfileElementWidgetAccessorMixin",
            "combatant.client.mixins.iris.gui.IrisShaderPackScreenMixin",
            "combatant.client.mixins.iris.gui.IrisShaderPackScreenScrollMixin",
            "combatant.client.mixins.iris.gui.IrisSliderElementWidgetInvokerMixin",
            "combatant.client.mixins.iris.gui.IrisStringElementWidgetAccessorMixin",
            "combatant.client.mixins.iris.IrisProgramUniformsMixin",
            "combatant.client.mixins.iris.IrisRenderTargetsMsaaMixin",
            "combatant.client.mixins.iris.IrisShaderPackLoadMixin",
            "combatant.client.mixins.iris.IrisRenderingPipelineFinalizeMixin",
            "combatant.client.mixins.iris.IrisShaderKeyMixin"
    );
    private static final Set<String> DISABLED_WITH_IRIS_MIXINS = Set.of(
            "combatant.client.mixins.sodium.SodiumArenaAggregatorStrideMixin",
            "combatant.client.mixins.sodium.SodiumBlockRendererMixin",
            "combatant.client.mixins.sodium.SodiumChunkMeshFormatsMixin",
            "combatant.client.mixins.sodium.SodiumChunkBuilderMeshingTaskMixin",
            "combatant.client.mixins.sodium.SodiumChunkVertexMixin",
            "combatant.client.mixins.sodium.SodiumDefaultFluidRendererMixin",
            "combatant.client.mixins.sodium.SodiumShaderChunkRendererMixin",
            "combatant.client.mixins.sodium.SodiumVegetationWindRenderMixin"
    );
    private static final Set<String> OPTIONAL_LITEMATICA_MIXINS = Set.of(
            "combatant.client.mixins.litematica.GuiConfigsMixin"
    );
    private static final Set<String> OPTIONAL_XAERO_MINIMAP_MIXINS = Set.of(
            "combatant.client.mixins.xaero.minimap.AbstractWaypointRenderProviderMixin",
            "combatant.client.mixins.xaero.minimap.MinimapRendererMixin",
            "combatant.client.mixins.xaero.minimap.RadarStateUpdaterMixin",
            "combatant.client.mixins.xaero.minimap.ClientSyncedTrackedPlayerManagerMixin",
            "combatant.client.mixins.xaero.minimap.MinimapClientWorldDataMixin"
    );
    private static final Set<String> OPTIONAL_XAERO_LIB_MIXINS = Set.of(
            "combatant.client.mixins.xaero.lib.ClientConfigManagerMixin"
    );
    private static final Set<String> OPTIONAL_XAERO_WORLDMAP_MIXINS = Set.of(
            "combatant.client.mixins.xaero.worldmap.WaypointRenderProviderMixin"
    );
    private static final Set<String> OPTIONAL_SEEDCRACKER_MIXINS = Set.of(
            "combatant.client.mixins.seedcracker.SeedCrackerCommandsMixin",
            "combatant.client.mixins.seedcracker.SeedCrackerConfigSaveMixin",
            "combatant.client.mixins.seedcracker.SeedCrackerFeedbackMixin",
            "combatant.client.mixins.seedcracker.SeedCrackerLogMixin",
            "combatant.client.mixins.seedcracker.SeedCrackerDatabaseMixin",
            "combatant.client.mixins.seedcracker.SeedCrackerFinderQueueMixin",
            "combatant.client.mixins.seedcracker.SeedCrackerHashGuardMixin"
    );
    private static final Set<String> OPTIONAL_MORECULLING_MIXINS = Set.of(
            "combatant.client.mixins.moreculling.CullingUtilsMixin"
    );
    private static volatile boolean loggedSodiumDecision;

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return shouldApplyMixin(mixinClassName, FabricLoader.getInstance()::isModLoaded);
    }

    static boolean shouldApplyMixin(String mixinClassName, Predicate<String> isModLoaded) {
        if (mixinClassName.startsWith("combatant.client.mixins.sodium.DevDeferred")) {
            return isModLoaded.test("sodium") && !isModLoaded.test("iris");
        }
        if (STUB_SODIUM && OPTIONAL_SODIUM_MIXINS.contains(mixinClassName)) {
            return false;
        }
        if (STUB_IRIS && OPTIONAL_IRIS_MIXINS.contains(mixinClassName)) {
            return false;
        }
        if (DISABLED_SODIUM_SHADOW_GRAPH_MIXINS.contains(mixinClassName)) {
            return false;
        }
        if (OPTIONAL_LITEMATICA_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("litematica");
        }
        if (OPTIONAL_XAERO_MINIMAP_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("xaerominimap");
        }
        if (OPTIONAL_XAERO_WORLDMAP_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("xaeroworldmap");
        }
        if (OPTIONAL_XAERO_LIB_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("xaerolib")
                    || isModLoaded.test("xaerominimap")
                    || isModLoaded.test("xaeroworldmap");
        }
        if (OPTIONAL_SEEDCRACKER_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("seedcrackerx");
        }
        if (OPTIONAL_MORECULLING_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("moreculling");
        }
        if (OPTIONAL_IRIS_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("iris");
        }
        if (DISABLED_WITH_IRIS_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("sodium") && !isModLoaded.test("iris");
        }
        if (!OPTIONAL_SODIUM_MIXINS.contains(mixinClassName)) {
            return true;
        }
        boolean sodiumLoaded = isModLoaded.test("sodium");
        if (!loggedSodiumDecision) {
            loggedSodiumDecision = true;
            DebugLog.warn("[SodiumCompat] optional mixins %s", sodiumLoaded ? "enabled" : "disabled");
        }
        return sodiumLoaded;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return List.of();
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
