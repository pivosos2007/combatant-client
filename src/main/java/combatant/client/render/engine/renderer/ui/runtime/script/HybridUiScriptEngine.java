/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;

/** Runs compiled UI modules in {@link CompiledUiScriptEngine}, with Javet/V8 fallback. */
final class HybridUiScriptEngine implements UiScriptEngine {
    private final CompiledUiScriptEngine compiled = new CompiledUiScriptEngine();
    private final Thread owner = Thread.currentThread();
    private JavetUiEngine javet;
    private boolean closed;

    @Override public Instance openInstance() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("UI engine opened outside its lane");
        if (closed) throw new IllegalStateException("UI script engine is closed");
        return new HybridInstance(compiled.openInstance());
    }

    private JavetUiEngine javetEngine() {
        if (javet == null) javet = new JavetUiEngine();
        return javet;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        compiled.close();
        if (javet != null) javet.close();
    }

    private final class HybridInstance implements Instance {
        private final Instance compiledInstance;
        private Instance javetInstance;
        private boolean lastCompiled;
        private boolean hasBackend;
        private boolean closed;
        private UiScriptModule decisionModule;
        private long decisionGeneration = Long.MIN_VALUE;
        private boolean decisionCompiled;

        private HybridInstance(Instance compiledInstance) { this.compiledInstance = compiledInstance; }

        private boolean compiledBackend(UiScriptModule module) {
            // The decision is deterministic per source graph; avoid re-hashing sources per render.
            if (module == null) return false;
            long moduleGeneration = module.sources().generation();
            if (module == decisionModule && moduleGeneration == decisionGeneration) return decisionCompiled;
            decisionModule = module;
            decisionGeneration = moduleGeneration;
            decisionCompiled = UiProgramCompiler.canCompile(module);
            return decisionCompiled;
        }

        private UiScriptRenderResult fallbackAfterCompiledFailure(UiScriptModule module,
                                                                   UiScriptRenderContext context,
                                                                   boolean tracked,
                                                                   UiScriptRenderResult result,
                                                                   boolean ownerDeferred) {
            if (result != null && result.success() || module == null) return result;
            // Retained programs never fall back; other modules keep the V8 path on failure.
            if (!compiled.usesRetainedProgram(compiledInstance)) {
                if (ownerDeferred) compiledInstance.completeOwnerRender(result, false);
                decisionModule = module;
                decisionGeneration = module.sources().generation();
                decisionCompiled = false;
                remember(false);
                Instance fallback = javet();
                if (ownerDeferred) return fallback.renderForOwner(module, context, tracked);
                return tracked ? fallback.renderTracked(module, context) : fallback.render(module, context);
            }
            return result;
        }

        private Instance javet() {
            if (javetInstance == null) javetInstance = javetEngine().openInstance();
            return javetInstance;
        }

        private void requireOpen() {
            if (closed) throw new IllegalStateException("UI instance is closed");
        }

        @Override public UiScriptRenderResult render(UiScriptModule module, UiScriptRenderContext context) {
            requireOpen();
            if (compiledBackend(module)) {
                UiScriptRenderResult result = compiledInstance.render(module, context);
                if (result.success()) { remember(true); return result; }
                return fallbackAfterCompiledFailure(module, context, false, result, false);
            }
            remember(false);
            return javet().render(module, context);
        }

        @Override public UiScriptRenderResult renderTracked(UiScriptModule module, UiScriptRenderContext context) {
            requireOpen();
            if (compiledBackend(module)) {
                UiScriptRenderResult result = compiledInstance.renderTracked(module, context);
                if (result.success()) { remember(true); return result; }
                return fallbackAfterCompiledFailure(module, context, true, result, false);
            }
            remember(false);
            return javet().renderTracked(module, context);
        }

        @Override public UiScriptRenderResult renderForOwner(UiScriptModule module, UiScriptRenderContext context, boolean tracked) {
            requireOpen();
            if (compiledBackend(module)) {
                UiScriptRenderResult result = compiledInstance.renderForOwner(module, context, tracked);
                if (result.success()) { remember(true); return result; }
                return fallbackAfterCompiledFailure(module, context, tracked, result, true);
            }
            remember(false);
            return javet().renderForOwner(module, context, tracked);
        }

        private void remember(boolean compiledPath) { lastCompiled = compiledPath; hasBackend = true; }


        private Instance active() {
            if (!hasBackend) throw new IllegalStateException("No UI script backend selected");
            return lastCompiled ? compiledInstance : (javetInstance != null ? javetInstance : compiledInstance);
        }

        @Override public boolean prepareOwnerRender(UiScriptRenderResult result) {
            return active().prepareOwnerRender(result);
        }

        @Override public boolean completeOwnerRender(UiScriptRenderResult result, boolean applied) {
            if (hasBackend) return active().completeOwnerRender(result, applied);
            boolean compiledResult = compiledInstance.completeOwnerRender(result, applied);
            if (compiledResult) return true;
            return javetInstance != null && javetInstance.completeOwnerRender(result, applied);
        }

        @Override public boolean ownsPublication(UiScriptRenderResult.Publication publication) {
            if (compiledInstance.ownsPublication(publication)) return true;
            return javetInstance != null && javetInstance.ownsPublication(publication);
        }

        @Override public boolean ownsAcknowledgedPublication(UiScriptRenderResult.Publication publication) {
            if (compiledInstance.ownsAcknowledgedPublication(publication)) return true;
            return javetInstance != null && javetInstance.ownsAcknowledgedPublication(publication);
        }

        @Override public long acknowledgedOwnerRevision() {
            long compiledRevision = compiledInstance.acknowledgedOwnerRevision();
            long javetRevision = javetInstance == null ? 0 : javetInstance.acknowledgedOwnerRevision();
            return Math.max(compiledRevision, javetRevision);
        }

        @Override public UiSettingEditCommand settingEditForOwner(UiScriptModule module, UiScriptRenderContext context,
                                                                  long expectedOwnerRevision) {
            if (compiledBackend(module)) return compiledInstance.settingEditForOwner(module, context, expectedOwnerRevision);
            return javet().settingEditForOwner(module, context, expectedOwnerRevision);
        }

        @Override public void exchangeAnimations(UiScriptModule module, UiScriptRenderResult.Publication publication,
                                                  UiScriptAnimationSession.Endpoint endpoint) {
            if (javetInstance != null && javetInstance.ownsAcknowledgedPublication(publication)) {
                javetInstance.exchangeAnimations(module, publication, endpoint);
                return;
            }
            throw new IllegalStateException("Animation exchange requires a V8 script instance");
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            compiledInstance.close();
            if (javetInstance != null) javetInstance.close();
        }
    }
}
