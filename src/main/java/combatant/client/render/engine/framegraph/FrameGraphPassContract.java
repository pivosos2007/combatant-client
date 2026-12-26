/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.core.RenderPhase;

import java.util.HashMap;
import java.util.List;
import java.util.Objects;

/**
 * Immutable declaration of a pass's logical resource usage. The caller must declare every
 * relevant access; the compiler cannot inspect the renderer callback. The side-effect flag is
 * used for dead-pass elimination: the compiler drops a pass that writes no external/persistent
 * resource, writes no transient resource consumed by a live pass, and has no side effects.
 * Surviving passes keep their input order.
 *
 * @param phase scheduled render phase; null becomes NONE
 * @param label nonblank pass identity, trimmed; unique within a compilation
 * @param executionDomain barrier execution scope; null becomes GRAPHICS
 * @param resources ordered whole-resource accesses; null becomes empty
 * @param sideEffect whether the pass has effects beyond its declared resources
 */
public record FrameGraphPassContract(RenderPhase phase,
                                     String label,
                                     FrameGraphExecutionDomain executionDomain,
                                     List<FrameGraphResourceUse> resources,
                                     boolean sideEffect) implements FrameGraphPassResources {
    /**
     * @throws IllegalArgumentException if the label is blank or a key is declared more than once
     * @throws NullPointerException if resources contains null
     */
    public FrameGraphPassContract {
        phase = phase == null ? RenderPhase.NONE : phase;
        if (label == null || label.isBlank()) throw new IllegalArgumentException("Frame-graph pass label must not be blank");
        label = label.trim();
        executionDomain = executionDomain == null ? FrameGraphExecutionDomain.GRAPHICS : executionDomain;
        resources = resources == null ? List.of() : List.copyOf(resources);
        HashMap<FrameGraphResourceKey, FrameGraphAccess> seen = new HashMap<>();
        for (FrameGraphResourceUse use : resources) {
            Objects.requireNonNull(use, "resources contains null");
            FrameGraphAccess previous = seen.put(use.resource(), use.access());
            if (previous != null) {
                throw new IllegalArgumentException("Pass '" + label + "' declares resource '"
                        + use.resource().name() + "' more than once; use READ_WRITE when both access modes are required");
            }
        }
    }

    public FrameGraphPassContract(RenderPhase phase,
                                  String label,
                                  List<FrameGraphResourceUse> resources,
                                  boolean sideEffect) {
        this(phase, label, FrameGraphExecutionDomain.GRAPHICS, resources, sideEffect);
    }

    /** Creates a graphics pass without declared graph resource accesses. */
    public static FrameGraphPassContract sideEffect(RenderPhase phase, String label) {
        return new FrameGraphPassContract(phase, label, FrameGraphExecutionDomain.GRAPHICS, List.of(), true);
    }
}
