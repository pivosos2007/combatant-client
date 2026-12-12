/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;

/**
 * Backend-neutral little-endian records shared by the sampled and storage field decoders.
 * The table arena owns the uploaded range and caches by immutable program identity per frame.
 * No upload takes place until a field-using consumer explicitly asks for a range.
 */
public final class UiCoverageRecords {
    public static final int WORDS = 16;
    public static final int BYTES = WORDS * Integer.BYTES;
    private static final ReadOnlyTableArena.TableEncoder<UiCoverageProgram> ENCODER = UiCoverageRecords::write;

    private UiCoverageRecords() {}

    public static int byteSize(UiCoverageProgram program) {
        return Math.multiplyExact(Objects.requireNonNull(program, "program").terms().size(), BYTES);
    }

    /** Each record: header u32x4, origin/row0, row1/ramp, endpoint coverage/reserved. */
    public static void write(UiCoverageProgram program, ByteBuffer destination) {
        int bytes = byteSize(program);
        if (destination == null || destination.isReadOnly() || destination.order() != ByteOrder.LITTLE_ENDIAN
                || destination.remaining() < bytes) {
            throw new IllegalArgumentException("Writable little-endian coverage range of sufficient size required");
        }
        int start = destination.position();
        int offset = start;
        for (UiCoverageProgram.Term term : program.terms()) {
            UiCoverageField field = term.field();
            UiCoverageField.Transform t = field.transform();
            destination.putInt(offset, field.metric().code());
            destination.putInt(offset + 4, term.combine().code());
            destination.putInt(offset + 8, field.curve().code());
            destination.putInt(offset + 12, 0);
            destination.putFloat(offset + 16, t.originX());
            destination.putFloat(offset + 20, t.originY());
            destination.putFloat(offset + 24, t.xx());
            destination.putFloat(offset + 28, t.xy());
            destination.putFloat(offset + 32, t.yx());
            destination.putFloat(offset + 36, t.yy());
            destination.putFloat(offset + 40, field.start());
            destination.putFloat(offset + 44, field.end());
            destination.putFloat(offset + 48, field.from());
            destination.putFloat(offset + 52, field.to());
            destination.putInt(offset + 56, 0);
            destination.putInt(offset + 60, 0);
            offset += BYTES;
        }
        destination.position(start + bytes);
    }

    public static ReadOnlyTableArena.Slice uploadCached(CombatantRhi rhi, ReadOnlyTableArena.Preference preference,
                                                        UiCoverageProgram program) {
        Objects.requireNonNull(rhi, "rhi");
        Objects.requireNonNull(preference, "preference");
        return rhi.resources().readOnlyTables().uploadImmutable(rhi.advancedShaders(), preference,
                program, byteSize(program), ENCODER);
    }

    public static int count(ReadOnlyTableArena.Slice slice) {
        int words = Objects.requireNonNull(slice, "slice").wordCount();
        if (words <= 0 || words % WORDS != 0) throw new IllegalArgumentException("Invalid coverage table range");
        return words / WORDS;
    }
}
