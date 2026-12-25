/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl;
import combatant.client.config.ConfigSingleton;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;

import combatant.client.config.values.BooleanValue;
import combatant.client.features.food.FoodDisplay;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.ModeValue;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.AbstractHudElement;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.draggable.impl.HudMaterialChoice;
import combatant.client.features.gui.hud.survival.SurvivalHudFrame;
import combatant.client.features.gui.hud.survival.SurvivalHudSnapshot;
import combatant.client.features.gui.preview.api.HudPreviewCanvas;
import combatant.client.features.gui.preview.api.PreviewCatalog;
import combatant.client.render.engine.color.ColorEffects;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.math.RenderMath;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.features.module.modules.visuals.ItemHighlight;
import combatant.client.render.engine.renderer.ui.primitive.UiMaterialComponent;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.UiCellularStructureSpec;
import combatant.client.render.engine.ui.material.UiMaterialCatalog;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.RuntimeGate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.List;

import static combatant.client.features.theme.Theme.theme;

@HudElementRegister(order = 50)
@ConfigSingleton
public final class SurvivalBars extends AbstractHudElement {
    private static final BooleanGroupValue.Member OPTION_HEALTH = BooleanGroupValue.Member.of("health", true);
    private static final BooleanGroupValue.Member OPTION_ARMOR = BooleanGroupValue.Member.of("armor", true);
    private static final BooleanGroupValue.Member OPTION_EQUIPMENT = BooleanGroupValue.Member.of("equipment", true);
    public static final SurvivalBars INSTANCE = new SurvivalBars();
    private static final float WIDTH = 88f;
    private static final float HEIGHT = 9f;
    private static final float EQUIPMENT_WIDTH = 49f;
    private static final float ARMOR_HEIGHT = 8f;
    private static final float VANILLA_ROW_STEP = 10f;
    private static final float SLOT = 10f;
    private static final float EQUIPMENT_HEIGHT = 13f;
    private static final float TRACK_HEIGHT = 4.6f;
    private static final int HEALTH_START = 0xFFDC4458, HEALTH_END = 0xFFFF7A8B;
    private static final int ARMOR_START = 0xFF99ACC7, ARMOR_END = 0xFFCCDCEF;
    private static final int ABSORPTION = 0xFFFFCB52;
    private static final int ENCHANTED = 0xFFD6A3FF, THORNS = 0xFFFFAA73;
    private static final float FILL_SPEED = 12f;
    private static final float FOLD_SPEED = 5f;
    private final BooleanGroupValue sections =
            group("sections", sectionDefaults());
    private final NumberValue<Integer> opacity =
            num("opacity", 255, 30, 255);
    @CommonSetting("setting.common.panel_style") private final ModeValue panelStyle =
            mode("panel_style", HudRenderUtil.PANEL_STYLE_GRADIENT, new String[]{HudRenderUtil.PANEL_STYLE_DEFAULT, HudRenderUtil.PANEL_STYLE_ACCENT, HudRenderUtil.PANEL_STYLE_GRADIENT});
    @CommonSetting("setting.common.theme_gradient_strength") private final NumberValue<Integer> themeGradientStrength =
            visibleWhen(num("theme_gradient_strength", 72, 0, 100), () -> HudRenderUtil.PANEL_STYLE_GRADIENT.equals(this.panelStyle.get()));
    @CommonSetting("setting.common.bg_alpha") private final NumberValue<Integer> bgAlpha =
            num("bg_alpha", 133, 0, 255);
    @CommonSetting("setting.common.bg_effect") private final ModeValue bgEffect =
            mode("bg_effect", "None", new String[]{"None", "Blur"});
    @CommonSetting("setting.common.blur_alpha") private final NumberValue<Integer> blurAlpha =
            visibleWhen(num("blur_alpha", 255, 0, 255), () -> "Blur".equals(this.bgEffect.get()));
    @CommonSetting("setting.common.stroke_enabled") private final BooleanValue strokeEnabled =
            bool("stroke_enabled", false);
    @CommonSetting("setting.common.stroke_gradient") private final BooleanValue strokeGradient =
            visibleWhen(bool("stroke_gradient", true), () -> this.strokeEnabled.get());
    @CommonSetting("setting.common.stroke_alpha") private final NumberValue<Integer> strokeAlpha =
            visibleWhen(num("stroke_alpha", 160, 0, 255), () -> this.strokeEnabled.get());
    @CommonSetting("hud_surface_material") private final ModeValue surfaceMaterial =
            mode("surface_material", HudMaterialChoice.DEFAULT, HudMaterialChoice.OPTIONS);
    private final NumberValue<Float> radius =
            num("corner_radius", 4f, 0f, 4.5f);
    private final NumberValue<Float> textScale =
            num("text_scale", 0.24f, 0.18f, 0.34f);
    private final NumberValue<Integer> textPadding =
            num("text_padding", 3, 1, 5);
    private final NumberValue<Integer> equipmentDurabilityThreshold =
            visibleWhen(num("equipment_durability_threshold", 25, 0, 100), () -> this.sections.get(OPTION_ARMOR) && this.sections.get(OPTION_EQUIPMENT));
    private final NumberValue<Integer> equipmentHoldMs =
            visibleWhen(num("equipment_hold_ms", 2500, 500, 8000), () -> this.sections.get(OPTION_ARMOR) && this.sections.get(OPTION_EQUIPMENT));

