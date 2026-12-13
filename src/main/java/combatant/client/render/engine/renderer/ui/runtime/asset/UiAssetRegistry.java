/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.asset;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.runtime.OwnerScope;

import java.util.Locale;
import java.util.Objects;

/**
 * Owner-thread registry for asset resolution. A scoped type reserves its normalized name for
 * the registry lifetime, including after retirement, so a stale request cannot fall back to
 * an unrelated built-in or legacy texture. No native resource ownership is transferred here.
 */
public final class UiAssetRegistry {
    private static final int MAX_SCOPED_TYPES = 256;
    private final Thread thread = Thread.currentThread();
    private final Object2ObjectOpenHashMap<String, Slot> providers = new Object2ObjectOpenHashMap<>();
    private long nextGeneration;
    private int scopedTypes;

    static String normalize(String raw) {
        return raw.trim().replace('_', '-').toLowerCase(Locale.ROOT);
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Asset registry owner thread required");
    }

    public void register(String type, UiAssetProvider provider) {
        checkThread();
        if (type == null || type.isBlank() || provider == null) return;
        String key = normalize(type);
        Slot slot = providers.get(key);
        if (slot != null && slot.kind != null) throw new IllegalStateException("Scoped asset type: " + key);
        if (slot == null) {
            slot = new Slot(null);
            providers.put(key, slot);
        }
        slot.provider = provider;
    }

    /**
     * Register once for the provider lifetime, on the same thread as the registry and scope.
     * A retired type can be registered again with its original kind and a new generation.
     * Names are normalized exactly as legacy names; built-in aliases are not provider aliases.
     */
    public Registration registerScoped(String type, UiAssetKind kind, OwnerScope owner, UiAssetProvider provider) {
        checkThread();
        if (type == null || type.isBlank()) throw new IllegalArgumentException("Missing asset type");
        Objects.requireNonNull(kind);
        Objects.requireNonNull(provider);
        Objects.requireNonNull(owner).requireOpen();
        String key = normalize(type);
        Slot slot = providers.get(key);
        boolean fresh = slot == null;
        if (fresh) {
            if (scopedTypes >= MAX_SCOPED_TYPES) throw new IllegalStateException("Scoped asset type limit");
            slot = new Slot(kind);
        } else if (slot.kind != kind || slot.registration != null) {
            throw new IllegalStateException("Conflicting asset type: " + key);
        }
        long generation = Math.incrementExact(nextGeneration);
        Registration registration = owner.own(new Registration(this, slot, generation));
        nextGeneration = generation;
        slot.generation = generation;
        slot.owner = owner;
        slot.provider = provider;
        slot.registration = registration;
        if (fresh) {
            providers.put(key, slot);
            scopedTypes++;
        }
        return registration;
    }

    public void unregister(String type) {
        checkThread();
        if (type == null || type.isBlank()) return;
        String key = normalize(type);
        Slot slot = providers.get(key);
        if (slot == null) return;
        if (slot.kind == null) providers.remove(key);
        else retire(slot);
    }

    /** Releases providers and their owner references; scoped names remain reserved. */
    public void clear() {
        checkThread();
        var iterator = providers.values().iterator();
        while (iterator.hasNext()) {
            Slot slot = iterator.next();
            if (slot.kind == null) iterator.remove();
            else retire(slot);
        }
    }

    private static void retire(Slot slot) {
        if (slot.registration != null) {
            slot.registration.registry = null;
            slot.registration.slot = null;
        }
        slot.registration = null;
        slot.owner = null;
        slot.provider = null;
    }

    /** Null permits built-in fallback. Scoped results, including unavailable results, never delegate. */
    public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
        checkThread();
        if (type == null || type.isBlank()) return null;
        Slot slot = providers.get(normalize(type));
        if (slot == null) return null;
        if (slot.kind == null) return slot.provider.resolve(props, type, id, width, height);
        if (id == null || id.isBlank()) return null;
        width = validDimension(width) ? width : 16.0f;
        height = validDimension(height) ? height : width;
        long generation = slot.generation;
        Registration registration = slot.registration;
        OwnerScope owner = slot.owner;
        UiAssetProvider provider = slot.provider;
        if (registration == null) return unavailable(slot.kind, id, width, height, generation, UiAssetRef.Availability.ABSENT);
        try {
            if (!current(slot, registration, owner)) {
                return unavailable(slot.kind, id, width, height, generation, UiAssetRef.Availability.ABSENT);
            }
            UiAssetRef result = provider.resolve(props, type, id, width, height);
            if (!current(slot, registration, owner) || result == null) {
                return unavailable(slot.kind, id, width, height, generation, UiAssetRef.Availability.ABSENT);
            }
            if (result.kind() != slot.kind || result.id() == null || result.id().isBlank()
                    || !validDimension(result.intrinsicWidth()) || !validDimension(result.intrinsicHeight())
                    || (result.generation() != 0 && result.generation() != generation)) {
                throw new IllegalArgumentException("Invalid scoped asset reference: " + type);
            }
            return result.withGeneration(generation);
        } catch (RuntimeException failure) {
            owner.reportFailure("ui.asset.resolve", failure);
            return unavailable(slot.kind, id, width, height, generation, UiAssetRef.Availability.FAILED);
        }
    }

    private static boolean current(Slot slot, Registration registration, OwnerScope owner) {
        return slot.registration == registration && owner.isActive() && slot.registration == registration;
    }

    static boolean validDimension(float value) { return Float.isFinite(value) && value >= 0.0f; }

    private static UiAssetRef unavailable(UiAssetKind kind, String id, float width, float height,
                                          long generation, UiAssetRef.Availability availability) {
        return new UiAssetRef(kind, id, width, height, availability, generation, 0L,
                UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    private static final class Slot {
        private final UiAssetKind kind;
        private UiAssetProvider provider;
        private OwnerScope owner;
        private Registration registration;
        private long generation;

        private Slot(UiAssetKind kind) { this.kind = kind; }
    }

    public static final class Registration implements AutoCloseable {
        private UiAssetRegistry registry;
        private Slot slot;
        private final long generation;

        private Registration(UiAssetRegistry registry, Slot slot, long generation) {
            this.registry = registry;
            this.slot = slot;
            this.generation = generation;
        }

        public long generation() { return generation; }

        @Override public void close() {
            if (registry == null) return;
            registry.checkThread();
            if (slot.registration == this) retire(slot);
        }
    }
}
