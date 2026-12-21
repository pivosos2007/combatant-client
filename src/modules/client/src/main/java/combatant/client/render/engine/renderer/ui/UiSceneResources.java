/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.mixininterface.IMsaaTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Render-thread scratch snapshots for ordered scene reads. Each slot has a separate frame-pool
 * identity; the auxiliary slot is acquired only when two distinct snapshots must coexist.
 * Cached contents belong to one submission stream, not to the lifetime of the texture.
 */
public final class UiSceneResources {
    enum CaptureSlot {
        PRIMARY(UiEffectTargets.Attachment.CURRENT_TARGET_SNAPSHOT),
        AUXILIARY(UiEffectTargets.Attachment.AUXILIARY_TARGET_SNAPSHOT);

        private final UiEffectTargets.Attachment attachment;
        private TextureTarget target;
        private Capture capture;
        private long revision;

        CaptureSlot(UiEffectTargets.Attachment attachment) { this.attachment = attachment; }

        private @Nullable GpuTextureView view() {
            return target != null ? target.getColorTextureView() : null;
        }

        private void invalidate() {
            revision++;
            capture = null;
        }
    }

    private static final CaptureSlot[] SLOTS = CaptureSlot.values();
    private static TextureTarget materialOutput;

    private UiSceneResources() {}

    record Capture(UiCaptureDrawStream owner, GpuTextureView source, GpuTextureView view, long revision) {
        boolean matches(UiCaptureDrawStream stream, GpuTextureView requested, GpuTextureView current, long stamp) {
            return owner == stream && source == requested && view == current && revision == stamp
                    && canSample(view, source);
        }

        boolean touches(GpuTextureView written) {
            return sharesTexture(source, written) || sharesTexture(view, written);
        }
    }

    public static void beginFrame() {
        for (CaptureSlot slot : SLOTS) {
            slot.invalidate();
            slot.target = null;
        }
        materialOutput = null;
    }

    public static void onBackendChanged() { beginFrame(); }

    /** Invalidate before any known write, including a submission that may partially fail. */
    static void invalidateCaptureWrite(@Nullable GpuTextureView target) {
        if (target == null) return;
        for (CaptureSlot slot : SLOTS) {
            if (slot.capture != null && slot.capture.touches(target)) slot.invalidate();
        }
    }

    /** A caller about to execute untracked rendering must discard every borrowed capture. */
    static void invalidateCaptures() {
        for (CaptureSlot slot : SLOTS) slot.invalidate();
    }

    static void releaseCaptures(UiCaptureDrawStream owner) {
        for (CaptureSlot slot : SLOTS) {
            if (slot.capture != null && slot.capture.owner() == owner) slot.invalidate();
        }
    }

    /**
     * Returns the exact-copy descriptor for a supported source view, or null for a closed,
     * non-base-mip, multisampled, non-RGBA8 or empty source. No allocation is performed.
     */
    static @Nullable TransientTargetDescriptor captureDescriptor(CaptureSlot slot, @Nullable GpuTextureView source) {
        if (!isLive(source) || source.baseMipLevel() != 0
                || source.texture().getFormat() != GpuFormat.RGBA8_UNORM
                || source.texture() instanceof IMsaaTexture msaa && msaa.combatant$isMsaa()
                        && msaa.combatant$getSamples() > 1) return null;
        int width = source.getWidth(0), height = source.getHeight(0);
        return width > 0 && height > 0 ? slot.attachment.descriptor(width, height) : null;
    }

    /**
     * Borrows a snapshot after the owning stream has flushed all earlier draws and readers.
     * Reuses it only for the same live source view and stream, with no tracked intervening
     * source/snapshot write. Other streams and frame/backend boundaries cannot reuse contents.
     * The view remains borrowed until a subsequent capture overwrites its slot; callers must
     * submit readers before that point. A refused exact copy returns null; backend exceptions
     * propagate and failed copies are never published as valid captures.
     */
    static @Nullable GpuTextureView captureTarget(UiCaptureDrawStream owner, CaptureSlot slot,
                                                   @Nullable GpuTextureView source, boolean invalidatesSurfaceBlur) {
        Objects.requireNonNull(owner, "owner");
        var descriptor = captureDescriptor(slot, source);
        if (descriptor == null) return null;
        GpuTextureView previous = slot.view();
        if (slot.capture != null && slot.capture.matches(owner, source, previous, slot.revision)) {
            if (invalidatesSurfaceBlur) UiBlurResources.invalidateSurfaceBlur();
            return previous;
        }
        // Reject feedback before reacquiring a logical target that may retire its old storage.
        if (sharesTexture(previous, source)) return null;
        slot.invalidate();
        UiBlurResources.advanceBlurRevision(UiEffectTargets.Domain.CURRENT_TARGET);
        if (invalidatesSurfaceBlur) UiBlurResources.invalidateSurfaceBlur();
        slot.target = CombatantRenderSystem.resources().frameTransient(descriptor);
        GpuTextureView read = slot.view();
        if (!canSample(read, source) || read.baseMipLevel() != 0
                || !RhiColorReplay.compatible(source, read)) return null;
        for (CaptureSlot other : SLOTS) {
            if (other != slot && sharesTexture(other.view(), read)) return null;
        }
        // A copy can itself overwrite a source borrowed by the other slot.
        invalidateCaptureWrite(read);
        if (!CombatantRenderSystem.rhi().textureBlitter().copyFast(source, read)) return null;
        slot.capture = new Capture(owner, source, read, slot.revision);
        return read;
    }

    public static @Nullable TextureTarget materialOutput(Minecraft minecraft) {
        // Resolve on every pass: immediate UI may render outside deferred frame extraction.
        // frameTransient performs keyed reuse and tracks RHI resize/backend generations.
        materialOutput = ensureTarget(minecraft, UiEffectTargets.Attachment.MATERIAL_OUTPUT);
        return materialOutput;
    }

    /** Texture identity, not view identity, determines read/write feedback. */
    static boolean sharesTexture(@Nullable GpuTextureView first, @Nullable GpuTextureView second) {
        return RhiColorReplay.sharesTexture(first, second);
    }

    static boolean isLive(@Nullable GpuTextureView view) {
        return RhiColorReplay.isLive(view);
    }

    static boolean canSample(@Nullable GpuTextureView target, @Nullable GpuTextureView source) {
        return RhiColorReplay.canSample(target, source);
    }

    public static boolean isCurrentTargetSnapshot(@Nullable GpuTextureView view) {
        for (CaptureSlot slot : SLOTS) {
            if (sharesTexture(view, slot.view())) return true;
        }
        return false;
    }

    private static @Nullable TextureTarget ensureTarget(Minecraft minecraft, UiEffectTargets.Attachment attachment) {
        if (minecraft == null || minecraft.getWindow() == null) return null;
        int w = minecraft.getWindow().getWidth();
        int h = minecraft.getWindow().getHeight();
        if (w <= 0 || h <= 0) return null;
        return CombatantRenderSystem.resources().frameTransient(attachment.descriptor(w, h));
    }
}
