/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.PrecisionNumberValue;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;
import java.text.DecimalFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Independent, persisted optical controls for one HUD element's glass surface. */
public final class HudGlassSettings implements SettingTextMetadataProvider {
    private final UiGlassOpticsSpec defaults;
    private final List<SettingDef> settings;
    private final List<ConfigValue<?>> values;
    private final Map<ConfigValue<?>, SettingTextMetadata> textMetadata = new IdentityHashMap<>();
    private final BooleanValue customize;
    private final NumberValue<Float> refraction;
    private final NumberValue<Float> chromatic;
    private final NumberValue<Float> magnification;
    private final NumberValue<Float> bevelWidth;
    private final NumberValue<Float> bevelDepth;
    private final NumberValue<Float> cleanReveal;
    private final NumberValue<Float> interaction;
    private final NumberValue<Float> interactionRadius;
    private final NumberValue<Float> viscosity;
    private final NumberValue<Float> thickness;
    private final NumberValue<Float> refractiveIndex;
    private final NumberValue<Float> roughness;
    private final NumberValue<Float> frost;
    private final NumberValue<Float> filmThickness;
    private final NumberValue<Float> filmStrength;
    private final NumberValue<Float> coating;
    private final BooleanValue specular;
    private final NumberValue<Float> themeBlend;

    public HudGlassSettings(String owner, UiGlassOpticsSpec defaults) {
        this(owner, defaults, defaults);
    }

    public HudGlassSettings(String owner, UiGlassOpticsSpec defaults, UiGlassOpticsSpec initialValues) {
        this.defaults = defaults;
        String prefix = owner + "_glass_";
        customize = new BooleanValue(prefix + "customize", false);
        themeBlend = number(prefix, "theme_blend", 0.30f, 0f, 1f);
        refraction = number(prefix, "refraction", initialValues.refraction(), -0.08f, 0.08f);
        chromatic = number(prefix, "chromatic", initialValues.chromaticAberration(), 0f, 0.95f);
        magnification = number(prefix, "magnification", initialValues.magnification(), 0.65f, 1.8f);
        bevelWidth = number(prefix, "bevel_width", initialValues.bevelWidth(), 0.001f, 1f);
        bevelDepth = number(prefix, "bevel_depth", initialValues.bevelDepth(), -0.15f, 0.15f);
        cleanReveal = number(prefix, "clean_reveal", initialValues.cleanReveal(), 0f, 1f);
        interaction = number(prefix, "interaction", initialValues.interactionStrength(), 0f, 5f);
        interactionRadius = number(prefix, "interaction_radius", initialValues.interactionRadius(), 0f, 2f);
        viscosity = number(prefix, "viscosity", initialValues.interactionViscosity(), 0f, 1f);
        thickness = number(prefix, "optical_thickness", initialValues.opticalThickness(), 0f, 2.5f);
        refractiveIndex = number(prefix, "ior", initialValues.refractiveIndex(), 1f, 2f);
        roughness = number(prefix, "roughness", initialValues.surfaceRoughness(), 0f, 1f);
        frost = number(prefix, "frost", initialValues.frost(), 0f, 1f);
        filmThickness = number(prefix, "film_thickness", initialValues.filmThicknessNm(), 0f, 1200f);
        filmStrength = number(prefix, "film_strength", initialValues.filmStrength(), 0f, 1f);
        coating = number(prefix, "reactive_coating", initialValues.reactiveCoating(), 0f, 1f);
        specular = new BooleanValue(prefix + "specular", initialValues.specular());
        settings = createSettings();
        values = settings.stream().<ConfigValue<?>>map(SettingDef::value).toList();
    }

    private static NumberValue<Float> number(String prefix, String name, float initial, float min, float max) {
        return new PreciseFloatValue(prefix + name, initial, min, max);
    }

    // Standard NumberValue truncates floating-point config to 2 decimal places;
    // 0.0045 refraction and 0.023 bevel depth must survive save/load intact.
    private static final class PreciseFloatValue extends NumberValue<Float> implements PrecisionNumberValue {
        private PreciseFloatValue(String name, float initial, float min, float max) {
            super(name, initial, min, max);
        }

        @Override
        public int decimalPlaces() {
            return 4;
        }

        @Override
        public Object toJson() {
            return Math.round(get() * 10000.0d) / 10000.0d;
        }

        @Override
        public String toDisplay() {
            return new DecimalFormat("0.####").format(get());
        }
    }

