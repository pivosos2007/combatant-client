/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import com.mojang.renderpearl.backend.opengl.GlDebugLabel;
import com.mojang.renderpearl.backend.opengl.GlPipelineRecompiler;
import com.mojang.renderpearl.backend.opengl.GlProgram;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import combatant.client.render.engine.rhi.backend.gl.GlShaderProgramCache;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Mixin(value = GlPipelineRecompiler.class, remap = false)
public abstract class GlPipelineRecompilerMixin {
    @Shadow private GlStateManager stateManager;
    @Shadow private GlDebugLabel debugLabels;
    @Shadow private boolean drawParametersSupported;
    @Shadow private boolean debugMode;

    @Inject(method = "decompileShaders", at = @At("HEAD"), cancellable = true, remap = false)
    private void combatant$loadDecompiled(CompiledRenderPipeline.CreateInfo info,
                                           CallbackInfoReturnable<Map<SpvModule, String>> cir) {
        String key = GlShaderProgramCache.keyForDecompiled(info, drawParametersSupported, debugMode);
        if (key == null) return;
        int count = info.shaders() == null ? 0 : info.shaders().size();
        List<String> cached = GlShaderProgramCache.loadDecompiled(key, count);
        if (cached == null) return;
        Map<SpvModule, String> result = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) result.put(info.shaders().get(i), cached.get(i));
        cir.setReturnValue(result);
    }

    @Inject(method = "decompileShaders", at = @At("RETURN"), remap = false)
    private void combatant$storeDecompiled(CompiledRenderPipeline.CreateInfo info,
                                            CallbackInfoReturnable<Map<SpvModule, String>> cir) {
        Map<SpvModule, String> result = cir.getReturnValue();
        if (result == null || info.shaders() == null || result.size() != info.shaders().size()) return;
        String key = GlShaderProgramCache.keyForDecompiled(info, drawParametersSupported, debugMode);
        if (key == null) return;
        List<String> sources = new ArrayList<>(info.shaders().size());
        for (SpvModule shader : info.shaders()) {
            String source = result.get(shader);
            if (source == null) return;
            sources.add(source);
        }
        GlShaderProgramCache.storeDecompiled(key, sources);
    }

    @Inject(method = "compileProgram", at = @At("HEAD"), cancellable = true, remap = false)
    private void combatant$loadProgram(CompiledRenderPipeline.CreateInfo info,
                                       Map<SpvModule, String> decompiled,
                                       CallbackInfoReturnable<GlProgram> cir) {
        String key = GlShaderProgramCache.keyForRenderPearlProgram(info);
        if (key == null) return;
        GlShaderProgramCache.CachedProgram cached = GlShaderProgramCache.loadProgram(key);
        if (cached == null) return;
        int programId = GL33C.glCreateProgram();
        if (programId <= 0) return;
        if (!GlShaderProgramCache.uploadBinary(programId, cached)) {
            GL33C.glDeleteProgram(programId);
            GlShaderProgramCache.discardProgram(key);
            return;
        }
        try {
            GlProgram program = GlProgramInvoker.combatant$create(programId, info.name());
            program.setupBindGroupLayouts(stateManager, info.uniforms());
            if (debugLabels != null) debugLabels.applyLabel(program);
            cir.setReturnValue(program);
        } catch (RuntimeException | Error failure) {
            GL33C.glDeleteProgram(programId);
            throw failure;
        }
    }

    @Inject(method = "compileProgram", at = @At("RETURN"), remap = false)
    private void combatant$storeProgram(CompiledRenderPipeline.CreateInfo info,
                                        Map<SpvModule, String> decompiled,
                                        CallbackInfoReturnable<GlProgram> cir) {
        GlProgram program = cir.getReturnValue();
        if (program == null) return;
        String key = GlShaderProgramCache.keyForRenderPearlProgram(info);
        if (key == null) return;
        GlShaderProgramCache.captureProgram(key, program.getProgramId());
    }
}
