/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.addon.ModuleExtensionManager;
import combatant.client.events.Events;
import combatant.client.features.gui.chat.diagnostics.FailureDiagnostics;
import combatant.client.features.gui.mainmenu.CombatantMainMenuScreen;
import combatant.client.input.CombatantInput;
import combatant.client.input.InputScope;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.RuntimeShutdownContext;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.screen.ClientScreen;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.*;
import java.util.function.BooleanSupplier;
import lombok.Setter;
import net.minecraft.client.Minecraft;

public enum ModuleManager {
    ;

    private static final List<Module> modules = new ArrayList<>();
    private static final List<Module> modulesView = Collections.unmodifiableList(modules);
    private static final Map<String, Module> byId = new LinkedHashMap<>();
    private static final Map<Class<? extends Module>, Module> byType = new IdentityHashMap<>();
    private static final Map<Module, OwnerScope> owners = new IdentityHashMap<>();
    private static final List<ModuleStateListener> listeners = new ArrayList<>();
    private static Module[] modulesSnapshot = new Module[0];
    private static volatile ModuleStateListener[] listenerSnapshot = new ModuleStateListener[0];
    private static boolean suppressToggleSound = false;
    @Setter
    private static boolean suppressToggleNotifications = false;
    private static List<String> softPanicEnabledModules = Collections.emptyList();
    private static boolean runtimeReleased = false;

