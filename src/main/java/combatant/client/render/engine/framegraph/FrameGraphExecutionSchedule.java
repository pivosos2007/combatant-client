/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/**
 * Derived per-pass execution metadata for one compiled graph. Barrier groups, alias retirement
 * and logical read/write sets are computed once from the immutable dependency and physical plans
 * so executing a pass does not scan the whole graph or sort alias intervals again.
 */
public final class FrameGraphExecutionSchedule {
    private final List<PassSchedule> passes;

    private FrameGraphExecutionSchedule(List<PassSchedule> passes) {
        this.passes = List.copyOf(passes);
    }

    public static FrameGraphExecutionSchedule compile(CompiledFrameGraph graph) {
        Objects.requireNonNull(graph, "graph");
        List<FrameGraphPassContract> contracts = graph.orderedPasses();
        int passCount = contracts.size();
        ArrayList<ArrayList<FrameGraphResourceKey>> transientReads = new ArrayList<>(passCount);
        ArrayList<ArrayList<FrameGraphResourceKey>> writes = new ArrayList<>(passCount);
        ArrayList<ArrayList<FrameGraphResourceKey>> retiredAliases = new ArrayList<>(passCount);
        ArrayList<LinkedHashMap<BarrierKey, ArrayList<FrameGraphResourceKey>>> barriers =
                new ArrayList<>(passCount);
        for (int index = 0; index < passCount; index++) {
            FrameGraphPassContract pass = contracts.get(index);
            ArrayList<FrameGraphResourceKey> passReads = new ArrayList<>();
            ArrayList<FrameGraphResourceKey> passWrites = new ArrayList<>();
            for (FrameGraphResourceUse use : pass.resources()) {
                FrameGraphResourceKey resource = use.resource();
                if (use.access().reads() && resource.lifetime() == FrameGraphResourceLifetime.TRANSIENT) {
                    passReads.add(resource);
                }
                if (use.access().writes() && resource.lifetime() != FrameGraphResourceLifetime.EXTERNAL) {
                    passWrites.add(resource);
                }
            }
            transientReads.add(passReads);
            writes.add(passWrites);
            retiredAliases.add(new ArrayList<>());
            barriers.add(null);
        }

        for (CompiledFrameGraph.Dependency dependency : graph.dependencies()) {
            FrameGraphPassContract producer = contracts.get(dependency.producerIndex());
            FrameGraphPassContract consumer = contracts.get(dependency.consumerIndex());
            addBarrier(barriers, dependency.consumerIndex(), dependency.resource(),
                    stage(producer), access(access(producer, dependency.resource())),
                    stage(consumer), access(access(consumer, dependency.resource())));
        }

        for (FrameGraphPhysicalPlan.PhysicalAllocationPlan allocation
                : graph.physicalPlan().physicalAllocations()) {
            if (allocation.logicalResources().size() < 2) continue;
            ArrayList<FrameGraphPhysicalPlan.LogicalResourcePlan> aliases = new ArrayList<>();
            for (FrameGraphResourceKey key : allocation.logicalResources()) {
                FrameGraphPhysicalPlan.LogicalResourcePlan logical = graph.physicalPlan().logical(key);
                if (logical != null) aliases.add(logical);
            }
            aliases.sort(Comparator.comparingInt(FrameGraphPhysicalPlan.LogicalResourcePlan::firstUse));
            for (int index = 1; index < aliases.size(); index++) {
                FrameGraphPhysicalPlan.LogicalResourcePlan previous = aliases.get(index - 1);
                FrameGraphPhysicalPlan.LogicalResourcePlan current = aliases.get(index);
                int consumerIndex = current.firstUse();
                if (consumerIndex < 0 || consumerIndex >= passCount) continue;
                retiredAliases.get(consumerIndex).add(previous.resource());
                FrameGraphPassContract producer = contracts.get(previous.lastUse());
                FrameGraphPassContract consumer = contracts.get(consumerIndex);
                addBarrier(barriers, consumerIndex, current.resource(),
                        stage(producer), access(access(producer, previous.resource())),
                        stage(consumer), access(access(consumer, current.resource())));
            }
        }

        ArrayList<PassSchedule> passSchedules = new ArrayList<>(passCount);
        for (int index = 0; index < passCount; index++) {
            ArrayList<BarrierGroup> groups = new ArrayList<>();
            LinkedHashMap<BarrierKey, ArrayList<FrameGraphResourceKey>> grouped = barriers.get(index);
            if (grouped != null) {
                for (java.util.Map.Entry<BarrierKey, ArrayList<FrameGraphResourceKey>> entry : grouped.entrySet()) {
                    BarrierKey key = entry.getKey();
                    groups.add(new BarrierGroup(key.sourceStage, key.sourceAccess,
                            key.destinationStage, key.destinationAccess, entry.getValue()));
                }
            }
            passSchedules.add(new PassSchedule(
                    contracts.get(index).label(),
                    transientReads.get(index),
                    writes.get(index),
                    retiredAliases.get(index),
                    groups
            ));
        }
        return new FrameGraphExecutionSchedule(passSchedules);
    }

