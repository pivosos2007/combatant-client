/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.accessors;

import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractBoat.class)
public interface AbstractBoatAccessor {
    @Accessor("status")
    AbstractBoat.Status combatant$getStatus();

    @Accessor("lastYd")
    double combatant$getLastYd();

    @Accessor("deltaRotation")
    float combatant$getDeltaRotation();

    @Invoker("getDefaultGravity")
    double combatant$getDefaultGravity();
}
