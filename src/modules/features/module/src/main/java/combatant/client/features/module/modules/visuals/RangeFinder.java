/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;

import static combatant.client.features.theme.Theme.theme;

@ModuleInfo(
        id = "rangefinder",
        displayName = "RangeFinder",
        category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC,
        description = "module.rangefinder.description")
@HudPlacement(HudAnchor.LAST)
public final class RangeFinder extends Module implements HudRenderContributions.Contributor {
    @SettingId("blocks") private final BooleanValue blocks = new BooleanValue("rangeFinderBlocks", true);
    @SettingId("entities") private final BooleanValue entities = new BooleanValue("rangeFinderEntities", true);
    @SettingId("decimals") private final NumberValue<Integer> decimals = new NumberValue<>("rangeFinderDecimals", 1, 0, 2);
    @SettingId("offset") private final NumberValue<Integer> offset = new NumberValue<>("rangeFinderOffset", 20, 10, 80);

    private final RangeFinderReadout readout = new RangeFinderReadout();

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer fallback, GuiGraphicsExtractor ctx, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc.level == null || mc.player == null || ClientScreen.current(mc) != null
                || !mc.options.getCameraType().isFirstPerson()) return;

        Entity camera = mc.getCameraEntity();
        HitResult hit = mc.hitResult;
        if (camera == null || hit == null || !RangeFinderReadout.accepts(hit.getType(), blocks.get(), entities.get())) return;

        double distance = camera.getEyePosition(tickDelta).distanceTo(hit.getLocation());
        if (!Double.isFinite(distance)) return;
        String label = readout.label(distance, decimals.get());
        float scale = ViewportContext.getScaleFactor();
        TextRenderer font = BuiltinFontCatalog.MONTSERRAT_SEMI_BOLD.renderer(fallback);
        font.begin(TextSizing.scaleForSize(8.0f * scale), false, false);
        try {
            double x = (mc.getWindow().getWidth() - font.getWidth(label, false)) * 0.5;
            double y = mc.getWindow().getHeight() * 0.5 + offset.get() * scale;
            font.renderOutlined(label, x, y, new RenderColor(theme().accent()), 0.65f * scale, 1.0f);
        } finally {
            font.end();
        }
    }
}
