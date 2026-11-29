/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.runtime.error.FailureBoundary;

import java.util.LinkedHashMap;
import java.util.Map;

final class PostProcessAutoLoader {
    private PostProcessAutoLoader() {
    }

    static Map<Class<? extends PostProcessPass>, PostProcessPass> load() {
        Map<Class<? extends PostProcessPass>, PostProcessPass> passes = new LinkedHashMap<>();
        for (String className : CombatantIndex.classNames(CombatantIndex.Kind.POST_PROCESS)) {
            try {
                Class<? extends PostProcessPass> type = Class.forName(
                        className, false, PostProcessAutoLoader.class.getClassLoader()
                ).asSubclass(PostProcessPass.class);
                passes.put(type, type.getConstructor().newInstance());
            } catch (ReflectiveOperationException | RuntimeException error) {
                throw new IllegalStateException("Failed to register post-process pass: " + className,
                        FailureBoundary.propagate(error));
            }
        }
        return passes;
    }
}
