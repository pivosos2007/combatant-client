/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.input;

import combatant.client.util.logging.DebugLog;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Edge-triggered bindings. The physical-key index avoids revisiting every chord
 * for an unrelated keyboard/mouse event; all registry mutations remain serialized.
 */
public final class InputBindingRegistry {
    private final InputState state;
    private final InputFocus focus;
    private final Map<String, Binding> bindings = new HashMap<>();
    private final Map<PhysicalId, Set<Binding>> byPhysicalKey = new HashMap<>();
    // Exact number of queued game-scope presses (not just bindings with pending presses).
    private int pendingGamePresses;

    InputBindingRegistry(InputState state) {
        this(state, CombatantInput.focus());
    }

    InputBindingRegistry(InputState state, InputFocus focus) {
        this.state = Objects.requireNonNull(state, "state");
        this.focus = Objects.requireNonNull(focus, "focus");
    }

    public synchronized void bind(String id, String serializedChord) {
        if (id == null || id.isBlank()) return;
        // Invalid configuration must never degrade into a different, partial hotkey.
        if (!InputKeyCatalog.isValidChord(serializedChord)) return;
        InputChord chord = InputKeyCatalog.parseChord(serializedChord);
        if (chord.isEmpty()) return;
        Binding existing = bindings.get(id);
        if (existing != null && existing.owner != null) return;
        Binding binding = existing != null ? existing : bindings.computeIfAbsent(id, ignored -> new Binding());
        if (!binding.chords.add(chord)) return;
        for (InputKey key : chord.keys()) {
            byPhysicalKey.computeIfAbsent(PhysicalId.of(key), ignored -> new LinkedHashSet<>()).add(binding);
        }
        // As before, registering a chord while held never synthesizes a press edge.
        binding.held = binding.isHeld(state);
        DebugLog.info("[InputBindings] Registered %s = %s", id, serializedChord);
    }

    public synchronized void unbind(String id) {
        if (id == null) return;
        Binding existing = bindings.get(id);
        if (existing == null || existing.owner != null) return;
        removeBindingLocked(id, existing);
    }

    private void clearChordsLocked(Binding binding) {
        pendingGamePresses = Math.max(0, pendingGamePresses - binding.pendingGame);
        binding.pendingGame = 0;
        binding.pendingGlobal = 0;
        for (InputChord chord : binding.chords) {
            for (InputKey key : chord.keys()) {
                PhysicalId physical = PhysicalId.of(key);
                Set<Binding> indexed = byPhysicalKey.get(physical);
                if (indexed == null) continue;
                indexed.remove(binding);
                if (indexed.isEmpty()) byPhysicalKey.remove(physical);
            }
        }
        binding.chords.clear();
        binding.held = false;
    }

    private void removeBindingLocked(String id, Binding binding) {
        bindings.remove(id, binding);
        clearChordsLocked(binding);
        DebugLog.info("[InputBindings] Unregistered %s", id);
    }

    /**
     * Registers or reclaims an owned binding and returns an opaque handle.
     * Returns {@code null} if {@code owner}/{@code id} is invalid or {@code id}
     * is currently owned by a different owner. Reserves {@code id} even when
     * {@code initialChord} is empty ({@code NONE}).
     */
    public synchronized OwnedBinding registerOwned(Object owner, String id, InputChord initialChord) {
        if (owner == null || id == null || id.isBlank()) return null;
        Binding existing = bindings.get(id);
        if (existing != null && existing.owner != null && existing.owner != owner) return null;
        Binding binding = existing != null ? existing : new Binding();
        binding.owner = owner;
        bindings.put(id, binding);
        replaceChordLocked(id, binding, initialChord);
        return new OwnedBinding(binding, owner, id);
    }

    private void replaceChordLocked(String id, Binding binding, InputChord chord) {
        clearChordsLocked(binding);
        if (chord == null || chord.isEmpty()) return;
        binding.chords.add(chord);
        for (InputKey key : chord.keys()) {
            byPhysicalKey.computeIfAbsent(PhysicalId.of(key), ignored -> new LinkedHashSet<>()).add(binding);
        }
        binding.held = binding.isHeld(state);
        DebugLog.info("[InputBindings] Registered %s = %s", id, InputKeyCatalog.serializeChord(chord.keys()));
    }

