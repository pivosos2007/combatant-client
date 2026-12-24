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
import net.minecraft.client.renderer.RenderPassLayouts;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class HdrRenderPassLayoutsTest {
    @Test
    void replacesColorFormatWhilePreservingSimpleSubpassWiring() {
        RenderPassLayout source = RenderPassLayouts.COLOR_DEPTH;
        RenderPassLayout adapted = HdrRenderPassLayouts.withAttachmentFormat(source, 0, SceneColor.FORMAT);

        assertEquals(source.name(), adapted.name());
        assertEquals(java.util.List.of(SceneColor.FORMAT, GpuFormat.D32_FLOAT), adapted.attachmentFormats());
        assertEquals(source.subpasses().size(), adapted.subpasses().size());
        RenderPassLayout.Subpass expected = source.subpass(0);
        RenderPassLayout.Subpass actual = adapted.subpass(0);
        assertEquals(expected.name(), actual.name());
        assertEquals(expected.index(), actual.index());
        assertArrayEquals(bytes(expected.inputAttachments()), bytes(actual.inputAttachments()));
        assertArrayEquals(bytes(expected.colorAttachments()), bytes(actual.colorAttachments()));
        assertEquals(expected.depthStencilAttachment(), actual.depthStencilAttachment());
        assertSame(adapted, actual.renderPassLayout());
    }

    @Test
    void preservesMultiSubpassInputColorAndDepthReferences() {
        RenderPassLayout source = RenderPassLayouts.OIT;
        RenderPassLayout adapted = HdrRenderPassLayouts.withAttachmentFormat(source, 0, SceneColor.FORMAT);

        assertEquals(source.attachmentFormats().size(), adapted.attachmentFormats().size());
        assertEquals(SceneColor.FORMAT, adapted.attachmentFormats().getFirst());
        assertEquals(source.attachmentFormats().subList(1, source.attachmentFormats().size()),
                adapted.attachmentFormats().subList(1, adapted.attachmentFormats().size()));
        assertEquals(source.subpasses().size(), adapted.subpasses().size());
        for (int index = 0; index < source.subpasses().size(); index++) {
            RenderPassLayout.Subpass expected = source.subpass(index);
            RenderPassLayout.Subpass actual = adapted.subpass(index);
            assertEquals(expected.name(), actual.name());
            assertEquals(expected.index(), actual.index());
            assertArrayEquals(bytes(expected.inputAttachments()), bytes(actual.inputAttachments()));
            assertArrayEquals(bytes(expected.colorAttachments()), bytes(actual.colorAttachments()));
            assertEquals(expected.depthStencilAttachment(), actual.depthStencilAttachment());
            assertSame(adapted, actual.renderPassLayout());
        }
    }

    @Test
    void cachesAdaptedLayoutPerSource() {
        RenderPassLayout source = RenderPassLayouts.COLOR_DEPTH;
        RenderPassLayout first = HdrRenderPassLayouts.withAttachmentFormat(source, 0, SceneColor.FORMAT);
        RenderPassLayout second = HdrRenderPassLayouts.withAttachmentFormat(source, 0, SceneColor.FORMAT);
        assertSame(first, second);
    }

    @Test
    void keepsLayoutWhenFormatAlreadyMatchesOrIndexIsAbsent() {
        RenderPassLayout source = RenderPassLayouts.COLOR_DEPTH;
        assertSame(source, HdrRenderPassLayouts.withAttachmentFormat(source, 0, GpuFormat.RGBA8_UNORM));
        assertSame(source, HdrRenderPassLayouts.withAttachmentFormat(source, -1, SceneColor.FORMAT));
        assertSame(source, HdrRenderPassLayouts.withAttachmentFormat(source, 99, SceneColor.FORMAT));
    }

    private static byte[] bytes(ByteList list) {
        byte[] result = new byte[list.size()];
        for (int index = 0; index < result.length; index++) result[index] = list.getByte(index);
        return result;
    }
}
