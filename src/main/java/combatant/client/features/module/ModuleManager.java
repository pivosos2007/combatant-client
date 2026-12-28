/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.addon.ModuleExtensionManager;
import combatant.client.events.Events;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.RuntimeShutdownContext;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.util.logging.DebugLog;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;

public enum ModuleManager {
    ;

    private static final List<Module> modules = new ArrayList<>();
    private static final List<Module> modulesView = Collections.unmodifiableList(modules);
    private static final Map<String, Module> byId = new LinkedHashMap<>();
    private static final Map<String, Module> byAlias = new LinkedHashMap<>();
    private static final Map<Class<? extends Module>, Module> byType = new IdentityHashMap<>();
    private static final Map<Module, OwnerScope> owners = new IdentityHashMap<>();
    private static Module[] modulesSnapshot = new Module[0];
    private static volatile Module[] tickSubscribers = new Module[0];
    private static volatile boolean[] tickExtensionHooks = new boolean[0];
    /** Opt-in only. Normal module ticks and addon hooks require a live player. */
    public interface MenuTick {
        void onMenuTick();
    }

    private static volatile Module[] menuSubscribers = new Module[0];
    private static volatile Module[] frameSubscribers = new Module[0];
    private static volatile boolean[] frameExtensionHooks = new boolean[0];
    private static List<String> softPanicEnabledModules = Collections.emptyList();
    private static boolean runtimeReleased = false;
    private static volatile long registrationRevision;

    private record CallbackFlags(boolean tick, boolean frame) { }

    private static final ClassValue<CallbackFlags> CALLBACK_FLAGS = new ClassValue<>() {
        @Override
        protected CallbackFlags computeValue(Class<?> type) {
            return new CallbackFlags(overrides(type, "onTick"), overrides(type, "onFrame", float.class));
        }

        private boolean overrides(Class<?> type, String name, Class<?>... parameters) {
            try {
                return type.getMethod(name, parameters).getDeclaringClass() != Module.class;
            } catch (NoSuchMethodException missing) {
                return false;
            }
        }
    };

