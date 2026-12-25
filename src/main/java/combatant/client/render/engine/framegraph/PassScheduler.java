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
    private long version;

    /** Appends a node in its phase; null is ignored and labels are checked during compilation. */
    public void add(RenderPassNode node) {
        if (node == null) return;
        nodes.computeIfAbsent(node.phase(), ignored -> new ArrayList<>()).add(node);
        version++;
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
        return result.isEmpty() ? List.of() : List.copyOf(result);
    }

    /** Samples each registered node once per call; preserves order and propagates predicate failures. */
    public List<RenderPassNode> enabledFrameNodes() {
        ArrayList<RenderPassNode> enabled = null;
        for (RenderPhase phase : RenderPhase.values()) {
            List<RenderPassNode> phaseNodes = nodes.get(phase);
            if (phaseNodes == null) continue;
            for (RenderPassNode node : phaseNodes) {
                if (!node.enabled()) continue;
                if (enabled == null) enabled = new ArrayList<>();
                enabled.add(node);
            }
        }
        return enabled == null ? List.of() : List.copyOf(enabled);
    }

    /** Samples the requested phase once per call; reuse this snapshot to keep compilation and execution aligned. */
    public List<RenderPassNode> enabledNodes(RenderPhase phase) {
        List<RenderPassNode> list = nodes.get(phase == null ? RenderPhase.NONE : phase);
        if (list == null || list.isEmpty()) return List.of();
        ArrayList<RenderPassNode> enabled = null;
        for (RenderPassNode node : list) {
            if (!node.enabled()) continue;
            if (enabled == null) enabled = new ArrayList<>(list.size());
            enabled.add(node);
        }
        return enabled == null ? List.of() : List.copyOf(enabled);
    }

    /**
     * Samples every registered enable predicate once and compares the enabled sequence with the
     * supplied snapshot without allocating a replacement list. A mismatch still samples all
     * remaining nodes so predicate failures and semantics match {@link #enabledFrameNodes()}.
     */
    public boolean matchesEnabledFrame(List<RenderPassNode> expected) {
        if (expected == null) return false;
        int index = 0;
        boolean matches = true;
        for (RenderPhase phase : RenderPhase.values()) {
            List<RenderPassNode> phaseNodes = nodes.get(phase);
            if (phaseNodes == null) continue;
            for (RenderPassNode node : phaseNodes) {
                if (!node.enabled()) continue;
                if (index >= expected.size() || expected.get(index) != node) matches = false;
                index++;
            }
        }
        return matches && index == expected.size();
    }

    /**
     * Samples every predicate of one phase once and compares the enabled sequence with the
     * supplied snapshot without allocating; unrequested phases are not sampled.
     */
    public boolean matchesEnabledNodes(RenderPhase phase, List<RenderPassNode> expected) {
        if (expected == null) return false;
        List<RenderPassNode> list = nodes.get(phase == null ? RenderPhase.NONE : phase);
        int index = 0;
        boolean matches = true;
        if (list != null) {
            for (RenderPassNode node : list) {
                if (!node.enabled()) continue;
                if (index >= expected.size() || expected.get(index) != node) matches = false;
                index++;
            }
        }
        return matches && index == expected.size();
    }

    /** Monotonic revision advanced by every registration mutation. */
    public long version() {
        return version;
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
        version++;
    }
}