    @Override
    public SettingTextMetadata textMetadata(ConfigValue<?> value) {
        return value == null ? null : textMetadata.get(value);
    }

    private SettingDef withCommon(SettingDef def, String key) {
        if (def.value() != null) textMetadata.put(def.value(), SettingTextMetadata.common(key));
        return def;
    }

    private List<SettingDef> createSettings() {
        return List.of(
                withCommon(SettingDef.bool(customize), "hud_glass.customize"),
                withCommon(SettingDef.number(themeBlend), "hud_glass.theme_blend")
                        .visibleWhen(customize::get),
                numberDefinition(refraction, "refraction"),
                numberDefinition(chromatic, "chromatic"),
                numberDefinition(magnification, "magnification"),
                numberDefinition(bevelWidth, "bevel_width"),
                numberDefinition(bevelDepth, "bevel_depth"),
                numberDefinition(cleanReveal, "clean_reveal"),
                numberDefinition(interaction, "interaction"),
                numberDefinition(interactionRadius, "interaction_radius"),
                numberDefinition(viscosity, "viscosity"),
                numberDefinition(thickness, "optical_thickness"),
                numberDefinition(refractiveIndex, "ior"),
                numberDefinition(roughness, "roughness"),
                numberDefinition(frost, "frost"),
                numberDefinition(filmThickness, "film_thickness"),
                numberDefinition(filmStrength, "film_strength"),
                numberDefinition(coating, "reactive_coating"),
                withCommon(SettingDef.bool(specular), "hud_glass.specular")
                        .visibleWhen(customize::get));
    }

    private SettingDef numberDefinition(NumberValue<Float> value, String key) {
        return withCommon(SettingDef.number(value), "hud_glass." + key).visibleWhen(customize::get);
    }

    public List<SettingDef> settings() {
        return settings;
    }

    public List<ConfigValue<?>> values() {
        return values;
    }

    public boolean customized() {
        return customize.get();
    }

    /**
     * Retains internal sub-surface profiles (button lenses, hit reactions) at defaults.
     * Relative adjustments preserve their differences; setting a multiplier to zero
     * reliably disables that property on every sub-surface.
     */
    public UiGlassOpticsSpec apply(UiGlassOpticsSpec original) {
        if (original == null) original = defaults;
        if (!customize.get()) return original;
        // Build one immutable spec, not a chain of temporary specs on the render thread.
        return new UiGlassOpticsSpec(
                original.mode(),
                adjust(original.refraction(), defaults.refraction(), refraction.get()),
                adjust(original.bevelWidth(), defaults.bevelWidth(), bevelWidth.get()),
                adjust(original.bevelDepth(), defaults.bevelDepth(), bevelDepth.get()),
                adjust(original.interactionStrength(), defaults.interactionStrength(), interaction.get()),
                adjust(original.interactionRadius(), defaults.interactionRadius(), interactionRadius.get()),
                adjust(original.interactionViscosity(), defaults.interactionViscosity(), viscosity.get()),
                adjust(original.cleanReveal(), defaults.cleanReveal(), cleanReveal.get()),
                adjust(original.chromaticAberration(), defaults.chromaticAberration(), chromatic.get()),
                adjust(original.magnification(), defaults.magnification(), magnification.get()),
                original.shapeDeformation(),
                original.tiltXDegrees(), original.tiltYDegrees(), specular.get(), original.chromaticMotion(),
                adjust(original.opticalThickness(), defaults.opticalThickness(), thickness.get()),
                adjust(original.refractiveIndex(), defaults.refractiveIndex(), refractiveIndex.get()),
                adjust(original.surfaceRoughness(), defaults.surfaceRoughness(), roughness.get()),
                adjust(original.frost(), defaults.frost(), frost.get()),
                adjust(original.filmThicknessNm(), defaults.filmThicknessNm(), filmThickness.get()),
                filmStrength.get(),
                adjust(original.reactiveCoating(), defaults.reactiveCoating(), coating.get()),
                themeBlend.get());
    }

    private static float adjust(float original, float base, float selected) {
        if (Float.compare(selected, base) == 0) return original;
        if (Float.compare(selected, 0f) == 0) return 0f;
        // Zero-default properties can still be enabled on every HUD surface.
        if (Math.abs(base) < 0.00001f) return original + selected;
        return original * (selected / base);
    }
}
