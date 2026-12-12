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
import combatant.client.render.engine.ui.geometry.UiRect;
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
import combatant.client.render.engine.uniform.MeshBuilder;
import java.util.Arrays;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;

public final class UiMaterialEncoder {
    private static final Object BUILTIN_OWNER = new Object();
    private static final UiMaterialLoweringTarget<UiMaterialEncoder, UiPrimitive, UiPaint, UiMaterialSpec.Content>
            PRIMITIVE_TARGET = new UiMaterialLoweringTarget<>();

    static {
        PRIMITIVE_TARGET.register(BUILTIN_OWNER, UiIceMaterialSpec.class,
                (encoder, primitive, paint, ice) -> encoder.surfacePrimitive(primitive, paint, ice.asSurface()));
        PRIMITIVE_TARGET.register(BUILTIN_OWNER, UiSurfaceMaterialSpec.class, UiMaterialEncoder::surfacePrimitive);
        PRIMITIVE_TARGET.register(BUILTIN_OWNER, UiHoneycombMaterialSpec.class, UiMaterialEncoder::honeycombPrimitive);
    }

    /** Registers a CPU lowering into the existing ordered UI command stream, not a new draw path. */
    public static <T extends UiMaterialSpec.Content> void registerLowerer(Object owner, Class<T> type,
            UiMaterialLoweringTarget.Lowerer<UiDrawContext, UiPrimitive, UiPaint, T> lowerer) {
        java.util.Objects.requireNonNull(lowerer, "lowerer");
        PRIMITIVE_TARGET.register(owner, type,
                (encoder, primitive, paint, material) -> lowerer.lower(encoder.context, primitive, paint, material));
    }

    public static int unregisterLowerers(Object owner) {
        return PRIMITIVE_TARGET.unregisterOwner(owner);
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

    public void materialPrimitive(UiPrimitive primitive, UiPaint paint, UiMaterialSpec.Content material) {
        if (primitive == null || paint == null || material == null) return;
        PRIMITIVE_TARGET.lower(this, primitive, paint, material);
    }

    private void honeycombPrimitive(UiPrimitive primitive, UiPaint paint, UiHoneycombMaterialSpec material) {
        if (primitive.pointCount() != 4) return;
        UiRect bounds = primitive.bounds();
        float epsilon = 0.002f;
        for (int i = 0; i < 4; i++) {
            float x = primitive.localX(i);
            float y = primitive.localY(i);
            if (Math.min(Math.abs(x), Math.abs(x - bounds.width())) > epsilon ||
                    Math.min(Math.abs(y), Math.abs(y - bounds.height())) > epsilon) return;
        }
        float rounding = primitive.rounding();
        if (primitive.hasRoundedCorners()) {
            float[] radii = primitive.cornerRadii();
            for (float radius : radii) {
                if (Math.abs(radius - radii[0]) > epsilon) return;
            }
            rounding = radii[0];
        }
        context.honeycomb().honeycombRoundedRect(bounds.x(), bounds.y(), bounds.width(), bounds.height(), rounding,
                material.cellRadiusPx(), material.lineWidthPx(), 1f,
                paint.solidColor(), material);
    }

    private void surfacePrimitive(UiPrimitive primitive, UiPaint paint, UiSurfaceMaterialSpec material) {
        if (primitive.pointCount() < 3) return;
        context.record(UiCommandKind.SHAPE);
        if (UiPolygonLowering.supportsAnalytic(primitive)) {
            renderMaterialPrimitiveSdf(primitive, paint, material);
        } else {
            if (materialFallback == null) materialFallback = context.component(UiPrimitive.class, UiPaint.class);
            context.submit(materialFallback.set(primitive, paint));
        }
    }

    public void cellularPrimitive(UiPrimitive primitive, UiPaint tint, UiCellularStructureSpec structure) {
        if (primitive == null || tint == null || structure == null || structure.opacity() <= 0f) return;
        // Do not replace a complex shape with a solid fallback: that would paint
        // over the underlying base material when the analytic path is unavailable.
        if (!UiPolygonLowering.supportsAnalytic(primitive)) return;
        context.record(UiCommandKind.SHAPE);
        UiSurfaceMaterialSpec batchKey = new UiSurfaceMaterialSpec(
                UiSurfaceMaterialSpec.Mode.CELLULAR_STRUCTURE, 1f, 0.5f, structure.depth(),
                0f, tint.solidColor());
        renderMaterialPrimitiveSdf(primitive, tint, batchKey, structure);
    }

    public void climatePrimitive(UiPrimitive primitive, UiPaint paint, UiMaterialClimateSpec climate) {
        if (primitive == null || paint == null || climate == null || !climate.active()
                || !UiPolygonLowering.supportsAnalytic(primitive)) return;
        renderMaterialPrimitiveSdf(primitive, paint,
                new UiSurfaceMaterialSpec(UiSurfaceMaterialSpec.Mode.CLIMATE_LAYER,
                        1f, 0.5f, 0f, 0f, 0xFFFFFFFF), null, climate);
    }

    private void renderMaterialPrimitiveSdf(UiPrimitive primitive, UiPaint paint,
                                            UiSurfaceMaterialSpec material) {
        renderMaterialPrimitiveSdf(primitive, paint, material, null, null);
    }

    private void renderMaterialPrimitiveSdf(UiPrimitive primitive, UiPaint paint,
                                            UiSurfaceMaterialSpec material,
                                            UiCellularStructureSpec structure) {
        renderMaterialPrimitiveSdf(primitive, paint, material, structure, null);
    }

    private void renderMaterialPrimitiveSdf(UiPrimitive primitive, UiPaint paint,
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

        Arrays.fill(primitivePointsTmp, 0.0f);
        for (int i = 0; i < primitive.pointCount(); i++) {
            primitivePointsTmp[i * 2] = primitive.localX(i);
            primitivePointsTmp[i * 2 + 1] = primitive.localY(i);
        }
        float rounding = Math.min(primitive.rounding(), (float) Math.min(w, h) * 0.45f);
        int materialVertexCount = primitive.pointCount();
        if (primitive.hasRoundedCorners()) {
            float[] radii = primitive.cornerRadii();
            System.arraycopy(radii, 0, primitivePointsTmp, 8, 4);
            materialVertexCount = -4;
            rounding = 0f;
        }

        boolean auto = context.beginAutoBatch();
        boolean hasAtlas = material.usesMaterialTexture();
        boolean sceneLit = material.samplesBackdrop();
        UiRenderDescriptor materialType = material.mode() == UiSurfaceMaterialSpec.Mode.CLIMATE_LAYER
                ? UiBatchDescriptors.CLIMATE_PRIMITIVE : sceneLit
                ? (hasAtlas ? UiBatchDescriptors.MATERIAL_SCENE_TEXTURED_PRIMITIVE : UiBatchDescriptors.MATERIAL_SCENE_PRIMITIVE)
                : (hasAtlas ? UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE : UiBatchDescriptors.MATERIAL_PRIMITIVE);
        UiMaterialLightingSpec.Source sceneSource = materialType.requiresMaterialScene()
                ? material.lighting().source() : UiMaterialLightingSpec.Source.NONE;
        DrawBatch batch = context.batches().getOrCreateMaterial(materialType, material.mode(), sceneSource, bounds);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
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
        context.endAutoBatch(auto);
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