    /** Opaque ownership handle for one registered binding id. */
    public final class OwnedBinding implements AutoCloseable {
        private final Binding binding;
        private final Object owner;
        private final String id;
        private volatile boolean closed;

        private OwnedBinding(Binding binding, Object owner, String id) {
            this.binding = binding;
            this.owner = owner;
            this.id = id;
        }

        private boolean isValidLocked() {
            return !closed && bindings.get(id) == binding && binding.owner == owner;
        }

        public boolean isAttached() {
            synchronized (InputBindingRegistry.this) {
                return isValidLocked();
            }
        }

        public String id() {
            return id;
        }

        public boolean replace(InputChord chord) {
            synchronized (InputBindingRegistry.this) {
                if (!isValidLocked()) return false;
                replaceChordLocked(id, binding, chord);
                return true;
            }
        }

        public boolean consumePress(InputScope scope) {
            if (scope == null) return false;
            synchronized (InputBindingRegistry.this) {
                if (!isValidLocked()) return false;
                return consumePressLocked(binding, scope);
            }
        }

        public void discardPending(InputScope scope) {
            if (scope == null) return;
            synchronized (InputBindingRegistry.this) {
                if (!isValidLocked()) return;
                if (scope == InputScope.GLOBAL) {
                    binding.pendingGlobal = 0;
                } else {
                    pendingGamePresses = Math.max(0, pendingGamePresses - binding.pendingGame);
                    binding.pendingGame = 0;
                }
            }
        }

        public boolean isHeld(InputScope scope) {
            if (scope == null) return false;
            synchronized (InputBindingRegistry.this) {
                if (!isValidLocked() || !binding.isHeld(state)) return false;
                return scope == InputScope.GLOBAL || focus.snapshot().allowsGameBindings();
            }
        }

        public boolean isPhysicallyHeld() {
            synchronized (InputBindingRegistry.this) {
                return isValidLocked() && binding.isHeld(state);
            }
        }

        @Override
        public void close() {
            synchronized (InputBindingRegistry.this) {
                if (closed) return;
                closed = true;
                if (bindings.get(id) == binding && binding.owner == owner) {
                    removeBindingLocked(id, binding);
                }
            }
        }
    }

    public synchronized boolean replaceOwned(Object owner, String id, InputChord chord) {
        if (owner == null || id == null || id.isBlank()) return false;
        Binding existing = bindings.get(id);
        if (existing != null && existing.owner != null && existing.owner != owner) return false;
        Binding binding = existing != null ? existing : new Binding();
        binding.owner = owner;
        bindings.put(id, binding);
        replaceChordLocked(id, binding, chord);
        return true;
    }

    public synchronized void unbindOwned(Object owner, String id) {
        if (owner == null || id == null) return;
        Binding binding = bindings.get(id);
        if (binding == null || binding.owner != owner) return;
        removeBindingLocked(id, binding);
    }

    public synchronized boolean canReplaceOwned(Object owner, String id) {
        if (owner == null || id == null || id.isBlank()) return false;
        Binding existing = bindings.get(id);
        return existing == null || existing.owner == null || existing.owner == owner;
    }

    public synchronized boolean consumePress(String id, InputScope scope) {
        if (id == null || scope == null) return false;
        Binding binding = bindings.get(id);
        if (binding == null) return false;
        return consumePressLocked(binding, scope);
    }

    public synchronized boolean consumePressOwned(Object owner, String id, InputScope scope) {
        Binding binding = ownedBinding(owner, id);
        if (binding == null || scope == null) return false;
        return consumePressLocked(binding, scope);
    }

    public synchronized void discardPendingOwned(Object owner, String id, InputScope scope) {
        Binding binding = ownedBinding(owner, id);
        if (binding == null || scope == null) return;
        if (scope == InputScope.GLOBAL) {
            binding.pendingGlobal = 0;
        } else {
            pendingGamePresses = Math.max(0, pendingGamePresses - binding.pendingGame);
            binding.pendingGame = 0;
        }
    }

    public synchronized boolean isHeldOwned(Object owner, String id, InputScope scope) {
        Binding binding = ownedBinding(owner, id);
        if (binding == null || scope == null || !binding.isHeld(state)) return false;
        return scope == InputScope.GLOBAL || focus.snapshot().allowsGameBindings();
    }

    /** Physical chord state for HUD indicators, independent of focus and execution gates. */
    public synchronized boolean isHeldOwnedPhysical(Object owner, String id) {
        Binding binding = ownedBinding(owner, id);
        return binding != null && binding.isHeld(state);
    }

