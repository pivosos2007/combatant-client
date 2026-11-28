/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.render.engine.math.HudScale;
import net.minecraft.client.Minecraft;

record VisorChatMouse(double rawX, double rawY, double screenX, double screenY, double fx, double fy) {
    static VisorChatMouse resolve(VisorChatProjection projection, double rawX, double rawY) {
        Minecraft mc = Minecraft.getInstance();
        float scale = mc == null || mc.getWindow() == null ? 1f : HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        double sx = rawX / Math.max(scale, 0.001f);
        double sy = rawY / Math.max(scale, 0.001f);
        double[] local = new double[2];
        boolean valid = projection.warp().inverse(sx, sy, local);
        return new VisorChatMouse(rawX, rawY, sx, sy, valid ? local[0] : Double.NaN, valid ? local[1] : Double.NaN);
    }

    boolean valid() { return Double.isFinite(fx) && Double.isFinite(fy); }
}
