/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

/**
 * Estimated attachment payload, excluding driver allocation overhead and externally owned textures.
 * Active includes persistent, borrowed and current-frame targets. Pinned counts deferred FRAME targets
 * awaiting reuse; reusable includes returned temporary borrows as well as completed FRAME targets.
 * Retired targets remain accounted for until their physical retirement callback executes.
 */
public record FramebufferMemorySnapshot(Usage active, Usage pinned, Usage reusable, Usage retired) {
    public record Usage(int targets, long bytes) {
        public Usage plus(Usage other) {
            return new Usage(targets + other.targets, bytes + other.bytes);
        }
    }

    public int reservedTargets() {
        return active.targets() + pinned.targets() + reusable.targets() + retired.targets();
    }

    public long reservedBytes() {
        return active.bytes() + pinned.bytes() + reusable.bytes() + retired.bytes();
    }

    public FramebufferMemorySnapshot plus(FramebufferMemorySnapshot other) {
        return new FramebufferMemorySnapshot(active.plus(other.active), pinned.plus(other.pinned),
                reusable.plus(other.reusable), retired.plus(other.retired));
    }
}
