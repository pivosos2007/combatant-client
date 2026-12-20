/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.hud;

import combatant.client.addon.AddonRenderPipelineManager;
import combatant.client.api.v0.render.CombatantRenderStage;
import combatant.client.compat.xaero.XaeroWaypointHudOverlay;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.impl.SwapTooltip;
import combatant.client.mixininterface.IGuiGraphics;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderParticipant;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.render.helpers.TickDelta;
import combatant.client.render.map.PlayerLocationHudOverlay;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.RuntimeGate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.resources.Identifier;

public final class HudRenderContributions {
    public interface Participant extends RenderParticipant { }

    public interface Contributor extends Participant {
        void renderHud(UiDrawContext renderer, TextRenderer text, GuiGraphicsExtractor graphics, float tickDelta);
    }

    public interface Foreground extends Participant {
        void renderHudForeground(UiDrawContext renderer, TextRenderer text, GuiGraphicsExtractor graphics, float tickDelta);
    }

    private record Entry(OwnerScope owner, Participant participant, HudAnchor anchor, HudRenderSpace space) { }

    private static final Map<OwnerScope, Entry> ENTRIES = new LinkedHashMap<>();
    private static final Entry[] EMPTY = new Entry[0];
    private static final int SPACE_COUNT = HudRenderSpace.values().length;
    private static final int GROUP_COUNT = HudAnchor.values().length * SPACE_COUNT;
    private static final Entry[][] main = new Entry[GROUP_COUNT][];
    private static final Entry[][] foreground = new Entry[GROUP_COUNT][];

    static {
        Arrays.fill(main, EMPTY);
        Arrays.fill(foreground, EMPTY);
    }

    private HudRenderContributions() { }

    public static void register(OwnerScope owner, Participant participant) {
        owner.requireOpen();
        HudPlacement placement = participant.getClass().getAnnotation(HudPlacement.class);
        if (placement == null || placement.value() == HudAnchor.NONE
                || !(participant instanceof Contributor || participant instanceof Foreground)) {
            throw new IllegalArgumentException("Invalid HUD contribution: " + owner.type().getName());
        }
        if (ENTRIES.containsKey(owner)) {
            throw new IllegalStateException("Duplicate HUD contribution: " + owner.type().getName());
        }
        Entry entry = new Entry(owner, participant, placement.value(), placement.space());
        owner.own(() -> unregister(entry));
        ENTRIES.put(owner, entry);
        rebuild(entry.anchor(), entry.space());
    }

    private static void unregister(Entry entry) {
        if (ENTRIES.remove(entry.owner(), entry)) rebuild(entry.anchor(), entry.space());
    }

    private static int group(HudAnchor anchor, HudRenderSpace space) {
        return anchor.ordinal() * SPACE_COUNT + space.ordinal();
    }

    private static void rebuild(HudAnchor anchor, HudRenderSpace space) {
        int group = group(anchor, space);
        main[group] = ENTRIES.values().stream()
                .filter(entry -> entry.anchor() == anchor && entry.space() == space
                        && entry.participant() instanceof Contributor)
                .toArray(Entry[]::new);
        foreground[group] = ENTRIES.values().stream()
                .filter(entry -> entry.anchor() == anchor && entry.space() == space
                        && entry.participant() instanceof Foreground)
                .toArray(Entry[]::new);
    }

    private static boolean hasMainWork(HudAnchor anchor, HudRenderSpace space) {
        return hasWork(main[group(anchor, space)]);
    }

    private static boolean hasForegroundWork(HudAnchor anchor, HudRenderSpace space) {
        return hasWork(foreground[group(anchor, space)]);
    }

    private static boolean hasWork(Entry[] entries) {
        for (Entry entry : entries) {
            if (entry.owner().isActive()) return true;
        }
        return false;
    }

    private static void renderMain(HudAnchor anchor, HudRenderSpace space, UiDrawContext renderer,
                                   TextRenderer text, GuiGraphicsExtractor graphics, float tickDelta) {
        for (Entry entry : main[group(anchor, space)]) {
            if (!entry.owner().isActive()) continue;
            try {
                ((Contributor) entry.participant()).renderHud(renderer, text, graphics, tickDelta);
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("hud engine", failure);
            }
        }
    }

    private static void renderForeground(HudAnchor anchor, HudRenderSpace space, UiDrawContext renderer,
                                         TextRenderer text, GuiGraphicsExtractor graphics, float tickDelta) {
        for (Entry entry : foreground[group(anchor, space)]) {
            if (!entry.owner().isActive()) continue;
            try {
                ((Foreground) entry.participant()).renderHudForeground(renderer, text, graphics, tickDelta);
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("hud foreground", failure);
            }
        }
    }

