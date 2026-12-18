/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Runtime metadata for one constant in a {@link SoundCatalog}.
 * The registry converts this metadata into a {@link SoundDefinition}; per-play options
 * may override or multiply the resulting defaults.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface SoundAsset {
    /** Asset path relative to {@link SoundCatalog#root()}, including the decoder suffix (.wav or .ogg). */
    String value();

    /** Logical id fragment; blank values use the enum constant name in root-locale lowercase. */
    String id() default "";

    /** Default linear gain, multiplied by per-play gain. */
    float gain() default 1.0f;

    /** Default pitch multiplier, multiplied by per-play pitch. */
    float pitch() default 1.0f;

    /** Whether playback repeats by default. */
    boolean looping() default false;

    /** Whether playback uses a spatial source by default. */
    boolean spatial() default false;

    /** Default source distance-attenuation factor. */
    float rolloff() default 1.0f;

    /** Default reference distance in world-coordinate units. */
    float referenceDistance() default 1.0f;

    /** Default maximum attenuation distance in world-coordinate units. */
    float maxDistance() default 64.0f;
}
