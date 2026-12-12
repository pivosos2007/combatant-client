/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/** Scene-read snapshots shared by blur/glass/materials, with independent material output.
 * Both targets are frame-transient; no GPU handles escape into material specifications.
 */
public final class UiSceneResources {
    private static TextureTarget currentTargetSnapshot;
    private static TextureTarget materialOutput;
    private UiSceneResources() {}

    public static void beginFrame() {
        currentTargetSnapshot = null;
        materialOutput = null;
    }

    public static void onBackendChanged() { beginFrame(); }

    public static @Nullable GpuTextureView captureCurrentTarget(Minecraft minecraft,
                                                                 @Nullable GpuTextureView source) {
        if (minecraft == null || !isLive(source)) return null;
        TextureTarget read = ensureTarget(minecraft, UiEffectTargets.Attachment.CURRENT_TARGET_SNAPSHOT);
        if (read == null || !canSample(read.getColorTextureView(), source)) return null;
        try {
            return CombatantRenderSystem.rhi().textureBlitter().copyFast(source, read.getColorTextureView())
                    ? read.getColorTextureView() : null;
        } catch (Throwable ignored) { return null; }
    }

    public static @Nullable TextureTarget materialOutput(Minecraft minecraft) {
        // Resolve on every pass: immediate UI may render outside deferred frame extraction.
        // frameTransient performs keyed reuse and tracks RHI resize/backend generations.
        materialOutput = ensureTarget(minecraft, UiEffectTargets.Attachment.MATERIAL_OUTPUT);
        return materialOutput;
    }

    /** Texture identity, not view identity, determines read/write feedback. */
    static boolean sharesTexture(@Nullable GpuTextureView first, @Nullable GpuTextureView second) {
        return first != null && second != null
                && (first == second || first.texture() == second.texture());
    }

    static boolean isLive(@Nullable GpuTextureView view) {
        return view != null && !view.isClosed() && !view.texture().isClosed();
    }

    static boolean canSample(@Nullable GpuTextureView target, @Nullable GpuTextureView source) {
        return isLive(target) && isLive(source) && !sharesTexture(target, source);
    }

    public static boolean isCurrentTargetSnapshot(@Nullable GpuTextureView view) {
        return currentTargetSnapshot != null && sharesTexture(view, currentTargetSnapshot.getColorTextureView());
    }

    private static @Nullable TextureTarget ensureTarget(Minecraft minecraft, UiEffectTargets.Attachment attachment) {
        if (minecraft == null || minecraft.getWindow() == null) return null;
        int w = minecraft.getWindow().getWidth();
        int h = minecraft.getWindow().getHeight();
        if (w <= 0 || h <= 0) return null;
        TextureTarget target = CombatantRenderSystem.resources().frameTransient(
                attachment.descriptor(w, h));
        if (attachment == UiEffectTargets.Attachment.CURRENT_TARGET_SNAPSHOT) currentTargetSnapshot = target;
        return target;
    }
}