    private static List<BooleanGroupValue.Member> sectionDefaults() {
        return List.of(OPTION_HEALTH,
                OPTION_ARMOR,
                OPTION_EQUIPMENT);
    }

    private WeakReference<LocalPlayer> owner = new WeakReference<>(null);
    private WeakReference<Level> world = new WeakReference<>(null);
    private SurvivalHudSnapshot.Armor lastArmor;
    private long lastUpdate = -1L;
    private long lastArmorChange;
    private float health, absorption, armor, protection, thorns, fold;

    private SurvivalBars() {
        super("survival_bars", "Survival Bars", "hud.static.survival_bars.description", true);
    }


    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
    }

    public static boolean active(Minecraft mc, LocalPlayer player) {
        return RuntimeGate.canRunHud() && INSTANCE.isEnabled() && mc != null && player != null
                && mc.gameMode != null && mc.gameMode.canHurtPlayer() && mc.getCameraEntity() == player;
    }

    public static boolean replacesHealth(Minecraft mc, LocalPlayer player) {
        return active(mc, player) && INSTANCE.sections.get(OPTION_HEALTH);
    }

    public static boolean replacesArmor(Minecraft mc, LocalPlayer player) {
        return active(mc, player) && INSTANCE.sections.get(OPTION_ARMOR);
    }

    /** Anchor and row spacing are vanilla logical GUI units; draw commands use framebuffer units. */
    public void render(UiDrawContext context, Minecraft mc, LocalPlayer player,
                       int left, int bottom, int rowSpacing, float vanillaMax, int vanillaAbsorption,
                       FoodDisplay.HealthPreview healthPreview) {
        if (!active(mc, player)) return;
        SurvivalHudSnapshot snapshot = SurvivalHudFrame.current(player);
        update(player, snapshot);
        boolean showHealth = replacesHealth(mc, player);
        boolean showArmor = replacesArmor(mc, player);
        int rows = showHealth ? 1 : Math.max(1, (int) Math.ceil((vanillaMax + vanillaAbsorption) / 20f));
        float armorY = showHealth ? bottom - ARMOR_HEIGHT
                : bottom - VANILLA_ROW_STEP - (rows - 1) * rowSpacing;
        draw(context, snapshot, new Layout(left, bottom, armorY,
                        (float) mc.getWindow().getGuiScale()),
                showHealth, showArmor,
                health, absorption, armor, protection, thorns, sections.get(OPTION_EQUIPMENT) ? fold : 0f, healthPreview);
    }

    private void update(LocalPlayer player, SurvivalHudSnapshot s) {
        long now = Util.getMillis();
        float armorRatio = s.armor().baseReduction();
        float protectionRatio = s.armor().effectiveReduction();
        float thornsRatio = Math.min(1f, s.armor().thornsLevel() / 12f);
        if (owner.get() != player || world.get() != player.level() || lastUpdate < 0 || now < lastUpdate) {
            owner = new WeakReference<>(player);
            world = new WeakReference<>(player.level());
            health = s.health().baseRatio();
            absorption = s.health().absorptionRatio();
            armor = armorRatio;
            protection = protectionRatio;
            thorns = thornsRatio;
            fold = s.armor().hasLowDurability(equipmentDurabilityThreshold.get()) ? 1f : 0f;
            lastArmorChange = now - equipmentHoldMs.get();
        } else {
            float dt = Math.min(0.25f, (now - lastUpdate) / 1000f);
            if (lastArmor == null || !s.armor().sameEquipment(lastArmor)
                    || s.armor().points() != lastArmor.points() || s.armor().toughness() != lastArmor.toughness()) {
                lastArmorChange = now;
            }
            health = RenderMath.smoothLerp(health, s.health().baseRatio(), dt, FILL_SPEED);
            absorption = RenderMath.smoothLerp(absorption, s.health().absorptionRatio(), dt, FILL_SPEED);
            armor = RenderMath.smoothLerp(armor, armorRatio, dt, FILL_SPEED);
            protection = RenderMath.smoothLerp(protection, protectionRatio, dt, FILL_SPEED);
            thorns = RenderMath.smoothLerp(thorns, thornsRatio, dt, FILL_SPEED);
            boolean keepOpen = s.armor().hasLowDurability(equipmentDurabilityThreshold.get())
                    || now - lastArmorChange < equipmentHoldMs.get();
            fold = Math.clamp(fold + (keepOpen ? 1f : -1f) * dt * FOLD_SPEED, 0f, 1f);
        }
        lastArmor = s.armor();
        lastUpdate = now;
    }

    private record Layout(float left, float healthY, float armorY, float scale) { }

    private void draw(UiDrawContext ctx, SurvivalHudSnapshot state, Layout l,
                      boolean showHealth, boolean showArmor,
                      float health, float absorb, float armor, float protection, float thorns, float fold,
                      FoodDisplay.HealthPreview healthPreview) {
        double previousOpacity = ctx.colorOpacity();
        ctx.colorOpacity(previousOpacity * opacity.get() / 255.0);
        try {
            float scale = l.scale();
            var palette = theme();
            int accent = opaque(palette.accent());
            int text = opaque(palette.textPrimary());
            int top = HudRenderUtil.setAlpha(palette.windowBg(), bgAlpha.get());
            int bottom = HudRenderUtil.setAlpha(HudRenderUtil.mixColor(palette.surface(), palette.windowHeader(), 0.35f), bgAlpha.get());
            if (HudRenderUtil.PANEL_STYLE_ACCENT.equals(panelStyle.get())) {
                top = HudRenderUtil.accentSurface(top, 0.20f);
                bottom = HudRenderUtil.accentSurface(bottom, 0.28f);
            } else if (HudRenderUtil.PANEL_STYLE_GRADIENT.equals(panelStyle.get())) {
                var gradient = HudRenderUtil.themePanelGradient(255);
                float strength = themeGradientStrength.get() / 100f;
                top = HudRenderUtil.gradientSurface(top, gradient.start(), strength);
                bottom = HudRenderUtil.gradientSurface(bottom, gradient.end(), strength);
            }
            float r = Math.min(radius.get(), HEIGHT * 0.5f);
            float open = fold * fold * (3f - 2f * fold);
            float equipmentHeight = EQUIPMENT_HEIGHT * open;

            float ar = Math.min(r, ARMOR_HEIGHT * 0.5f);
            if (showArmor && equipmentHeight > 0.001f) {
                float er = Math.min(ar, equipmentHeight * 0.5f);
                surface(ctx, l.left(), l.armorY() - equipmentHeight, EQUIPMENT_WIDTH,
                        equipmentHeight, scale, er, er, 0f, 0f, top, bottom, accent);
            }
            if (showArmor && showHealth) {
                surface(ctx, l.left(), l.armorY(), WIDTH, ARMOR_HEIGHT + HEIGHT, scale,
                        ar * (1f - open), ar, r, r, top, bottom, accent);
            } else if (showArmor) {
                surface(ctx, l.left(), l.armorY(), WIDTH, ARMOR_HEIGHT, scale,
                        ar * (1f - open), ar, ar, ar, top, bottom, accent);
            } else if (showHealth) {
                surface(ctx, l.left(), l.healthY(), WIDTH, HEIGHT, scale,
                        r, r, r, r, top, bottom, accent);
            }

            if (showArmor) {
                drawEquipment(ctx, state.armor(), l.left(), l.armorY(), scale, open, accent);
                float right = l.left() + WIDTH - textPadding.get();
                if (state.armor().thornsLevel() > 0) {
                    right = rightText(number(state.armor().thornsLevel()), right, l.armorY(), ARMOR_HEIGHT, scale, THORNS) - 3f;
                }
                float end = rightText(number(state.armor().effectiveReduction() * 100f) + "%", right,
                        l.armorY(), ARMOR_HEIGHT, scale, text) - 3f;
                float x = l.left() + 3f;
                float w = Math.max(0f, end - x);
                float h = TRACK_HEIGHT;
                float y = l.armorY() + (ARMOR_HEIGHT - h) * 0.5f;
                trackBackground(ctx, x, y, w, h, scale, accent);
                if (protection > armor + 0.0001f) fill(ctx, x, y, w, h, scale, protection, ENCHANTED, 0xFFB77AEB);
                int armorEnd = opaque(ColorEffects.mixRgb(ARMOR_END, THORNS, thorns * 0.75f));
                fill(ctx, x, y, w, h, scale, armor, ARMOR_START, armorEnd);
            }
            if (showHealth) {
                float right = l.left() + WIDTH - textPadding.get();
                if (state.health().absorption() > 0f) {
                    right = rightText("+" + number(state.health().absorption()), right, l.healthY(), HEIGHT, scale, ABSORPTION) - 3f;
                }
                float restored = healthPreview.restoredHealth(state.health().base(), state.health().maxBase());
                if (restored > 0f) {
                    right = rightText("+" + number(restored), right, l.healthY(), HEIGHT, scale,
                            ColorEffects.argb(0xFF9CE3A1, healthPreview.alpha())) - 3f;
                }
                float end = rightText(number(state.health().base()), right, l.healthY(), HEIGHT, scale, text) - 4f;
                float x = l.left() + 4f;
                float w = Math.max(0f, end - x);
                float h = TRACK_HEIGHT;
                float y = l.healthY() + (HEIGHT - h) * 0.5f;
                float capacity = 1f + absorb;
                float actual = (health + absorb) / capacity;
                float predicted = (Math.min(1f, health + restored / state.health().maxBase()) + absorb) / capacity;
                trackBackground(ctx, x, y, w, h, scale, accent);
                if (absorb > 0.0001f) fill(ctx, x, y, w, h, scale, actual, ABSORPTION, 0xFFFFE29B);
                fill(ctx, x, y, w, h, scale, health / capacity, HEALTH_START, HEALTH_END);
                if (predicted > actual && healthPreview.alpha() > 0f) {
                    int previewColor = ColorEffects.argb(0xFF9CE3A1, healthPreview.alpha());
                    fill(ctx, x + w * actual, y, w * (predicted - actual), h, scale, 1f, previewColor, previewColor);
                }
            }
        } finally {
            ctx.colorOpacity(previousOpacity);
        }
    }

    private void surface(UiDrawContext ctx, float x, float y, float w, float h, float scale,
                         float tl, float tr, float br, float bl, int top, int bottom, int accent) {
        float px = x * scale, py = y * scale, pw = w * scale, ph = h * scale;
        float rtl = tl * scale, rtr = tr * scale, rbr = br * scale, rbl = bl * scale;
        if ("Blur".equals(bgEffect.get()) && blurAlpha.get() > 0) {
            ctx.submit(UiBlurComponent.backdropBlurRectCorners(px, py, pw, ph,
                    rtl, rtr, rbr, rbl, 6f, 1f, blurAlpha.get() / 255f));
        }
        String option = surfaceMaterial.get();
        var primitive = UiPrimitive.builder(px, py, pw, ph).roundedCorners(rtl, rtr, rbr, rbl).build();
        var box = UiBoxShape.rect(px, py, pw, ph).corners(UiCornerSpec.rounded(rtl), UiCornerSpec.rounded(rtr),
                UiCornerSpec.rounded(rbr), UiCornerSpec.rounded(rbl)).build();
        var paint = UiPaint.linear(top, bottom, 90f, 0f);
        var material = UiMaterialCatalog.solid(HudMaterialChoice.shaderMode(option));
        if (material != null) {
            ctx.submit(UiMaterialComponent.materialPrimitive(primitive, paint, material.withAccent(accent)));
        } else {
            ctx.submit(UiBoxComponent.roundedRectCornersQuad(px, py, pw, ph,
                    rtl, rtr, rbr, rbl, top, top, bottom, bottom));
            if ("Voronoi".equals(option)) {
                ctx.submit(UiMaterialComponent.cellularPrimitive(primitive, UiPaint.solid(accent),
                        UiCellularStructureSpec.CELLS.withCellSize(32f).withOpacity(0.14f)));
            }
        }
        if (strokeEnabled.get() && strokeAlpha.get() > 0) {
            var palette = theme();
            int solid = HudRenderUtil.setAlpha(HudRenderUtil.mixColor(palette.windowStroke(), palette.strokeSoft(), 0.4f), strokeAlpha.get());
            var gradient = HudRenderUtil.themeAccentGradient(strokeAlpha.get());
            UiPaint stroke = strokeGradient.get() ? UiPaint.linear(gradient.start(), gradient.end(), 90f, 0f) : UiPaint.solid(solid);
            ctx.submit(UiBoxComponent.boxStroke(box, stroke, UiStroke.of(0.55f * scale)));
        }
    }

    private static void trackBackground(UiDrawContext ctx, float x, float y, float w, float h, float scale, int accent) {
        if (w <= 0.001f) return;
        float r = Math.min(w, h) * 0.5f * scale;
        ctx.submit(UiBoxComponent.roundedRect(x * scale, y * scale, w * scale, h * scale,
                r, ColorEffects.argb(accent, 0.17f)));
    }

    private static void fill(UiDrawContext ctx, float x, float y, float w, float h, float scale,
                             float ratio, int start, int end) {
        float width = w * Math.clamp(ratio, 0f, 1f);
        if (width <= 0.001f) return;
        float r = Math.min(width, h) * 0.5f * scale;
        ctx.submit(UiBoxComponent.roundedRectCornersQuad(x * scale, y * scale, width * scale, h * scale,
                r, r, r, r, start, end, end, start));
    }

    private static void drawEquipment(UiDrawContext ctx, SurvivalHudSnapshot.Armor data, float x, float y,
                                      float scale, float open, int accent) {
        if (open <= 0.001f) return;
        float h = EQUIPMENT_HEIGHT * open;
        float size = SLOT * open;
        float gap = (EQUIPMENT_WIDTH - SLOT * 4) / 5f;
        double old = ctx.colorOpacity();
        ctx.colorOpacity(old * open);
        try {
            for (int i = 0; i < data.slots().size(); i++) {
                var slot = data.slots().get(i);
                float sx = x + gap + i * (SLOT + gap) + (SLOT - size) / 2;
                float sy = y - h + (h - size) / 2;
                ctx.submit(UiBoxComponent.roundedRect(sx * scale, sy * scale, size * scale, size * scale,
                        1.6f * scale * open, ColorEffects.argb(accent, 0.16f)));
                ItemStack stack = slot.copyStack();
                if (!stack.isEmpty()) {
                    float icon = size * 0.92f;
                    ItemHighlight.draw(ctx, stack, ItemHighlight.Surface.EQUIPMENT,
                            sx * scale, sy * scale, size * scale, scale * open);
                    ctx.submit(UiItemComponent.at(stack, (sx + (size - icon) / 2) * scale,
                            (sy + (size - icon) / 2) * scale, icon * scale / 16f,
                            i, UiItemComponent.ITEM_OVERLAY_DURABILITY, null));
                }
            }
        } finally {
            ctx.colorOpacity(old);
        }
    }

    private float rightText(String value, float right, float y, float height, float scale, int color) {
        TextRenderer tr = BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer();
        tr.begin(textScale.get() * scale, false, false);
        try {
            float w = (float) tr.getWidth(value, true);
            float h = (float) tr.getHeight(true);
            float left = right * scale - w;
            tr.render(value, left, y * scale + (height * scale - h) * 0.5f, new RenderColor(color), true);
            return left / scale;
        } finally {
            tr.end();
        }
    }

    private static int opaque(int color) { return 0xFF000000 | color; }

    private static String number(double value) {
        double rounded = Math.round(value * 10d) / 10d;
        return rounded == Math.rint(rounded) ? Long.toString(Math.round(rounded)) : Double.toString(rounded);
    }

    private static SurvivalHudSnapshot preview() {
        return new SurvivalHudSnapshot(new SurvivalHudSnapshot.Health(15, 20, 4), new SurvivalHudSnapshot.Food(16, 8),
                new SurvivalHudSnapshot.Armor(17, 4, List.of(
                        new SurvivalHudSnapshot.ArmorSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET)),
                        new SurvivalHudSnapshot.ArmorSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE)),
                        new SurvivalHudSnapshot.ArmorSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS)),
                        new SurvivalHudSnapshot.ArmorSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS))), 0.55f),
                new SurvivalHudSnapshot.Contextual(12, 0.4f, false, 0f, 0));
    }

    @Override
    public PreviewCatalog.Definition<SurvivalHudSnapshot, HudPreviewCanvas> previewDefinition() {
        return PreviewCatalog.definition(new PreviewCatalog.Id(PreviewCatalog.Surface.HUD, getId()), HudPreviewCanvas.class,
                frame -> PreviewCatalog.Availability.READY, frame -> preview(), (canvas, s) -> {
                    float left = canvas.guiWidth() * 0.5f - 91f;
                    float y = canvas.guiHeight() - 39f;
                    draw(canvas.renderer(), s, new Layout(left, y, y - (sections.get(OPTION_HEALTH) ? ARMOR_HEIGHT : VANILLA_ROW_STEP), canvas.guiScale()),
                            sections.get(OPTION_HEALTH), sections.get(OPTION_ARMOR),
                            s.health().baseRatio(), s.health().absorptionRatio(), s.armor().baseReduction(),
                            s.armor().effectiveReduction(), Math.min(1f, s.armor().thornsLevel() / 12f), sections.get(OPTION_EQUIPMENT) ? 1f : 0f, new FoodDisplay.HealthPreview(19f, 0.65f));
                }, PreviewCatalog.PreviewSpace.FRAMEBUFFER);
    }
}
