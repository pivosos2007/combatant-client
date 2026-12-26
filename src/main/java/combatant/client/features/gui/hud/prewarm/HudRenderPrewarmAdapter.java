/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.prewarm;

import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.AbstractHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.impl.SwapTooltip;
import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.hud.HudRenderSpace;
import combatant.client.render.engine.prewarm.RenderPrewarmContributors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.server.packs.resources.ResourceManager;

/** Connects HUD scripts, widgets, overlays and special widgets to engine-owned hooks. */
@ClientService
public final class HudRenderPrewarmAdapter implements ClientServiceProvider {
    private static final int CPU_ORDER = 200;
    private static final int HOOK_ORDER = 100;

    public HudRenderPrewarmAdapter() {
    }

    @Override
    public void start(OwnerScope owner) {
        RenderPrewarmContributors.registerCpuWarmup(owner, CPU_ORDER, this::prewarmScripts);

        EnabledHudCollector collector = new EnabledHudCollector();
        Events.BUS.register(owner, collector);
        owner.own(() -> Events.BUS.unregister(collector));

        HudRenderContributions.registerWidgetLayer(owner, HOOK_ORDER, new HudWidgetLayer());
        HudRenderContributions.registerAfterHotbar(owner, HOOK_ORDER, new HudAfterHotbarLayer());
    }

    private RenderPrewarmContributors.CpuStats prewarmScripts(ResourceManager resources) {
        if (resources == null) return RenderPrewarmContributors.CpuStats.ZERO;
        var stats = HudScriptLayouts.prewarmRegistered(resources);
        return new RenderPrewarmContributors.CpuStats(stats.changed(), stats.unchanged(), stats.errors());
    }

    private static final class EnabledHudCollector {
        @EventHandler(priority = 1000)
        private void onCollect(RenderPrewarmCollectEvent event) {
            for (DraggableHudElement element : DraggableHudElementRegistry.getWidgets()) {
                if (element == null || !element.isEnabled()) continue;
                try {
                    element.collectRenderPrewarm(event);
                } catch (RuntimeException failure) {
                    DebugLog.warnOnce("hud-prewarm:" + element.getId(), "HUD element prewarm failed", failure);
                }
            }
            for (AbstractHudElement element : StaticHudElementRegistry.getAll()) {
                if (element == null || !element.isEnabled()) continue;
                try {
                    element.collectRenderPrewarm(event);
                } catch (RuntimeException failure) {
                    DebugLog.warnOnce("hud-prewarm:" + element.getId(), "HUD element prewarm failed", failure);
                }
            }
        }
    }

    private static final class HudWidgetLayer implements HudRenderContributions.WidgetLayer {
        @Override
        public boolean hasWork(HudAnchor anchor, HudRenderSpace space, boolean foreground) {
            boolean staticWork = StaticHudElementRegistry.hasEngineWork(anchor, space, foreground);
            boolean draggableWork = space == HudRenderSpace.UNSCALED_LOGICAL
                    && DraggableHudElementRegistry.hasEngineWork(anchor, foreground);
            return staticWork || draggableWork;
        }

        @Override
        public void render(HudAnchor anchor, HudRenderSpace space, boolean foreground,
                           UiDrawContext renderer, TextRenderer text,
                           GuiGraphicsExtractor graphics, float tickDelta) {
            if (foreground) {
                StaticHudElementRegistry.renderAllEngineForeground(anchor, space, renderer, text, graphics, tickDelta);
                if (space == HudRenderSpace.UNSCALED_LOGICAL) {
                    DraggableHudElementRegistry.renderAllEngineForeground(anchor, renderer, text, graphics, tickDelta);
                }
            } else {
                StaticHudElementRegistry.renderAllEngine(anchor, space, renderer, text, graphics, tickDelta);
                if (space == HudRenderSpace.UNSCALED_LOGICAL) {
                    DraggableHudElementRegistry.renderAllEngine(anchor, renderer, text, graphics, tickDelta);
                }
            }
        }

        @Override
        public void renderNativeOverlays(HudAnchor anchor, GuiGraphicsExtractor graphics) {
            DraggableHudElementRegistry.renderNativeHudOverlays(anchor, graphics);
        }
    }

    private static final class HudAfterHotbarLayer implements HudRenderContributions.AfterHotbarLayer {
        @Override
        public boolean hasRawWork() {
            return SwapTooltip.hasWork();
        }

        @Override
        public void renderRaw(UiDrawContext renderer, TextRenderer text,
                              GuiGraphicsExtractor graphics, float tickDelta) {
            SwapTooltip.render();
        }

        @Override
        public boolean hasLogicalWork() {
            return DraggableHudElementRegistry.hasEngineWidgetWork("target_hud");
        }

        @Override
        public void renderLogical(UiDrawContext renderer, TextRenderer text,
                                  GuiGraphicsExtractor graphics, float tickDelta) {
            DraggableHudElementRegistry.renderEngineWidget("target_hud", renderer, text, graphics, tickDelta);
        }
    }
}
