/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.hud;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class HudRenderContributionsTest {
    private static OwnerScope owner() {
        return new OwnerScope(HudRenderContributionsTest.class, OwnerScope.Lifetime.CLIENT, () -> true);
    }

    @Test
    void hudHooksAreNeutralWithoutFrontendRegistrations() {
        assertFalse(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));
        assertFalse(HudRenderContributions.hasWidgetWork(HudAnchor.AFTER_SUBTITLES, HudRenderSpace.UNSCALED_LOGICAL, true));
        assertFalse(HudRenderContributions.hasLogicalOverlayWork(HudAnchor.BEFORE_HOTBAR));
        assertFalse(HudRenderContributions.hasAfterHotbarWork());
        assertFalse(HudRenderContributions.suppressesBackgroundRendering());
        assertDoesNotThrow(() -> HudRenderContributions.renderWidgetHooks(
                HudAnchor.FIRST, HudRenderSpace.UNSCALED, false, null, null, null, 0f));
        assertDoesNotThrow(() -> HudRenderContributions.renderNativeHudOverlays(HudAnchor.FIRST, null));
    }

    @Test
    void hookKindsKeepOrderRejectDuplicatesAndCleanUpWithTheirOwners() {
        List<String> renders = new ArrayList<>();
        List<String> nativeRenders = new ArrayList<>();
        AtomicInteger logicalWork = new AtomicInteger();
        AtomicInteger afterHotbarWork = new AtomicInteger();

        HudRenderContributions.WidgetLayer late = layer("late", renders, nativeRenders, true);
        HudRenderContributions.WidgetLayer early = layer("early", renders, nativeRenders, true);

        try (OwnerScope lateOwner = owner(); OwnerScope earlyOwner = owner();
             OwnerScope logicalOwner = owner(); OwnerScope hotbarOwner = owner();
             OwnerScope gateOwner = owner(); OwnerScope replacement = owner()) {
            HudRenderContributions.registerWidgetLayer(lateOwner, 200, late);
            HudRenderContributions.registerWidgetLayer(earlyOwner, 100, early);
            assertThrows(IllegalStateException.class, () ->
                    HudRenderContributions.registerWidgetLayer(lateOwner, 0, late));
            assertTrue(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));

            HudRenderContributions.renderWidgetHooks(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false,
                    null, null, null, 0f);
            assertEquals(List.of("early", "late"), renders);
            HudRenderContributions.renderNativeHudOverlays(HudAnchor.FIRST, null);
            assertEquals(List.of("early-native", "late-native"), nativeRenders);

            HudRenderContributions.LogicalOverlay logical = new HudRenderContributions.LogicalOverlay() {
                @Override
                public boolean hasWork(HudAnchor anchor) {
                    logicalWork.incrementAndGet();
                    return anchor == HudAnchor.BEFORE_HOTBAR;
                }

                @Override
                public void renderBackground(HudAnchor anchor, UiDrawContext renderer, TextRenderer text, float tickDelta) {
                }

                @Override
                public void renderForeground(HudAnchor anchor, TextRenderer text) {
                }
            };
            HudRenderContributions.registerLogicalOverlay(logicalOwner, 100, logical);
            assertThrows(IllegalStateException.class, () ->
                    HudRenderContributions.registerLogicalOverlay(logicalOwner, 0, logical));
            assertTrue(HudRenderContributions.hasLogicalOverlayWork(HudAnchor.BEFORE_HOTBAR));
            assertFalse(HudRenderContributions.hasLogicalOverlayWork(HudAnchor.FIRST));
            assertTrue(logicalWork.get() >= 2);

            HudRenderContributions.AfterHotbarLayer hotbar = new HudRenderContributions.AfterHotbarLayer() {
                @Override
                public boolean hasRawWork() {
                    return false;
                }

                @Override
                public void renderRaw(UiDrawContext renderer, TextRenderer text,
                                      GuiGraphicsExtractor graphics, float tickDelta) {
                }

                @Override
                public boolean hasLogicalWork() {
                    return afterHotbarWork.incrementAndGet() > 0;
                }

                @Override
                public void renderLogical(UiDrawContext renderer, TextRenderer text,
                                          GuiGraphicsExtractor graphics, float tickDelta) {
                }
            };
            HudRenderContributions.registerAfterHotbar(hotbarOwner, 100, hotbar);
            assertThrows(IllegalStateException.class, () ->
                    HudRenderContributions.registerAfterHotbar(hotbarOwner, 0, hotbar));
            assertTrue(HudRenderContributions.hasAfterHotbarWork());
            assertTrue(afterHotbarWork.get() >= 1);

            AtomicBoolean gate = new AtomicBoolean(true);
            HudRenderContributions.registerBackgroundGate(gateOwner, gate::get);
            assertThrows(IllegalStateException.class, () ->
                    HudRenderContributions.registerBackgroundGate(gateOwner, gate::get));
            assertTrue(HudRenderContributions.suppressesBackgroundRendering());

            lateOwner.close();
            renders.clear();
            nativeRenders.clear();
            HudRenderContributions.renderWidgetHooks(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false,
                    null, null, null, 0f);
            assertEquals(List.of("early"), renders);
            HudRenderContributions.renderNativeHudOverlays(HudAnchor.FIRST, null);
            assertEquals(List.of("early-native"), nativeRenders);

            logicalOwner.close();
            assertFalse(HudRenderContributions.hasLogicalOverlayWork(HudAnchor.BEFORE_HOTBAR));
            HudRenderContributions.registerLogicalOverlay(replacement, 100, logical);
            assertTrue(HudRenderContributions.hasLogicalOverlayWork(HudAnchor.BEFORE_HOTBAR));
            replacement.close();
            assertFalse(HudRenderContributions.hasLogicalOverlayWork(HudAnchor.BEFORE_HOTBAR));

            hotbarOwner.close();
            assertFalse(HudRenderContributions.hasAfterHotbarWork());
            gateOwner.close();
            assertFalse(HudRenderContributions.suppressesBackgroundRendering());

            earlyOwner.close();
            assertFalse(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));

            try (OwnerScope reRegistered = owner()) {
                HudRenderContributions.registerWidgetLayer(reRegistered, 10, early);
                assertTrue(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));
            }
            assertFalse(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));
        }
    }

    private static HudRenderContributions.WidgetLayer layer(
            String id, List<String> renders, List<String> nativeRenders, boolean work) {
        return new HudRenderContributions.WidgetLayer() {
            @Override
            public boolean hasWork(HudAnchor anchor, HudRenderSpace space, boolean foreground) {
                return work;
            }

            @Override
            public void render(HudAnchor anchor, HudRenderSpace space, boolean foreground,
                               UiDrawContext renderer, TextRenderer text,
                               GuiGraphicsExtractor graphics, float tickDelta) {
                renders.add(id);
            }

            @Override
            public void renderNativeOverlays(HudAnchor anchor, GuiGraphicsExtractor graphics) {
                nativeRenders.add(id + "-native");
            }
        };
    }

    @Test
    void hookExceptionsAreIsolatedAndRetryable() {
        List<String> renders = new ArrayList<>();
        List<String> nativeRenders = new ArrayList<>();
        AtomicInteger flakyWork = new AtomicInteger();
        AtomicInteger healthyWork = new AtomicInteger();
        AtomicInteger flakyRender = new AtomicInteger();
        AtomicInteger flakyNative = new AtomicInteger();
        AtomicInteger flakyGate = new AtomicInteger();
        AtomicBoolean flakyRecovered = new AtomicBoolean();

        HudRenderContributions.WidgetLayer flaky = new HudRenderContributions.WidgetLayer() {
            @Override
            public boolean hasWork(HudAnchor anchor, HudRenderSpace space, boolean foreground) {
                if (flakyWork.incrementAndGet() == 1) throw new IllegalStateException("work failure");
                flakyRecovered.set(true);
                return false;
            }

            @Override
            public void render(HudAnchor anchor, HudRenderSpace space, boolean foreground,
                               UiDrawContext renderer, TextRenderer text,
                               GuiGraphicsExtractor graphics, float tickDelta) {
                if (flakyRender.incrementAndGet() == 1) throw new IllegalStateException("render failure");
                renders.add("flaky");
            }

            @Override
            public void renderNativeOverlays(HudAnchor anchor, GuiGraphicsExtractor graphics) {
                if (flakyNative.incrementAndGet() == 1) throw new IllegalStateException("native failure");
                nativeRenders.add("flaky-native");
            }
        };
        HudRenderContributions.WidgetLayer healthy = new HudRenderContributions.WidgetLayer() {
            @Override
            public boolean hasWork(HudAnchor anchor, HudRenderSpace space, boolean foreground) {
                healthyWork.incrementAndGet();
                return true;
            }

            @Override
            public void render(HudAnchor anchor, HudRenderSpace space, boolean foreground,
                               UiDrawContext renderer, TextRenderer text,
                               GuiGraphicsExtractor graphics, float tickDelta) {
                renders.add("healthy");
            }

            @Override
            public void renderNativeOverlays(HudAnchor anchor, GuiGraphicsExtractor graphics) {
                nativeRenders.add("healthy-native");
            }
        };

        try (OwnerScope flakyOwner = owner(); OwnerScope healthyOwner = owner(); OwnerScope gateOwner = owner()) {
            HudRenderContributions.registerWidgetLayer(flakyOwner, 100, flaky);
            HudRenderContributions.registerWidgetLayer(healthyOwner, 200, healthy);

            assertTrue(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));
            assertEquals(1, healthyWork.get());
            assertFalse(flakyRecovered.get());
            assertTrue(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));
            assertTrue(flakyRecovered.get());
            assertEquals(2, healthyWork.get());

            HudRenderContributions.renderWidgetHooks(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false,
                    null, null, null, 0f);
            assertEquals(List.of("healthy"), renders);
            HudRenderContributions.renderWidgetHooks(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false,
                    null, null, null, 0f);
            assertEquals(List.of("healthy", "flaky", "healthy"), renders);

            HudRenderContributions.renderNativeHudOverlays(HudAnchor.FIRST, null);
            assertEquals(List.of("healthy-native"), nativeRenders);
            HudRenderContributions.renderNativeHudOverlays(HudAnchor.FIRST, null);
            assertEquals(List.of("healthy-native", "flaky-native", "healthy-native"), nativeRenders);

            HudRenderContributions.registerBackgroundGate(gateOwner, () -> {
                if (flakyGate.incrementAndGet() == 1) throw new IllegalStateException("gate failure");
                return true;
            });
            assertFalse(HudRenderContributions.suppressesBackgroundRendering());
            assertTrue(HudRenderContributions.suppressesBackgroundRendering());
            assertEquals(2, flakyGate.get());

            assertThrows(IllegalStateException.class, () ->
                    HudRenderContributions.registerWidgetLayer(flakyOwner, 0, flaky));
        }

        assertFalse(HudRenderContributions.hasWidgetWork(HudAnchor.FIRST, HudRenderSpace.UNSCALED, false));
        assertFalse(HudRenderContributions.suppressesBackgroundRendering());
    }
}
