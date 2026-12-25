/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.postprocess.PostProcessPass;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PostProcessTransferPolicyTest {
    private static final int FULL_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC
            | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;

    @Test
    void baseSceneTargetAdmitsDirectReadAndWrite() {
        GpuTextureView main = view(FULL_USAGE, 1920, 1080, 0, false, false);
        GpuTextureView other = view(FULL_USAGE, 1920, 1080, 0, false, false);
        assertTrue(PostProcessTransferPolicy.canReadMainDirectly(main, false));
        assertTrue(PostProcessTransferPolicy.canWriteMainDirectly(main, other, false));
    }

    @Test
    void usageBaseMipExtentAndClosureGateDirectPaths() {
        GpuTextureView copyOnly = view(GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC,
                1920, 1080, 0, false, false);
        assertFalse(PostProcessTransferPolicy.canReadMainDirectly(copyOnly, false));
        assertFalse(PostProcessTransferPolicy.canWriteMainDirectly(copyOnly,
                view(FULL_USAGE, 1920, 1080, 0, false, false), false));

        GpuTextureView sampleOnly = view(GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING,
                1920, 1080, 0, false, false);
        assertTrue(PostProcessTransferPolicy.canReadMainDirectly(sampleOnly, false));
        assertFalse(PostProcessTransferPolicy.canWriteMainDirectly(sampleOnly,
                view(FULL_USAGE, 1920, 1080, 0, false, false), false));

        GpuTextureView attachOnly = view(GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_RENDER_ATTACHMENT,
                1920, 1080, 0, false, false);
        assertFalse(PostProcessTransferPolicy.canReadMainDirectly(attachOnly, false));
        assertTrue(PostProcessTransferPolicy.canWriteMainDirectly(attachOnly,
                view(FULL_USAGE, 1920, 1080, 0, false, false), false));

        assertFalse(PostProcessTransferPolicy.canReadMainDirectly(
                view(FULL_USAGE, 1920, 1080, 1, false, false), false));
        assertFalse(PostProcessTransferPolicy.canWriteMainDirectly(
                view(FULL_USAGE, 1920, 1080, 1, false, false),
                view(FULL_USAGE, 1920, 1080, 0, false, false), false));
        assertFalse(PostProcessTransferPolicy.canReadMainDirectly(
                view(FULL_USAGE, 0, 1080, 0, false, false), false));
        assertFalse(PostProcessTransferPolicy.canWriteMainDirectly(
                view(FULL_USAGE, 1920, 1080, 0, true, false),
                view(FULL_USAGE, 1920, 1080, 0, false, false), false));
        assertFalse(PostProcessTransferPolicy.canReadMainDirectly(
                view(FULL_USAGE, 1920, 1080, 0, false, true), false));
        assertFalse(PostProcessTransferPolicy.canReadMainDirectly(null, false));
    }

    @Test
    void multisampledTargetRejectsDirectPaths() {
        GpuTextureView main = view(FULL_USAGE, 1920, 1080, 0, false, false);
        GpuTextureView other = view(FULL_USAGE, 1920, 1080, 0, false, false);
        assertFalse(PostProcessTransferPolicy.canReadMainDirectly(main, true));
        assertFalse(PostProcessTransferPolicy.canWriteMainDirectly(main, other, true));
        assertFalse(PostProcessTransferPolicy.shouldRedirectDestination(
                0, 1, false, main, other, true));
    }

    @Test
    void directDestinationRequiresDistinctSourceTexture() {
        GpuTexture texture = texture(FULL_USAGE, false);
        GpuTextureView main = view(texture, 1280, 720);
        GpuTextureView sameTextureDifferentView = view(texture, 1280, 720);
        GpuTextureView distinct = view(FULL_USAGE, 1280, 720, 0, false, false);
        assertFalse(PostProcessTransferPolicy.canWriteMainDirectly(main, sameTextureDifferentView, false));
        assertFalse(PostProcessTransferPolicy.canWriteMainDirectly(main, null, false));
        assertTrue(PostProcessTransferPolicy.canWriteMainDirectly(main, distinct, false));
    }

    @Test
    void destinationRedirectIsOnlyForTheLastRasterPass() {
        GpuTextureView main = view(FULL_USAGE, 1280, 720, 0, false, false);
        GpuTextureView source = view(FULL_USAGE, 1280, 720, 0, false, false);
        assertTrue(PostProcessTransferPolicy.shouldRedirectDestination(1, 2, false, main, source, false));
        assertFalse(PostProcessTransferPolicy.shouldRedirectDestination(0, 2, false, main, source, false));
        assertFalse(PostProcessTransferPolicy.shouldRedirectDestination(0, 1, true, main, source, false));
        assertFalse(PostProcessTransferPolicy.shouldRedirectDestination(0, 1, false, main, main, false));
    }

    @Test
    void finalCopyIsSkippedWhenTheLastPassWroteMainOrViewsShareStorage() {
        GpuTextureView main = view(FULL_USAGE, 1280, 720, 0, false, false);
        GpuTextureView finalColor = view(FULL_USAGE, 1280, 720, 0, false, false);
        GpuTexture shared = texture(FULL_USAGE, false);
        GpuTextureView sameView = view(shared, 1280, 720);
        GpuTextureView sameTexture = view(shared, 1280, 720);
        GpuTextureView closed = view(FULL_USAGE, 1280, 720, 0, true, false);

        assertFalse(PostProcessTransferPolicy.shouldCopyFinalColor(true, finalColor, main));
        assertTrue(PostProcessTransferPolicy.shouldCopyFinalColor(false, finalColor, main));
        assertFalse(PostProcessTransferPolicy.shouldCopyFinalColor(false, main, main));
        assertFalse(PostProcessTransferPolicy.shouldCopyFinalColor(false, sameTexture, sameView));
        assertFalse(PostProcessTransferPolicy.shouldCopyFinalColor(false, closed, main));
        assertFalse(PostProcessTransferPolicy.shouldCopyFinalColor(false, finalColor, closed));
        assertFalse(PostProcessTransferPolicy.shouldCopyFinalColor(false, null, main));
        assertFalse(PostProcessTransferPolicy.shouldCopyFinalColor(false, finalColor, null));
    }

    @Test
    void storageEndpointsRequireBothFormatSupportAndPreference() {
        RecordingPass pass = new RecordingPass(true);
        assertTrue(PostProcessTransferPolicy.usesStorageOutput(pass, null, GpuFormat.RGBA8_UNORM));
        assertFalse(PostProcessTransferPolicy.usesStorageOutput(pass, null, GpuFormat.RGBA16_FLOAT));
        assertFalse(PostProcessTransferPolicy.usesStorageOutput(pass, null, null));
        pass = new RecordingPass(false);
        assertFalse(PostProcessTransferPolicy.usesStorageOutput(pass, null, GpuFormat.RGBA8_UNORM));
        assertFalse(PostProcessTransferPolicy.usesStorageOutput(null, null, GpuFormat.RGBA8_UNORM));
    }

    private static final class RecordingPass implements PostProcessPass {
        private final boolean preference;

        private RecordingPass(boolean preference) {
            this.preference = preference;
        }

        @Override public boolean isActive() { return true; }

        @Override public boolean prefersStorageOutput(combatant.client.render.engine.rhi.CombatantRhi rhi) {
            return preference;
        }

        @Override public boolean supportsStorageFormat(GpuFormat format) {
            return format == GpuFormat.RGBA8_UNORM;
        }
    }

    private static GpuTextureView view(int usage, int width, int height) {
        return view(usage, width, height, 0, false, false);
    }

    private static GpuTextureView view(int usage, int width, int height,
                                       int baseMip, boolean closed, boolean textureClosed) {
        return view(texture(usage, textureClosed), width, height, baseMip, closed);
    }

    private static GpuTextureView view(GpuTexture texture, int width, int height) {
        return view(texture, width, height, 0, false);
    }

    private static GpuTextureView view(GpuTexture texture, int width, int height, int baseMip, boolean closed) {
        return (GpuTextureView) Proxy.newProxyInstance(
                GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isClosed" -> closed;
                    case "texture" -> texture;
                    case "baseMipLevel" -> baseMip;
                    case "mipLevels" -> 1;
                    case "getWidth", "getHeight" -> method.getName().equals("getWidth") ? width : height;
                    case "close" -> null;
                    case "toString" -> "FakeGpuTextureView";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static GpuTexture texture(int usage, boolean closed) {
        return (GpuTexture) Proxy.newProxyInstance(
                GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "usage" -> usage;
                    case "isClosed" -> closed;
                    case "getFormat" -> GpuFormat.RGBA8_UNORM;
                    case "getDepthOrLayers" -> 1;
                    case "getMipLevels" -> 1;
                    case "close" -> null;
                    case "toString" -> "FakeGpuTexture";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
