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
 * Runtime metadata for an enum implementing {@link SoundKey}. Each constant must declare
 * a {@link SoundAsset}. The namespace is shared by the logical identifiers and resource paths;
 * their prefixes are independent. Identifier validity is checked when the registry constructs them.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface SoundCatalog {
    /** Namespace of both the logical sound identifier and the asset resource. */
    String namespace();

    /** Resource path prefix, relative to the namespace asset root. */
    String root() default "sounds";

    /** Prefix of the logical identifier path, independent of the resource root. */
    String idPrefix() default "";
}
