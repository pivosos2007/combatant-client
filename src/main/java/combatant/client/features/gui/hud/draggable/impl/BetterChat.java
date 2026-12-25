/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import combatant.client.config.values.BindMode;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.gui.chat.BetterChatRenderer;
import combatant.client.config.values.ActionBind;
import combatant.client.features.gui.hud.HudElementInfo;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.screen.ClientScreen;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

@HudElementInfo(
        id = "better_chat",
        displayName = "Better Chat",
        enabledByDefault = true,
        order = 40,
        description = "hud.draggable.better_chat.description")
public final class BetterChat extends DraggableHudElement {

    {
        defaultLayout(16.0f, 485.12f);
        visibleWhen(environmentalEffects, () -> false);
    }

    private final NumberValue<Double> widthRatio = num("width_ratio", 0.54, 0.2, 1.2);
    private final NumberValue<Double> fontScale = num("font_scale", 1.36, 1.0, 2.0);
    private final NumberValue<Integer> maxLines = num("lines", 12, 4, 20);
    private final NumberValue<Double> fadeSeconds = num("fade_seconds", 14.98, 3.0, 30.0);
    private final BooleanValue perspectiveEnabled = bool("perspective_enabled", true);
    private final NumberValue<Double> perspectiveStrength = num("perspective_strength", 1.0, 0.0, 1.5);
    private final NumberValue<Double> visorYaw = num("visor_yaw", -17.0, -35.0, 35.0);
    private final NumberValue<Double> visorPitch = num("visor_pitch", 7.0, -20.0, 20.0);
    private final NumberValue<Double> visorRoll = num("visor_roll", -2.0, -10.0, 10.0);
    private final NumberValue<Double> visorScale = num("visor_scale", 1.0, 0.7, 1.2);
    private final NumberValue<Double> textOpacity = num("text_opacity", 0.96, 0.25, 1.0);
    private final NumberValue<Double> metadataOpacity = num("metadata_opacity", 0.65, 0.0, 1.0);
    private final NumberValue<Double> shadowStrength = num("shadow_strength", 0.82, 0.0, 1.0);
    private final NumberValue<Double> openBackgroundOpacity = num("open_background_opacity", 0.64, 0.0, 0.95);
    private final NumberValue<Double> blurOpacity = num("blur_opacity", 1.0, 0.0, 1.0);
    private final NumberValue<Double> accentStrength = num("accent_strength", 0.70, 0.0, 1.0);
    private final NumberValue<Double> revealSeconds = num("reveal_seconds", 0.32, 0.08, 0.8);
    private final NumberValue<Double> transitionSeconds = num("transition_seconds", 0.26, 0.08, 0.8);
    private final BooleanValue hideVanilla = bool("hide_vanilla", true);
    private final BooleanValue stackDuplicates = bool("stack_duplicates", true);
    private final BooleanValue antiSpam = bool("anti_spam", true);
    private final BooleanValue passwordPrivacy = bool("password_privacy", true);
    private final ActionBind passwordRevealAction =
            bind("password_reveal_bind", "LEFT_CTRL+LEFT_SHIFT+H", BindMode.PRESS)
                    .visibleWhen(passwordPrivacy::get);
    private final BooleanValue historyEnabled = bool("history_enabled", true);
    private final NumberValue<Integer> historyLimit = num("history_limit", 32000, 1000, 32000);
    private static final BooleanGroupValue.Member TS_HOVER_DATE = BooleanGroupValue.Member.of("hover_date", true);
    private static final BooleanGroupValue.Member TS_HOVER_UNIX = BooleanGroupValue.Member.of("hover_unix", false);
    private static final BooleanGroupValue.Member TS_ACTIVE_ONLY = BooleanGroupValue.Member.of("active_only", false);
    private static final BooleanGroupValue.Member TS_WITH_SECONDS = BooleanGroupValue.Member.of("with_seconds", false);
    private static final BooleanGroupValue.Member TS_WITH_BRACKETS = BooleanGroupValue.Member.of("with_brackets", true);
    private final BooleanValue timestampsEnabled = bool("timestamps_enabled", true);
    private final RGBColorValue timestampColor =
            visibleWhen(colorNoAlpha("timestamp_color", "#C6D2CD"), timestampsEnabled::get);
    private final BooleanGroupValue timestampToggles =
            visibleWhen(group("timestamp_toggles", List.of(TS_HOVER_DATE, TS_HOVER_UNIX, TS_ACTIVE_ONLY, TS_WITH_SECONDS, TS_WITH_BRACKETS)), timestampsEnabled::get);