    public static void register(Module module) {
        if (runtimeReleased || RuntimeGate.isJarReplacementMode()) return;
        if (module == null) {
            DebugLog.error("Skipping null module registration");
            return;
        }

        String id = module.name();
        if (id == null || id.isBlank()) {
            DebugLog.error("Skipping module with blank id: %s", null, module.getClass().getName());
            return;
        }

        Class<? extends Module> type = module.getClass();
        if (!hasModuleMetadata(type)) {
            DebugLog.error("Skipping module without metadata annotation: %s", null, type.getName());
            return;
        }

        String normalizedId = normalizeName(id);
        Module existingById = byId.get(normalizedId);
        if (existingById != null) {
            DebugLog.error("Skipping duplicate module id '%s': existing=%s duplicate=%s",
                    null, normalizedId, existingById.getClass().getName(), type.getName());
            return;
        }

        Module existingByType = byType.get(type);
        if (existingByType != null) {
            DebugLog.error("Skipping duplicate module class: %s", null, type.getName());
            return;
        }

        if (modules.contains(module)) {
            DebugLog.error("Skipping duplicate module instance: %s", null, type.getName());
            return;
        }

        // Registration survives soft panic; activation does not.
        OwnerScope owner = new OwnerScope(type, OwnerScope.Lifetime.FEATURE,
                () -> RuntimeGate.canRunModules() && module.isEnabled(),
                (phase, failure) -> FailureIsolation.reportModule(module, phase, failure));
        try {
            if (module instanceof OwnerScope.Participant participant) participant.attachTo(owner);
            owners.put(module, owner);
            modules.add(module);
            byId.put(normalizedId, module);
            byType.put(type, module);
            rebuildSnapshots();
            Events.BUS.register(module, module, module::isEnabled,
                    (phase, cause) -> FailureIsolation.reportModule(module, phase, cause),
                    FailureBoundary.ISOLATE);
            combatant.client.util.target.hud.TargetHudStatusRegistry.register(module);
            ModuleListInfoResolver.prepare(module);
        } catch (RuntimeException failure) {
            owners.remove(module);
            modules.remove(module);
            byId.remove(normalizedId, module);
            byType.remove(type, module);
            try { Events.BUS.unregister(module); }
            catch (RuntimeException cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
            rebuildSnapshots();
            try { owner.close(); }
            catch (RuntimeException cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    /** Client-thread lookup of the registered module lifetime, independent of graphics. */
    public static OwnerScope ownerScope(Module module) {
        OwnerScope owner = owners.get(module);
        if (owner == null || owner.isClosed()) throw new IllegalStateException("Module owner is not registered");
        return owner;
    }

    /** Permanent shutdown only; soft panic suspends activation instead. */
    public static void closeOwnerScopes() {
        for (Module module : modules) {
            OwnerScope owner = owners.remove(module);
            if (owner == null) continue;
            try { module.releaseOwnerResources(); }
            catch (RuntimeException error) { DebugLog.error("Module resource cleanup failed: " + module.name(), error); }
            try { owner.close(); }
            catch (RuntimeException error) { DebugLog.error("Module owner cleanup failed: " + module.name(), error); }
        }
    }

    private static boolean hasModuleMetadata(Class<? extends Module> type) {
        return type.isAnnotationPresent(ModuleInfo.class);
    }

    private static void rebuildSnapshots() {
        modulesSnapshot = modules.toArray(Module[]::new);
    }

    public static Module get(String name) {
        if (runtimeReleased || RuntimeGate.isJarReplacementMode()) return null;
        if (name == null || name.isBlank()) return null;
        Module module = byId.get(normalizeName(name));
        if (module != null && !RuntimeGate.canRunModules() && !(module instanceof RuntimeControlModule)) return null;
        return module;
    }

    public static <T extends Module> T get(Class<T> type) {
        if (runtimeReleased || RuntimeGate.isJarReplacementMode()) return null;
        if (type == null) return null;
        Module module = byType.get(type);
        if (module != null && !RuntimeGate.canRunModules() && !(module instanceof RuntimeControlModule)) return null;
        return module == null ? null : type.cast(module);
    }

    public static <T extends Module> T require(Class<T> type) {
        T module = get(type);
        if (module == null) {
            String typeName = type == null ? "<null>" : type.getName();
            throw new NoSuchElementException("Module is not registered: " + typeName);
        }
        return module;
    }

    public static void toggle(String name) {
        Module m = get(name);
        if (m != null) m.toggle();
    }

    public static void toggle(String name, ModuleActivationSource source) {
        Module m = get(name);
        if (m != null) m.setEnabled(!m.isEnabled(), source);
    }

    private static void runModule(Module module, String phase, Runnable action) {
        if (!module.isEnabled()) return;
        try {
            action.run();
        } catch (RuntimeException e) {
            FailureIsolation.reportModule(module, phase, e);
        }
    }

    public static void tickAll() {
        FailureIsolation.drain();
        FailureDiagnostics.drain();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !RuntimeGate.canRunModules()) return;
        for (Module m : modulesSnapshot) runModule(m, "tick", () -> {
            if (ModuleExtensionManager.beforeTick(m)) {
                m.onTick();
                ModuleExtensionManager.afterTick(m);
            }
        });
    }

    public static void frameAll(float frameDeltaTicks) {
        FailureIsolation.drain();
        FailureDiagnostics.drain();
        if (!RuntimeGate.canRunModules()) return;
        for (Module m : modulesSnapshot) runModule(m, "frame", () -> {
            if (ModuleExtensionManager.beforeFrame(m, frameDeltaTicks)) {
                m.onFrame(frameDeltaTicks);
                ModuleExtensionManager.afterFrame(m, frameDeltaTicks);
            }
        });
    }

    // KEY HANDLING

    public static void handleModuleKeybinds() {
        if (!RuntimeGate.canRunModules() || !CombatantInput.bindings().hasPendingGamePress()) return;
        boolean previousSuppression = suppressToggleSound;
        boolean soundSuppressedThisPass = previousSuppression;
        try {
            Module[] snapshot = modulesSnapshot;
            for (Module m : snapshot) {
                if (m instanceof RuntimeControlModule) continue;
                if (CombatantInput.bindings().consumePress(m.name(), InputScope.GAME)) {
                    setSuppressToggleSound(soundSuppressedThisPass);
                    try { m.toggle(ModuleActivationSource.KEYBIND); }
                    catch (RuntimeException e) { FailureIsolation.reportModule(m, "keybind", e); }
                    soundSuppressedThisPass = true;
                }
            }
        } finally {
            setSuppressToggleSound(previousSuppression);
        }
    }

    public static void tickRuntimeControllers() {
        Module[] snapshot = modulesSnapshot;
        for (Module module : snapshot) {
            if (module instanceof RuntimeControlModule controller) {
                try { controller.onRuntimeControlTick(); }
                catch (RuntimeException e) { FailureIsolation.reportModule(module, "runtime control", e); }
            }
        }
    }

    public static List<String> getEnabledModulesNames() {
        List<String> list = new ArrayList<>();
        Module[] snapshot = modulesSnapshot;
        for (int i = 0; i < snapshot.length; i++) {
            Module m = snapshot[i];
            if (m.isEnabled()) list.add(m.name());
        }
        return list;
    }

    public static List<Module> getKeybindEnabledModules() {
        List<Module> list = new ArrayList<>();
        Module[] snapshot = modulesSnapshot;
        for (int i = 0; i < snapshot.length; i++) {
            Module m = snapshot[i];
            if (m.isEnabledFromKeybind()) list.add(m);
        }
        return list;
    }

    /**
     * View of all registered modules (do not modify).
     */
    public static List<Module> getModules() {
        if (runtimeReleased || RuntimeGate.isJarReplacementMode()) return List.of();
        return modulesView;
    }

    public static void setEnabledModules(List<String> names) {
        if (!RuntimeGate.canRunModules() && !RuntimeGate.canRunRuntimeController()) return;
        boolean prev = suppressToggleNotifications;
        suppressToggleNotifications = true;
        try {
            ObjectOpenHashSet<String> enabledNames = new ObjectOpenHashSet<>();
            if (names != null) {
                for (String name : names) {
                    if (name != null && !name.isBlank()) {
                        enabledNames.add(normalizeName(name));
                    }
                }
            }

            Module[] snapshot = modulesSnapshot;
            for (int i = 0; i < snapshot.length; i++) {
                Module m = snapshot[i];
                boolean shouldEnable = enabledNames.contains(normalizeName(m.name()));
                if (m.isEnabled() != shouldEnable) {
                    m.setEnabled(shouldEnable, ModuleActivationSource.INTERNAL);
                }
            }
        } finally {
            suppressToggleNotifications = prev;
        }
    }

    public static boolean isEnabled(String name) {
        Module m = get(name);
        return m != null && m.isEnabled() && (RuntimeGate.canRunModules() || m instanceof RuntimeControlModule);
    }

    public static void setEnabled(String name, boolean enabled) {
        setEnabled(name, enabled, ModuleActivationSource.MANUAL);
    }

    public static void setEnabled(String name, boolean enabled, ModuleActivationSource source) {
        Module m = get(name);
        if (m == null) return;
        if (enabled && !RuntimeGate.canRunModules() && !(m instanceof RuntimeControlModule)) return;

        if (enabled && name.equals("clickgui")) {
            // ClickGui can also be opened from Combatant's title screen. Its module
            // owns the actual screen transition; other already-open screens stay protected.
            var currentScreen = ClientScreen.current(Minecraft.getInstance());
            if (currentScreen != null && !(currentScreen instanceof CombatantMainMenuScreen)) return;
        }

        m.setEnabled(enabled, source);
    }

    public static boolean setRuntimeEnabledTransient(String name, boolean enabled) {
        Module m = get(name);
        if (m == null) return false;
        m.setRuntimeEnabledTransient(enabled);
        return true;
    }

    public static ModuleCategory getCategory(String name) {
        Module m = get(name);
        return m != null ? m.getCategory() : null;
    }

    /**
     * ClickGUI expects list of module names
     */
    public static List<String> getAllModules() {
        List<String> out = new ArrayList<>();
        Module[] snapshot = modulesSnapshot;
        for (int i = 0; i < snapshot.length; i++) {
            out.add(snapshot[i].name());
        }
        return out;
    }

    /** Each registration owns its own subscription, even if the same listener is registered twice. */
    public static AutoCloseable addListener(ModuleStateListener listener) {
        java.util.Objects.requireNonNull(listener);
        ModuleStateListener registration = listener::onModuleStateChanged;
        synchronized (listeners) {
            listeners.add(registration);
            listenerSnapshot = listeners.toArray(ModuleStateListener[]::new);
        }
        return () -> {
            synchronized (listeners) {
                if (listeners.remove(registration)) listenerSnapshot = listeners.toArray(ModuleStateListener[]::new);
            }
        };
    }

    public static void notifyListeners(Module module, boolean enabled) {
        if (suppressToggleNotifications) {
            return;
        }
        ModuleStateListener[] snapshot = listenerSnapshot;
        for (int i = 0; i < snapshot.length; i++) {
            try {
                snapshot[i].onModuleStateChanged(module, enabled);
            } catch (RuntimeException e) {
                FailureBoundary.requireRecoverable(e);
                DebugLog.error("Module state listener failed: {}", e, module.name());
            }
        }
    }

    //   Sound suppression for batched toggles
    public static boolean isToggleSoundSuppressed() {
        return suppressToggleSound;
    }

    private static void setSuppressToggleSound(boolean suppressed) {
        suppressToggleSound = suppressed;
    }

    public static boolean isToggleNotificationSuppressed() {
        return suppressToggleNotifications;
    }

    /** Runs one lifecycle transition without the ordinary module-toggle sound. */
    public static void runWithToggleSoundSuppressed(Runnable action) {
        if (action == null) return;
        boolean previous = suppressToggleSound;
        suppressToggleSound = true;
        try {
            action.run();
        } finally {
            suppressToggleSound = previous;
        }
    }

    public static boolean callWithToggleSoundSuppressed(BooleanSupplier action) {
        if (action == null) return false;
        boolean previous = suppressToggleSound;
        suppressToggleSound = true;
        try {
            return action.getAsBoolean();
        } finally {
            suppressToggleSound = previous;
        }
    }

    /**
     * Runs config profile application without toggle sounds or module-state notifications.
     */
    public static void runSilentConfigApply(Runnable action) {
        if (action == null) return;
        boolean prevSound = suppressToggleSound;
        boolean prevNotifications = suppressToggleNotifications;
        suppressToggleSound = true;
        suppressToggleNotifications = true;
        try {
            action.run();
        } finally {
            suppressToggleSound = prevSound;
            suppressToggleNotifications = prevNotifications;
        }
    }

    //   CONFIG ORCHESTRATION

    /**
     * Loads and applies config for all modules (enabled state + settings).
     */
    public static void loadAllModuleConfigs() {
        Module[] snapshot = modulesSnapshot;
        DebugLog.config("loadAllModuleConfigs: %d modules", snapshot.length);
        for (int i = 0; i < snapshot.length; i++) {
            Module m = snapshot[i];
            try {
                DebugLog.config("Loading module config -> %s", m.name());
                m.loadAndApplyConfig();
            } catch (RuntimeException e) {
                FailureIsolation.reportModule(m, "config load", e);
            }
        }
    }

    public static void saveAllModuleConfigs() {
        Module[] snapshot = modulesSnapshot;
        for (int i = 0; i < snapshot.length; i++) {
            Module m = snapshot[i];
            try {
                m.saveConfig();
            } catch (Throwable ignored) {
            }
        }
    }

    public static int registeredCount() {
        return modulesSnapshot.length;
    }

    public static void shutdownForRuntime(RuntimeShutdownContext context) {
        if (context == null) return;
        Module[] snapshot = modulesSnapshot;
        List<String> enabled = new ArrayList<>();
        int disabled = 0;
        boolean prevNotifications = suppressToggleNotifications;
        suppressToggleNotifications = true;
        try {
            for (Module module : snapshot) {
                if (module == null) continue;
                if (module.isEnabled()) {
                    enabled.add(module.name());
                    if (!(module instanceof RuntimeControlModule)) {
                        module.setRuntimeEnabledTransient(false);
                        disabled++;
                    }
                }
            }
        } finally {
            suppressToggleNotifications = prevNotifications;
        }
        if (!context.jarReplacement()) {
            softPanicEnabledModules = enabled;
        }
        context.increment("modules_disabled", disabled);
        if (context.jarReplacement()) {
            releaseRuntimeReferences(context);
        }
    }

    public static void restoreAfterSoftPanic(String reason) {
        if (runtimeReleased || RuntimeGate.isJarReplacementMode()) return;
        List<String> restore = softPanicEnabledModules;
        softPanicEnabledModules = Collections.emptyList();
        if (restore == null || restore.isEmpty()) return;
        ObjectOpenHashSet<String> enabledNames = new ObjectOpenHashSet<>();
        for (String name : restore) {
            if (name != null && !name.isBlank()) {
                enabledNames.add(normalizeName(name));
            }
        }
        boolean prevNotifications = suppressToggleNotifications;
        suppressToggleNotifications = true;
        try {
            for (Module module : modulesSnapshot) {
                if (module == null || module instanceof RuntimeControlModule) continue;
                if (enabledNames.contains(normalizeName(module.name()))) {
                    module.setRuntimeEnabledTransient(true);
                }
            }
        } finally {
            suppressToggleNotifications = prevNotifications;
        }
    }

    private static void releaseRuntimeReferences(RuntimeShutdownContext context) {
        runtimeReleased = true;
        FailureIsolation.drain();
        FailureDiagnostics.drain();
        FailureDiagnostics.shutdown();
        FailureIsolation.clearSession();
        combatant.client.features.gui.clickgui.settings.SettingErrorView.clearSession();
        combatant.client.features.gui.clickgui.settings.ModuleSettings.clearSession();
        int moduleCount = modules.size();
        closeOwnerScopes();
        Events.BUS.clear();
        combatant.client.util.target.hud.TargetHudStatusRegistry.clear();
        modules.clear();
        byId.clear();
        byType.clear();
        synchronized (listeners) {
            listeners.clear();
            listenerSnapshot = new ModuleStateListener[0];
        }
        modulesSnapshot = new Module[0];
        context.increment("module_references_released", moduleCount);
    }

    private static String normalizeName(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }
}
