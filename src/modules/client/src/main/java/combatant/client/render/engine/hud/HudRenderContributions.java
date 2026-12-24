/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.hud;

import combatant.client.addon.AddonRenderPipelineManager;
import combatant.client.api.v0.render.CombatantRenderStage;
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
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.logging.DebugLog;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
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

    /** Feature-owned HUD widget surface rendered inside the ordinary HUD pass order. */
    public interface WidgetLayer {
        boolean hasWork(HudAnchor anchor, HudRenderSpace space, boolean foreground);

        void render(HudAnchor anchor, HudRenderSpace space, boolean foreground,
                    UiDrawContext renderer, TextRenderer text, GuiGraphicsExtractor graphics, float tickDelta);

        default void renderNativeOverlays(HudAnchor anchor, GuiGraphicsExtractor graphics) { }
    }

    /** Projected overlay whose background runs before addon callbacks and foreground after them. */
    public interface LogicalOverlay {
        boolean hasWork(HudAnchor anchor);

        void renderBackground(HudAnchor anchor, UiDrawContext renderer, TextRenderer text, float tickDelta);

        void renderForeground(HudAnchor anchor, TextRenderer text);
    }

    /** Feature-owned HUD effects rendered in the dedicated after-hotbar phase. */
    public interface AfterHotbarLayer {
        boolean hasRawWork();

        void renderRaw(UiDrawContext renderer, TextRenderer text, GuiGraphicsExtractor graphics, float tickDelta);

        boolean hasLogicalWork();

        void renderLogical(UiDrawContext renderer, TextRenderer text, GuiGraphicsExtractor graphics, float tickDelta);
    }

    private record Entry(OwnerScope owner, Participant participant, HudAnchor anchor, HudRenderSpace space) { }
    private record OrderedEntry<T>(OwnerScope owner, int order, long sequence, T handler) { }
    private record GateEntry(OwnerScope owner, long sequence, BooleanSupplier gate) { }

    private static final Map<OwnerScope, Entry> ENTRIES = new LinkedHashMap<>();
    private static final Entry[] EMPTY = new Entry[0];
    private static final int SPACE_COUNT = HudRenderSpace.values().length;
    private static final int GROUP_COUNT = HudAnchor.values().length * SPACE_COUNT;
    private static final Entry[][] main = new Entry[GROUP_COUNT][];
    private static final Entry[][] foreground = new Entry[GROUP_COUNT][];

    private static final Object HOOK_LOCK = new Object();
    private static final Comparator<OrderedEntry<?>> HOOK_ORDER =
            Comparator.comparingInt(OrderedEntry<?>::order).thenComparingLong(OrderedEntry::sequence);
    private static final List<OrderedEntry<WidgetLayer>> WIDGET_HOOKS = new ArrayList<>();
    private static final List<OrderedEntry<LogicalOverlay>> LOGICAL_HOOKS = new ArrayList<>();
    private static final List<OrderedEntry<AfterHotbarLayer>> AFTER_HOTBAR_HOOKS = new ArrayList<>();
    private static final List<GateEntry> BACKGROUND_GATES = new ArrayList<>();
    private static long hookSequence;
    private static volatile List<OrderedEntry<WidgetLayer>> widgetHooks = List.of();
    private static volatile List<OrderedEntry<LogicalOverlay>> logicalHooks = List.of();
    private static volatile List<OrderedEntry<AfterHotbarLayer>> afterHotbarHooks = List.of();
    private static volatile List<GateEntry> backgroundGates = List.of();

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

    public static void registerWidgetLayer(OwnerScope owner, int order, WidgetLayer layer) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(layer, "layer");
        owner.requireOpen();
        synchronized (HOOK_LOCK) {
            requireUniqueOwner(WIDGET_HOOKS, owner, "HUD widget layer");
            OrderedEntry<WidgetLayer> entry = new OrderedEntry<>(owner, order, hookSequence++, layer);
            owner.own(() -> unregisterWidgetLayer(entry));
            WIDGET_HOOKS.add(entry);
            WIDGET_HOOKS.sort(HOOK_ORDER);
            widgetHooks = List.copyOf(WIDGET_HOOKS);
        }
    }

    public static void registerLogicalOverlay(OwnerScope owner, int order, LogicalOverlay overlay) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(overlay, "overlay");
        owner.requireOpen();
        synchronized (HOOK_LOCK) {
            requireUniqueOwner(LOGICAL_HOOKS, owner, "HUD logical overlay");
            OrderedEntry<LogicalOverlay> entry = new OrderedEntry<>(owner, order, hookSequence++, overlay);
            owner.own(() -> unregisterLogicalOverlay(entry));
            LOGICAL_HOOKS.add(entry);
            LOGICAL_HOOKS.sort(HOOK_ORDER);
            logicalHooks = List.copyOf(LOGICAL_HOOKS);
        }
    }

    public static void registerAfterHotbar(OwnerScope owner, int order, AfterHotbarLayer layer) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(layer, "layer");
        owner.requireOpen();
        synchronized (HOOK_LOCK) {
            requireUniqueOwner(AFTER_HOTBAR_HOOKS, owner, "HUD after-hotbar layer");
            OrderedEntry<AfterHotbarLayer> entry = new OrderedEntry<>(owner, order, hookSequence++, layer);
            owner.own(() -> unregisterAfterHotbar(entry));
            AFTER_HOTBAR_HOOKS.add(entry);
            AFTER_HOTBAR_HOOKS.sort(HOOK_ORDER);
            afterHotbarHooks = List.copyOf(AFTER_HOTBAR_HOOKS);
        }
    }

    public static void registerBackgroundGate(OwnerScope owner, BooleanSupplier gate) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(gate, "gate");
        owner.requireOpen();
        synchronized (HOOK_LOCK) {
            for (GateEntry existing : BACKGROUND_GATES) {
                if (existing.owner() == owner) throw duplicate("HUD background gate", owner);
            }
            GateEntry entry = new GateEntry(owner, hookSequence++, gate);
            owner.own(() -> unregisterBackgroundGate(entry));
            BACKGROUND_GATES.add(entry);
            backgroundGates = List.copyOf(BACKGROUND_GATES);
        }
    }

    private static <T> void requireUniqueOwner(List<OrderedEntry<T>> entries, OwnerScope owner, String kind) {
        for (OrderedEntry<T> entry : entries) {
            if (entry.owner() == owner) throw duplicate(kind, owner);
        }
    }

    private static IllegalStateException duplicate(String kind, OwnerScope owner) {
        return new IllegalStateException("Duplicate " + kind + ": " + owner.type().getName());
    }

    private static void unregisterWidgetLayer(OrderedEntry<WidgetLayer> entry) {
        synchronized (HOOK_LOCK) {
            if (WIDGET_HOOKS.remove(entry)) widgetHooks = List.copyOf(WIDGET_HOOKS);
        }
    }

    private static void unregisterLogicalOverlay(OrderedEntry<LogicalOverlay> entry) {
        synchronized (HOOK_LOCK) {
            if (LOGICAL_HOOKS.remove(entry)) logicalHooks = List.copyOf(LOGICAL_HOOKS);
        }
    }

    private static void unregisterAfterHotbar(OrderedEntry<AfterHotbarLayer> entry) {
        synchronized (HOOK_LOCK) {
            if (AFTER_HOTBAR_HOOKS.remove(entry)) afterHotbarHooks = List.copyOf(AFTER_HOTBAR_HOOKS);
        }
    }

    private static void unregisterBackgroundGate(GateEntry entry) {
        synchronized (HOOK_LOCK) {
            if (BACKGROUND_GATES.remove(entry)) backgroundGates = List.copyOf(BACKGROUND_GATES);
        }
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

    static boolean hasWidgetWork(HudAnchor anchor, HudRenderSpace space, boolean foreground) {
        for (OrderedEntry<WidgetLayer> entry : widgetHooks) {
            if (!entry.owner().isActive()) continue;
            try {
                if (entry.handler().hasWork(anchor, space, foreground)) return true;
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "widget work query", failure);
            }
        }
        return false;
    }

    static void renderWidgetHooks(HudAnchor anchor, HudRenderSpace space, boolean foreground,
                                  UiDrawContext renderer, TextRenderer text,
                                  GuiGraphicsExtractor graphics, float tickDelta) {
        for (OrderedEntry<WidgetLayer> entry : widgetHooks) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().render(anchor, space, foreground, renderer, text, graphics, tickDelta);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "widget render", failure);
            }
        }
    }

    static void renderNativeHudOverlays(HudAnchor anchor, GuiGraphicsExtractor graphics) {
        for (OrderedEntry<WidgetLayer> entry : widgetHooks) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().renderNativeOverlays(anchor, graphics);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "native overlay render", failure);
            }
        }
    }

    static boolean hasLogicalOverlayWork(HudAnchor anchor) {
        return !activeLogicalOverlays(anchor).isEmpty();
    }

    private static List<OrderedEntry<LogicalOverlay>> activeLogicalOverlays(HudAnchor anchor) {
        List<OrderedEntry<LogicalOverlay>> hooks = logicalHooks;
        if (hooks.isEmpty()) return List.of();
        ArrayList<OrderedEntry<LogicalOverlay>> active = null;
        for (OrderedEntry<LogicalOverlay> entry : hooks) {
            if (!entry.owner().isActive()) continue;
            try {
                if (!entry.handler().hasWork(anchor)) continue;
                if (active == null) active = new ArrayList<>(2);
                active.add(entry);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "logical overlay work query", failure);
            }
        }
        return active == null ? List.of() : active;
    }

    private static void renderLogicalOverlaysBackground(List<OrderedEntry<LogicalOverlay>> hooks,
                                                        HudAnchor anchor, UiDrawContext renderer,
                                                        TextRenderer text, float tickDelta) {
        for (OrderedEntry<LogicalOverlay> entry : hooks) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().renderBackground(anchor, renderer, text, tickDelta);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "logical overlay background", failure);
            }
        }
    }

    private static void renderLogicalOverlaysForeground(List<OrderedEntry<LogicalOverlay>> hooks,
                                                        HudAnchor anchor, TextRenderer text) {
        for (OrderedEntry<LogicalOverlay> entry : hooks) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().renderForeground(anchor, text);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "logical overlay foreground", failure);
            }
        }
    }

    static boolean hasAfterHotbarWork() {
        for (OrderedEntry<AfterHotbarLayer> entry : afterHotbarHooks) {
            if (!entry.owner().isActive()) continue;
            try {
                if (entry.handler().hasRawWork() || entry.handler().hasLogicalWork()) return true;
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "after-hotbar work query", failure);
            }
        }
        return false;
    }

    private static List<OrderedEntry<AfterHotbarLayer>> activeAfterHotbar(boolean raw) {
        List<OrderedEntry<AfterHotbarLayer>> hooks = afterHotbarHooks;
        if (hooks.isEmpty()) return List.of();
        ArrayList<OrderedEntry<AfterHotbarLayer>> active = null;
        for (OrderedEntry<AfterHotbarLayer> entry : hooks) {
            if (!entry.owner().isActive()) continue;
            try {
                boolean work = raw ? entry.handler().hasRawWork() : entry.handler().hasLogicalWork();
                if (!work) continue;
                if (active == null) active = new ArrayList<>(1);
                active.add(entry);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "after-hotbar work query", failure);
            }
        }
        return active == null ? List.of() : active;
    }

    private static void renderAfterHotbarRaw(List<OrderedEntry<AfterHotbarLayer>> hooks,
                                             UiDrawContext renderer, TextRenderer text,
                                             GuiGraphicsExtractor graphics, float tickDelta) {
        for (OrderedEntry<AfterHotbarLayer> entry : hooks) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().renderRaw(renderer, text, graphics, tickDelta);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "after-hotbar raw render", failure);
            }
        }
    }

    private static void renderAfterHotbarLogical(List<OrderedEntry<AfterHotbarLayer>> hooks,
                                                 UiDrawContext renderer, TextRenderer text,
                                                 GuiGraphicsExtractor graphics, float tickDelta) {
        for (OrderedEntry<AfterHotbarLayer> entry : hooks) {
            if (!entry.owner().isActive()) continue;
            try {
                entry.handler().renderLogical(renderer, text, graphics, tickDelta);
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "after-hotbar logical render", failure);
            }
        }
    }

    static boolean suppressesBackgroundRendering() {
        for (GateEntry entry : backgroundGates) {
            if (!entry.owner().isActive()) continue;
            try {
                if (entry.gate().getAsBoolean()) return true;
            } catch (RuntimeException failure) {
                warnHook(entry.owner(), "background gate", failure);
            }
        }
        return false;
    }

    private static void warnHook(OwnerScope owner, String phase, RuntimeException failure) {
        DebugLog.warnOnce("hud-hook:" + owner.type().getName() + ":" + phase,
                "HUD %s hook failed", phase, failure);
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
                ctx -> renderAtAnchor(HudAnchor.FIRST, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("combatant", "hud_last"),
                ctx -> renderAtAnchor(HudAnchor.LAST, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_misc"),
                ctx -> renderAtAnchor(HudAnchor.BEFORE_MISC_OVERLAYS, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_misc"),
                ctx -> renderAtAnchor(HudAnchor.AFTER_MISC_OVERLAYS, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_hotbar"),
                ctx -> renderAtAnchor(HudAnchor.BEFORE_HOTBAR, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.SLEEP,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_boss"),
                ctx -> renderAtAnchor(HudAnchor.AFTER_BOSS_BAR, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.DEMO_TIMER,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_demo"),
                ctx -> renderAtAnchor(HudAnchor.BEFORE_DEMO_TIMER, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_chat"),
                ctx -> renderAtAnchor(HudAnchor.BEFORE_CHAT, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.SUBTITLES,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_subtitles"),
                ctx -> renderAtAnchor(HudAnchor.AFTER_SUBTITLES, ctx, ctx.deltaTracker())
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_hotbar"),
                ctx -> renderHudAfterHotbar(ctx, ctx.deltaTracker())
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
        if (suppressesBackgroundRendering()) return;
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
        if (!UiDeferredScheduler.needsHudFallback(true)) return;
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
                && !suppressesBackgroundRendering() && RuntimeGate.canRunHud();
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
            renderNativeHudOverlays(anchor, ctx);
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
        List<OrderedEntry<LogicalOverlay>> activeLogical = activeLogicalOverlays(phase);
        boolean logicalOverlayWork = !activeLogical.isEmpty();
        boolean logicalMain = (contributionLogicalMain || hasWidgetWork(phase, HudRenderSpace.UNSCALED_LOGICAL, false))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_LOGICAL)
                || logicalOverlayWork;
        boolean rawForeground = (contributionRawForeground || hasWidgetWork(phase, HudRenderSpace.UNSCALED, true))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_RAW_FOREGROUND);
        boolean scaledForeground = (contributionScaledForeground || hasWidgetWork(phase, HudRenderSpace.SCALED, true))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_SCALED_FOREGROUND);
        boolean logicalForeground = (contributionLogicalForeground || hasWidgetWork(phase, HudRenderSpace.UNSCALED_LOGICAL, true))
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_LOGICAL_FOREGROUND)
                || logicalOverlayWork;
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
                    renderWidgetHooks(phase, HudRenderSpace.UNSCALED, false, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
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
                    renderWidgetHooks(phase, HudRenderSpace.SCALED, false, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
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
                    renderWidgetHooks(phase, HudRenderSpace.UNSCALED_LOGICAL, false, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    renderLogicalOverlaysBackground(activeLogical, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, tickProgress);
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
                    renderWidgetHooks(phase, HudRenderSpace.UNSCALED, true, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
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
                    renderWidgetHooks(phase, HudRenderSpace.SCALED, true, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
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
                    renderWidgetHooks(phase, HudRenderSpace.UNSCALED_LOGICAL, true, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_LOGICAL_FOREGROUND, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                    renderLogicalOverlaysForeground(activeLogical, phase, textRenderer);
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
        if (suppressesBackgroundRendering()) return;
        if (!RuntimeGate.canRunHud()) return;
        List<OrderedEntry<AfterHotbarLayer>> activeRaw = activeAfterHotbar(true);
        List<OrderedEntry<AfterHotbarLayer>> activeLogical = activeAfterHotbar(false);
        if (activeRaw.isEmpty() && activeLogical.isEmpty()) return;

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
                if (!activeRaw.isEmpty()) {
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    renderAfterHotbarRaw(activeRaw, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Logical pass
                if (!activeLogical.isEmpty()) {
                    ViewportContext.beginUnscaledLogical(ctx);
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    renderAfterHotbarLogical(activeLogical, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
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

}
