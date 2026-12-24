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
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static combatant.client.features.theme.Theme.theme;

@ModuleInfo(id = "compass", displayName = "Compass", aliases = {"Direction"},
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.compass.description")
@HudPlacement(HudAnchor.LAST)
public final class Compass extends Module implements HudRenderContributions.Contributor {
    private static final String[] DIRECTIONS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] DEGREES = new String[360];
    static {
        for (int i = 0; i < DEGREES.length; i++) DEGREES[i] = i + "°";
    }

    @SettingId("offset") private final NumberValue<Integer> offset = new NumberValue<>("compassOffset", 36, 0, 180);
    @SettingId("degrees") private final BooleanValue showDegrees = new BooleanValue("compassDegrees", true);

    static float heading(float yaw) {
        float value = (yaw + 180f) % 360f;
        return value < 0 ? value + 360f : value;
    }

    static String label(int bearing) {
        return DIRECTIONS[Math.floorMod(bearing, 360) / 45];
    }

    static String degrees(float heading) {
        return DEGREES[Math.round(heading) % 360];
    }

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer fallback, GuiGraphicsExtractor ctx, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc.level == null || mc.player == null || ClientScreen.current(mc) != null) return;
        float bearing = heading(mc.gameRenderer.mainCamera().yRot());
        if (!Float.isFinite(bearing)) return;
        float center = mc.getWindow().getWidth() * 0.5f;
        float scale = Math.min(ViewportContext.getScaleFactor(), center / 100f);
        if (scale <= 0) return;
        float top = Math.max(0, Math.min(offset.get() * scale, mc.getWindow().getHeight() - 36 * scale));
        int accent = theme().accent() | 0xFF000000;
        renderer.submit(UiBoxComponent.roundedRect(center - 97 * scale, top, 194 * scale, 20 * scale,
                6 * scale, 0xBB0B1019));
        if (showDegrees.get()) {
            renderer.submit(UiBoxComponent.roundedRect(center - 16 * scale, top + 21 * scale,
                    32 * scale, 13 * scale, 4 * scale, 0xD00B1019));
        }

        // Leave bearings unwrapped while positioning ticks so north scrolls continuously.
        int first = (int) Math.ceil((bearing - 60) / 5) * 5;
        for (int angle = first; angle <= bearing + 60; angle += 5) {
            float x = center + (angle - bearing) * 1.4f * scale;
            float height = (angle % 15 == 0 ? 4 : 2) * scale;
            renderer.submit(UiRectComponent.fill(x - 0.5f * scale, top + 17 * scale - height,
                    scale, height, angle % 45 == 0 ? accent : 0x95D9E5EF));
        }
        renderer.submit(UiRectComponent.fill(center - scale, top + 12 * scale, 2 * scale, 8 * scale, accent));

        TextRenderer font = BuiltinFontCatalog.MONTSERRAT_SEMI_BOLD.renderer(fallback);
        font.begin(TextSizing.scaleForSize(8f * scale), false, false);
        try {
            for (int angle = (int) Math.ceil((bearing - 60) / 45) * 45; angle <= bearing + 60; angle += 45) {
                float x = center + (angle - bearing) * 1.4f * scale;
                String text = label(angle);
                int color = angle % 360 == 0 ? accent : 0xFFF1F5FA;
                font.render(text, x - font.getWidth(text, false) / 2, top + 7 * scale - font.getHeight() / 2,
                        new RenderColor(color), false);
            }
            if (showDegrees.get()) {
                String text = degrees(bearing);
                font.render(text, center - font.getWidth(text, false) / 2, top + 27.5 * scale - font.getHeight() / 2,
                        new RenderColor(0xFFF1F5FA), false);
            }
        } finally {
            font.end();
        }
    }
}
