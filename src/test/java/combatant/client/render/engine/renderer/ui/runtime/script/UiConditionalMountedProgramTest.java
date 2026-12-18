/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiMountedState.WriteResult.APPLIED;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises authoring through the actual owner publication fence, not a synthetic wire result. */
class UiConditionalMountedProgramTest {
    private static final String DOCUMENT = "conditional-program";
    private static final String ROW_KEY = "@component:3:Row:1:a:";
    private static final UiMountedState.Definition STATE = new UiMountedState.Definition(
            new UiMountedState.DoubleField("value", UiComponentIdentity.doubleState(.25)),
            new UiMountedState.BooleanField("fadeEnabled", UiComponentIdentity.booleanState(true)),
            new UiMountedState.BooleanField("sizeEnabled", UiComponentIdentity.booleanState(true)));

    private static UiScriptModuleHandle module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/conditional-mounted-program.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String library;
        try (var stream = UiConditionalMountedProgramTest.class.getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            library = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var handle = new UiScriptModuleHandle(entry);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(api, library, entry, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const program = mounted.program({name:'panel'}, {
                    value:{field:0,unit:'scalar'},fadeEnabled:'boolean',sizeEnabled:'boolean'
                }, ({value}) => ({
                    fade:{destination:'runtimeOpacity',expression:s.multiply(value,s.literal(2)),
                        fallback:.875,when:{field:'fadeEnabled',equals:true}},
                    size:{destination:'intrinsicWidth',expression:s.multiply(value,s.literal(64,'px')),
                        fallback:5,when:{field:'sizeEnabled',equals:true}}
                }));
                const prepared = program.prepare({meta:{trace:'conditional'}});
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    ...prepared(props.snapshot),key:scope.key
                }));
                export function render(ctx) {
                    return ui.panel({key:'root',children:[Row({key:'a',snapshot:ctx.props})]});
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        return handle;
    }

    private static TextRenderer textRenderer() {
        return (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
    }

    private static void writeFlag(UiMountedState.Binding binding, int field, boolean value) {
        assertEquals(APPLIED, binding.writeBoolean(binding.instanceId(), binding.view().snapshot().revision(), field, value));
    }

    private static void writeValue(UiMountedState.Binding binding, double value) {
        assertEquals(APPLIED, binding.writeDouble(binding.instanceId(), binding.view().snapshot().revision(), 0, value));
    }

    private static void assertValues(UiRuntime runtime, float opacity, float width) {
        var row = runtime.root().children().getFirst();
        assertEquals(ROW_KEY, row.key());
        assertEquals("conditional", row.metadata().get("trace"));
        assertEquals(opacity, row.props().number("runtimeOpacity", -1));
        assertEquals(width, row.props().number("intrinsicWidth", -1));
    }

    /** Requires a completed owner ACK and native values; a decoded or applied tree alone is insufficient. */
    private static UiRuntime awaitPublication(CachedUiScriptRuntime cached, Supplier<UiRuntime> pump,
            UiScriptRenderResult.Publication previous, float opacity, float width) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        do {
            var runtime = pump.get();
            if (runtime != null) {
                runtime.render(null);
                var progress = cached.ownerProgress(DOCUMENT);
                if (progress != null && progress.applied() != null
                        && !progress.applied().equals(previous) && progress.applied().equals(progress.acknowledged())
                        && !progress.scalarAdmissionPending() && runtime.root() != null
                        && runtime.root().children().size() == 1) {
                    var row = runtime.root().children().getFirst();
                    if (row.props().number("runtimeOpacity", -1) == opacity
                            && row.props().number("intrinsicWidth", -1) == width) {
                        assertValues(runtime, opacity, width);
                        return runtime;
                    }
                }
            }
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Timed out waiting for conditional native scalar publication: " + opacity + ", " + width);
    }

    @Test void conditionalWritersRetireIndependentlyAndReattachToTheSameMountedSource() throws Exception {
        var handle = module();
        var text = textRenderer();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = new OwnerScope(UiConditionalMountedProgramTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var cached = new CachedUiScriptRuntime(null, true, owner);
            UiMountedState.Binding binding;
            try {
                var definitions = List.of(new UiScriptScalarMount.SourceDefinition(
                        "panel", List.of(ROW_KEY), "Row", "a", STATE));
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedDeclaredSources(handle, handle.module(), DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, definitions);
                var runtime = awaitPublication(cached, pump, null, .5f, 16f);
                var identity = runtime.root().children().getFirst().componentIdentities().getFirst();
                binding = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source().mountedBinding();
                assertNotNull(binding);
                var ack = cached.ownerProgress(DOCUMENT).acknowledged();

                // Removing only fade restores its authored fallback, while size stays native.
                writeFlag(binding, 1, false);
                assertSame(runtime, awaitPublication(cached, pump, ack, .875f, 16f));
                ack = cached.ownerProgress(DOCUMENT).acknowledged();
                writeValue(binding, .375);
                runtime.render(null);
                assertValues(runtime, .875f, 24f);
                assertEquals(ack, cached.ownerProgress(DOCUMENT).acknowledged());

                // Switching the other gate off removes the final writer without unmounting the source.
                writeFlag(binding, 2, false);
                assertSame(runtime, awaitPublication(cached, pump, ack, .875f, 5f));
                ack = cached.ownerProgress(DOCUMENT).acknowledged();
                writeValue(binding, .125);
                runtime.render(null);
                assertValues(runtime, .875f, 5f);
                assertEquals(ack, cached.ownerProgress(DOCUMENT).acknowledged());
                assertSame(identity, runtime.root().children().getFirst().componentIdentities().getFirst());
                assertSame(binding.view(), UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source());

                // Re-admission uses the current native state, not values captured during initial render.
                writeFlag(binding, 1, true);
                assertSame(runtime, awaitPublication(cached, pump, ack, .25f, 5f));
                ack = cached.ownerProgress(DOCUMENT).acknowledged();
                writeFlag(binding, 2, true);
                assertSame(runtime, awaitPublication(cached, pump, ack, .25f, 8f));
                ack = cached.ownerProgress(DOCUMENT).acknowledged();
                writeValue(binding, .25);
                runtime.render(null);
                assertValues(runtime, .5f, 16f);
                assertEquals(ack, cached.ownerProgress(DOCUMENT).acknowledged());
                assertSame(identity, runtime.root().children().getFirst().componentIdentities().getFirst());
                assertSame(binding.view(), UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source());
            } finally {
                cached.reset();
            }
            assertNull(binding.view().snapshot());
        }
    }

    private static UiScriptModuleHandle primitiveModule() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/conditional-primitive-program.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String library;
        try (var stream = UiConditionalMountedProgramTest.class.getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            library = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var handle = new UiScriptModuleHandle(entry);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(api, library, entry, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const program = mounted.program({name:'panel'}, {
                    index:'int',fraction:'float',value:{field:2,unit:'scalar'},enabled:'boolean'
                }, ({value}) => ({
                    fade:{destination:'runtimeOpacity',expression:s.multiply(value,s.literal(2)),
                        fallback:.875,when:{field:'enabled',equals:true}},
                    size:{destination:'intrinsicWidth',expression:s.multiply(value,s.literal(64,'px')),fallback:5}
                }));
                const select = program.select(['index','fraction'],(i,f)=>`${i}/${Object.is(f,-0) ? '-0' : f}`);
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    ...program.apply(props.snapshot,{meta:{trace:'conditional',observed:select(props.snapshot) ?? 'absent'}}),
                    key:scope.key
                }));
                export function render(ctx) {
                    return ui.panel({key:'root',children:[Row({key:'a',snapshot:ctx.props})]});
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        return handle;
    }

    @Test void typedOwnerBatchUpdatesTrackedProjectionAndConditionalWriterTogether() throws Exception {
        var definition = new UiMountedState.Definition(
                new UiMountedState.IntField("index", UiComponentIdentity.intState(Integer.MIN_VALUE)),
                new UiMountedState.FloatField("fraction", UiComponentIdentity.floatState(-0f)),
                new UiMountedState.DoubleField("value", UiComponentIdentity.doubleState(.25)),
                new UiMountedState.BooleanField("enabled", UiComponentIdentity.booleanState(true)));
        var handle = primitiveModule();
        var text = textRenderer();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = new OwnerScope(UiConditionalMountedProgramTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var cached = new CachedUiScriptRuntime(null, true, owner);
            UiMountedState.Binding binding;
            try {
                var definitions = List.of(new UiScriptScalarMount.SourceDefinition(
                        "panel", List.of(ROW_KEY), "Row", "a", definition));
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedDeclaredSources(handle, handle.module(), DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, definitions);
                var runtime = awaitPublication(cached, pump, null, .5f, 16f);
                var row = runtime.root().children().getFirst();
                var identity = row.componentIdentities().getFirst();
                assertEquals("-2147483648/-0", row.metadata().get("observed"));
                binding = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source().mountedBinding();
                assertNotNull(binding);
                var view = binding.view();
                var before = view.snapshot();
                long id = binding.instanceId(), rev = before.revision();
                var ack = cached.ownerProgress(DOCUMENT).acknowledged();
                var rejected = List.of(new UiMountedState.IntEdit(0, 9), new UiMountedState.DoubleEdit(1, .5));
                assertEquals(UiMountedState.WriteResult.WRONG_TYPE, binding.writeBatch(id, rev, rejected));
                assertSame(before, view.snapshot());

                var edits = List.of(new UiMountedState.IntEdit(0, Integer.MAX_VALUE),
                        new UiMountedState.FloatEdit(1, .5f), new UiMountedState.DoubleEdit(2, .375),
                        new UiMountedState.BooleanEdit(3, false));
                assertEquals(APPLIED, binding.writeBatch(id, rev, edits));
                var after = view.snapshot();
                assertEquals(rev + 1, after.revision());
                assertEquals(4, after.changedCount());
                assertEquals(UiMountedState.WriteResult.STALE, binding.writeInt(id, rev, 0, 9));
                assertEquals(UiMountedState.WriteResult.UNCHANGED, binding.writeBatch(id, after.revision(), edits));
                assertSame(after, view.snapshot());
                assertSame(runtime, awaitPublication(cached, pump, ack, .875f, 24f));
                assertEquals("2147483647/0.5", runtime.root().children().getFirst().metadata().get("observed"));
                ack = cached.ownerProgress(DOCUMENT).acknowledged();

                // A narrow-only write needs a new tracked publication even when neither writer changes.
                assertEquals(APPLIED, binding.writeFloat(id, view.snapshot().revision(), 1, -0f));
                assertSame(runtime, awaitPublication(cached, pump, ack, .875f, 24f));
                assertEquals("2147483647/-0", runtime.root().children().getFirst().metadata().get("observed"));
                ack = cached.ownerProgress(DOCUMENT).acknowledged();
                assertEquals(APPLIED, binding.writeBoolean(id, view.snapshot().revision(), 3, true));
                assertSame(runtime, awaitPublication(cached, pump, ack, .75f, 24f));
                ack = cached.ownerProgress(DOCUMENT).acknowledged();

                // The indexed double remains a native writer input, not a JS selector dependency.
                assertEquals(APPLIED, binding.writeDouble(id, view.snapshot().revision(), 2, .125));
                runtime.render(null);
                assertValues(runtime, .25f, 8f);
                assertEquals(ack, cached.ownerProgress(DOCUMENT).acknowledged());
                var lastRow = runtime.root().children().getFirst();
                assertEquals("2147483647/-0", lastRow.metadata().get("observed"));
                assertSame(identity, lastRow.componentIdentities().getFirst());
                assertSame(view, UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source());
            } finally {
                cached.reset();
            }
            assertNull(binding.view().snapshot());
            assertEquals(UiMountedState.WriteResult.INACTIVE, binding.writeInt(binding.instanceId(), 0, 0, 7));
        }
    }

    private static UiScriptModuleHandle actionModule() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/mounted-action-publication.js");
        var mountedApi = UiScriptModuleId.of("combatant:api/mounted.js");
        var actionsApi = UiScriptModuleId.of("combatant:api/actions.js");
        String mountedLibrary, actionsLibrary;
        try (var stream = UiConditionalMountedProgramTest.class.getResourceAsStream("/" + mountedApi.resourcePath())) {
            assertNotNull(stream);
            mountedLibrary = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (var stream = UiConditionalMountedProgramTest.class.getResourceAsStream("/" + actionsApi.resourcePath())) {
            assertNotNull(stream);
            actionsLibrary = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var handle = new UiScriptModuleHandle(entry);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(mountedApi, mountedLibrary, actionsApi, actionsLibrary,
                entry, """
                import {mounted} from '../api/mounted.js';
                import {actions} from '../api/actions.js';
                const program = mounted.program({name:'panel'}, {
                    index:'int', enabled:'boolean', value:{field:2,unit:'scalar'}
                }, ({value}) => ({fade:{destination:'runtimeOpacity',expression:value,fallback:1}}));
                const enabled = program.select(['enabled'], enabled => enabled);
                const active = program.select(['index'], index => `${index}/true`);
                const inactive = program.select(['value'], value => `${value}/false`);
                const select = program.branch(enabled, active, inactive);
                const activate = actions.mounted('set',{argument:'apply'});
                const Row = ui.component('Row', {}, (props, scope) => ui.button({
                    ...program.apply(props.snapshot,{meta:{trace:'action',observed:select(props.snapshot) ?? 'absent'}}),
                    key:scope.key, onClick:activate, interactive:true, style:{width:40,height:20}
                }));
                export function render(ctx) {
                    return ui.panel({key:'root',children:[Row({key:'a',snapshot:ctx.props})]});
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        return handle;
    }

    private static UiRuntime awaitActionProjection(CachedUiScriptRuntime cached, Supplier<UiRuntime> pump,
            UiScriptRenderResult.Publication previous, String observed, float opacity) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        do {
            var runtime = pump.get();
            if (runtime != null) {
                runtime.render(null);
                var progress = cached.ownerProgress(DOCUMENT);
                if (progress != null && progress.applied() != null && !progress.applied().equals(previous)
                        && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                        && runtime.root() != null && runtime.root().children().size() == 1) {
                    var row = runtime.root().children().getFirst();
                    if (observed.equals(row.metadata().get("observed"))
                            && row.props().number("runtimeOpacity", -1) == opacity) return runtime;
                }
            }
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Timed out waiting for mounted action publication: " + observed);
    }

    @Test void authoredLexicalActionPublishesAtomicStateAndOwnerEffectUntilRetirement() throws Exception {
        var indexKey = UiComponentIdentity.intState(0);
        var enabledKey = UiComponentIdentity.booleanState(false);
        var valueKey = UiComponentIdentity.doubleState(.25);
        var effectKey = UiComponentIdentity.effectState();
        var definition = new UiMountedState.Definition(new UiMountedState.IntField("index", indexKey),
                new UiMountedState.BooleanField("enabled", enabledKey), new UiMountedState.DoubleField("value", valueKey));
        var handle = actionModule();
        var text = textRenderer();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = new OwnerScope(UiConditionalMountedProgramTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var cached = new CachedUiScriptRuntime(null, true, owner);
            var effects = new ArrayList<String>();
            var closes = new AtomicInteger();
            var invoked = new AtomicInteger();
            try {
                var definitions = List.of(new UiScriptScalarMount.SourceDefinition(
                        "panel", List.of(ROW_KEY), "Row", "a", definition));
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedDeclaredSources(handle, handle.module(), DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, definitions);
                var runtime = awaitActionProjection(cached, pump, null, "0.25/false", .25f);
                var row = runtime.root().children().getFirst();
                assertEquals(ROW_KEY, row.key());
                var identity = row.componentIdentities().getFirst();
                var binding = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source().mountedBinding();
                assertNotNull(binding);
                var view = binding.view();
                var registry = runtime.actions();
                runtime.bindComponentEffect(identity, effectKey, List.of(indexKey, enabledKey), scope -> {
                    effects.add(identity.state(indexKey).get() + "/" + identity.state(enabledKey).get());
                    scope.own(closes::incrementAndGet);
                });
                runtime.render(null);
                assertEquals(List.of("0/false"), effects);
                var registration = registry.scoped(identity.owner());
                registration.registerMounted(identity, "set", UiPointerEvent.class,
                        ref -> "apply".equals(ref.argument()), (context, event) -> {
                            invoked.incrementAndGet();
                            return binding.writeBatch(binding.instanceId(), view.snapshot().revision(), List.of(
                                    new UiMountedState.IntEdit(0, 7), new UiMountedState.BooleanEdit(1, true),
                                    new UiMountedState.DoubleEdit(2, .75))) == APPLIED;
                        });
                String action = row.events().get("click");
                assertEquals("@mounted.set:apply", action);
                assertNull(registry.capture(action)); // A reference alone is not authority.
                var capture = registry.capture(action, row);
                assertNotNull(capture);
                var before = view.snapshot();
                var ack = cached.ownerProgress(DOCUMENT).acknowledged();
                var pointer = new UiPointerEvent(1, 1, 0);
                assertFalse(registry.dispatchCaptured(capture, new UiActionContext(row, null, "wrong event")));
                assertFalse(registry.dispatch("@mounted.set:denied", new UiActionContext(row, null, pointer)));
                assertFalse(registry.dispatch("@mounted.1.set:apply", new UiActionContext(row, null, pointer)));
                assertEquals(0, invoked.get());
                assertSame(before, view.snapshot());

                // Dispatch the same captured route used by native pointer release, not a JS callback.
                assertTrue(registry.dispatchCaptured(capture, new UiActionContext(row, null, pointer)));
                var after = view.snapshot();
                assertEquals(before.revision() + 1, after.revision());
                assertEquals(3, after.changedCount());
                runtime.render(null);
                assertEquals(List.of("0/false", "7/true"), effects);
                assertEquals(1, closes.get());
                assertEquals(.75f, row.props().number("runtimeOpacity", -1));
                assertEquals(ack, cached.ownerProgress(DOCUMENT).acknowledged());
                assertSame(runtime, awaitActionProjection(cached, pump, ack, "7/true", .75f));
                var committed = runtime.root().children().getFirst();
                assertSame(identity, committed.componentIdentities().getFirst());
                assertSame(view, UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source());
                assertTrue(registry.isCurrent(capture, committed));
                // A repeated equal write is not a new state revision or effect activation.
                assertFalse(registry.dispatchCaptured(capture, new UiActionContext(committed, null, pointer)));
                assertEquals(2, invoked.get());
                assertSame(after, view.snapshot());
                runtime.render(null);
                assertEquals(List.of("0/false", "7/true"), effects);
                assertEquals(1, closes.get());
                // Select the inactive branch again from the current native state, not the
                // initial snapshot. The root, action capture and source must remain mounted.
                var activeAck = cached.ownerProgress(DOCUMENT).acknowledged();
                assertEquals(APPLIED, binding.writeBoolean(binding.instanceId(), view.snapshot().revision(), 1, false));
                runtime.render(null);
                assertEquals(List.of("0/false", "7/true", "7/false"), effects);
                assertEquals(2, closes.get());
                assertSame(runtime, awaitActionProjection(cached, pump, activeAck, "0.75/false", .75f));
                var switched = runtime.root().children().getFirst();
                assertSame(identity, switched.componentIdentities().getFirst());
                assertSame(view, UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).getFirst().source());
                assertTrue(registry.isCurrent(capture, switched));

                cached.reset();
                assertNull(view.snapshot());
                assertFalse(registry.isCurrent(capture, switched));
                assertFalse(registry.dispatchCaptured(capture, new UiActionContext(switched, null, pointer)));
                assertEquals(2, invoked.get());
                assertEquals(3, closes.get());
            } finally {
                cached.reset();
            }
        }
    }
}
