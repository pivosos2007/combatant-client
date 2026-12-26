/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.FrameGraphPhysicalResource;
import combatant.client.render.engine.rhi.resource.FrameGraphPhysicalResourceAllocator;
import combatant.client.render.engine.rhi.resource.FrameGraphPhysicalResourcePool;
import combatant.client.render.engine.rhi.resource.RhiFrameGraphPhysicalResourceAllocator;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.RhiStorageVolume;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * Combatant frame graph front-end and physical lifetime owner.
 *
 * <p>Logical resource identity remains stable while the compiler selects reusable physical
 * allocations. Passes execute in registration/phase order; there is no reordering or command
 * replay. {@link #compileFrame()} and execution with declared resources compile the full
 * enabled frame so transient lifetimes and aliases can span phases; a phase execution only
 * invokes its own phase nodes. Compilations are cached by the registration revision, declaration
 * revision and enabled-node sequence; predicates are still sampled on every request so changes to
 * their result invalidate the cache. A successful compilation also precomputes the per-pass
 * barrier, alias-retirement and read/write schedules once, so execution does not rescan or re-sort
 * the whole graph per pass. Physical entries are materialized once per participating phase
 * execution from the current plan, and a changed plan invalidates logical validity when a key
 * moves to a different entry. Transient reads are validated before each pass callback, dependency
 * and alias reuse hazards lower to backend barriers through the active RHI, and writes become
 * valid after the callback returns normally. Callback failure aborts later nodes without marking
 * their writes. External resources are caller-owned and receive no allocation or validity
 * tracking. Physical allocations remain owned by the pool scope until {@link #clear()},
 * {@link #close()} or a backend change releases that scope; this graph does not itself wait for
 * GPU completion.</p>
 */
public final class CombatantFrameGraph implements AutoCloseable {
    private final PassScheduler scheduler = new PassScheduler();
    private final FrameGraphResourceRegistry resources = new FrameGraphResourceRegistry();
    private final EnumMap<RenderPhase, CompilationCache> phaseCompilations = new EnumMap<>(RenderPhase.class);
    private CompilationCache frameCompilation;
    private CombatantRhi physicalOwner;
    private FrameGraphPhysicalResourceAllocator physicalAllocator;

    public void add(RenderPhase phase, Consumer<RenderFrameContext> handler) {
        add(phase, phase == null ? "unnamed" : phase.name().toLowerCase(), handler);
    }

    public void add(RenderPhase phase, String label, Consumer<RenderFrameContext> handler) {
        if (handler == null) return;
        scheduler.add(new RenderPassNode(phase, label, handler));
    }

    public void add(FrameGraphPassContract contract, Consumer<RenderFrameContext> handler) {
        if (contract == null || handler == null) return;
        scheduler.add(new RenderPassNode(contract, handler));
    }

    /** A disabled node is removed before dependency/lifetime planning, not skipped after allocation. */
    public void add(FrameGraphPassContract contract,
                    BooleanSupplier enabled,
                    Consumer<RenderFrameContext> handler) {
        if (contract == null || handler == null) return;
        scheduler.add(new RenderPassNode(contract, enabled, handler));
    }

    public void declare(FrameGraphResourceKey resource, FrameGraphPhysicalResourceDescriptor descriptor) {
        resources.declare(resource, descriptor);
    }

    public void declareExternal(FrameGraphResourceKey resource) {
        resources.declareExternal(resource);
    }

    public CompiledFrameGraph compile(RenderPhase phase) {
        RenderPhase resolved = phase == null ? RenderPhase.NONE : phase;
        List<RenderPassNode> nodes = scheduler.enabledNodes(resolved);
        return compilationFor(false, resolved, nodes).graph;
    }

    /** Compiles the complete ordered frame so lifetimes and aliasing can span phase boundaries. */
    public CompiledFrameGraph compileFrame() {
        List<RenderPassNode> nodes = scheduler.enabledFrameNodes();
        return compilationFor(true, null, nodes).graph;
    }

    public FrameGraphPhysicalResource physicalResource(FrameGraphResourceKey resource) {
        CombatantRhi owner = physicalOwner;
        if (owner == null) return null;
        return owner.resources().frameGraphResources().resolve(this, resource);
    }

    public boolean isValid(FrameGraphResourceKey resource) {
        CombatantRhi owner = physicalOwner;
        return owner != null && owner.resources().frameGraphResources().valid(this, resource);
    }

    public String debugDump(RenderPhase phase) {
        return compile(phase).debugDump();
    }

    public String debugDumpFrame() {
        return compileFrame().debugDump();
    }

    /**
     * Executes enabled nodes of one phase inside the ambient Combatant frame context. The active
     * phase scope establishes/refreshes that context before callbacks; {@code baseContext} is only
     * a fallback when no ambient context survives scope entry. Declared-resource frames compile
     * the complete enabled frame for alias planning but invoke only nodes of {@code phase}.
     */
    public void execute(RenderPhase phase, RenderFrameContext baseContext) {
        RenderPhase resolvedPhase = phase == null ? RenderPhase.NONE : phase;
        boolean framePhysicalPlanning = !resources.isEmpty();
        CompilationCache compilation = cachedExecution(framePhysicalPlanning, resolvedPhase);
        if (compilation == null) {
            List<RenderPassNode> nodes = framePhysicalPlanning
                    ? scheduler.enabledFrameNodes()
                    : scheduler.enabledNodes(resolvedPhase);
            compilation = compilationFor(framePhysicalPlanning, resolvedPhase, nodes);
        }
        List<PhasePass> phasePasses = compilation.phasePasses.get(resolvedPhase);
        if (phasePasses == null || phasePasses.isEmpty()) return;

        CompiledFrameGraph compiled = compilation.graph;
        CombatantRhi rhi = CombatantRenderSystem.rhi();
        if (physicalOwner != null && physicalOwner != rhi) {
            try {
                physicalOwner.resources().frameGraphResources().releaseScope(this);
            } catch (RuntimeException ignored) {
                // The previous backend may already have completed teardown.
            }
            physicalOwner = null;
            physicalAllocator = null;
        }
        FrameGraphPhysicalResourcePool physicalPool = rhi.resources().frameGraphResources();
        boolean physicalPlanning = !compiled.physicalPlan().physicalAllocations().isEmpty();
        if (physicalPlanning) {
            if (physicalAllocator == null) physicalAllocator = new RhiFrameGraphPhysicalResourceAllocator(rhi);
            physicalPool.materialize(this, compiled.physicalPlan(), physicalAllocator);
            physicalOwner = rhi;
        }

        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(phase)) {
            RenderFrameContext ctx = CombatantRenderSystem.currentContext();
            if (ctx == null && baseContext != null) ctx = baseContext.withPhase(phase);
            if (ctx == null) return;
            for (PhasePass pass : phasePasses) {
                FrameGraphExecutionSchedule.PassSchedule passSchedule = physicalPlanning ? pass.schedule() : null;
                if (physicalPlanning) {
                    invalidateRetiredAliases(passSchedule, physicalPool);
                    validateReads(passSchedule, physicalPool);
                    lowerBarriers(passSchedule, physicalPool, rhi);
                }
                try (RenderPhaseScope nodeScope = CombatantRenderSystem.phase(phase)) {
                    pass.node().execute(CombatantRenderSystem.currentContext());
                }
                if (physicalPlanning) markWrites(passSchedule, physicalPool);
            }
        }
    }

    private @Nullable CompilationCache cachedExecution(boolean frameWide, RenderPhase phase) {
        CompilationCache cached = frameWide ? frameCompilation : phaseCompilations.get(phase);
        if (cached == null || cached.schedulerRevision != scheduler.version()) return null;
        if (cached.resourceRevision != resources.version()) return null;
        boolean matches = frameWide
                ? scheduler.matchesEnabledFrame(cached.nodes)
                : scheduler.matchesEnabledNodes(phase, cached.nodes);
        return matches ? cached : null;
    }

    public void clear() {
        scheduler.clear();
        resources.clear();
        phaseCompilations.clear();
        frameCompilation = null;
        releasePhysicalResources();
    }

    @Override
    public void close() {
        clear();
    }

    private CompilationCache compilationFor(boolean frameWide,
                                             RenderPhase phase,
                                             List<RenderPassNode> nodes) {
        long schedulerRevision = scheduler.version();
        CompilationCache cached = frameWide ? frameCompilation : phaseCompilations.get(phase);
        if (cached != null && cached.schedulerRevision == schedulerRevision && cached.nodes.equals(nodes)) {
            long currentResourceRevision = resources.version();
            if (cached.resourceRevision == currentResourceRevision) return cached;
        }

        long resourceRevision;
        Map<FrameGraphResourceKey, FrameGraphResourceDeclaration> declarations = null;
        synchronized (resources) {
            resourceRevision = resources.version();
            if (cached != null && cached.schedulerRevision == schedulerRevision
                    && cached.resourceRevision == resourceRevision && cached.nodes.equals(nodes)) {
                return cached;
            }
            if (!resources.isEmpty()) declarations = resources.snapshot();
        }

        CompiledFrameGraph graph = scheduler.compile(nodes, declarations);
        List<RenderPassNode> executionNodes = liveExecutionNodes(nodes, graph);
        FrameGraphExecutionSchedule schedule = FrameGraphExecutionSchedule.compile(graph);
        EnumMap<RenderPhase, List<PhasePass>> phasePasses = indexPhasePasses(executionNodes, schedule);
        CompilationCache next = new CompilationCache(
                schedulerRevision, resourceRevision, nodes, graph, phasePasses);
        if (frameWide) frameCompilation = next;
        else phaseCompilations.put(phase, next);
        return next;
    }

    static EnumMap<RenderPhase, List<PhasePass>> indexPhasePasses(List<RenderPassNode> executionNodes,
                                                                  FrameGraphExecutionSchedule schedule) {
        if (executionNodes == null || schedule == null || executionNodes.size() != schedule.passCount()) {
            throw new IllegalArgumentException("Execution nodes and schedule must align");
        }
        EnumMap<RenderPhase, List<PhasePass>> grouped = new EnumMap<>(RenderPhase.class);
        for (int index = 0; index < executionNodes.size(); index++) {
            RenderPassNode node = executionNodes.get(index);
            grouped.computeIfAbsent(node.phase(), ignored -> new ArrayList<>()).add(
                    new PhasePass(index, node, schedule.pass(index)));
        }
        EnumMap<RenderPhase, List<PhasePass>> result = new EnumMap<>(RenderPhase.class);
        for (Map.Entry<RenderPhase, List<PhasePass>> entry : grouped.entrySet()) {
            result.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return result;
    }

    private static List<RenderPassNode> liveExecutionNodes(List<RenderPassNode> nodes,
                                                           CompiledFrameGraph graph) {
        int liveCount = graph.orderedPasses().size();
        if (liveCount == nodes.size()) return nodes;
        if (liveCount == 0) return List.of();
        HashSet<String> liveLabels = new HashSet<>(liveCount);
        for (FrameGraphPassContract pass : graph.orderedPasses()) liveLabels.add(pass.label());
        ArrayList<RenderPassNode> live = new ArrayList<>(liveCount);
        for (RenderPassNode node : nodes) {
            if (liveLabels.contains(node.label())) live.add(node);
        }
        return List.copyOf(live);
    }

    private void invalidateRetiredAliases(FrameGraphExecutionSchedule.PassSchedule pass,
                                          FrameGraphPhysicalResourcePool pool) {
        for (FrameGraphResourceKey key : pass.retiredAliases()) {
            pool.invalidateLogical(this, key);
        }
    }

    private void validateReads(FrameGraphExecutionSchedule.PassSchedule pass,
                               FrameGraphPhysicalResourcePool pool) {
        for (FrameGraphResourceKey key : pass.transientReads()) {
            if (!pool.valid(this, key)) {
                throw new IllegalStateException("Enabled pass '" + pass.label() + "' would read transient resource '"
                        + key.name() + "' before its enabled producer completed");
            }
        }
    }

    private void markWrites(FrameGraphExecutionSchedule.PassSchedule pass,
                            FrameGraphPhysicalResourcePool pool) {
        for (FrameGraphResourceKey key : pass.writes()) {
            pool.markProduced(this, key);
        }
    }

    private void lowerBarriers(FrameGraphExecutionSchedule.PassSchedule pass,
                               FrameGraphPhysicalResourcePool pool,
                               CombatantRhi rhi) {
        ArrayList<BarrierKey> generic = null;
        for (FrameGraphExecutionSchedule.BarrierGroup group : pass.barrierGroups()) {
            ArrayList<RhiStorageBuffer> buffers = null;
            ArrayList<RhiStorageImage> images = null;
            ArrayList<RhiStorageVolume> volumes = null;
            boolean hasGeneric = false;
            for (FrameGraphResourceKey resource : group.resources()) {
                FrameGraphPhysicalResource physical = pool.resolve(this, resource);
                if (physical == null) continue;
                RhiStorageBuffer buffer = physical.storageBuffer();
                RhiStorageImage image = physical.storageImage();
                RhiStorageVolume volume = physical.storageVolume();
                if (buffer == null && image == null && volume == null) {
                    hasGeneric = true;
                    continue;
                }
                if (buffer != null) {
                    if (buffers == null) buffers = new ArrayList<>(1);
                    if (!buffers.contains(buffer)) buffers.add(buffer);
                }
                if (image != null) {
                    if (images == null) images = new ArrayList<>(1);
                    if (!images.contains(image)) images.add(image);
                }
                if (volume != null) {
                    if (volumes == null) volumes = new ArrayList<>(1);
                    if (!volumes.contains(volume)) volumes.add(volume);
                }
            }
            if (buffers != null || images != null || volumes != null) {
                rhi.advancedShaders().barrier(new RhiResourceBarrier(
                        group.sourceStage(), group.sourceAccess(),
                        group.destinationStage(), group.destinationAccess(),
                        buffers != null ? buffers : List.of(),
                        images != null ? images : List.of(),
                        volumes != null ? volumes : List.of()));
            }
            if (hasGeneric) {
                if (generic == null) generic = new ArrayList<>();
                generic.add(new BarrierKey(group.sourceStage(), group.sourceAccess(),
                        group.destinationStage(), group.destinationAccess()));
            }
        }
        if (generic != null) {
            for (BarrierKey key : generic) {
                rhi.advancedShaders().barrier(new RhiResourceBarrier(
                        key.sourceStage, key.sourceAccess,
                        key.destinationStage, key.destinationAccess,
                        List.of(), List.of(), List.of()));
            }
        }
    }

    private void releasePhysicalResources() {
        CombatantRhi owner = physicalOwner;
        physicalOwner = null;
        physicalAllocator = null;
        if (owner == null) return;
        try {
            owner.resources().frameGraphResources().releaseScope(this);
        } catch (RuntimeException ignored) {
            // Device teardown may already have drained this scope; the RHI remains the lifetime owner.
        }
    }

    private static final class CompilationCache {
        final long schedulerRevision;
        final long resourceRevision;
        final List<RenderPassNode> nodes;
        final CompiledFrameGraph graph;
        final EnumMap<RenderPhase, List<PhasePass>> phasePasses;

        CompilationCache(long schedulerRevision,
                         long resourceRevision,
                         List<RenderPassNode> nodes,
                         CompiledFrameGraph graph,
                         EnumMap<RenderPhase, List<PhasePass>> phasePasses) {
            this.schedulerRevision = schedulerRevision;
            this.resourceRevision = resourceRevision;
            this.nodes = nodes;
            this.graph = graph;
            this.phasePasses = phasePasses;
        }
    }

    record PhasePass(int scheduleIndex, RenderPassNode node,
                     FrameGraphExecutionSchedule.PassSchedule schedule) { }

    private record BarrierKey(RhiResourceBarrier.Stage sourceStage,
                              RhiResourceBarrier.Access sourceAccess,
                              RhiResourceBarrier.Stage destinationStage,
                              RhiResourceBarrier.Access destinationAccess) {
    }
}
