/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.modules.feedback.DamageFeedback;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.math.ColorMath;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDragOverlayComponent;
import combatant.client.render.engine.text.TextRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;

@ModuleInfo(id = "hitmarker", displayName = "HitMarker", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.hitmarker.description")
@HudPlacement(HudAnchor.LAST)
public class HitMarker extends Module implements HudRenderContributions.Contributor {
    @SettingId("color") private final RGBAColorValue color = new RGBAColorValue("hitMarkerColor", "#FFFFFFFF");
    @SettingId("gap") private final NumberValue<Integer> gap = new NumberValue<>("hitMarkerGap", 4, 1, 16);
    @SettingId("length") private final NumberValue<Integer> length = new NumberValue<>("hitMarkerLength", 4, 1, 12);
    @SettingId("duration") private final NumberValue<Integer> duration = new NumberValue<>("hitMarkerDuration", 240, 80, 800);
    @SettingId("mobs") private final BooleanValue mobs = new BooleanValue("hitMarkerMobs", true);

    private final DamageFeedback feedback = new DamageFeedback();
    private volatile long started = -1;

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!isEnabled()) return;
        feedback.receive(event, (target, local) -> {
            if (local && (mobs.get() || target instanceof Player)) started = Util.getMillis();
        });
    }

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer text, GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || started < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return;
        float remaining = remaining(Util.getMillis() - started, duration.get());
        if (remaining <= 0) return;
        float scale = ViewportContext.getScaleFactor();
        float x = mc.getWindow().getWidth() * 0.5f;
        float y = mc.getWindow().getHeight() * 0.5f;
        float inner = (gap.get() + 3f * remaining * remaining * remaining) * scale;
        float outer = inner + length.get() * scale;
        int argb = color.getArgb();
        float opacity = remaining * (2f - remaining);
        int tint = ColorMath.colorWithAlpha(argb, Math.round((argb >>> 24) * opacity));
        int shadow = ColorMath.colorWithAlpha(0, Math.round((tint >>> 24) * 0.55f));
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dy = -1; dy <= 1; dy += 2) {
                float x1 = x + dx * inner, y1 = y + dy * inner;
                float x2 = x + dx * outer, y2 = y + dy * outer;
                renderer.submit(UiDragOverlayComponent.line(x1, y1, x2, y2, 2.4f * scale, false, shadow));
                renderer.submit(UiDragOverlayComponent.line(x1, y1, x2, y2, 1.3f * scale, false, tint));
            }
        }
    }

    static float remaining(long elapsed, int duration) {
        return elapsed < 0 || elapsed >= duration ? 0f : 1f - (float) elapsed / duration;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    private void reset() {
        feedback.reset();
        started = -1;
    }
}
