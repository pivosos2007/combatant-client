/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.batch.UiRenderDescriptor;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.impl.UiMeshPaint;
import combatant.client.render.engine.ui.geometry.UiConvexCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.UiCellularStructureSpec;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;
import combatant.client.render.engine.ui.material.UiIceMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialClimateSpec;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import combatant.client.render.engine.ui.material.UiMaterialLoweringTarget;
import combatant.client.render.engine.ui.material.UiMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialTextureSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.util.logging.DebugLog;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;

public final class UiMaterialEncoder {
    private static final Object BUILTIN_OWNER = new Object();
    private static final UiMaterialLoweringTarget<UiMaterialEncoder, UiShape, UiPaint, UiMaterialSpec.Content>
            GEOMETRY_TARGET = new UiMaterialLoweringTarget<>();

    static {
        GEOMETRY_TARGET.register(BUILTIN_OWNER, UiIceMaterialSpec.class,
                (geometry, paint, ice) -> surfaceRejection(geometry, paint),
                (encoder, geometry, paint, ice) -> encoder.surfacePrimitive(geometry, paint, ice.asSurface()));
        GEOMETRY_TARGET.register(BUILTIN_OWNER, UiSurfaceMaterialSpec.class,
                (geometry, paint, material) -> surfaceRejection(geometry, paint), UiMaterialEncoder::surfacePrimitive);
        GEOMETRY_TARGET.register(BUILTIN_OWNER, UiHoneycombMaterialSpec.class,
                (geometry, paint, material) -> honeycombRejection(geometry, paint), UiMaterialEncoder::honeycombPrimitive);
        GEOMETRY_TARGET.register(BUILTIN_OWNER, UiShaderMaterialSpec.class,
                (geometry, paint, material) -> !material.texturesBound() ? "Material texture requests require document binding"
                        : UiCoverageEncoder.rejection(geometry, paint),
                (encoder, geometry, paint, material) -> encoder.context.coverage().material(geometry, paint, material));
    }

    /** Custom materials declare their geometry and paint capability before any draw is recorded. */
    public static <T extends UiMaterialSpec.Content> void registerLowerer(Object owner, Class<T> type,
            UiMaterialLoweringTarget.Admission<UiShape, UiPaint, T> admission,
            UiMaterialLoweringTarget.Lowerer<UiDrawContext, UiShape, UiPaint, T> lowerer) {
        java.util.Objects.requireNonNull(lowerer, "lowerer");
        GEOMETRY_TARGET.register(owner, type, admission,
                (encoder, geometry, paint, material) -> lowerer.lower(encoder.context, geometry, paint, material));
    }

    public static String rejection(UiShape geometry, UiPaint paint, UiMaterialSpec.Content material) {
        return GEOMETRY_TARGET.rejection(geometry, paint, material);
    }

    public static int unregisterLowerers(Object owner) {
        return GEOMETRY_TARGET.unregisterOwner(owner);
    }

    private final UiDrawContext context;
    private combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent<UiPrimitive, UiPaint> materialFallback;
    private final int[] gradientTmp = new int[4];
    private final float[] primitivePointsTmp = new float[16];

    public UiMaterialEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void materialPrimitive(UiShape geometry, UiPaint paint, UiMaterialSpec.Content material) {
        if (geometry == null || paint == null || material == null) return;
        GEOMETRY_TARGET.lower(this, geometry, paint, material);
    }

    private static String inlinePaintRejection(UiPaint paint) {
        if (paint == null) return "Missing paint";
        if (paint.gradient() != null) return "Material pipeline does not yet admit variable-stop paint";
        if (paint.kind() == null || paint.kind() == UiPaintKind.TEXTURE) return "Material pipeline requires inline color paint";
        if (paint.kind() == UiPaintKind.LINEAR_GRADIENT
                && (!Float.isFinite(paint.angleDeg()) || !Float.isFinite(paint.offsetPx())))
            return "Material pipeline requires finite linear paint parameters";
        return null;
    }

    private static String surfaceRejection(UiShape geometry, UiPaint paint) {
        String reason = inlinePaintRejection(paint);
        if (reason != null) return reason;
        // Preserve the established polygon fallback; other unsupported shapes must be explicit.
        if (geometry instanceof UiPrimitive) return null;
        return UiPolygonLowering.supportsAnalytic(geometry) ? null : "Material requires compatible convex coverage";
    }

