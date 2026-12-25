/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.pipeline;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable logical declaration of named uniform blocks and sampled bindings. Names are
 * case-sensitive, deduplicated independently by kind and retained in insertion order. The
 * declaration does not assign native binding indices, describe byte layouts, or reflect shaders.
 */
public final class UniformLayoutSpec {
    private final List<String> uniformBlocks;
    private final List<String> samplers;

    private UniformLayoutSpec(Set<String> uniformBlocks, Set<String> samplers) {
        this.uniformBlocks = List.copyOf(uniformBlocks);
        this.samplers = List.copyOf(samplers);
    }

    /** @return a new empty declaration builder */
    public static Builder builder() {
        return new Builder();
    }

    /** @return immutable uniform-block names in declaration order */
    public List<String> uniformBlocks() {
        return uniformBlocks;
    }

    /** @return immutable sampler names in declaration order */
    public List<String> samplers() {
        return samplers;
    }

    /**
     * @param name non-null uniform-block name, compared without normalization
     * @return whether that name is declared as a uniform block
     * @throws NullPointerException if the backing immutable list rejects a null query
     */
    public boolean hasUniform(String name) {
        return uniformBlocks.contains(name);
    }

    /**
     * @param name non-null sampler name, compared without normalization
     * @return whether that name is declared as a sampler
     * @throws NullPointerException if the backing immutable list rejects a null query
     */
    public boolean hasSampler(String name) {
        return samplers.contains(name);
    }

    /** Mutable, unsynchronized declaration accumulator; building does not freeze the builder. */
    public static final class Builder {
        private final Set<String> uniforms = new LinkedHashSet<>();
        private final Set<String> samplers = new LinkedHashSet<>();

        /**
         * @param name uniform-block name; null and blank names are ignored, duplicates have no effect
         * @return this builder
         */
        public Builder uniform(String name) {
            if (name != null && !name.isBlank()) uniforms.add(name);
            return this;
        }

        /**
         * @param name sampler name; null and blank names are ignored, duplicates have no effect
         * @return this builder
         */
        public Builder sampler(String name) {
            if (name != null && !name.isBlank()) samplers.add(name);
            return this;
        }

        /** @return an immutable snapshot independent of subsequent builder changes */
        public UniformLayoutSpec build() {
            return new UniformLayoutSpec(uniforms, samplers);
        }
    }
}
