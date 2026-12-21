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
import java.util.Objects;
import java.util.Map;

/**
 * Compiles an already ordered pass sequence into whole-resource RAW, WAR and WAW dependencies.
 * It does not topologically sort, cull passes, execute callbacks or issue barriers. Dependencies
 * use logical keys, so undeclared native aliases are outside this analysis. Physical planning,
 * when requested, computes intervals from declared accesses, not actual GPU completion.
 */
public final class FrameGraphContractCompiler {
    private FrameGraphContractCompiler() {
    }

    /** Compiles dependencies without requiring allocation declarations or producing physical allocations. */
    public static CompiledFrameGraph compile(List<FrameGraphPassContract> passes) {
        return compile(passes, null);
    }

    /**
     * Preserves input order and emits dependencies from the last writer and readers since that
     * writer. READ_WRITE is processed read-first; it may produce both RAW and WAW edges.
     * Persistent and external reads need no producer in this sequence. Their contents remain
     * the caller's responsibility. A non-null declaration map enables strict physical planning.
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
        List<FrameGraphPassContract> ordered = passes == null ? List.of() : List.copyOf(passes);
        ArrayList<CompiledFrameGraph.Dependency> dependencies = new ArrayList<>();
        HashMap<FrameGraphResourceKey, Integer> lastWriter = new HashMap<>();
        HashMap<FrameGraphResourceKey, LinkedHashSet<Integer>> readersSinceWrite = new HashMap<>();
        HashSet<String> labels = new HashSet<>();

        for (int index = 0; index < ordered.size(); index++) {
            FrameGraphPassContract pass = Objects.requireNonNull(ordered.get(index), "passes contains null");
            if (!labels.add(pass.label())) {
                throw new IllegalArgumentException("Duplicate frame-graph pass label: " + pass.label());
            }

            for (FrameGraphResourceUse use : pass.resources()) {
                FrameGraphResourceKey resource = use.resource();
                Integer writer = lastWriter.get(resource);

                if (use.access().reads()) {
                    if (writer != null) {
                        dependencies.add(new CompiledFrameGraph.Dependency(
                                writer, index, resource, CompiledFrameGraph.Hazard.READ_AFTER_WRITE));
                    } else if (resource.lifetime() == FrameGraphResourceLifetime.TRANSIENT) {
                        throw new IllegalStateException("Transient resource '" + resource.name()
                                + "' is read before its first write by pass '" + pass.label() + "'");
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
}
