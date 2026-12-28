/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiPolygonLowering;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlassComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiMaterialComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRadialComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSurfaceEffectComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import combatant.client.render.engine.ui.material.UiCellularStructureSpec;
import combatant.client.render.engine.ui.material.UiIceMaterialSpec;
import combatant.client.render.engine.ui.material.UiGlowSpec;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.ui.material.UiMaterialCatalog;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import combatant.client.render.engine.ui.material.UiMaterialTextureSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import java.util.Locale;

public final class UiShapeRenderer {
    private UiGeometryComponent<UiPrimitive, UiPaint> polygonComponent;

    private UiGeometryComponent<UiCompoundSdf, UiPaint> compoundComponent;

    private final int[] gradientCornersTmp = new int[4];

    private static LiquidGlassPreset glassPreset(UiProps props) {
        String value = props != null ? props.string("glassPreset", "balanced") : "balanced";
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "light" -> LiquidGlassPreset.LIGHT;
            case "heavy" -> LiquidGlassPreset.HEAVY;
            case "hud-small", "hud_small" -> LiquidGlassPreset.HUD_SMALL;
            case "hud-large", "hud_large" -> LiquidGlassPreset.HUD_LARGE;
            case "health", "health-bar", "health_bar" -> LiquidGlassPreset.HEALTH_BAR;
            default -> LiquidGlassPreset.BALANCED;
        };
    }

    private static UiSurfaceMaterialSpec surfaceMaterial(UiProps props) {
        if (props == null) return null;
        UiSurfaceMaterialSpec base = UiMaterialCatalog.solid(props.string("materialMode", ""));
        if (base == null) return null;
        boolean themed = props.bool("materialThemeSync", false);
        int accent = resolveColor(props.get("materialAccent"),
                themed ? combatant.client.features.theme.Theme.theme().accent() : base.accentArgb(), 1.0f);
        if (base.mode() == UiSurfaceMaterialSpec.Mode.ICE) {
            UiIceMaterialSpec ice = new UiIceMaterialSpec(
                    props.number("iceSeed", base.ice().seed()),
                    props.number("iceDensity", props.number("materialDetailScale", base.ice().density())),
                    props.number("iceFrost", props.number("materialRoughness", base.ice().frost())),
                    props.number("iceCracks", props.number("materialBevelStrength", base.ice().cracks())),
                    props.number("iceBlueAbsorption", base.ice().blueAbsorption()),
                    props.number("iceDisplacementPx", base.ice().displacementPx()),
                    props.number("iceFacetContrast", base.ice().facetContrast()),
                    props.number("iceClarity", base.ice().clarity()));
            return ice.asSurface().withAccent(accent);
        }
        boolean microtexture = props.bool("materialMicrotexture", base.microtextureEnabled());
        UiMaterialTextureSpec profile = base.texture();
        profile = new UiMaterialTextureSpec(
                props.number("materialPatternScale", props.number("materialTileSize", profile.tileSizePx())),
                props.number("materialNormalStrength", profile.normalStrength()),
                props.number("materialRelief", props.number("materialHeightStrength", profile.heightStrength())),
                props.number("materialRoughnessVariation", profile.roughnessVariation()),
                props.number("materialMetallic", profile.metallic()),
                props.number("materialSpecularStrength", profile.specularStrength()),
                props.number("materialTintStrength", profile.tintStrength()),
                props.number("materialAnisotropy", profile.anisotropy()),
                props.number("materialDirection", profile.directionDegrees()));
        UiSurfaceMaterialSpec resolved = base.withMicrotexture(microtexture)
                .withAccent(accent)
                .withParameters(
                        props.number("materialDetailScale", base.detailScale()),
                        props.number("materialRoughness", base.roughness()),
                        props.number("materialBevelStrength", base.bevelStrength()),
                        props.number("materialResponse", base.response())
                );
        resolved = resolved.withDetailSpec(profile);
        if (props.bool("materialSceneLighting", false)) {
            String sceneSource = props.string("materialSceneSource", "current");
            resolved = resolved.withLighting(new UiMaterialLightingSpec(
                    "captured".equalsIgnoreCase(sceneSource)
                            ? UiMaterialLightingSpec.Source.CAPTURED_SCENE
                            : UiMaterialLightingSpec.Source.CURRENT_TARGET,
                    props.number("materialSceneStrength", 0.45f),
                    props.number("materialSceneRadius", 11f)));
        }
        return resolved;
    }

    /** Exact analytic TL/TR/BR/BL arcs for material and structure overlays. */
    private static boolean drawRoundedMaterial(UiDrawContext renderer, UiProps props,
                                               double x, double y, double w, double h,
                                               float tl, float tr, float br, float bl,
                                               UiPaint fillPaint, boolean glassActive) {
        UiSurfaceMaterialSpec material = surfaceMaterial(props);
        boolean voronoiSelection = "voronoi".equalsIgnoreCase(props.string("materialMode", ""));
        String structureMode = props.string("structureMode", voronoiSelection ? "voronoi" : "")
                .strip().toLowerCase(Locale.ROOT);
        UiCellularStructureSpec preset = switch (structureMode) {
            case "voronoi", "cells", "voronoi-cells" -> UiCellularStructureSpec.CELLS;
            case "voronoi-cracks", "cracks" -> UiCellularStructureSpec.CRACKS;
            case "voronoi-crystal", "crystalline" -> UiCellularStructureSpec.CRYSTALLINE;
            case "voronoi-relief", "cellular-relief" -> UiCellularStructureSpec.RELIEF;
            default -> null;
        };
        boolean defaultHudWeather = material == null && preset == null && !glassActive
                && props.get("materialMode") != null
                && combatant.client.features.gui.hud.HudClimateSurface.materialHudScopeActive()
                && combatant.client.features.gui.hud.HudClimateSurface.materialClimate().active();
        if ((material == null && preset == null && !defaultHudWeather)
                || w <= 0.0 || h <= 0.0) return false;
        UiBoxShape box = UiShape.roundedRect(x, y, w, h, tl, tr, br, bl);
        if (material != null) {
            // ICE on Liquid Glass is already handled by UiBackdropRuntime as a
            // glass visual. Never paint solid ICE on top of that scene.
            if (!(glassActive && material.mode() == UiSurfaceMaterialSpec.Mode.ICE)) {
                renderer.submit(UiMaterialComponent.materialPrimitive(box,
                        glassActive ? fillPaint.withAlphaScale(Math.clamp(props.number("materialCoatOpacity", 0.30f), 0f, 1f)) : fillPaint, material));
            }
        } else if (!glassActive) {
            // The structure coat shares the exact resolved box and the ordinary paint path.
            renderer.submit(UiBoxComponent.box(box, fillPaint));
        }
        if (preset != null) {
            UiCellularStructureSpec structure = new UiCellularStructureSpec(preset.profile(),
                    props.number("structureCellSize", preset.cellSizePx()),
                    props.number("structureJitter", preset.jitter()),
                    props.number("structureLineWidth", preset.seamWidthPx()),
                    props.number("structureDepth", preset.depth()),
                    props.number("structureOpacity", preset.opacity()),
                    props.number("structureSeed", preset.seed()));
            int tint = resolveColor(props.get("structureColor"),
                    combatant.client.features.theme.Theme.theme().accent(), 1.0f);
            renderer.submit(UiMaterialComponent.cellularPrimitive(box, UiPaint.solid(tint), structure));
        }
        if (!glassActive && props.bool("environmentalEffects", true)) {
            combatant.client.features.gui.hud.HudClimateSurface.drawMaterialClimate(renderer,
                    box, 0.8f);
        }
        return true;
    }

    private static boolean hasFillCornerColors(UiProps props) {
        return first(props, "topLeftColor", "cTopLeft") != null
                || first(props, "topRightColor", "cTopRight") != null
                || first(props, "bottomRightColor", "cBottomRight") != null
                || first(props, "bottomLeftColor", "cBottomLeft") != null;
    }

    private static boolean hasStrokeCornerColors(UiProps props) {
        return props.get("strokeTopLeftColor") != null
                || props.get("strokeTopRightColor") != null
                || props.get("strokeBottomRightColor") != null
                || props.get("strokeBottomLeftColor") != null;
    }

    private static boolean hasLinearGradient(UiProps props) {
        return props.get("startColor") != null || props.get("endColor") != null;
    }

    private static boolean hasStrokeLinearGradient(UiProps props) {
        return props.get("strokeStartColor") != null || props.get("strokeEndColor") != null;
    }

    private static Object first(UiProps props, String first, String second) {
        Object value = props.get(first);
        return value != null ? value : props.get(second);
    }

    // Lookup order per corner: cutXX, chamferXX, cutLongName, chamferLongName. Built once instead
    // of concatenating four keys per corner per shape per frame.
    private static final String[] CORNER_TL = {"cutTL", "chamferTL", "cutTopLeft", "chamferTopLeft"};
    private static final String[] CORNER_TR = {"cutTR", "chamferTR", "cutTopRight", "chamferTopRight"};
    private static final String[] CORNER_BR = {"cutBR", "chamferBR", "cutBottomRight", "chamferBottomRight"};
    private static final String[] CORNER_BL = {"cutBL", "chamferBL", "cutBottomLeft", "chamferBottomLeft"};

    private static float chamferCorner(UiProps props, String[] keys, float fallback) {
        for (String key : keys) {
            Object value = props.get(key);
            if (value != null) return number(value, fallback);
        }
        return fallback;
    }

    private static float number(Object value, float fallback) {
        if (value instanceof Number n) return n.floatValue();
        if (value instanceof String s) {
            try {
                return Float.parseFloat(s);
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static void computeLinearGradientCornerColors(float width,
                                                          float height,
                                                          int startArgb,
                                                          int endArgb,
                                                          float angleDeg,
                                                          float offsetPx,
                                                          int[] out) {
        float angle = (float) Math.toRadians(angleDeg);
        float dirX = (float) Math.cos(angle);
        float dirY = (float) Math.sin(angle);

        float p0 = 0.0f;
        float p1 = width * dirX;
        float p2 = height * dirY;
        float p3 = width * dirX + height * dirY;
        float minProj = Math.min(Math.min(p0, p1), Math.min(p2, p3));
        float maxProj = Math.max(Math.max(p0, p1), Math.max(p2, p3));
        float range = Math.max(0.0001f, maxProj - minProj);

        out[0] = mixArgb(startArgb, endArgb, clamp01((p0 + offsetPx - minProj) / range));
        out[1] = mixArgb(startArgb, endArgb, clamp01((p1 + offsetPx - minProj) / range));
        out[2] = mixArgb(startArgb, endArgb, clamp01((p3 + offsetPx - minProj) / range));
        out[3] = mixArgb(startArgb, endArgb, clamp01((p2 + offsetPx - minProj) / range));
    }

    private static int mixArgb(int a, int b, float t) {
        float u = 1.0f - t;
        int aa = Math.round(((a >>> 24) & 0xFF) * u + ((b >>> 24) & 0xFF) * t);
        int rr = Math.round(((a >>> 16) & 0xFF) * u + ((b >>> 16) & 0xFF) * t);
        int gg = Math.round(((a >>> 8) & 0xFF) * u + ((b >>> 8) & 0xFF) * t);
        int bb = Math.round((a & 0xFF) * u + (b & 0xFF) * t);
        return (aa << 24) | (rr << 16) | (gg << 8) | bb;
    }

    private static UiVectorSpace vectorSpace(UiProps props, UiVectorSpace vector) {
        if (vector == null || props == null) return null;
        String coordinates = props.string("coordinateSpace", "viewBox").trim().toLowerCase(Locale.ROOT);
        return coordinates.equals("local") || coordinates.equals("bounds") ? null : vector;
    }

    private static UiBounds vectorPrimitiveBounds(UiProps props, UiVectorSpace vector, UiBounds fallback) {
        if (vector == null || props == null) return fallback;
        Object rawX = props.get("vectorX");
        Object rawY = props.get("vectorY");
        Object rawW = props.get("vectorWidth");
        Object rawH = props.get("vectorHeight");
        if (rawX == null || rawY == null || rawW == null || rawH == null) return fallback;
        return vector.logicalRect(
                number(rawX, 0.0f),
                number(rawY, 0.0f),
                Math.max(0.0f, number(rawW, 0.0f)),
                Math.max(0.0f, number(rawH, 0.0f))
        );
    }

    private static float clamp01(float value) {
        if (value < 0.0f) return 0.0f;
        if (value > 1.0f) return 1.0f;
        return value;
    }

    void render(UiNode node, UiBounds logicalBounds, UiRenderContext context,
                UiAssetRegistry registry, UiAssetTextureAccess assetAccess) {
        if (node == null || logicalBounds == null || context == null || context.commands() == null) return;
        if (logicalBounds.width() <= 0.0f || logicalBounds.height() <= 0.0f) return;
        float alpha = context.alpha();
        if (alpha <= 0.001f) return;
        renderShapeInternal(node, context, logicalBounds, alpha, registry, assetAccess);
    }

    private void renderShapeInternal(UiNode node, UiRenderContext context, UiBounds logicalBounds, float alpha,
                                     UiAssetRegistry registry, UiAssetTextureAccess assetAccess) {
        UiProps props = node.props();
        UiStyle style = node.style();
        UiDrawContext renderer = context.commands();
        String shape = props.string("shape", "chamfered").toLowerCase(Locale.ROOT);
        UiVectorSpace vector = vectorSpace(props, context.vectorSpace());
        UiBounds primitiveLogicalBounds = vectorPrimitiveBounds(props, vector, logicalBounds);
        UiBounds bounds = context.renderBounds(primitiveLogicalBounds);
        var nativeFill = props.get("fill") instanceof UiGradientDescriptor.Binding binding ? binding : null;
        var nativeStroke = props.get("stroke") instanceof UiGradientDescriptor.Binding binding ? binding : null;
        int fill = nativeFill != null ? 0 : UiRenderColors.applyAlpha(UiReactiveVisual.color(node, "fill", style.backgroundColor() != null ? style.backgroundColor() : 0x00000000), alpha);
        int stroke = nativeStroke != null ? 0 : UiRenderColors.applyAlpha(UiReactiveVisual.color(node, "stroke", style.strokeColor() != null ? style.strokeColor() : 0x00000000), alpha);
        float strokeWidth = context.renderLength(props.number("strokeWidth", style.strokeWidth()));
        if (props.get("strokeWidthMorphTo") != null) {
            float target = context.renderLength(props.number("strokeWidthMorphTo", style.strokeWidth()));
            float motion = UiReactiveVisual.signal(node, props.string("strokeWidthMorphSignal", "selected"));
            strokeWidth += (target - strokeWidth) * motion;
        }
        // Retained selection-driven translation for controls such as a Switch thumb.
        // Applied in logical units after projection; no per-component Java geometry patches.
        double translateX = context.renderLength(props.number("translateXTo", 0.0f))
                * UiReactiveVisual.signal(node, props.string("translateXSignal", "selected"));
        double x = bounds.x() + translateX;
        double y = bounds.y();
        double w = Math.max(0.0, context.renderLength(props.number("renderWidth", primitiveLogicalBounds.width())));
        double h = Math.max(0.0, context.renderLength(props.number("renderHeight", primitiveLogicalBounds.height())));
        float logicalCut = props.number("cut", props.number("chamfer", style.radius()));
        double cut = context.renderLength(logicalCut);
        boolean linearGradient = hasLinearGradient(props);
        int gradientStart = resolveColor(props.get("startColor"), fill, alpha);
        int gradientEnd = resolveColor(props.get("endColor"), fill, alpha);
        float gradientAngle = props.number("angle", 90.0f);
        float gradientOffset = context.renderLength(props.number("offset", 0.0f));

        boolean primitiveShape = UiShapeGeometry.isPrimitiveShape(shape);
        boolean compoundShape = UiShapeGeometry.isCompoundShape(shape);
        boolean flexibleBox = !primitiveShape && !compoundShape && UiShapeGeometry.isBoxShape(shape, props);
        var nativeMaterial = props.get("material") instanceof UiRetainedMaterial<?> binding ? binding : null;
        if (nativeMaterial != null && !UiRetainedMaterial.supportsRoute(props, primitiveShape, compoundShape, flexibleBox)) {
            nativeMaterial.reject("Unsupported shape or conflicting legacy material mode");
            return;
        }
        boolean nativeGradient = nativeFill != null || nativeStroke != null;
        if (nativeGradient) {
            requireNativeGradients(props, shape, primitiveShape, compoundShape, flexibleBox, nativeFill, nativeStroke);
            if (!(w > 0.0) || !(h > 0.0)) return;
        }
        // Backdrop effects must use the same authored silhouette as the painted shape.
        if (!primitiveShape && !compoundShape && !(nativeGradient && flexibleBox)) {
            renderShapeBlur(renderer, props, style, shape, x, y, w, h, cut, alpha, context);
            renderShapeLiquidGlass(renderer, node, props, style, shape, x, y, w, h, alpha, context);
        }

        if (compoundShape) {
            UiCompoundSdf compound = UiShapeGeometry.buildCompoundSdf(props, shape, x, y, w, h, context.transform().scale());
            UiPaint preparedFill = nativeFill == null ? null : nativeFill.resolve(compound.bounds(), context.transform().scale(), alpha);
            UiPaint preparedStroke = nativeStrokePaint(nativeStroke, compound.bounds(), context.transform().scale(), alpha, strokeWidth);
            if (props.bool("liquidGlass", style.liquidGlass())) {
                UiBackdropRuntime.drawLiquidGlass(renderer, node, UiRect.of(x, y, w, h), props, () ->
                        renderer.submit(UiGlassComponent.liquidGlassCompound(
                                compound,
                                resolveColor(props.get("glassTint"), 0xFFFFFFFF, alpha),
                                props.number("glassAlpha", 1.0f) * alpha,
                                props.number("blurAlpha", style.blurAlpha()) * alpha,
                                glassPreset(props)
                        )));
            }
            UiPaint fillPaint = preparedFill != null ? preparedFill
                    : buildPaint(props, fill, linearGradient, gradientStart, gradientEnd, gradientAngle, gradientOffset, alpha);
            if (fillPaint.hasVisibleAlpha()) {
                if (nativeMaterial != null) nativeMaterial.draw(renderer, compound, fillPaint, registry, assetAccess);
                else {
                    if (compoundComponent == null) compoundComponent = context.commands().component(UiCompoundSdf.class, UiPaint.class);
                    context.commands().submit(compoundComponent.set(compound, fillPaint).style(UiStroke.NONE, true));
                }
            }
            UiPaint strokePaint = nativeStroke != null ? preparedStroke
                    : visibleStrokePaint(props, stroke, strokeWidth, gradientAngle, gradientOffset, alpha, context);
            if (strokePaint != null) {
                if (compoundComponent == null) compoundComponent = context.commands().component(UiCompoundSdf.class, UiPaint.class);
                context.commands().submit(compoundComponent.set(compound, strokePaint)
                        .style(UiStroke.of(strokeWidth), false));
            }
            return;
        }

        if (primitiveShape) {
            UiPrimitive primitive = UiShapeGeometry.buildPrimitive(props, style, shape, x, y, w, h, context.transform().scale());
            UiPaint preparedFill = nativeFill == null ? null : nativeFill.resolve(primitive.bounds(), context.transform().scale(), alpha);
            UiPaint preparedStroke = nativeStrokePaint(nativeStroke, primitive.bounds(), context.transform().scale(), alpha, strokeWidth);
            renderPrimitiveBlur(renderer, props, style, shape, x, y, w, h, cut, alpha, context);
            if (props.bool("liquidGlass", style.liquidGlass())) {
                UiBackdropRuntime.drawLiquidGlass(renderer, node, UiRect.of(x, y, w, h), props, () -> {
                    int glassTint = resolveColor(props.get("glassTint"), 0xFFFFFFFF, alpha);
                    float glassAlpha = props.number("glassAlpha", 1.0f) * alpha;
                    float blurAlpha = props.number("blurAlpha", style.blurAlpha()) * alpha;
                    LiquidGlassPreset preset = glassPreset(props);
                    if (UiPolygonLowering.supportsAnalytic(primitive)) {
                        renderer.submit(UiGlassComponent.liquidGlassPrimitive(primitive, glassTint, glassAlpha, blurAlpha, preset));
                    } else if (UiShapeGeometry.isRectPrimitivePreset(shape, props)) {
                        // Rounded/corner-authored RECT primitives can lower to >8 polygon points.
                        // Do not let scripted UI take down the whole surface: preserve the
                        // intended rectangular glass through the dedicated analytic rect path.
                        float radius = Math.max(0.0f, context.renderLength(props.number("radius", style.radius())));
                        float rounding = Math.max(radius, primitive.rounding());
                        renderer.submit(UiGlassComponent.liquidGlassRect(x, y, w, h, rounding,
                                glassTint, glassAlpha, blurAlpha, preset));
                    }
                });
            }
            UiPaint fillPaint = preparedFill != null ? preparedFill
                    : buildPaint(props, fill, linearGradient, gradientStart, gradientEnd, gradientAngle, gradientOffset, alpha);
            if (fillPaint.hasVisibleAlpha() && nativeMaterial != null) {
                nativeMaterial.draw(renderer, primitive, fillPaint, registry, assetAccess);
            } else if (fillPaint.hasVisibleAlpha()) {
                UiSurfaceMaterialSpec material = surfaceMaterial(props);
                boolean glassActive = props.bool("liquidGlass", style.liquidGlass());
                if (material != null) {
                    if (!(glassActive && material.mode() == UiSurfaceMaterialSpec.Mode.ICE)) {
                        renderer.submit(UiMaterialComponent.materialPrimitive(primitive,
                                glassActive ? fillPaint.withAlphaScale(Math.clamp(props.number("materialCoatOpacity", 0.30f), 0f, 1f)) : fillPaint, material));
                    }
                } else if (!glassActive || !"voronoi".equalsIgnoreCase(props.string("materialMode", ""))) {
                    if (polygonComponent == null) polygonComponent = context.commands().component(UiPrimitive.class, UiPaint.class);
                    context.commands().submit(polygonComponent.set(primitive, fillPaint)
                            .style(UiStroke.NONE, true));
                }
            }
            // Optional structure is an independent translucent material layer;
            // it never replaces the underlying solid, PBR or glass appearance.
            String structureName = props.string("structureMode",
                    "voronoi".equalsIgnoreCase(props.string("materialMode", "")) ? "voronoi" : "")
                    .strip().toLowerCase(Locale.ROOT);
            if (!structureName.isEmpty() && UiPolygonLowering.supportsAnalytic(primitive)) {
                UiCellularStructureSpec preset = switch (structureName) {
                    case "voronoi", "cells", "voronoi-cells" -> UiCellularStructureSpec.CELLS;
                    case "voronoi-cracks", "cracks" -> UiCellularStructureSpec.CRACKS;
                    case "voronoi-crystal", "crystalline" -> UiCellularStructureSpec.CRYSTALLINE;
                    case "voronoi-relief", "cellular-relief" -> UiCellularStructureSpec.RELIEF;
                    default -> null;
                };
                if (preset != null) {
                    UiCellularStructureSpec structure = new UiCellularStructureSpec(
                            preset.profile(),
                            context.renderLength(props.number("structureCellSize", preset.cellSizePx())),
                            props.number("structureJitter", preset.jitter()),
                            context.renderLength(props.number("structureLineWidth", preset.seamWidthPx())),
                            props.number("structureDepth", preset.depth()),
                            props.number("structureOpacity", preset.opacity()),
                            props.number("structureSeed", preset.seed()));
                    int structureTint = resolveColor(props.get("structureColor"),
                            combatant.client.features.theme.Theme.theme().accent(), alpha);
                    renderer.submit(UiMaterialComponent.cellularPrimitive(primitive, UiPaint.solid(structureTint), structure));
                }
            }
            UiPaint strokePaint = nativeStroke != null ? preparedStroke
                    : visibleStrokePaint(props, stroke, strokeWidth, gradientAngle, gradientOffset, alpha, context);
            if (strokePaint != null) {
                if (polygonComponent == null) polygonComponent = context.commands().component(UiPrimitive.class, UiPaint.class);
                context.commands().submit(polygonComponent.set(primitive, strokePaint)
                        .style(UiStroke.of(strokeWidth), false));
            }
            return;
        }

        if (flexibleBox) {
            float cornerMorph = props.get("cornerMorphTo") != null
                    ? Math.max(UiReactiveVisual.signal(node, "selected"),
                            props.bool("cornerMorphOnPress", false) ? UiReactiveVisual.signal(node, "press") : 0.0f)
                    : 0.0f;
            UiBoxShape boxShape = UiShapeGeometry.buildBoxShape(
                    props, style, shape, x, y, w, h, context.transform().scale(), cornerMorph);
            UiPaint preparedFill = nativeFill == null ? null : nativeFill.resolve(boxShape.bounds(), context.transform().scale(), alpha);
            UiPaint preparedStroke = nativeStrokePaint(nativeStroke, boxShape.bounds(), context.transform().scale(), alpha, strokeWidth);
            if (nativeGradient) {
                renderShapeBlur(renderer, props, style, shape, x, y, w, h, cut, alpha, context);
                renderShapeLiquidGlass(renderer, node, props, style, shape, x, y, w, h, alpha, context);
            }
            UiPaint fillPaint = preparedFill != null ? preparedFill
                    : buildPaint(props, fill, linearGradient, gradientStart, gradientEnd, gradientAngle, gradientOffset, alpha);
            if (fillPaint.hasVisibleAlpha()) {
                if (nativeMaterial != null) nativeMaterial.draw(renderer, boxShape, fillPaint, registry, assetAccess);
                else renderer.submit(UiBoxComponent.box(boxShape, fillPaint));
            }
            UiPaint strokePaint = nativeStroke != null ? preparedStroke
                    : visibleStrokePaint(props, stroke, strokeWidth, gradientAngle, gradientOffset, alpha, context);
            if (strokePaint != null) {
                renderer.submit(UiBoxComponent.boxStroke(boxShape, strokePaint, UiStroke.of(strokeWidth)));
            }
            return;
        }

        if (renderNamedShape(node, renderer, props, style, context, shape, vector, logicalBounds, x, y, w, h,
                fill, stroke, strokeWidth, alpha, linearGradient, gradientStart, gradientEnd, gradientAngle, gradientOffset)) {
            return;
        }
        renderCutShape(renderer, props, context, shape, logicalBounds, x, y, w, h, logicalCut, cut,
                fill, stroke, strokeWidth, alpha, linearGradient, gradientStart, gradientEnd, gradientAngle, gradientOffset);
    }

    // The shape arms live outside renderShapeInternal on purpose: HotSpot never JIT-compiles a
    // method over 8000 bytes of bytecode (HugeMethodLimit), and as one method this had reached
    // 8068, so every scripted HUD shape was drawn by the interpreter on every frame.

    /** @return {@code false} for cut/chamfer shapes handled by {@link #renderCutShape} */
    private boolean renderNamedShape(UiNode node,
                                     UiDrawContext renderer,
                                     UiProps props,
                                     UiStyle style,
                                     UiRenderContext context,
                                     String shape,
                                     UiVectorSpace vector,
                                     UiBounds logicalBounds,
                                     double x,
                                     double y,
                                     double w,
                                     double h,
                                     int fill,
                                     int stroke,
                                     float strokeWidth,
                                     float alpha,
                                     boolean linearGradient,
                                     int gradientStart,
                                     int gradientEnd,
                                     float gradientAngle,
                                     float gradientOffset) {
        switch (shape) {
            case "rounded-soft-shadow", "rounded_soft_shadow", "soft-shadow", "soft_shadow" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float blur = context.renderLength(props.number("blur", props.number("shadowBlur", 8.0f)));
                float innerAlpha = props.number("innerAlpha", props.number("shadowInnerAlpha", 0.18f));
                int color = resolveColor(props.get("color"), fill, alpha);
                if ((color >>> 24) > 0 && blur > 0.0f) {
                    renderer.submit(UiGlowComponent.roundedRectSoftShadow(x, y, w, h, radius, blur, innerAlpha, color));
                }
                return true;
            }
            case "rounded-shadow", "rounded_shadow", "shadow" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float softness = context.renderLength(props.number("softness", 8.0f));
                float spread = context.renderLength(props.number("spread", 12.0f));
                int color = resolveColor(props.get("color"), fill, alpha);
                if ((color >>> 24) > 0) {
                    renderer.submit(UiGlowComponent.roundedRectShadow(x, y, w, h, radius, softness, spread, color));
                }
                return true;
            }
            case "rounded-glow", "rounded_glow", "glow", "squircle-glow", "squircle_glow" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                UiGlowSpec spec = new UiGlowSpec(
                        context.renderLength(props.number("softness", 0.0f)),
                        context.renderLength(props.number("coreWidth", 0.0f)),
                        context.renderLength(props.number("haloRadius", props.number("glow", props.number("spread", 8.0f)))),
                        props.number("glowIntensity", 1.0f),
                        UiGlowSpec.Falloff.parse(props.string("glowFalloff", "linear")));
                int color = resolveColor(props.get("color"), fill, alpha);
                if ((color >>> 24) > 0 && (spec.coreWidth() > 0.0f || spec.haloRadius() > 0.0f)) {
                    if (shape.equals("squircle-glow") || shape.equals("squircle_glow")) {
                        renderer.submit(UiGlowComponent.squircleGlow(x, y, w, h,
                                props.number("exponent", UiSquircleProfile.STANDARD.exponent()), spec, color));
                    } else {
                        renderer.submit(UiGlowComponent.roundedRectGlow(x, y, w, h, radius, spec, color));
                    }
                }
                return true;
            }
            case "radial-glow-masked", "radial_glow_masked", "radial-glow", "radial_glow" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float softness = context.renderLength(props.number("softness", 0.0f));
                float glowRadius = context.renderLength(props.number("glowRadius", props.number("glow", Math.max(logicalBounds.width(), logicalBounds.height()) * 0.5f)));
                float cx = context.renderLength(props.number("cx", logicalBounds.width() * 0.5f));
                float cy = context.renderLength(props.number("cy", logicalBounds.height() * 0.5f));
                int color = resolveColor(props.get("color"), fill, alpha);
                if ((color >>> 24) > 0 && glowRadius > 0.0f) {
                    renderer.submit(UiGlowComponent.radialGlowMasked(x, y, w, h, radius, softness, glowRadius, (float) x + cx, (float) y + cy, color));
                }
                return true;
            }
            case "rounded-conic-gradient", "rounded_conic_gradient", "conic-gradient", "conic_gradient" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                UiBoxShape box = UiShape.roundedRect(x, y, w, h, radius);
                UiPaint conic = conicGradientPaint(props, fill, alpha, box.bounds(), context.transform().scale());
                if (conic.hasVisibleAlpha()) renderer.submit(UiBoxComponent.box(box, conic));
                UiPaint conicStroke = visibleStrokePaint(props, stroke, strokeWidth, gradientAngle, gradientOffset, alpha, context);
                if (conicStroke != null) renderer.submit(UiBoxComponent.boxStroke(box, conicStroke, UiStroke.of(strokeWidth)));
                return true;
            }
            case "rounded-stroke-angular", "rounded_stroke_angular" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float thickness = context.renderLength(props.number("thickness", Math.max(1.0f, style.strokeWidth())));
                int start = resolveColor(props.get("startColor"), stroke, alpha);
                int end = resolveColor(props.get("endColor"), start, alpha);
                if (thickness > 0.0f && (((start | end) >>> 24) > 0)) {
                    float offset = props.number("offset", 0.0f);
                    boolean reducedMotion = props.bool("reducedMotion", false);
                    float seconds = props.number("rotationSeconds", 0.0f);
                    float phase = props.number("phase", 0.0f);
                    if (!reducedMotion && Float.isFinite(seconds) && seconds > 0.0f && Float.isFinite(phase)) {
                        offset += (float) (phase * 6.0 / seconds);
                    }
                    renderer.submit(UiBoxComponent.roundedRectStrokeAngularGradient(
                            x, y, w, h, radius, 0.4f, thickness, start, end, offset));
                }
                return true;
            }
            case "grid-beam", "grid_beam" -> {
                float beamRadius = context.renderLength(props.number("radius", style.radius()));
                int rows = Math.max(2, Math.min(16, Math.round(props.number("rows", 3.0f))));
                int cols = Math.max(2, Math.min(16, Math.round(props.number("cols", 4.0f))));
                int variant = UiGridBeamPalette.variant(props.string("colorVariant", "colorful"));
                boolean light = UiGridBeamPalette.light(props.string("theme", "dark"));
                float phase = props.number("phase", 0.0f);
                float duration = Math.max(0.05f, props.number("duration", 3.0f));
                float strength = Math.max(0.0f, Math.min(1.0f, props.number("strength", 1.0f)));
                boolean breathe = props.bool("breathe", true);
                boolean active = props.bool("active", true);
                boolean reducedMotion = props.bool("reducedMotion", false);
                int color = resolveColor(props.get("fill"), 0xFFFFFFFF, alpha);
                renderer.submit(UiSurfaceEffectComponent.gridBeam(x, y, w, h, beamRadius,
                        rows, cols, variant, light, phase, duration, strength, breathe,
                        active, reducedMotion, UiGridBeamPalette.colors(variant, light), color));
                return true;
            }
            case "metal-fx", "metal_fx" -> {
                float metalRadius = context.renderLength(props.number("radius", style.radius()));
                int preset = switch (props.string("preset", "chromatic").trim().toLowerCase(Locale.ROOT)) {
                    case "silver" -> 1;
                    case "gold" -> 2;
                    default -> 0;
                };
                boolean light = "light".equalsIgnoreCase(props.string("theme", "dark").trim());
                int variant = "circle".equalsIgnoreCase(props.string("metalVariant", "button").trim()) ? 1 : 0;
                float phase = props.number("phase", 0.0f);
                float strength = props.number("strength", 0.9f);
                float ring = props.number("ringCssPx", variant == 1 ? 2.0f : 1.0f);
                float shaderScale = props.number("shaderScale", variant == 1 ? 1.3f : 1.6f);
                float metalScale = props.number("metalScale", props.number("scale", 1.0f));
                boolean paused = props.bool("paused", false);
                boolean disableGlow = props.bool("disableGlow", false);
                boolean reducedMotion = props.bool("reducedMotion", false);
                int color = resolveColor(props.get("fill"), 0xFFFFFFFF, alpha);
                renderer.submit(UiSurfaceEffectComponent.metalFx(x, y, w, h, metalRadius,
                        preset, light, variant, phase, strength, ring, shaderScale, metalScale,
                        paused, disableGlow, reducedMotion, color));
                return true;
            }
            case "halo-glow", "halo_glow" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                String variantName = props.string("variant", "button").trim().toLowerCase(Locale.ROOT);
                int variant = switch (variantName) {
                    case "card" -> 1;
                    case "input" -> 2;
                    case "shell" -> 3;
                    case "switch" -> 4;
                    case "segmented", "toggle-group" -> 5;
                    case "progress" -> 6;
                    case "progress-indeterminate" -> 7;
                    case "badge" -> 8;
                    case "badge-live" -> 9;
                    case "spinner" -> 10;
                    case "blob" -> 11;
                    default -> 0;
                };
                String rimName = props.string("rim", "default").trim().toLowerCase(Locale.ROOT);
                int rim = switch (rimName) {
                    case "success" -> 1;
                    case "destructive" -> 2;
                    default -> 0;
                };
                int color = haloGlowColor(props, fill, alpha);
                float phase = props.number("phase", 0.32f);
                boolean translucent = props.bool("translucent", true);
                boolean emphasized = props.bool("emphasized", false);
                float emphasis = UiReactiveVisual.number(node, "emphasized", emphasized ? 1.0f : 0.0f);
                float progress = props.number("progress", emphasis > 0.5f ? 1.0f : 0.0f);
                boolean reducedMotion = props.bool("reducedMotion", false);
                renderer.submit(UiSurfaceEffectComponent.haloGlow(x, y, w, h, radius,
                        variant, phase, progress, translucent, emphasis, rim, reducedMotion, color));
                return true;
            }
            case "rounded-gradient-quad", "rounded_gradient_quad", "rounded-quad-gradient", "rounded_quad_gradient" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float softness = context.renderLength(props.number("softness", 0.0f));
                renderer.submit(UiBoxComponent.roundedRectGradientQuad(x, y, w, h, radius, softness,
                        resolveColor(first(props, "topLeftColor", "cTopLeft"), gradientStart, alpha),
                        resolveColor(first(props, "topRightColor", "cTopRight"), gradientEnd, alpha),
                        resolveColor(first(props, "bottomRightColor", "cBottomRight"), gradientEnd, alpha),
                        resolveColor(first(props, "bottomLeftColor", "cBottomLeft"), gradientStart, alpha)));
                return true;
            }
            case "rounded-stroke-gradient", "rounded_stroke_gradient" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float softness = context.renderLength(props.number("softness", 0.0f));
                float thickness = context.renderLength(props.number("thickness", Math.max(1.0f, style.strokeWidth())));
                int start = resolveColor(props.get("startColor"), resolveColor(props.get("strokeStartColor"), stroke, alpha), alpha);
                int end = resolveColor(props.get("endColor"), resolveColor(props.get("strokeEndColor"), stroke, alpha), alpha);
                if (((start | end) >>> 24) > 0 && thickness > 0.0f) {
                    renderer.submit(UiBoxComponent.roundedRectStrokeGradient(x, y, w, h, radius, softness, thickness,
                            start, end, props.number("angle", props.number("strokeAngle", 90.0f)),
                            props.get("offset") != null ? context.renderLength(props.number("offset", 0.0f)) : context.renderLength(props.number("strokeOffset", 0.0f))));
                }
                return true;
            }
            case "circle-soft-shadow", "circle_soft_shadow" -> {
                double radius = context.renderLength(props.number("radius",
                        vector != null ? 2.0f : Math.min(logicalBounds.width(), logicalBounds.height()) * 0.5f));
                double cx = vector != null
                        ? context.renderVectorX(props.number("cx", (float) (vector.minX() + vector.width() * 0.5)))
                        : x + context.renderLength(props.number("cx", logicalBounds.width() * 0.5f));
                double cy = vector != null
                        ? context.renderVectorY(props.number("cy", (float) (vector.minY() + vector.height() * 0.5)))
                        : y + context.renderLength(props.number("cy", logicalBounds.height() * 0.5f));
                float blur = context.renderLength(props.number("blur", props.number("shadowBlur", 7.0f)));
                float innerAlpha = props.number("innerAlpha", props.number("shadowInnerAlpha", 0.34f));
                int color = resolveColor(props.get("color"), fill, alpha);
                if ((color >>> 24) > 0 && radius > 0.0 && blur > 0.0f) {
                    renderer.submit(UiGlowComponent.circleSoftShadow(cx, cy, radius, blur, innerAlpha, color));
                }
                return true;
            }
            case "rect", "quad" -> {
                if ((fill >>> 24) > 0) {
                    renderer.submit(UiRectComponent.fill(x, y, w, h, fill));
                }
                if ((stroke >>> 24) > 0 && strokeWidth > 0.0f) {
                    renderer.submit(UiBoxComponent.roundedRectStroke(x, y, w, h, 0.0f, 0.0f, strokeWidth, stroke));
                }
                return true;
            }
            case "gradient", "rect-gradient", "rect_gradient", "quad-gradient", "quad_gradient" -> {
                int start = resolveColor(props.get("startColor"), fill, alpha);
                int end = resolveColor(props.get("endColor"), fill, alpha);
                if (hasFillCornerColors(props)) {
                    renderer.submit(UiRectComponent.fill(x, y, w, h,
                            resolveColor(first(props, "topLeftColor", "cTopLeft"), start, alpha),
                            resolveColor(first(props, "topRightColor", "cTopRight"), end, alpha),
                            resolveColor(first(props, "bottomRightColor", "cBottomRight"), end, alpha),
                            resolveColor(first(props, "bottomLeftColor", "cBottomLeft"), start, alpha)));
                } else if (((start | end) >>> 24) > 0) {
                    renderer.submit(UiBoxComponent.quadGradientLinear(x, y, w, h, start, end,
                            props.number("angle", 0.0f),
                            context.renderLength(props.number("offset", 0.0f))));
                }
                if ((stroke >>> 24) > 0 && strokeWidth > 0.0f) {
                    if (hasStrokeCornerColors(props)) {
                        renderer.submit(UiBoxComponent.roundedRectStrokeGradientQuad(x, y, w, h, 0.0f, 0.0f, strokeWidth,
                                resolveColor(props.get("strokeTopLeftColor"), stroke, alpha),
                                resolveColor(props.get("strokeTopRightColor"), stroke, alpha),
                                resolveColor(props.get("strokeBottomRightColor"), stroke, alpha),
                                resolveColor(props.get("strokeBottomLeftColor"), stroke, alpha)));
                    } else {
                        renderer.submit(UiBoxComponent.quadStrokeGradientLinear(x, y, w, h, strokeWidth,
                                resolveColor(props.get("strokeStartColor"), stroke, alpha),
                                resolveColor(props.get("strokeEndColor"), stroke, alpha),
                                props.number("strokeAngle", props.number("angle", 0.0f)),
                                props.get("strokeOffset") != null ? context.renderLength(props.number("strokeOffset", 0.0f)) : context.renderLength(props.number("offset", 0.0f))));
                    }
                }
                return true;
            }
            case "rounded", "rounded-rect", "rounded_rect" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                if ((fill >>> 24) > 0 && !drawRoundedMaterial(renderer, props, x, y, w, h,
                        radius, radius, radius, radius, UiPaint.solid(fill),
                        props.bool("liquidGlass", style.liquidGlass()))) {
                    renderer.submit(UiBoxComponent.roundedRect(x, y, w, h, radius, fill));
                }
                if ((stroke >>> 24) > 0 && strokeWidth > 0.0f) {
                    renderer.submit(UiBoxComponent.roundedRectStroke(x, y, w, h, radius, strokeWidth, stroke));
                }
                return true;
            }
            case "rounded-gradient", "rounded_gradient", "rounded-rect-gradient", "rounded_rect_gradient" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                int start = resolveColor(props.get("startColor"), fill, alpha);
                int end = resolveColor(props.get("endColor"), fill, alpha);
                UiPaint roundedFill = buildPaint(props, fill, hasLinearGradient(props),
                        start, end, props.number("angle", 90.0f),
                        context.renderLength(props.number("offset", 0.0f)), alpha);
                if (drawRoundedMaterial(renderer, props, x, y, w, h,
                        radius, radius, radius, radius, roundedFill,
                        props.bool("liquidGlass", style.liquidGlass()))) {
                    // Material already submitted, retain the existing stroke below.
                } else if (hasFillCornerColors(props)) {
                    renderer.submit(UiBoxComponent.roundedRectGradientQuad(x, y, w, h, radius,
                            resolveColor(first(props, "topLeftColor", "cTopLeft"), start, alpha),
                            resolveColor(first(props, "topRightColor", "cTopRight"), end, alpha),
                            resolveColor(first(props, "bottomRightColor", "cBottomRight"), end, alpha),
                            resolveColor(first(props, "bottomLeftColor", "cBottomLeft"), start, alpha)));
                } else if (((start | end) >>> 24) > 0) {
                    renderer.submit(UiBoxComponent.roundedRectGradient(x, y, w, h, radius, start, end,
                            props.number("angle", 90.0f),
                            context.renderLength(props.number("offset", 0.0f))));
                }
                if ((stroke >>> 24) > 0 && strokeWidth > 0.0f) {
                    if (hasStrokeCornerColors(props)) {
                        renderer.submit(UiBoxComponent.roundedRectStrokeGradientQuad(x, y, w, h, radius, strokeWidth,
                                resolveColor(props.get("strokeTopLeftColor"), stroke, alpha),
                                resolveColor(props.get("strokeTopRightColor"), stroke, alpha),
                                resolveColor(props.get("strokeBottomRightColor"), stroke, alpha),
                                resolveColor(props.get("strokeBottomLeftColor"), stroke, alpha)));
                    } else {
                        renderer.submit(UiBoxComponent.roundedRectStrokeGradient(x, y, w, h, radius, strokeWidth,
                                resolveColor(props.get("strokeStartColor"), stroke, alpha),
                                resolveColor(props.get("strokeEndColor"), stroke, alpha),
                                props.number("strokeAngle", props.number("angle", 90.0f)),
                                props.get("strokeOffset") != null ? context.renderLength(props.number("strokeOffset", 0.0f)) : context.renderLength(props.number("offset", 0.0f))));
                    }
                }
                return true;
            }
            case "rounded-progress-gradient", "rounded_progress_gradient", "progress-rounded-gradient",
                "progress_rounded_gradient" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float progress = props.number("progress", 1.0f);
                boolean fromRight = props.bool("fromRight", false) || "right".equals(props.string("direction", ""));
                int start = resolveColor(props.get("startColor"), fill, alpha);
                int end = resolveColor(props.get("endColor"), start, alpha);
                if (((start | end) >>> 24) > 0) {
                    renderer.submit(UiBoxComponent.roundedProgressRectGradient(x, y, w, h, radius, progress, fromRight,
                            start,
                            end,
                            props.number("angle", 0.0f),
                            context.renderLength(props.number("offset", 0.0f))));
                }
                return true;
            }
            case "rounded-smoke-fill", "rounded_smoke_fill", "smoke-fill", "smoke_fill" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float fillRatio = props.number("fillRatio", props.number("progress", 1.0f));
                boolean fromRight = props.bool("fromRight", false) || "right".equals(props.string("direction", ""));
                int first = resolveColor(first(props, "firstColor", "startColor"), fill, alpha);
                int second = resolveColor(first(props, "secondColor", "endColor"), first, alpha);
                int third = resolveColor(props.get("thirdColor"), second, alpha);
                if (((first | second | third) >>> 24) > 0) {
                    renderer.submit(UiSurfaceEffectComponent.roundedSmokeFill(
                            x, y, w, h,
                            radius,
                            fillRatio,
                            fromRight,
                            first,
                            second,
                            third,
                            props.number("time", 0.0f),
                            props.number("smokeScale", 3.0f),
                            props.number("smokeMix", 0.72f),
                            Math.round(props.number("octaves", 4.0f)),
                            props.number("flowX", 0.08f),
                            props.number("flowY", -0.05f),
                            props.number("intensity", 1.45f)
                    ));
                }
                return true;
            }
            case "rounded-corners", "rounded_corners", "rounded-rect-corners", "rounded_rect_corners" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float radiusTL = props.get("radiusTL") != null ? context.renderLength(props.number("radiusTL", 0.0f)) : radius;
                float radiusTR = props.get("radiusTR") != null ? context.renderLength(props.number("radiusTR", 0.0f)) : radius;
                float radiusBR = props.get("radiusBR") != null ? context.renderLength(props.number("radiusBR", 0.0f)) : radius;
                float radiusBL = props.get("radiusBL") != null ? context.renderLength(props.number("radiusBL", 0.0f)) : radius;
                UiPaint cornerPaint = buildPaint(props, fill, hasLinearGradient(props),
                        gradientStart, gradientEnd, gradientAngle, gradientOffset, alpha);
                if (drawRoundedMaterial(renderer, props, x, y, w, h,
                        radiusTL, radiusTR, radiusBR, radiusBL, cornerPaint,
                        props.bool("liquidGlass", style.liquidGlass()))) {
                    // Corner-aware stroke and blur continue through their original paths.
                } else if (hasFillCornerColors(props)) {
                    renderer.submit(UiBoxComponent.roundedRectCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL,
                            resolveColor(first(props, "topLeftColor", "cTopLeft"), gradientStart, alpha),
                            resolveColor(first(props, "topRightColor", "cTopRight"), gradientEnd, alpha),
                            resolveColor(first(props, "bottomRightColor", "cBottomRight"), gradientEnd, alpha),
                            resolveColor(first(props, "bottomLeftColor", "cBottomLeft"), gradientStart, alpha)));
                } else if (linearGradient) {
                    computeLinearGradientCornerColors((float) w, (float) h, gradientStart, gradientEnd,
                            gradientAngle, gradientOffset, gradientCornersTmp);
                    renderer.submit(UiBoxComponent.roundedRectCornersQuad(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL,
                            gradientCornersTmp[0],
                            gradientCornersTmp[1],
                            gradientCornersTmp[2],
                            gradientCornersTmp[3]));
                } else if ((fill >>> 24) > 0) {
                    renderer.submit(UiBoxComponent.roundedRectCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, fill));
                }
                if ((stroke >>> 24) > 0 && strokeWidth > 0.0f) {
                    renderer.submit(UiBoxComponent.roundedRectStrokeCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL,
                            strokeWidth, stroke));
                }
                return true;
            }
            case "circle" -> {
                double radius = context.renderLength(props.number("radius",
                        vector != null ? 2.0f : Math.min(logicalBounds.width(), logicalBounds.height()) * 0.5f));
                double cx = vector != null
                        ? context.renderVectorX(props.number("cx", (float) (vector.minX() + vector.width() * 0.5)))
                        : x + context.renderLength(props.number("cx", logicalBounds.width() * 0.5f));
                double cy = vector != null
                        ? context.renderVectorY(props.number("cy", (float) (vector.minY() + vector.height() * 0.5)))
                        : y + context.renderLength(props.number("cy", logicalBounds.height() * 0.5f));
                if ((fill >>> 24) > 0) {
                    renderer.submit(UiRadialComponent.circle(cx, cy, radius, fill));
                }
                if ((stroke >>> 24) > 0 && strokeWidth > 0.0f) {
                    renderer.submit(UiRadialComponent.circleStroke(cx, cy, radius, strokeWidth, stroke));
                }
                return true;
            }
            case "circle-stroke", "circle_stroke", "ring" -> {
                double radius = context.renderLength(props.number("radius",
                        vector != null ? 2.0f : Math.min(logicalBounds.width(), logicalBounds.height()) * 0.5f));
                double cx = vector != null
                        ? context.renderVectorX(props.number("cx", (float) (vector.minX() + vector.width() * 0.5)))
                        : x + context.renderLength(props.number("cx", logicalBounds.width() * 0.5f));
                double cy = vector != null
                        ? context.renderVectorY(props.number("cy", (float) (vector.minY() + vector.height() * 0.5)))
                        : y + context.renderLength(props.number("cy", logicalBounds.height() * 0.5f));
                float thickness = context.renderLength(props.number("thickness", Math.max(1.0f, style.strokeWidth())));
                int color = (stroke >>> 24) > 0 ? stroke : fill;
                if ((color >>> 24) > 0 && thickness > 0.0f) {
                    renderer.submit(UiRadialComponent.circleStroke(cx, cy, radius, thickness, color));
                }
                return true;
            }
            case "arc", "arc-stroke", "arc_stroke", "arc-flat", "arc_flat", "arc-gradient", "arc_gradient", "arc-hash", "arc_hash" -> {
                float authoredThickness = props.number("thickness", Math.max(1.0f, style.strokeWidth()));
                float thickness = context.renderLength(authoredThickness);
                float defaultRadius = vector != null
                        ? 2.0f
                        : Math.max(0.0f, Math.min(logicalBounds.width(), logicalBounds.height()) * 0.5f - authoredThickness * 0.5f);
                double radius = context.renderLength(props.number("radius", defaultRadius));
                double cx = vector != null
                        ? context.renderVectorX(props.number("cx", (float) (vector.minX() + vector.width() * 0.5)))
                        : x + context.renderLength(props.number("cx", logicalBounds.width() * 0.5f));
                double cy = vector != null
                        ? context.renderVectorY(props.number("cy", (float) (vector.minY() + vector.height() * 0.5)))
                        : y + context.renderLength(props.number("cy", logicalBounds.height() * 0.5f));
                float startAngle = props.number("startAngle", 0.0f);
                float endAngle = props.number("endAngle", 360.0f);
                int color = (stroke >>> 24) > 0 ? stroke : fill;
                if (thickness <= 0.0f) return true;
                if (shape.equals("arc-gradient") || shape.equals("arc_gradient")
                        || shape.equals("arc-hash") || shape.equals("arc_hash")) {
                    int start = resolveColor(props.get("startColor"), color, alpha);
                    int end = resolveColor(props.get("endColor"), color, alpha);
                    if (((start | end) >>> 24) > 0) {
                        if (shape.equals("arc-hash") || shape.equals("arc_hash")) {
                            renderer.submit(UiRadialComponent.arcStrokeHashedGradient(cx, cy, radius, thickness, startAngle, endAngle,
                                    context.renderLength(props.number("softness", 0.0f)),
                                    start, end, props.number("angle", 0.0f), context.renderLength(props.number("offset", 0.0f)),
                                    props.number("hashTime", 0.0f)));
                        } else {
                            renderer.submit(UiRadialComponent.arcStrokeGradient(cx, cy, radius, thickness, startAngle, endAngle,
                                    context.renderLength(props.number("softness", 0.0f)),
                                    start, end, props.number("angle", 0.0f), context.renderLength(props.number("offset", 0.0f))));
                        }
                    }
                } else if ((color >>> 24) > 0) {
                    if (shape.equals("arc-flat") || shape.equals("arc_flat")) {
                        renderer.submit(UiRadialComponent.arcStrokeFlat(cx, cy, radius, thickness, startAngle, endAngle, color));
                    } else {
                        renderer.submit(UiRadialComponent.arcStroke(cx, cy, radius, thickness, startAngle, endAngle, color));
                    }
                }
                return true;
            }
        }
        return false;
    }

    private void renderCutShape(UiDrawContext renderer,
                                UiProps props,
                                UiRenderContext context,
                                String shape,
                                UiBounds logicalBounds,
                                double x,
                                double y,
                                double w,
                                double h,
                                float logicalCut,
                                double cut,
                                int fill,
                                int stroke,
                                float strokeWidth,
                                float alpha,
                                boolean linearGradient,
                                int gradientStart,
                                int gradientEnd,
                                float gradientAngle,
                                float gradientOffset) {
        // Per-corner overrides are only read here; resolving them for every shape cost 16 map lookups each.
        double cutTL = context.renderLength(chamferCorner(props, CORNER_TL, logicalCut));
        double cutTR = context.renderLength(chamferCorner(props, CORNER_TR, logicalCut));
        double cutBR = context.renderLength(chamferCorner(props, CORNER_BR, logicalCut));
        double cutBL = context.renderLength(chamferCorner(props, CORNER_BL, logicalCut));
        if ((fill >>> 24) > 0 || (linearGradient && ((gradientStart | gradientEnd) >>> 24) > 0)) {
            switch (shape) {
                case "beveled", "bevel" -> {
                    if (linearGradient) {
                        renderer.submit(UiBoxComponent.beveledRectGradient(
                                x, y, w, h,
                                props.get("bevel") != null ? context.renderLength(props.number("bevel", 0.0f)) : (float) cut,
                                gradientStart,
                                gradientEnd,
                                resolveColor(props.get("highlight"), UiRenderColors.lighten(gradientStart, 0.20f), alpha),
                                resolveColor(props.get("shadow"), UiRenderColors.darken(gradientEnd, 0.24f), alpha),
                                gradientAngle,
                                gradientOffset
                        ));
                    } else {
                        renderer.submit(UiBoxComponent.beveledRect(
                                x, y, w, h,
                                props.get("bevel") != null ? context.renderLength(props.number("bevel", 0.0f)) : (float) cut,
                                fill,
                                resolveColor(props.get("highlight"), UiRenderColors.lighten(fill, 0.20f), alpha),
                                resolveColor(props.get("shadow"), UiRenderColors.darken(fill, 0.24f), alpha)
                        ));
                    }
                }
                case "notched", "notch" -> {
                    double notchWidth = context.renderLength(props.number("notchWidth", Math.min(logicalBounds.width() * 0.18f, 18.0f)));
                    double notchDepth = context.renderLength(props.number("notchDepth", Math.min(logicalBounds.height() * 0.28f, 8.0f)));
                    if (linearGradient) {
                        renderer.submit(UiBoxComponent.notchedRectGradient(x, y, w, h, notchWidth, notchDepth,
                                gradientStart, gradientEnd, gradientAngle, gradientOffset));
                    } else {
                        renderer.submit(UiBoxComponent.notchedRect(x, y, w, h, notchWidth, notchDepth, fill));
                    }
                }
                case "cut", "cut-corner", "cut_corner" -> {
                    if (linearGradient) {
                        renderer.submit(UiBoxComponent.chamferedRectGradient(x, y, w, h,
                                cutTL, cutTR, cutBR, cutBL,
                                gradientStart, gradientEnd, gradientAngle, gradientOffset));
                    } else {
                        renderer.submit(UiBoxComponent.chamferedRect(x, y, w, h, cutTL, cutTR, cutBR, cutBL, fill));
                    }
                }
                default -> {
                    if (linearGradient) {
                        renderer.submit(UiBoxComponent.chamferedRectGradient(x, y, w, h,
                                cutTL, cutTR, cutBR, cutBL,
                                gradientStart, gradientEnd, gradientAngle, gradientOffset));
                    } else {
                        renderer.submit(UiBoxComponent.chamferedRect(x, y, w, h, cutTL, cutTR, cutBR, cutBL, fill));
                    }
                }
            }
        }

        if ((stroke >>> 24) > 0 && strokeWidth > 0.0f) {
            int strokeStart = resolveColor(props.get("strokeStartColor"), stroke, alpha);
            int strokeEnd = resolveColor(props.get("strokeEndColor"), stroke, alpha);
            float strokeAngle = props.number("strokeAngle", gradientAngle);
            float strokeOffset = props.get("strokeOffset") != null ? context.renderLength(props.number("strokeOffset", 0.0f)) : gradientOffset;
            boolean strokeGradient = hasStrokeLinearGradient(props) || linearGradient;
            switch (shape) {
                case "beveled", "bevel" -> {
                    if (strokeGradient) {
                        renderer.submit(UiBoxComponent.beveledRectStrokeGradient(x, y, w, h, props.get("bevel") != null ? context.renderLength(props.number("bevel", 0.0f)) : (float) cut, strokeWidth,
                                strokeStart, strokeEnd, strokeAngle, strokeOffset));
                    } else {
                        renderer.submit(UiBoxComponent.beveledRectStroke(x, y, w, h, props.get("bevel") != null ? context.renderLength(props.number("bevel", 0.0f)) : (float) cut, strokeWidth, stroke));
                    }
                }
                case "notched", "notch" -> {
                    double notchWidth = context.renderLength(props.number("notchWidth", Math.min(logicalBounds.width() * 0.18f, 18.0f)));
                    double notchDepth = context.renderLength(props.number("notchDepth", Math.min(logicalBounds.height() * 0.28f, 8.0f)));
                    if (strokeGradient) {
                        renderer.submit(UiBoxComponent.notchedRectStrokeGradient(x, y, w, h, notchWidth, notchDepth, strokeWidth,
                                strokeStart, strokeEnd, strokeAngle, strokeOffset));
                    } else {
                        renderer.submit(UiBoxComponent.notchedRectStroke(x, y, w, h, notchWidth, notchDepth, strokeWidth, stroke));
                    }
                }
                case "cut", "cut-corner", "cut_corner" -> {
                    if (strokeGradient) {
                        renderer.submit(UiBoxComponent.chamferedRectStrokeGradient(x, y, w, h,
                                cutTL, cutTR, cutBR, cutBL,
                                strokeWidth, strokeStart, strokeEnd, strokeAngle, strokeOffset));
                    } else {
                        renderer.submit(UiBoxComponent.chamferedRectStroke(x, y, w, h, cutTL, cutTR, cutBR, cutBL, strokeWidth, stroke));
                    }
                }
                default -> {
                    if (strokeGradient) {
                        renderer.submit(UiBoxComponent.chamferedRectStrokeGradient(x, y, w, h,
                                cutTL, cutTR, cutBR, cutBL,
                                strokeWidth, strokeStart, strokeEnd, strokeAngle, strokeOffset));
                    } else {
                        renderer.submit(UiBoxComponent.chamferedRectStroke(x, y, w, h, cutTL, cutTR, cutBR, cutBL, strokeWidth, stroke));
                    }
                }
            }
        }
    }

    private UiPaint buildPaint(UiProps props, int fill, boolean linearGradient,
                               int gradientStart, int gradientEnd, float gradientAngle, float gradientOffset,
                               float alpha) {
        if (hasFillCornerColors(props)) {
            return UiPaint.corners(
                    resolveColor(first(props, "topLeftColor", "cTopLeft"), gradientStart, alpha),
                    resolveColor(first(props, "topRightColor", "cTopRight"), gradientEnd, alpha),
                    resolveColor(first(props, "bottomRightColor", "cBottomRight"), gradientEnd, alpha),
                    resolveColor(first(props, "bottomLeftColor", "cBottomLeft"), gradientStart, alpha)
            );
        }
        if (linearGradient) {
            return UiPaint.linear(gradientStart, gradientEnd, gradientAngle, gradientOffset);
        }
        return UiPaint.solid(fill);
    }

    static void requireNativeGradients(UiProps props, String shape, boolean primitive, boolean compound,
                                       boolean box, UiGradientDescriptor.Binding fill,
                                       UiGradientDescriptor.Binding stroke) {
        if (!primitive && !compound && !box)
            throw new IllegalArgumentException("Native gradient is not supported by shape: " + shape);
        if (fill != null && (hasFillCornerColors(props) || hasLinearGradient(props)
                || props.get("fillReactive") != null))
            throw new IllegalArgumentException("Native fill gradient conflicts with legacy fill color or reaction");
        if (stroke != null && (hasStrokeCornerColors(props) || hasStrokeLinearGradient(props)
                || props.get("strokeReactive") != null))
            throw new IllegalArgumentException("Native stroke gradient conflicts with legacy stroke color or reaction");
        if (fill != null && primitive && !props.string("materialMode", "").isBlank())
            throw new IllegalArgumentException("Native fill gradient is not admitted for primitive material mode");
    }

    private static UiPaint nativeStrokePaint(UiGradientDescriptor.Binding binding, UiRect bounds,
                                             float scale, float alpha, float strokeWidth) {
        if (binding == null || !(strokeWidth > 0f)) return null;
        UiPaint paint = binding.resolve(bounds, scale, alpha);
        return paint.hasVisibleAlpha() ? paint : null;
    }

    private UiPaint visibleStrokePaint(UiProps props, int stroke, float strokeWidth, float gradientAngle,
                                       float gradientOffset, float alpha, UiRenderContext context) {
        if (!(strokeWidth > 0f)) return null;
        // A fill gradient alone must not create an outline when no stroke was authored.
        if ((stroke >>> 24) == 0 && !hasStrokeCornerColors(props) && !hasStrokeLinearGradient(props)) return null;
        UiPaint paint = buildStrokePaint(props, stroke, gradientAngle, gradientOffset, alpha, context);
        return paint.hasVisibleAlpha() ? paint : null;
    }

    private UiPaint buildStrokePaint(UiProps props, int stroke, float gradientAngle, float gradientOffset,
                                     float alpha, UiRenderContext context) {
        if (hasStrokeCornerColors(props)) {
            return UiPaint.corners(
                    resolveColor(props.get("strokeTopLeftColor"), stroke, alpha),
                    resolveColor(props.get("strokeTopRightColor"), stroke, alpha),
                    resolveColor(props.get("strokeBottomRightColor"), stroke, alpha),
                    resolveColor(props.get("strokeBottomLeftColor"), stroke, alpha)
            );
        }
        if (hasStrokeLinearGradient(props) || hasLinearGradient(props)) {
            return UiPaint.linear(
                    resolveColor(props.get("strokeStartColor"), resolveColor(props.get("startColor"), stroke, alpha), alpha),
                    resolveColor(props.get("strokeEndColor"), resolveColor(props.get("endColor"), stroke, alpha), alpha),
                    props.number("strokeAngle", props.number("angle", gradientAngle)),
                    props.get("strokeOffset") != null
                            ? context.renderLength(props.number("strokeOffset", 0.0f))
                            : (props.get("offset") != null ? context.renderLength(props.number("offset", 0.0f)) : gradientOffset)
            );
        }
        return UiPaint.solid(stroke);
    }

    static int haloGlowColor(UiProps props, int fill, float alpha) {
        if (props.get("color") != null || props.get("fill") != null) {
            return resolveColor(props.get("color"), fill, alpha);
        }
        // Halo glow shaders author their colors procedurally; an omitted paint only
        // carries the inherited lifecycle alpha, not a transparent black tint.
        return UiRenderColors.applyAlpha(0xFFFFFFFF, alpha);
    }

    private static int resolveColor(Object value, int fallback, float alpha) {
        return value == null ? fallback : UiRenderColors.resolve(value, fallback, alpha);
    }

    /** Native rounded conic paint with optional host-phase rotation and pulse. */
    static UiPaint conicGradientPaint(UiProps props, int fill, float alpha, UiRect bounds, float scale) {
        int start = resolveColor(props.get("startColor"), fill, alpha);
        int end = resolveColor(props.get("endColor"), start, alpha);
        boolean hasMid = props.get("midColor") != null;
        int mid = hasMid ? resolveColor(props.get("midColor"), start, alpha) : 0;
        float midStop = props.number("midStop", 0.5f);
        midStop = Float.isFinite(midStop) ? Math.max(0.01f, Math.min(0.99f, midStop)) : 0.5f;
        float[] fractions = hasMid ? new float[]{0.0f, midStop, 1.0f} : new float[]{0.0f, 1.0f};
        int[] colors = hasMid ? new int[]{start, mid, end} : new int[]{start, end};
        float angle = props.number("angle", 90.0f);
        if (!Float.isFinite(angle)) angle = 90.0f;
        float phase = props.number("phase", 0.0f);
        if (!Float.isFinite(phase)) phase = 0.0f;
        boolean reducedMotion = props.bool("reducedMotion", false);
        if (!reducedMotion) {
            float seconds = props.number("rotationSeconds", 0.0f);
            if (Float.isFinite(seconds) && seconds > 0.0f) {
                angle += (float) (phase * 6.0 / seconds * 360.0);
            }
        }
        UiGradientDescriptor descriptor = new UiGradientDescriptor(
                new UiGradient.Conic(0.5f, 0.5f, angle), fractions, null, colors,
                UiGradientStops.Spread.PAD, UiGradientStops.Interpolation.PREMULTIPLIED_SRGB);
        UiPaint paint = descriptor.resolve(bounds, scale);
        if (!reducedMotion) {
            float pulseSeconds = props.number("pulseSeconds", 0.0f);
            if (Float.isFinite(pulseSeconds) && pulseSeconds > 0.0f) {
                double t = phase * 6.0 / pulseSeconds;
                float factor = (float) (0.5 + 0.25 * (1.0 + Math.cos(t * Math.PI * 2.0)));
                paint = paint.withAlphaScale(factor);
            }
        }
        return paint;
    }

    private void renderPrimitiveBlur(UiDrawContext renderer,
                                     UiProps props,
                                     UiStyle style,
                                     String shape,
                                     double x,
                                     double y,
                                     double w,
                                     double h,
                                     double cut,
                                     float alpha,
                                     UiRenderContext context) {
        // The glass draw uses the same prepared blur as its optical scene.
        if (!props.bool("blur", false) || props.bool("liquidGlass", style.liquidGlass())) return;
        float quality = props.number("blurQuality", style.blurQuality());
        float brightness = props.number("blurBrightness", style.blurBrightness());
        float blurAlpha = props.number("blurAlpha", style.blurAlpha()) * alpha;
        if (blurAlpha <= 0.001f) return;

        String preset = props.string("preset", shape).trim().toLowerCase(Locale.ROOT);
        switch (preset) {
            case "chamfer", "chamfered", "bevel", "beveled" -> renderer.submit(UiBlurComponent.blurChamferedRect(
                    x, y, w, h, cut, quality, brightness, blurAlpha, 0xFFFFFF));
            case "", "primitive", "procedural-panel", "procedural_panel",
                 "panel-primitive", "panel_primitive", "rect", "rectangle" -> renderer.submit(UiBlurComponent.blurRect(
                    x, y, w, h,
                    context.renderLength(props.number("radius", style.radius())),
                    quality, brightness, blurAlpha, 0xFFFFFF));
            default -> {
                // The blur batch supports rectangular and chamfered masks only; submitting a polygon's
                // bounds would blur pixels outside its actual shape.
            }
        }
    }

    private void renderShapeLiquidGlass(UiDrawContext renderer,
                                        UiNode node,
                                        UiProps props,
                                        UiStyle style,
                                        String shape,
                                        double x,
                                        double y,
                                        double w,
                                        double h,
                                        float alpha,
                                        UiRenderContext context) {
        if (!props.bool("liquidGlass", style.liquidGlass())) return;

        int glassTint = resolveColor(props.get("glassTint"), 0xFFFFFFFF, alpha);
        float glassAlpha = props.number("glassAlpha", 1.0f) * alpha;
        float blurAlpha = props.number("blurAlpha", style.blurAlpha()) * alpha;
        LiquidGlassPreset preset = glassPreset(props);

        Runnable draw = switch (shape) {
            case "rounded", "rounded-rect", "rounded_rect",
                 "rounded-gradient", "rounded_gradient", "rounded-rect-gradient", "rounded_rect_gradient" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                yield () -> renderer.submit(UiGlassComponent.liquidGlassRect(x, y, w, h, radius,
                        glassTint, glassAlpha, blurAlpha, preset));
            }
            case "rounded-corners", "rounded_corners", "rounded-rect-corners", "rounded_rect_corners" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float radiusTL = props.get("radiusTL") != null ? context.renderLength(props.number("radiusTL", 0.0f)) : radius;
                float radiusTR = props.get("radiusTR") != null ? context.renderLength(props.number("radiusTR", 0.0f)) : radius;
                float radiusBR = props.get("radiusBR") != null ? context.renderLength(props.number("radiusBR", 0.0f)) : radius;
                float radiusBL = props.get("radiusBL") != null ? context.renderLength(props.number("radiusBL", 0.0f)) : radius;
                yield () -> renderer.submit(UiGlassComponent.liquidGlassRectCorners(x, y, w, h,
                        radiusTL, radiusTR, radiusBR, radiusBL,
                        glassTint, glassAlpha, blurAlpha, preset));
            }
            case "squircle", "superellipse" -> {
                UiBoxShape box = UiShapeGeometry.buildBoxShape(props, style, shape, x, y, w, h, context.transform().scale());
                yield () -> renderer.submit(UiGlassComponent.liquidGlassSquircle(box, glassTint, glassAlpha, blurAlpha, preset));
            }
            default -> null;
        };

        if (draw != null) UiBackdropRuntime.drawLiquidGlass(renderer, node, UiRect.of(x, y, w, h), props, draw);
    }

    private void renderShapeBlur(UiDrawContext renderer,
                                 UiProps props,
                                 UiStyle style,
                                 String shape,
                                 double x,
                                 double y,
                                 double w,
                                 double h,
                                 double cut,
                                 float alpha,
                                 UiRenderContext context) {
        // The glass draw uses the same prepared blur as its optical scene. Soft-shadow shapes use "blur" as their
        // shadow radius (a number), so only a boolean "blur" asks for the backdrop blur.
        if (!(props.get("blur") instanceof Boolean backdrop) || !backdrop
                || props.bool("liquidGlass", style.liquidGlass())) return;
        float quality = props.number("blurQuality", style.blurQuality());
        float brightness = props.number("blurBrightness", style.blurBrightness());
        float blurAlpha = props.number("blurAlpha", style.blurAlpha()) * alpha;
        if (blurAlpha <= 0.001f) return;

        switch (shape) {
            case "squircle", "superellipse" -> {
                String profile = props.string("profile", "standard").toLowerCase(Locale.ROOT);
                float fallbackPower = switch (profile) {
                    case "soft" -> UiSquircleProfile.SOFT.exponent();
                    case "tight" -> UiSquircleProfile.TIGHT.exponent();
                    default -> UiSquircleProfile.STANDARD.exponent();
                };
                renderer.submit(UiBlurComponent.blurSquircle(x, y, w, h,
                        props.number("power", props.number("exponent", fallbackPower)),
                        quality, brightness, blurAlpha, 0xFFFFFF));
            }
            case "rounded", "round", "rounded-rect", "rounded_rect",
                 "rounded-gradient", "rounded_gradient", "rounded-rect-gradient", "rounded_rect_gradient" -> renderer.submit(UiBlurComponent.blurRect(
                    x, y, w, h,
                    context.renderLength(props.number("radius", style.radius())),
                    quality,
                    brightness,
                    blurAlpha,
                    0xFFFFFF
            ));
            case "rounded-corners", "rounded_corners" -> {
                float radius = context.renderLength(props.number("radius", style.radius()));
                float radiusTL = props.get("radiusTL") != null ? context.renderLength(props.number("radiusTL", 0.0f)) : radius;
                float radiusTR = props.get("radiusTR") != null ? context.renderLength(props.number("radiusTR", 0.0f)) : radius;
                float radiusBR = props.get("radiusBR") != null ? context.renderLength(props.number("radiusBR", 0.0f)) : radius;
                float radiusBL = props.get("radiusBL") != null ? context.renderLength(props.number("radiusBL", 0.0f)) : radius;
                renderer.submit(UiBlurComponent.blurComposite(blur -> blur.roundedRectCorners(
                        x, y, w, h,
                        radiusTL, radiusTR, radiusBR, radiusBL,
                        quality,
                        brightness,
                        blurAlpha,
                        0xFFFFFF
                )));
            }
            default -> renderer.submit(UiBlurComponent.blurChamferedRect(
                    x,
                    y,
                    w,
                    h,
                    cut,
                    quality,
                    brightness,
                    blurAlpha,
                    0xFFFFFF
            ));
        }
    }

}
