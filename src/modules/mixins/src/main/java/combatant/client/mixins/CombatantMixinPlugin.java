/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.compat.OptionalMod;
import combatant.client.util.logging.DebugLog;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public final class CombatantMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_PACKAGE = "combatant.client.mixins.";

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
        if (mixinClassName == null || !mixinClassName.startsWith(MIXIN_PACKAGE)) {
            return true;
        }
        String relative = mixinClassName.substring(MIXIN_PACKAGE.length());
        if (relative.startsWith("sodium.")) {
            boolean sodiumLoaded = isModLoaded.test(OptionalMod.SODIUM.id());
            if (!loggedSodiumDecision) {
                loggedSodiumDecision = true;
                DebugLog.warn("[SodiumCompat] optional mixins %s", sodiumLoaded ? "enabled" : "disabled");
            }
            return sodiumLoaded;
        }
        if (relative.startsWith("litematica.")) {
            return isModLoaded.test(OptionalMod.LITEMATICA.id());
        }
        if (relative.startsWith("moreculling.")) {
            return isModLoaded.test(OptionalMod.MORECULLING.id());
        }
        if (relative.startsWith("seedcracker.")) {
            return isModLoaded.test(OptionalMod.SEEDCRACKER_X.id());
        }
        if (relative.startsWith("xaero.minimap.")) {
            return isModLoaded.test(OptionalMod.XAERO_MINIMAP.id());
        }
        if (relative.startsWith("xaero.worldmap.")) {
            return isModLoaded.test(OptionalMod.XAERO_WORLDMAP.id());
        }
        if (relative.startsWith("xaero.lib.")) {
            return isModLoaded.test(OptionalMod.XAERO_LIB.id())
                    || isModLoaded.test(OptionalMod.XAERO_MINIMAP.id())
                    || isModLoaded.test(OptionalMod.XAERO_WORLDMAP.id());
        }
        return true;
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