    // Internal defaults. These remain enabled but are no longer exposed as noisy HUD settings.
    private final BooleanValue cacheItemHovers =
            new BooleanValue("cache_item_hovers", true);
    private final BooleanValue cacheEntityHovers =
            new BooleanValue("cache_entity_hovers", true);
    private final NumberValue<Integer> hoverCacheSize =
            new NumberValue<>("hover_cache_size", 512, 64, 4096);

    public boolean perspectiveEnabled() { return perspectiveEnabled.get(); }
    public float perspectiveStrength() { return perspectiveStrength.get().floatValue(); }
    public float visorYaw() { return visorYaw.get().floatValue(); }
    public float visorPitch() { return visorPitch.get().floatValue(); }
    public float visorRoll() { return visorRoll.get().floatValue(); }
    public float visorScale() { return visorScale.get().floatValue(); }
    public float textOpacity() { return textOpacity.get().floatValue(); }
    public float metadataOpacity() { return metadataOpacity.get().floatValue(); }
    public float shadowStrength() { return shadowStrength.get().floatValue(); }
    public float openBackgroundOpacity() { return openBackgroundOpacity.get().floatValue(); }
    public float blurOpacity() { return blurOpacity.get().floatValue(); }
    public float accentStrength() { return accentStrength.get().floatValue(); }
    public float revealSeconds() { return revealSeconds.get().floatValue(); }
    public float transitionSeconds() { return transitionSeconds.get().floatValue(); }

    @Override
    public boolean environmentalEffectsEnabled() { return false; }

    public static BetterChat get() {
        return DraggableHudElementRegistry.get(BetterChat.class);
    }

    public static boolean isActive() {
        return RuntimeGate.canRunHud() && DraggableHudElementRegistry.isEnabled(BetterChat.class);
    }

    public boolean consumePasswordRevealToggle() {
        return passwordRevealAction.isPressedAllowScreen();
    }

    public boolean isPasswordRevealBindHeld() {
        return passwordRevealAction.isHeldForHud();
    }

    public float widthRatio() {
        return widthRatio.get().floatValue();
    }

    public float fontScale() {
        return fontScale.get().floatValue();
    }

    public int maxLines() {
        return maxLines.get();
    }

    public float fadeSeconds() {
        return fadeSeconds.get().floatValue();
    }

    public boolean hideVanilla() {
        return hideVanilla.get();
    }

    public boolean stackDuplicates() {
        return stackDuplicates.get();
    }

    public boolean antiSpam() {
        return antiSpam.get();
    }

    public boolean passwordPrivacy() {
        return passwordPrivacy.get();
    }

    public boolean historyEnabled() {
        return historyEnabled.get();
    }

    public int historyLimit() {
        return historyLimit.get();
    }

    public boolean timestampEnabled() {
        return timestampsEnabled.get();
    }

    public int timestampColor() {
        return timestampColor.getArgb();
    }

    public BooleanGroupValue timestampToggles() {
        return timestampToggles;
    }

    public boolean timestampActiveOnly() {
        return timestampToggles.get(TS_ACTIVE_ONLY);
    }

    public boolean timestampHoverDate() {
        return timestampToggles.get(TS_HOVER_DATE);
    }

    public boolean timestampHoverUnix() {
        return timestampToggles.get(TS_HOVER_UNIX);
    }

    public boolean timestampSeconds() {
        return timestampToggles.get(TS_WITH_SECONDS);
    }

    public boolean timestampBrackets() {
        return timestampToggles.get(TS_WITH_BRACKETS);
    }

    public boolean cacheItems() {
        return cacheItemHovers.get();
    }

    public boolean cacheEntities() {
        return cacheEntityHovers.get();
    }

    public int cacheLimit() {
        return hoverCacheSize.get();
    }

    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        float size = 16f * fontScale();
        float height = maxLines() * (size + 5f) + Math.max(36f, size + 16f) + size + 12f;
        this.x = 16f;
        this.y = Math.max(16f, screenH - height - 16f);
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
        BetterChatRenderer.renderEngine(renderer, textRenderer, ctx, screenW, x, y);
        float w = BetterChatRenderer.getLastWidth();
        float h = BetterChatRenderer.getLastHeight();
        this.width = Math.max(0f, w);
        this.height = Math.max(0f, h);
    }

    @Override
    public boolean isMouseOverInteractive(float mx, float my) {
        if (!(ClientScreen.current() instanceof ChatScreen)) return false;
        return BetterChatRenderer.isInteractive(mx, my);
    }

    @Override
    public boolean contains(float mx, float my) {
        return BetterChatRenderer.contains(mx, my);
    }

    @Override
    public boolean onMouseClicked(float mx, float my, int button) {
        if (!(ClientScreen.current() instanceof ChatScreen)) return false;
        return isMouseOverInteractive(mx, my);
    }
}
