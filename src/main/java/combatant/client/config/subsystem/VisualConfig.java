/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.subsystem;

import java.util.Locale;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Set;
import combatant.client.config.values.FilePathValue;
import combatant.client.runtime.OwnerScope;
import net.minecraft.client.resources.language.I18n;
import combatant.client.render.engine.text.TextRole;
import combatant.client.render.engine.text.Fonts;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.render.iris.IrisAaIntegration;
import combatant.client.render.iris.IrisAaOwner;

import java.util.List;
import java.util.ArrayList;

@ConfigSubsystem(value = "visual", legacyNames = "mainconfig", settingOwner = "main_config")
public final class VisualConfig extends SubsystemConfig implements SettingTextMetadataProvider {
    public static final VisualConfig INSTANCE = new VisualConfig();

    private final BooleanValue boldText = bool("boldText", false);
    private final ModeValue primaryTextFamily = fontSelection("primaryTextFamily");
    private final FilePathValue primaryTextPath = fontPath("primaryTextPath");
    private final EnumMap<TextRole, FilePathValue> rolePaths = new EnumMap<>(TextRole.class);
    private final EnumMap<TextRole, ModeValue> roleFamilies = new EnumMap<>(TextRole.class);
    private volatile long typographyRevision;
    private final BooleanValue themeWave = bool("themeWave", true);
    private final BooleanValue combatantMainMenu = bool("combatantMainMenu", true);
    private final BooleanValue menuClockShowSeconds = bool("menuClockShowSeconds", false);
    private final ModeValue menuHoneycombPalette = mode("menuHoneycombPalette", "theme", "theme", "custom");
    private final BooleanValue menuHoneycombGrid = bool("menuHoneycombGrid", true);
    private final BooleanValue menuHoneycombCursorGlow = bool("menuHoneycombCursorGlow", true);
    private final BooleanValue menuHoneycombAmbient = bool("menuHoneycombAmbient", true);
    private final BooleanValue menuFluidEnabled = bool("menuFluidEnabled", true);
    private final BooleanValue menuCrystalBackground = bool("menuCrystalBackground", true);
    private final BooleanValue menuFluidRainbow = bool("menuFluidRainbow", false);
    private final NumberValue<Double> menuGridIntensity = number("menuGridIntensity", 1.0, 0.0, 2.5);
    private final NumberValue<Double> menuCursorIntensity = number("menuCursorIntensity", 1.0, 0.0, 2.5);
    private final NumberValue<Double> menuAmbientIntensity = number("menuAmbientIntensity", 1.0, 0.0, 2.5);
    private final NumberValue<Double> menuHoneycombBloom = number("menuHoneycombBloom", 1.0, 0.0, 2.0);
    private final NumberValue<Double> menuCrystalIntensity = number("menuCrystalIntensity", 0.85, 0.0, 1.5);
    private final NumberValue<Double> menuCrystalGloss = number("menuCrystalGloss", 0.72, 0.0, 1.5);
    private final NumberValue<Double> menuFluidIntensity = number("menuFluidIntensity", 1.0, 0.0, 2.5);
    private final NumberValue<Double> menuFluidSize = number("menuFluidSize", 1.0, 0.5, 2.5);
    private final NumberValue<Double> menuFluidVorticity = number("menuFluidVorticity", 1.0, 0.0, 2.5);
    private final NumberValue<Double> menuFluidBloom = number("menuFluidBloom", 0.9, 0.0, 2.5);
    private final ModeValue menuFluidQuality = mode("menuFluidQuality", "high", "balanced", "high", "ultra");
    private final RGBColorValue menuGridColor = value(new RGBColorValue("menuGridColor", "#895A30"));
    private final RGBColorValue menuGlowColor = value(new RGBColorValue("menuGlowColor", "#F2D65B"));
    private final RGBColorValue menuFluidColor = value(new RGBColorValue("menuFluidColor", "#BB61B0"));

