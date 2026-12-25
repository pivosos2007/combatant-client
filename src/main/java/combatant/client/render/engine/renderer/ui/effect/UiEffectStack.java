/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiEffectScope;
import combatant.client.render.engine.ui.effect.UiSurfaceRole;

import java.util.Objects;

/** Recording-owned lexical state. Draw queues capture immutable chains, never this stack. */
public final class UiEffectStack {
    private UiEffectScope scope = UiEffectScope.NONE;
    private UiSurfaceRole role = UiSurfaceRole.CONTENT;
    private Scope top;

    public boolean active() { return scope.active(); }
    public UiEffectScope current() { return scope; }
    public UiSurfaceRole role() { return role; }
    public UiEffectChain snapshot() { return scope.chain(role); }

    public Scope push(UiEffectScope.Declaration declaration) {
        UiEffectScope resolved = scope.resolve(declaration);
        return resolved == scope ? null : enter(resolved, role);
    }

    /** Restores a borrowed lexical state, used when deferred isolated layers replay a subtree. */
    public Scope pushState(UiEffectScope nextScope, UiSurfaceRole nextRole) {
        return enter(Objects.requireNonNull(nextScope, "nextScope"), Objects.requireNonNull(nextRole, "nextRole"));
    }

    /** Null is an intentional no-op resource, safe in try-with-resources. */
    public Scope role(UiSurfaceRole next) {
        Objects.requireNonNull(next, "role");
        return next == role ? null : enter(scope, next);
    }

    private Scope enter(UiEffectScope nextScope, UiSurfaceRole nextRole) {
        Scope frame = new Scope(top, scope, role);
        top = frame;
        scope = nextScope;
        role = nextRole;
        return frame;
    }

    public final class Scope implements AutoCloseable {
        private final Scope previous;
        private final UiEffectScope previousScope;
        private final UiSurfaceRole previousRole;
        private boolean closed;

        private Scope(Scope previous, UiEffectScope previousScope, UiSurfaceRole previousRole) {
            this.previous = previous;
            this.previousScope = previousScope;
            this.previousRole = previousRole;
        }

        @Override public void close() {
            if (closed) return;
            if (top != this) throw new IllegalStateException("UI effect scope closed out of order");
            top = previous;
            scope = previousScope;
            role = previousRole;
            closed = true;
        }
    }
}