    public int passCount() {
        return passes.size();
    }

    public PassSchedule pass(int index) {
        return passes.get(index);
    }

    public List<PassSchedule> passes() {
        return passes;
    }

    public record PassSchedule(String label,
                               List<FrameGraphResourceKey> transientReads,
                               List<FrameGraphResourceKey> writes,
                               List<FrameGraphResourceKey> retiredAliases,
                               List<BarrierGroup> barrierGroups) {
        public PassSchedule {
            Objects.requireNonNull(label, "label");
            transientReads = transientReads == null ? List.of() : List.copyOf(transientReads);
            writes = writes == null ? List.of() : List.copyOf(writes);
            retiredAliases = retiredAliases == null ? List.of() : List.copyOf(retiredAliases);
            barrierGroups = barrierGroups == null ? List.of() : List.copyOf(barrierGroups);
        }
    }

    public record BarrierGroup(RhiResourceBarrier.Stage sourceStage,
                               RhiResourceBarrier.Access sourceAccess,
                               RhiResourceBarrier.Stage destinationStage,
                               RhiResourceBarrier.Access destinationAccess,
                               List<FrameGraphResourceKey> resources) {
        public BarrierGroup {
            if (sourceStage == null || sourceAccess == null
                    || destinationStage == null || destinationAccess == null) {
                throw new IllegalArgumentException("Barrier stage/access must be explicit");
            }
            resources = resources == null ? List.of() : List.copyOf(resources);
        }
    }

    private static void addBarrier(ArrayList<LinkedHashMap<BarrierKey, ArrayList<FrameGraphResourceKey>>> barriers,
                                   int consumerIndex,
                                   FrameGraphResourceKey resource,
                                   RhiResourceBarrier.Stage sourceStage,
                                   RhiResourceBarrier.Access sourceAccess,
                                   RhiResourceBarrier.Stage destinationStage,
                                   RhiResourceBarrier.Access destinationAccess) {
        if (consumerIndex < 0 || consumerIndex >= barriers.size()) return;
        LinkedHashMap<BarrierKey, ArrayList<FrameGraphResourceKey>> grouped = barriers.get(consumerIndex);
        if (grouped == null) {
            grouped = new LinkedHashMap<>();
            barriers.set(consumerIndex, grouped);
        }
        BarrierKey key = new BarrierKey(sourceStage, sourceAccess, destinationStage, destinationAccess);
        grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(resource);
    }

    private static FrameGraphAccess access(FrameGraphPassContract pass, FrameGraphResourceKey resource) {
        for (FrameGraphResourceUse use : pass.resources()) {
            if (use.resource().equals(resource)) return use.access();
        }
        throw new IllegalStateException("Pass '" + pass.label() + "' does not declare " + resource.name());
    }

    private static RhiResourceBarrier.Stage stage(FrameGraphPassContract pass) {
        return switch (pass.executionDomain()) {
            case GRAPHICS -> RhiResourceBarrier.Stage.GRAPHICS;
            case COMPUTE -> RhiResourceBarrier.Stage.COMPUTE;
            case TRANSFER -> RhiResourceBarrier.Stage.TRANSFER;
        };
    }

    private static RhiResourceBarrier.Access access(FrameGraphAccess access) {
        return switch (access) {
            case READ -> RhiResourceBarrier.Access.READ;
            case WRITE -> RhiResourceBarrier.Access.WRITE;
            case READ_WRITE -> RhiResourceBarrier.Access.READ_WRITE;
        };
    }

    private record BarrierKey(RhiResourceBarrier.Stage sourceStage,
                              RhiResourceBarrier.Access sourceAccess,
                              RhiResourceBarrier.Stage destinationStage,
                              RhiResourceBarrier.Access destinationAccess) {
    }
}
