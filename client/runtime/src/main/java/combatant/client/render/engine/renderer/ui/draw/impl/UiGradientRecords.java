/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableLimits;
import combatant.client.render.engine.ui.material.UiGradientStops;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One range per immutable stop sequence and transport in the actual presentation frame. */
public final class UiGradientRecords {
    public static final int VERSION = 1;
    public static final int HEADER_WORDS = 4;
    public static final int STOP_WORDS = 2;
    private static final ReadOnlyTableArena.TableEncoder<UiGradientStops> ENCODER = UiGradientRecords::write;
    private UiGradientRecords() {}

    public static int byteSize(UiGradientStops stops) {
        return Math.multiplyExact(Math.addExact(HEADER_WORDS, Math.multiplyExact(stops.count(), STOP_WORDS)), 4);
    }
    public static void write(UiGradientStops stops, ByteBuffer out) {
        int bytes = byteSize(stops);
        if (out == null || out.isReadOnly() || out.order() != ByteOrder.LITTLE_ENDIAN || out.remaining() < bytes)
            throw new IllegalArgumentException("Invalid gradient table range");
        out.putInt(VERSION).putInt(stops.count()).putInt(stops.spread().code()).putInt(stops.interpolation().code());
        for (int i = 0; i < stops.count(); i++) out.putFloat(stops.position(i)).putInt(stops.color(i));
    }
    public static boolean fitsSampled(ReadOnlyTableLimits limits, int bytes) {
        long dimension = limits.maxTextureDimension();
        return bytes > 0 && bytes % 4 == 0 && bytes / 4L <= dimension * dimension;
    }
    public static ReadOnlyTableArena.Slice upload(CombatantRhi rhi, UiGradientStops stops,
                                                 ReadOnlyTableArena.Preference preference) {
        return rhi.resources().readOnlyTables().uploadImmutable(rhi.advancedShaders(), preference,
                stops, byteSize(stops), ENCODER);
    }
}