    private static String honeycombRejection(UiShape geometry, UiPaint paint) {
        String reason = inlinePaintRejection(paint);
        if (reason != null) return reason;
        if (!UiPolygonLowering.supportsAnalytic(geometry)) return "Honeycomb requires convex rectangle coverage";
        UiConvexCoverage coverage = (UiConvexCoverage) geometry;
        if (coverage.pointCount() != 4) return "Honeycomb requires four rectangle vertices";
        UiRect bounds = coverage.bounds();
        if (!(bounds.width() > 0f && bounds.height() > 0f)) return "Honeycomb requires nonempty bounds";
        float epsilon = 0.002f;
        int seen = 0;
        for (int i = 0; i < 4; i++) {
            float x = coverage.localX(i), y = coverage.localY(i);
            if (!Float.isFinite(x) || !Float.isFinite(y)
                    || Math.min(Math.abs(x), Math.abs(x - bounds.width())) > epsilon
                    || Math.min(Math.abs(y), Math.abs(y - bounds.height())) > epsilon)
                return "Honeycomb requires axis-aligned rectangle coverage";
            int corner = (x > bounds.width() * 0.5f ? 1 : 0) | (y > bounds.height() * 0.5f ? 2 : 0);
            seen |= 1 << corner;
        }
        if (seen != 15) return "Honeycomb requires all four rectangle corners";
        if (coverage.hasRoundedCorners()) {
            for (int i = 1; i < 4; i++) {
                if (Math.abs(coverage.cornerRadius(i) - coverage.cornerRadius(0)) > epsilon)
                    return "Honeycomb requires uniform corner radius";
            }
        }
        return null;
    }

