/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.playermodel;

import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Recreates an immutable mipmapped player model atlas through the texture manager's provider lifecycle. */
final class PlayerModelTextureProvider
        implements TextureProvider<PlayerModelTextureProvider.State, PlayerModelTexture> {
    private final String label;
    private final List<PlayerModelTexture.Level> levels;
    private final PlayerModelTexture.Quality quality;

    PlayerModelTextureProvider(String label, List<PlayerModelTexture.Level> levels,
                               PlayerModelTexture.Quality quality) {
        this.label = label;
        this.levels = List.copyOf(levels);
        this.quality = quality;
    }

    @Override
    public State prepareState(ResourceManager resourceManager, Identifier identifier) {
        return new State();
    }

    @Override
    public State missingState() {
        return new State();
    }

    @Override
    public PlayerModelTexture createTexture(State state, Identifier identifier) {
        return new PlayerModelTexture(label, levels, quality);
    }

    @Override
    public void dumpContents(Identifier identifier, Path outputDirectory, PlayerModelTexture texture) {
        // Generated player model textures are not dumped as debug resources.
    }

    @Override
    public void releaseTexture(PlayerModelTexture texture) {
        if (texture != null) texture.close();
    }

    static final class State implements IntermediaryResources {
        @Override
        public void close() {
        }
    }
}
