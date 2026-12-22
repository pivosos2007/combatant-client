/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.resources;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;

/**
 * TextureManager provider for externally generated PNG images. Reload recreates owned GPU
 * resources from the captured bytes so the manager can retire the old handle normally.
 */
public final class ImageTextureProvider implements TextureProvider<ImageTextureProvider.State, TextureResources> {
    private final String label;
    private final byte[] pngBytes;
    private final GpuSampler sampler;

    public ImageTextureProvider(String label, byte[] pngBytes) {
        this(label, pngBytes, null);
    }

    public ImageTextureProvider(String label, byte[] pngBytes, GpuSampler sampler) {
        this.label = label == null ? "dynamic texture" : label;
        this.pngBytes = pngBytes == null ? new byte[0] : pngBytes.clone();
        this.sampler = sampler;
    }

    @Override
    public State prepareState(ResourceManager resourceManager, Identifier identifier) throws IOException {
        NativeImage image = pngBytes.length == 0 ? null
                : NativeImage.read(new ByteArrayInputStream(pngBytes));
        if (image == null) throw new IOException("Invalid or empty PNG image: " + identifier);
        return new State(image);
    }

    @Override
    public State missingState() {
        return new State(new NativeImage(1, 1, false));
    }

    @Override
    public TextureResources createTexture(State state, Identifier identifier) {
        GpuSampler resolved = sampler != null ? sampler
                : RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
        return TextureResources.from2dImage(() -> label, state.image, resolved);
    }

    @Override
    public void dumpContents(Identifier identifier, Path outputDirectory, TextureResources texture) {
        texture.dumpContents(identifier, outputDirectory);
    }

    @Override
    public void releaseTexture(TextureResources texture) {
        if (texture != null) texture.close();
    }

    public static final class State implements IntermediaryResources {
        private final NativeImage image;

        State(NativeImage image) {
            this.image = image;
        }

        @Override
        public void close() {
            if (image != null) image.close();
        }
    }
}
