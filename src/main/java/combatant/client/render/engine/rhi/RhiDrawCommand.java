/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Describes one mesh submission with its attachments, pipeline, bindings and draw state.
 * A retargeted command shares the original mesh and buffer bindings; it does not acquire ownership of them.
 */
public final class RhiDrawCommand implements RhiGraphicsCommand {
    public final String label;
    public final RenderPipeline pipeline;
    public final RenderPipelineSpec pipelineSpec;
    public final List<RhiColorAttachment> colorAttachments;
    /** Compatibility alias for color slot zero. */
    public final GpuTextureView colorAttachment;
    public final @Nullable GpuTextureView depthAttachment;
    /** Compatibility alias for the clear value of color slot zero. */
    public final OptionalInt clearColor;
    public final OptionalDouble clearDepth;
    public final GpuMeshHandle mesh;
    public final int instanceCount;
    public final @Nullable Matrix4f transform;
    public final float lineWidth;
    public final List<RhiUniformBinding> uniforms;
    public final List<RhiSamplerBinding> samplers;
    private final List<ReadOnlyTableArena.Slice> tableLeases;
    public final boolean uiUnderlayReplay;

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

    /** Validates borrowed table ranges against the executing RHI generation. */
    public void requireLiveTables(AdvancedShaderBackend backend) {
        for (int i = 0; i < tableLeases.size(); i++) tableLeases.get(i).requireBackend(backend);
    }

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
                || pipeline.getColorTargetStates().getFirst().format() != colorAttachment.texture().getFormat())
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
                .uiUnderlayReplay(true);
        for (RhiUniformBinding uniform : uniforms) copy.uniform(uniform.name(), uniform.slice());
        for (RhiSamplerBinding sampler : samplers) copy.sampler(sampler.name(), sampler.view(), sampler.sampler());
        if (!tableLeases.isEmpty()) copy.tableLeases = tableLeases;
        return copy.build();
    }

    /** Specializes a single-color draw without changing its mesh ownership or borrowed table ranges. */
    public RhiDrawCommand withPipelineAndBindings(RenderPipeline replacement,
            java.util.function.Consumer<Builder> configure) {
        if (colorAttachments.size() != 1 || colorAttachment == null || depthAttachment != null
                || clearsAnyColorAttachment() || clearDepth.isPresent())
            throw new IllegalStateException("Expected a load-only single-color draw");
        Builder copy = builder(label).pipeline(replacement).colorAttachment(colorAttachment)
                .mesh(mesh).instanceCount(instanceCount).transform(transform).lineWidth(lineWidth)
                .uiUnderlayReplay(uiUnderlayReplay);
        for (RhiUniformBinding uniform : uniforms) copy.uniform(uniform.name(), uniform.slice());
        for (RhiSamplerBinding sampler : samplers) copy.sampler(sampler.name(), sampler.view(), sampler.sampler());
        if (!tableLeases.isEmpty()) copy.tableLeases = new ArrayList<>(tableLeases);
        configure.accept(copy);
        return copy.build();
    }

    public static final class Builder {
        private final String label;
        private List<RhiUniformBinding> uniforms;
        private List<RhiSamplerBinding> samplers;
        private List<ReadOnlyTableArena.Slice> tableLeases;
        private RenderPipeline pipeline;
        private RenderPipelineSpec pipelineSpec;
        private final List<@Nullable GpuTextureView> colorViews = new ArrayList<>(1);
        private final List<OptionalInt> colorClears = new ArrayList<>(1);
        private @Nullable GpuTextureView depthAttachment;
        private OptionalDouble clearDepth = OptionalDouble.empty();
        private GpuMeshHandle mesh;
        private int instanceCount = 1;
        private @Nullable Matrix4f transform;
        private float lineWidth = 1.0f;
        private boolean uiUnderlayReplay;

        private Builder(String label) {
            this.label = label == null || label.isBlank() ? "combatant-draw" : label;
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
            ensureColorSlot(index);
            colorViews.set(index, colorAttachment);
            return this;
        }

        public Builder unusedColorAttachment(int index) {
            validateColorAttachmentIndex(index);
            ensureColorSlot(index);
            colorViews.set(index, null);
            colorClears.set(index, OptionalInt.empty());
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
            ensureColorSlot(index);
            colorClears.set(index, argb != null ? OptionalInt.of(argb) : OptionalInt.empty());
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

        public Builder uniform(String name, GpuBufferSlice slice) {
            if (name != null && slice != null) {
                if (uniforms == null) uniforms = new ArrayList<>(2);
                uniforms.add(new RhiUniformBinding(name, slice));
            }
            return this;
        }

        public Builder sampler(String name, GpuTextureView view, GpuSampler sampler) {
            if (name != null && view != null && sampler != null) {
                if (samplers == null) samplers = new ArrayList<>(2);
                samplers.add(new RhiSamplerBinding(name, view, sampler));
            }
            return this;
        }

        /** Binds a sampled table variant and retains its frame lease through replays. */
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
            if (colorViews.isEmpty() || colorViews.getFirst() == null) {
                throw new IllegalStateException("RHI draw command requires color attachment zero");
            }
            ArrayList<RhiColorAttachment> colors = new ArrayList<>(colorViews.size());
            int width = colorViews.getFirst().getWidth(0);
            int height = colorViews.getFirst().getHeight(0);
            for (int i = 0; i < colorViews.size(); i++) {
                GpuTextureView view = colorViews.get(i);
                OptionalInt clear = colorClears.get(i);
                if (view == null) {
                    if (clear.isPresent()) throw new IllegalStateException("Unused color attachment " + i + " cannot be cleared");
                    colors.add(RhiColorAttachment.unused());
                    continue;
                }
                if (view.getWidth(0) != width || view.getHeight(0) != height) {
                    throw new IllegalStateException("MRT attachment dimensions differ at slot " + i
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

        private void ensureColorSlot(int index) {
            while (colorViews.size() <= index) {
                colorViews.add(null);
                colorClears.add(OptionalInt.empty());
            }
        }
    }
}