    /** Canonical world anti-aliasing owner. MSAA and TAA are mutually exclusive. */
    private final ModeValue antialiasing3d = mode("antialiasing3d", "off", "off", "msaa", "taa");
    // Legacy source key is retained only to migrate old mainconfig values once.
    private final ModeValue legacyMsaa3d = mode("msaa3d", "off", "off", "2x", "4x");
    private final ModeValue msaa3dSamples = mode("msaa3dSamples", "4x", "2x", "4x");
    private final BooleanValue taaFxaa = bool("taaFxaa", true);
    private final BooleanValue taaSharpen = bool("taaSharpen", true);
    private final NumberValue<Double> taaSharpeningIntensity =
            number("taaSharpeningIntensity", 0.50, 0.0, 1.0);
    private final BooleanValue clickGuiModulesHints = bool("clickGuiModulesHints", true);
    private final BooleanValue clickGuiHudEditorHints = bool("clickGuiHudEditorHints", true);
    private final BooleanValue modernSodiumGui = bool("modernSodiumGui", true);
    private final BooleanValue modernIrisGui = bool("modernIrisGui", true);

    private VisualConfig() {
        boldText.subscribe(ignored -> typographyRevision++);
        primaryTextFamily.subscribe(ignored -> typographyRevision++);
        primaryTextPath.subscribe(ignored -> typographyRevision++);
        for (TextRole role : TextRole.values()) {
            ModeValue selection = fontSelection("textFamily_" + role.name().toLowerCase(Locale.ROOT));
            selection.subscribe(ignored -> typographyRevision++);
            roleFamilies.put(role, selection);
            FilePathValue path = fontPath("textPath_" + role.name().toLowerCase(Locale.ROOT));
            path.subscribe(ignored -> typographyRevision++);
            rolePaths.put(role, path);
        }
        loadConfig();
    }

    private ModeValue fontSelection(String name) {
        return value(new ModeValue(name, Fonts.PACK_DEFAULT, Fonts::familyOptions, VisualConfig::familyLabel));
    }

    private FilePathValue fontPath(String name) {
        return value(new FilePathValue(name, List.of("ttf", "otf")));
    }

    private static String familyLabel(String id) {
        if (Fonts.FROM_FILE.equals(id)) return I18n.get("typography.source.file");
        if (Fonts.PACK_DEFAULT.equals(id)) return I18n.get("typography.pack.default");
        String label = Fonts.familyLabel(id);
        return label != null ? label : I18n.get("typography.family.unavailable", id);
    }

    public boolean boldText() { return boldText.get(); }
    public String primaryTextFamily() { return primaryTextFamily.get(); }
    public String textFamily(TextRole role) { return roleFamilies.get(role).get(); }

    public String primaryTextPath() { return primaryTextPath.get(); }
    public String textPath(TextRole role) { return rolePaths.get(role).get(); }

    public Set<String> activeFontPaths() {
        Set<String> paths = new LinkedHashSet<>();
        if (Fonts.FROM_FILE.equals(primaryTextFamily.get()) && !primaryTextPath.get().isBlank()) {
            paths.add(primaryTextPath.get());
        }
        for (TextRole role : TextRole.values()) {
            String path = textPath(role);
            if (Fonts.FROM_FILE.equals(textFamily(role)) && !path.isBlank()) paths.add(path);
        }
        return Set.copyOf(paths);
    }

    public void observeFontPaths(OwnerScope owner, Runnable changed) {
        owner.own(primaryTextFamily.subscribe(ignored -> changed.run()));
        owner.own(primaryTextPath.subscribe(ignored -> changed.run()));
        for (TextRole role : TextRole.values()) {
            owner.own(roleFamilies.get(role).subscribe(ignored -> changed.run()));
            owner.own(rolePaths.get(role).subscribe(ignored -> changed.run()));
        }
    }

    public long typographyRevision() {
        return typographyRevision;
    }

    public static VisualConfig get() {
        return INSTANCE;
    }

    public boolean isThemeWaveEnabled() { return themeWave.get(); }

    public boolean isCombatantMainMenuEnabled() {
        return combatantMainMenu.get();
    }

    public boolean isMenuClockShowSeconds() {
        return menuClockShowSeconds.get();
    }

