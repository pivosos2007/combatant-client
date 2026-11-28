/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.uniform.MeshBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

public final class UiDirectTextureBatch {
    private final MeshBuilder texturedTriangles = new MeshBuilder(UiTexturePipelines.UI_TEXTURED);

    public void prewarm() { texturedTriangles.prewarmDefaultCapacity(); }
    public void begin() { UiRenderDispatcher.beginLayer(); texturedTriangles.begin(); }
    public void end() { if (texturedTriangles.isBuilding()) texturedTriangles.end(); }

    public void render(GpuTextureView textureView, GpuSampler sampler) {
        render("u_Texture", textureView, sampler);
    }

    public void render(Identifier textureId) {
        boolean submitted = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || textureId == null) return;
            AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
            if (tex == null) return;
            GpuTextureView view = tex.getTextureView();
            GpuSampler sampler = tex.getSampler();
            if (view == null || sampler == null) return;
            submitted = true;
            render("u_Texture", view, sampler);
        } finally {
            if (!submitted) {
                UiRenderDispatcher.flushLayer();
            }
        }
    }

    public void render(String samplerName, GpuTextureView samplerView, GpuSampler sampler) {
        UiDirectTexturedRenderer.submit(texturedTriangles, samplerName, samplerView, sampler);
    }

    public void texQuad(double x, double y, double width, double height, int argb) {
        texQuad(x, y, width, height, 0, 0, 1, 1, argb);
    }

    public void texQuad(double x, double y, double width, double height,
                        double texX1, double texY1, double texX2, double texY2,
                        int argb) {
        UiRenderDispatcher.record(UiCommandKind.SHAPE);
        if (texturedTriangles == null) return;
        texturedTriangles.alpha = 1.0;
        texturedTriangles.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int i1 = texturedTriangles.vec2(x, y).raw2(texX1, texY1).color(r, g, b, a).next();
        int i2 = texturedTriangles.vec2(x, y + height).raw2(texX1, texY2).color(r, g, b, a).next();
        int i3 = texturedTriangles.vec2(x + width, y + height).raw2(texX2, texY2).color(r, g, b, a).next();
        int i4 = texturedTriangles.vec2(x + width, y).raw2(texX2, texY1).color(r, g, b, a).next();

        texturedTriangles.quad(i1, i2, i3, i4);
    }
}
