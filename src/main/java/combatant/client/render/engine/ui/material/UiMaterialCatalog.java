/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

public final class UiMaterialCatalog {
    private static final UiGlassOpticsSpec REACTIVE_SMOKED = UiGlassOpticsSpec.LIQUID
            .withMode(UiGlassOpticsSpec.Mode.REACTIVE_SMOKED).withCleanReveal(0.0f)
            .withChromaticAberration(0.075f)
            .withOpticalThickness(1.28f).withSurfaceRoughness(0.34f)
            .withFrost(0.24f).withReactiveCoating(0.36f);

    private static final UiGlassOpticsSpec SOFT_LENS = UiGlassOpticsSpec.LIQUID
            .withMode(UiGlassOpticsSpec.Mode.SOFT_LENS).withCleanReveal(0.0f)
            .withMagnification(1.055f).withChromaticAberration(0.14f)
            .withOpticalThickness(1.65f).withSurfaceRoughness(0.13f)
            .withThinFilm(460f, 0.18f).withReactiveCoating(0.22f);

    private static final UiGlassOpticsSpec ETCHED_GLASS = UiGlassOpticsSpec.LIQUID
            .withMode(UiGlassOpticsSpec.Mode.ETCHED_GLASS).withCleanReveal(0.0f)
            .withChromaticAberration(0.018f)
            .withSurfaceRoughness(0.67f).withFrost(0.78f)
            .withOpticalThickness(0.88f);

    private static final Object BUILTIN_OWNER = new Object();
    private static final UiMaterialRegistry REGISTRY = new UiMaterialRegistry();

    static {
        solid("ice", UiSurfaceMaterialSpec.ICE, "light-ice");
        solid("graphite", UiSurfaceMaterialSpec.GRAPHITE);
        solid("ceramic", UiSurfaceMaterialSpec.CERAMIC);
        solid("brushed-metal", UiSurfaceMaterialSpec.BRUSHED_METAL, "brushed", "brushedmetal");
        solid("satin-titanium", UiSurfaceMaterialSpec.SATIN_TITANIUM, "satin", "titanium", "satin-metal");
        solid("soft-touch", UiSurfaceMaterialSpec.SOFT_TOUCH, "softtouch", "polymer");
        solid("phosphor-led", UiSurfaceMaterialSpec.PHOSPHOR_LED, "led", "dot-matrix", "dotmatrix");

        glass("liquid", UiGlassOpticsSpec.LIQUID);
        glass("reactive-smoked", REACTIVE_SMOKED, "smoked-glass");
        glass("soft-lens", SOFT_LENS);
        glass("etched-glass", ETCHED_GLASS);

        honeycomb("hex-path", UiHoneycombMaterialSpec.HEX_PATH);
        honeycomb("subtle", UiHoneycombMaterialSpec.SUBTLE, "low");
        honeycomb("emissive", UiHoneycombMaterialSpec.EMISSIVE, "bright");

        REGISTRY.register(BUILTIN_OWNER, UiShaderMaterialSpec.definition(id("shader", "tint-band"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/tint_band.glsl"), List.of(
                        new UiShaderMaterialSpec.Scalar("intensity", UiMaterialRegistry.Unit.FRACTION, 0f, 1f, 0.65f),
                        new UiShaderMaterialSpec.Color("tint", 0xff99bbff),
                        new UiShaderMaterialSpec.Toggle("enabled", true))));
    }

    private UiMaterialCatalog() {}

    public static UiMaterialRegistry registry() { return REGISTRY; }

    public static UiSurfaceMaterialSpec solid(String name) {
        return lookup("solid", name, UiSurfaceMaterialSpec.class, null);
    }

    public static UiGlassOpticsSpec glass(String name) {
        return lookup("glass", name, UiGlassOpticsSpec.class, UiGlassOpticsSpec.LIQUID);
    }

    public static UiHoneycombMaterialSpec honeycomb(String name) {
        return lookup("honeycomb", name, UiHoneycombMaterialSpec.class, UiHoneycombMaterialSpec.HEX_PATH);
    }

    private static <T> T lookup(String category, String name, Class<T> type, T fallback) {
        String normalized = name == null ? "" : name.strip();
        // Explicit namespaced IDs are not rewritten; normalize only the existing shorthand names.
        Identifier id = normalized.indexOf(':') >= 0 ? Identifier.tryParse(normalized)
                : Identifier.tryParse("combatant:material/" + category + "/"
                        + normalized.toLowerCase(Locale.ROOT).replace('_', '-'));
        var definition = REGISTRY.find(id, type);
        return definition == null ? fallback : definition.defaults();
    }

    private static void solid(String name, UiSurfaceMaterialSpec preset, String... aliases) {
        register("solid", name, UiSurfaceMaterialSpec.class, preset, UiMaterialSchemas.SURFACE,
                material -> new UiMaterialRegistry.Inputs(
                        material.samplesBackdrop() ? material.lighting().source() : UiMaterialLightingSpec.Source.NONE,
                        false, material.usesMaterialTexture()), UiMaterialSchemas::surface, aliases);
    }

    private static void glass(String name, UiGlassOpticsSpec preset, String... aliases) {
        register("glass", name, UiGlassOpticsSpec.class, preset, UiMaterialSchemas.OPTICS,
                optics -> UiMaterialRegistry.Inputs.BACKDROP, UiMaterialSchemas::optics, aliases);
    }

    private static void honeycomb(String name, UiHoneycombMaterialSpec preset, String... aliases) {
        register("honeycomb", name, UiHoneycombMaterialSpec.class, preset, UiMaterialSchemas.HONEYCOMB,
                material -> UiMaterialRegistry.Inputs.NONE, UiMaterialSchemas::honeycomb, aliases);
    }

    private static <T> void register(String category, String name, Class<T> type, T preset,
                                     List<UiMaterialRegistry.Parameter<T, ?>> parameters,
                                     Function<T, UiMaterialRegistry.Inputs> inputs,
                                     UiMaterialRegistry.Factory<T> factory, String... aliases) {
        var key = new UiMaterialRegistry.Key<>(id(category, name), type);
        var ids = new Identifier[aliases.length];
        for (int i = 0; i < aliases.length; i++) ids[i] = id(category, aliases[i]);
        REGISTRY.register(BUILTIN_OWNER, new UiMaterialRegistry.Definition<>(key, preset, parameters, inputs, factory), ids);
    }

    private static Identifier id(String category, String name) {
        return Identifier.fromNamespaceAndPath("combatant", "material/" + category + "/" + name);
    }
}
