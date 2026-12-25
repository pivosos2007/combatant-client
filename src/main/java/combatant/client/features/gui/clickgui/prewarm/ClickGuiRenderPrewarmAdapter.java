/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.prewarm;

import combatant.client.addon.ClickGuiSectionManager;
import combatant.client.config.values.PickerMode;
import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.layout.screen.modules.ModulesMenuCategory;
import combatant.client.features.gui.clickgui.layout.screen.settings.MenuScreen;
import combatant.client.features.gui.clickgui.picker.PickerCatalogFactory;
import combatant.client.features.gui.clickgui.picker.PickerEntryData;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.prewarm.RenderPrewarmContributors;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/** Connects ClickGUI-owned warmup work to the render-engine prewarm lifecycle. */
@ClientService
public final class ClickGuiRenderPrewarmAdapter implements ClientServiceProvider {
    private static final int PREWARM_ORDER = 100;
    private static final List<String> CORE_GUI_SVG_USAGE_HINTS = List.of(
            "arrow", "check", "save", "x", "palette", "brush", "paintbrush", "copy",
            "trash", "folder-cog", "folder-pen", "copyleft", "user-pen", "columns-3-cog"
    );

    public ClickGuiRenderPrewarmAdapter() {
    }

    @Override
    public void start(OwnerScope owner) {
        RenderPrewarmContributors.registerCpuWarmup(owner, PREWARM_ORDER, resources -> {
            ClickGuiSectionManager.prewarm();
            return RenderPrewarmContributors.CpuStats.ZERO;
        });
        RenderPrewarmContributors.registerUiWarmup(owner, PREWARM_ORDER, ClickGuiRenderer::prewarmUiObjects);
        RenderPrewarmContributors.registerCatalogWarmup(owner, new PickerCatalogWarmup());

        CoreGuiCollector collector = new CoreGuiCollector();
        Events.BUS.register(owner, collector);
        owner.own(() -> Events.BUS.unregister(collector));

        HudRenderContributions.registerBackgroundGate(owner, ClickGuiRenderer::suppressesBackgroundRendering);
    }

    private static final class CoreGuiCollector {
        @EventHandler(priority = 1001)
        private void onCollect(RenderPrewarmCollectEvent event) {
            event.font("Onest", 400)
                    .font("Onest", 500)
                    .font("Onest", 700)
                    .font("Inter", 400)
                    .font("Inter", 700)
                    .font("Montserrat", 500)
                    .font("Montserrat", 700);

            for (ModulesMenuCategory category : ModulesMenuCategory.values()) {
                event.svg(category.icon());
            }
            for (MenuScreen.Category category : MenuScreen.Category.values()) {
                if (category.svgIcon()) {
                    event.svg(category.token());
                }
            }
            for (String svgHint : CORE_GUI_SVG_USAGE_HINTS) {
                event.svg(svgHint);
            }
        }
    }

    private static final class PickerCatalogWarmup implements RenderPrewarmContributors.CatalogWarmup {
        private static final int ITEM_LIMIT = 64;
        private static final int BLOCK_LIMIT = 32;

        @Override
        public boolean prepare() {
            return PickerCatalogFactory.prewarmAsync();
        }

        @Override
        public int catalogCount() {
            return 2;
        }

        @Override
        public int itemLimit(int catalog) {
            return switch (catalog) {
                case 0 -> ITEM_LIMIT;
                case 1 -> BLOCK_LIMIT;
                default -> 0;
            };
        }

        @Override
        public List<ItemStack> completedItems(int catalog, int limit) {
            if (limit <= 0) return List.of();
            PickerMode mode = switch (catalog) {
                case 0 -> PickerMode.ITEMS;
                case 1 -> PickerMode.BLOCKS;
                default -> null;
            };
            if (mode == null) return List.of();
            List<PickerEntryData> entries = PickerCatalogFactory.completedEntries(mode);
            if (entries == null) return null;
            List<ItemStack> stacks = new ArrayList<>(Math.min(limit, entries.size()));
            for (int i = 0; i < entries.size() && stacks.size() < limit; i++) {
                ItemStack stack = entries.get(i).stack();
                if (stack != null && !stack.isEmpty()) stacks.add(stack);
            }
            return List.copyOf(stacks);
        }

        @Override
        public void invalidate() {
            PickerCatalogFactory.invalidateAsyncCaches();
        }
    }
}
