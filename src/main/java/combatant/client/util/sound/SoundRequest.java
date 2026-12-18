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
 * <p>Event handlers may edit the request during synchronous event dispatch. Playback
 * captures its parameters after dispatch, before acoustic lookup or audio submission.
 * Subsequent edits do not affect that playback. This mutable request is not thread-safe;
 * callers must not mutate it concurrently with dispatch or snapshot capture. Numeric setters
 * reject values that become non-finite after float conversion with
 * {@link IllegalArgumentException}, leaving the previous parameters intact.</p>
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
     * @throws IllegalArgumentException if the resolved gain or pitch overflows the finite float range
     */
    public static SoundRequest create(SoundDefinition definition, SoundOptions options) {
        return new SoundRequest(definition, options == null ? SoundOptions.DEFAULT : options);
    }

    /**
     * Captures the already resolved parameters without applying defaults or multipliers again.
     * The calling thread must own this request exclusively during capture.
     * @return detached playback parameters; subsequent mutations of this request have no effect
     */
    Snapshot snapshot() {
        return new Snapshot(definition, gain, pitch, looping, spatial, position, rolloff,
                referenceDistance, maxDistance, velocity, direction, coneInnerAngle,
                coneOuterAngle, coneOuterGain, airAbsorption, roomRolloff, equalizer);
    }

    /**
     * Immutable, internally published playback parameters after event dispatch.
     * Components are already normalized by the request; construction does not revalidate them.
     * The definition, vectors and equalizer contain immutable values and may be shared.
     *
     * @param definition retained sound identity and encoded resource
     * @param gain effective linear gain before applying master gain
     * @param pitch effective playback-rate multiplier
     * @param looping whether playback repeats
     * @param spatial whether playback uses world-space parameters
     * @param position world-space position in blocks
     * @param rolloff distance-attenuation factor
     * @param referenceDistance reference distance in world units
     * @param maxDistance maximum distance in world units, at least the reference distance
     * @param velocity source velocity vector
     * @param direction source direction vector, not normalized
     * @param coneInnerAngle inner cone angle in degrees
     * @param coneOuterAngle outer cone angle in degrees
     * @param coneOuterGain linear gain outside the cone
     * @param airAbsorption source-local air absorption factor
     * @param roomRolloff source-local room rolloff factor
     * @param equalizer explicit equalizer, or null if none is requested
     */
    record Snapshot(SoundDefinition definition, float gain, float pitch, boolean looping,
                    boolean spatial, Vec3 position, float rolloff, float referenceDistance,
                    float maxDistance, Vec3 velocity, Vec3 direction, float coneInnerAngle,
                    float coneOuterAngle, float coneOuterGain, float airAbsorption,
                    float roomRolloff, SoundEqualizer equalizer) {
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
    public void setGain(double gain) { this.gain = Math.max(0.0f, SoundParameters.finite(gain, "gain")); }
    /** Replaces effective playback-rate multiplier, floored at 0.01. */
    public void setPitch(double pitch) { this.pitch = Math.max(0.01f, SoundParameters.finite(pitch, "pitch")); }
    public void setLooping(boolean looping) { this.looping = looping; }
    /** Changes source-relative versus world-space playback without clearing spatial details. */
    public void setSpatial(boolean spatial) { this.spatial = spatial; }
    /** Replaces the world-space position; null selects the origin without changing the spatial flag. */
    public void setPosition(Vec3 position) { this.position = SoundParameters.vector(position, "position"); }
    /** Replaces the distance-attenuation factor, floored at zero. */
    public void setRolloff(double rolloff) { this.rolloff = Math.max(0.0f, SoundParameters.finite(rolloff, "rolloff")); }
    /**
     * Replaces the reference distance and raises the maximum distance if necessary.
     * @param distance reference distance in world units, floored at 0.01
     */
    public void setReferenceDistance(double distance) {
        referenceDistance = Math.max(0.01f, SoundParameters.finite(distance, "distance"));
        maxDistance = Math.max(referenceDistance, maxDistance);
    }
    /** Replaces the maximum distance in world units, floored at the current reference distance. */
    public void setMaxDistance(double distance) { maxDistance = Math.max(referenceDistance, SoundParameters.finite(distance, "distance")); }
    /** Replaces the source velocity vector; null selects zero velocity. */
    public void setVelocity(Vec3 velocity) { this.velocity = SoundParameters.vector(velocity, "velocity"); }
    /** Replaces the direction vector without normalizing its length; null selects the zero vector. */
    public void setDirection(Vec3 direction) { this.direction = SoundParameters.vector(direction, "direction"); }
    /**
     * Replaces the directional cone parameters together.
     * @param innerAngle inner angle in degrees, clamped to 0 through 360
     * @param outerAngle outer angle in degrees, clamped between the inner angle and 360
     * @param outerGain linear gain outside the cone, clamped to 0 through 1
     * @throws IllegalArgumentException if any angle or gain is non-finite; no parameter is changed
     */
    public void setCone(float innerAngle, float outerAngle, float outerGain) {
        // Validate the entire update before changing any of the three coupled parameters.
        SoundParameters.finite(innerAngle, "innerAngle");
        SoundParameters.finite(outerAngle, "outerAngle");
        SoundParameters.finite(outerGain, "outerGain");
        coneInnerAngle = Math.max(0.0f, Math.min(360.0f, innerAngle));
        coneOuterAngle = Math.max(coneInnerAngle, Math.min(360.0f, outerAngle));
        coneOuterGain = Math.max(0.0f, Math.min(1.0f, outerGain));
    }
    /** Replaces the source-local air absorption factor, clamped to 0 through 10. */
    public void setAirAbsorption(double value) { airAbsorption = Math.max(0.0f, Math.min(10.0f, SoundParameters.finite(value, "airAbsorption"))); }
    /** Replaces the source-local room rolloff factor, clamped to 0 through 10. */
    public void setRoomRolloff(double value) { roomRolloff = Math.max(0.0f, Math.min(10.0f, SoundParameters.finite(value, "roomRolloff"))); }
    /** Replaces the explicit equalizer; null removes that override. */
    public void setEqualizer(SoundEqualizer equalizer) { this.equalizer = equalizer; }
}
