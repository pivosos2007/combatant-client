/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderer;
import combatant.client.runtime.OwnerScope;

import java.util.Map;
import java.util.Objects;

/** Host-authorized retained effect declarations, using the existing A3 renderer resolver.
 * The authored semantic key selects a policy, not a shader, texture or pipeline capability. */
public final class UiScriptSurfaceEffects {
    private static final String COMPONENT = "SurfaceEffect";

    private UiScriptSurfaceEffects() { }

    /** Install on the document via UiRuntime.setEffectResolver. The host must authorize the
     * subtree's draw families and return an admitted role/field chain. No resolver means no
     * additional traversal or per-node work. Policies may use the transformed render bounds. */
    public static UiRenderer.EffectResolver resolver(OwnerScope owner,
            Map<String, UiRenderer.EffectResolver> policies) {
        Objects.requireNonNull(owner).requireOpen();
        var authorized = Map.copyOf(policies);
        if (authorized.isEmpty()) return null;
        for (String key : authorized.keySet()) {
            if (!validKey(key)) throw new IllegalArgumentException("Invalid surface effect key");
        }
        return (node, bounds) -> {
            if (!owner.isActive()) return null;
            UiComponentIdentity selected = null;
            var chain = node.componentIdentities();
            for (int i = 0; i < chain.size(); i++) {
                var component = chain.get(i);
                if (!COMPONENT.equals(component.componentType())) continue;
                // A3 has one lexical declaration per native node. Do not silently flatten
                // multiple APPEND/OVERRIDE/ISOLATE declarations with different inheritance.
                if (selected != null) throw new IllegalArgumentException("Nested surface scopes require distinct native roots");
                selected = component;
            }
            if (selected == null || !selected.isMounted()) return null;
            var policy = authorized.get(selected.localKey());
            if (policy == null) return null;
            var declaration = policy.resolve(node, bounds);
            return owner.isActive() && selected.isMounted() ? declaration : null;
        };
    }

    private static boolean validKey(String key) {
        if (key.isEmpty() || key.length() > 128) return false;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
                    || c == '_' || c == '-' || c == '.')) return false;
        }
        return true;
    }
}
