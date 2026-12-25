/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.world.phys.Vec3;

/**
 * Playback key implemented by constants of an enum annotated with {@link SoundCatalog}.
 * Each constant requires {@link SoundAsset} metadata for lazy registration.
 */
public interface SoundKey {
    /**
     * Resolves the registered definition, registering the declaring catalog if necessary.
     * @return the registered sound metadata
     * @throws IllegalArgumentException if the key or catalog metadata is invalid
     * @throws IllegalStateException if registration encounters a conflicting sound ID
     */
    default SoundDefinition soundDefinition() {
        return SoundRegistry.get().resolve(this);
    }

    /**
     * Requests playback using the catalog defaults.
     * @return a playback handle, which may be rejected; this is not a completion signal
     */
    default SoundInstance play() {
        return SoundSystem.get().play(soundDefinition(), SoundOptions.DEFAULT);
    }

    /**
     * Requests playback with per-instance overrides; may wait for the audio executor.
     * @param options playback overrides, or null to use the defaults
     * @return a playback handle, which may be rejected if the request cannot be admitted
     */
    default SoundInstance play(SoundOptions options) {
        return SoundSystem.get().play(soundDefinition(), options);
    }

    /**
     * Requests spatial playback using the supplied position and other catalog defaults.
     * @param position world position; null is treated as the origin
     * @return a playback handle, possibly rejected
     */
    default SoundInstance playAt(Vec3 position) {
        return play(SoundOptions.at(position));
    }

    /**
     * Requests spatial playback at world coordinates.
     * @param x world X coordinate
     * @param y world Y coordinate
     * @param z world Z coordinate
     * @return a playback handle, possibly rejected
     */
    default SoundInstance playAt(double x, double y, double z) {
        return play(SoundOptions.at(x, y, z));
    }
}