    public ModeValue menuHoneycombPaletteValue() { return menuHoneycombPalette; }
    public BooleanValue menuHoneycombGridValue() { return menuHoneycombGrid; }
    public BooleanValue menuHoneycombCursorGlowValue() { return menuHoneycombCursorGlow; }
    public BooleanValue menuHoneycombAmbientValue() { return menuHoneycombAmbient; }
    public BooleanValue menuFluidEnabledValue() { return menuFluidEnabled; }
    public BooleanValue menuCrystalBackgroundValue() { return menuCrystalBackground; }
    public BooleanValue menuFluidRainbowValue() { return menuFluidRainbow; }
    public NumberValue<Double> menuGridIntensityValue() { return menuGridIntensity; }
    public NumberValue<Double> menuCursorIntensityValue() { return menuCursorIntensity; }
    public NumberValue<Double> menuAmbientIntensityValue() { return menuAmbientIntensity; }
    public NumberValue<Double> menuHoneycombBloomValue() { return menuHoneycombBloom; }
    public NumberValue<Double> menuCrystalIntensityValue() { return menuCrystalIntensity; }
    public NumberValue<Double> menuCrystalGlossValue() { return menuCrystalGloss; }
    public NumberValue<Double> menuFluidIntensityValue() { return menuFluidIntensity; }
    public NumberValue<Double> menuFluidSizeValue() { return menuFluidSize; }
    public NumberValue<Double> menuFluidVorticityValue() { return menuFluidVorticity; }
    public NumberValue<Double> menuFluidBloomValue() { return menuFluidBloom; }
    public ModeValue menuFluidQualityValue() { return menuFluidQuality; }
    public RGBColorValue menuGridColorValue() { return menuGridColor; }
    public RGBColorValue menuGlowColorValue() { return menuGlowColor; }
    public RGBColorValue menuFluidColorValue() { return menuFluidColor; }
    public boolean menuCustomColors() { return "custom".equals(menuHoneycombPalette.get()); }
    public boolean menuFluidEnabled() { return menuFluidEnabled.get(); }
    public boolean menuCrystalBackgroundEnabled() { return menuCrystalBackground.get(); }
    public boolean menuGridEnabled() { return menuHoneycombGrid.get(); }
    public boolean menuCursorGlowEnabled() { return menuHoneycombCursorGlow.get(); }
    public boolean menuAmbientGlowEnabled() { return menuHoneycombAmbient.get(); }
    public float menuGridIntensity() { return menuGridIntensity.get().floatValue(); }
    public float menuCursorIntensity() { return menuCursorIntensity.get().floatValue(); }
    public float menuAmbientIntensity() { return menuAmbientIntensity.get().floatValue(); }
    public float menuHoneycombBloom() { return menuHoneycombBloom.get().floatValue(); }
    public float menuCrystalIntensity() { return menuCrystalIntensity.get().floatValue(); }
    public float menuCrystalGloss() { return menuCrystalGloss.get().floatValue(); }
    public float menuFluidIntensity() { return menuFluidIntensity.get().floatValue(); }
    public float menuFluidSize() { return menuFluidSize.get().floatValue(); }
    public float menuFluidVorticity() { return menuFluidVorticity.get().floatValue(); }
    public float menuFluidBloom() { return menuFluidBloom.get().floatValue(); }
    public String menuFluidQuality() { return menuFluidQuality.get(); }
    public boolean menuFluidRainbow() { return menuFluidRainbow.get(); }


    public String getAntialiasing3dMode() {
        String value = antialiasing3d.get();
        return value == null ? "off" : value;
    }

    public boolean isMsaa3dSelected() {
        return "msaa".equalsIgnoreCase(getAntialiasing3dMode());
    }

    public boolean isTaaSelected() {
        return "taa".equalsIgnoreCase(getAntialiasing3dMode());
    }

    public boolean isTaaRuntimeActive() {
        return IrisAaIntegration.resolve(getAntialiasing3dMode()).owner() == IrisAaOwner.COMBATANT_TAA;
    }

