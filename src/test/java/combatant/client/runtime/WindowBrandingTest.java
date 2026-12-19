/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import net.minecraft.server.packs.resources.IoSupplier;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the packaged resource contract without creating an SDL window.
 * An empty fallback makes any missing size observable. In suppressed states the
 * original supplier list must survive by identity without opening an image.
 */
class WindowBrandingTest {
    @Test
    void intakeResourcesMatchWindowSizes() throws Exception {
        int[] sizes = {256, 128, 48, 32, 16};
        for (var state : List.of(ClientRuntimeState.BOOTING, ClientRuntimeState.ACTIVE)) {
            assertTrue(WindowBranding.enabled(state));
            var icons = WindowBranding.icons(state, List.of());
            assertEquals(sizes.length, icons.size());
            for (int i = 0; i < sizes.length; i++) {
                try (var stream = icons.get(i).get()) {
                    var image = ImageIO.read(stream);
                    assertEquals(sizes[i], image.getWidth());
                    assertEquals(sizes[i], image.getHeight());
                    assertTrue(image.getColorModel().hasAlpha());
                }
            }
        }
    }

    @Test
    void panicAndShutdownKeepVanillaResources() {
        List<IoSupplier<InputStream>> vanilla = List.of(InputStream::nullInputStream);
        for (var state : List.of(ClientRuntimeState.SOFT_PANIC, ClientRuntimeState.JAR_REPLACEMENT_PANIC,
                ClientRuntimeState.SHUTDOWN_PENDING, ClientRuntimeState.DEAD)) {
            assertFalse(WindowBranding.enabled(state));
            assertSame(vanilla, WindowBranding.icons(state, vanilla));
        }
    }
}
