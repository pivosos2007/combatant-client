/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.values.V8Value;
import com.caoccao.javet.values.reference.V8ValueFunction;
import com.caoccao.javet.values.reference.V8ValueObject;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;

import java.util.ArrayList;
import java.util.List;

final class JavetUiEngine implements UiScriptEngine {
    private static final String BOOTSTRAP_SOURCE = """
            globalThis.global = globalThis;
            globalThis.console = globalThis.console || {
              log() {}, info() {}, warn() {}, error() {}, debug() {}, trace() {}
            };
            """;

    private static final String RESOLVE_RENDER_SOURCE = "(() => {\n" + UiScriptPacket.INTRINSICS_SOURCE
            + UiScriptEditCodec.BINDER_SOURCE
            + UiScriptResultPacket.ENCODER_SOURCE
            + "return function(namespace, track, expectedGeneration, expectedInstance) {\n"
            + UiScriptPacket.DECODER_SOURCE + """
            const defaultExport = namespace.default;
            let render;
            if (typeof namespace.render === "function") render = namespace.render.bind(undefined);
            else if (typeof namespace.buildTemplate === "function") render = namespace.buildTemplate.bind(undefined);
            else if (typeof defaultExport === "function") render = defaultExport.bind(undefined);
            else if (defaultExport && typeof defaultExport.render === "function") render = defaultExport.render.bind(defaultExport);
            else if (defaultExport && typeof defaultExport.buildTemplate === "function") render = defaultExport.buildTemplate.bind(defaultExport);
            if (typeof render !== "function") throw new Error("Script module does not export render(ctx)");
            if (typeof track !== "function" || track.length !== 2) {
              throw new Error("Incompatible UI dependency tracker");
            }
            const templates = newResultTemplates();
            const settingEdit = typeof namespace.settingEdit === "function"
                    ? bindSettingEdit(namespace.settingEdit, expectedGeneration, expectedInstance) : null;
            const animationExchange = typeof namespace.animationExchange === "function"
                    ? namespace.animationExchange.bind(undefined) : null;
            return { settingEdit, animationExchange, render: (packet, memory) => {
                       const result = render(decodeContext(packet));
                       return encodeResult(result, false, expectedGeneration, expectedInstance, packetRevision, acknowledgedResultRevision, templates, memory);
                     }, tracked: (packet, memory) => {
                       const result = track(render, decodeContext(packet));
                       return encodeResult(result, true, expectedGeneration, expectedInstance, packetRevision, acknowledgedResultRevision, templates, memory);
                     } };
            }; })()
            """;

    private final Thread owner = Thread.currentThread();
    private final UiScriptResultPacket resultPacket = new UiScriptResultPacket();
    private final UiScriptPacket requestPacket = new UiScriptPacket();
    private final java.util.Set<InstanceImpl> instances = new java.util.HashSet<>();
    private JavetScriptSession session;
    private V8ValueFunction binder;
    private final List<Core> cores = new ArrayList<>();
    private Core warmCore;
    private boolean closed;
    private long isolateCreations;
    private long nextInstanceId;

