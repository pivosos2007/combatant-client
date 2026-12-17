/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.shader.PatchDrawCommand;
import java.util.List;
import java.util.function.Consumer;

/** Executes compiled UI passes. */
public final class UiPassExecutor {
    private UiBatchPlan lastPlan = UiBatchPlan.EMPTY;

    public UiBatchPlan execute(UiBatchPlan plan, RenderFrameContext context, CombatantRhi rhi) {
        UiBatchPlan compiled = plan != null ? plan : UiBatchPlan.EMPTY;
        List<UiBatchPlan.Pass> passes = compiled.claimPasses();
        int submittedRhiCommands = 0;
        int nextUnsubmitted = 0;
        long drawsBefore = rhi != null ? rhi.stats().drawCalls() : 0L;
        try {
            if (rhi != null) {
                for (int i = 0; i < passes.size(); i++) {
                    UiBatchPlan.Pass pass = passes.get(i);
                    if (pass.targetAcquisition() == UiBatchPlan.TargetAcquisition.EAGER) {
                        for (var target : pass.transientTargets()) {
                            rhi.resources().frameTransient(target);
                        }
                    }
                    if (!pass.drawCommands().isEmpty()) {
                        invalidateCapturedWrites(pass.drawCommands());
                        submittedRhiCommands = saturatingAdd(submittedRhiCommands, pass.drawCommands().size());
                        // Both backends own the handles from the moment submission begins.
                        nextUnsubmitted = i + 1;
                        rhi.drawMeshes(pass.drawCommands());
                    }
                    nextUnsubmitted = i + 1;
                    pass.executeWork(context, rhi);
                }
            }
        } finally {
            try {
                for (int i = nextUnsubmitted; i < passes.size(); i++) {
                    for (var command : passes.get(i).drawCommands()) {
                        if (command != null && command.mesh() != null) command.mesh().close();
                    }
                }
            } finally {
                long backendDraws = rhi != null ? Math.max(0L, rhi.stats().drawCalls() - drawsBefore) : 0L;
                compiled.completeExecution(submittedRhiCommands, saturatingInt(backendDraws));
                lastPlan = compiled;
            }
        }
        return lastPlan;
    }

    /** Advance every written capture domain once before a submission can modify it. */
    static void invalidateCapturedWrites(List<? extends RhiGraphicsCommand> commands) {
        int seen = 0;
        for (int i = 0; i < commands.size(); i++) {
            RhiGraphicsCommand command = commands.get(i);
            if (command instanceof RhiDrawCommand ordinary) {
                for (int slot = 0; slot < ordinary.colorAttachments.size(); slot++) {
                    seen = invalidateCapturedWrite(ordinary.colorAttachments.get(slot).view(), seen);
                }
            } else if (command instanceof PatchDrawCommand nativeDraw) {
                for (int slot = 0; slot < nativeDraw.colorAttachments().size(); slot++) {
                    seen = invalidateCapturedWrite(nativeDraw.colorAttachments().get(slot), seen);
                }
            } else if (command != null) {
                // Unknown command kinds do not prove which attachment contents remain valid.
                UiSceneResources.invalidateCaptures();
            }
        }
    }

    /** Single-target immediate path, without allocating a command list. */
    static void invalidateCapturedWrite(GpuTextureView target) {
        invalidateCapturedWrite(target, 0);
    }

    private static int invalidateCapturedWrite(GpuTextureView target, int seen) {
        if (target == null) return seen;
        UiSceneResources.invalidateCaptureWrite(target);
        if (UiBlurResources.isCapturedWorldSource(target)) {
            seen = invalidateCaptureDomain(seen, UiEffectTargets.Domain.CAPTURED_WORLD,
                    UiBlurResources::advanceBlurRevision);
        }
        if (UiBlurResources.isUiUnderlaySource(target)) {
            seen = invalidateCaptureDomain(seen, UiEffectTargets.Domain.UI_UNDERLAY,
                    UiBlurResources::advanceBlurRevision);
        }
        if (UiBlurResources.isCurrentTargetSnapshotSource(target)) {
            seen = invalidateCaptureDomain(seen, UiEffectTargets.Domain.CURRENT_TARGET,
                    UiBlurResources::advanceBlurRevision);
        }
        return seen;
    }

    /** Pure submission-local deduplication; unrelated surface blur is not a capture write. */
    static int invalidateCaptureDomain(int seen, UiEffectTargets.Domain domain,
                                       Consumer<UiEffectTargets.Domain> invalidate) {
        if (domain == null || domain == UiEffectTargets.Domain.SURFACE) return seen;
        int bit = 1 << domain.ordinal();
        if ((seen & bit) == 0) invalidate.accept(domain);
        return seen | bit;
    }

    public UiBatchPlan lastPlan() {
        return lastPlan;
    }

    private static int saturatingInt(long value) {
        return value >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(0L, value);
    }

    private static int saturatingAdd(int current, int delta) {
        if (delta <= 0) return current;
        long sum = (long) current + delta;
        return sum >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) sum;
    }
}
