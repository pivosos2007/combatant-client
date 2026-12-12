/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class UiCaptureDrawStreamTest {
    @Test
    void nativeRangesKeepPainterOrderAndDoNotCrossCaptureBoundaries() {
        var a = new DrawToken("first-primary");
        var b = new DrawToken("first-replay");
        var c = new DrawToken("second-primary");
        var d = new DrawToken("second-replay");
        var next = new DrawToken("after-capture");
        var submitted = new ArrayList<List<?>>();
        CombatantRhi backend = recordingBackend(submitted, false);
        try (var stream = new UiCaptureDrawStream(4)) {
            stream.prepareNative();
            stream.primary().add(a);
            stream.replays().add(b);
            stream.prepareNative();
            stream.primary().add(c);
            stream.replays().add(d);
            assertTrue(submitted.isEmpty());
            stream.flushMixed(backend);
            assertEquals(List.of(List.of(a, c, b, d)), submitted);
            assertTrue(stream.primary().isEmpty());
            assertTrue(stream.replays().isEmpty());
            stream.prepareNative();
            stream.primary().add(next);
            stream.flushMixed(backend);
            assertEquals(List.of(List.of(a, c, b, d), List.of(next)), submitted);
            stream.flushMixed(backend);
            assertEquals(2, submitted.size());
        }
    }

    @Test
    void failedSubmissionCannotReplayTransferredCommands() {
        var submitted = new ArrayList<List<?>>();
        var primary = new DrawToken("primary");
        var replay = new DrawToken("replay");
        try (var stream = new UiCaptureDrawStream(2)) {
            stream.prepareNative();
            stream.primary().add(primary);
            stream.replays().add(replay);
            assertThrows(IllegalStateException.class, () -> stream.flushMixed(recordingBackend(submitted, true)));
            assertEquals(List.of(List.of(primary, replay)), submitted);
            assertTrue(stream.primary().isEmpty());
            assertTrue(stream.replays().isEmpty());
            stream.flushMixed(recordingBackend(submitted, false));
            assertEquals(1, submitted.size());
        }
    }

    private static CombatantRhi recordingBackend(List<List<?>> submitted, boolean fail) {
        return (CombatantRhi) Proxy.newProxyInstance(CombatantRhi.class.getClassLoader(),
                new Class<?>[]{CombatantRhi.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("drawMeshes")) throw new UnsupportedOperationException(method.getName());
                    submitted.add(List.copyOf((List<?>) args[0]));
                    if (fail) throw new IllegalStateException("test submission failure");
                    return null;
                });
    }

    private record DrawToken(String name) implements RhiGraphicsCommand {
        @Override public GpuMeshHandle mesh() { return null; }
    }
}