    public int getMsaa3dSamples() {
        var ownership = IrisAaIntegration.resolve(getAntialiasing3dMode());
        if (ownership.owner() != IrisAaOwner.COMBATANT_MSAA) return 0;
        // The vanilla/Sodium wrapper must not wrap Iris' main target. A shaderpack adapter
        // allocates and resolves multisample gbuffer attachments at Iris' own world boundary.
        if (ownership.shaderpackActive()) return 0;
        return getConfiguredMsaa3dSamples();
    }

    public int getConfiguredMsaa3dSamples() {
        String value = msaa3dSamples.get();
        if (value == null) return 4;
        if (value.equalsIgnoreCase("2x")) return 2;
        return 4;
    }

    public boolean isTaaFxaaEnabled() {
        return taaFxaa.get();
    }

    public boolean isTaaSharpenEnabled() {
        return taaSharpen.get();
    }

    public float getTaaSharpeningIntensity() {
        return taaSharpeningIntensity.get().floatValue();
    }

    public boolean isClickGuiModulesHintsEnabled() {
        return clickGuiModulesHints.get();
    }

    public boolean isClickGuiHintsEnabled() {
        return clickGuiModulesHints.get();
    }

    public void setClickGuiModulesHintsEnabled(boolean enabled) {
        clickGuiModulesHints.set(enabled);
        saveConfig();
    }

    public void setClickGuiHintsEnabled(boolean enabled) {
        setClickGuiModulesHintsEnabled(enabled);
    }

    public boolean isClickGuiHudEditorHintsEnabled() {
        return clickGuiHudEditorHints.get();
    }

    public void setClickGuiHudEditorHintsEnabled(boolean enabled) {
        clickGuiHudEditorHints.set(enabled);
        saveConfig();
    }

    public boolean isModernSodiumGuiEnabled() {
        return modernSodiumGui.get();
    }

    public boolean isModernIrisGuiEnabled() {
        return modernIrisGui.get();
    }

    @Override
    protected void afterLoad() {
        String legacy = legacyMsaa3d.get();
        if ("off".equalsIgnoreCase(getAntialiasing3dMode()) && legacy != null && !"off".equalsIgnoreCase(legacy)) {
            antialiasing3d.set("msaa");
            msaa3dSamples.set("2x".equalsIgnoreCase(legacy) ? "2x" : "4x");
        }
        // Old key remains serialized as OFF only for backward-compatible config parsing.
        legacyMsaa3d.set("off");
    }

    @Override
    public SettingTextMetadata textMetadata(ConfigValue<?> value) {
        if (value == primaryTextFamily) return SettingTextMetadata.untranslatedOptions();
        for (ModeValue family : roleFamilies.values()) {
            if (value == family) return SettingTextMetadata.untranslatedOptions();
        }
        return null;
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        List<SettingDef> definitions = new ArrayList<>(settings(
                SettingDef.mode(antialiasing3d),
                SettingDef.mode(msaa3dSamples).visibleWhen(this::isMsaa3dSelected),
                SettingDef.bool(taaFxaa).visibleWhen(this::isTaaSelected),
                SettingDef.bool(taaSharpen).visibleWhen(this::isTaaSelected),
                SettingDef.number(taaSharpeningIntensity)
                        .visibleWhen(() -> isTaaSelected() && taaSharpen.get()),
                SettingDef.bool(themeWave),
                SettingDef.bool(combatantMainMenu),
                SettingDef.bool(menuClockShowSeconds),
                SettingDef.bool(modernSodiumGui),
                SettingDef.bool(modernIrisGui)
        ));
        definitions.add(SettingDef.bool(boldText));
        definitions.add(SettingDef.mode(primaryTextFamily));
        definitions.add(SettingDef.text(primaryTextPath)
                .visibleWhen(() -> Fonts.FROM_FILE.equals(primaryTextFamily.get())));
        for (TextRole role : TextRole.values()) {
            definitions.add(SettingDef.mode(roleFamilies.get(role)));
            definitions.add(SettingDef.text(rolePaths.get(role))
                    .visibleWhen(() -> Fonts.FROM_FILE.equals(textFamily(role))));
        }
        return definitions;
    }

}
