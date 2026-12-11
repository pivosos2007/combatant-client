/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.shader.PatchDrawCommand;
import java.util.List;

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

    private static void invalidateCapturedWrites(List<? extends RhiGraphicsCommand> commands) {
        for (int i = 0; i < commands.size(); i++) {
            RhiGraphicsCommand command = commands.get(i);
            if ((command instanceof RhiDrawCommand ordinary
                    && UiBlurResources.isCapturedWorldSource(ordinary.colorAttachment))
                    || (command instanceof PatchDrawCommand nativeDraw
                    && UiBlurResources.isCapturedWorldSource(nativeDraw.colorAttachment()))) {
                UiBlurResources.backdropContributionsSubmitted();
                return;
            }
        }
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
