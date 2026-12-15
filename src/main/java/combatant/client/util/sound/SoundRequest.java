/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.world.phys.Vec3;

/**
 * Mutable effective playback parameters exposed to the cancellable pre-play event.
 * The definition is retained, not modified. Gain and pitch initially multiply its
 * defaults by the options; later setters replace the effective values directly.
 *
 * <p>Event handlers may edit the request before playback is submitted to the audio
 * thread. It is not synchronized; callers must not retain it for concurrent mutation
 * or assume that edits after event dispatch affect the playing source. Supply finite
 * scalar and vector components; the current range bounds do not reject all non-finite
 * inputs.</p>
 */
public final class SoundRequest {
    private final SoundDefinition definition;
    private float gain;
    private float pitch;
    private boolean looping;
    private boolean spatial;
    private Vec3 position;
    private float rolloff;
    private float referenceDistance;
    private float maxDistance;
    private Vec3 velocity;
    private Vec3 direction;
    private float coneInnerAngle;
    private float coneOuterAngle;
    private float coneOuterGain;
    private float airAbsorption;
    private float roomRolloff;
    private SoundEqualizer equalizer;

    private SoundRequest(SoundDefinition definition, SoundOptions options) {
        this.definition = definition;
        setGain(definition.gain() * options.gain());
        setPitch(definition.pitch() * options.pitch());
        this.looping = options.looping() != null ? options.looping() : definition.looping();
        this.spatial = options.spatial() != null ? options.spatial() : definition.spatial();
        SoundSpatialization details = options.spatialization();
        setPosition(details == null ? Vec3.ZERO : details.position());
        this.velocity = details == null ? Vec3.ZERO : details.velocity();
        this.direction = details == null ? Vec3.ZERO : details.direction();
        setRolloff(details != null && details.rolloff() != null ? details.rolloff() : definition.rolloff());
        setReferenceDistance(details != null && details.referenceDistance() != null
                ? details.referenceDistance() : definition.referenceDistance());
        setMaxDistance(details != null && details.maxDistance() != null ? details.maxDistance() : definition.maxDistance());
        this.coneInnerAngle = details == null ? 360.0f : details.coneInnerAngle();
        this.coneOuterAngle = details == null ? 360.0f : details.coneOuterAngle();
        this.coneOuterGain = details == null ? 0.0f : details.coneOuterGain();
        this.airAbsorption = details == null ? 0.0f : details.airAbsorption();
        this.roomRolloff = details == null ? 0.0f : details.roomRolloff();
        this.equalizer = options.equalizer();
    }

    /**
     * Resolves the definition and per-play overrides into a new mutable request.
     * @param definition playback defaults, not null
     * @param options overrides, or null to use {@link SoundOptions#DEFAULT}
     * @return independent request retaining the definition and immutable parameter values
     */
    public static SoundRequest create(SoundDefinition definition, SoundOptions options) {
        return new SoundRequest(definition, options == null ? SoundOptions.DEFAULT : options);
    }

    public SoundDefinition definition() { return definition; }
    public float gain() { return gain; }
    public float pitch() { return pitch; }
    public boolean looping() { return looping; }
    public boolean spatial() { return spatial; }
    public Vec3 position() { return position; }
    public float rolloff() { return rolloff; }
    public float referenceDistance() { return referenceDistance; }
    public float maxDistance() { return maxDistance; }
    public Vec3 velocity() { return velocity; }
    public Vec3 direction() { return direction; }
    public float coneInnerAngle() { return coneInnerAngle; }
    public float coneOuterAngle() { return coneOuterAngle; }
    public float coneOuterGain() { return coneOuterGain; }
    public float airAbsorption() { return airAbsorption; }
    public float roomRolloff() { return roomRolloff; }
    /** Returns the explicit equalizer, or null if none is requested. */
    public SoundEqualizer equalizer() { return equalizer; }

    /** Replaces effective linear gain, floored at zero after conversion to float. */
    public void setGain(double gain) { this.gain = Math.max(0.0f, (float) gain); }
    /** Replaces effective playback-rate multiplier, floored at 0.01. */
    public void setPitch(double pitch) { this.pitch = Math.max(0.01f, (float) pitch); }
    public void setLooping(boolean looping) { this.looping = looping; }
    /** Changes source-relative versus world-space playback without clearing spatial details. */
    public void setSpatial(boolean spatial) { this.spatial = spatial; }
    /** Replaces the world-space position; null selects the origin without changing the spatial flag. */
    public void setPosition(Vec3 position) { this.position = position == null ? Vec3.ZERO : position; }
    /** Replaces the distance-attenuation factor, floored at zero. */
    public void setRolloff(double rolloff) { this.rolloff = Math.max(0.0f, (float) rolloff); }
    /**
     * Replaces the reference distance and raises the maximum distance if necessary.
     * @param distance reference distance in world units, floored at 0.01
     */
    public void setReferenceDistance(double distance) {
        referenceDistance = Math.max(0.01f, (float) distance);
        maxDistance = Math.max(referenceDistance, maxDistance);
    }
    /** Replaces the maximum distance in world units, floored at the current reference distance. */
    public void setMaxDistance(double distance) { maxDistance = Math.max(referenceDistance, (float) distance); }
    /** Replaces the source velocity vector; null selects zero velocity. */
    public void setVelocity(Vec3 velocity) { this.velocity = velocity == null ? Vec3.ZERO : velocity; }
    /** Replaces the direction vector without normalizing its length; null selects the zero vector. */
    public void setDirection(Vec3 direction) { this.direction = direction == null ? Vec3.ZERO : direction; }
    /**
     * Replaces the directional cone parameters together.
     * @param innerAngle inner angle in degrees, clamped to 0 through 360
     * @param outerAngle outer angle in degrees, clamped between the inner angle and 360
     * @param outerGain linear gain outside the cone, clamped to 0 through 1
     */
    public void setCone(float innerAngle, float outerAngle, float outerGain) {
        coneInnerAngle = Math.max(0.0f, Math.min(360.0f, innerAngle));
        coneOuterAngle = Math.max(coneInnerAngle, Math.min(360.0f, outerAngle));
        coneOuterGain = Math.max(0.0f, Math.min(1.0f, outerGain));
    }
    /** Replaces the source-local air absorption factor, clamped to 0 through 10. */
    public void setAirAbsorption(double value) { airAbsorption = Math.max(0.0f, Math.min(10.0f, (float) value)); }
    /** Replaces the source-local room rolloff factor, clamped to 0 through 10. */
    public void setRoomRolloff(double value) { roomRolloff = Math.max(0.0f, Math.min(10.0f, (float) value)); }
    /** Replaces the explicit equalizer; null removes that override. */
    public void setEqualizer(SoundEqualizer equalizer) { this.equalizer = equalizer; }
}
