/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.accessors;

import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientboundAddEntityMotionPacket.class)
public interface ClientboundAddEntityMotionPacketAccessor {

    @Mutable
    @Accessor("impulse")
    void combatant$setImpulse(Vec3 impulse);
}