    /**
     * EventBus already applies ErrorHandler.canRun to ISOLATE subscribers, so lifecycle state is
     * enough unless a module overrides the public enabled gate (for example Freecam's owner check).
     */
    private static final ClassValue<Boolean> OVERRIDES_ENABLED_GATE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("isEnabled").getDeclaringClass() != Module.class;
            } catch (NoSuchMethodException missing) {
                return true;
            }
        }
    };

    public static void register(Module module) {
        if (module == null) {
            DebugLog.error("Skipping null module registration");
            return;
        }
        if (runtimeReleased || RuntimeGate.isJarReplacementMode()) {
            cleanupRejectedModule(module);
            return;
        }

        String id = module.name();
        if (id == null || id.isBlank()) {
            DebugLog.error("Skipping module with blank id: %s", null, module.getClass().getName());
            cleanupRejectedModule(module);
            return;
        }

        Class<? extends Module> type = module.getClass();
        if (!hasModuleMetadata(type)) {
            DebugLog.error("Skipping module without metadata annotation: %s", null, type.getName());
            cleanupRejectedModule(module);
            return;
        }

        if (modules.contains(module)) {
            DebugLog.error("Skipping duplicate module instance: %s", null, type.getName());
            return;
        }

        String normalizedId = normalizeName(id);
        Module existingById = byId.get(normalizedId);
        if (existingById != null) {
            DebugLog.error("Skipping duplicate module id '%s': existing=%s duplicate=%s",
                    null, normalizedId, existingById.getClass().getName(), type.getName());
            cleanupRejectedModule(module);
            return;
        }

        Module existingByType = byType.get(type);
        if (existingByType != null) {
            DebugLog.error("Skipping duplicate module class: %s", null, type.getName());
            cleanupRejectedModule(module);
            return;
        }

        Module idAliasOwner = byAlias.get(normalizedId);
        if (idAliasOwner != null) {
            DebugLog.error("Skipping module id '%s' conflicting with alias of %s: duplicate=%s",
                    null, normalizedId, idAliasOwner.getClass().getName(), type.getName());
            cleanupRejectedModule(module);
            return;
        }
        for (String alias : module.getAliases()) {
            String aliasKey = normalizeName(alias);
            Module idOwner = byId.get(aliasKey);
            if (idOwner != null) {
                DebugLog.error("Skipping module alias '%s' conflicting with module id of %s: duplicate=%s",
                        null, alias, idOwner.getClass().getName(), type.getName());
                cleanupRejectedModule(module);
                return;
            }
            Module aliasOwner = byAlias.get(aliasKey);
            if (aliasOwner != null) {
                DebugLog.error("Skipping duplicate module alias '%s': existing=%s duplicate=%s",
                        null, alias, aliasOwner.getClass().getName(), type.getName());
                cleanupRejectedModule(module);
                return;
            }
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
            for (String alias : module.getAliases()) byAlias.put(normalizeName(alias), module);
            byType.put(type, module);
            rebuildSnapshots();
            BooleanSupplier eventGate = OVERRIDES_ENABLED_GATE.get(type)
                    ? module::isEnabled
                    : module::isLifecycleEnabled;
            Events.BUS.register(module, module, eventGate,
                    (phase, cause) -> FailureIsolation.reportModule(module, phase, cause),
                    FailureBoundary.ISOLATE);
        } catch (RuntimeException failure) {
            owners.remove(module);
            modules.remove(module);
            byId.remove(normalizedId, module);
            for (String alias : module.getAliases()) byAlias.remove(normalizeName(alias), module);
            byType.remove(type, module);
            try { Events.BUS.unregister(module); }
            catch (RuntimeException cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
            rebuildSnapshots();
            try { owner.close(); }
            catch (RuntimeException cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
            try { module.discardRejectedRegistration(); }
            catch (RuntimeException cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
            throw failure;
        }
        registrationRevision++;
    }

    private static void cleanupRejectedModule(Module module) {
        try { module.discardRejectedRegistration(); }
        catch (RuntimeException cleanup) {
            DebugLog.error("Module registration cleanup failed: %s", cleanup, module.getClass().getName());
        }
    }

    /** Monotonic change marker for independent provider indexes built from the registry. */
    public static long registrationRevision() {
        return registrationRevision;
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
        Module[] snapshot = modules.toArray(Module[]::new);
        modulesSnapshot = snapshot;
        List<Module> tick = new ArrayList<>();
        List<Module> menu = new ArrayList<>();
        List<Module> frame = new ArrayList<>();
        for (Module module : snapshot) {
            CallbackFlags flags = CALLBACK_FLAGS.get(module.getClass());
            boolean extensionHooks = ModuleExtensionManager.hasExtensions(module);
            if (module instanceof MenuTick) menu.add(module);
            if (flags.tick() || extensionHooks) tick.add(module);
            if (flags.frame() || extensionHooks) frame.add(module);
        }
        menuSubscribers = menu.toArray(Module[]::new);
        tickSubscribers = tick.toArray(Module[]::new);
        tickExtensionHooks = extensionFlags(tickSubscribers);
        frameSubscribers = frame.toArray(Module[]::new);
        frameExtensionHooks = extensionFlags(frameSubscribers);
    }

    private static boolean[] extensionFlags(Module[] subscribers) {
        boolean[] flags = new boolean[subscribers.length];
        for (int i = 0; i < subscribers.length; i++) {
            flags[i] = ModuleExtensionManager.hasExtensions(subscribers[i]);
        }
        return flags;
    }

    /** Rebuilds phase subscriber arrays after addon extension ownership changes. */
    public static void refreshPhaseSubscriptions() {
        rebuildSnapshots();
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

    public static void tickAll() {
        FailureIsolation.drain();
        Minecraft mc = Minecraft.getInstance();
        if (!RuntimeGate.canRunModules()) return;
        if (mc.player == null) {
            Module[] menu = menuSubscribers;
            for (int i = 0; i < menu.length; i++) {
                Module module = menu[i];
                if (!module.isEnabled()) continue;
                try {
                    ((MenuTick) module).onMenuTick();
                } catch (RuntimeException e) {
                    FailureIsolation.reportModule(module, "menu tick", e);
                }
            }
            return;
        }
        Module[] tick = tickSubscribers;
        boolean[] tickHooks = tickExtensionHooks;
        for (int i = 0; i < tick.length; i++) {
            Module m = tick[i];
            if (!m.isEnabled()) continue;
            boolean hasHooks = i < tickHooks.length && tickHooks[i];
            try {
                if (!hasHooks) {
                    m.onTick();
                } else if (ModuleExtensionManager.beforeTick(m)) {
                    m.onTick();
                    ModuleExtensionManager.afterTick(m);
                }
            } catch (RuntimeException e) {
                FailureIsolation.reportModule(m, "tick", e);
            }
        }
    }

    public static void frameAll(float frameDeltaTicks) {
        FailureIsolation.drain();
        if (!RuntimeGate.canRunModules()) return;
        Module[] frame = frameSubscribers;
        boolean[] frameHooks = frameExtensionHooks;
        for (int i = 0; i < frame.length; i++) {
            Module m = frame[i];
            if (!m.isEnabled()) continue;
            boolean hasHooks = i < frameHooks.length && frameHooks[i];
            try {
                if (!hasHooks) {
                    m.onFrame(frameDeltaTicks);
                } else if (ModuleExtensionManager.beforeFrame(m, frameDeltaTicks)) {
                    m.onFrame(frameDeltaTicks);
                    ModuleExtensionManager.afterFrame(m, frameDeltaTicks);
                }
            } catch (RuntimeException e) {
                FailureIsolation.reportModule(m, "frame", e);
            }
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
        ModuleStateEvents.runWithoutNotifications(() -> {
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
        });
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

        if (enabled && m instanceof ModuleActivationGuard guard && !guard.allowActivation()) return;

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

    public static int registeredCount() {
        return modulesSnapshot.length;
    }

    public static void shutdownForRuntime(RuntimeShutdownContext context) {
        if (context == null) return;
        Module[] snapshot = modulesSnapshot;
        List<String> enabled = new ArrayList<>();
        int[] disabled = new int[1];
        ModuleStateEvents.runWithoutNotifications(() -> {
            for (Module module : snapshot) {
                if (module == null) continue;
                if (module.isEnabled()) {
                    enabled.add(module.name());
                    if (!(module instanceof RuntimeControlModule)) {
                        module.setRuntimeEnabledTransient(false);
                        disabled[0]++;
                    }
                }
            }
        });
        if (!context.jarReplacement()) {
            softPanicEnabledModules = enabled;
        }
        context.increment("modules_disabled", disabled[0]);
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
        ModuleStateEvents.runWithoutNotifications(() -> {
            for (Module module : modulesSnapshot) {
                if (module == null || module instanceof RuntimeControlModule) continue;
                if (enabledNames.contains(normalizeName(module.name()))) {
                    module.setRuntimeEnabledTransient(true);
                }
            }
        });
    }

    private static void releaseRuntimeReferences(RuntimeShutdownContext context) {
        runtimeReleased = true;
        FailureIsolation.drain();
        FailureIsolation.clearSession();
        int moduleCount = modules.size();
        closeOwnerScopes();
        Events.BUS.clear();
        modules.clear();
        byId.clear();
        byAlias.clear();
        byType.clear();
        modulesSnapshot = new Module[0];
        tickSubscribers = new Module[0];
        tickExtensionHooks = new boolean[0];
        menuSubscribers = new Module[0];
        frameSubscribers = new Module[0];
        frameExtensionHooks = new boolean[0];
        registrationRevision++;
        context.increment("module_references_released", moduleCount);
    }

    private static String normalizeName(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }
}
