/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.material;

import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Immutable snapshot of canonical material semantics and backend-neutral texture sources.
 * Entries describe declared inputs, not resolved or resident GPU resources. No missing
 * semantics are synthesized from packed channels or other sources.
 */
public final class MaterialTextureSet {
    private final Map<MaterialTextureSemantic, MaterialTextureSource> textures;
    private final int presenceMask;

    /**
     * Creates a snapshot of resource identifiers as resource-backed texture sources.
     * @param textures source map; null denotes an empty set, and entries with null keys or values are omitted
     */
    public MaterialTextureSet(Map<MaterialTextureSemantic, Identifier> textures) {
        EnumMap<MaterialTextureSemantic, MaterialTextureSource> copy = new EnumMap<>(MaterialTextureSemantic.class);
        if (textures != null) {
            for (Map.Entry<MaterialTextureSemantic, Identifier> entry : textures.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    copy.put(entry.getKey(), new MaterialTextureSource.Resource(entry.getValue()));
                }
            }
        }
        this.textures = Collections.unmodifiableMap(copy);
        this.presenceMask = presenceMask(copy);
    }

    private MaterialTextureSet(Map<MaterialTextureSemantic, MaterialTextureSource> textures, boolean trustedSources) {
        EnumMap<MaterialTextureSemantic, MaterialTextureSource> copy = new EnumMap<>(MaterialTextureSemantic.class);
        if (textures != null) {
            for (Map.Entry<MaterialTextureSemantic, MaterialTextureSource> entry : textures.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) copy.put(entry.getKey(), entry.getValue());
            }
        }
        this.textures = Collections.unmodifiableMap(copy);
        this.presenceMask = presenceMask(copy);
    }

    /**
     * Creates a snapshot that can contain both resource-backed and imported sources.
     *
     * @param textures source map; null denotes an empty set, and entries with null keys or values are omitted
     * @return independent immutable set
     */
    public static MaterialTextureSet fromSources(Map<MaterialTextureSemantic, MaterialTextureSource> textures) {
        return new MaterialTextureSet(textures, true);
    }

    /**
     * Returns the resource identifier for the given semantic.
     * @param semantic declared texture semantic
     * @return identifier, or null for an absent semantic or an imported source
     */
    public Identifier texture(MaterialTextureSemantic semantic) {
        MaterialTextureSource source = textures.get(semantic);
        return source instanceof MaterialTextureSource.Resource resource ? resource.id() : null;
    }

    /**
     * Finds the declared source without resolving a GPU texture.
     *
     * @param semantic declared texture semantic
     * @return immutable source descriptor, or null if absent
     */
    public MaterialTextureSource source(MaterialTextureSemantic semantic) {
        return textures.get(semantic);
    }

    /**
     * Tests declaration presence, not resource availability or upload completion.
     *
     * @param semantic texture semantic to test
     * @return true if a source is declared
     */
    public boolean has(MaterialTextureSemantic semantic) {
        return textures.containsKey(semantic);
    }

    /**
     * Returns the declared semantic mask using {@code 1 << semantic.ordinal()}.
     * This is not the reduced eight-bit terrain channel mask.
     */
    public int presenceMask() {
        return presenceMask;
    }

    /**
     * Returns an unmodifiable snapshot of resource-backed identifiers, excluding imported sources.
     * @return resource-only map; use {@link #sources()} to retain imported sources
     */
    public Map<MaterialTextureSemantic, Identifier> asMap() {
        EnumMap<MaterialTextureSemantic, Identifier> resources = new EnumMap<>(MaterialTextureSemantic.class);
        for (Map.Entry<MaterialTextureSemantic, MaterialTextureSource> entry : textures.entrySet()) {
            if (entry.getValue() instanceof MaterialTextureSource.Resource resource) {
                resources.put(entry.getKey(), resource.id());
            }
        }
        return Collections.unmodifiableMap(resources);
    }

    /**
     * Returns the unmodifiable map of all declared sources.
     */
    public Map<MaterialTextureSemantic, MaterialTextureSource> sources() {
        return textures;
    }

    private static int presenceMask(Map<MaterialTextureSemantic, MaterialTextureSource> textures) {
        int mask = 0;
        for (MaterialTextureSemantic semantic : textures.keySet()) mask |= 1 << semantic.ordinal();
        return mask;
    }
}
