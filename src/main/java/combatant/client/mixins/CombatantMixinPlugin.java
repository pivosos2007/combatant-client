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
        if (STUB_SODIUM && mixinClassName.startsWith("combatant.client.mixins.sodium.")) {
            return false;
        }
        if (STUB_IRIS && mixinClassName.startsWith("combatant.client.mixins.iris.")) {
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
        if (mixinClassName.startsWith("combatant.client.mixins.moreculling.")) {
            return isModLoaded.test("moreculling");
        }
        if (mixinClassName.startsWith("combatant.client.mixins.iris.")) {
            return isModLoaded.test("iris");
        }
        if (DISABLED_WITH_IRIS_MIXINS.contains(mixinClassName)) {
            return isModLoaded.test("sodium") && !isModLoaded.test("iris");
        }
        if (!mixinClassName.startsWith("combatant.client.mixins.sodium.")) {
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
