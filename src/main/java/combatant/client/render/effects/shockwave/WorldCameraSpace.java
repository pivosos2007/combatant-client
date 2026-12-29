/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.shockwave;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

final class WorldCameraSpace {
    private WorldCameraSpace() {}

    static double setRelative(Vector4f out, Vec3 point, Vec3 camera) {
        double x = point.x - camera.x;
        double y = point.y - camera.y;
        double z = point.z - camera.z;
        out.set((float) x, (float) y, (float) z, 1.0f);
        return Math.sqrt(x * x + y * y + z * z);
    }
}
