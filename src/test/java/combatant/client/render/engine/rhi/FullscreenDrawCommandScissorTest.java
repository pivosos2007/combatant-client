/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.rhi.pipeline.PipelineKey;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class FullscreenDrawCommandScissorTest {
    @Test
    void builderCarriesOptionalScissorIntoImmutableCommand() {
        GpuTextureView view = view(320, 180);
        RenderPipelineSpec spec = RenderPipelineSpec.builder(PipelineKey.of("combatant:test_fullscreen")).build();
        NativeDrawScissor clip = new NativeDrawScissor(10, 20, 100, 50);
        FullscreenDrawCommand command = FullscreenDrawCommand.builder("test")
                .pipeline(ScreenEffectPipelines.POSTPROCESS_JUMP_SHOCKWAVE)
                .pipelineSpec(spec)
                .colorAttachment(view)
                .scissor(clip)
                .build();
        assertEquals(clip, command.scissor);

        FullscreenDrawCommand full = FullscreenDrawCommand.builder("test")
                .pipeline(ScreenEffectPipelines.POSTPROCESS_JUMP_SHOCKWAVE)
                .pipelineSpec(spec)
                .colorAttachment(view)
                .build();
        assertNull(full.scissor);
    }

    private static GpuTextureView view(int width, int height) {
        GpuTexture texture = (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getFormat" -> GpuFormat.RGBA8_UNORM;
                    case "isClosed" -> false;
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    default -> throw new AssertionError(method);
                });
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    case "isClosed" -> false;
                    case "baseMipLevel" -> 0;
                    case "mipLevels" -> 1;
                    case "texture" -> texture;
                    default -> throw new AssertionError(method);
                });
    }
}
