/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;

import java.util.List;

/**
 * Single-use executable UI plan. Execution detaches the work stream before invoking callbacks;
 * diagnostics retain only counts, never frame-local resources or executable callbacks.
 */
public final class UiBatchPlan {
    public static final UiBatchPlan EMPTY = new UiBatchPlan(
            List.of(), 0, 0, 0, 0, 0, 0, 0, 0, 0
    );

    @FunctionalInterface
    public interface Work {
        void execute(RenderFrameContext context, CombatantRhi rhi);
    }

    /** Eager targets are ready before direct submission; on-demand targets are declarations
     * for callback-owned effects, whose actual resource needs are resolved during execution.
     */
    public enum TargetAcquisition {
        EAGER,
        ON_DEMAND
    }

    /** Primary commands precede secondary-target replays; replayStart is their boundary. */
    public record Pass(String label,
                       int orderedBatchCount,
                       List<? extends RhiGraphicsCommand> drawCommands,
                       List<TransientTargetDescriptor> transientTargets,
                       TargetAcquisition targetAcquisition,
                       int replayStart,
                       Work work) {
        public Pass(String label, int orderedBatchCount, Work work) {
            this(label, orderedBatchCount, List.of(), List.of(), work);
        }

        public Pass(String label,
                    int orderedBatchCount,
                    List<? extends RhiGraphicsCommand> drawCommands,
                    Work work) {
            this(label, orderedBatchCount, drawCommands, List.of(), work);
        }

        public Pass(String label,
                    int orderedBatchCount,
                    List<? extends RhiGraphicsCommand> drawCommands,
                    List<TransientTargetDescriptor> transientTargets,
                    Work work) {
            this(label, orderedBatchCount, drawCommands, transientTargets, TargetAcquisition.EAGER, work);
        }

        public Pass(String label, int orderedBatchCount,
                    List<? extends RhiGraphicsCommand> drawCommands,
                    List<TransientTargetDescriptor> transientTargets,
                    TargetAcquisition targetAcquisition, Work work) {
            this(label, orderedBatchCount, drawCommands, transientTargets, targetAcquisition,
                    drawCommands == null ? 0 : drawCommands.size(), work);
        }

        public Pass {
            label = label != null && !label.isBlank() ? label : "ui";
            orderedBatchCount = Math.max(0, orderedBatchCount);
            drawCommands = drawCommands == null || drawCommands.isEmpty() ? List.of() : List.copyOf(drawCommands);
            transientTargets = transientTargets == null || transientTargets.isEmpty()
                    ? List.of()
                    : List.copyOf(transientTargets);
            if (replayStart < 0 || replayStart > drawCommands.size()) {
                throw new IllegalArgumentException("Invalid replay boundary");
            }
            if (targetAcquisition == null) throw new IllegalArgumentException("targetAcquisition");
            if (targetAcquisition == TargetAcquisition.ON_DEMAND && !drawCommands.isEmpty()) {
                throw new IllegalArgumentException("On-demand targets require callback-owned execution");
            }
            if (work == null) throw new IllegalArgumentException("work");
        }

        boolean canCoalesceDirect() {
            return targetAcquisition == TargetAcquisition.EAGER && "Ui.RhiDrawSequence".equals(label);
        }

        void executeWork(RenderFrameContext context, CombatantRhi rhi) {
            work.execute(context, rhi);
        }
    }

    private List<Pass> passes;
    private final int compiledPassCount;
    private boolean consumed;
    private final int commandCount;
    private final int shapeCount;
    private final int pathCount;
    private final int textureCount;
    private final int itemCount;
    private final int effectCount;
    private final int orderedBatchCount;
    private int rhiDrawCommandCount;
    private int backendDrawCallCount;

    public UiBatchPlan(List<Pass> passes,
                       int commandCount,
                       int shapeCount,
                       int pathCount,
                       int textureCount,
                       int itemCount,
                       int effectCount,
                       int orderedBatchCount,
                       int rhiDrawCommandCount,
                       int backendDrawCallCount) {
        this.passes = passes == null || passes.isEmpty() ? List.of() : List.copyOf(passes);
        this.compiledPassCount = this.passes.size();
        this.commandCount = Math.max(0, commandCount);
        this.shapeCount = Math.max(0, shapeCount);
        this.pathCount = Math.max(0, pathCount);
        this.textureCount = Math.max(0, textureCount);
        this.itemCount = Math.max(0, itemCount);
        this.effectCount = Math.max(0, effectCount);
        this.orderedBatchCount = Math.max(0, orderedBatchCount);
        this.rhiDrawCommandCount = Math.max(0, rhiDrawCommandCount);
        this.backendDrawCallCount = Math.max(0, backendDrawCallCount);
    }

    /** Pending work only; empty once execution has claimed this plan. */
    public List<Pass> passes() {
        return passes;
    }

    public int commandCount() {
        return commandCount;
    }

    public int shapeCount() {
        return shapeCount;
    }

    public int pathCount() {
        return pathCount;
    }

    public int textureCount() {
        return textureCount;
    }

    public int itemCount() {
        return itemCount;
    }

    public int effectCount() {
        return effectCount;
    }

    public int compiledPassCount() {
        return compiledPassCount;
    }

    public int orderedBatchCount() {
        return orderedBatchCount;
    }

    
    public int batchCount() {
        return orderedBatchCount;
    }

    public int rhiDrawCommandCount() {
        return rhiDrawCommandCount;
    }

    public int backendDrawCallCount() {
        return backendDrawCallCount;
    }

    List<Pass> claimPasses() {
        if (this == EMPTY) return List.of();
        if (consumed) throw new IllegalStateException("UI plan already consumed");
        consumed = true;
        List<Pass> work = passes;
        passes = List.of();
        return work;
    }

    void completeExecution(int rhiDrawCommands, int backendDrawCalls) {
        if (this == EMPTY) return;
        rhiDrawCommandCount = Math.max(0, rhiDrawCommands);
        backendDrawCallCount = Math.max(0, backendDrawCalls);
    }
}
