/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptModuleGraphTest {
    @Test
    void linksEveryBundledModuleWithTheConfiguredNativeV8() throws Exception {
        var resources = (net.minecraft.server.packs.resources.ResourceManager) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{net.minecraft.server.packs.resources.ResourceManager.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("listResources")) return Map.of();
                    throw new AssertionError(method.getName());
                });
        var sources = new UiScriptModuleLoader().sources(resources);
        try (var session = JavetRuntimeBootstrap.createRuntime(() -> {});
             var graph = new JavetUiModuleGraph(session, sources)) {
            var runtime = session.runtime();
            JavetUiEngine.installCore(runtime);
            runtime.setV8ModuleResolver(graph);
            try (var guard = runtime.getGuard(); var api = graph.evaluate(UiScriptModuleLoader.API);
                 var ui = api.get("ui")) {
                runtime.getGlobalObject().set("ui", ui);
                var root = java.nio.file.Path.of("src/main/resources/assets/combatant/ui");
                try (var files = java.nio.file.Files.walk(root)) {
                    for (var file : files.filter(p -> p.toString().endsWith(".js")).sorted().toList()) {
                        var id = new UiScriptModuleId("combatant", root.relativize(file).toString());
                        try (var namespace = graph.evaluate(id)) { assertNotNull(namespace, id.toString()); }
                    }
                }
            } finally {
                runtime.setV8ModuleResolver(null);
            }
        }
    }

    private static UiScriptModule counter(String source) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/counter.js");
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
    }

    private static final String COUNTER = """
            let count = 0;
            export function render() { return { type: 'text', text: String(++count) }; }
            """;
    private static final UiScriptRenderContext CONTEXT = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY);

    private static String text(UiScriptRenderResult result) {
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        return result.root().props().string("text", "");
    }

    @Test
    void ownerDeliveryAcknowledgesOnlyAppliedResultsAndKeepsPreviousGeneration() throws Exception {
        var module = counter(COUNTER);
        var replacement = counter("export function render() { return {type:'text', text:'replacement'}; }");
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance();
             var other = engine.openInstance()) {
            var first = instance.renderForOwner(module, CONTEXT, false);
            assertEquals("1", text(first));
            assertEquals(0, first.publication().baseRevision());
            assertEquals(0, instance.acknowledgedOwnerRevision());
            assertThrows(IllegalStateException.class, () -> instance.renderTracked(module, CONTEXT));
            var independent = other.renderForOwner(module, CONTEXT, true);
            assertEquals("1", text(independent));
            assertNotEquals(first.publication().instance(), independent.publication().instance());
            assertThrows(IllegalStateException.class, () -> instance.completeOwnerRender(independent, true));
            assertTrue(other.completeOwnerRender(independent, true));
            assertTrue(instance.completeOwnerRender(first, true));
            assertEquals(first.publication().revision(), instance.acknowledgedOwnerRevision());

            var rejected = instance.renderForOwner(module, CONTEXT, true);
            assertEquals("2", text(rejected));
            assertEquals(first.publication().revision(), rejected.publication().baseRevision());
            assertFalse(instance.completeOwnerRender(rejected, false));
            assertEquals(first.publication().revision(), instance.acknowledgedOwnerRevision());

            var recovered = instance.renderForOwner(module, CONTEXT, false);
            assertEquals("3", text(recovered));
            assertEquals(0, recovered.publication().baseRevision());
            assertTrue(instance.completeOwnerRender(recovered, true));
            assertEquals(recovered.publication().revision(), instance.acknowledgedOwnerRevision());

            var candidate = instance.renderForOwner(replacement, CONTEXT, true);
            assertEquals("replacement", text(candidate));
            assertEquals(0, candidate.publication().baseRevision());
            assertFalse(instance.completeOwnerRender(candidate, false));
            assertEquals(recovered.publication().revision(), instance.acknowledgedOwnerRevision());

            var old = instance.renderForOwner(module, CONTEXT, true);
            assertEquals("4", text(old));
            assertEquals(recovered.publication().revision(), old.publication().baseRevision());
            assertTrue(instance.completeOwnerRender(old, true));

            var closing = instance.renderForOwner(replacement, CONTEXT, false);
            assertEquals("replacement", text(closing));
            instance.close();
            assertFalse(instance.completeOwnerRender(closing, true));
            assertEquals("replacement", text(closing));
            assertEquals("1", text(first));
        }
    }

    @Test
    void sharedIsolateResetRevokesPendingAndAcknowledgedNativePublicationLeases() throws Exception {
        var module = counter(COUNTER);
        var runtime = new combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance(); var neighbor = engine.openInstance()) {
            var first = instance.renderForOwner(module, CONTEXT, true);
            assertEquals("1", text(first));
            assertTrue(instance.ownsPublication(first.publication()));
            var p = first.publication();
            assertFalse(instance.ownsPublication(new UiScriptRenderResult.Publication(
                    p.generation(), p.instance(), p.baseRevision(), p.revision())));
            assertTrue(instance.completeOwnerRender(first, true));
            runtime.setTree(first.root());
            var old = runtime.root();
            long revision = runtime.treeRevision();

            var rejected = instance.renderForOwner(module, CONTEXT, true);
            assertTrue(instance.ownsPublication(first.publication()));
            assertTrue(instance.ownsPublication(rejected.publication()));
            assertFalse(instance.completeOwnerRender(rejected, false));
            assertFalse(instance.ownsPublication(rejected.publication()));
            assertTrue(instance.ownsPublication(first.publication()));

            var candidate = instance.renderForOwner(module, CONTEXT, true);
            assertEquals("3", text(candidate));
            var adjacent = neighbor.renderForOwner(module, CONTEXT, true);
            assertTrue(neighbor.completeOwnerRender(adjacent, true));
            assertTrue(neighbor.ownsPublication(adjacent.publication()));
            assertFalse(instance.ownsPublication(adjacent.publication()));
            // Exercise the real lane cleanup path used on shared isolate failure.
            var reset = JavetUiEngine.class.getDeclaredMethod("closeRuntime");
            reset.setAccessible(true);
            reset.invoke(engine);
            assertFalse(instance.ownsPublication(candidate.publication()));
            assertFalse(instance.ownsPublication(first.publication()));
            assertFalse(neighbor.ownsPublication(adjacent.publication()));
            assertEquals(first.publication().revision(), instance.acknowledgedOwnerRevision());
            assertFalse(runtime.trySetTree(candidate.root(), () -> instance.ownsPublication(candidate.publication())));
            assertSame(old, runtime.root());
            assertEquals(revision, runtime.treeRevision());
            assertEquals("1", old.props().string("text", ""));
            assertFalse(instance.completeOwnerRender(candidate, true));

            var recovered = instance.renderForOwner(module, CONTEXT, true);
            assertEquals("1", text(recovered));
            assertEquals(0, recovered.publication().baseRevision());
            assertTrue(instance.ownsPublication(recovered.publication()));
            assertTrue(instance.completeOwnerRender(recovered, true));
            assertTrue(instance.ownsPublication(recovered.publication()));
            var next = instance.renderForOwner(module, CONTEXT, true);
            assertTrue(instance.completeOwnerRender(next, true));
            assertFalse(instance.ownsPublication(recovered.publication()));
            assertTrue(instance.ownsPublication(next.publication()));
            instance.close();
            assertFalse(instance.ownsPublication(next.publication()));
        } finally { runtime.releaseDocument(); }
    }

    @Test
    void compilerArtifactsAreContentAddressedAndRejectWrongOrDamagedPayloads() throws Exception {
        String context = UiScriptCompilerProgram.contextKey("api", "tracker");
        String id = "combatant:test/entry.ts";
        String source = "export const value: number = 1;";
        String key = UiScriptCompilerProgram.artifactKey(context, id, source);
        assertEquals(64, key.length());
        assertEquals(key, UiScriptCompilerProgram.artifactKey(context, id, source));
        assertNotEquals(key, UiScriptCompilerProgram.artifactKey(context, id, source + "\n"));
        assertNotEquals(key, UiScriptCompilerProgram.artifactKey(context, id + "x", source));
        assertNotEquals(key, UiScriptCompilerProgram.artifactKey(
                UiScriptCompilerProgram.contextKey("changed api", "tracker"), id, source));
        assertNotEquals(key, UiScriptCompilerProgram.artifactKey(
                UiScriptCompilerProgram.contextKey("api", "changed tracker"), id, source));
        String code = "export const value = 'Привет';\n//# sourceMappingURL=data:application/json;base64,e30=\n";
        byte[] artifact = UiScriptCompilerProgram.encodeArtifact(key, code);
        assertEquals(code, UiScriptCompilerProgram.readArtifact(new java.io.ByteArrayInputStream(artifact), key));
        assertNull(UiScriptCompilerProgram.readArtifact(new java.io.ByteArrayInputStream(artifact), "0".repeat(64)));
        artifact[artifact.length - 1] ^= 1;
        assertNull(UiScriptCompilerProgram.readArtifact(new java.io.ByteArrayInputStream(artifact), key));
        assertNull(UiScriptCompilerProgram.readArtifact(new java.io.ByteArrayInputStream(new byte[5]), key));
    }

    @Test
    void transformsTypescriptTsxAndJsxBeforeNativeEsmLinking() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/entry.tsx");
        var dep = UiScriptModuleId.of("combatant:test/dep.ts");
        var view = UiScriptModuleId.of("combatant:test/view.jsx");
        var declarations = UiScriptModuleId.of("combatant:test/types.d.ts");
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(
                entry, """
                    import { advance } from './dep';
                    import { View } from './view.jsx';
                    import type { Ignored } from './types.d.ts';
                    export function render(): unknown { return <View value={advance()} />; }
                    """,
                dep, "let count: number = 0; export function advance(): number { return ++count; }",
                view, "export function View({value}) { return <text text={String(value)} />; }",
                declarations, "export type Ignored = string;"));
        var module = UiScriptModuleLoader.load(sources, UiScriptModuleId.of("combatant:test/entry"));
        assertEquals(entry, module.id());
        assertNull(sources.resolve(declarations));
        try (var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            assertEquals("1", text(first.render(module, CONTEXT)));
            assertEquals("2", text(first.renderTracked(module, CONTEXT)));
            assertEquals("1", text(second.render(module, CONTEXT)));
            assertEquals(1, engine.isolateCreations());
            String generated = sources.executableCode(entry);
            assertTrue(generated.contains("ui.h(View"));
            assertFalse(generated.contains("import type"));
            String marker = "sourceMappingURL=data:application/json;base64,";
            int start = generated.lastIndexOf(marker);
            assertTrue(start >= 0);
            String map = new String(java.util.Base64.getDecoder().decode(generated.substring(start + marker.length()).strip()),
                    java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(map.contains(entry.toString()));
            assertTrue(map.contains("sourcesContent"));
        }
    }

    @Test
    void compilerDiagnosticsArePerSourceAndDoNotReplaceWorkingInstances() throws Exception {
        var good = counter(COUNTER);
        var entry = UiScriptModuleId.of("combatant:test/bad.ts");
        var unrelated = UiScriptModuleId.of("combatant:test/unrelated.js");
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(
                entry, "export const = 1;", unrelated, "export function render() { return {type:'text', text:'ok'}; }"));
        var invalid = UiScriptModuleLoader.load(sources, entry);
        try (var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            assertEquals("1", text(first.render(good, CONTEXT)));
            var failure = first.render(invalid, CONTEXT);
            assertFalse(failure.success());
            assertEquals("prepare", failure.error().phase());
            assertTrue(failure.error().message().contains("combatant:test/bad.ts:1:"));
            assertEquals("2", text(first.render(good, CONTEXT)));
            assertEquals("ok", text(second.render(UiScriptModuleLoader.load(sources, unrelated), CONTEXT)));
            assertEquals(1, engine.isolateCreations());
        }
    }

    @Test
    void sharesOneIsolateWhileKeepingInstanceStateAndLifetimeIndependent() throws Exception {
        var module = counter(COUNTER);
        try (var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            assertEquals("1", text(first.render(module, CONTEXT)));
            assertNotNull(module.sources().bytecode(module.id()));
            assertEquals("1", text(second.renderTracked(module, CONTEXT)));
            assertEquals("2", text(first.renderTracked(module, CONTEXT)));
            assertEquals("2", text(second.render(module, CONTEXT)));
            assertEquals(1, engine.isolateCreations());
            first.close();
            assertThrows(IllegalStateException.class, () -> first.render(module, CONTEXT));
            assertEquals("3", text(second.render(module, CONTEXT)));
            assertEquals(1, engine.instanceCount());
            try (var third = engine.openInstance()) {
                assertEquals("1", text(third.render(module, CONTEXT)));
                assertEquals(1, engine.isolateCreations());
            }
        }
    }

    @Test
    void failedReloadRetainsWorkingStateAndReleasesUnpublishedHandles() throws Exception {
        var good = counter(COUNTER);
        var invalid = counter("import { missing } from './absent.js'; export function render() {} ");
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            assertEquals("1", text(instance.render(good, CONTEXT)));
            int references = engine.referenceCount();
            for (int i = 0; i < 10; i++) {
                var failure = instance.render(invalid, CONTEXT);
                assertFalse(failure.success());
                assertEquals("prepare", failure.error().phase());
                assertEquals(references, engine.referenceCount());
            }
            assertEquals("2", text(instance.render(good, CONTEXT)));
            assertEquals(1, engine.isolateCreations());
        }
    }

    @Test
    void failedFirstRenderOrConversionKeepsLastWorkingInstanceState() throws Exception {
        var good = counter(COUNTER);
        var throwsOnRender = counter("export function render() { throw new Error('render failure'); }");
        var invalidTree = counter("export function render() { return 42; }");
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            assertEquals("1", text(instance.render(good, CONTEXT)));
            int references = engine.referenceCount();
            for (int i = 0; i < 5; i++) {
                var renderFailure = instance.render(throwsOnRender, CONTEXT);
                assertFalse(renderFailure.success());
                assertEquals("render", renderFailure.error().phase());
                assertTrue(renderFailure.error().message().contains("generation=" + throwsOnRender.sources().generation()));
                var decodeFailure = instance.renderTracked(invalidTree, CONTEXT);
                assertFalse(decodeFailure.success());
                assertEquals("decode", decodeFailure.error().phase());
                assertEquals(references, engine.referenceCount());
            }
            assertEquals("2", text(instance.renderTracked(good, CONTEXT)));
            assertEquals(1, engine.isolateCreations());
        }
    }

    @Test
    void repeatedMountsAndChangedEntryRevisionsDoNotRetainNativeHandles() throws Exception {
        var module = counter(COUNTER);
        try (var engine = new JavetUiEngine()) {
            try (var initial = engine.openInstance()) { text(initial.render(module, CONTEXT)); }
            int references = engine.referenceCount();
            for (int i = 0; i < 20; i++) {
                try (var instance = engine.openInstance()) {
                    assertEquals("1", text(instance.render(module, CONTEXT)));
                    var changed = counter(COUNTER + "\n// revision " + i);
                    assertEquals("1", text(instance.render(changed, CONTEXT)));
                }
                assertEquals(references, engine.referenceCount());
            }
            assertEquals(1, engine.isolateCreations());
        }
    }

    @Test
    void rejectsAsynchronousResults() throws Exception {
        var async = counter("export async function render() { return { type: 'text', text: 'late' }; }");
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            assertFalse(instance.render(async, CONTEXT).success());
            assertFalse(instance.renderTracked(async, CONTEXT).success());
        }
    }

    @Test
    void differentCoreGenerationsCanCoexistWithoutResettingNeighborState() throws Exception {
        var oldModule = counter(COUNTER);
        var changedSources = new java.util.HashMap<UiScriptModuleId, String>();
        changedSources.put(oldModule.id(), COUNTER);
        changedSources.put(UiScriptModuleLoader.API, UiScriptHostApiSource.moduleSource() + "\nui.generationMarker = 2;");
        var newModule = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(changedSources), oldModule.id());
        try (var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            assertEquals("1", text(first.render(oldModule, CONTEXT)));
            assertEquals("1", text(second.render(newModule, CONTEXT)));
            assertEquals("2", text(first.render(oldModule, CONTEXT)));
            assertEquals("2", text(second.render(newModule, CONTEXT)));
            assertEquals(1, engine.isolateCreations());
        }
    }

    @Test
    void releasesHandlesAfterSuccessfulImportLinking() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/entry.js");
        var dep = UiScriptModuleId.of("combatant:test/dep.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                id, "import { value } from './dep.js'; export function render() { return {type:'text', text:value}; }",
                dep, "export const value = 'imported';")), id);
        try (var engine = new JavetUiEngine()) {
            try (var initial = engine.openInstance()) { text(initial.render(module, CONTEXT)); }
            int references = engine.referenceCount();
            for (int i = 0; i < 10; i++) {
                try (var instance = engine.openInstance()) { assertEquals("imported", text(instance.render(module, CONTEXT))); }
                assertEquals(references, engine.referenceCount());
            }
        }
    }

    @Test
    void resolvesAliasesCyclesAndLiveBindingsThroughV8() throws Exception {
        UiScriptModuleId entry = UiScriptModuleId.of("combatant:test/entry.js");
        UiScriptModuleId dep = UiScriptModuleId.of("combatant:test/dep.js");
        UiScriptModuleId reexport = UiScriptModuleId.of("combatant:test/reexport.js");
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(
                entry, """
                    import { count as value, advance } from './reexport.js';
                    export function addOne(x) { return x + 1; }
                    export function render(ctx) { advance(); return { type: 'text', text: String(value) }; }
                    """,
                dep, """
                    import { addOne } from './entry.js';
                    export let count = 0;
                    export function advance() { count = addOne(count); }
                    """,
                reexport, "export { count, advance } from './dep.js';"));
        var module = UiScriptModuleLoader.load(sources, entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var ctx = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY);
            var first = instance.render(module, ctx);
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            assertEquals("1", first.root().props().string("text", ""));
            var second = instance.renderTracked(module, ctx);
            assertTrue(second.success(), () -> String.valueOf(second.error()));
            assertEquals("2", second.root().props().string("text", ""));
            assertTrue(module.refreshIfUnchanged(UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                    entry, sources.code(entry), dep, sources.code(dep), reexport, sources.code(reexport),
                    UiScriptModuleId.of("combatant:unrelated.js"), "export const value = 5;")), entry)));
            assertFalse(module.refreshIfUnchanged(UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                    entry, sources.code(entry), dep, "export let count = 10; export function advance() {}",
                    reexport, sources.code(reexport))), entry)));
        }
    }

    @Test
    void sealedGraphKeepsLinkedNamespacesAndChecksOnlyItsActualSources() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/sealed.js");
        var dep = UiScriptModuleId.of("combatant:test/value.js");
        var extra = UiScriptModuleId.of("combatant:test/unrelated.js");
        String code = "import { value } from './value.js'; export const result = value;";
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(entry, code, dep, "export const value = 7;",
                extra, "export const extra = 1;"));
        try (var session = JavetRuntimeBootstrap.createRuntime(() -> {});
             var graph = new JavetUiModuleGraph(session, sources)) {
            var runtime = session.runtime();
            runtime.setV8ModuleResolver(graph);
            try (var guard = runtime.getGuard(); var namespace = graph.evaluate(entry)) {
                assertEquals(7, namespace.getInteger("result").intValue());
            } finally {
                runtime.setV8ModuleResolver(null);
            }
            graph.seal();
            assertTrue(graph.matches(new UiScriptModuleLoader.SourceSet(Map.of(entry, code,
                    dep, "export const value = 7;", extra, "export const extra = 2;"))));
            assertFalse(graph.matches(new UiScriptModuleLoader.SourceSet(Map.of(entry, code,
                    dep, "export const value = 8;", extra, "export const extra = 1;"))));
            try (var guard = runtime.getGuard(); var namespace = graph.evaluate(entry)) {
                assertEquals(7, namespace.getInteger("result").intValue());
            }
            assertThrows(com.caoccao.javet.exceptions.JavetException.class, () -> graph.evaluate(extra));
        }
    }

    @Test
    void lateLinkObservationsCannotPublishAgainstChangedSourceAndDoNotEraseOtherLaneDependencies() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/entry.js");
        var first = UiScriptModuleId.of("combatant:test/first.js");
        var second = UiScriptModuleId.of("combatant:test/second.js");
        String code = "export function render() {}";
        var initial = new UiScriptModuleLoader.SourceSet(Map.of(entry, code, first, "export const x = 1;",
                second, "export const y = 1;"));
        var module = UiScriptModuleLoader.load(initial, entry);
        var firstImport = new UiScriptModule.ImportRequest(first, first);
        var secondImport = new UiScriptModule.ImportRequest(second, second);
        assertTrue(module.recordImports(initial, Set.of(firstImport)));

        var changed = new UiScriptModuleLoader.SourceSet(Map.of(entry, code, first, "export const x = 1;",
                second, "export const y = 2;"));
        assertTrue(module.refreshIfUnchanged(UiScriptModuleLoader.load(changed, entry)));
        assertFalse(module.recordImports(initial, Set.of(secondImport)));
        assertTrue(module.recordImports(changed, Set.of(secondImport)));
        // A narrower observation from another lane must not replace the first dependency.
        assertTrue(module.recordImports(changed, Set.of(secondImport)));
        var changedFirst = new UiScriptModuleLoader.SourceSet(Map.of(entry, code, first, "export const x = 2;",
                second, "export const y = 2;"));
        assertFalse(module.refreshIfUnchanged(UiScriptModuleLoader.load(changedFirst, entry)));
        assertSame(changed, module.sources());
    }

    @Test
    void comparesActualResolutionAndRejectsNamespaceEscape() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/entry.js");
        var requested = UiScriptModuleId.resolveImport(entry, "./dep");
        var resolved = requested.withExtension("js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                entry, "export function render() {}", resolved, "export const x = 1;")), entry);
        assertTrue(module.recordImports(module.sources(), Set.of(new UiScriptModule.ImportRequest(requested, resolved))));
        assertFalse(module.refreshIfUnchanged(UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                entry, module.source(), resolved, "export const x = 2;")), entry)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptModuleId.resolveImport(entry, "../../outside.js"));
    }
}
