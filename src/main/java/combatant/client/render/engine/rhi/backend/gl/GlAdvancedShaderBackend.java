/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.gl;

import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.backend.opengl.FrameBufferAttachment;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlTextureView;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IGlBufferAccess;
import combatant.client.mixininterface.IGlSamplerAccess;
import combatant.client.mixininterface.IGlBackendInfo;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiCapabilities;
import combatant.client.render.engine.rhi.RhiStats;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.rhi.upload.DynamicMeshWrites;
import combatant.client.render.engine.rhi.shader.*;
import combatant.client.util.logging.DebugLog;
import combatant.client.render.engine.shader.CombatantShaderSources;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * Combatant-owned native OpenGL compute/SSBO/tessellation backend.
 *
 * <p>Only stages Blaze3D 26.2 cannot express are owned here. Mojang remains authoritative for
 * device capability selection, framebuffer/VAO caches and ordinary graphics pipelines.</p>
 */
public final class GlAdvancedShaderBackend implements AdvancedShaderBackend {
    private final RhiStats stats;
    private volatile boolean closed;
    private int uniformAlignment;
    private long maxUniformRange;
    private int maxUniformBindings;

    public GlAdvancedShaderBackend(RhiStats stats) {
        this.stats = stats;
    }

    @Override
    public EnumSet<RhiShaderStage> stages() {
        EnumSet<RhiShaderStage> result = EnumSet.of(RhiShaderStage.VERTEX, RhiShaderStage.FRAGMENT);
        RhiCapabilities capabilities = RhiCapabilities.current();
        if (capabilities.nativeComputeSubmission()) result.add(RhiShaderStage.COMPUTE);
        if (capabilities.nativeTessellationSubmission()) {
            result.add(RhiShaderStage.TESS_CONTROL);
            result.add(RhiShaderStage.TESS_EVALUATION);
        }
        if (capabilities.nativeGeometrySubmission()) result.add(RhiShaderStage.GEOMETRY);
        return result;
    }

    private int fragmentStorageBlocks = -1;
    private int storageBindingPoints;
    private int fragmentSampledTextures = -1;
    private int combinedTextureUnits;
    private int maxCombinedTextureUnits = -1;
    private int maxImageUnits = -1;
    private final DispatchScratch dispatchScratch = new DispatchScratch();

    @Override
    public boolean supportsFragmentSampledTextures(int highestBinding, int count) {
        requireOpen();
        if (highestBinding < 0 || count < 1) return false;
        if (fragmentSampledTextures < 0) {
            fragmentSampledTextures = GL11C.glGetInteger(GL20C.GL_MAX_TEXTURE_IMAGE_UNITS);
            combinedTextureUnits = GL11C.glGetInteger(GL20C.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS);
        }
        boolean fits = count <= fragmentSampledTextures && highestBinding < combinedTextureUnits;
        if (!fits) DebugLog.warnOnce("rhi.gl.fragment-texture.limit",
                "[RHI] GL fragment texture rejection: highest binding {}, {} textures; available {} units, {} fragment textures",
                highestBinding, count, combinedTextureUnits, fragmentSampledTextures);
        return fits;
    }

    @Override
    public boolean supportsFragmentStorageTables(int highestBinding, int count) {
        requireOpen();
        if (highestBinding < 0 || count < 1) return false;
        if (fragmentStorageBlocks < 0) {
            if (!RhiCapabilities.current().shaderStorageBuffers()) {
                fragmentStorageBlocks = 0;
            } else {
                fragmentStorageBlocks = GL11C.glGetInteger(GL43C.GL_MAX_FRAGMENT_SHADER_STORAGE_BLOCKS);
                storageBindingPoints = GL11C.glGetInteger(GL43C.GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS);
            }
        }
        boolean fits = count <= fragmentStorageBlocks && highestBinding < storageBindingPoints;
        if (!fits) {
            DebugLog.warnOnce(highestBinding >= storageBindingPoints
                            ? "rhi.gl.fragment-storage.binding-limit" : "rhi.gl.fragment-storage.block-limit",
                    "[RHI] GL fragment SSBO rejected: requested highest binding {}, {} blocks; available {} binding points, {} fragment blocks",
                    highestBinding, count, storageBindingPoints, fragmentStorageBlocks);
        }
        return fits;
    }

