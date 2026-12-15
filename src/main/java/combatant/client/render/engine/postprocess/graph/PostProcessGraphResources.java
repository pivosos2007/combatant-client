/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.depth.PreTranslucentDepth;
import combatant.client.render.engine.depth.WorldSceneDepth;
import combatant.client.render.engine.postprocess.PostProcessContext;
import combatant.client.render.engine.postprocess.PostProcessExecutionPolicy;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageImageDescriptor;
import combatant.client.render.iris.IrisSceneDepth;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Owns the post-process ping-pong targets and frame-local scene context. */
public final class PostProcessGraphResources implements AutoCloseable {
    private static final long STORAGE_IDLE_RELEASE_NANOS = 10_000_000_000L;
    private @Nullable RenderTarget mainFramebuffer;
    private @Nullable TextureTarget ping;
    private @Nullable TextureTarget pong;
    private @Nullable RhiStorageImage pingStorage;
    private @Nullable RhiStorageImage pongStorage;
    private @Nullable CombatantRhi storageOwner;
    // Failure ownership must survive closing a partially allocated storage pair.
    private @Nullable CombatantRhi failedStorageOwner;
    private final Map<GpuFormat, FailedExtent> failedStorageExtents = new HashMap<>(2);

    private record FailedExtent(int width, int height) {}
    /** True when the current graph run ping-pongs through the storage images instead of framebuffers. */
    private boolean storageMode;
    private long storageLastUsedNanos;
    private @Nullable GpuTextureView pingView;
    private @Nullable GpuTextureView pongView;
    private @Nullable PostProcessContext context;
    private boolean usePingAsSource = true;

    public boolean prepare(PostProcessPass.Phase phase, float tickDelta, CombatantRhi rhi,
                           boolean preferStorageTargets, @Nullable RenderTarget targetOverride) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        RenderTarget main = targetOverride != null ? targetOverride : mc.gameRenderer.mainRenderTarget();
        if (main == null || main.getColorTextureView() == null) return false;

        int w = main.width;
        int h = main.height;
        GpuFormat colorFormat = main.getColorTexture().getFormat();
        if (colorFormat != GpuFormat.RGBA8_UNORM && colorFormat != GpuFormat.RGBA16_FLOAT) return false;
        // Compute storage and sampler2D ping-pong surfaces cannot consume an MSAA view directly.
        // First resolve the scene into a single-sample framebuffer, then run ordinary effects.
        boolean multisampled = samples(main.getColorTextureView()) > 1;
        if (preferStorageTargets && multisampled) {
            DebugLog.warnOnce("postprocess-storage-multisampled-main",
                    "Post-process storage endpoints unavailable: graph received a {}-sample {} target; using resolved raster ping-pong",
                    samples(main.getColorTextureView()), colorFormat);
        }
        ensurePingPong(w, h, rhi, preferStorageTargets && !multisampled, colorFormat);
        if (pingView == null || pongView == null) return false;