    private void checkOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("UI engine accessed outside its lane");
    }

    @Override public Instance openInstance() {
        checkOwner();
        if (closed) throw new IllegalStateException("UI engine is closed");
        InstanceImpl instance = new InstanceImpl();
        instances.add(instance);
        return instance;
    }

    long isolateCreations() { checkOwner(); return isolateCreations; }
    int instanceCount() { checkOwner(); return instances.size(); }
    int referenceCount() { checkOwner(); return session == null ? 0 : session.runtime().getReferenceCount(); }
    UiScriptV8BackingMemory.Snapshot backingMemorySnapshot() {
        checkOwner();
        return session == null ? null : session.backingMemorySnapshot();
    }

    @Override public void close() {
        checkOwner();
        if (closed) return;
        closed = true;
        for (InstanceImpl instance : List.copyOf(instances)) instance.close();
        closeRuntime();
    }

    private Prepared bind(JavetScriptSession target, Core sharedCore, UiScriptModule module,
                          UiScriptModuleLoader.SourceSet sources, long instanceId) throws JavetException {
        V8Runtime runtime = target.runtime();
        JavetUiModuleGraph graph = new JavetUiModuleGraph(target, sources, sharedCore.graph);
        JavetScriptSession.Function render = null;
        JavetScriptSession.Function tracked = null;
        JavetScriptSession.Function settingEdit = null;
        JavetScriptSession.Function animationExchange = null;
        boolean published = false;
        sharedCore.activate();
        runtime.setV8ModuleResolver(graph);
        try (var guard = runtime.getGuard();
             V8ValueObject tracker = sharedCore.graph.evaluate(UiScriptModuleLoader.TRACKER);
             V8Value track = tracker.get("renderTracked");
             V8ValueObject namespace = graph.evaluate(module.id());
             var expectedGeneration = runtime.createV8ValueLong(sources.generation());
             var expectedInstance = runtime.createV8ValueLong(instanceId);
             V8ValueObject bound = binder.call(runtime.getGlobalObject(), namespace, track, expectedGeneration, expectedInstance)) {
            render = target.retainFunction(bound.get("render"), "render");
            tracked = target.retainFunction(bound.get("tracked"), "tracked render");
            V8Value edit = bound.get("settingEdit");
            if (edit instanceof V8ValueFunction) settingEdit = target.retainFunction(edit, "setting edit");
            else if (edit != null) edit.close();
            V8Value animation = bound.get("animationExchange");
            if (animation instanceof V8ValueFunction) animationExchange = target.retainFunction(animation, "animation exchange");
            else if (animation != null) animation.close();
            var imports = new java.util.HashSet<>(graph.imports());
            imports.addAll(sharedCore.graph.imports());
            if (!module.recordImports(sources, imports)) {
                throw new IllegalStateException("Resource generation changed during UI linking: " + module.id());
            }
            graph.seal();
            Prepared result = new Prepared(module, sources.generation(), graph, sharedCore, render, tracked, settingEdit, animationExchange, new UiScriptResultPacket.Templates(), new UiScriptPacket.InputBase());
            sharedCore.references++;
            published = true;
            return result;
        } finally {
            runtime.setV8ModuleResolver(null);
            if (!published) {
                if (animationExchange != null) animationExchange.close();
                if (settingEdit != null) settingEdit.close();
                if (tracked != null) tracked.close();
                if (render != null) render.close();
                graph.close();
            }
        }
    }

    private Prepared prepare(UiScriptModule module, UiScriptModuleLoader.SourceSet sources, long instanceId) throws JavetException {
        if (session == null || !session.isUsable()) {
            closeRuntime();
            UiV8StartupSnapshot.PreparedRuntime boot = UiV8StartupSnapshot.createRuntime(this);
            session = boot.session();
            isolateCreations++;
            if (!boot.hasUiCore()) installCore(session.runtime());
        }
        if (binder == null) {
            var runtime = session.runtime();
            try (var guard = runtime.getGuard()) {
                binder = runtime.getExecutor(RESOLVE_RENDER_SOURCE).setResourceName("combatant:ui/bind-render").execute();
            }
        }
        sources.prepareTransforms(session);
        Core selected = null;
        for (Core candidate : cores) {
            if (candidate.graph.matches(sources)) { selected = candidate; break; }
        }
        if (selected == null) {
            V8Runtime runtime = session.runtime();
            JavetUiModuleGraph graph = new JavetUiModuleGraph(session, sources);
            V8ValueObject uiObject = null;
            boolean retained = false;
            runtime.setV8ModuleResolver(graph);
            try (var guard = runtime.getGuard(); V8ValueObject api = graph.evaluate(UiScriptModuleLoader.API)) {
                V8Value value = api.get("ui");
                if (!(value instanceof V8ValueObject object)) {
                    value.close();
                    throw new IllegalStateException("UI API does not export ui");
                }
                uiObject = object;
                runtime.getGlobalObject().set("ui", uiObject);
                try (V8ValueObject tracker = graph.evaluate(UiScriptModuleLoader.TRACKER)) { }
                graph.seal();
                selected = new Core(graph, uiObject);
                cores.add(selected);
                retained = true;
            } finally {
                runtime.setV8ModuleResolver(null);
                runtime.getGlobalObject().delete("ui");
                if (!retained) {
                    if (uiObject != null) uiObject.close();
                    graph.close();
                }
            }
        }
        try {
            return bind(session, selected, module, sources, instanceId);
        } finally {
            pruneCores();
        }
    }

    private void pruneCores() {
        var iterator = cores.iterator();
        while (iterator.hasNext()) {
            Core core = iterator.next();
            if (core.references == 0 && core != warmCore) {
                core.close();
                iterator.remove();
            }
        }
    }

    private final class Core implements AutoCloseable {
        private final JavetUiModuleGraph graph;
        private final V8ValueObject ui;
        private int references;

        private Core(JavetUiModuleGraph graph, V8ValueObject ui) { this.graph = graph; this.ui = ui; }
        private void activate() throws JavetException { session.runtime().getGlobalObject().set("ui", ui); }
        @Override public void close() {
            try { ui.close(); }
            catch (JavetException failure) { combatant.client.util.logging.DebugLog.warn("[Javet] Failed to release API: %s", failure); }
            graph.close();
        }
    }

    /** Snapshot contains only immutable schema and host globals; ESM is linked from current resources. */
    static void installCore(V8Runtime runtime) throws JavetException {
        runtime.getExecutor(BOOTSTRAP_SOURCE).executeVoid();
        runtime.getExecutor(UiScriptHostApiSource.contractBootstrapSource())
                .setResourceName("combatant:ui/api/ui.contract.json").executeVoid();
    }

    private final class InstanceImpl implements Instance {
        private final long instanceId = ++nextInstanceId;
        private long requestRevision, editRevision;
        private Prepared prepared;
        private PendingOwner pendingOwner;
        // Only detached identities cross the lane boundary; Prepared remains lane-confined.
        private volatile UiScriptRenderResult.Publication pendingPublication, liveAcknowledgement;
        private long acknowledgedOwnerRevision;
        private UiScriptAnimationExchange animationExchange;
        private boolean released;

        @Override public UiScriptRenderResult render(UiScriptModule module, UiScriptRenderContext context) {
            return evaluate(module, context, false, false);
        }

        @Override public UiScriptRenderResult renderTracked(UiScriptModule module, UiScriptRenderContext context) {
            return evaluate(module, context, true, false);
        }

        @Override public UiScriptRenderResult renderForOwner(UiScriptModule module, UiScriptRenderContext context, boolean tracked) {
            return evaluate(module, context, tracked, true);
        }

        @Override public long acknowledgedOwnerRevision() {
            checkOwner();
            return acknowledgedOwnerRevision;
        }

        @Override public boolean prepareOwnerRender(UiScriptRenderResult result) {
            checkOwner();
            PendingOwner pending = pendingOwner;
            if (pending == null) return false;
            if (pending.result != result) throw new IllegalStateException("UI owner result identity mismatch");
            return !released && !closed && session != null && session.isUsable()
                    && result.success() && result.publication() != null
                    && result.publication() == pendingPublication;
        }

        @Override public boolean completeOwnerRender(UiScriptRenderResult result, boolean applied) {
            checkOwner();
            PendingOwner pending = pendingOwner;
            if (pending == null) return false;
            if (pending.result != result) throw new IllegalStateException("UI owner result identity mismatch");
            if (session == null || !session.isUsable()) {
                closeRuntime();
                return false;
            }
            boolean admitted = applied && prepareOwnerRender(result);
            pendingOwner = null;
            try {
                try {
                    if (admitted) {
                        liveAcknowledgement = null;
                        if (pending.candidate) publish(pending.active);
                    } else if (pending.candidate) {
                        pending.active.close();
                    } else {
                        // The decoder has already committed. Reject its base and force the next
                        // packet to reset both codec dictionaries; detached owner data remains valid.
                        pending.active.templates.clear();
                        pending.active.inputBase.clear();
                    }
                } finally {
                    pruneCores();
                }
                if (admitted) {
                    acknowledgedOwnerRevision = result.publication().revision();
                    liveAcknowledgement = result.publication();
                }
                return admitted;
            } catch (RuntimeException | Error failure) {
                liveAcknowledgement = null;
                throw failure;
            } finally {
                pendingPublication = null;
            }
        }

        @Override public boolean ownsPublication(UiScriptRenderResult.Publication publication) {
            return publication != null && (publication == pendingPublication || publication == liveAcknowledgement);
        }

        @Override public boolean ownsAcknowledgedPublication(UiScriptRenderResult.Publication publication) {
            return publication != null && publication == liveAcknowledgement;
        }

        private void revokePublications() {
            pendingPublication = null;
            liveAcknowledgement = null;
        }

        private void publish(Prepared candidate) {
            Prepared previous = prepared;
            animationExchange = null;
            prepared = candidate;
            warmCore = candidate.core;
            if (previous != null) previous.close();
        }

        private void discardPendingOnClose() {
            PendingOwner pending = pendingOwner;
            pendingOwner = null;
            if (pending != null && pending.candidate) pending.active.close();
        }

        @Override public void exchangeAnimations(UiScriptModule module, UiScriptRenderResult.Publication publication,
                                                  UiScriptAnimationSession.Endpoint endpoint) {
            checkOwner();
            if (endpoint.isClosed()) { animationExchange = null; return; }
            // A SourceSet refresh can advance the catalog generation without changing this
            // module's linked graph. The exact publication must match the linked generation,
            // not the latest catalog. recordImports/refreshIfUnchanged enforce graph identity.
            if (released || closed || pendingOwner != null || prepared == null || prepared.module != module
                    || !ownsAcknowledgedPublication(publication)
                    || session == null || !session.isUsable()
                    || prepared.animationExchange == null) {
                throw new IllegalStateException("Animation requires the acknowledged script instance and export");
            }
            if (animationExchange == null || !animationExchange.matches(endpoint))
                animationExchange = new UiScriptAnimationExchange(endpoint);
            try {
                prepared.core.activate();
                prepared.animationExchange.invokeAnimationExchange(animationExchange);
            } catch (JavetException failure) {
                animationExchange = null;
                if (failure instanceof com.caoccao.javet.exceptions.JavetTerminatedException
                        || !session.isUsable()) closeRuntime();
                throw new IllegalStateException("UI animation exchange failed: " + message(failure), failure);
            } catch (RuntimeException | Error failure) {
                animationExchange = null;
                if (session != null && !session.isUsable()) closeRuntime();
                throw failure;
            } finally {
                if (session != null && session.isUsable()) {
                    try { session.runtime().getGlobalObject().delete("ui"); }
                    catch (JavetException failure) { closeRuntime(); }
                }
                pruneCores();
            }
        }

        @Override public UiSettingEditCommand settingEditForOwner(UiScriptModule module,
                                                                 UiScriptRenderContext context,
                                                                 long expectedOwnerRevision) {
            checkOwner();
            // An unchanged module retains its linked generation across unrelated catalog reloads.
            // The exact instance-local owner revision still gates the callback and packet encoding.
            var acknowledged = liveAcknowledgement;
            if (released || closed || pendingOwner != null || prepared == null || prepared.module != module
                    || acknowledged == null || expectedOwnerRevision <= 0
                    || expectedOwnerRevision != acknowledged.revision()
                    || session == null || !session.isUsable()) {
                throw new IllegalStateException("Setting edit requires the acknowledged live script instance");
            }
            Prepared active = prepared;
            if (active.settingEdit == null) throw new IllegalStateException("Script does not export settingEdit(ctx)");
            java.util.Objects.requireNonNull(context);
            try {
                editRevision = Math.incrementExact(editRevision);
                requestPacket.prepare(context, active.sourceGeneration, instanceId, editRevision);
                active.core.activate();
                return active.settingEdit.invokeSettingEdit(requestPacket);
            } catch (JavetException failure) {
                if (failure instanceof com.caoccao.javet.exceptions.JavetTerminatedException
                        || !session.isUsable()) closeRuntime();
                throw new IllegalStateException("UI setting edit callback failed: " + message(failure), failure);
            } catch (RuntimeException | Error failure) {
                if (session != null && !session.isUsable()) closeRuntime();
                throw failure;
            } finally {
                requestPacket.clear();
                if (session != null && session.isUsable()) {
                    try { session.runtime().getGlobalObject().delete("ui"); }
                    catch (JavetException failure) { closeRuntime(); }
                }
                pruneCores();
            }
        }

        private UiScriptRenderResult evaluate(UiScriptModule module, UiScriptRenderContext context, boolean tracked, boolean deferOwner) {
            checkOwner();
            if (released || closed) throw new IllegalStateException("UI instance is closed");
            if (pendingOwner != null) throw new IllegalStateException("UI result is awaiting owner decision");
            if (module == null) return UiScriptRenderResult.failed(new UiScriptRuntimeError(null, "load", "Script module is null", null));
            if (!deferOwner) liveAcknowledgement = null;
            String phase = "prepare";
            long linkedGeneration = -1L;
            try {
                Prepared candidate = null;
                if (prepared == null || prepared.module != module || session == null || !session.isUsable()) {
                    // Pin one detached catalog for core matching, core creation and entry linking.
                    UiScriptModuleLoader.SourceSet sources = module.sources();
                    linkedGeneration = sources.generation();
                    candidate = prepare(module, sources, instanceId);
                }
                try {
                    Prepared active = candidate != null ? candidate : prepared;
                    linkedGeneration = active.sourceGeneration;
                    phase = "encode";
                    requestRevision = Math.incrementExact(requestRevision);
                    if (deferOwner && active.templates.revision() != 0
                            && active.templates.revision() != acknowledgedOwnerRevision) {
                        active.templates.clear();
                    }
                    long baseRevision = active.templates.revision();
                    // A failed attempt can advance the JS decoder before returning a result.
                    // Discard the Java base before entering V8; only a successfully decoded result reestablishes it.
                    try {
                        requestPacket.prepareForLane(context, linkedGeneration, instanceId, baseRevision, requestRevision, active.inputBase);
                    } finally {
                        active.inputBase.clear();
                    }
                    phase = "render";
                    active.core.activate();
                    UiScriptRenderResult result = (tracked ? active.tracked : active.render)
                            .invokeNative(requestPacket, resultPacket, active.templates, tracked);
                    if (result.success()) requestPacket.confirmInput(active.inputBase);
                    if (deferOwner) {
                        phase = "publish";
                        result = result.withPublication(new UiScriptRenderResult.Publication(
                                linkedGeneration, instanceId, baseRevision, requestRevision));
                        pendingOwner = new PendingOwner(active, candidate != null, result);
                        pendingPublication = result.success() ? result.publication() : null;
                        candidate = null;
                    } else if (candidate != null) {
                        phase = "publish";
                        Prepared ready = candidate;
                        candidate = null;
                        publish(ready);
                    }
                    return result;
                } finally {
                    if (candidate != null) candidate.close();
                }
            } catch (Throwable failure) {
                if (failure instanceof UiScriptResultPacket.DecodeFailure) phase = "decode";
                if (failure instanceof com.caoccao.javet.exceptions.JavetTerminatedException
                        || (session != null && !session.isUsable())) closeRuntime();
                String diagnostic = message(failure) + " [generation=" + linkedGeneration
                        + ", ownerThread=" + owner.threadId() + ", instance=" + instanceId + "]";
                return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.id(), phase, diagnostic, failure));
            } finally {
                requestPacket.clear();
                if (session != null && session.isUsable()) {
                    try { session.runtime().getGlobalObject().delete("ui"); }
                    catch (JavetException failure) { closeRuntime(); }
                }
                pruneCores();
            }
        }

        @Override public void close() {
            checkOwner();
            if (released) return;
            released = true;
            revokePublications();
            discardPendingOnClose();
            if (prepared != null) prepared.close();
            prepared = null;
            animationExchange = null;
            instances.remove(this);
            pruneCores();
        }
    }

    private record PendingOwner(Prepared active, boolean candidate, UiScriptRenderResult result) { }

    private record Prepared(UiScriptModule module, long sourceGeneration, JavetUiModuleGraph graph, Core core,
                            JavetScriptSession.Function render, JavetScriptSession.Function tracked,
                            JavetScriptSession.Function settingEdit,
                            JavetScriptSession.Function animationExchange,
                            UiScriptResultPacket.Templates templates,
                            UiScriptPacket.InputBase inputBase) implements AutoCloseable {
        @Override public void close() {
            inputBase.clear();
            templates.clear();
            if (animationExchange != null) animationExchange.close();
            if (settingEdit != null) settingEdit.close();
            tracked.close();
            render.close();
            graph.close();
            core.references--;
        }
    }

    private void closeRuntime() {
        // Revoke every detached lease before any native cleanup, including neighboring instances.
        for (InstanceImpl instance : instances) instance.revokePublications();
        for (InstanceImpl instance : instances) {
            instance.discardPendingOnClose();
            if (instance.prepared != null) instance.prepared.close();
            instance.prepared = null;
            instance.animationExchange = null;
        }
        for (Core core : cores) core.close();
        cores.clear();
        warmCore = null;
        if (binder != null) {
            try { binder.close(); }
            catch (JavetException failure) { combatant.client.util.logging.DebugLog.warn("[Javet] Failed to release packet binder: %s", failure); }
            finally { binder = null; }
        }
        if (session != null) session.close();
        session = null;
    }

    private static String message(Throwable t) {
        String message = t != null ? t.getMessage() : null;
        return message != null && !message.isBlank() ? message : String.valueOf(t);
    }
}
