/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.config.common.CommonSettingSchemas;
import combatant.client.config.values.*;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudGlobalConfig;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.relations.CategoryService;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.util.player.PlayerHealthResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import static combatant.client.features.theme.Theme.theme;

/**
 * Player radar widget with a rectangular map and text list.
 */
@HudElementRegister(order = 140)
public final class Radar extends DraggableHudElement {

    {
        defaultLayout(1666.0f, 17.915222f);
    }


    private static final float BASE_RADIUS = 6f;
    private static final float BASE_LINE_W = 1.0f;
    private static final float BASE_PAD = 3f;
    private static final float BLIP_SIZE = 4f;
    private static final float BLIP_MARGIN = 6f;
    private static final float TEXT_SCALE_MULT = 0.6f;
    private static final String FIELD_KEY_PREFIX = "radar_field_";
    private static final Field[] FIELD_OPTIONS = {
            Field.NAME,
            Field.HP,
            Field.DISTANCE,
            Field.PING,
            Field.NONE
    };
    private final Minecraft mc = Minecraft.getInstance();
    private final HudGlobalConfig hud = HudGlobalConfig.get();
    private final ModeValue surfaceMaterial =
            common(mode("radar_surface_material", HudMaterialChoice.DEFAULT, HudMaterialChoice.OPTIONS), CommonSettingSchemas.HUD_SURFACE_MATERIAL);
    private final EnumValue<Mode> mode =
            enumSetting("radar_mode", Mode.RECT, Mode.RECT, Mode.TEXT);
    private final EnumValue<ColorMode> colorMode =
            enumSetting("radar_color_mode", ColorMode.SYNC, ColorMode.SYNC, ColorMode.CUSTOM);
    private final NumberValue<Double> size =
            num("radar_size", 217.27, 20.0, 300.0);
    private final RGBAColorValue bgColor =
            visibleWhen(color("radar_bg_color", "#CC101010"), () -> this.colorMode.get() == ColorMode.CUSTOM);
    private final NumberValue<Integer> bgAlpha =
            visibleWhen(num("radar_bg_alpha", 109, 0, 255), () -> this.colorMode.get() == ColorMode.SYNC);
    private final RGBColorValue textColor =
            visibleWhen(colorNoAlpha("radar_text_color", "#FFFFFF"), () -> this.mode.get() == Mode.TEXT && this.colorMode.get() == ColorMode.CUSTOM);
    private final EnumValue<Field> field1 =
            visibleWhen(fieldSlot(1, Field.NAME), () -> this.mode.get() == Mode.TEXT);
    private final EnumValue<Field> field2 =
            visibleWhen(fieldSlot(2, Field.HP), () -> this.mode.get() == Mode.TEXT);
    private final EnumValue<Field> field3 =
            visibleWhen(fieldSlot(3, Field.PING), () -> this.mode.get() == Mode.TEXT);
    private final EnumValue<Field> field4 =
            visibleWhen(fieldSlot(4, Field.NONE), () -> this.mode.get() == Mode.TEXT);
    private final EnumValue<Field> field5 =
            visibleWhen(fieldSlot(5, Field.NONE), () -> this.mode.get() == Mode.TEXT);
    private final BooleanValue blur =
            bool("radar_blur", true);
    private final NumberValue<Integer> blurAlpha =
            visibleWhen(num("radar_blur_alpha", 255, 0, 255), () -> this.blur.get());
    private final BooleanValue gradient =
            visibleWhen(bool("radar_gradient", false), () -> this.colorMode.get() == ColorMode.SYNC);

    public Radar() {
        super("radar", "Radar", "hud.draggable.radar.description", false);
    }

