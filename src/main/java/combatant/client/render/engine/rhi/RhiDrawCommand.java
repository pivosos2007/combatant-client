/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.scissor.DrawScissor;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Describes one mesh submission with its attachments, pipeline, bindings and draw state.
 * A retargeted command shares the original mesh and buffer bindings; it does not acquire ownership of them.
 *
 * <p>Binding admission is split across layers: the builder validates that named uniforms and
 * samplers belong to the resolved pipeline metadata when the pipeline domain is not
 * {@code UNKNOWN}, while native range, alignment, slot, format and device checks remain in backend
 * validation and submission. Uniform and sampler lists are immutable copies; duplicate names are
 * not generally rejected, and backend pass binding applies list entries in order. Table-backed
 * sampled bindings additionally retain frame leases checked by {@link #requireLiveTables}.</p>
 */
public final class RhiDrawCommand implements RhiGraphicsCommand {
    /** Diagnostic command label; nonblank or defaulted by the builder. */
    public final String label;
    /** Render pipeline used to resolve variants and native compilation. */
    public final RenderPipeline pipeline;
    /** Resolved pipeline metadata/configuration; non-null after build. */
    public final RenderPipelineSpec pipelineSpec;
    /** Immutable ordered color attachment slots; index zero is always present. */
    public final List<RhiColorAttachment> colorAttachments;
    /** Compatibility alias for color slot zero. */
    public final GpuTextureView colorAttachment;
    /** Borrowed depth attachment, or null when the pass has no depth slot. */
    public final @Nullable GpuTextureView depthAttachment;
    /** Compatibility alias for the clear value of color slot zero. */
    public final OptionalInt clearColor;
    /** Optional depth clear request; empty loads existing depth when attached. */
    public final OptionalDouble clearDepth;
    /** Borrowed mesh handle; owner keeps its allocation valid through submission. */
    public final GpuMeshHandle mesh;
    /** Instance count passed to indexed draw; at least one. */
    public final int instanceCount;
    /** Optional copied object-transform snapshot, or null for identity/model-matrix placement. */
    public final @Nullable Matrix4f transform;
    /** Positive line width used by line primitives; nonpositive builder input defaults to one. */
    public final float lineWidth;
    /** Immutable named uniform bindings borrowed from their owners. */
    public final List<RhiUniformBinding> uniforms;
    /** Immutable named sampler bindings borrowed from their owners. */
    public final List<RhiSamplerBinding> samplers;
    private final List<ReadOnlyTableArena.Slice> tableLeases;
    public final boolean uiUnderlayReplay;
    /** Optional native per-command scissor in target-local top-left pixel coordinates. */
    public final @Nullable DrawScissor scissor;

    private RhiDrawCommand(Builder b, List<RhiColorAttachment> colors) {
        this.label = b.label;
        this.pipeline = b.pipeline;
        this.pipelineSpec = b.pipelineSpec;
        this.colorAttachments = colors;
        this.colorAttachment = colors.getFirst().view();
        this.depthAttachment = b.depthAttachment;
        this.clearColor = colors.getFirst().clearColor();
        this.clearDepth = b.clearDepth;
        this.mesh = b.mesh;
        this.instanceCount = b.instanceCount;
        this.transform = b.transform;
        this.lineWidth = b.lineWidth;
        this.uniforms = b.uniforms == null ? List.of() : List.copyOf(b.uniforms);
        this.samplers = b.samplers == null ? List.of() : List.copyOf(b.samplers);
        this.tableLeases = b.tableLeases == null ? List.of() : List.copyOf(b.tableLeases);
        this.uiUnderlayReplay = b.uiUnderlayReplay;
        this.scissor = b.scissor;
    }

    @Override public GpuMeshHandle mesh() { return mesh; }

    public static Builder builder(String label) {
        return new Builder(label);
    }

    public boolean hasUniform(String name) {
        if (name == null) return false;
        for (RhiUniformBinding binding : uniforms) {
            if (name.equals(binding.name())) return true;
        }
        return false;
    }

    /**
     * Validates borrowed table ranges against the executing RHI generation.
     *
     * @param backend active advanced shader backend owning the recorded table epoch
     * @throws IllegalStateException if a borrowed table slice belongs to another backend or stale epoch
     */
    public void requireLiveTables(AdvancedShaderBackend backend) {
        for (int i = 0; i < tableLeases.size(); i++) tableLeases.get(i).requireBackend(backend);
    }

    /** @return whether any color slot carries an explicit clear request */
    public boolean clearsAnyColorAttachment() {
        for (RhiColorAttachment attachment : colorAttachments) {
            if (attachment.clearColor().isPresent()) return true;
        }
        return false;
    }

    /**
     * Replays the same uploaded geometry and bindings into one color attachment. The mesh handle
     * remains owned by the combined command stream and is closed once all replays finish.
     */
    public RhiDrawCommand retargetColor(String labelSuffix, GpuTextureView colorAttachment) {
        if (uiUnderlayReplay || colorAttachments.size() != 1 || depthAttachment != null
                || clearsAnyColorAttachment() || clearDepth.isPresent()
                || !RhiColorReplay.compatible(this.colorAttachment, colorAttachment)
                || RhiColorReplay.sharesTexture(this.colorAttachment, colorAttachment))
            throw new IllegalStateException("Incompatible load-only color replay: " + label);
        if (pipeline.getColorTargetStates().size() != 1
                || pipeline.getColorTargetStates().getFirst() == null)
            throw new IllegalStateException("Color replay pipeline format mismatch: " + label);
        for (RhiSamplerBinding binding : samplers) {
            if (!RhiColorReplay.canSample(this.colorAttachment, binding.view())
                    || !RhiColorReplay.canSample(colorAttachment, binding.view()))
                throw new IllegalStateException("Color replay samples a closed or writable texture: "
                        + label + " / " + binding.name());
        }
        Builder copy = builder(label + (labelSuffix != null ? labelSuffix : ""))
                .pipeline(pipeline)
                .pipelineSpec(pipelineSpec)
                .colorAttachment(colorAttachment)
                .depthAttachment(null)
                .mesh(mesh)
                .instanceCount(instanceCount)
                .transform(transform)
                .lineWidth(lineWidth)
                .uiUnderlayReplay(true)
                .scissor(scissor);
        for (RhiUniformBinding uniform : uniforms) copy.uniform(uniform.name(), uniform.slice());
        for (RhiSamplerBinding sampler : samplers) copy.sampler(sampler.name(), sampler.view(), sampler.sampler());
        if (!tableLeases.isEmpty()) copy.tableLeases = tableLeases;
        return copy.build();
    }

    /** Returns an equivalent draw with an explicit native per-command scissor. */
    public RhiDrawCommand withScissor(@Nullable DrawScissor scissor) {
        if (java.util.Objects.equals(this.scissor, scissor)) return this;
        Builder copy = builder(label).pipeline(pipeline).pipelineSpec(pipelineSpec)
                .instanceCount(instanceCount).transform(transform).lineWidth(lineWidth)
                .uiUnderlayReplay(uiUnderlayReplay).scissor(scissor);
        for (int i = 0; i < colorAttachments.size(); i++) {
            RhiColorAttachment attachment = colorAttachments.get(i);
            if (attachment.isUnused()) {
                copy.unusedColorAttachment(i);
            } else {
                copy.colorAttachment(i, attachment.view());
                if (attachment.clearColor().isPresent()) copy.clearColor(i, attachment.clearColor().getAsInt());
            }
        }
        copy.depthAttachment(depthAttachment);
        if (clearDepth.isPresent()) copy.clearDepth(clearDepth);
        copy.mesh(mesh);
        for (RhiUniformBinding uniform : uniforms) copy.uniform(uniform.name(), uniform.slice());
        for (RhiSamplerBinding sampler : samplers) copy.sampler(sampler.name(), sampler.view(), sampler.sampler());
        if (!tableLeases.isEmpty()) copy.tableLeases = new ArrayList<>(tableLeases);
        return copy.build();
    }

    /**
     * Specializes a single-color load draw without changing its mesh ownership or borrowed table
     * ranges. The replacement pipeline must match the original attachment and draw state; the
     * configuration callback runs before normal builder validation.
     *
     * @param replacement pipeline to use for the specialized command
     * @param configure callback adding or replacing bindings on the copied builder
     * @return new command sharing the borrowed mesh and table leases
     */
    public RhiDrawCommand withPipelineAndBindings(RenderPipeline replacement,
            java.util.function.Consumer<Builder> configure) {
        if (colorAttachments.size() != 1 || colorAttachment == null || depthAttachment != null
                || clearsAnyColorAttachment() || clearDepth.isPresent())
            throw new IllegalStateException("Expected a load-only single-color draw");
        Builder copy = builder(label).pipeline(replacement).colorAttachment(colorAttachment)
                .mesh(mesh).instanceCount(instanceCount).transform(transform).lineWidth(lineWidth)
                .uiUnderlayReplay(uiUnderlayReplay).scissor(scissor);
        for (RhiUniformBinding uniform : uniforms) copy.uniform(uniform.name(), uniform.slice());
        for (RhiSamplerBinding sampler : samplers) copy.sampler(sampler.name(), sampler.view(), sampler.sampler());
        if (!tableLeases.isEmpty()) copy.tableLeases = new ArrayList<>(tableLeases);
        configure.accept(copy);
        return copy.build();
    }

    /** Mutable builder whose finished command takes immutable copies of its binding lists. */
    public static final class Builder {
        private String label;
        private ArrayList<RhiUniformBinding> uniforms;
        private ArrayList<RhiSamplerBinding> samplers;
        private List<ReadOnlyTableArena.Slice> tableLeases;
        private RenderPipeline pipeline;
        private RenderPipelineSpec pipelineSpec;
        private @Nullable GpuTextureView primaryColorView;
        private OptionalInt primaryColorClear = OptionalInt.empty();
        private @Nullable List<@Nullable GpuTextureView> extraColorViews;
        private @Nullable List<OptionalInt> extraColorClears;
        private @Nullable GpuTextureView depthAttachment;
        private OptionalDouble clearDepth = OptionalDouble.empty();
        private GpuMeshHandle mesh;
        private int instanceCount = 1;
        private @Nullable Matrix4f transform;
        private float lineWidth = 1.0f;
        private boolean uiUnderlayReplay;
        private @Nullable DrawScissor scissor;

        private Builder(String label) {
            this.label = normalizeLabel(label);
        }

        /**
         * Resets this builder for another command while retaining binding list capacity.
         * Commands already built keep their own copied attachment and binding state.
         */
        public Builder reset(String label) {
            this.label = normalizeLabel(label);
            if (uniforms != null) uniforms.clear();
            if (samplers != null) samplers.clear();
            if (tableLeases instanceof ArrayList<?> clearable) clearable.clear();
            else tableLeases = null;
            pipeline = null;
            pipelineSpec = null;
            primaryColorView = null;
            primaryColorClear = OptionalInt.empty();
            if (extraColorViews != null) extraColorViews.clear();
            if (extraColorClears != null) extraColorClears.clear();
            depthAttachment = null;
            clearDepth = OptionalDouble.empty();
            mesh = null;
            instanceCount = 1;
            transform = null;
            lineWidth = 1.0f;
            uiUnderlayReplay = false;
            scissor = null;
            return this;
        }

        private static String normalizeLabel(String label) {
            return label == null || label.isBlank() ? "combatant-draw" : label;
        }

        public Builder pipeline(RenderPipeline pipeline) {
            this.pipeline = pipeline;
            return this;
        }

        public Builder pipelineSpec(RenderPipelineSpec pipelineSpec) {
            this.pipelineSpec = pipelineSpec;
            return this;
        }

        public Builder colorAttachment(GpuTextureView colorAttachment) {
            return colorAttachment(0, colorAttachment);
        }

        public Builder colorAttachment(int index, GpuTextureView colorAttachment) {
            validateColorAttachmentIndex(index);
            if (colorAttachment == null) throw new IllegalArgumentException("colorAttachment");
            if (index == 0) {
                primaryColorView = colorAttachment;
            } else {
                ensureExtraColorSlot(index);
                extraColorViews.set(index - 1, colorAttachment);
            }
            return this;
        }

        public Builder unusedColorAttachment(int index) {
            validateColorAttachmentIndex(index);
            if (index == 0) {
                primaryColorView = null;
                primaryColorClear = OptionalInt.empty();
            } else {
                ensureExtraColorSlot(index);
                extraColorViews.set(index - 1, null);
                extraColorClears.set(index - 1, OptionalInt.empty());
            }
            return this;
        }

        public Builder depthAttachment(@Nullable GpuTextureView depthAttachment) {
            this.depthAttachment = depthAttachment;
            return this;
        }

        public Builder clearColor(@Nullable Integer argb) {
            return clearColor(0, argb);
        }

        public Builder clearColor(int index, @Nullable Integer argb) {
            validateColorAttachmentIndex(index);
            OptionalInt clear = argb != null ? OptionalInt.of(argb) : OptionalInt.empty();
            if (index == 0) {
                primaryColorClear = clear;
            } else {
                ensureExtraColorSlot(index);
                extraColorClears.set(index - 1, clear);
            }
            return this;
        }

        public Builder clearDepth(OptionalDouble clearDepth) {
            this.clearDepth = clearDepth == null ? OptionalDouble.empty() : clearDepth;
            return this;
        }

        public Builder mesh(GpuMeshHandle mesh) {
            this.mesh = mesh;
            return this;
        }

        /** Instance count for GPU-driven draws; ordinary world/UI primitives use one. */
        public Builder instanceCount(int count) {
            if (count < 1) throw new IllegalArgumentException("instanceCount must be positive");
            this.instanceCount = count;
            return this;
        }

        public Builder transform(@Nullable Matrix4f transform) {
            this.transform = transform != null ? new Matrix4f(transform) : null;
            return this;
        }

        public Builder lineWidth(float lineWidth) {
            this.lineWidth = lineWidth > 0.0f ? lineWidth : 1.0f;
            return this;
        }

        public Builder uiUnderlayReplay(boolean uiUnderlayReplay) {
            this.uiUnderlayReplay = uiUnderlayReplay;
            return this;
        }

        public Builder scissor(@Nullable DrawScissor scissor) {
            this.scissor = scissor;
            return this;
        }

        /**
         * Adds a named uniform binding unless either argument is null; no range or name check runs
         * until {@link #build()} or backend submission.
         */
        public Builder uniform(String name, GpuBufferSlice slice) {
            if (name != null && slice != null) {
                if (uniforms == null) uniforms = new ArrayList<>(2);
                uniforms.add(new RhiUniformBinding(name, slice));
            }
            return this;
        }

        /**
         * Adds a named sampler binding unless the name, view or sampler is null; handle liveness
         * and device compatibility are not checked here.
         */
        public Builder sampler(String name, GpuTextureView view, GpuSampler sampler) {
            if (name != null && view != null && sampler != null) {
                if (samplers == null) samplers = new ArrayList<>(2);
                samplers.add(new RhiSamplerBinding(name, view, sampler));
            }
            return this;
        }

        /**
         * Binds a sampled table variant and retains its frame lease through replays.
         *
         * @throws IllegalArgumentException if the name is null/blank or the slice is null
         */
        public Builder tableSampler(String name, ReadOnlyTableArena.Slice slice) {
            if (name == null || name.isBlank() || slice == null)
                throw new IllegalArgumentException("Expected a named sampled table");
            RhiSamplerBinding binding = slice.samplerBinding(name);
            if (samplers == null) samplers = new ArrayList<>(2);
            samplers.add(binding);
            if (tableLeases == null) tableLeases = new ArrayList<>(1);
            tableLeases.add(slice);
            return this;
        }

        /**
         * Resolves pipeline metadata, validates declared binding names and table binding uniqueness,
         * requires at least one color attachment and a non-null mesh, and copies builder state.
         *
         * @throws IllegalStateException for missing pipeline/mesh/color slot, unsupported transform,
         *                               mismatched attachment dimensions or undeclared binding names
         * @throws IllegalArgumentException for invalid color slot indices or duplicate table sampler names
         */
        public RhiDrawCommand build() {
            if (pipeline == null) throw new IllegalStateException("RHI draw command without pipeline");
            if (pipelineSpec == null) pipelineSpec = RenderPipelineRegistry.global().require(pipeline);
            if (transform != null && !pipelineSpec.metadata().transformPolicy().supportsObjectTransform()) {
                throw new IllegalStateException("Matrix transform is not supported by pipeline metadata: " + pipeline.getLocation());
            }
            validateTableSamplers();
            validateBindings();
            List<RhiColorAttachment> colors = buildColorAttachments();
            // Catch the exact RenderPearl color-target-count/format failure before a rig
            // enters an RHI render pass. Other families keep their existing contracts.
            if (combatant.client.render.engine.pipeline.CombatantRenderPipelines.isRigPipeline(pipeline)) {
                RenderPassCompatibility.requirePipelineColorTargets(pipeline, colors);
            }
            if (mesh == null) throw new IllegalStateException("RHI draw command without mesh");
            return new RhiDrawCommand(this, colors);
        }

        private void validateTableSamplers() {
            if (tableLeases == null || tableLeases.isEmpty()) return;
            // Do not allow another sampler to replace a borrowed table binding.
            for (int i = 0; i < samplers.size(); i++) {
                for (int j = i + 1; j < samplers.size(); j++) {
                    if (samplers.get(i).name().equals(samplers.get(j).name()))
                        throw new IllegalArgumentException("Duplicate sampler in table-backed draw: " + samplers.get(i).name());
                }
            }
        }

        private void validateBindings() {
            if (pipelineSpec.metadata().domain() == PipelineDomain.UNKNOWN) return;
            // A missing per-frame UBO reaches RenderPearl as a null GpuBufferSlice
            // and crashes inside GlCommandEncoder.setupDraw(). Report the actual
            // missing shader binding at command construction instead.
            if (pipelineSpec.metadata().requiresUniform("UIGlassFrame")) {
                boolean frameBound = false;
                if (uniforms != null) {
                    for (RhiUniformBinding uniform : uniforms) {
                        if ("UIGlassFrame".equals(uniform.name())) {
                            frameBound = true;
                            break;
                        }
                    }
                }
                if (!frameBound) {
                    throw new IllegalStateException("RHI draw '" + label
                            + "' missing required UIGlassFrame uniform for pipeline " + pipeline.getLocation());
                }
            }
            if (uniforms != null) {
                for (RhiUniformBinding uniform : uniforms) {
                    if (!pipelineSpec.uniformLayout().hasUniform(uniform.name())) {
                        throw new IllegalStateException("Uniform '" + uniform.name()
                                + "' is not declared by pipeline metadata: " + pipeline.getLocation());
                    }
                }
            }
            if (samplers != null) {
                for (RhiSamplerBinding sampler : samplers) {
                    if (!pipelineSpec.uniformLayout().hasSampler(sampler.name())) {
                        throw new IllegalStateException("Sampler '" + sampler.name()
                                + "' is not declared by pipeline metadata: " + pipeline.getLocation());
                    }
                }
            }
        }

        private List<RhiColorAttachment> buildColorAttachments() {
            if (primaryColorView == null) {
                throw new IllegalStateException("RHI draw command requires color attachment zero");
            }
            int width = primaryColorView.getWidth(0);
            int height = primaryColorView.getHeight(0);
            if (extraColorViews == null || extraColorViews.isEmpty()) {
                return List.of(new RhiColorAttachment(primaryColorView, primaryColorClear));
            }
            int count = extraColorViews.size() + 1;
            ArrayList<RhiColorAttachment> colors = new ArrayList<>(count);
            colors.add(new RhiColorAttachment(primaryColorView, primaryColorClear));
            for (int i = 0; i < extraColorViews.size(); i++) {
                int slot = i + 1;
                GpuTextureView view = extraColorViews.get(i);
                OptionalInt clear = extraColorClears.get(i);
                if (view == null) {
                    if (clear.isPresent()) throw new IllegalStateException("Unused color attachment " + slot + " cannot be cleared");
                    colors.add(RhiColorAttachment.unused());
                    continue;
                }
                if (view.getWidth(0) != width || view.getHeight(0) != height) {
                    throw new IllegalStateException("MRT attachment dimensions differ at slot " + slot
                            + ": expected=" + width + "x" + height
                            + " actual=" + view.getWidth(0) + "x" + view.getHeight(0));
                }
                colors.add(new RhiColorAttachment(view, clear));
            }
            return List.copyOf(colors);
        }

        private static void validateColorAttachmentIndex(int index) {
            if (index < 0 || index >= ColorTargetState.MAX_COLOR_TARGETS) {
                throw new IllegalArgumentException("color attachment index out of range: " + index);
            }
        }

        private void ensureExtraColorSlot(int index) {
            if (extraColorViews == null) {
                extraColorViews = new ArrayList<>(Math.max(1, index));
                extraColorClears = new ArrayList<>(Math.max(1, index));
            }
            while (extraColorViews.size() < index) {
                extraColorViews.add(null);
                extraColorClears.add(OptionalInt.empty());
            }
        }
    }
}