    private void honeycombPrimitive(UiShape geometry, UiPaint paint, UiHoneycombMaterialSpec material) {
        UiConvexCoverage coverage = (UiConvexCoverage) geometry;
        UiRect bounds = coverage.bounds();
        float rounding = coverage.hasRoundedCorners() ? coverage.cornerRadius(0) : coverage.rounding();
        UiMeshPaint.resolvePrimitiveColors(bounds, paint, gradientTmp);
        context.honeycomb().honeycombRoundedRect(bounds.x(), bounds.y(), bounds.width(), bounds.height(), rounding,
                material.cellRadiusPx(), material.lineWidthPx(), 1f,
                gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3], material);
    }

    private void surfacePrimitive(UiShape geometry, UiPaint paint, UiSurfaceMaterialSpec material) {
        if (geometry instanceof UiPrimitive primitive && primitive.pointCount() < 3) return;
        context.record(UiCommandKind.SHAPE);
        if (UiPolygonLowering.supportsAnalytic(geometry)) {
            renderMaterialPrimitiveSdf((UiConvexCoverage) geometry, paint, material);
        } else {
            // The admission above only permits the legacy polygon fallback here.
            DebugLog.warnOnce("ui.material.surface.nonanalytic." + material.mode(),
                    "[UI] Material {} -> plain paint: polygon exceeds analytic coverage capability", material.mode());
            if (materialFallback == null) materialFallback = context.component(UiPrimitive.class, UiPaint.class);
            context.submit(materialFallback.set((UiPrimitive) geometry, paint));
        }
    }

    public void cellularPrimitive(UiShape geometry, UiPaint tint, UiCellularStructureSpec structure) {
        if (geometry == null || tint == null || structure == null || structure.opacity() <= 0f) return;
        if (!admitOverlay(geometry, tint, "cellular")) return;
        context.record(UiCommandKind.SHAPE);
        UiSurfaceMaterialSpec batchKey = new UiSurfaceMaterialSpec(
                UiSurfaceMaterialSpec.Mode.CELLULAR_STRUCTURE, 1f, 0.5f, structure.depth(),
                0f, tint.solidColor());
        renderMaterialPrimitiveSdf((UiConvexCoverage) geometry, tint, batchKey, structure);
    }

    public void climatePrimitive(UiShape geometry, UiPaint paint, UiMaterialClimateSpec climate) {
        if (geometry == null || paint == null || climate == null || !climate.active()) return;
        if (!admitOverlay(geometry, paint, "climate")) return;
        renderMaterialPrimitiveSdf((UiConvexCoverage) geometry, paint,
                new UiSurfaceMaterialSpec(UiSurfaceMaterialSpec.Mode.CLIMATE_LAYER,
                        1f, 0.5f, 0f, 0f, 0xFFFFFFFF), null, climate);
    }

    private static boolean admitOverlay(UiShape geometry, UiPaint paint, String label) {
        String reason = inlinePaintRejection(paint);
        if (reason != null) throw new IllegalArgumentException("Material rejected: " + reason);
        if (UiPolygonLowering.supportsAnalytic(geometry)) return true;
        // Optional overlays must not substitute a base fill or overpaint another material.
        DebugLog.warnOnce("ui.material.overlay.coverage." + label,
                "[UI] {} material overlay skipped: geometry exceeds analytic coverage capability", label);
        return false;
    }

    private void renderMaterialPrimitiveSdf(UiConvexCoverage primitive, UiPaint paint,
                                            UiSurfaceMaterialSpec material) {
        renderMaterialPrimitiveSdf(primitive, paint, material, null, null);
    }

    private void renderMaterialPrimitiveSdf(UiConvexCoverage primitive, UiPaint paint,
                                            UiSurfaceMaterialSpec material,
                                            UiCellularStructureSpec structure) {
        renderMaterialPrimitiveSdf(primitive, paint, material, structure, null);
    }

    private void renderMaterialPrimitiveSdf(UiConvexCoverage primitive, UiPaint paint,
                                            UiSurfaceMaterialSpec material,
                                            UiCellularStructureSpec structure,
                                            UiMaterialClimateSpec climate) {
        if (primitive == null || paint == null || material == null) return;
        UiRect bounds = primitive.bounds();
        double x = bounds.x();
        double y = bounds.y();
        double w = bounds.width();
        double h = bounds.height();
        if (w <= 0.0 || h <= 0.0) return;

        int cTL = paint.topLeft();
        int cTR = paint.topRight();
        int cBR = paint.bottomRight();
        int cBL = paint.bottomLeft();
        if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
            computeLinearGradientColors((float) w, (float) h,
                    paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx(), gradientTmp);
            cTL = gradientTmp[0];
            cTR = gradientTmp[1];
            cBR = gradientTmp[2];
            cBL = gradientTmp[3];
        }

        UiPolygonLowering.writeVertices(primitive, primitivePointsTmp);
        float rounding = Math.min(primitive.rounding(), (float) Math.min(w, h) * 0.45f);
        int materialVertexCount = primitive.pointCount();
        if (primitive.hasRoundedCorners()) {
            for (int i = 0; i < 4; i++) primitivePointsTmp[8 + i] = primitive.cornerRadius(i);
            materialVertexCount = -4;
            rounding = 0f;
        }

        boolean auto = context.beginAutoBatch();
        try {
            boolean hasAtlas = material.usesMaterialTexture();
            boolean sceneLit = material.samplesBackdrop();
            UiRenderDescriptor materialType = material.mode() == UiSurfaceMaterialSpec.Mode.CLIMATE_LAYER
                    ? UiBatchDescriptors.CLIMATE_PRIMITIVE : sceneLit
                    ? (hasAtlas ? UiBatchDescriptors.MATERIAL_SCENE_TEXTURED_PRIMITIVE : UiBatchDescriptors.MATERIAL_SCENE_PRIMITIVE)
                    : (hasAtlas ? UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE : UiBatchDescriptors.MATERIAL_PRIMITIVE);
            UiMaterialLightingSpec.Source sceneSource = materialType.requiresMaterialScene()
                    ? material.lighting().source() : UiMaterialLightingSpec.Source.NONE;
            DrawBatch batch = context.batches().getOrCreateMaterial(materialType, material.mode(), sceneSource, bounds);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = drawOpacity();
            mesh.ensureQuadCapacity();
            int i1 = appendMaterialPrimitiveVertex(mesh, x, y, cTL, bounds, primitivePointsTmp,
                    materialVertexCount, rounding, material, structure, climate);
            int i2 = appendMaterialPrimitiveVertex(mesh, x, y + h, cBL, bounds, primitivePointsTmp,
                    materialVertexCount, rounding, material, structure, climate);
            int i3 = appendMaterialPrimitiveVertex(mesh, x + w, y + h, cBR, bounds, primitivePointsTmp,
                    materialVertexCount, rounding, material, structure, climate);
            int i4 = appendMaterialPrimitiveVertex(mesh, x + w, y, cTR, bounds, primitivePointsTmp,
                    materialVertexCount, rounding, material, structure, climate);
            mesh.quad(i1, i2, i3, i4);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private static int appendMaterialPrimitiveVertex(MeshBuilder mesh,
                                                     double x,
                                                     double y,
                                                     int argb,
                                                     UiRect bounds,
                                                     float[] points,
                                                     int pointCount,
                                                     float rounding,
                                                     UiSurfaceMaterialSpec material,
                                                     UiCellularStructureSpec structure,
                                                     UiMaterialClimateSpec climate) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        if (climate != null) {
            // The existing 10-vec4 material vertex format also carries the climate film.
            // v_Params5 = geometry, rain, exit water; v_Params6 = mode, frost, snow, condensation.
            return mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                    .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                    .vec4(points[0], points[1], points[2], points[3])
                    .vec4(points[4], points[5], points[6], points[7])
                    .vec4(points[8], points[9], points[10], points[11])
                    .vec4(points[12], points[13], points[14], points[15])
                    .vec4(pointCount, rounding, climate.rain(), climate.waterExit())
                    .vec4(UiSurfaceMaterialSpec.Mode.CLIMATE_LAYER.shaderId(),
                            climate.frost(), climate.snow(), climate.condensation())
                    .vec4(1f, 1f, 1f, 1f)
                    .vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f)
                    .next();
        }
        if (structure != null) {
            // Structure parameters are packed in existing material vertices; no
            // vertex layout changes, so the backend and the PBR agent stay untouched.
            int tint = argb;
            return mesh.vec2(x, y).local2(x, y)
                    .color((tint >>> 16) & 255, (tint >>> 8) & 255, tint & 255,
                            Math.round(((tint >>> 24) & 255) * structure.opacity()))
                    .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                    .vec4(points[0], points[1], points[2], points[3])
                    .vec4(points[4], points[5], points[6], points[7])
                    .vec4(points[8], points[9], points[10], points[11])
                    .vec4(points[12], points[13], points[14], points[15])
                    .vec4(pointCount, rounding, structure.seed(), structure.profile().ordinal())
                    .vec4(UiSurfaceMaterialSpec.Mode.CELLULAR_STRUCTURE.shaderId(),
                            structure.cellSizePx(), structure.seamWidthPx(), structure.jitter())
                    .vec4(1f, 1f, 1f, structure.depth())
                    .vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f)
                    .next();
        }
        int accent = material.accentArgb();
        float accentR = ((accent >>> 16) & 0xFF) / 255.0f;
        float accentG = ((accent >>> 8) & 0xFF) / 255.0f;
        float accentB = (accent & 0xFF) / 255.0f;
        if (material.mode() == UiSurfaceMaterialSpec.Mode.ICE) {
            UiIceMaterialSpec ice = material.ice();
            UiMaterialTextureSpec texture = material.texture();
            // Ice parameters occupy the same per-primitive payload as solid materials;
            // different ice profiles can share a batch without changing draw uniforms.
            return mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                    .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                    .vec4(points[0], points[1], points[2], points[3])
                    .vec4(points[4], points[5], points[6], points[7])
                    .vec4(points[8], points[9], points[10], points[11])
                    .vec4(points[12], points[13], points[14], points[15])
                    .vec4(pointCount, rounding, ice.seed(), ice.density())
                    .vec4(material.mode().shaderId(), ice.frost(), ice.cracks(), ice.blueAbsorption())
                    .vec4(ice.displacementPx(), ice.facetContrast(), ice.clarity(), 0f)
                    .vec4(texture.tileSizePx(), texture.normalStrength(), texture.heightStrength(), texture.roughnessVariation())
                    .vec4(0f, texture.specularStrength(), texture.tintStrength(), 0f)
                    .vec4(texture.directionDegrees(), material.roughness(), material.lighting().strength(), material.lighting().samplingRadiusPx())
                    .next();
        }
        MeshBuilder vertex = mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(points[0], points[1], points[2], points[3])
                .vec4(points[4], points[5], points[6], points[7])
                .vec4(points[8], points[9], points[10], points[11])
                .vec4(points[12], points[13], points[14], points[15])
                .vec4(pointCount, rounding, material.lighting().strength(), material.lighting().samplingRadiusPx())
                .vec4(material.mode().shaderId(), material.detailScale(), material.roughness(), material.response())
                .vec4(accentR, accentG, accentB, material.bevelStrength());
        UiMaterialTextureSpec texture = material.texture();
        vertex.vec4(texture.tileSizePx(), texture.normalStrength(),
                texture.heightStrength(), texture.roughnessVariation());
        vertex.vec4(texture.metallic(), texture.specularStrength(), texture.tintStrength(), texture.anisotropy());
        vertex.vec4(texture.directionDegrees(), 0f, 0f, 0f);
        return vertex.next();
    }
}
