/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Objects;

/** Exact built-in glass shader contracts for the native clip transport.
 * Descriptors are backend-independent; pipeline lifetimes remain in the RHI cache.
 */
enum UiNativeGlassVisual {
    DEFAULT(null, false, false),
    FLOW("flow", false, false),
    IMPACT("impact", false, false),
    RIPPLE("ripple", false, false),
    TOOLTIP("tooltip", false, false),
    ICE_BLEND("ice_blend", true, false),
    CLIMATE("climate", false, true);

    static final int VISUAL_SLOT = 11;
    static final int ICE_MICRO_SLOT = 12;
    static final int ICE_COLOR_SLOT = 13;
    static final int CLIMATE_SLOT = 14;

    private static final UiNativeGlassVisual[] VALUES = values();
    private final String name;
    private final @Nullable Identifier shader;
    private final boolean ice;
    private final boolean climate;
    // Only the render thread resolves descriptors. No GPU objects are retained here.
    private final MeshPipelineDescriptor[] descriptors = new MeshPipelineDescriptor[4];

    UiNativeGlassVisual(@Nullable String name, boolean ice, boolean climate) {
        this.name = name;
        this.shader = name == null ? null : Identifier.fromNamespaceAndPath(
                "combatant", "shaders/ui/glass/ui_glass_" + name + ".frag");
        this.ice = ice;
        this.climate = climate;
    }

    static @Nullable UiNativeGlassVisual resolve(@Nullable Identifier shader) {
        if (shader == null) return DEFAULT;
        for (UiNativeGlassVisual visual : VALUES) {
            if (visual.matches(shader)) return visual;
        }
        return null;
    }

    boolean matches(@Nullable Identifier shader) { return Objects.equals(this.shader, shader); }
    boolean custom() { return shader != null; }
    boolean needsIce() { return ice; }
    boolean needsClimate() { return climate; }

    /** Extend the matching default glass descriptor, keeping its layout, blend and clip table ABI. */
    MeshPipelineDescriptor descriptor(MeshPipelineDescriptor base, boolean underlay, boolean storage) {
        if (!custom()) return base;
        int index = (underlay ? 2 : 0) | (storage ? 1 : 0);
        MeshPipelineDescriptor cached = descriptors[index];
        if (cached != null) return cached;
        var slots = new ArrayList<>(base.resources().slots());
        slots.add(slot(VISUAL_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (ice) {
            slots.add(slot(ICE_MICRO_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(ICE_COLOR_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        }
        if (climate) slots.add(slot(CLIMATE_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        String variant = "glass_" + name + (underlay ? "_underlay" : "")
                + (storage ? "_storage" : "_sampled");
        cached = new MeshPipelineDescriptor("UI " + variant + " clip", base.vertexShader(),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/clip_" + variant + ".frag"),
                base.vertexLayout(), new ShaderResourceLayout(slots), base.blendMode(), base.depthMode(),
                base.cullMode(), base.colorFormats(), base.depthFormat(), base.samples());
        descriptors[index] = cached;
        return cached;
    }

    private static ShaderResourceSlot slot(int binding, ShaderResourceKind kind) {
        return new ShaderResourceSlot(binding, kind, StorageAccess.READ_ONLY);
    }
}
