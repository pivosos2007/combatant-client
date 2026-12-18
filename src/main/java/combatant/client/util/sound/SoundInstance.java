/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.world.phys.Vec3;

/**
 * Handle to a playback entry in a {@link SoundSystem}, not an OpenAL source ID.
 *
 * <p>The handle retains its logical ID after the entry is retired. Operations
 * resolve that ID through the owner; ordinary source reuse does not transfer
 * control to an older handle. Control methods may wait for the audio thread
 * and may propagate execution or submission failures. An interrupted caller may
 * receive a false result if the operation has not claimed execution. Once claimed,
 * the caller waits for the actual outcome and its interrupt flag is restored.
 */
public final class SoundInstance {
    /** Shared result for playback that did not return an admitted handle. */
    static final SoundInstance REJECTED = new SoundInstance(null, 0L);

    private final SoundSystem owner;
    private final long id;

    SoundInstance(SoundSystem owner, long id) {
        this.owner = owner;
        this.id = id;
    }

    /** Returns the logical playback ID, or zero for the rejected handle. */
    public long id() { return id; }
    /** Returns whether an owner and nonzero ID were assigned, not whether playback remains active. */
    public boolean isValid() { return owner != null && id != 0L; }
    /** Returns whether the tracked source is playing or paused at the time of the query. */
    public boolean isPlaying() { return isValid() && owner.isPlaying(id); }
    /** Returns true if the tracked entry was stopped and retired; false if unavailable. */
    public boolean stop() { return isValid() && owner.stop(id); }
    /** Returns true if the tracked source was playing and a pause was issued. */
    public boolean pause() { return isValid() && owner.pause(id); }
    /** Returns true if the tracked source was paused and playback was requested again. */
    public boolean resume() { return isValid() && owner.resume(id); }
    /**
     * Replaces the per-instance gain; the owner applies its master gain separately.
     * The effective product saturates at {@link Float#MAX_VALUE} on overflow.
     * @param gain linear gain multiplier, narrowed to float and clamped below at zero
     * @return true if the tracked entry was found and the gain update was issued
     * @throws IllegalArgumentException if this handle is valid and gain narrows to a non-finite float
     */
    public boolean setGain(double gain) { return isValid() && owner.setGain(id, gain); }
    /**
     * Replaces the source pitch multiplier.
     * @param pitch multiplier, narrowed to float and clamped below at 0.01
     * @return true if the tracked entry was found and the pitch update was issued
     * @throws IllegalArgumentException if this handle is valid and pitch narrows to a non-finite float
     */
    public boolean setPitch(double pitch) { return isValid() && owner.setPitch(id, pitch); }
    /**
     * Moves a tracked spatial source and updates its acoustic position.
     * @param position world-space position; null is refused
     * @return true if the spatial entry was found and the position update was issued
     * @throws IllegalArgumentException if this handle is valid and a component narrows to a non-finite float
     */
    public boolean setPosition(Vec3 position) { return isValid() && owner.setPosition(id, position); }
    /**
     * Moves a tracked spatial source to world coordinates.
     * @param x world X coordinate
     * @param y world Y coordinate
     * @param z world Z coordinate
     * @return true if the spatial entry was found and the position update was issued
     * @throws IllegalArgumentException if this handle is valid and a component narrows to a non-finite float
     */
    public boolean setPosition(double x, double y, double z) { return setPosition(new Vec3(x, y, z)); }
}
