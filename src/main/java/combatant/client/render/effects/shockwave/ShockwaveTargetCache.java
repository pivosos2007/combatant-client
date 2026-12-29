/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.shockwave;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;

final class ShockwaveTargetCache {
    private final String owner, firstName, secondName;
    private int width = Integer.MIN_VALUE, height = Integer.MIN_VALUE;
    private GpuFormat format;
    private TransientTargetDescriptor first, second;

    ShockwaveTargetCache(String owner, String firstName, String secondName) {
        this.owner = owner;
        this.firstName = firstName;
        this.secondName = secondName;
    }

    TransientTargetDescriptor descriptor(boolean secondTarget, int width, int height, GpuFormat format) {
        if (this.width != width || this.height != height || this.format != format) {
            this.width = width;
            this.height = height;
            this.format = format;
            first = new TransientTargetDescriptor(firstName, width, height, false, format,
                    TransientTargetDescriptor.Lifetime.FRAME, owner);
            second = new TransientTargetDescriptor(secondName, width, height, false, format,
                    TransientTargetDescriptor.Lifetime.FRAME, owner);
        }
        return secondTarget ? second : first;
    }
}
