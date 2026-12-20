/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.config.CommonSetting;
import combatant.client.config.DisableSettingI18n;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.values.ConfigValue;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.events.EventHandler;
import combatant.client.features.gui.hud.HudClimateSurface;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.gui.hud.HudGlassSettings;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;
import combatant.client.features.gui.clickgui.settings.SettingsImplementations;
import combatant.client.features.gui.clickgui.ClickGuiEditorScreen;
import combatant.client.features.gui.clickgui.ClickGuiPickerScreen;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiScreen;
import combatant.client.features.gui.mainmenu.CombatantMainMenuScreen;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleActivationGuard;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.screen.ClientScreen;
import combatant.client.features.gui.clickgui.sound.GuiSound;
import net.minecraft.client.Minecraft;
import java.util.LinkedHashMap;
import java.util.Map;

@ModuleInfo(id = "clickgui", displayName = "ClickGUI", aliases = {"menu", "settings"}, category = ModuleCategory.MISC, subcategory = ModuleSubcategory.CLIENT,
        description = "module.clickgui.description")
public class ClickGui extends Module implements ModuleActivationGuard, SettingTextMetadataProvider {
    private static boolean suppressScreenClose = false;

    @DisableSettingI18n(name = false, options = true)
    @SettingId private final BooleanGroupValue guiSoundToggles = new BooleanGroupValue("gui_sounds", defaultGuiSounds());
    @SettingId private final NumberValue<Double> guiSoundVolume = new NumberValue<Double>("gui_sound_volume", 0.75, 0.0, 2.0);
    /** ClickGUI weather optics are independent of Customize Glass. Off by default. */
    @CommonSetting("setting.common.environmental_effects")
    private final BooleanValue environmentalEffects = new BooleanValue("environmental_effects", false);
    private final HudGlassSettings glassSettings =
            new HudGlassSettings("click_gui", UiGlassOpticsSpec.LIQUID);
    @SettingId private final ModeValue settingsImplementation = new ModeValue("settings_implementation", SettingsImplementations.AUTOMATIC, SettingsImplementations.AUTOMATIC, SettingsImplementations.COMPACT, SettingsImplementations.DETAILED);

    /** Extra optical controls are applied only when Customize Glass is enabled. */
    public boolean hasCustomGlassOptics() {
        return glassSettings.customized();
    }

    public UiGlassOpticsSpec glassOptics(UiGlassOpticsSpec original) {
        return glassSettings.apply(original);
    }

    public boolean environmentalEffectsEnabled() {
        return environmentalEffects.get();
    }

    @EventHandler
    private void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        if (environmentalEffectsEnabled()) HudClimateSurface.declarePrewarm(event);
    }

    public String settingsImplementationId() {
        return settingsImplementation.get();
    }

    /** Add an implementation id to the normal, persisted ClickGUI mode control. */
    public void registerSettingsImplementation(String id) {
        settingsImplementation.addOption(id);
    }

    {
        for (String id : SettingsImplementations.available().keySet()) {
            settingsImplementation.addOption(id);
        }
        getSettingDefs();
        for (SettingDef definition : glassSettings.settings()) setting(definition);
        setting(SettingDef.bool(environmentalEffects));
        toggleBind.set(combatant.client.input.InputKeyCatalog.parseValidChord("RIGHT_SHIFT"));
    }

    @Override
    public SettingTextMetadata textMetadata(ConfigValue<?> value) {
        return glassSettings.textMetadata(value);
    }

    public static boolean isSuppressScreenClose() {
        return suppressScreenClose;
    }

    public static void setSuppressScreenClose(boolean suppress) {
        suppressScreenClose = suppress;
    }

    private static List<BooleanGroupValue.Member> defaultGuiSounds() {
        return List.of(BooleanGroupValue.Member.of("button", true), BooleanGroupValue.Member.of("buttonyes", true), BooleanGroupValue.Member.of("boolean_on", true), BooleanGroupValue.Member.of("boolean_off", true), BooleanGroupValue.Member.of("guibinding", true), BooleanGroupValue.Member.of("guibindingnull", true), BooleanGroupValue.Member.of("guibindingstart", true), BooleanGroupValue.Member.of("guibindreset", true), BooleanGroupValue.Member.of("guichangemode", true), BooleanGroupValue.Member.of("gui_open", true), BooleanGroupValue.Member.of("gui_close", true), BooleanGroupValue.Member.of("guicoloropen", true), BooleanGroupValue.Member.of("guicolorselect", true), BooleanGroupValue.Member.of("guihover", true), BooleanGroupValue.Member.of("guimodulehover", true), BooleanGroupValue.Member.of("moduleopen", true), BooleanGroupValue.Member.of("moduleclose", true), BooleanGroupValue.Member.of("moduleonopen", true), BooleanGroupValue.Member.of("moduleonclose", true), BooleanGroupValue.Member.of("guiscroll", true), BooleanGroupValue.Member.of("guislidermove", true));
    }

    @Override
    public void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        boolean clickGuiScreen = mc != null && (ClientScreen.current() instanceof ClickGuiScreen
                || ClientScreen.current() instanceof ClickGuiPickerScreen
                || ClientScreen.current() instanceof ClickGuiEditorScreen);

        if (!suppressScreenClose && clickGuiScreen) {
            GuiSound.CLOSE.feedback();
            ClickGuiRenderer.beginCloseAnimation();
            return;
        }

        ClickGuiRenderer.finishCloseImmediately();
        if (mc != null && clickGuiScreen && !suppressScreenClose) {
            ClientScreen.show(mc, null);
        }
    }

    @Override
    public boolean allowActivation() {
        var currentScreen = ClientScreen.current(Minecraft.getInstance());
        return currentScreen == null || currentScreen instanceof CombatantMainMenuScreen;
    }

    @Override
    public void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || (ClientScreen.current() != null
                && !(ClientScreen.current() instanceof CombatantMainMenuScreen)
                && !ClickGuiRenderer.isClosingForExit())) {
            setEnabled(false);
            return;
        }
        ClickGuiRenderer.beginOpenAnimation();
        ClickGuiRenderer.openClickGuiScreen();
    }

    public boolean isGuiSoundEnabled(GuiSound sound) {
        if (sound == null) return true;
        String key = sound.configKey();
        for (var option : guiSoundToggles.options()) {
            if (option.id().equals(key)) return option.selected();
        }
        return false;
    }

    public float getGuiSoundVolume() {
        return guiSoundVolume.get().floatValue();
    }
}
