/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Compiles an already ordered pass sequence into whole-resource RAW, WAR and WAW dependencies.
 * Passes with no side effect and no observable resource output are eliminated before dependency
 * and physical allocation planning; surviving passes preserve their relative order.
 * It does not topologically sort, execute callbacks or issue barriers. Dependencies use logical
 * keys, so undeclared native aliases are outside this analysis. Physical planning, when requested,
 * computes intervals from declared accesses, not actual GPU completion.
 */
public final class FrameGraphContractCompiler {
    private FrameGraphContractCompiler() {
    }

    /** Compiles dependencies without requiring allocation declarations or producing physical allocations. */
    public static CompiledFrameGraph compile(List<FrameGraphPassContract> passes) {
        return compile(passes, null);
    }

    /**
     * Validates every input contract, eliminates dead passes, then preserves input order and emits
     * dependencies from the last writer and readers since that writer. READ_WRITE is processed
     * read-first; it may produce both RAW and WAW edges. Persistent and external reads need no
     * producer in this sequence. Their contents remain the caller's responsibility. A non-null
     * declaration map enables strict physical planning for the surviving passes.
     *
     * @param passes ordered enabled passes; null selects an empty sequence
     * @param declarations physical requirements keyed by resource; null disables allocation planning
     * @return detached dependency and allocation plan; no native resources are allocated
     * @throws IllegalArgumentException if pass labels are duplicated
     * @throws IllegalStateException if a transient is read before its first write or a required
     *         physical declaration is missing or incompatible
     * @throws NullPointerException if passes contains null
     */
    public static CompiledFrameGraph compile(List<FrameGraphPassContract> passes,
                                             Map<FrameGraphResourceKey, FrameGraphResourceDeclaration> declarations) {
        List<FrameGraphPassContract> input = validate(passes);
        boolean[] live = livePasses(input);
        ArrayList<FrameGraphPassContract> ordered = new ArrayList<>(input.size());
        for (int index = 0; index < input.size(); index++) {
            if (live[index]) ordered.add(input.get(index));
        }

        ArrayList<CompiledFrameGraph.Dependency> dependencies = new ArrayList<>();
        HashMap<FrameGraphResourceKey, Integer> lastWriter = new HashMap<>();
        HashMap<FrameGraphResourceKey, LinkedHashSet<Integer>> readersSinceWrite = new HashMap<>();
        for (int index = 0; index < ordered.size(); index++) {
            FrameGraphPassContract pass = ordered.get(index);
            for (FrameGraphResourceUse use : pass.resources()) {
                FrameGraphResourceKey resource = use.resource();
                Integer writer = lastWriter.get(resource);
                if (use.access().reads()) {
                    if (writer != null) {
                        dependencies.add(new CompiledFrameGraph.Dependency(
                                writer, index, resource, CompiledFrameGraph.Hazard.READ_AFTER_WRITE));
                    }
                    readersSinceWrite.computeIfAbsent(resource, ignored -> new LinkedHashSet<>()).add(index);
                }
                if (use.access().writes()) {
                    if (writer != null) {
                        dependencies.add(new CompiledFrameGraph.Dependency(
                                writer, index, resource, CompiledFrameGraph.Hazard.WRITE_AFTER_WRITE));
                    }
                    LinkedHashSet<Integer> readers = readersSinceWrite.get(resource);
                    if (readers != null) {
                        for (int reader : readers) {
                            if (reader != index) {
                                dependencies.add(new CompiledFrameGraph.Dependency(
                                        reader, index, resource, CompiledFrameGraph.Hazard.WRITE_AFTER_READ));
                            }
                        }
                        readers.clear();
                    }
                    lastWriter.put(resource, index);
                }
            }
        }

        FrameGraphPhysicalPlan physicalPlan = declarations == null
                ? FrameGraphPhysicalPlan.EMPTY
                : FrameGraphPhysicalPlanner.plan(ordered, declarations);
        return new CompiledFrameGraph(ordered, dependencies, physicalPlan);
    }

    private static List<FrameGraphPassContract> validate(List<FrameGraphPassContract> passes) {
        List<FrameGraphPassContract> ordered = passes == null ? List.of() : List.copyOf(passes);
        HashSet<String> labels = new HashSet<>();
        HashSet<FrameGraphResourceKey> written = new HashSet<>();
        for (FrameGraphPassContract pass : ordered) {
            Objects.requireNonNull(pass, "passes contains null");
            if (!labels.add(pass.label())) {
                throw new IllegalArgumentException("Duplicate frame-graph pass label: " + pass.label());
            }
            for (FrameGraphResourceUse use : pass.resources()) {
                FrameGraphResourceKey resource = use.resource();
                if (use.access().reads() && !written.contains(resource)
                        && resource.lifetime() == FrameGraphResourceLifetime.TRANSIENT) {
                    throw new IllegalStateException("Transient resource '" + resource.name()
                            + "' is read before its first write by pass '" + pass.label() + "'");
                }
                if (use.access().writes()) written.add(resource);
            }
        }
        return ordered;
    }

    private static boolean[] livePasses(List<FrameGraphPassContract> ordered) {
        boolean[] live = new boolean[ordered.size()];
        HashSet<FrameGraphResourceKey> neededTransient = new HashSet<>();
        for (int index = ordered.size() - 1; index >= 0; index--) {
            FrameGraphPassContract pass = ordered.get(index);
            boolean needed = pass.sideEffect();
            if (!needed) {
                for (FrameGraphResourceUse use : pass.resources()) {
                    if (!use.access().writes()) continue;
                    FrameGraphResourceKey resource = use.resource();
                    if (resource.lifetime() != FrameGraphResourceLifetime.TRANSIENT
                            || neededTransient.contains(resource)) {
                        needed = true;
                        break;
                    }
                }
            }
            live[index] = needed;
            if (!needed) continue;
            for (FrameGraphResourceUse use : pass.resources()) {
                if (use.access().reads() && use.resource().lifetime() == FrameGraphResourceLifetime.TRANSIENT) {
                    neededTransient.add(use.resource());
                }
            }
        }
        return live;
    }
}