    public static void install() {
        HudElementRegistry.addFirst(
                Identifier.fromNamespaceAndPath("combatant", "hud_first"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.FIRST, ctx, tc)
        );

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("combatant", "hud_last"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.LAST, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_misc"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.BEFORE_MISC_OVERLAYS, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_misc"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.AFTER_MISC_OVERLAYS, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_hotbar"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.BEFORE_HOTBAR, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.SLEEP,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_boss"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.AFTER_BOSS_BAR, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.DEMO_TIMER,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_demo"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.BEFORE_DEMO_TIMER, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_chat"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.BEFORE_CHAT, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.SUBTITLES,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_subtitles"),
                (ctx, tc) -> renderAtAnchor(HudAnchor.AFTER_SUBTITLES, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_hotbar"),
                (ctx, tc) -> renderHudAfterHotbar(ctx, tc)
        );
    }

    private static void refreshHudFrameTiming(DeltaTracker tickCounter) {
        CombatantRenderSystem.updateFrameTiming(
                TickDelta.tickProgress(tickCounter, false),
                TickDelta.frameDeltaTicks(tickCounter),
                TickDelta.fixedDeltaTicks(tickCounter)
        );
    }

    private static final HudAnchor[] FALLBACK_HUD_ANCHORS = {
            HudAnchor.FIRST,
            HudAnchor.BEFORE_MISC_OVERLAYS,
            HudAnchor.AFTER_MISC_OVERLAYS,
            HudAnchor.BEFORE_HOTBAR,
            HudAnchor.AFTER_BOSS_BAR,
            HudAnchor.BEFORE_DEMO_TIMER,
            HudAnchor.BEFORE_CHAT,
            HudAnchor.AFTER_SUBTITLES,
            HudAnchor.LAST
    };

    private static void renderAtAnchor(HudAnchor phase, GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        UiDeferredScheduler.markHudExtracted();
        if (ClickGuiRenderer.suppressesBackgroundRendering()) return;
        if (!RuntimeGate.canRunHud()) return;
        extractAnchor(phase, ctx, tickCounter, true);
    }

    /**
     * Uses the live extractor after a HUD cache skips vanilla HUD extraction, while the HUD
     * can still add native draws and deferred markers below the current screen or overlay.
     */
    public static void extractFallbackWithGui(Minecraft mc, GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        if (!canExtractFallback(mc)) return;
        extractFallback(ctx, tickCounter, true);
        UiDeferredScheduler.markHudExtracted();
    }

    /** When GUI extraction itself was skipped, only the deferred renderer has a replay target. */
    public static void extractFallbackIfHudSkipped(Minecraft mc, DeltaTracker tickCounter) {
        if (!canExtractFallback(mc)) return;

        GuiGraphicsExtractor scratch = new GuiGraphicsExtractor(
                mc,
                new GuiRenderState(),
                (int) mc.mouseHandler.getScaledXPos(mc.getWindow()),
                (int) mc.mouseHandler.getScaledYPos(mc.getWindow())
        );
        extractFallback(scratch, tickCounter, false);
    }

    private static boolean canExtractFallback(Minecraft mc) {
        return mc != null && mc.level != null && mc.player != null
                && (mc.gui == null || mc.gui.hud == null || !mc.gui.hud.isHidden())
                && !ClickGuiRenderer.suppressesBackgroundRendering() && RuntimeGate.canRunHud();
    }

    private static void extractFallback(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, boolean liveGui) {
        for (HudAnchor anchor : FALLBACK_HUD_ANCHORS) {
            extractAnchor(anchor, ctx, tickCounter, liveGui);
            if (anchor == HudAnchor.BEFORE_HOTBAR) {
                renderHudAfterHotbarInternal(ctx, tickCounter, liveGui);
            }
        }
    }

    private static void extractAnchor(HudAnchor anchor, GuiGraphicsExtractor ctx, DeltaTracker tickCounter,
                                      boolean liveGui) {
        UiLayer layer = deferredLayerForHudAnchor(anchor);
        if (renderHudEngine(anchor, layer, ctx, tickCounter) && liveGui) {
            appendHudDeferredMarker(layer, ctx);
            DraggableHudElementRegistry.renderNativeHudOverlays(anchor, ctx);
        }
    }

    private static boolean renderHudEngine(HudAnchor phase,
                                           UiLayer layer,
                                           GuiGraphicsExtractor ctx,
                                           DeltaTracker tickCounter) {
        boolean contributionRawMain = hasMainWork(phase, HudRenderSpace.UNSCALED);
        boolean contributionScaledMain = hasMainWork(phase, HudRenderSpace.SCALED);
        boolean contributionLogicalMain = hasMainWork(phase, HudRenderSpace.UNSCALED_LOGICAL);
        boolean contributionRawForeground = hasForegroundWork(phase, HudRenderSpace.UNSCALED);
        boolean contributionScaledForeground = hasForegroundWork(phase, HudRenderSpace.SCALED);
        boolean contributionLogicalForeground = hasForegroundWork(phase, HudRenderSpace.UNSCALED_LOGICAL);
        boolean rawMain = (contributionRawMain || hasWidgetWork(phase, HudRenderSpace.UNSCALED, false))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_RAW);
        boolean scaledMain = (contributionScaledMain || hasWidgetWork(phase, HudRenderSpace.SCALED, false))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_SCALED);
        boolean xaeroWaypointHudWork = hasXaeroWaypointHudWork(phase);
        boolean playerLocationHudWork = hasPlayerLocationHudWork(phase);
        boolean logicalMain = (contributionLogicalMain || hasWidgetWork(phase, HudRenderSpace.UNSCALED_LOGICAL, false))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_LOGICAL)
                || xaeroWaypointHudWork
                || playerLocationHudWork;
        boolean rawForeground = (contributionRawForeground || hasWidgetWork(phase, HudRenderSpace.UNSCALED, true))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_RAW_FOREGROUND);
        boolean scaledForeground = (contributionScaledForeground || hasWidgetWork(phase, HudRenderSpace.SCALED, true))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_SCALED_FOREGROUND);
        boolean logicalForeground = (contributionLogicalForeground || hasWidgetWork(phase, HudRenderSpace.UNSCALED_LOGICAL, true))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_LOGICAL_FOREGROUND)
                || xaeroWaypointHudWork
                || playerLocationHudWork;
        if (!rawMain && !scaledMain && !logicalMain && !rawForeground && !scaledForeground && !logicalForeground) {
            return false;
        }

        float tickProgress = TickDelta.tickProgress(tickCounter, false);
        TextRenderer textRenderer = TextRenderer.get();

        FullScreenRenderer.ensureInit();
        ViewportContext.beginUnscaled(ctx);
        refreshHudFrameTiming(tickCounter);

        UiDeferredScheduler.withLayer(layer, () -> {
            SystemCursor.beginFrame(ctx);
            try (RenderPhaseScope hudPhase = CombatantRenderSystem.phase(RenderPhase.HUD_MAIN)) {
                // Raw HUD pass
                if (rawMain) {
                    if (contributionRawMain) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            renderMain(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngine(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_RAW, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Scaled fixed HUD pass
                if (scaledMain) {
                    ViewportContext.beginScaled(ctx);
                    if (contributionScaledMain) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            renderMain(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngine(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_SCALED, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Logical HUD pass
                if (logicalMain) {
                    ViewportContext.beginUnscaledLogical(ctx);
                    if (contributionLogicalMain) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            renderMain(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngine(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    DraggableHudElementRegistry.renderAllEngine(phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    if (xaeroWaypointHudWork) {
                        XaeroWaypointHudOverlay.renderBackground(CombatantRenderSystem.ui().drawContext(), textRenderer, tickProgress);
                    }
                    if (playerLocationHudWork) {
                        PlayerLocationHudOverlay.renderBackground(CombatantRenderSystem.ui().drawContext(), textRenderer, tickProgress);
                    }
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_LOGICAL, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Raw foreground
                if (rawForeground) {
                    ViewportContext.beginUnscaled(ctx);
                    if (contributionRawForeground) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            renderForeground(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngineForeground(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_RAW_FOREGROUND, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Scaled fixed HUD foreground
                if (scaledForeground) {
                    ViewportContext.beginScaled(ctx);
                    if (contributionScaledForeground) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            renderForeground(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngineForeground(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_SCALED_FOREGROUND, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Logical foreground
                if (logicalForeground) {
                    ViewportContext.beginUnscaledLogical(ctx);
                    if (contributionLogicalForeground) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            renderForeground(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngineForeground(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    DraggableHudElementRegistry.renderAllEngineForeground(phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_LOGICAL_FOREGROUND, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                    if (xaeroWaypointHudWork) {
                        XaeroWaypointHudOverlay.renderForeground(textRenderer);
                    }
                    if (playerLocationHudWork) {
                        PlayerLocationHudOverlay.renderForeground(textRenderer);
                    }
                }
            } finally {
                SystemCursor.endFrame();
                ViewportContext.end(ctx);
            }
        });
        return true;
    }

    private static void renderHudAfterHotbar(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        UiDeferredScheduler.markHudExtracted();
        renderHudAfterHotbarInternal(ctx, tickCounter, true);
    }

    private static void renderHudAfterHotbarInternal(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, boolean appendMarker) {
        if (ClickGuiRenderer.suppressesBackgroundRendering()) return;
        if (!RuntimeGate.canRunHud()) return;
        boolean swapTooltipWork = SwapTooltip.hasWork();
        boolean targetHudWork = DraggableHudElementRegistry.hasEngineWidgetWork("target_hud");
        if (!swapTooltipWork && !targetHudWork) return;

        float tickProgress = TickDelta.tickProgress(tickCounter, false);
        TextRenderer textRenderer = TextRenderer.get();
        UiLayer layer = UiLayer.HUD_AFTER_MISC_OVERLAYS;

        FullScreenRenderer.ensureInit();
        ViewportContext.beginUnscaled(ctx);
        refreshHudFrameTiming(tickCounter);

        UiDeferredScheduler.withLayer(layer, () -> {
            SystemCursor.beginFrame(ctx);
            try (RenderPhaseScope hudPhase = CombatantRenderSystem.phase(RenderPhase.HUD_EFFECTS)) {
                // Raw pass
                if (swapTooltipWork) {
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    SwapTooltip.render();
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Logical pass
                if (targetHudWork) {
                    ViewportContext.beginUnscaledLogical(ctx);
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    DraggableHudElementRegistry.renderEngineWidget(
                            "target_hud",
                            CombatantRenderSystem.ui().drawContext(),
                            textRenderer,
                            ctx,
                            tickProgress
                    );
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }
            } finally {
                SystemCursor.endFrame();
                ViewportContext.end(ctx);
            }
        });
        if (appendMarker) {
            appendHudDeferredMarker(layer, ctx);
        }
    }

    private static void appendHudDeferredMarker(UiLayer layer, GuiGraphicsExtractor ctx) {
        if (!(ctx instanceof IGuiGraphics graphics)
                || !UiDeferredScheduler.markNewHudWork(layer)) return;
        ctx.nextStratum();
        graphics.combatant$addDeferredHudMarker(layer);
        ctx.nextStratum();
    }

    private static UiLayer deferredLayerForHudAnchor(HudAnchor phase) {
        if (phase == null) return UiLayer.BEFORE_VANILLA_GUI;
        return switch (phase) {
            case NONE -> UiLayer.BEFORE_VANILLA_GUI;
            case FIRST -> UiLayer.HUD_FIRST;
            case BEFORE_MISC_OVERLAYS -> UiLayer.HUD_BEFORE_MISC_OVERLAYS;
            case AFTER_MISC_OVERLAYS -> UiLayer.HUD_AFTER_MISC_OVERLAYS;
            case BEFORE_HOTBAR -> UiLayer.HUD_AFTER_MISC_OVERLAYS;
            case AFTER_BOSS_BAR -> UiLayer.HUD_AFTER_BOSS_BAR;
            case BEFORE_DEMO_TIMER -> UiLayer.HUD_BEFORE_DEMO_TIMER;
            case BEFORE_CHAT -> UiLayer.HUD_BEFORE_CHAT;
            case AFTER_SUBTITLES -> UiLayer.HUD_AFTER_SUBTITLES;
            case LAST -> UiLayer.HUD_LAST;
        };
    }

    private static boolean hasPlayerLocationHudWork(HudAnchor phase) {
        // Projected world HUD must remain under the vanilla/custom hotbar. BEFORE_HOTBAR is an
        // explicit extraction slot, so its deferred marker is emitted before CustomHotbar queues
        // its own replacement layer work.
        return phase == HudAnchor.BEFORE_HOTBAR && PlayerLocationHudOverlay.hasHudWork();
    }

    private static boolean hasXaeroWaypointHudWork(HudAnchor phase) {
        // Keep projected Xaero labels below the hotbar while retaining a dedicated extraction slot
        // after ordinary AFTER_MISC_OVERLAYS content. The BEFORE_HOTBAR marker drains this work
        // before CustomHotbar is extracted even though both use the same deferred HUD layer.
        if (phase != HudAnchor.BEFORE_HOTBAR) return false;
        if (!FabricLoader.getInstance().isModLoaded("xaerominimap")) return false;
        return XaeroWaypointHudOverlay.hasHudWork();
    }

    private static boolean hasWidgetWork(HudAnchor anchor, HudRenderSpace space, boolean foreground) {
        boolean staticWork = StaticHudElementRegistry.hasEngineWork(anchor, space, foreground);
        boolean draggableWork = space == HudRenderSpace.UNSCALED_LOGICAL
                && DraggableHudElementRegistry.hasEngineWork(anchor, foreground);
        return staticWork || draggableWork;
    }
}
