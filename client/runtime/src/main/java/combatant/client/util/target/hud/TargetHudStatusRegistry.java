/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.target.hud;

import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.target.TargetManager;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Module-agnostic TargetHUD status arbitration. Provider methods are cached for
 * each module-registry revision and never discovered during rendering.
 */
public final class TargetHudStatusRegistry {
    private static volatile List<Provider> providers = List.of();
    private static volatile long providersRevision = Long.MIN_VALUE;

    private record Provider(Module owner, Method method) { }

    private TargetHudStatusRegistry() { }

    /** Pre-resolves provider methods outside the HUD frame. */
    public static void prepare() {
        refreshProviders();
    }

    public static void clear() {
        providers = List.of();
        providersRevision = Long.MIN_VALUE;
    }

    private static synchronized void refreshProviders() {
        long revision = ModuleManager.registrationRevision();
        if (revision == providersRevision) return;
        List<Provider> next = new ArrayList<>();
        for (Module owner : ModuleManager.getModules()) {
            collectProviders(owner, next);
        }
        providers = List.copyOf(next);
        providersRevision = revision;
    }

    private static void collectProviders(Module owner, List<Provider> target) {
        if (owner == null) return;
        for (Method method : owner.getClass().getMethods()) {
            if (!method.isAnnotationPresent(TargetHudStatus.class)) continue;
            if (method.getParameterCount() != 1 || method.getParameterTypes()[0] != LivingEntity.class
                    || method.getReturnType() != String.class) {
                DebugLog.warn("[TargetHUD] Invalid @TargetHudStatus method: %s.%s",
                        owner.getClass().getName(), method.getName());
                continue;
            }
            target.add(new Provider(owner, method));
        }
    }

    public static String resolve(LivingEntity target) {
        if (target == null) return null;
        refreshProviders();
        // One snapshot from the shared manager. Only modules publishing THIS target
        // can supply a status. Highest published target priority wins; no class checks.
        Map<String, TargetManager.ModuleSnapshot> snapshots = TargetManager.moduleSnapshots();
        String best = null;
        int bestPriority = Integer.MIN_VALUE;
        for (Provider provider : providers) {
            Module owner = provider.owner();
            if (!owner.isEnabled()) continue;
            int priority = Integer.MIN_VALUE;
            String id = owner.name();
            for (var entry : snapshots.entrySet()) {
                String key = entry.getKey();
                if (!key.equals(id) && !key.startsWith(id + "/")) continue;
                var snapshot = entry.getValue();
                if (snapshot.target() == target)
                    priority = Math.max(priority, snapshot.priority());
            }
            if (priority <= bestPriority) continue;
            try {
                String message = (String) provider.method().invoke(owner, target);
                if (message == null || message.isBlank()) continue;
                best = message;
                bestPriority = priority;
            } catch (ReflectiveOperationException | IllegalArgumentException ex) {
                DebugLog.warnOnce("targethud:status:" + owner.name(),
                        "[TargetHUD] Status provider failed: %s", ex.toString());
            }
        }
        return best;
    }
}
