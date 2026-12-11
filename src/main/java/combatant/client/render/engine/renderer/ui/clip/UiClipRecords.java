/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.ui.geometry.UiCornerKind;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCircle;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Canonical analytic clip records in logical coordinates, outermost first.
 * Each record contains 21 little-endian float words: kind, bounds, and four parameter vectors.
 * The transport range determines the record count; there is no encoded nesting limit.
 * The caller owns scratch memory and may reuse it after upload returns.
 */
public final class UiClipRecords {
    public static final int WORDS = 21;
    public static final int BYTES = WORDS * Float.BYTES;
    public static final int KIND = 0;
    public static final int BOUNDS = 1;
    public static final int PARAMS0 = 5;
    public static final int PARAMS1 = 9;
    public static final int PARAMS2 = 13;
    public static final int PARAMS3 = 17;

    private static final ReadOnlyTableArena.TableEncoder<UiClipSnapshot> SNAPSHOT_ENCODER =
            (snapshot, target) -> write(snapshot.primitives(), target);

    private UiClipRecords() {}

    public static int byteSize(int count) {
        if (count < 0) throw new IllegalArgumentException("Negative clip count");
        return Math.multiplyExact(count, BYTES);
    }

    /** Writes at the current position and advances it only after successful encoding. */
    public static void write(List<UiShape> shapes, ByteBuffer target) {
        if (shapes == null || target == null || target.order() != ByteOrder.LITTLE_ENDIAN
                || target.isReadOnly()) throw new IllegalArgumentException("Writable little-endian clip buffer required");
        int count = shapes.size();
        int bytes = byteSize(count);
        if (target.remaining() < bytes) throw new IllegalArgumentException("Insufficient clip record capacity");
        int start = target.position();
        for (int i = 0; i < count; i++) encode(shapes.get(i), target, start + i * BYTES);
        target.position(start + bytes);
    }

    /**
     * Encodes a nonempty intersection into caller-owned direct scratch and uploads it before a render pass.
     * The returned range belongs to the RHI frame, regardless of the selected transport.
     */
    public static ReadOnlyTableArena.Slice upload(CombatantRhi rhi, ReadOnlyTableArena.Preference preference,
                                                 List<UiShape> shapes, ByteBuffer scratch) {
        if (rhi == null || preference == null || shapes == null || shapes.isEmpty()
                || scratch == null || !scratch.isDirect())
            throw new IllegalArgumentException("Nonempty clip intersection and direct scratch required");
        scratch.clear();
        write(shapes, scratch);
        scratch.flip();
        return rhi.uploadReadOnlyTable(preference, scratch);
    }

    /** Returns the same uploaded range for repeated uses of this immutable clip snapshot in a frame. */
    public static ReadOnlyTableArena.Slice uploadCached(CombatantRhi rhi, ReadOnlyTableArena.Preference preference,
                                                        UiClipSnapshot snapshot) {
        if (rhi == null || snapshot == null || !snapshot.usesAnalyticPipeline())
            throw new IllegalArgumentException("Active analytic clip snapshot required");
        return rhi.resources().readOnlyTables().uploadImmutable(rhi.advancedShaders(), preference,
                snapshot, byteSize(snapshot.primitives().size()), SNAPSHOT_ENCODER);
    }

    public static int count(ReadOnlyTableArena.Slice slice) {
        if (slice == null) throw new IllegalArgumentException("Missing clip table range");
        int words = slice.wordCount();
        if (words <= 0 || words % WORDS != 0) throw new IllegalArgumentException("Invalid clip table range");
        return words / WORDS;
    }

    /** Reads a word from a zero-based packed record buffer, independent of its position. */
    public static float get(ByteBuffer source, int record, int word) {
        return source.getFloat(record * BYTES + word * Float.BYTES);
    }

    private static void encode(UiShape shape, ByteBuffer target, int offset) {
        if (shape == null) throw new IllegalArgumentException("Missing clip geometry");
        UiRect b = shape.bounds();
        put(target, offset, BOUNDS, b.x());
        put(target, offset, BOUNDS + 1, b.y());
        put(target, offset, BOUNDS + 2, b.width());
        put(target, offset, BOUNDS + 3, b.height());
        for (int i = PARAMS0; i < WORDS; i++) put(target, offset, i, 0f);
        float kind = 0f;
        if (shape instanceof UiCircle) {
            kind = 3f;
        } else if (shape instanceof UiPolyline polygon && polygon.supportsAnalyticClip()) {
            int count = polygon.coordinates().size();
            if (count < 3 || count > 8) throw new IllegalArgumentException("Unsupported polygon record size");
            kind = polygon.isConvexQuad() ? 4f : 8f + count;
            for (int i = 0; i < count; i++) {
                int xs = i < 4 ? PARAMS0 : PARAMS2;
                int ys = i < 4 ? PARAMS1 : PARAMS3;
                put(target, offset, xs + (i & 3), (float) (polygon.coordinates().x(i) - b.x()));
                put(target, offset, ys + (i & 3), (float) (polygon.coordinates().y(i) - b.y()));
            }
        } else if (shape instanceof UiBoxShape box && box.supportsAnalyticClip()) {
            if (box.isSquircle()) {
                kind = 5f;
                put(target, offset, PARAMS0, box.squircleExponent());
            } else {
                for (int i = 0; i < 4; i++) {
                    UiCornerSpec corner = box.corner(i);
                    if (corner.kind() == UiCornerKind.ROUNDED) {
                        kind = 1f;
                        put(target, offset, PARAMS0 + i, corner.radiusX());
                    } else if (corner.kind() == UiCornerKind.CHAMFERED) {
                        kind = 2f;
                        put(target, offset, PARAMS0 + i, corner.cutX());
                        put(target, offset, PARAMS1 + i, corner.cutY());
                    }
                }
            }
        } else {
            throw new IllegalArgumentException("Unsupported analytic clip geometry: " + shape.getClass().getName());
        }
        put(target, offset, KIND, kind);
    }

    private static void put(ByteBuffer target, int offset, int word, float value) {
        target.putFloat(offset + word * Float.BYTES, value);
    }
}
