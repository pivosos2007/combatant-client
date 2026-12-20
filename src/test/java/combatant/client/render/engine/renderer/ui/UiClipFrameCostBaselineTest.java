/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.ui.geometry.UiShape;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Reproducible menu/Modules frame-cost scenario. The legacy branch models the pre-D1.2 selection
 * (every active clip analytic, empty child queued) so the before/after table is executable.
 */
final class UiClipFrameCostBaselineTest {
    private enum Family { PRIMITIVE, SHAPE, TEXT }
    private record Entry(String label, UiClipSnapshot clip, Family family, boolean flushAfter) {}

    private record Counters(int recordedCommands, int nativeClipCommands, int tableUploads,
                            int distinctDescriptors, int nonemptyFlushes, int emptySkips) {}

    @Test
    void menuAndModulesBaselineChangesFromLegacyAnalyticSelection() {
        var viewport = new ViewportContext(1920, 1080, 1f, 1920, 1080, 1f, null, null);
        var stack = new UiClipStack();
        var singleHard = stack.push(UiShape.rect(20, 20, 400, 300));
        stack.pop();
        stack.push(UiShape.rect(20, 20, 400, 300));
        var nestedHard = stack.push(UiShape.rect(40, 40, 300, 200));
        stack.pop();
        var emptyArea = stack.push(UiShape.rect(900, 900, 20, 20));
        stack.pop();
        stack.clear();
        var fractionalStrip = stack.push(UiShape.rect(10.5, 20, 6.5743, 65));
        stack.pop();
        var roundedEdge = stack.push(UiShape.roundedRect(60, 40, 220, 320, 10));
        stack.pop();

        List<Entry> entries = List.of(
                new Entry("menu.single-hard", singleHard, Family.PRIMITIVE, false),
                new Entry("menu.nested-hard", nestedHard, Family.SHAPE, true),
                new Entry("menu.empty-area", emptyArea, Family.SHAPE, true),
                new Entry("menu.fractional-strip", fractionalStrip, Family.PRIMITIVE, false),
                new Entry("modules.rounded-edge", roundedEdge, Family.SHAPE, true),
                new Entry("modules.text", roundedEdge, Family.TEXT, false),
                new Entry("modules.repeat", roundedEdge, Family.TEXT, true)
        );

        Counters before = legacyCounters(entries);
        Counters after = productionCounters(entries, viewport);
        assertEquals(new Counters(7, 7, 3, 3, 4, 0), before);
        assertEquals(new Counters(6, 5, 2, 3, 3, 1), after);
        assertTrue(after.nativeClipCommands() < before.nativeClipCommands());
        assertTrue(after.tableUploads() < before.tableUploads());
        assertTrue(after.nonemptyFlushes() < before.nonemptyFlushes());
    }

    @Test
    void frameCostStatsAreScopedToFrameIdAndResetAllCounters() {
        var stats = new UiFrameCostStats();
        stats.beginFrame(10);
        stats.recordCommand();
        stats.recordNativeClipCommand(3);
        var descriptor = UiNativeClip.RectPrimitive.PIPELINE;
        stats.recordNativeClipDescriptor(descriptor);
        stats.recordNativeClipDescriptor(descriptor);
        stats.recordNonemptyFlush();
        stats.recordEmptyClipSkip();
        var first = stats.snapshot();
        assertEquals(10, first.frameId());
        assertEquals(1, first.recordedCommands());
        assertEquals(3, first.nativeClipCommands());
        assertEquals(1, first.distinctNativeClipDescriptors());
        assertEquals(1, first.nonemptyFlushes());
        assertEquals(1, first.emptyClipSkips());
        stats.beginFrame(10);
        assertEquals(1, stats.snapshot().recordedCommands());
        stats.beginFrame(11);
        var next = stats.snapshot();
        assertEquals(11, next.frameId());
        assertEquals(0, next.recordedCommands());
        assertEquals(0, next.nativeClipCommands());
        assertEquals(0, next.distinctNativeClipDescriptors());
        assertEquals(0, next.nonemptyFlushes());
        assertEquals(0, next.emptyClipSkips());
    }

    private static Counters legacyCounters(List<Entry> entries) {
        int pending = 0, flushes = 0, nativeCommands = 0;
        Set<UiClipSnapshot> tableClips = new HashSet<>();
        Set<MeshPipelineDescriptor> descriptors = new HashSet<>();
        for (Entry entry : entries) {
            pending++;
            nativeCommands++;
            boolean singleRect = UiClipDecision.singleExactRect(entry.clip()) != null;
            if (singleRect) {
                descriptors.add(UiNativeClip.RectPrimitive.PIPELINE);
            } else {
                tableClips.add(entry.clip());
                descriptors.add(tableDescriptor(entry.family()));
            }
            if (entry.flushAfter()) {
                if (pending > 0) flushes++;
                pending = 0;
            }
        }
        return new Counters(entries.size(), nativeCommands, tableClips.size(),
                descriptors.size(), flushes, 0);
    }

    private static Counters productionCounters(List<Entry> entries, ViewportContext viewport) {
        var metrics = new UiFrameCostStats();
        metrics.beginFrame(1);
        int pending = 0;
        Set<UiClipSnapshot> uploadedClips = new HashSet<>();
        for (Entry entry : entries) {
            var decision = UiClipDecision.choose(entry.clip(), UiScissorSnapshot.NONE, null, viewport);
            if (decision.empty()) {
                metrics.recordEmptyClipSkip();
                continue;
            }
            metrics.recordCommand();
            pending++;
            if (decision.exactAnalytic()) {
                if (UiClipDecision.singleExactRect(decision.clip()) != null) {
                    metrics.recordNativeClipDescriptor(UiNativeClip.RectPrimitive.PIPELINE);
                    metrics.recordNativeClipCommand(1);
                } else {
                    metrics.recordNativeClipDescriptor(tableDescriptor(entry.family()));
                    metrics.recordNativeClipCommand(1);
                    if (uploadedClips.add(decision.clip())) metrics.recordTableUpload();
                }
            } else if (decision.scissorOnly()) {
                assertNotNull(decision.scissor());
                // Pixel-aligned rectangle uses the ordinary pipeline plus a per-command scissor.
            }
            if (entry.flushAfter()) {
                if (pending > 0) metrics.recordNonemptyFlush();
                pending = 0;
            }
        }
        var snapshot = metrics.snapshot();
        return new Counters(snapshot.recordedCommands(), snapshot.nativeClipCommands(),
                snapshot.tableUploads(), snapshot.distinctNativeClipDescriptors(),
                snapshot.nonemptyFlushes(), snapshot.emptyClipSkips());
    }

    private static MeshPipelineDescriptor tableDescriptor(Family family) {
        return switch (family) {
            case PRIMITIVE, SHAPE -> UiNativeClip.Family.SHAPE.storage;
            case TEXT -> UiNativeClip.Family.MSDF_TEXT.storage;
        };
    }
}
