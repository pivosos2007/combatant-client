/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable role-specific declarations. Explicit NONE under OVERRIDE suppresses only that role;
 * ISOLATE discards all inherited reactions; APPEND preserves outer-to-inner order.
 */
public final class UiEffectScope {
    public enum Inheritance { APPEND, OVERRIDE, ISOLATE }

    /** TARGET uses already resolved coordinates; ROOT_PIXELS translates render-space pixels;
     * ROOT_NORMALIZED maps the authored unit square onto the transformed root bounds.
     */
    public enum CoordinateSpace { TARGET, ROOT_PIXELS, ROOT_NORMALIZED }

    public record Declaration(UiEffectScope scope, Inheritance inheritance) {
        public Declaration {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(inheritance, "inheritance");
        }

        /** Creates one recording-thread cache for a retained root, owned by its effect policy. */
        public Binding bind(CoordinateSpace space) { return new Binding(this, space); }
    }

    /** Resolves a declaration once at its root. Children inherit the immutable resolved scope;
     * they must not call this binding using their own bounds.
     */
    public static final class Binding {
        private final Declaration authored;
        private final CoordinateSpace space;
        private Declaration cached;
        private float lastX, lastY, lastScaleX, lastScaleY;

        private Binding(Declaration authored, CoordinateSpace space) {
            this.authored = authored;
            this.space = Objects.requireNonNull(space, "space");
        }

        /** Bounds are in the same logical target space used by UiRenderer.EffectResolver.
         * Normalized fields require a finite, nonempty root extent; pixel fields only need its origin.
         * A declaration containing only explicit role suppression needs no spatial resolution.
         */
        public Declaration resolve(float x, float y, float width, float height) {
            if (space == CoordinateSpace.TARGET || !authored.scope().active()) return authored;
            float sx = space == CoordinateSpace.ROOT_NORMALIZED ? width : 1f;
            float sy = space == CoordinateSpace.ROOT_NORMALIZED ? height : 1f;
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(sx) || !Float.isFinite(sy)
                    || !(sx > 0f) || !(sy > 0f))
                throw new IllegalArgumentException("Invalid effect root anchor");
            if (cached != null && x == lastX && y == lastY && sx == lastScaleX && sy == lastScaleY) return cached;
            Declaration resolved = x == 0f && y == 0f && sx == 1f && sy == 1f ? authored
                    : new Declaration(authored.scope().rebase(x, y, sx, sy), authored.inheritance());
            lastX = x;
            lastY = y;
            lastScaleX = sx;
            lastScaleY = sy;
            cached = resolved;
            return resolved;
        }
    }

    public static final UiEffectScope NONE = new UiEffectScope(Map.of());
    private final Map<UiSurfaceRole, UiEffectChain> roles;
    private final boolean active;

    private UiEffectScope(Map<UiSurfaceRole, UiEffectChain> roles) {
        this.roles = Map.copyOf(roles);
        this.active = this.roles.values().stream().anyMatch(UiEffectChain::active);
    }

    public static UiEffectScope of(Map<UiSurfaceRole, UiEffectChain> roles) {
        Objects.requireNonNull(roles, "roles");
        return roles.isEmpty() ? NONE : new UiEffectScope(roles);
    }

    public static UiEffectScope of(UiSurfaceRole role, UiEffectChain chain) {
        return of(Map.of(role, chain));
    }

    public boolean active() { return active; }

    public UiEffectChain chain(UiSurfaceRole role) {
        return active ? roles.getOrDefault(role, UiEffectChain.NONE) : UiEffectChain.NONE;
    }

    private UiEffectScope rebase(float x, float y, float scaleX, float scaleY) {
        var fields = new IdentityHashMap<UiCoverageProgram, UiCoverageProgram>();
        var chains = new IdentityHashMap<UiEffectChain, UiEffectChain>();
        var mapped = new EnumMap<UiSurfaceRole, UiEffectChain>(UiSurfaceRole.class);
        for (var entry : roles.entrySet()) {
            UiEffectChain chain = entry.getValue();
            UiEffectChain resolved = chain.active() ? chains.computeIfAbsent(chain, source -> {
                var steps = new ArrayList<UiEffectChain.Step>(source.steps().size());
                for (var step : source.steps()) {
                    UiCoverageProgram field = fields.computeIfAbsent(step.field(),
                            program -> program.rebase(x, y, scaleX, scaleY));
                    steps.add(new UiEffectChain.Step(field, step.response()));
                }
                return UiEffectChain.of(steps);
            }) : chain;
            // Explicit NONE is meaningful for OVERRIDE, even when other roles are active.
            mapped.put(entry.getKey(), resolved);
        }
        return of(mapped);
    }

    public UiEffectScope resolve(Declaration declaration) {
        if (declaration == null) return this;
        UiEffectScope local = declaration.scope();
        if (declaration.inheritance() == Inheritance.ISOLATE) return local.active ? local : NONE;
        if (local.roles.isEmpty()) return this;
        var next = new EnumMap<UiSurfaceRole, UiEffectChain>(UiSurfaceRole.class);
        next.putAll(roles);
        for (var entry : local.roles.entrySet()) {
            UiEffectChain chain = declaration.inheritance() == Inheritance.APPEND
                    ? chain(entry.getKey()).then(entry.getValue()) : entry.getValue();
            if (chain.active()) next.put(entry.getKey(), chain);
            else next.remove(entry.getKey());
        }
        if (next.equals(roles)) return this;
        return of(next);
    }
}
