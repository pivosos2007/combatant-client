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
import java.util.Set;

/**
 * Edge-triggered input bindings indexed by physical key. Each active binding is owned
 * through a {@link BindingHandle} whose lifecycle controls registration, atomic chord
 * replacement, activation gating, and cleanup without global string-key collisions.
 */
public final class InputBindingRegistry {
    private final InputState state;
    private final Set<Binding> bindings = new LinkedHashSet<>();
    private final Map<PhysicalId, Set<Binding>> byPhysicalKey = new HashMap<>();
    // Exact number of queued game-scope presses across all active bindings.
    private int pendingGamePresses;

    InputBindingRegistry(InputState state) {
        this.state = state;
    }

    /**
     * Registers a new ownership-scoped binding handle with the given initial chord.
     * Registering a chord that is already held never synthesizes a press edge.
     */
    public synchronized BindingHandle register(String debugId, InputChord initialChord) {
        String label = (debugId == null || debugId.isBlank()) ? "anonymous" : debugId;
        Binding binding = new Binding(label);
        bindings.add(binding);
        BindingHandle handle = new BindingHandle(binding);
        handle.replace(initialChord == null ? InputChord.EMPTY : initialChord);
        return handle;
    }

    /** A cheap guard for the module-keybind handler on ordinary game input. */
    public synchronized boolean hasPendingGamePress() {
        return pendingGamePresses != 0;
    }

    public synchronized boolean isChordHeld(InputChord chord, InputScope scope) {
        if (chord == null || !chord.isHeld(state)) return false;
        return scope == InputScope.GLOBAL || CombatantInput.focus().snapshot().allowsGameBindings();
    }

    public synchronized boolean isChordHeld(String serializedChord, InputScope scope) {
        return isChordHeld(InputKeyCatalog.parseChord(serializedChord), scope);
    }

    public synchronized boolean isBound(InputChord requested) {
        if (requested == null || requested.isEmpty()) return false;
        for (Binding binding : bindings) {
            if (binding.active && binding.chords.contains(requested)) return true;
        }
        return false;
    }

    public synchronized boolean isBound(String serializedChord) {
        return isBound(InputKeyCatalog.parseChord(serializedChord));
    }

    public synchronized void onFocusChanged(InputFocus.Snapshot focus) {
        if (focus.allowsGameBindings() || pendingGamePresses == 0) return;
        // Queued in-game presses must not replay after closing a screen.
        for (Binding binding : bindings) binding.pendingGame = 0;
        pendingGamePresses = 0;
    }

    synchronized void onStateChanged(InputKey changedKey, InputFocus.Snapshot focus) {
        onFocusChanged(focus);
        Set<Binding> affected = byPhysicalKey.get(PhysicalId.of(changedKey));
        if (affected == null) return;
        for (Binding binding : affected) {
            if (!binding.active) continue;
            boolean held = binding.isHeld(state);
            if (held && !binding.held) {
                binding.pendingGlobal++;
                if (focus.allowsGameBindings()) {
                    binding.pendingGame++;
                    pendingGamePresses++;
                }
            }
            binding.held = held;
        }
    }

    public synchronized void clearState() {
        for (Binding binding : bindings) {
            binding.held = false;
            binding.pendingGame = 0;
            binding.pendingGlobal = 0;
        }
        pendingGamePresses = 0;
    }

    private void indexBinding(Binding binding) {
        if (!binding.active) return;
        for (InputChord chord : binding.chords) {
            for (InputKey key : chord.keys()) {
                byPhysicalKey.computeIfAbsent(PhysicalId.of(key), ignored -> new LinkedHashSet<>()).add(binding);
            }
        }
    }

    private void unindexBinding(Binding binding) {
        for (InputChord chord : binding.chords) {
            for (InputKey key : chord.keys()) {
                PhysicalId physical = PhysicalId.of(key);
                Set<Binding> indexed = byPhysicalKey.get(physical);
                if (indexed == null) continue;
                indexed.remove(binding);
                if (indexed.isEmpty()) byPhysicalKey.remove(physical);
            }
        }
    }

    private void clearPending(Binding binding) {
        pendingGamePresses -= binding.pendingGame;
        binding.pendingGame = 0;
        binding.pendingGlobal = 0;
    }

    /**
     * Ownership handle for a single registered input binding.
     */
    public final class BindingHandle implements AutoCloseable {
        private final Binding binding;
        private boolean closed;

        private BindingHandle(Binding binding) {
            this.binding = binding;
        }