    @Override
    public ReadOnlyTableLimits readOnlyTableLimits() {
        requireOpen();
        int maxTexture = GL11C.glGetInteger(GL11C.GL_MAX_TEXTURE_SIZE);
        if (!RhiCapabilities.current().shaderStorageBuffers()
                || GL11C.glGetInteger(GL43C.GL_MAX_FRAGMENT_SHADER_STORAGE_BLOCKS) <= 0
                || GL11C.glGetInteger(GL43C.GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS) <= 0) {
            return new ReadOnlyTableLimits(0, 4, maxTexture);
        }
        return new ReadOnlyTableLimits(GL32C.glGetInteger64(GL43C.GL_MAX_SHADER_STORAGE_BLOCK_SIZE),
                GL11C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_OFFSET_ALIGNMENT), maxTexture);
    }

    @Override
    public RhiStorageBuffer createStorageBuffer(StorageBufferDescriptor descriptor) {
        requireOpen();
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        RhiCapabilities capabilities = RhiCapabilities.current();
        if (!capabilities.shaderStorageBuffers() || GlBackendAccess.current() == null) {
            throw new UnsupportedOperationException("Native OpenGL SSBO backend is unavailable");
        }
        return new GlStorageBuffer(descriptor, capabilities.nativeDirectStateAccess(), stats);
    }

    @Override
    public RhiStorageImage createStorageImage(StorageImageDescriptor descriptor) {
        requireOpen();
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        RhiCapabilities caps = RhiCapabilities.current();
        if (!caps.imageLoadStore()) {
            throw new UnsupportedOperationException("Native OpenGL image load/store is unavailable");
        }
        validateStorageImageFormat(descriptor);
        return RhiStorageImages.create(descriptor);
    }

    @Override
    public RhiStorageVolume createStorageVolume(StorageVolumeDescriptor descriptor) {
        requireOpen();
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        if (descriptor.storage() && !RhiCapabilities.current().imageLoadStore()) {
            throw new UnsupportedOperationException("Native OpenGL 3D image load/store is unavailable");
        }
        RhiVolumeCapabilities capabilities = queryStorageVolumeCapabilities(descriptor);
        capabilities.requireDescriptor(descriptor);
        return new GlStorageVolume(descriptor, stats);
    }

    @Override
    public RhiVolumeCapabilities queryStorageVolumeCapabilities(StorageVolumeDescriptor descriptor) {
        requireOpen();
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        if (descriptor.storage() && !RhiCapabilities.current().imageLoadStore()) {
            return RhiVolumeCapabilities.unsupported("Native OpenGL 3D image load/store is unavailable");
        }
        return GlStorageVolume.capabilities(descriptor);
    }

    @Override
    public void copyStorageVolume(VolumeCopyCommand command) {
        requireOpen();
        if (command == null) throw new IllegalArgumentException("command");
        command.source().requireValid();
        command.destination().requireValid();
        if (!(command.source().volume() instanceof GlStorageVolume source)
                || !(command.destination().volume() instanceof GlStorageVolume destination)) {
            throw new RhiResourceOwnershipException("Volume copy resources do not belong to the active OpenGL backend");
        }
        RhiVolumeCapabilities sourceCaps = queryStorageVolumeCapabilities(source.descriptor());
        RhiVolumeCapabilities destinationCaps = queryStorageVolumeCapabilities(destination.descriptor());
        if (!sourceCaps.copy().supported() || !destinationCaps.copy().supported()) {
            String reason = !sourceCaps.copy().supported() ? sourceCaps.copy().reason() : destinationCaps.copy().reason();
            throw new UnsupportedOperationException("OpenGL 3D volume copy is unavailable: " + reason);
        }
        if (GL.getCapabilities().OpenGL43) {
            GL43C.glCopyImageSubData(
                    source.id, GL12C.GL_TEXTURE_3D, command.source().baseMipLevel(),
                    command.sourceX(), command.sourceY(), command.sourceZ(),
                    destination.id, GL12C.GL_TEXTURE_3D, command.destination().baseMipLevel(),
                    command.destinationX(), command.destinationY(), command.destinationZ(),
                    command.width(), command.height(), command.depth());
        } else {
            ARBCopyImage.glCopyImageSubData(
                    source.id, GL12C.GL_TEXTURE_3D, command.source().baseMipLevel(),
                    command.sourceX(), command.sourceY(), command.sourceZ(),
                    destination.id, GL12C.GL_TEXTURE_3D, command.destination().baseMipLevel(),
                    command.destinationX(), command.destinationY(), command.destinationZ(),
                    command.width(), command.height(), command.depth());
        }
        stats.storageVolumeCopy(command.width(), command.height(), command.depth(), source.descriptor().format().blockSize());
    }

    @Override
    public void clearStorageVolume(VolumeClearCommand command) {
        requireOpen();
        if (command == null) throw new IllegalArgumentException("command");
        command.target().requireValid();
        if (!(command.target().volume() instanceof GlStorageVolume volume)) {
            throw new RhiResourceOwnershipException("Volume clear target does not belong to the active OpenGL backend");
        }
        RhiFeatureSupport clear = queryStorageVolumeCapabilities(volume.descriptor()).clear();
        if (!clear.supported()) {
            throw new UnsupportedOperationException("OpenGL 3D volume clear is unavailable: " + clear.reason());
        }
        command.value().validateKind(volume.descriptor().format());
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(16);
            int glType;
            switch (command.value().kind()) {
                case FLOAT -> {
                    data.putFloat(command.value().floatX()).putFloat(command.value().floatY())
                            .putFloat(command.value().floatZ()).putFloat(command.value().floatW());
                    glType = GL11C.GL_FLOAT;
                }
                case SIGNED_INT -> {
                    data.putInt(command.value().x()).putInt(command.value().y())
                            .putInt(command.value().z()).putInt(command.value().w());
                    glType = GL11C.GL_INT;
                }
                case UNSIGNED_INT -> {
                    data.putInt(command.value().x()).putInt(command.value().y())
                            .putInt(command.value().z()).putInt(command.value().w());
                    glType = GL11C.GL_UNSIGNED_INT;
                }
                default -> throw new IllegalStateException("Unexpected clear kind");
            }
            data.flip();
            int externalFormat = GlConst.toGlExternalId(volume.descriptor().format());
            RhiVolumeSubresource range = command.target();
            for (int i = 0; i < range.mipLevels(); i++) {
                int mip = range.baseMipLevel() + i;
                if (GL.getCapabilities().OpenGL44) {
                    GL44C.glClearTexSubImage(volume.id, mip, 0, 0, 0,
                            volume.descriptor().mipWidth(mip), volume.descriptor().mipHeight(mip),
                            volume.descriptor().mipDepth(mip), externalFormat, glType, data);
                } else {
                    ARBClearTexture.glClearTexSubImage(volume.id, mip, 0, 0, 0,
                            volume.descriptor().mipWidth(mip), volume.descriptor().mipHeight(mip),
                            volume.descriptor().mipDepth(mip), externalFormat, glType, data);
                }
            }
        }
        stats.storageVolumeClear(command.target().mipLevels());
    }

    @Override
    public RhiComputePipeline createComputePipeline(ComputePipelineDescriptor descriptor) {
        requireOpen();
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        if (!RhiCapabilities.current().nativeComputeSubmission()) {
            throw new UnsupportedOperationException("Native OpenGL compute backend is unavailable");
        }
        if (descriptor.resources().count(ShaderResourceKind.UNIFORM_BUFFER) != 0)
            throw new IllegalArgumentException("Compute dispatch has no uniform-buffer binding contract");
        validateResourceLayout(descriptor.resources(), "OpenGL compute");

        String source = CombatantShaderSources.loadNativeStage(
                Minecraft.getInstance().getResourceManager(), descriptor.shader(), CombatantShaderSources.COMPUTE_EXTENSION);
        String cacheKey = GlShaderProgramCache.keyForStages("native-compute",
                List.of(new GlShaderProgramCache.StageSource(GL43C.GL_COMPUTE_SHADER, source)));
        int cached = loadCachedProgram(cacheKey);
        if (cached != 0) return new GlComputePipeline(descriptor, cached);
        int computeShader = compileStage(GL43C.GL_COMPUTE_SHADER, source, descriptor.shader());
        int program = 0;
        try {
            program = linkProgram(descriptor.label(), computeShader);
            GlShaderProgramCache.captureProgram(cacheKey, program);
            return new GlComputePipeline(descriptor, program);
        } catch (RuntimeException | Error t) {
            if (program != 0) GL20C.glDeleteProgram(program);
            throw t;
        } finally {
            GL20C.glDeleteShader(computeShader);
        }
    }

    @Override
    public RhiPatchPipeline createPatchPipeline(PatchPipelineDescriptor descriptor) {
        return createNativeGraphicsPipeline(descriptor);
    }

    @Override
    public RhiMeshPipeline createMeshPipeline(MeshPipelineDescriptor descriptor) {
        return createNativeGraphicsPipeline(descriptor);
    }

    private GlPatchPipeline createNativeGraphicsPipeline(NativeGraphicsDescriptor descriptor) {
        requireOpen();
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        RhiCapabilities caps = RhiCapabilities.current();
        if (descriptor.controlPoints() > 0 && !caps.nativeTessellationSubmission()) {
            throw new UnsupportedOperationException("Native OpenGL tessellation backend is unavailable");
        }
        if (descriptor.geometryShader() != null && !caps.nativeGeometrySubmission()) {
            throw new UnsupportedOperationException("Patch pipeline requests geometry stage but it is unsupported");
        }
        validateResourceLayout(descriptor.resources(), "OpenGL patch");

        var rm = Minecraft.getInstance().getResourceManager();
        String vertexSource = CombatantShaderSources.load(rm, descriptor.vertexShader(),
                com.mojang.renderpearl.api.pipeline.ShaderType.VERTEX);
        String tessControlSource = descriptor.controlPoints() > 0
                ? CombatantShaderSources.loadNativeStage(rm, descriptor.tessControlShader(),
                        CombatantShaderSources.TESS_CONTROL_EXTENSION) : null;
        String tessEvaluationSource = descriptor.controlPoints() > 0
                ? CombatantShaderSources.loadNativeStage(rm, descriptor.tessEvaluationShader(),
                        CombatantShaderSources.TESS_EVALUATION_EXTENSION) : null;
        String geometrySource = descriptor.geometryShader() != null
                ? CombatantShaderSources.loadNativeStage(rm, descriptor.geometryShader(),
                        CombatantShaderSources.GEOMETRY_EXTENSION) : null;
        String fragmentSource = CombatantShaderSources.load(rm, descriptor.fragmentShader(),
                com.mojang.renderpearl.api.pipeline.ShaderType.FRAGMENT);
        List<GlShaderProgramCache.StageSource> stageSources = new ArrayList<>(5);
        stageSources.add(new GlShaderProgramCache.StageSource(GL20C.GL_VERTEX_SHADER, vertexSource));
        if (tessControlSource != null) {
            stageSources.add(new GlShaderProgramCache.StageSource(GL40C.GL_TESS_CONTROL_SHADER, tessControlSource));
            stageSources.add(new GlShaderProgramCache.StageSource(GL40C.GL_TESS_EVALUATION_SHADER, tessEvaluationSource));
        }
        if (geometrySource != null) {
            stageSources.add(new GlShaderProgramCache.StageSource(GL32C.GL_GEOMETRY_SHADER, geometrySource));
        }
        stageSources.add(new GlShaderProgramCache.StageSource(GL20C.GL_FRAGMENT_SHADER, fragmentSource));
        String cacheKey = GlShaderProgramCache.keyForStages("native-graphics", stageSources);
        int cached = loadCachedProgram(cacheKey);
        if (cached != 0) return new GlPatchPipeline(descriptor, cached);

        int vs = 0;
        int tcs = 0;
        int tes = 0;
        int gs = 0;
        int fs = 0;
        int program = 0;
        try {
            vs = compileStage(GL20C.GL_VERTEX_SHADER, vertexSource, descriptor.vertexShader());
            if (tessControlSource != null) {
                tcs = compileStage(GL40C.GL_TESS_CONTROL_SHADER, tessControlSource, descriptor.tessControlShader());
                tes = compileStage(GL40C.GL_TESS_EVALUATION_SHADER, tessEvaluationSource,
                        descriptor.tessEvaluationShader());
            }
            if (geometrySource != null) {
                gs = compileStage(GL32C.GL_GEOMETRY_SHADER, geometrySource, descriptor.geometryShader());
            }
            fs = compileStage(GL20C.GL_FRAGMENT_SHADER, fragmentSource, descriptor.fragmentShader());
            program = linkProgram(descriptor.label(), vs, tcs, tes, gs, fs);
            GlShaderProgramCache.captureProgram(cacheKey, program);
            return new GlPatchPipeline(descriptor, program);
        } catch (RuntimeException | Error t) {
            if (program != 0) GL20C.glDeleteProgram(program);
            throw t;
        } finally {
            deleteCompiledStages(vs, tcs, tes, gs, fs, GL20C::glDeleteShader);
        }
    }

    private static int loadCachedProgram(String key) {
        if (key == null) return 0;
        GlShaderProgramCache.CachedProgram cached = GlShaderProgramCache.loadProgram(key);
        if (cached == null) return 0;
        int program = GL20C.glCreateProgram();
        if (GlShaderProgramCache.uploadBinary(program, cached)) return program;
        GL20C.glDeleteProgram(program);
        GlShaderProgramCache.discardProgram(key);
        return 0;
    }

    @Override
    public void dispatch(ComputeDispatchCommand command) {
        requireOpen();
        if (command == null) throw new IllegalArgumentException("command");
        if (!(command.pipeline() instanceof GlComputePipeline pipeline) || pipeline.closed) {
            throw new IllegalArgumentException("Compute pipeline does not belong to the active OpenGL backend");
        }
        pipeline.resources().validateBindings(command.storageBindings(), command.sampledTextures(), command.storageImages(), command.storageVolumes(), command.sampledVolumes(), List.of());

        validateImageUnitBindings(command.storageImages(), command.storageVolumes());
        validateSampledBindings(command.sampledTextures(), command.sampledVolumes());
        dispatchScratch.captureSampledTextures(command.sampledTextures());
        dispatchScratch.captureSampledVolumes(command.sampledVolumes());
        dispatchScratch.captureImageUnits(command.storageImages(), command.storageVolumes());
        dispatchScratch.captureStorage(command.storageBindings());
        try {
            GL20C.glUseProgram(pipeline.program);
            int bound = bindStorage(command.storageBindings());
            bindSampledTextures(command.sampledTextures());
            bindSampledVolumes(command.sampledVolumes());
            bindStorageImages(command.storageImages());
            bindStorageVolumes(command.storageVolumes());
            GL43C.glDispatchCompute(command.groupsX(), command.groupsY(), command.groupsZ());
            stats.computeDispatch(command.groupsX(), command.groupsY(), command.groupsZ(), bound);
        } finally {
            dispatchScratch.restoreStorage();
            dispatchScratch.restoreSampledVolumes();
            dispatchScratch.restoreSampledTextures();
            dispatchScratch.restoreImageUnits();
            GlNativeStateTracker.restoreBlaze3dProgram();
        }
    }

    @Override
    public void barrier(RhiResourceBarrier barrier) {
        requireOpen();
        if (barrier == null) throw new IllegalArgumentException("barrier");
        validateBarrierResources(barrier);
        GLCapabilities caps = GL.getCapabilities();
        int bits = memoryBarrierBits(barrier, caps);
        if (bits == 0) return;
        if (!requiresMemoryBarrier(barrier, caps)) return;
        GL42C.glMemoryBarrier(bits);
        stats.advancedShaderBarrier();
    }

    static boolean requiresMemoryBarrier(RhiResourceBarrier barrier, GLCapabilities caps) {
        if ((caps.OpenGL42 || caps.GL_ARB_shader_image_load_store || caps.GL_ARB_shader_storage_buffer_object)
                && caps.glMemoryBarrier != 0L) return true;
        boolean shaderStorage = !barrier.buffers().isEmpty() || !barrier.images().isEmpty()
                || barrier.volumes().stream().anyMatch(volume -> volume.descriptor().storage())
                || barrier.sourceAccess().storage() || barrier.destinationAccess().storage();
        if (shaderStorage || barrier.sourceStage() == RhiResourceBarrier.Stage.COMPUTE
                || barrier.destinationStage() == RhiResourceBarrier.Stage.COMPUTE) {
            throw new UnsupportedOperationException("OpenGL shader memory barriers are unavailable");
        }
        // Raster and transfer writes are ordered without shader-memory barriers on baseline GL.
        return false;
    }

    @Override
    public void drawPatches(PatchDrawCommand command) {
        drawPatches(command, false);
    }

    void drawOrderedMesh(PatchDrawCommand command) {
        drawPatches(command, true);
    }

    private void drawPatches(PatchDrawCommand command, boolean ordered) {
        requireOpen();
        if (command == null) throw new IllegalArgumentException("command");
        if (!(command.pipeline() instanceof GlPatchPipeline pipeline) || pipeline.closed) {
            throw new IllegalArgumentException("Patch pipeline does not belong to the active OpenGL backend");
        }
        List<GlTextureView> colors = new ArrayList<>(command.colorAttachments().size());
        for (GpuTextureView view : command.colorAttachments()) {
            if (!(view instanceof GlTextureView color) || color.isClosed()) {
                throw new IllegalArgumentException("OpenGL patch targets must be live GlTextureView objects");
            }
            colors.add(color);
        }
        if (colors.size() != pipeline.descriptor.colorFormats().size()) {
            throw new IllegalArgumentException("Patch color attachment count mismatch: pipeline="
                    + pipeline.descriptor.colorFormats().size() + " draw=" + colors.size());
        }
        GlTextureView color0 = colors.get(0);
        NativeDrawScissor scissor = command.scissor() == null ? null
                : command.scissor().intersectTarget(color0.getWidth(0), color0.getHeight(0));
        for (int i = 0; i < colors.size(); i++) {
            GlTextureView color = colors.get(i);
            GpuTexture colorTexture = textureOf(color);
            if (colorTexture.getFormat() != pipeline.descriptor.colorFormats().get(i)) {
                throw new IllegalArgumentException("Patch color format mismatch at attachment " + i + ": expected="
                        + pipeline.descriptor.colorFormats().get(i) + " actual=" + colorTexture.getFormat());
            }
            if (color.getWidth(0) != color0.getWidth(0) || color.getHeight(0) != color0.getHeight(0)) {
                throw new IllegalArgumentException("Patch color attachments must have identical dimensions");
            }
        }
        GlTextureView depth = null;
        if (command.depthAttachment() != null) {
            if (!(command.depthAttachment() instanceof GlTextureView glDepth) || glDepth.isClosed()) {
                throw new IllegalArgumentException("OpenGL patch depth target must be a live GlTextureView");
            }
            depth = glDepth;
        }
        if (pipeline.descriptor.depthMode() != AdvancedDepthMode.DISABLED) {
            if (depth == null) throw new IllegalArgumentException("Patch pipeline requires a depth attachment");
            GpuTexture depthTexture = textureOf(depth);
            if (depthTexture.getFormat() != pipeline.descriptor.depthFormat()) {
                throw new IllegalArgumentException("Patch depth format mismatch: expected="
                        + pipeline.descriptor.depthFormat() + " actual=" + depthTexture.getFormat());
            }
            if (depth.getWidth(0) != color0.getWidth(0) || depth.getHeight(0) != color0.getHeight(0)) {
                throw new IllegalArgumentException("Patch color/depth dimensions differ");
            }
        }
        PatchDrawCommand.ResolvedTables tables = command.resolveTables(this);
        List<StorageBinding> storage = tables == null ? command.storageBindings() : tables.storage();
        List<SampledTextureBinding> sampled = tables == null ? command.sampledTextures() : tables.sampled();
        pipeline.resources().validateBindings(storage, sampled, command.storageImages(), List.of(),
                command.sampledVolumes(), command.uniformBindings());
        validateUniformRanges(command.uniformBindings());
        if (ordered) {
            for (SampledTextureBinding binding : sampled) {
                if (binding.texture().texture() == textureOf(color0))
                    throw new IllegalArgumentException("Native draw samples its color attachment");
            }
        }
        if (scissor != null && scissor.empty()) return;
        DynamicMeshWrites.flushPending();
        if (command.indirectCommands() != null && !RhiCapabilities.current().drawIndirect()) {
            throw new UnsupportedOperationException("OpenGL indirect drawing is unavailable");
        }

        GpuMeshHandle mesh = command.mesh();
        mesh.validateForDraw(command.label());
        if (!(mesh.vertexBuffer() instanceof IGlBufferAccess vertex)
                || !(mesh.indexBuffer() instanceof IGlBufferAccess index)) {
            throw new IllegalArgumentException("Patch mesh is not backed by Mojang GlBuffer objects");
        }
        var format = pipeline.descriptor.vertexLayout().nativeFormat();
        if (mesh.vertexStride() > 0 && mesh.vertexStride() != format.getVertexSize()) {
            throw new IllegalArgumentException("Patch mesh stride " + mesh.vertexStride()
                    + " does not match pipeline vertex format stride " + format.getVertexSize());
        }

        IGlBackendInfo backend = GlBackendAccess.current();
        if (backend == null) throw new IllegalStateException("Mojang OpenGL backend is unavailable");
        int fbo = backend.combatant$frameBufferCache().getFbo(
                backend.combatant$directStateAccess(),
                new ArrayList<FrameBufferAttachment>(colors),
                depth);

        validateImageUnitBindings(command.storageImages(), List.of());
        validateSampledBindings(sampled, command.sampledVolumes());
        dispatchScratch.captureSampledTextures(sampled);
        dispatchScratch.captureSampledVolumes(command.sampledVolumes());
        dispatchScratch.captureImageUnits(command.storageImages(), List.of());

        GlStateManager state = stateManager();
        int previousReadFbo = state.getFrameBuffer(GlConst.GL_READ_FRAMEBUFFER);
        int previousDrawFbo = state.getFrameBuffer(GlConst.GL_DRAW_FRAMEBUFFER);
        int previousCullFace = pipeline.descriptor.cullMode() != AdvancedCullMode.NONE
                ? GL11C.glGetInteger(GL11C.GL_CULL_FACE_MODE)
                : 0;
        boolean scissorWasEnabled = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        dispatchScratch.captureStorage(storage);
        dispatchScratch.capturePatchState(pipeline.controlPoints() > 0);
        try (GlNativeDrawState drawState = GlNativeDrawState.capture(
                scissor, ordered, pipeline.descriptor.colorFormats().size());
             GlUniformState uniformState = captureUniformState(command.uniformBindings())) {
            state._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, fbo);
            GL11C.glViewport(0, 0, color0.getWidth(0), color0.getHeight(0));
            GlNativeStateTracker.markNativeGraphicsMutation();
            drawState.apply(scissor, color0.getHeight(0));
            applyRasterState(pipeline.descriptor);
            GL20C.glUseProgram(pipeline.program);
            bindStorage(storage);
            bindUniforms(command.uniformBindings());
            bindSampledTextures(sampled);
            bindSampledVolumes(command.sampledVolumes());
            bindStorageImages(command.storageImages());

            // The old VertexArrayCache no longer exists in RenderPearl 26.3. Native tessellation
            // owns its VAO independently of RenderPearl ordinary graphics pipelines.
            int previousVao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
            int previousArrayBuffer = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
            try {
                GL30C.glBindVertexArray(pipeline.vao);
                GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, vertex.combatant$glBufferHandle());
                GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, index.combatant$glBufferHandle());
                for (var element : format.getElements()) {
                    int location = GL20C.glGetAttribLocation(pipeline.program, element.name());
                    if (location < 0) continue; // Compiler removed an unused attribute.
                    var gpuFormat = element.format();
                    var type = gpuFormat.componentType();
                    if (type == com.mojang.renderpearl.api.GpuFormat.ComponentType.UINT_8
                            || type == com.mojang.renderpearl.api.GpuFormat.ComponentType.SINT_8
                            || type == com.mojang.renderpearl.api.GpuFormat.ComponentType.UINT_16
                            || type == com.mojang.renderpearl.api.GpuFormat.ComponentType.SINT_16
                            || type == com.mojang.renderpearl.api.GpuFormat.ComponentType.UINT_32
                            || type == com.mojang.renderpearl.api.GpuFormat.ComponentType.SINT_32) {
                        GL30C.glVertexAttribIPointer(location, gpuFormat.componentCount(),
                                GlConst.toGlType(gpuFormat), format.getVertexSize(), element.offset());
                    } else {
                        GL20C.glVertexAttribPointer(location, gpuFormat.componentCount(),
                                GlConst.toGlType(gpuFormat), GlConst.isFormatNormalized(gpuFormat),
                                format.getVertexSize(), element.offset());
                    }
                    GL20C.glEnableVertexAttribArray(location);
                }
                int topology = pipeline.controlPoints() > 0 ? GL40C.GL_PATCHES : GL11C.GL_TRIANGLES;
                if (pipeline.controlPoints() > 0) GL40C.glPatchParameteri(GL40C.GL_PATCH_VERTICES, pipeline.controlPoints());
                boolean multiIndirect = command.indirectCommands() != null
                        && command.indirectDrawCount() > 1 && RhiCapabilities.current().multiDrawIndirect();
                if (command.indirectCommands() != null) {
                    if (!(command.indirectCommands() instanceof GlStorageBuffer indirect))
                        throw new IllegalArgumentException("Indirect buffer belongs to a different GPU backend");
                    int previousIndirect = GL11C.glGetInteger(GL40C.GL_DRAW_INDIRECT_BUFFER_BINDING);
                    try {
                        GL15C.glBindBuffer(GL40C.GL_DRAW_INDIRECT_BUFFER, indirect.id);
                        if (multiIndirect) {
                            GL43C.glMultiDrawElementsIndirect(topology, glIndexType(mesh.indexType()),
                                    command.indirectOffset(), command.indirectDrawCount(), command.indirectStrideBytes());
                        } else {
                            for (int draw = 0; draw < command.indirectDrawCount(); draw++) {
                                GL40C.glDrawElementsIndirect(topology, glIndexType(mesh.indexType()),
                                        command.indirectOffset() + (long) draw * command.indirectStrideBytes());
                            }
                        }
                    } finally {
                        GL15C.glBindBuffer(GL40C.GL_DRAW_INDIRECT_BUFFER, previousIndirect);
                    }
                } else {
                    GL32C.glDrawElementsInstancedBaseVertex(topology, mesh.indexCount(), glIndexType(mesh.indexType()),
                            (long) mesh.firstIndex() * mesh.indexType().bytes, command.instanceCount(), mesh.baseVertex());
                }
                if (multiIndirect) {
                    stats.multiDrawCall(command.indirectDrawCount());
                } else {
                    for (int draw = 0; draw < (command.indirectCommands() == null
                            ? 1 : command.indirectDrawCount()); draw++) stats.drawCall();
                }
            } finally {
                GL30C.glBindVertexArray(previousVao);
                GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, previousArrayBuffer);
            }
        } finally {
            dispatchScratch.restorePatchState();
            dispatchScratch.restoreStorage();
            dispatchScratch.restoreSampledVolumes();
            dispatchScratch.restoreSampledTextures();
            dispatchScratch.restoreImageUnits();
            if (previousCullFace != 0) GL11C.glCullFace(previousCullFace);
            if (scissorWasEnabled) state._enableScissorTest();
            GlNativeStateTracker.restoreBlaze3dProgram();
            restoreFramebufferBindings(previousReadFbo, previousDrawFbo, state::_glBindFramebuffer);
        }
    }

    private static GpuTexture textureOf(GlTextureView view) {
        return (GpuTexture) view.texture();
    }

    private static GlStateManager stateManager() {
        IGlBackendInfo backend = GlBackendAccess.current();
        if (backend == null) throw new IllegalStateException("Mojang OpenGL backend is unavailable");
        return backend.combatant$stateManager();
    }

    @FunctionalInterface
    interface IntBiConsumer {
        void accept(int first, int second);
    }

    static void deleteCompiledStages(int vs, int tcs, int tes, int gs, int fs, IntConsumer deleteShader) {
        int[] handles = {vs, tcs, tes, gs, fs};
        for (int handle : handles) {
            if (handle != 0) {
                deleteShader.accept(handle);
            }
        }
    }

    static void restoreFramebufferBindings(int previousReadFbo, int previousDrawFbo, IntBiConsumer binder) {
        if (previousReadFbo == previousDrawFbo) {
            binder.accept(GlConst.GL_FRAMEBUFFER, previousReadFbo);
            return;
        }
        binder.accept(GlConst.GL_READ_FRAMEBUFFER, previousReadFbo);
        binder.accept(GlConst.GL_DRAW_FRAMEBUFFER, previousDrawFbo);
    }

    @Override
    public void drawMeshIndirect(MeshIndirectDrawCommand command) {
        if (command == null) throw new IllegalArgumentException("command");
        drawPatches(new PatchDrawCommand(command.label(), command.pipeline(),
                List.of(command.colorAttachment()), null, command.mesh(),
                command.storageBindings(), command.sampledTextures(), List.of(), List.of(),
                command.indirectCommands(), command.indirectOffset(),
                command.drawCount(), command.strideBytes()));
    }

    @Override
    public void close() {
        closed = true;
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("OpenGL advanced shader backend is closed");
    }

    private static int compileStage(int type, String source, Identifier id) {
        int shader = GL20C.glCreateShader(type);
        GL20C.glShaderSource(shader, source);
        GL20C.glCompileShader(shader);
        if (GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS) == 0) {
            String log = GL20C.glGetShaderInfoLog(shader);
            GL20C.glDeleteShader(shader);
            throw new IllegalStateException("Native shader compile failed for " + id + ":\n" + log);
        }
        return shader;
    }

    private static int linkProgram(String label, int... stages) {
        int program = GL20C.glCreateProgram();
        GlShaderProgramCache.requestRetrievable(program);
        for (int stage : stages) if (stage != 0) GL20C.glAttachShader(program, stage);
        GL20C.glLinkProgram(program);
        if (GL20C.glGetProgrami(program, GL20C.GL_LINK_STATUS) == 0) {
            String log = GL20C.glGetProgramInfoLog(program);
            GL20C.glDeleteProgram(program);
            throw new IllegalStateException("Native program link failed for " + label + ":\n" + log);
        }
        for (int stage : stages) if (stage != 0) GL20C.glDetachShader(program, stage);
        return program;
    }

    private static void validateResourceLayout(ShaderResourceLayout layout, String owner) {
        RhiCapabilities caps = RhiCapabilities.current();
        for (ShaderResourceSlot slot : layout.slots()) {
            if (slot.kind() == ShaderResourceKind.STORAGE_BUFFER && !caps.shaderStorageBuffers()) {
                throw new UnsupportedOperationException(owner + " requires OpenGL shader storage buffer support");
            }
            if ((slot.kind() == ShaderResourceKind.STORAGE_IMAGE || slot.kind() == ShaderResourceKind.STORAGE_VOLUME)
                    && !caps.imageLoadStore()) {
                throw new UnsupportedOperationException(owner + " requires OpenGL image load/store support");
            }
        }
    }

    /** Save state changed by a native pass, including the previous scissor box, not only its enable bit. */
    private record GlNativeDrawState(MemoryStack stack, java.nio.IntBuffer scissorBox,
                                     boolean scissorEnabled, boolean ordered,
                                     boolean stencilEnabled, boolean alphaToCoverage,
                                     int colorAttachmentCount, int[] colorMasks,
                                     int[] blendRgbs, int[] blendAlphas,
                                     boolean indexedBlend) implements AutoCloseable {
        static GlNativeDrawState capture(NativeDrawScissor scissor, boolean ordered, int colorAttachmentCount) {
            MemoryStack stack = MemoryStack.stackPush();
            try {
                boolean enabled = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
                java.nio.IntBuffer box = scissor != null ? stack.mallocInt(4) : null;
                if (box != null) GL11C.glGetIntegerv(GL11C.GL_SCISSOR_BOX, box);
                boolean indexedBlend = ordered && GL.getCapabilities().OpenGL40;
                boolean indexedColorMask = ordered && GL.getCapabilities().OpenGL30;
                int count = Math.max(1, colorAttachmentCount);
                int[] masks = ordered ? new int[count] : null;
                int[] rgbs = ordered ? new int[count] : null;
                int[] alphas = ordered ? new int[count] : null;
                if (ordered) {
                    var color = stack.malloc(4);
                    for (int i = 0; i < count; i++) {
                        if (indexedColorMask) {
                            GL30C.glGetBooleani_v(GL11C.GL_COLOR_WRITEMASK, i, color);
                        } else {
                            GL11C.glGetBooleanv(GL11C.GL_COLOR_WRITEMASK, color);
                        }
                        int mask = 0;
                        for (int c = 0; c < 4; c++) if (color.get(c) != 0) mask |= 1 << c;
                        masks[i] = mask;
                        if (indexedBlend || i == 0) {
                            rgbs[i] = indexedBlend ? GL30C.glGetIntegeri(GL20C.GL_BLEND_EQUATION_RGB, i)
                                    : GL11C.glGetInteger(GL20C.GL_BLEND_EQUATION_RGB);
                            alphas[i] = indexedBlend ? GL30C.glGetIntegeri(GL20C.GL_BLEND_EQUATION_ALPHA, i)
                                    : GL11C.glGetInteger(GL20C.GL_BLEND_EQUATION_ALPHA);
                        } else {
                            rgbs[i] = rgbs[0];
                            alphas[i] = alphas[0];
                        }
                    }
                }
                return new GlNativeDrawState(stack, box, enabled, ordered,
                        ordered && GL11C.glIsEnabled(GL11C.GL_STENCIL_TEST),
                        ordered && GL11C.glIsEnabled(GL13C.GL_SAMPLE_ALPHA_TO_COVERAGE),
                        count, masks, rgbs, alphas, indexedBlend);
            } catch (RuntimeException | Error failure) {
                stack.close();
                throw failure;
            }
        }

        void apply(NativeDrawScissor scissor, int targetHeight) {
            GlStateManager state = stateManager();
            if (scissor == null) {
                state._disableScissorTest();
            } else {
                GL11C.glScissor(scissor.x(), scissor.glY(targetHeight), scissor.width(), scissor.height());
                state._enableScissorTest();
            }
            if (ordered) {
                // Foreign renderers may have left stencil testing enabled. This draw owns no stencil attachment.
                if (stencilEnabled) GL11C.glDisable(GL11C.GL_STENCIL_TEST);
                GlNativeStateTracker.sampleAlphaToCoverage(false);
                for (int i = 0; i < colorAttachmentCount; i++) {
                    state._colorMask(i, 15);
                }
                if (indexedBlend) {
                    for (int i = 0; i < colorAttachmentCount; i++) {
                        GL40C.glBlendEquationSeparatei(i, GL14C.GL_FUNC_ADD, GL14C.GL_FUNC_ADD);
                    }
                } else {
                    GL20C.glBlendEquationSeparate(GL14C.GL_FUNC_ADD, GL14C.GL_FUNC_ADD);
                }
            }
        }

        @Override public void close() {
            try {
                GlStateManager state = stateManager();
                if (scissorBox != null)
                    GL11C.glScissor(scissorBox.get(0), scissorBox.get(1), scissorBox.get(2), scissorBox.get(3));
                if (scissorEnabled) state._enableScissorTest();
                else state._disableScissorTest();
                if (ordered) {
                    for (int i = 0; i < colorAttachmentCount; i++) {
                        state._colorMask(i, colorMasks[i]);
                    }
                    if (indexedBlend) {
                        for (int i = 0; i < colorAttachmentCount; i++) {
                            GL40C.glBlendEquationSeparatei(i, blendRgbs[i], blendAlphas[i]);
                        }
                    } else {
                        GL20C.glBlendEquationSeparate(blendRgbs[0], blendAlphas[0]);
                    }
                    if (stencilEnabled) GL11C.glEnable(GL11C.GL_STENCIL_TEST);
                    GlNativeStateTracker.sampleAlphaToCoverage(alphaToCoverage);
                }
            } finally {
                stack.close();
            }
        }
    }

    private void validateUniformRanges(List<NativeUniformBinding> uniforms) {
        if (uniforms.isEmpty()) return;
        if (uniformAlignment == 0) {
            uniformAlignment = Math.max(1, GL11C.glGetInteger(GL31C.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT));
            maxUniformRange = GL11C.glGetInteger(GL31C.GL_MAX_UNIFORM_BLOCK_SIZE);
            maxUniformBindings = GL11C.glGetInteger(GL31C.GL_MAX_UNIFORM_BUFFER_BINDINGS);
        }
        for (NativeUniformBinding binding : uniforms) {
            binding.validateRange(uniformAlignment, maxUniformRange);
            if (!(binding.slice().buffer() instanceof IGlBufferAccess) || binding.binding() >= maxUniformBindings)
                throw new IllegalArgumentException("Invalid OpenGL uniform binding " + binding.binding());
        }
    }

    private static void bindUniforms(List<NativeUniformBinding> uniforms) {
        for (NativeUniformBinding binding : uniforms) {
            var slice = binding.slice();
            GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, binding.binding(),
                    ((IGlBufferAccess) slice.buffer()).combatant$glBufferHandle(), slice.offset(), slice.length());
        }
    }

    private static GlUniformState captureUniformState(List<NativeUniformBinding> uniforms) {
        if (uniforms.isEmpty()) return null;
        MemoryStack stack = MemoryStack.stackPush();
        try {
            int generic = GL11C.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
            var ids = stack.mallocInt(uniforms.size());
            var offsets = stack.mallocLong(uniforms.size());
            var lengths = stack.mallocLong(uniforms.size());
            for (int i = 0; i < uniforms.size(); i++) {
                int slot = uniforms.get(i).binding();
                ids.put(i, GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, slot));
                offsets.put(i, GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_START, slot));
                lengths.put(i, GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, slot));
            }
            return new GlUniformState(stack, uniforms, generic, ids, offsets, lengths);
        } catch (RuntimeException | Error failure) {
            stack.close();
            throw failure;
        }
    }

    /** Preserve indexed and generic UBO bindings cached by RenderPearl. */
    private record GlUniformState(MemoryStack stack, List<NativeUniformBinding> uniforms,
                                  int generic, java.nio.IntBuffer ids, java.nio.LongBuffer offsets,
                                  java.nio.LongBuffer lengths) implements AutoCloseable {
        @Override public void close() {
            try {
                for (int i = 0; i < uniforms.size(); i++) {
                    int slot = uniforms.get(i).binding(), id = ids.get(i);
                    long length = lengths.get(i);
                    if (id == 0 || length == 0) GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, slot, id);
                    else GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, slot, id, offsets.get(i), length);
                }
            } finally {
                GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, generic);
                stack.close();
            }
        }
    }

    private static int bindStorage(List<StorageBinding> bindings) {
        int count = 0;
        for (int i = 0; i < bindings.size(); i++) {
            StorageBinding binding = bindings.get(i);
            if (!(binding.buffer() instanceof GlStorageBuffer buffer) || buffer.closed) {
                throw new IllegalArgumentException("Storage binding does not belong to the active OpenGL backend");
            }
            if (binding.size() <= 0L) continue;
            GL30C.glBindBufferRange(GL43C.GL_SHADER_STORAGE_BUFFER,
                    binding.binding(), buffer.id, binding.offset(), binding.size());
            count++;
        }
        return count;
    }

    private static void bindSampledTextures(List<SampledTextureBinding> bindings) {
        for (SampledTextureBinding binding : bindings) {
            if (!(binding.texture() instanceof GlTextureView texture) || texture.isClosed()) {
                Object supplied = binding.texture();
                Object suppliedTexture = binding.texture() != null ? binding.texture().texture() : null;
                throw new RhiResourceOwnershipException("Sampled texture does not belong to the active OpenGL backend: "
                        + "binding=" + binding.binding()
                        + " view=" + className(supplied)
                        + " texture=" + className(suppliedTexture)
                        + " closed=" + (binding.texture() != null && binding.texture().isClosed()));
            }
            GpuSampler rawSampler = binding.sampler();
            if (!(rawSampler instanceof IGlSamplerAccess sampler) || rawSampler.isClosed()) {
                throw new RhiResourceOwnershipException("Sampler does not belong to the active OpenGL backend: "
                        + "binding=" + binding.binding()
                        + " sampler=" + className(rawSampler));
            }
            GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + binding.binding());
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture.glId());
            GL33C.glBindSampler(binding.binding(), sampler.combatant$glSamplerId());
        }
    }

    private static void bindSampledVolumes(List<SampledVolumeBinding> bindings) {
        for (SampledVolumeBinding binding : bindings) {
            if (!(binding.view().volume() instanceof GlStorageVolume volume) || volume.isClosed()) {
                throw new RhiResourceOwnershipException("Sampled volume does not belong to the active OpenGL backend: binding="
                        + binding.binding());
            }
            GpuSampler rawSampler = binding.sampler();
            if (!(rawSampler instanceof IGlSamplerAccess sampler) || rawSampler.isClosed()) {
                throw new RhiResourceOwnershipException("Sampler does not belong to the active OpenGL backend: binding="
                        + binding.binding() + " sampler=" + className(rawSampler));
            }
            GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + binding.binding());
            GL11C.glBindTexture(GL12C.GL_TEXTURE_3D, volume.sampledTextureId(binding.view()));
            GL33C.glBindSampler(binding.binding(), sampler.combatant$glSamplerId());
        }
    }

    private int maxCombinedTextureUnits() {
        if (maxCombinedTextureUnits < 0) {
            maxCombinedTextureUnits = GL11C.glGetInteger(GL20C.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS);
        }
        return maxCombinedTextureUnits;
    }

    private int maxImageUnits() {
        if (maxImageUnits < 0) {
            maxImageUnits = GL11C.glGetInteger(GL42C.GL_MAX_IMAGE_UNITS);
        }
        return maxImageUnits;
    }

    private void validateSampledBindings(List<SampledTextureBinding> sampled,
                                         List<SampledVolumeBinding> sampledVolumes) {
        if (sampled.isEmpty() && sampledVolumes.isEmpty()) return;
        int maxUnits = maxCombinedTextureUnits();
        for (int i = 0, count = sampled.size(); i < count; i++) {
            SampledTextureBinding binding = sampled.get(i);
            if (binding.binding() >= maxUnits) {
                throw new IllegalArgumentException("Sampled texture binding " + binding.binding()
                        + " exceeds GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS=" + maxUnits);
            }
        }
        for (int i = 0, count = sampledVolumes.size(); i < count; i++) {
            SampledVolumeBinding binding = sampledVolumes.get(i);
            if (binding.binding() >= maxUnits) {
                throw new IllegalArgumentException("Sampled volume binding " + binding.binding()
                        + " exceeds GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS=" + maxUnits);
            }
        }
    }

    private static String className(Object value) {
        return value == null ? "null" : value.getClass().getName();
    }


    private static void bindStorageImages(List<StorageImageBinding> bindings) {
        for (StorageImageBinding binding : bindings) {
            if (!(binding.image().storageView(binding.mipLevel()) instanceof GlTextureView texture) || texture.isClosed()) {
                throw new IllegalArgumentException("Storage image does not belong to the active OpenGL backend");
            }
            int format = GlConst.toGlInternalId(binding.image().descriptor().format());
            // storageView(mip) is already a one-mip texture view. Image level is relative to that
            // view, therefore it must always be zero here.
            GL42C.glBindImageTexture(binding.binding(), texture.glId(), 0, false, 0,
                    glImageAccess(binding.access()), format);
        }
    }

    private static void bindStorageVolumes(List<StorageVolumeBinding> bindings) {
        for (StorageVolumeBinding binding : bindings) {
            if (!(binding.volume() instanceof GlStorageVolume volume) || volume.isClosed()) {
                throw new IllegalArgumentException("Storage volume does not belong to the active OpenGL backend");
            }
            RhiVolumeView view = binding.view();
            int format = GlConst.toGlInternalId(volume.descriptor().format());
            GL42C.glBindImageTexture(binding.binding(), volume.id, volume.storageMip(view), true, 0,
                    glImageAccess(binding.access()), format);
        }
    }

    private void validateImageUnitBindings(List<StorageImageBinding> images,
                                           List<StorageVolumeBinding> volumes) {
        if (images.isEmpty() && volumes.isEmpty()) return;
        int maxUnits = maxImageUnits();
        for (int i = 0, count = images.size(); i < count; i++) {
            StorageImageBinding binding = images.get(i);
            if (binding.binding() >= maxUnits) {
                throw new IllegalArgumentException("Storage image binding " + binding.binding()
                        + " exceeds GL_MAX_IMAGE_UNITS=" + maxUnits);
            }
        }
        for (int i = 0, count = volumes.size(); i < count; i++) {
            StorageVolumeBinding binding = volumes.get(i);
            if (binding.binding() >= maxUnits) {
                throw new IllegalArgumentException("Storage volume binding " + binding.binding()
                        + " exceeds GL_MAX_IMAGE_UNITS=" + maxUnits);
            }
        }
    }

    /**
     * Reusable primitive state-capture scratch for OpenGL compute dispatches and native patch draws.
     * Avoids allocating sets, lists, and per-unit record wrappers on every dispatch while preserving
     * exact save/restore semantics for Blaze3D/Sodium interoperability.
     */
    static final class DispatchScratch {
        private final int[] viewport = new int[4];
        private int previousPatchVertices;
        private int genericStorage;
        private int storageCount;
        private int[] storageUnit = new int[8];
        private int[] storageBuffer = new int[8];
        private long[] storageOffset = new long[8];
        private long[] storageLength = new long[8];

        private int sampledPrevActive;
        private int sampledCount;
        private int[] sampledUnit = new int[8];
        private int[] sampledTexture = new int[8];
        private int[] sampledSampler = new int[8];

        private int volumePrevActive;
        private int volumeCount;
        private int[] volumeUnit = new int[4];
        private int[] volumeTexture = new int[4];
        private int[] volumeSampler = new int[4];

        private int imageCount;
        private int[] imageUnit = new int[8];
        private int[] imageTexture = new int[8];
        private int[] imageLevel = new int[8];
        private boolean[] imageLayered = new boolean[8];
        private int[] imageLayer = new int[8];
        private int[] imageAccess = new int[8];
        private int[] imageFormat = new int[8];

        static int appendUniqueUnit(int[] units, int count, int unit) {
            for (int i = 0; i < count; i++) {
                if (units[i] == unit) return count;
            }
            units[count] = unit;
            return count + 1;
        }

        void capturePatchState(boolean tessellated) {
            GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
            previousPatchVertices = tessellated ? GL11C.glGetInteger(GL40C.GL_PATCH_VERTICES) : 0;
        }

        void restorePatchState() {
            if (previousPatchVertices > 0) GL40C.glPatchParameteri(GL40C.GL_PATCH_VERTICES, previousPatchVertices);
            GL11C.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }

        void captureStorage(List<StorageBinding> bindings) {
            storageCount = 0;
            int size = bindings.size();
            if (size == 0) return;
            if (size > storageUnit.length) {
                int capacity = Math.max(size, storageUnit.length * 2);
                storageUnit = new int[capacity];
                storageBuffer = new int[capacity];
                storageOffset = new long[capacity];
                storageLength = new long[capacity];
            }
            genericStorage = GL11C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING);
            for (int i = 0; i < size; i++) {
                StorageBinding binding = bindings.get(i);
                if (binding.size() > 0L) storageCount = appendUniqueUnit(storageUnit, storageCount, binding.binding());
            }
            for (int i = 0; i < storageCount; i++) {
                int slot = storageUnit[i];
                storageBuffer[i] = GL30C.glGetIntegeri(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING, slot);
                storageOffset[i] = GL32C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_START, slot);
                storageLength[i] = GL32C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_SIZE, slot);
            }
        }

        void restoreStorage() {
            if (storageCount == 0) return;
            try {
                for (int i = 0; i < storageCount; i++) {
                    int slot = storageUnit[i], id = storageBuffer[i];
                    long length = storageLength[i];
                    if (id == 0 || length == 0L) {
                        GL30C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, slot, id);
                    } else {
                        GL30C.glBindBufferRange(GL43C.GL_SHADER_STORAGE_BUFFER, slot, id, storageOffset[i], length);
                    }
                }
            } finally {
                storageCount = 0;
                // Restoring an indexed binding also changes the generic target.
                GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, genericStorage);
            }
        }

        private void ensureSampledCapacity(int needed) {
            if (sampledUnit.length >= needed) return;
            int cap = Math.max(needed, sampledUnit.length * 2);
            sampledUnit = Arrays.copyOf(sampledUnit, cap);
            sampledTexture = Arrays.copyOf(sampledTexture, cap);
            sampledSampler = Arrays.copyOf(sampledSampler, cap);
        }

        private void ensureVolumeCapacity(int needed) {
            if (volumeUnit.length >= needed) return;
            int cap = Math.max(needed, volumeUnit.length * 2);
            volumeUnit = Arrays.copyOf(volumeUnit, cap);
            volumeTexture = Arrays.copyOf(volumeTexture, cap);
            volumeSampler = Arrays.copyOf(volumeSampler, cap);
        }

        private void ensureImageCapacity(int needed) {
            if (imageUnit.length >= needed) return;
            int cap = Math.max(needed, imageUnit.length * 2);
            imageUnit = Arrays.copyOf(imageUnit, cap);
            imageTexture = Arrays.copyOf(imageTexture, cap);
            imageLevel = Arrays.copyOf(imageLevel, cap);
            imageLayered = Arrays.copyOf(imageLayered, cap);
            imageLayer = Arrays.copyOf(imageLayer, cap);
            imageAccess = Arrays.copyOf(imageAccess, cap);
            imageFormat = Arrays.copyOf(imageFormat, cap);
        }

        void captureSampledTextures(List<SampledTextureBinding> bindings) {
            int size = bindings.size();
            sampledCount = 0;
            if (size == 0) return;
            ensureSampledCapacity(size);
            sampledPrevActive = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
            try {
                for (int i = 0; i < size; i++) {
                    SampledTextureBinding binding = bindings.get(i);
                    int unit = binding.binding();
                    GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + unit);
                    sampledUnit[i] = unit;
                    sampledTexture[i] = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
                    sampledSampler[i] = GL30C.glGetIntegeri(GL33C.GL_SAMPLER_BINDING, unit);
                    sampledCount = i + 1;
                }
            } finally {
                GL13C.glActiveTexture(sampledPrevActive);
            }
        }

        void restoreSampledTextures() {
            int count = sampledCount;
            if (count == 0) return;
            sampledCount = 0;
            try {
                for (int i = 0; i < count; i++) {
                    int unit = sampledUnit[i];
                    GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + unit);
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, sampledTexture[i]);
                    GL33C.glBindSampler(unit, sampledSampler[i]);
                }
            } finally {
                GL13C.glActiveTexture(sampledPrevActive);
            }
        }

        void captureSampledVolumes(List<SampledVolumeBinding> bindings) {
            int size = bindings.size();
            volumeCount = 0;
            if (size == 0) return;
            ensureVolumeCapacity(size);
            volumePrevActive = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
            try {
                for (int i = 0; i < size; i++) {
                    int unit = bindings.get(i).binding();
                    GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + unit);
                    volumeUnit[i] = unit;
                    volumeTexture[i] = GL11C.glGetInteger(GL12C.GL_TEXTURE_BINDING_3D);
                    volumeSampler[i] = GL30C.glGetIntegeri(GL33C.GL_SAMPLER_BINDING, unit);
                    volumeCount = i + 1;
                }
            } finally {
                GL13C.glActiveTexture(volumePrevActive);
            }
        }

        void restoreSampledVolumes() {
            int count = volumeCount;
            if (count == 0) return;
            volumeCount = 0;
            try {
                for (int i = 0; i < count; i++) {
                    int unit = volumeUnit[i];
                    GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + unit);
                    GL11C.glBindTexture(GL12C.GL_TEXTURE_3D, volumeTexture[i]);
                    GL33C.glBindSampler(unit, volumeSampler[i]);
                }
            } finally {
                GL13C.glActiveTexture(volumePrevActive);
            }
        }

        void captureImageUnits(List<StorageImageBinding> images, List<StorageVolumeBinding> volumes) {
            int maxNeeded = images.size() + volumes.size();
            imageCount = 0;
            if (maxNeeded == 0) return;
            ensureImageCapacity(maxNeeded);
            int unique = 0;
            for (int i = 0, size = images.size(); i < size; i++) {
                unique = appendUniqueUnit(imageUnit, unique, images.get(i).binding());
            }
            for (int i = 0, size = volumes.size(); i < size; i++) {
                unique = appendUniqueUnit(imageUnit, unique, volumes.get(i).binding());
            }
            for (int i = 0; i < unique; i++) {
                int unit = imageUnit[i];
                imageTexture[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_NAME, unit);
                imageLevel[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_LEVEL, unit);
                imageLayered[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_LAYERED, unit) != 0;
                imageLayer[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_LAYER, unit);
                imageAccess[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_ACCESS, unit);
                imageFormat[i] = GL30C.glGetIntegeri(GL42C.GL_IMAGE_BINDING_FORMAT, unit);
                imageCount = i + 1;
            }
        }

        void restoreImageUnits() {
            int count = imageCount;
            if (count == 0) return;
            imageCount = 0;
            for (int i = 0; i < count; i++) {
                int texture = imageTexture[i];
                if (texture == 0) {
                    GL42C.glBindImageTexture(imageUnit[i], 0, 0, false, 0, GlConst.GL_READ_ONLY, GlConst.GL_RGBA8);
                } else {
                    GL42C.glBindImageTexture(imageUnit[i], texture, imageLevel[i], imageLayered[i], imageLayer[i],
                            imageAccess[i], imageFormat[i]);
                }
            }
        }
    }

    private static int glImageAccess(StorageAccess access) {
        return switch (access) {
            case READ_ONLY -> GlConst.GL_READ_ONLY;
            case WRITE_ONLY -> GlConst.GL_WRITE_ONLY;
            case READ_WRITE -> GlConst.GL_READ_WRITE;
        };
    }

    private static void validateStorageImageFormat(StorageImageDescriptor descriptor) {
        if (!descriptor.format().hasColorAspect() || descriptor.format().componentCount() == 3) {
            throw new UnsupportedOperationException("OpenGL storage image format is not supported by the conservative RHI contract: "
                    + descriptor.format());
        }
        if (GlConst.toGlInternalId(descriptor.format()) == 0) {
            throw new UnsupportedOperationException("OpenGL has no sized internal format for " + descriptor.format());
        }
    }

    private static void validateBarrierResources(RhiResourceBarrier barrier) {
        for (RhiStorageBuffer resource : barrier.buffers()) {
            if (!(resource instanceof GlStorageBuffer buffer) || buffer.closed) {
                throw new IllegalArgumentException("Barrier buffer does not belong to the active OpenGL backend");
            }
        }
        for (RhiStorageImage resource : barrier.images()) {
            GpuTextureView view = resource.view();
            if (!(view instanceof GlTextureView glView) || glView.isClosed()) {
                throw new IllegalArgumentException("Barrier image does not belong to the active OpenGL backend");
            }
        }
        for (RhiStorageVolume resource : barrier.volumes()) {
            if (!(resource instanceof GlStorageVolume volume) || volume.isClosed()) {
                throw new IllegalArgumentException("Barrier volume does not belong to the active OpenGL backend");
            }
        }
    }

    static int memoryBarrierBits(RhiResourceBarrier barrier, GLCapabilities caps) {
        int bits = memoryBarrierBits(barrier);
        // ALL_BARRIER_BITS is valid on 4.2; an explicit SSBO bit requires 4.3 or the extension.
        if (bits != GL42C.GL_ALL_BARRIER_BITS && !(caps.OpenGL43 || caps.GL_ARB_shader_storage_buffer_object)) {
            bits &= ~GL43C.GL_SHADER_STORAGE_BARRIER_BIT;
        }
        return bits;
    }

    private static int memoryBarrierBits(RhiResourceBarrier barrier) {
        if (!barrier.destinationAccess().coarse()) {
            return typedAccessBits(barrier.destinationAccess());
        }
        boolean hasBuffers = !barrier.buffers().isEmpty();
        boolean hasImages = !barrier.images().isEmpty();
        boolean hasVolumes = !barrier.volumes().isEmpty();
        if (!hasBuffers && !hasImages && !hasVolumes) {
            return switch (barrier.destinationStage()) {
                case COMPUTE -> GL42C.GL_TEXTURE_FETCH_BARRIER_BIT
                        | GL42C.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                        | GL43C.GL_SHADER_STORAGE_BARRIER_BIT
                        | GL42C.GL_UNIFORM_BARRIER_BIT
                        | GL42C.GL_ATOMIC_COUNTER_BARRIER_BIT;
                case VERTEX, FRAGMENT, GRAPHICS -> GL42C.GL_TEXTURE_FETCH_BARRIER_BIT
                        | GL42C.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                        | GL43C.GL_SHADER_STORAGE_BARRIER_BIT
                        | GL42C.GL_FRAMEBUFFER_BARRIER_BIT
                        | GL42C.GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT
                        | GL42C.GL_ELEMENT_ARRAY_BARRIER_BIT
                        | GL42C.GL_UNIFORM_BARRIER_BIT;
                case INDIRECT -> GL42C.GL_COMMAND_BARRIER_BIT;
                case TRANSFER -> GL42C.GL_TEXTURE_UPDATE_BARRIER_BIT | GL42C.GL_BUFFER_UPDATE_BARRIER_BIT;
                case ALL -> GL42C.GL_ALL_BARRIER_BITS;
            };
        }
        int bits = 0;

        if (hasBuffers) bits |= GL43C.GL_SHADER_STORAGE_BARRIER_BIT;
        if (hasImages || hasVolumes) bits |= GL42C.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT;

        boolean canBeSampled = false;
        boolean renderAttachment = false;
        for (RhiStorageImage image : barrier.images()) {
            canBeSampled |= image.descriptor().sampled();
            renderAttachment |= image.descriptor().renderAttachment();
        }
        for (RhiStorageVolume volume : barrier.volumes()) {
            canBeSampled |= volume.descriptor().sampled();
        }
        if (barrier.destinationAccess() != RhiResourceBarrier.Access.WRITE && canBeSampled) {
            bits |= GL42C.GL_TEXTURE_FETCH_BARRIER_BIT;
        }

        switch (barrier.destinationStage()) {
            case INDIRECT -> {
                if (hasBuffers) bits |= GL42C.GL_COMMAND_BARRIER_BIT;
            }
            case TRANSFER -> {
                if (hasBuffers) bits |= GL42C.GL_BUFFER_UPDATE_BARRIER_BIT;
                if (hasImages || hasVolumes) bits |= GL42C.GL_TEXTURE_UPDATE_BARRIER_BIT;
            }
            case VERTEX, FRAGMENT, GRAPHICS -> {
                if (canBeSampled) bits |= GL42C.GL_TEXTURE_FETCH_BARRIER_BIT;
                if (renderAttachment) bits |= GL42C.GL_FRAMEBUFFER_BARRIER_BIT;
                if (hasBuffers) {
                    bits |= GL42C.GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT
                            | GL42C.GL_ELEMENT_ARRAY_BARRIER_BIT;
                }
            }
            case COMPUTE -> { }
            case ALL -> {
                // ALL is a stage scope, not a reason to flush unrelated global GL state.
                if (hasBuffers) bits |= GL42C.GL_COMMAND_BARRIER_BIT | GL42C.GL_BUFFER_UPDATE_BARRIER_BIT;
                if (hasImages || hasVolumes) bits |= GL42C.GL_TEXTURE_UPDATE_BARRIER_BIT;
                if (canBeSampled) bits |= GL42C.GL_TEXTURE_FETCH_BARRIER_BIT;
                if (renderAttachment) bits |= GL42C.GL_FRAMEBUFFER_BARRIER_BIT;
            }
        }
        return bits;
    }

    private static int typedAccessBits(RhiResourceBarrier.Access access) {
        return switch (access) {
            case INDIRECT_READ -> GL42C.GL_COMMAND_BARRIER_BIT;
            case VERTEX_READ -> GL42C.GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT;
            case INDEX_READ -> GL42C.GL_ELEMENT_ARRAY_BARRIER_BIT;
            case UNIFORM_READ -> GL42C.GL_UNIFORM_BARRIER_BIT;
            case SAMPLED_READ -> GL42C.GL_TEXTURE_FETCH_BARRIER_BIT;
            case STORAGE_READ, STORAGE_WRITE, STORAGE_READ_WRITE -> GL43C.GL_SHADER_STORAGE_BARRIER_BIT;
            case ATTACHMENT_READ, ATTACHMENT_WRITE, DEPTH_READ, DEPTH_WRITE -> GL42C.GL_FRAMEBUFFER_BARRIER_BIT;
            case TRANSFER_READ, TRANSFER_WRITE ->
                    GL42C.GL_TEXTURE_UPDATE_BARRIER_BIT | GL42C.GL_BUFFER_UPDATE_BARRIER_BIT;
            case READ, WRITE, READ_WRITE -> 0;
        };
    }

    private static int glIndexType(IndexType type) {
        return type == IndexType.SHORT ? GL11C.GL_UNSIGNED_SHORT : GL11C.GL_UNSIGNED_INT;
    }

    private static void applyRasterState(NativeGraphicsDescriptor descriptor) {
        GlStateManager state = stateManager();
        switch (descriptor.depthMode()) {
            case DISABLED -> {
                state._disableDepthTest();
                state._depthMask(false);
            }
            case READ_ONLY_LEQUAL -> {
                state._enableDepthTest();
                state._depthMask(false);
                state._depthFunc(GL11C.GL_LEQUAL);
            }
            case READ_WRITE_LEQUAL -> {
                state._enableDepthTest();
                state._depthMask(true);
                state._depthFunc(GL11C.GL_LEQUAL);
            }
            case READ_ONLY_GREATER_EQUAL -> {
                state._enableDepthTest();
                state._depthMask(false);
                state._depthFunc(GL11C.GL_GEQUAL);
            }
            case READ_WRITE_GREATER_EQUAL -> {
                state._enableDepthTest();
                state._depthMask(true);
                state._depthFunc(GL11C.GL_GEQUAL);
            }
        }

        int colorAttachmentCount = Math.max(1, descriptor.colorFormats().size());
        switch (descriptor.blendMode()) {
            case OPAQUE -> {
                for (int i = 0; i < colorAttachmentCount; i++) state._disableBlend(i);
            }
            case ALPHA -> {
                for (int i = 0; i < colorAttachmentCount; i++) state._enableBlend(i);
                state._blendFuncSeparate(GL11C.GL_SRC_ALPHA, GL11C.GL_ONE_MINUS_SRC_ALPHA,
                        GL11C.GL_ONE, GL11C.GL_ONE_MINUS_SRC_ALPHA);
            }
            case PREMULTIPLIED_ALPHA -> {
                for (int i = 0; i < colorAttachmentCount; i++) state._enableBlend(i);
                state._blendFuncSeparate(GL11C.GL_ONE, GL11C.GL_ONE_MINUS_SRC_ALPHA,
                        GL11C.GL_ONE, GL11C.GL_ONE_MINUS_SRC_ALPHA);
            }
            case ADDITIVE -> {
                for (int i = 0; i < colorAttachmentCount; i++) state._enableBlend(i);
                state._blendFuncSeparate(GL11C.GL_ONE, GL11C.GL_ONE, GL11C.GL_ONE, GL11C.GL_ONE);
            }
            case ALPHA_ADDITIVE -> {
                for (int i = 0; i < colorAttachmentCount; i++) state._enableBlend(i);
                state._blendFuncSeparate(GL11C.GL_SRC_ALPHA, GL11C.GL_ONE,
                        GL11C.GL_SRC_ALPHA, GL11C.GL_ONE);
            }
        }

        switch (descriptor.cullMode()) {
            case NONE -> state._disableCull();
            case BACK -> {
                state._enableCull();
                GL11C.glCullFace(GL11C.GL_BACK);
            }
            case FRONT -> {
                state._enableCull();
                GL11C.glCullFace(GL11C.GL_FRONT);
            }
        }
    }

    private static final class GlComputePipeline implements RhiComputePipeline {
        private final ComputePipelineDescriptor descriptor;
        private final int program;
        private boolean closed;

        private GlComputePipeline(ComputePipelineDescriptor descriptor, int program) {
            this.descriptor = descriptor;
            this.program = program;
        }

        @Override public String label() { return descriptor.label(); }
        @Override public ShaderResourceLayout resources() { return descriptor.resources(); }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            GL20C.glDeleteProgram(program);
        }
    }

    private static final class GlPatchPipeline implements RhiMeshPipeline {
        private final NativeGraphicsDescriptor descriptor;
        private final int program;
        private final int vao;
        private boolean closed;

        private GlPatchPipeline(NativeGraphicsDescriptor descriptor, int program) {
            this.descriptor = descriptor;
            this.program = program;
            this.vao = GL30C.glGenVertexArrays();
        }

        @Override public String label() { return descriptor.label(); }
        @Override public int controlPoints() { return descriptor.controlPoints(); }
        @Override public ShaderResourceLayout resources() { return descriptor.resources(); }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            GL30C.glDeleteVertexArrays(vao);
            GL20C.glDeleteProgram(program);
        }
    }

    private static final class GlStorageBuffer implements RhiStorageBuffer {
        private final StorageBufferDescriptor descriptor;
        private final boolean dsa;
        private final RhiStats stats;
        private final int id;
        private boolean closed;

        private GlStorageBuffer(StorageBufferDescriptor descriptor, boolean dsa, RhiStats stats) {
            this.descriptor = descriptor;
            this.dsa = dsa;
            this.stats = stats;
            long bytes = descriptor.byteSize();
            if (bytes <= 0L) throw new IllegalArgumentException("Storage buffer byte size must be positive");

            if (dsa) {
                id = ARBDirectStateAccess.glCreateBuffers();
                ARBDirectStateAccess.glNamedBufferData(id, bytes, GL15C.GL_DYNAMIC_DRAW);
            } else {
                id = GL15C.glGenBuffers();
                GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, id);
                GL15C.glBufferData(GL43C.GL_SHADER_STORAGE_BUFFER, bytes, GL15C.GL_DYNAMIC_DRAW);
                GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, 0);
            }
        }

        @Override public StorageBufferDescriptor descriptor() { return descriptor; }

        @Override
        public void upload(ByteBuffer source, long destinationOffset) {
            if (closed) throw new IllegalStateException("Storage buffer is closed: " + descriptor.label());
            if (source == null) throw new IllegalArgumentException("source");
            ByteBuffer data = source.duplicate();
            long bytes = data.remaining();
            descriptor.checkUploadRange(destinationOffset, bytes);
            if (bytes == 0L) return;

            if (dsa) ARBDirectStateAccess.glNamedBufferSubData(id, destinationOffset, data);
            else {
                GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, id);
                GL15C.glBufferSubData(GL43C.GL_SHADER_STORAGE_BUFFER, destinationOffset, data);
                GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, 0);
            }
            stats.storageBufferUpload(bytes);
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            GL15C.glDeleteBuffers(id);
        }
    }
}