        clearFrameState();
        mainFramebuffer = main;
        GpuTextureView mainDepth = IrisSceneDepth.isValid()
                ? IrisSceneDepth.mainDepthView()
                : WorldSceneDepth.hasMain() ? WorldSceneDepth.mainDepthView() : main.getDepthTextureView();
        GpuTextureView preTranslucentDepth = IrisSceneDepth.isValid()
                ? IrisSceneDepth.preTranslucentDepthView()
                : PreTranslucentDepth.getCapturedDepthView();
        GpuTextureView staticWorldDepth = IrisSceneDepth.isValid()
                ? null
                : WorldSceneDepth.hasItemEntity() ? WorldSceneDepth.itemEntityDepthView() : null;
        context = new PostProcessContext(
                phase,
                tickDelta,
                main,
                main.getColorTextureView(),
                mainDepth,
                preTranslucentDepth,
                staticWorldDepth,
                main.width,
                main.height,
                CombatantWorldMatrices.snapshot()
        );
        usePingAsSource = true;
        return true;
    }

    public boolean resolveMultisampledSource(CombatantRhi rhi) {
        if (mainFramebuffer == null || ping == null || storageMode
                || currentSource() != ping.getColorTextureView()) return false;
        return rhi.msaa().resolve(mainFramebuffer, ping, true, false);
    }

    public boolean multisampledMain() {
        return mainFramebuffer != null && samples(mainFramebuffer.getColorTextureView()) > 1;
    }

    private static int samples(GpuTextureView view) {
        return view != null && view.texture() instanceof IMsaaTexture msaa && msaa.combatant$isMsaa()
                ? Math.max(1, msaa.combatant$getSamples()) : 1;
    }

    public void resetPingPong() {
        usePingAsSource = true;
    }

    public void advancePingPong() {
        usePingAsSource = !usePingAsSource;
    }

    public @Nullable GpuTextureView currentSource() {
        return usePingAsSource ? pingView : pongView;
    }

    public @Nullable GpuTextureView currentDestination() {
        return usePingAsSource ? pongView : pingView;
    }

    public @Nullable RhiStorageImage currentSourceStorage() {
        if (!storageMode) return null;
        return usePingAsSource ? pingStorage : pongStorage;
    }

    public @Nullable RhiStorageImage currentDestinationStorage() {
        if (!storageMode) return null;
        return usePingAsSource ? pongStorage : pingStorage;
    }

    public @Nullable GpuTextureView finalColor() {
        return currentSource();
    }

    public @Nullable GpuTextureView mainColor() {
        return mainFramebuffer != null ? mainFramebuffer.getColorTextureView() : null;
    }

    public @Nullable PostProcessContext context() {
        return context;
    }

    private void clearFrameState() {
        mainFramebuffer = null;
        context = null;
    }

    private void ensurePingPong(int w, int h, CombatantRhi rhi, boolean preferStorageTargets, GpuFormat colorFormat) {
        if (storageOwner != null && storageOwner != rhi) closeStoragePingPong();
        long now = System.nanoTime();
        if (preferStorageTargets && PostProcessExecutionPolicy.useCompute(rhi)
                && tryStoragePingPong(w, h, rhi, colorFormat)) {
            storageLastUsedNanos = now;
            return;
        }

        // The graph runs once per phase and consecutive runs can disagree on storage preference (a compute
        // pass is active in one phase only). Destroying and re-creating two full-resolution textures on
        // every disagreement showed up as glDeleteTextures stalls every frame, so the storage pair is kept
        // alive while this run uses framebuffers and only released after it has gone unused for a while.
        storageMode = false;
        if ((pingStorage != null || pongStorage != null) && now - storageLastUsedNanos > STORAGE_IDLE_RELEASE_NANOS) {
            closeStoragePingPong();
        }
        ping = colorFormat == GpuFormat.RGBA16_FLOAT
                ? CombatantRenderSystem.resources().frameTransientHdr("postprocess-ping", w, h, false, "PostProcessGraph")
                : CombatantRenderSystem.resources().persistentFramebuffer(
                "combatant-postprocess-graph-ping", w, h, false, colorFormat, "PostProcessGraph");
        pong = colorFormat == GpuFormat.RGBA16_FLOAT
                ? CombatantRenderSystem.resources().frameTransientHdr("postprocess-pong", w, h, false, "PostProcessGraph")
                : CombatantRenderSystem.resources().persistentFramebuffer(
                "combatant-postprocess-graph-pong", w, h, false, colorFormat, "PostProcessGraph");
        pingView = ping != null ? ping.getColorTextureView() : null;
        pongView = pong != null ? pong.getColorTextureView() : null;
    }

    /** Attempts the selected compute transport, independently of raster allocation. */
    boolean tryStoragePingPong(int w, int h, CombatantRhi rhi, GpuFormat colorFormat) {
        if (failedStorageOwner != rhi) {
            failedStorageExtents.clear();
            failedStorageOwner = rhi;
        }
        FailedExtent failed = failedStorageExtents.get(colorFormat);
        if (failed != null && failed.width() == w && failed.height() == h) return false;
        // Retry only when the request actually changes; retain independent format failures.
        failedStorageExtents.remove(colorFormat);
        try {
            ensureStoragePingPong(w, h, rhi, colorFormat);
            GpuTextureView nextPing = pingStorage != null ? pingStorage.view() : null;
            GpuTextureView nextPong = pongStorage != null ? pongStorage.view() : null;
            if (!live(nextPing) || !live(nextPong) || nextPing.texture() == nextPong.texture()) {
                throw new IllegalStateException("Storage ping-pong did not produce two distinct live views");
            }
            pingView = nextPing;
            pongView = nextPong;
            storageMode = true;
            return true;
        } catch (Throwable failure) {
            closeStoragePingPong();
            pingView = pongView = null;
            boolean transientOwner = PostProcessExecutionPolicy.isTransientBackendResourceMismatch(failure);
            if (!transientOwner) failedStorageExtents.put(colorFormat, new FailedExtent(w, h));
            DebugLog.warnOnce("postprocess-storage-targets-" + rhi.getClass().getName() + "-" + colorFormat
                            + (transientOwner ? "-ownership" : "-allocation"),
                    "Post-process storage unavailable for {} {}x{} ({}); using raster: {}",
                    colorFormat, w, h, transientOwner ? "retry next invocation" : "retry on request change",
                    failure.toString());
            return false;
        }
    }

    private static boolean live(@Nullable GpuTextureView view) {
        return view != null && !view.isClosed() && !view.texture().isClosed();
    }

    private void ensureStoragePingPong(int w, int h, CombatantRhi rhi, GpuFormat colorFormat) {
        boolean ownerChanged = storageOwner != rhi;
        boolean sizeChanged = pingStorage == null || pongStorage == null
                || pingStorage.descriptor().width() != w || pingStorage.descriptor().height() != h
                || pongStorage.descriptor().width() != w || pongStorage.descriptor().height() != h
                || pingStorage.descriptor().format() != colorFormat
                || pongStorage.descriptor().format() != colorFormat;
        if (!ownerChanged && !sizeChanged) return;

        closeStoragePingPong();
        storageOwner = rhi;
        pingStorage = rhi.advancedShaders().createStorageImage(new StorageImageDescriptor(
                "combatant-postprocess-graph-ping-storage", w, h, colorFormat,
                StorageAccess.READ_WRITE, true, true));
        try {
            pongStorage = rhi.advancedShaders().createStorageImage(new StorageImageDescriptor(
                    "combatant-postprocess-graph-pong-storage", w, h, colorFormat,
                    StorageAccess.READ_WRITE, true, true));
        } catch (Throwable t) {
            closeStoragePingPong();
            throw t;
        }
    }

    public void releaseUnusedHdr() {
        if (!combatant.client.render.engine.hdr.HdrScene.active()
                && pingStorage != null && pingStorage.descriptor().format() == GpuFormat.RGBA16_FLOAT
                && System.nanoTime() - storageLastUsedNanos > STORAGE_IDLE_RELEASE_NANOS) {
            closeStoragePingPong();
            pingView = pongView = null;
            clearFrameState();
        }
    }

    private void closeStoragePingPong() {
        if (pingStorage != null) {
            try { pingStorage.close(); } catch (Throwable ignored) { }
            pingStorage = null;
        }
        if (pongStorage != null) {
            try { pongStorage.close(); } catch (Throwable ignored) { }
            pongStorage = null;
        }
        storageOwner = null;
        storageMode = false;
    }


    public void releaseBackendResources(CombatantRhi owner) {
        if (owner == null || failedStorageOwner == owner) {
            failedStorageExtents.clear();
            failedStorageOwner = null;
        }
        if (storageOwner == null || owner == null || storageOwner == owner) {
            closeStoragePingPong();
            storageMode = false;
            pingView = ping != null ? ping.getColorTextureView() : null;
            pongView = pong != null ? pong.getColorTextureView() : null;
        }
    }

    @Override
    public void close() {
        closeStoragePingPong();
        failedStorageExtents.clear();
        failedStorageOwner = null;
        ping = null;
        pong = null;
        pingView = null;
        pongView = null;
        clearFrameState();
    }
}
