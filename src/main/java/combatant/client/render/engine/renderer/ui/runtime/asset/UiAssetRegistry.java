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

import java.util.ArrayList;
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
        return registerScoped(type, kind, owner, provider, null);
    }

    /**
     * Registers an internally owned provider with a retirement action. The action runs once,
     * on the owner thread, after revoking the slot and dropping its provider reference.
     * It must release provider ownership without revoking independently acquired pins.
     */
    Registration registerScoped(String type, UiAssetKind kind, OwnerScope owner, UiAssetProvider provider,
                                Runnable onRetired) {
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
        Registration registration = owner.own(new Registration(this, slot, generation, onRetired));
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
        else runRetirement(detach(slot));
    }

    /**
     * Revokes all registrations present at entry; scoped names remain reserved.
     * All slots are detached before invoking cleanup, and every detached cleanup is attempted
     * even if another fails. The first failure is propagated with subsequent failures suppressed.
     */
    public void clear() {
        checkThread();
        var actions = new ArrayList<Runnable>();
        var iterator = providers.values().iterator();
        while (iterator.hasNext()) {
            Slot slot = iterator.next();
            if (slot.kind == null) iterator.remove();
            else {
                Runnable action = detach(slot);
                if (action != null) actions.add(action);
            }
        }
        Throwable failure = null;
        for (Runnable action : actions) {
            try { action.run(); }
            catch (RuntimeException | Error error) {
                if (failure == null) failure = error;
                else if (failure != error) failure.addSuppressed(error);
            }
        }
        if (failure instanceof RuntimeException error) throw error;
        if (failure instanceof Error error) throw error;
    }

    private static Runnable detach(Slot slot) {
        Runnable action = null;
        if (slot.registration != null) {
            var registration = slot.registration;
            action = registration.onRetired;
            registration.onRetired = null;
            registration.registry = null;
            registration.slot = null;
        }
        slot.registration = null;
        slot.owner = null;
        slot.provider = null;
        return action;
    }

    private static void runRetirement(Runnable action) {
        if (action != null) action.run();
    }

    /** Null permits built-in fallback. Scoped results, including unavailable results, never delegate. */
    public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
        return resolve(null, props, type, id, width, height);
    }

    /**
     * Resolves metadata only from the exact scoped registration selected by the document owner.
     * A retired or foreign registration cannot invoke a replacement or a legacy provider.
     * The owner thread must use the original request properties and type.
     *
     * @param expected borrowed registration from this registry
     * @param props original detached provider request
     * @param type original request type
     * @param id original requested asset ID
     * @param width intrinsic width hint in logical units
     * @param height intrinsic height hint in logical units
     * @return scoped metadata, including unavailable metadata, or null if the registration differs;
     *         null must not be interpreted as permission for built-in fallback
     */
    public UiAssetRef resolveScoped(Registration expected, UiProps props, String type, String id,
                                    float width, float height) {
        return resolve(Objects.requireNonNull(expected, "registration"), props, type, id, width, height);
    }

    private UiAssetRef resolve(Registration expected, UiProps props, String type, String id,
                               float width, float height) {
        checkThread();
        if (type == null || type.isBlank()) return null;
        Slot slot = providers.get(normalize(type));
        if (slot == null || expected != null && slot.registration != expected) return null;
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

    /**
     * Captures the active registration, without resolving an asset or acquiring a pin.
     * Its identity is local to this registry and cannot designate a subsequent registration
     * of the same name. The owner activation check may refuse the registration.
     *
     * @param type original request type, normalized by the registry
     * @param capability required native provider capability
     * @return borrowed active registration, or null for a missing, legacy, retired or incompatible provider
     * @throws IllegalStateException off the registry owner thread
     */
    public Registration scopedRegistration(String type, Class<? extends UiAssetProvider> capability) {
        checkThread();
        Objects.requireNonNull(capability, "capability");
        if (type == null || type.isBlank()) return null;
        Slot slot = providers.get(normalize(type));
        if (slot == null || slot.registration == null || !capability.isInstance(slot.provider)) return null;
        Registration registration = slot.registration;
        return current(slot, registration, slot.owner) ? registration : null;
    }

    /**
     * Returns the native capability of the active scoped provider for an admitted generation.
     * The caller must use the original request type and this registry's reference. This does not
     * resolve metadata or authorize a content revision; the capability must verify the request
     * and revision itself. Legacy providers and retired registrations are never eligible.
     */
    public <P extends UiAssetProvider> P scopedProvider(String type, UiAssetRef expected, Class<P> capability) {
        checkThread();
        Objects.requireNonNull(capability, "capability");
        if (type == null || type.isBlank() || expected == null || !expected.isReady()
                || expected.generation() <= 0) return null;
        Slot slot = providers.get(normalize(type));
        if (slot == null || slot.kind != expected.kind() || slot.generation != expected.generation()
                || slot.registration == null || !capability.isInstance(slot.provider)) return null;
        Registration registration = slot.registration;
        UiAssetProvider provider = slot.provider;
        return current(slot, registration, slot.owner) ? capability.cast(provider) : null;
    }

    /**
     * Reports a recoverable failure from native pin acquisition to the registration that
     * authorized the call. Does not invoke activation or resolve metadata again. If the
     * provider or its generation was replaced during acquisition, returns false without
     * reporting to the replacement owner. The caller must propagate an unattributed failure.
     * Only use before a pin has been transferred to the renderer; shared recording and
     * cleanup failures are not isolated by this boundary.
     */
    public boolean reportScopedAcquisitionFailure(String type, UiAssetRef expected,
                                                   UiAssetProvider provider, RuntimeException failure) {
        checkThread();
        Objects.requireNonNull(failure, "failure");
        if (type == null || type.isBlank() || expected == null || provider == null) return false;
        Slot slot = providers.get(normalize(type));
        if (slot == null || slot.registration == null || slot.provider != provider
                || slot.kind != expected.kind() || slot.generation != expected.generation()) return false;
        slot.owner.reportFailure("ui.asset.acquire", failure);
        return true;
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
        private final UiAssetKind kind;
        private Runnable onRetired;

        private Registration(UiAssetRegistry registry, Slot slot, long generation, Runnable onRetired) {
            this.registry = registry;
            this.slot = slot;
            this.generation = generation;
            this.kind = slot.kind;
            this.onRetired = onRetired;
        }

        public long generation() { return generation; }
        public UiAssetKind kind() { return kind; }

        /** Whether this registration still owns its slot; does not evaluate owner activation. */
        boolean isRegistered() {
            if (registry == null) return false;
            registry.checkThread();
            return slot.registration == this;
        }

        @Override public void close() {
            if (registry == null) return;
            registry.checkThread();
            if (slot.registration == this) runRetirement(detach(slot));
        }
    }
}
