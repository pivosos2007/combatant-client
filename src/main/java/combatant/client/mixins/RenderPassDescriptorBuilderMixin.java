/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import combatant.client.render.engine.hdr.HdrRenderPassLayouts;
import combatant.client.render.engine.hdr.HdrScene;
import combatant.client.render.engine.hdr.SceneColor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Vanilla 26.4.x passes name fixed RGBA8_UNORM layouts before binding attachments. When
 * {@code mainRenderTarget()} resolves to Combatant's RGBA16_FLOAT scene target, adapt only
 * that owned attachment slot so RenderPearl's descriptor format checks receive matching data.
 */
@Mixin(value = RenderPassDescriptor.Builder.class, remap = false)
public abstract class RenderPassDescriptorBuilderMixin {
    @Shadow
    @Final
    @Mutable
    private RenderPassLayout layout;

    @Shadow
    private List<RenderPassDescriptor.Attachment> attachments;

    @Inject(
            method = "withAttachment(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor$Attachment;)V",
            at = @At("HEAD")
    )
    private void combatant$adaptHdrAttachmentLayout(RenderPassDescriptor.Attachment attachment, CallbackInfo ci) {
        if (!HdrScene.active() || attachment == null || layout == null || attachments == null) return;
        int index = attachments.size();
        List<GpuFormat> formats = layout.attachmentFormats();
        if (index >= formats.size()) return;
        if (formats.get(index) != GpuFormat.RGBA8_UNORM) return;
        if (attachment.textureView().texture().getFormat() != SceneColor.FORMAT) return;
        if (!HdrScene.ownsColorAttachment(attachment.textureView())) return;
        layout = HdrRenderPassLayouts.withAttachmentFormat(layout, index, SceneColor.FORMAT);
    }
}
