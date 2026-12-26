/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.hdr;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import it.unimi.dsi.fastutil.bytes.ByteList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Rebuilds immutable RenderPearl pass layouts for a substituted attachment format. */
public final class HdrRenderPassLayouts {
    private static final Map<RenderPassLayout, Map<Integer, RenderPassLayout>> ADAPTED = new WeakHashMap<>();

    private HdrRenderPassLayouts() { }

    /**
     * Returns a layout with the same name, subpasses and attachment wiring, replacing one
     * physical attachment format. Unchanged layouts are returned as-is; adapted layouts are
     * cached per source layout so steady-state passes reuse the same immutable instance.
     */
    public static RenderPassLayout withAttachmentFormat(RenderPassLayout layout, int index, GpuFormat format) {
        if (layout == null) throw new IllegalArgumentException("layout");
        if (format == null) throw new IllegalArgumentException("format");
        List<GpuFormat> formats = layout.attachmentFormats();
        if (index < 0 || index >= formats.size()) return layout;
        if (formats.get(index) == format) return layout;

        int key = (index << 16) | (format.ordinal() & 0xFFFF);
        synchronized (ADAPTED) {
            Map<Integer, RenderPassLayout> variants = ADAPTED.computeIfAbsent(layout, ignored -> new HashMap<>());
            RenderPassLayout cached = variants.get(key);
            if (cached != null) return cached;
            RenderPassLayout adapted = rebuild(layout, index, format);
            variants.put(key, adapted);
            return adapted;
        }
    }

    private static RenderPassLayout rebuild(RenderPassLayout layout, int index, GpuFormat format) {
        List<GpuFormat> formats = layout.attachmentFormats();
        RenderPassLayout.Builder builder = RenderPassLayout.builder(layout.name());
        List<RenderPassLayout.Builder.Attachment> attachments = new ArrayList<>(formats.size());
        for (int slot = 0; slot < formats.size(); slot++) {
            attachments.add(builder.withAttachment(slot == index ? format : formats.get(slot)));
        }
        for (RenderPassLayout.Subpass source : layout.subpasses()) {
            RenderPassLayout.Builder.Subpass target = builder.withSubpass(source.name());
            copyAttachments(source.inputAttachments(), attachments, target, true);
            copyAttachments(source.colorAttachments(), attachments, target, false);
            int depth = source.depthStencilAttachment();
            if (depth >= 0) target.withDepthAttachment(attachments.get(depth));
        }
        return builder.build();
    }

    private static void copyAttachments(ByteList source,
                                        List<RenderPassLayout.Builder.Attachment> attachments,
                                        RenderPassLayout.Builder.Subpass target,
                                        boolean input) {
        for (int slot = 0; slot < source.size(); slot++) {
            int physical = source.getByte(slot);
            RenderPassLayout.Builder.Attachment attachment = physical < 0 ? null : attachments.get(physical);
            if (input) target.withInputAttachment(attachment, slot);
            else target.withColorAttachment(attachment, slot);
        }
    }
}
