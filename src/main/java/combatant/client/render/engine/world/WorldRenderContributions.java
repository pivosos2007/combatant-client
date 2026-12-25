/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import combatant.client.render.engine.core.RenderParticipant;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.ItemBatchRenderer;
import combatant.client.render.helpers.PlacementPreviewRenderer;
import combatant.client.render.helpers.PlayerPoseCapture;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.RuntimeGate;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

import java.util.LinkedHashMap;
import java.util.Map;

/** World geometry submission and resource demand. Owners are attached and closed on the client/render lane. */
public final class WorldRenderContributions {
    public interface Participant extends RenderParticipant { }

    public interface Contributor extends Participant {
        void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta);
    }

    public interface PlayerPoseDemand extends Participant {
        boolean requiresPlayerPose();
    }

    /** Geometry integrated into the terrain transparency composition. */
    public interface TerrainIntegrated extends Contributor { }

    /** Artwork composited over the processed scene, before the first-person hand. */
    public interface PostEffectOverlay extends Contributor { }

    /** Camera-facing presentation submitted after ordinary world geometry. */
    public interface Billboard extends Contributor { }

    /** Submits world-space effects; depth inputs are resolved by the post-process graph. */
    public interface PostEffects extends Participant {
        void prepareWorldEffects(float tickDelta);
    }

    /** Requests the separate entities-without-terrain depth attachment, not scene depth. */
    public interface EntityOnlyDepthDemand extends Participant {
        boolean requiresEntityOnlyDepthCapture();
    }

    /** Supplies invisible-player overlay presentation parameters from their owner. */
    public interface InvisiblePlayerVisualProvider extends Participant {
        float invisiblePlayerAlpha01();

        int invisiblePlayerTintArgb();
    }

    /** Contributes private geometry to the entity-only depth capture pass. */
    public interface EntityDepthCaptureParticipant extends Participant {
        void beginEntityDepthCapture(RenderTarget target);

        void finishEntityDepthCapture(RenderTarget target, Matrix4f view, Matrix4f projection);

        void abortEntityDepthCapture();
    }

    /** Immutable per-query invisible-player presentation decision; alpha zero disables it. */
    public record InvisiblePlayerVisualState(float alpha01, int tintArgb) {
        public static final InvisiblePlayerVisualState NONE = new InvisiblePlayerVisualState(0.0f, 0x00FFFFFF);

        public InvisiblePlayerVisualState {
            alpha01 = Float.isFinite(alpha01) ? Math.max(0.0f, Math.min(1.0f, alpha01)) : 0.0f;
        }

        public boolean active() {
            return alpha01 > 0.0f;
        }

        public boolean translucent() {
            return alpha01 > 0.0f && alpha01 < 1.0f;
        }
    }

    private record Entry(OwnerScope owner, Participant participant) { }

    private static final Map<OwnerScope, Entry> ENTRIES = new LinkedHashMap<>();
    private static Entry[] terrain = new Entry[0];
    private static Entry[] geometry = new Entry[0];
    private static Entry[] overlays = new Entry[0];
    private static Entry[] billboards = new Entry[0];
    private static Entry[] poseDemand = new Entry[0];
    private static Entry[] postEffects = new Entry[0];
    private static Entry[] entityOnlyDepth = new Entry[0];
    private static Entry[] invisiblePlayerVisuals = new Entry[0];
    private static Entry[] entityDepthCaptures = new Entry[0];

    private WorldRenderContributions() { }

    public static void register(OwnerScope owner, Participant participant) {
        owner.requireOpen();
        if (ENTRIES.containsKey(owner)) throw new IllegalStateException("Duplicate world contribution: " + owner.type().getName());
        if ((participant instanceof Billboard ? 1 : 0)
                + (participant instanceof TerrainIntegrated ? 1 : 0)
                + (participant instanceof PostEffectOverlay ? 1 : 0) > 1) {
            throw new IllegalArgumentException("Conflicting world composition roles: " + owner.type().getName());
        }
        Entry entry = new Entry(owner, participant);
        owner.own(() -> unregister(entry));
        ENTRIES.put(owner, entry);
        rebuild();
    }

    private static void unregister(Entry entry) {
        if (ENTRIES.remove(entry.owner(), entry)) {
            rebuild();
            if (ENTRIES.isEmpty()) PlayerPoseCapture.clear();
        }
    }

    private static void rebuild() {
        terrain = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof TerrainIntegrated)
                .toArray(Entry[]::new);
        overlays = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof PostEffectOverlay)
                .toArray(Entry[]::new);
        geometry = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof Contributor
                        && !(entry.participant() instanceof Billboard)
                        && !(entry.participant() instanceof TerrainIntegrated)
                        && !(entry.participant() instanceof PostEffectOverlay))
                .toArray(Entry[]::new);
        billboards = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof Billboard)
                .toArray(Entry[]::new);
        poseDemand = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof PlayerPoseDemand)
                .toArray(Entry[]::new);
        postEffects = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof PostEffects)
                .toArray(Entry[]::new);
        entityOnlyDepth = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof EntityOnlyDepthDemand)
                .toArray(Entry[]::new);
        invisiblePlayerVisuals = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof InvisiblePlayerVisualProvider)
                .toArray(Entry[]::new);
        entityDepthCaptures = ENTRIES.values().stream()
                .filter(entry -> entry.participant() instanceof EntityDepthCaptureParticipant)
                .toArray(Entry[]::new);
    }

    /**
     * Resolves the active invisible-player overlay state from its owning participant. Returns
     * {@link InvisiblePlayerVisualState#NONE} when the owning module is absent, inactive, disabled
     * by alpha zero, or fails without hiding other participants.
     */
    public static InvisiblePlayerVisualState invisiblePlayerVisualState() {
        for (Entry entry : invisiblePlayerVisuals) {
            if (!entry.owner().isActive()) continue;
            try {
                InvisiblePlayerVisualProvider provider = (InvisiblePlayerVisualProvider) entry.participant();
                float alpha = provider.invisiblePlayerAlpha01();
                if (Float.isFinite(alpha) && alpha > 0.0f) {
                    return new InvisiblePlayerVisualState(alpha, provider.invisiblePlayerTintArgb());
                }
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("invisible player visuals", failure);
            }
        }
        return InvisiblePlayerVisualState.NONE;
    }

    /** Notifies active entity-only depth participants before private vanilla submission. */
    public static void beginEntityDepthCapture(RenderTarget target) {
        if (target == null) return;
        for (Entry entry : entityDepthCaptures) {
            if (!entry.owner().isActive()) continue;
            try {
                ((EntityDepthCaptureParticipant) entry.participant()).beginEntityDepthCapture(target);
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("entity depth capture begin", failure);
            }
        }
    }

    /** Flushes active entity-only depth participants after private vanilla submission. */
    public static void finishEntityDepthCapture(RenderTarget target, Matrix4f view, Matrix4f projection) {
        if (target == null) return;
        for (Entry entry : entityDepthCaptures) {
            if (!entry.owner().isActive()) continue;
            try {
                ((EntityDepthCaptureParticipant) entry.participant()).finishEntityDepthCapture(target, view, projection);
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("entity depth capture finish", failure);
            }
        }
    }

    /** Aborts active entity-only depth participants after a failed private submission. */
    public static void abortEntityDepthCapture() {
        for (Entry entry : entityDepthCaptures) {
            if (!entry.owner().isActive()) continue;
            try {
                ((EntityDepthCaptureParticipant) entry.participant()).abortEntityDepthCapture();
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("entity depth capture abort", failure);
            }
        }
    }

    public static boolean requiresPlayerPose() {
        RenderSystem.assertOnRenderThread();
        if (!RuntimeGate.canRunRender()) return false;
        for (Entry entry : poseDemand) {
            if (!entry.owner().isActive()) continue;
            try {
                if (((PlayerPoseDemand) entry.participant()).requiresPlayerPose()) return true;
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("player pose demand", failure);
            }
        }
        return false;
    }

    public static void prepareWorldEffects(float tickDelta) {
        if (!RuntimeGate.canRunRender()) return;
        RenderSystem.assertOnRenderThread();
        for (Entry entry : postEffects) {
            if (!entry.owner().isActive()) continue;
            try {
                ((PostEffects) entry.participant()).prepareWorldEffects(tickDelta);
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("world post effects", failure);
            }
        }
    }

    public static boolean requiresEntityOnlyDepthCapture() {
        if (!RuntimeGate.canRunRender()) return false;
        RenderSystem.assertOnRenderThread();
        for (Entry entry : entityOnlyDepth) {
            if (!entry.owner().isActive()) continue;
            try {
                if (((EntityOnlyDepthDemand) entry.participant()).requiresEntityOnlyDepthCapture()) return true;
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("entity-only depth demand", failure);
            }
        }
        return false;
    }

    public static void render(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!RuntimeGate.canRunRender()) return;
        RenderSystem.assertOnRenderThread();
        try {
            render(geometry, renderer, depthRenderer, tickDelta);
            PlacementPreviewRenderer.renderConfirmed(renderer, Minecraft.getInstance().level);
        } finally {
            ItemBatchRenderer.finishWorldItemFrame();
        }
    }

    public static void renderTerrain(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        renderGroup(terrain, renderer, depthRenderer, tickDelta);
    }

    public static void renderOverlays(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        renderGroup(overlays, renderer, depthRenderer, tickDelta);
    }

    public static void renderBillboards(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        renderGroup(billboards, renderer, depthRenderer, tickDelta);
    }

    private static void renderGroup(Entry[] entries, Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!RuntimeGate.canRunRender()) return;
        RenderSystem.assertOnRenderThread();
        try {
            render(entries, renderer, depthRenderer, tickDelta);
        } finally {
            ItemBatchRenderer.finishWorldItemFrame();
        }
    }

    private static void render(Entry[] entries, Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        for (Entry entry : entries) {
            if (!entry.owner().isActive()) continue;
            try {
                ((Contributor) entry.participant()).renderWorld(renderer, depthRenderer, tickDelta);
            } catch (RuntimeException failure) {
                entry.owner().reportFailure("world geometry", failure);
            }
        }
    }
}
