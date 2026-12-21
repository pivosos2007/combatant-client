/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.core.RenderPhase;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Unsynchronized registration-order scheduler. Phase order is RenderPhase declaration order;
 * within a phase it is insertion order. Snapshots contain the original node references, not
 * copies of callback state. Enable predicates are evaluated by each enabled-snapshot request,
 * not cached across separate compilation or phase execution calls.
 */
public final class PassScheduler {
    private final EnumMap<RenderPhase, List<RenderPassNode>> nodes = new EnumMap<>(RenderPhase.class);

    /** Appends a node in its phase; null is ignored and labels are checked during compilation. */
    public void add(RenderPassNode node) {
        if (node == null) return;
        nodes.computeIfAbsent(node.phase(), ignored -> new ArrayList<>()).add(node);
    }

    /** Returns an immutable registration-order snapshot; null selects NONE. */
    public List<RenderPassNode> nodes(RenderPhase phase) {
        List<RenderPassNode> list = nodes.get(phase == null ? RenderPhase.NONE : phase);
        if (list == null || list.isEmpty()) return List.of();
        return List.copyOf(list);
    }


    /** Returns all registrations in phase order without evaluating enable predicates. */
    public List<RenderPassNode> allNodes() {
        ArrayList<RenderPassNode> result = new ArrayList<>();
        for (RenderPhase phase : RenderPhase.values()) {
            List<RenderPassNode> phaseNodes = nodes.get(phase);
            if (phaseNodes != null) result.addAll(phaseNodes);
        }
        return List.copyOf(result);
    }

    /** Samples each registered node once per call; preserves order and propagates predicate failures. */
    public List<RenderPassNode> enabledFrameNodes() {
        List<RenderPassNode> all = allNodes();
        if (all.isEmpty()) return List.of();
        ArrayList<RenderPassNode> enabled = new ArrayList<>(all.size());
        for (RenderPassNode node : all) if (node.enabled()) enabled.add(node);
        return List.copyOf(enabled);
    }

    /** Samples the requested phase once per call; reuse this snapshot to keep compilation and execution aligned. */
    public List<RenderPassNode> enabledNodes(RenderPhase phase) {
        List<RenderPassNode> all = nodes(phase);
        if (all.isEmpty()) return List.of();
        ArrayList<RenderPassNode> enabled = new ArrayList<>(all.size());
        for (RenderPassNode node : all) if (node.enabled()) enabled.add(node);
        return List.copyOf(enabled);
    }

    /** Compiles a fresh enabled snapshot for one phase, without physical planning. */
    public CompiledFrameGraph compile(RenderPhase phase) {
        return compile(enabledNodes(phase), null);
    }

    /** Compiles supplied nodes in list order without reevaluating enable predicates. */
    public CompiledFrameGraph compile(List<RenderPassNode> phaseNodes,
                                      Map<FrameGraphResourceKey, FrameGraphResourceDeclaration> declarations) {
        if (phaseNodes == null || phaseNodes.isEmpty()) return new CompiledFrameGraph(List.of(), List.of());
        ArrayList<FrameGraphPassContract> contracts = new ArrayList<>(phaseNodes.size());
        for (RenderPassNode node : phaseNodes) contracts.add(node.contract());
        return declarations == null
                ? FrameGraphContractCompiler.compile(contracts)
                : FrameGraphContractCompiler.compile(contracts, declarations);
    }

    /** Removes registrations; does not execute callbacks or release their resources. */
    public void clear() {
        nodes.clear();
    }
}