    private Binding ownedBinding(Object owner, String id) {
        if (owner == null || id == null) return null;
        Binding binding = bindings.get(id);
        return binding != null && binding.owner == owner ? binding : null;
    }

    private boolean consumePressLocked(Binding binding, InputScope scope) {
        if (scope == InputScope.GLOBAL) {
            if (binding.pendingGlobal == 0) return false;
            binding.pendingGlobal--;
            return true;
        }
        if (!focus.snapshot().allowsGameBindings()) {
            // Clearing one binding is consistent with the original consumer behavior.
            pendingGamePresses = Math.max(0, pendingGamePresses - binding.pendingGame);
            binding.pendingGame = 0;
            return false;
        }
        if (binding.pendingGame == 0) return false;
        binding.pendingGame--;
        pendingGamePresses = Math.max(0, pendingGamePresses - 1);
        return true;
    }

    /** A cheap guard for the module-keybind handler on ordinary game input. */
    public synchronized boolean hasPendingGamePress() {
        return pendingGamePresses != 0;
    }

    public synchronized boolean isHeld(String id, InputScope scope) {
        if (id == null || scope == null) return false;
        Binding binding = bindings.get(id);
        if (binding == null || !binding.isHeld(state)) return false;
        return scope == InputScope.GLOBAL || focus.snapshot().allowsGameBindings();
    }

    public synchronized boolean isChordHeld(String serializedChord, InputScope scope) {
        if (scope == null || !InputKeyCatalog.isValidChord(serializedChord)) return false;
        InputChord chord = InputKeyCatalog.parseChord(serializedChord);
        if (chord.isEmpty() || !chord.isHeld(state)) return false;
        return scope == InputScope.GLOBAL || focus.snapshot().allowsGameBindings();
    }

    public synchronized boolean isBound(String serializedChord) {
        if (!InputKeyCatalog.isValidChord(serializedChord)) return false;
        InputChord requested = InputKeyCatalog.parseChord(serializedChord);
        if (requested.isEmpty()) return false;
        for (Binding binding : bindings.values()) {
            if (binding.chords.contains(requested)) return true;
        }
        return false;
    }

    public synchronized void onFocusChanged(InputFocus.Snapshot focus) {
        if (focus == null || focus.allowsGameBindings() || pendingGamePresses == 0) return;
        // Queued in-game presses must not replay after closing a screen.
        for (Binding binding : bindings.values()) binding.pendingGame = 0;
        pendingGamePresses = 0;
    }

    synchronized void onStateChanged(InputKey changedKey, InputFocus.Snapshot focus) {
        if (changedKey == null || focus == null) return;
        onFocusChanged(focus);
        Set<Binding> affected = byPhysicalKey.get(PhysicalId.of(changedKey));
        if (affected == null) return;
        for (Binding binding : affected) {
            boolean held = binding.isHeld(state);
            if (held && !binding.held) {
                if (binding.pendingGlobal < Integer.MAX_VALUE) binding.pendingGlobal++;
                if (focus.allowsGameBindings()) {
                    if (binding.pendingGame < Integer.MAX_VALUE) binding.pendingGame++;
                    if (pendingGamePresses < Integer.MAX_VALUE) pendingGamePresses++;
                }
            }
            binding.held = held;
        }
    }

    public synchronized void clearPendingPresses() {
        for (Binding binding : bindings.values()) {
            binding.pendingGame = 0;
            binding.pendingGlobal = 0;
            binding.held = binding.isHeld(state);
        }
        pendingGamePresses = 0;
    }

    public synchronized void clearState() {
        for (Binding binding : bindings.values()) {
            binding.held = false;
            binding.pendingGame = 0;
            binding.pendingGlobal = 0;
        }
        pendingGamePresses = 0;
    }

    private record PhysicalId(InputDevice device, int key) {
        private static PhysicalId of(InputKey key) {
            return new PhysicalId(key.device(), key.physicalKey());
        }
    }

    private static final class Binding {
        private final Set<InputChord> chords = new LinkedHashSet<>();
        private Object owner;
        private boolean held;
        private int pendingGame;
        private int pendingGlobal;

        private boolean isHeld(InputState state) {
            for (InputChord chord : chords) {
                if (chord.isHeld(state)) return true;
            }
            return false;
        }
    }
}