        /**
         * Atomically replaces this handle's active chord. Rebinding to a chord that is
         * already held never synthesizes a press edge.
         */
        public void replace(InputChord chord) {
            InputChord normalized = chord == null ? InputChord.EMPTY : chord;
            synchronized (InputBindingRegistry.this) {
                if (closed) return;
                if (binding.chords.size() == 1 && binding.chords.contains(normalized)) return;
                if (normalized.isEmpty() && binding.chords.isEmpty()) return;

                unindexBinding(binding);
                binding.chords.clear();
                clearPending(binding);

                if (!normalized.isEmpty()) {
                    binding.chords.add(normalized);
                    indexBinding(binding);
                    binding.held = binding.active && binding.isHeld(state);
                    DebugLog.info("[InputBindings] Bound %s = %s", binding.debugId, normalized.serialize());
                } else {
                    binding.held = false;
                    DebugLog.info("[InputBindings] Cleared %s", binding.debugId);
                }
            }
        }

        /**
         * Adds an additional chord to this handle without removing existing chords.
         */
        public void addChord(InputChord chord) {
            if (chord == null || chord.isEmpty()) return;
            synchronized (InputBindingRegistry.this) {
                if (closed) return;
                if (!binding.chords.add(chord)) return;
                if (binding.active) {
                    for (InputKey key : chord.keys()) {
                        byPhysicalKey.computeIfAbsent(PhysicalId.of(key), ignored -> new LinkedHashSet<>()).add(binding);
                    }
                    binding.held = binding.isHeld(state);
                }
            }
        }

        /**
         * Enables or disables listening on this handle while retaining its configured chord.
         */
        public void setActive(boolean active) {
            synchronized (InputBindingRegistry.this) {
                if (closed || binding.active == active) return;
                if (active) {
                    binding.active = true;
                    indexBinding(binding);
                    binding.held = binding.isHeld(state);
                } else {
                    unindexBinding(binding);
                    binding.active = false;
                    binding.held = false;
                    clearPending(binding);
                }
            }
        }

        public boolean isActive() {
            synchronized (InputBindingRegistry.this) {
                return !closed && binding.active;
            }
        }

        public boolean isBound() {
            synchronized (InputBindingRegistry.this) {
                return !closed && !binding.chords.isEmpty();
            }
        }

        public InputChord chord() {
            synchronized (InputBindingRegistry.this) {
                if (closed || binding.chords.isEmpty()) return InputChord.EMPTY;
                return binding.chords.iterator().next();
            }
        }

        public boolean consumePress(InputScope scope) {
            synchronized (InputBindingRegistry.this) {
                if (closed || !binding.active) return false;
                if (scope == InputScope.GLOBAL) {
                    if (binding.pendingGlobal == 0) return false;
                    binding.pendingGlobal--;
                    return true;
                }
                if (!CombatantInput.focus().snapshot().allowsGameBindings()) {
                    pendingGamePresses -= binding.pendingGame;
                    binding.pendingGame = 0;
                    return false;
                }
                if (binding.pendingGame == 0) return false;
                binding.pendingGame--;
                pendingGamePresses--;
                return true;
            }
        }

        public boolean isHeld(InputScope scope) {
            synchronized (InputBindingRegistry.this) {
                if (closed || !binding.active || !binding.isHeld(state)) return false;
                return scope == InputScope.GLOBAL || CombatantInput.focus().snapshot().allowsGameBindings();
            }
        }

        @Override
        public void close() {
            synchronized (InputBindingRegistry.this) {
                if (closed) return;
                closed = true;
                unindexBinding(binding);
                clearPending(binding);
                binding.chords.clear();
                binding.held = false;
                binding.active = false;
                bindings.remove(binding);
                DebugLog.info("[InputBindings] Unregistered %s", binding.debugId);
            }
        }
    }

    private record PhysicalId(InputDevice device, int key) {
        private static PhysicalId of(InputKey key) {
            return new PhysicalId(key.device(), key.physicalKey());
        }
    }

    private static final class Binding {
        private final String debugId;
        private final Set<InputChord> chords = new LinkedHashSet<>();
        private boolean active = true;
        private boolean held;
        private int pendingGame;
        private int pendingGlobal;

        private Binding(String debugId) {
            this.debugId = debugId;
        }

        private boolean isHeld(InputState state) {
            for (InputChord chord : chords) {
                if (chord.isHeld(state)) return true;
            }
            return false;
        }
    }
}
