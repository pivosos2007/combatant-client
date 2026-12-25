/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.framegraph;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mutable declaration registry. Each operation is synchronized independently; callers must
 * coordinate compound operations if they require one consistent revision. Snapshots isolate
 * subsequent registration changes but do not allocate, retain or invalidate native resources.
 */
public final class FrameGraphResourceRegistry {
    private final LinkedHashMap<FrameGraphResourceKey, FrameGraphResourceDeclaration> declarations = new LinkedHashMap<>();
    private long version;

    /** Validates and replaces the declaration for an equal logical key. */
    public synchronized void declare(FrameGraphResourceKey resource, FrameGraphPhysicalResourceDescriptor descriptor) {
        FrameGraphResourceDeclaration declaration = new FrameGraphResourceDeclaration(resource, descriptor);
        declarations.put(resource, declaration);
        version++;
    }

    /** Registers or replaces an external declaration without a physical descriptor. */
    public synchronized void declareExternal(FrameGraphResourceKey resource) {
        if (resource == null || resource.lifetime() != FrameGraphResourceLifetime.EXTERNAL) {
            throw new IllegalArgumentException("External declaration requires EXTERNAL lifetime");
        }
        declarations.put(resource, FrameGraphResourceDeclaration.external(resource));
        version++;
    }

    /** Removes declaration metadata only; does not retire any materialized resource. */
    public synchronized void remove(FrameGraphResourceKey resource) {
        declarations.remove(resource);
        version++;
    }

    /** Returns an immutable map snapshot; iteration order is not guaranteed. */
    public synchronized Map<FrameGraphResourceKey, FrameGraphResourceDeclaration> snapshot() {
        return Map.copyOf(declarations);
    }

    /** Monotonic revision advanced by every declaration mutation. */
    public synchronized long version() {
        return version;
    }

    public synchronized boolean isEmpty() {
        return declarations.isEmpty();
    }

    /** Clears declaration metadata without releasing physical storage. */
    public synchronized void clear() {
        declarations.clear();
        version++;
    }
}