    private EnumValue<Field> fieldSlot(int slot, Field def) {
        return enumSetting(FIELD_KEY_PREFIX + slot, def, FIELD_OPTIONS);
    }

    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
    }


    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        this.x = 120f;
        this.y = 120f;
    }

    @Override
    public boolean usesEngineRenderer() {
        return true;
    }

    @Override
    public void renderEngine(UiDrawContext renderer,
                             TextRenderer textRenderer,
                             GuiGraphicsExtractor ctx,
                             float tickDelta,
                             int screenW,
                             int screenH) {
        boolean preview = DraggableHudElementRegistry.isForceVisible();
        if (mc == null && !preview) {
            width = 0f;
            height = 0f;
            return;
        }
        if (!preview && !isEnabled()) {
            width = 0f;
            height = 0f;
            return;
        }

        if (mode.get() == Mode.TEXT) {
            renderTextMode(textRenderer, screenW, screenH, preview);
        } else {
            renderRectMode(renderer, tickDelta, screenW, screenH);
        }
    }

    private void renderRectMode(UiDrawContext renderer, float tickDelta, int screenW, int screenH) {
        float scale = HudScale.scale(screenW, screenH)
                * TextSizing.scaleForSize(hud.getFontSize());
        float size = this.size.get().floatValue() * scale;
        float baseX = x;
        float baseY = y;
        float radius = Math.min(BASE_RADIUS * scale, size * 0.25f);
        float lineW = Math.max(0.5f, BASE_LINE_W * scale);
        float pad = BASE_PAD * scale;

        int bgAlpha = this.bgAlpha.get();
        boolean syncTheme = colorMode.get() == ColorMode.SYNC;
        int bgRgb = syncTheme
                ? (theme().windowBg() & 0x00FFFFFF)
                : (bgColor.getArgb() & 0x00FFFFFF);
        int bg = (bgAlpha << 24) | bgRgb;

        boolean blurEnabled = blur.get();
        if (blurEnabled) {
            drawBlur(baseX, baseY, size, size, radius, bg);
        }
        boolean useGradient = syncTheme && gradient.get();
        if (!HudMaterialChoice.draw(renderer, surfaceMaterial.get(), baseX, baseY,
                size, size, radius, bg, bg)) {
            HudRenderUtil.drawHudBackground(renderer, baseX, baseY, size, size, radius, 1.0f, bg, useGradient);
        }
        HudMaterialChoice.drawDefaultClimate(renderer, surfaceMaterial.get(),
                baseX, baseY, size, size, radius);

        int stroke = HudRenderUtil.setAlpha(theme().accent(), 0x55);
        renderer.submit(UiBoxComponent.roundedRectStroke(baseX, baseY, size, size, radius, 1.0f,
                Math.max(1.0f, 1.25f * scale), stroke));

        int cross = HudRenderUtil.setAlpha(theme().textMuted(), 0x55);
        float cx = baseX + size * 0.5f;
        float cy = baseY + size * 0.5f;
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(cx - lineW * 0.5f, baseY + pad, lineW, size - pad * 2f, cross));
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(baseX + pad, cy - lineW * 0.5f, size - pad * 2f, lineW, cross));

        renderBlips(renderer, tickDelta, cx, cy, size * 0.5f - BLIP_MARGIN * scale, scale);

        width = size;
        height = size;
    }

    private void renderBlips(UiDrawContext renderer, float tickDelta, float cx, float cy, float half, float scale) {
        if (mc == null || mc.player == null || mc.level == null) return;

        float blip = Math.max(2.5f, BLIP_SIZE * scale);
        float blipRadius = Math.max(1.0f, blip * 0.5f);
        float yaw = mc.player.getViewYRot(tickDelta);
        float yawRad = (float) Math.toRadians(yaw);
        float cos = Mth.cos(yawRad);
        float sin = Mth.sin(yawRad);

        for (Player player : mc.level.players()) {
            if (player == mc.player) continue;

            double px = player.getX();
            double pz = player.getZ();
            double dx = px - mc.player.getX();
            double dz = pz - mc.player.getZ();

            float rotY = (float) (-(dz * cos - dx * sin)) * 2.0f;
            float rotX = (float) (-(dx * cos + dz * sin)) * 2.0f;

            rotX = Mth.clamp(rotX, -half, half);
            rotY = Mth.clamp(rotY, -half, half);

            int color = CategoryService.getColor(player);
            renderer.submit(UiBoxComponent.roundedRect(cx + rotX - blip * 0.5f, cy + rotY - blip * 0.5f,
                    blip, blip, blipRadius, 1.0f, color));
        }
    }

    private void renderTextMode(TextRenderer textRenderer, int screenW, int screenH, boolean preview) {
        boolean ready = mc != null && mc.player != null && mc.level != null;
        if (!ready && !preview) {
            width = 0f;
            height = 0f;
            return;
        }

        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        TextRenderer renderer = BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer(fallback);

        float scale = HudScale.scale(screenW, screenH)
                * TextSizing.scaleForSize(hud.getFontSize())
                * TEXT_SCALE_MULT;

        renderer.begin(scale, false, false);
        float lineH = (float) renderer.getHeight(false);
        renderer.end();

        int textColor = colorMode.get() == ColorMode.CUSTOM
                ? 0xFF000000 | (this.textColor.getArgb() & 0x00FFFFFF)
                : theme().accent();

        float maxW = 0f;
        float yOff = 0f;
        if (ready) {
            for (Player player : mc.level.players()) {
                if (player == mc.player) continue;
                String line = buildLine(player);
                if (line.isEmpty()) continue;

                renderer.begin(scale, false, false);
                float w = (float) renderer.getWidth(line, false);
                renderer.render(line, x, y + yOff, new RenderColor(textColor), false);
                renderer.end();

                maxW = Math.max(maxW, w);
                yOff += lineH;
            }
        }

        if (preview && yOff <= 0f) {
            String line = "Player 20 40ms";
            renderer.begin(scale, false, false);
            float w = (float) renderer.getWidth(line, false);
            renderer.render(line, x, y, new RenderColor(textColor), false);
            renderer.end();
            maxW = w;
            yOff = lineH;
        }

        width = maxW;
        height = Math.max(lineH, yOff);
    }

    private String buildLine(Player player) {
        StringBuilder out = new StringBuilder(64);
        appendField(out, field1.get(), player);
        appendField(out, field2.get(), player);
        appendField(out, field3.get(), player);
        appendField(out, field4.get(), player);
        appendField(out, field5.get(), player);
        return out.toString().trim();
    }

    private void appendField(StringBuilder out, Field field, Player player) {
        if (field == null || field == Field.NONE) return;
        if (!out.isEmpty()) out.append(' ');
        switch (field) {
            case HP -> {
                int hp = (int) Math.ceil(PlayerHealthResolver.totalHealth(player));
                out.append(hp);
            }
            case DISTANCE -> {
                int dist = (int) Math.ceil(mc.player.distanceTo(player));
                out.append(dist).append('m');
            }
            case PING -> {
                int ping = getPlayerPing(player);
                if (ping >= 0) {
                    out.append(ping).append("ms");
                } else {
                    out.append("--");
                }
            }
            case NAME -> out.append(player.getName().getString());
            default -> {
                // ignore
            }
        }
    }

    private int getPlayerPing(Player player) {
        if (mc == null || mc.getConnection() == null) return -1;
        PlayerInfo entry = mc.getConnection().getPlayerInfo(player.getUUID());
        return entry != null ? entry.getLatency() : -1;
    }

    private void drawBlur(float x, float y, float w, float h, float radius, int tintRgb) {
        float quality = hud.getBlurRadius();
        float brightness = 1.0f;
        float alpha = blurAlpha.get() / 255f;
        CombatantRenderSystem.ui().drawContext().submit(UiBlurComponent.blurRect(x, y, w, h, radius, quality, brightness, alpha, 0xFFFFFF));
    }

    private enum Mode implements EnumValue.IdProvider {
        RECT("Rect"),
        TEXT("Text");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private enum ColorMode implements EnumValue.IdProvider {
        SYNC("Sync"),
        CUSTOM("Custom");

        private final String id;

        ColorMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private enum Field implements EnumValue.IdProvider {
        NAME("Name"),
        HP("Hp"),
        DISTANCE("Distance"),
        PING("Ping"),
        NONE("None");

        private final String id;

        Field(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }
}

