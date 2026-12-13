/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Two header words followed by the declared scalar/ARGB/boolean words in schema order. */
public final class UiShaderMaterialRecords {
    public static final int VERSION = 1;
    private static final ReadOnlyTableArena.TableEncoder<UiShaderMaterialSpec.ParameterWords> ENCODER = UiShaderMaterialRecords::writeWords;
    private UiShaderMaterialRecords() {}
    public static int byteSize(UiShaderMaterialSpec material) {
        return byteSize(material.parameterWords());
    }
    private static int byteSize(UiShaderMaterialSpec.ParameterWords words) {
        return Math.multiplyExact(Math.addExact(2, words.count()), Integer.BYTES);
    }
    public static void write(UiShaderMaterialSpec material, ByteBuffer out) {
        writeWords(material.parameterWords(), out);
    }
    private static void writeWords(UiShaderMaterialSpec.ParameterWords words, ByteBuffer out) {
        int bytes = byteSize(words);
        if (out == null || out.isReadOnly() || out.order() != ByteOrder.LITTLE_ENDIAN || out.remaining() < bytes)
            throw new IllegalArgumentException("Invalid shader material table range");
        out.putInt(VERSION).putInt(words.count());
        for (int i = 0; i < words.count(); i++) out.putInt(words.word(i));
    }
    public static ReadOnlyTableArena.Slice upload(CombatantRhi rhi, UiShaderMaterialSpec material,
                                                  ReadOnlyTableArena.Preference preference) {
        return rhi.resources().readOnlyTables().uploadImmutable(rhi.advancedShaders(), preference,
                material.parameterWords(), byteSize(material), ENCODER);
    }
}
