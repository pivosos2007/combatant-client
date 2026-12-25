/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiMaterialOperations;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiPathSource;
import combatant.client.render.engine.ui.geometry.impl.UiStrokedPath;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.engine.ui.material.UiCellularStructureSpec;
import combatant.client.render.engine.ui.material.UiMaterialClimateSpec;
import combatant.client.render.engine.ui.material.UiMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.util.logging.DebugLog;

public final class UiMaterialComponent {
    private UiMaterialComponent() {}

    public static UiDrawOperation materialPrimitive(UiShape geometry, UiPaint paint, UiMaterialSpec.Content material) {
        return new UiMaterialOperations.MaterialPrimitive(geometry, paint, material);
    }

    /** Submit a validated content instance through the existing material operation. Explicit
     * backdrop materials require the separate ordered backdrop operation, not a content draw. */
    public static UiDrawOperation material(UiShape geometry, UiPaint paint,
            UiMaterialContract.Instance<? extends UiMaterialSpec.Content> instance) {
        requireContent(geometry, paint, instance);
        return materialPrimitive(geometry, paint, instance.value());
    }

    private static void requireContent(UiShape geometry, UiPaint paint,
            UiMaterialContract.Instance<? extends UiMaterialSpec.Content> instance) {
        java.util.Objects.requireNonNull(geometry, "geometry");
        java.util.Objects.requireNonNull(paint, "paint");
        java.util.Objects.requireNonNull(instance, "instance");
        if (instance.requiredInputs().explicitBackdrop())
            throw new IllegalArgumentException("Content material does not admit explicit backdrop input: "
                    + instance.definition().key().id());
    }

    /**
     * Creates a content draw operation bound to the current document for textured shader materials.
     *
     * <p>Each encoding resolves the original texture requests in that document. If the access
     * changes registries or any request cannot be bound, no material draw is recorded.
     * GPU texture leases are acquired later, during presentation.
     * @param geometry the content coverage geometry
     * @param paint the content paint
     * @param instance the validated CPU material instance
     * @param access the document's texture access
     * @return the material draw operation
     * @throws IllegalArgumentException if the instance requires an explicit backdrop
     * @throws NullPointerException if a required argument or textured material registry is null
     */
    public static UiDrawOperation material(UiShape geometry, UiPaint paint,
            UiMaterialContract.Instance<? extends UiMaterialSpec.Content> instance,
            UiAssetTextureAccess access) {
        java.util.Objects.requireNonNull(access, "texture access");
        requireContent(geometry, paint, instance);
        if (!(instance.value() instanceof UiShaderMaterialSpec shader) || shader.textures().isEmpty())
            return materialPrimitive(geometry, paint, instance.value());
        var registry = java.util.Objects.requireNonNull(access.registry(), "texture registry");
        return context -> {
            var bound = access.registry() == registry ? shader.bindTextures(access) : null;
            if (bound == null || access.registry() != registry) {
                DebugLog.warnOnce("ui.material.texture.unavailable." + instance.definition().key().id(),
                        "[UI] Material {} not drawn: unavailable or foreign document texture binding",
                        instance.definition().key().id());
                return;
            }
            context.material().materialPrimitive(geometry, paint, bound);
        };
    }

    /** Path stroke is lowered as geometry through the same registered material target. */
    public static UiDrawOperation stroke(UiPathSource path, UiStroke stroke, UiPaint paint,
            UiMaterialContract.Instance<? extends UiMaterialSpec.Content> instance) {
        return material(new UiStrokedPath(path, stroke), paint, instance);
    }

    public static UiDrawOperation stroke(UiPathSource path, UiStroke stroke, UiPaint paint,
            UiMaterialContract.Instance<? extends UiMaterialSpec.Content> instance, UiAssetTextureAccess access) {
        return material(new UiStrokedPath(path, stroke), paint, instance, access);
    }

    public static UiDrawOperation cellularPrimitive(UiShape geometry, UiPaint tint, UiCellularStructureSpec structure) {
        return new UiMaterialOperations.CellularPrimitive(geometry, tint, structure);
    }

    public static UiDrawOperation climatePrimitive(UiShape geometry, UiPaint paint, UiMaterialClimateSpec climate) {
        return new UiMaterialOperations.ClimatePrimitive(geometry, paint, climate);
    }

}
