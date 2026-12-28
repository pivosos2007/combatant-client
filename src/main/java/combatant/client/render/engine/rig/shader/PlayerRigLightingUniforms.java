/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rig.shader;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.core.CombatantRenderSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Per-entity lightmap, animated opacity, hit response, tint and shader style (three std140 vec4s). */
public final class PlayerRigLightingUniforms {
    public static final String BLOCK_NAME = "RigPlayerLighting";
    /** std140 layout: three vec4s (48 bytes, 16-byte aligned). */
    public static final int STD140_SIZE = 48;
    public static final int EXPECTED_WRITES_PER_FRAME = 32;
    public static final int VANILLA_STYLE_ID = 0;
    private static final String STREAM_NAME = "Combatant - PlayerRigLighting UBO";

    private PlayerRigLightingUniforms() {}

    public static GpuBufferSlice upload(int packedLight) {
        return upload(packedLight, 1.0f, 0.0f, -1);
    }

    /** Lighting and per-actor tint share one std140 UBO; no additional GPU pass. */
    public static GpuBufferSlice upload(int packedLight, float opacity, float hit, int tint) {
        return upload(packedLight, opacity, hit, tint, VANILLA_STYLE_ID, 0.0f, 0.0f);
    }

    /** Adds the PlayerModel shader style id, animation clock (seconds) and per-player variant in [0,1]. */
    public static GpuBufferSlice upload(int packedLight, float opacity, float hit, int tint,
                                       int styleId, float styleTime, float styleVariant) {
        return CombatantRenderSystem.uniforms().write(STREAM_NAME, STD140_SIZE, EXPECTED_WRITES_PER_FRAME,
                buffer -> write(buffer, packedLight, opacity, hit, tint, styleId, styleTime, styleVariant));
    }

    /** Writes the complete 48-byte std140 block; exposed so layout/value tests need no GPU state. */
    public static ByteBuffer write(ByteBuffer buffer, int packedLight, float opacity, float hit, int tint,
                                   int styleId, float styleTime, float styleVariant) {
        if (buffer == null || buffer.remaining() < STD140_SIZE)
            throw new IllegalArgumentException("RigPlayerLighting buffer requires " + STD140_SIZE + " bytes");
        float block = ((packedLight & 0xffff) / 256.0f) + (0.5f / 16.0f);
        float sky = (((packedLight >>> 16) & 0xffff) / 256.0f) + (0.5f / 16.0f);
        float time = Float.isFinite(styleTime) ? styleTime : 0.0f;
        float variant = Float.isFinite(styleVariant) ? Math.clamp(styleVariant, 0.0f, 1.0f) : 0.0f;
        float style = Math.max(0, styleId);
        return buffer.order(ByteOrder.nativeOrder())
                .putFloat(block).putFloat(sky).putFloat(opacity).putFloat(hit)
                .putFloat(((tint >>> 16) & 255) / 255.0f)
                .putFloat(((tint >>> 8) & 255) / 255.0f)
                .putFloat((tint & 255) / 255.0f).putFloat(0.0f)
                .putFloat(style).putFloat(time).putFloat(variant).putFloat(1.0f);
    }
}
