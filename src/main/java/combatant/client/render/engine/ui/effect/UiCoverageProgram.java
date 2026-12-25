/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable, ordered left-fold of scalar fields. This is a shared coverage value, not a render
 * graph or a sequence of passes. There is no fixed shader-side nesting limit for the fold.
 * Retain the same program identity for all consumers of one resolved field in a frame.
 */
public record UiCoverageProgram(List<Term> terms) {
    /** Constant unit coverage across the finite logical target; independent of element bounds. */
    public static final UiCoverageProgram FULL = of(new UiCoverageField(UiCoverageField.Metric.LINEAR,
            UiCoverageField.Transform.translated(0f, 0f), 0f, 1f, 1f, 1f, UiCoverageField.Curve.LINEAR));

    public enum Combine {
        REPLACE(0), INTERSECTION(1), UNION(2), MULTIPLY(3), DIFFERENCE(4);

        private final int code;
        Combine(int code) { this.code = code; }
        public int code() { return code; }

        public float apply(float a, float b) {
            return switch (this) {
                case REPLACE -> b;
                case INTERSECTION -> Math.min(a, b);
                case UNION -> Math.max(a, b);
                case MULTIPLY -> a * b;
                case DIFFERENCE -> Math.min(a, 1f - b);
            };
        }
    }

    public record Term(Combine combine, UiCoverageField field) {
        public Term {
            Objects.requireNonNull(combine, "combine");
            Objects.requireNonNull(field, "field");
        }
    }

    public UiCoverageProgram {
        terms = List.copyOf(terms);
        if (terms.isEmpty() || terms.getFirst().combine() != Combine.REPLACE) {
            throw new IllegalArgumentException("A coverage program must start with REPLACE");
        }
        for (int i = 1; i < terms.size(); i++) {
            if (terms.get(i).combine() == Combine.REPLACE) {
                throw new IllegalArgumentException("REPLACE is only valid for the first field");
            }
        }
    }

    public static UiCoverageProgram of(UiCoverageField field) {
        return new UiCoverageProgram(List.of(new Term(Combine.REPLACE, field)));
    }

    /** Authoring-time composition; not a per-primitive allocation. */
    public UiCoverageProgram then(Combine combine, UiCoverageField field) {
        var next = new ArrayList<>(terms);
        next.add(new Term(combine, field));
        return new UiCoverageProgram(next);
    }

    /** Rebase all terms together, preserving their ordered boolean/coverage composition. */
    public UiCoverageProgram rebase(float x, float y, float scaleX, float scaleY) {
        // Validate even for the identity transform; invalid coordinate input is never a no-op.
        UiCoverageField first = terms.getFirst().field().rebase(x, y, scaleX, scaleY);
        if (first == terms.getFirst().field()) return this;
        var next = new ArrayList<Term>(terms.size());
        next.add(new Term(Combine.REPLACE, first));
        for (int i = 1; i < terms.size(); i++) {
            Term term = terms.get(i);
            next.add(new Term(term.combine(), term.field().rebase(x, y, scaleX, scaleY)));
        }
        return new UiCoverageProgram(next);
    }

    public float sample(float logicalX, float logicalY) {
        float coverage = terms.getFirst().field().sample(logicalX, logicalY);
        for (int i = 1; i < terms.size(); i++) {
            Term term = terms.get(i);
            coverage = term.combine().apply(coverage, term.field().sample(logicalX, logicalY));
        }
        return coverage;
    }
}
