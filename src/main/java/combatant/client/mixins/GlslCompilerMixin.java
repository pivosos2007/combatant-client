/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.blaze3d.pipeline.GlslCompiler;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import combatant.client.render.engine.rhi.shader.PersistentShaderCache;
import combatant.client.render.engine.shader.ShaderSourceGeneration;
import net.minecraft.client.renderer.ShaderDefines;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Mixin(value = GlslCompiler.class, remap = false)
public abstract class GlslCompilerMixin {
    @Inject(method = "compileToSpv", at = @At("HEAD"), cancellable = true, remap = false)
    private void combatant$loadCachedSpirv(String name,
                                            String source,
                                            ShaderType type,
                                            ShaderDefines defines,
                                            ShaderSource includeSource,
                                            DeviceInfo device,
                                            CallbackInfoReturnable<ByteBuffer> cir) {
        String key = combatant$spirvKey(name, source, type, defines, device);
        if (key == null) return;
        byte[] cached = PersistentShaderCache.read("spirv", key);
        if (cached == null) return;
        if (!combatant$validSpirv(cached)) {
            PersistentShaderCache.delete("spirv", key);
            return;
        }
        ByteBuffer buffer = MemoryUtil.memCalloc(cached.length);
        buffer.put(cached).flip();
        cir.setReturnValue(buffer);
    }

    @Inject(method = "compileToSpv", at = @At("RETURN"), remap = false)
    private void combatant$storeSpirv(String name,
                                       String source,
                                       ShaderType type,
                                       ShaderDefines defines,
                                       ShaderSource includeSource,
                                       DeviceInfo device,
                                       CallbackInfoReturnable<ByteBuffer> cir) {
        ByteBuffer returned = cir.getReturnValue();
        if (returned == null) return;
        String key = combatant$spirvKey(name, source, type, defines, device);
        if (key == null) return;
        ByteBuffer copy = returned.duplicate();
        int length = copy.remaining();
        if (length < 20 || (length & 3) != 0) return;
        byte[] bytes = new byte[length];
        copy.get(bytes);
        if (!combatant$validSpirv(bytes)) return;
        PersistentShaderCache.write("spirv", key, bytes, 192L * 1024 * 1024);
    }

    @Unique
    private static @Nullable String combatant$spirvKey(String name,
                                                       String source,
                                                       ShaderType type,
                                                       ShaderDefines defines,
                                                       DeviceInfo device) {
        String generation = ShaderSourceGeneration.current();
        if (generation == null || type == null || source == null || device == null) return null;
        PersistentShaderCache.KeyBuilder builder = new PersistentShaderCache.KeyBuilder()
                .add("schema", "renderpearl-spirv-v2")
                .add("sources", generation)
                .add("name", name)
                .add("source", source)
                .addInt("stage", type.ordinal())
                .add("backend", device.backendName())
                .addBoolean("zeroToOne", device.isZZeroToOne())
                .addBoolean("explicitDepth", device.hintsAndWorkarounds() != null
                        && device.hintsAndWorkarounds().isExplicitDepthRequired())
                .addBoolean("drawParameters", device.features() != null
                        && device.features().shaderDrawParameters());
        if (defines != null) {
            List<Map.Entry<String, String>> values = new ArrayList<>(defines.values().entrySet());
            values.sort(Comparator.comparing(Map.Entry::getKey));
            builder.addInt("defineCount", values.size());
            for (Map.Entry<String, String> entry : values) {
                builder.add("defineKey", entry.getKey()).add("defineValue", entry.getValue());
            }
            List<String> flags = new ArrayList<>(defines.flags());
            flags.sort(String::compareTo);
            builder.addInt("flagCount", flags.size());
            for (String flag : flags) builder.add("flag", flag);
        }
        return builder.build();
    }

    @Unique
    private static boolean combatant$validSpirv(byte[] bytes) {
        if (bytes == null || bytes.length < 20 || (bytes.length & 3) != 0) return false;
        int magic = (bytes[0] & 0xFF) | ((bytes[1] & 0xFF) << 8)
                | ((bytes[2] & 0xFF) << 16) | ((bytes[3] & 0xFF) << 24);
        return magic == 0x07230203;
    }
}
