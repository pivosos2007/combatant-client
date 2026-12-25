/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.RhiColorAttachment;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Backend-neutral attachment validation and descriptor construction for one render pass.
 *
 * <p>The plan checks that all used color slots and the optional depth attachment have matching
 * extents and that at least one non-empty attachment exists. Unused color slots keep their
 * positions. It does not validate format/sample compatibility (surface/pipeline admission owns
 * that), lifetime, load/store hardware behavior or device capabilities. The descriptor borrows
 * every view without retaining or closing it.</p>
 */
public final class RhiPassAttachmentPlan {
    private final String label;
    private final List<RhiColorAttachment> colors;
    private final GpuTextureView depth;
    private final OptionalDouble clearDepth;
    private final int width;
    private final int height;

    private RhiPassAttachmentPlan(String label, List<RhiColorAttachment> colors, GpuTextureView depth,
                                  OptionalDouble clearDepth, int width, int height) {
        this.label = label;
        this.colors = colors;
        this.depth = depth;
        this.clearDepth = clearDepth;
        this.width = width;
        this.height = height;
    }

    /**
     * Validates attachments and computes the shared render area.
     *
     * @param label diagnostic pass label; null becomes an empty label
     * @param colors ordered color slots, including unused positions; null is rejected
     * @param depth optional depth attachment, or null
     * @param clearDepth optional depth clear request; null becomes empty
     * @return validated immutable plan
     * @throws IllegalArgumentException for null color slots, mismatched dimensions or no used attachment
     */
    public static RhiPassAttachmentPlan validate(String label,
                                                 List<RhiColorAttachment> colors,
                                                 GpuTextureView depth,
                                                 OptionalDouble clearDepth) {
        if (colors == null) throw new IllegalArgumentException("Render pass color attachments are required: " + label);
        for (RhiColorAttachment color : colors) {
            if (color == null) throw new IllegalArgumentException("Null color attachment slot: " + label);
        }
        List<RhiColorAttachment> slots = List.copyOf(colors);
        int width = -1;
        int height = -1;
        for (RhiColorAttachment color : slots) {
            if (color.isUnused()) continue;
            int attachmentWidth = color.view().getWidth(0);
            int attachmentHeight = color.view().getHeight(0);
            if (width < 0) {
                width = attachmentWidth;
                height = attachmentHeight;
            } else if (attachmentWidth != width || attachmentHeight != height) {
                throw new IllegalArgumentException(
                        "Render pass color attachment dimensions differ: expected=" + width + "x" + height
                                + " actual=" + attachmentWidth + "x" + attachmentHeight
                );
            }
        }
        if (depth != null) {
            int depthWidth = depth.getWidth(0);
            int depthHeight = depth.getHeight(0);
            if (width < 0) {
                width = depthWidth;
                height = depthHeight;
            } else if (depthWidth != width || depthHeight != height) {
                throw new IllegalArgumentException(
                        "Render pass depth attachment dimensions differ: expected=" + width + "x" + height
                                + " actual=" + depthWidth + "x" + depthHeight
                );
            }
        }
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Render pass requires at least one non-empty attachment: " + label);
        }
        return new RhiPassAttachmentPlan(label, slots, depth,
                clearDepth == null ? OptionalDouble.empty() : clearDepth, width, height);
    }

    public int width() { return width; }
    public int height() { return height; }
    public String label() { return label; }

    /**
     * Builds the layout matching these slots: physical attachments contain every used color target
     * in slot order followed by the optional depth attachment, while the single subpass retains
     * unused color slot positions as {@code ATTACHMENT_UNUSED}.
     */
    public RenderPassLayout layout(String name) {
        RenderPassLayout.Builder builder = RenderPassLayout.builder(name);
        RenderPassLayout.Builder.Subpass subpass = builder.withSubpass(name);
        for (int slot = 0; slot < colors.size(); slot++) {
            RhiColorAttachment color = colors.get(slot);
            if (color.isUnused()) {
                subpass.withColorAttachment(null, slot);
            } else {
                RenderPassLayout.Builder.Attachment attachment =
                        builder.withAttachment(color.view().texture().getFormat());
                subpass.withColorAttachment(attachment, slot);
            }
        }
        if (depth != null) {
            RenderPassLayout.Builder.Attachment attachment =
                    builder.withAttachment(depth.texture().getFormat());
            subpass.withDepthAttachment(attachment);
        }
        return builder.build();
    }

    /**
     * Builds a render-pass descriptor using the exact RenderPearl 26.4 layout and attachment list.
     * Unused color slots remain subpass placeholders and do not create physical attachments.
     */
    public RenderPassDescriptor build(Supplier<String> label) {
        String name = label != null ? label.get() : null;
        String safeName = name != null ? name : (this.label != null ? this.label : "render pass");
        RenderPassLayout layout = layout(safeName);
        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(label, layout);
        for (RhiColorAttachment color : colors) {
            if (color.isUnused()) continue;
            Optional<Vector4fc> clear = clearColor(color.clearColor());
            if (clear.isPresent()) builder.withAttachment(color.view(), clear.get());
            else builder.withAttachment(color.view());
        }
        if (depth != null) {
            if (clearDepth.isPresent()) builder.withAttachment(depth, (float) clearDepth.getAsDouble());
            else builder.withAttachment(depth);
        }
        return builder.build(new RenderPass.RenderArea(0, 0, width, height));
    }

    /**
     * Converts a packed ARGB clear request into linear descriptor components.
     * Empty input requests a load rather than a clear.
     */
    public static Optional<Vector4fc> clearColor(OptionalInt clearColor) {
        if (clearColor == null || clearColor.isEmpty()) return Optional.empty();
        int argb = clearColor.getAsInt();
        float a = ((argb >>> 24) & 0xFF) / 255.0f;
        float r = ((argb >>> 16) & 0xFF) / 255.0f;
        float g = ((argb >>> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;
        return Optional.of(new Vector4f(r, g, b, a));
    }
}
