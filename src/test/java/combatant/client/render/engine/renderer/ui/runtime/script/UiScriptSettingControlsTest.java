/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;
import combatant.client.config.values.OptionGroupTestSupport;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.lang.reflect.Proxy;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.Objects;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

//todo UiScriptSettingControlsTest > cachedBakeMountsCatalogAndRendersExactStateWithoutManualSynchronization() FAILED
//    java.lang.NullPointerException at UiScriptSettingControlsTest.java:283 > Test process encountered an unexpected problem.
//   > Could not complete execution for Gradle Test Executor 2.
//      > Out of stack space.
class UiScriptSettingControlsTest {
    private static final String ACTION = "@mounted.settingEdit";
    private static final String KEY = "size";
    private static final String COMPONENT = "@component:14:SettingControl:4:size:";

    private static UiNodeSpec control(String key, String action) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT, "",
                Map.of("click", action), Map.of(), List.of());
    }

    private static UiScriptModuleHandle handle() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/catalog.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(new UiScriptModuleLoader.SourceSet(
                Map.of(id, "export function render() { return ui.button({key:'empty'}); }"))));
        return handle;
    }

    private static OwnerScope owner() {
        return new OwnerScope(UiScriptSettingControlsTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static UiScriptSettingControls.Declaration<Integer> declaration(NumberValue<Integer> model) {
        return new UiScriptSettingControls.Declaration<>(model, Integer.class, () -> true, () -> true,
                UiScriptSettingInput.InputMode.DRAG_AND_KEYBOARD, reply -> fail("Unexpected write"));
    }

    @Test void declaredControlRetainsBindingAndRedactsAmbiguousOrRemovedSlots() throws Exception {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var model = new NumberValue<>("size", 3, 0, 10);
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(),
                    Map.of(KEY, declaration(model)));
            var spec = control(COMPONENT, ACTION);
            runtime.setTree(UiNodeSpec.root(spec));
            catalog.sync(runtime);
            var node = runtime.root().children().getFirst();
            var capture = runtime.actions().capture(ACTION, node);
            assertNotNull(capture);
            var view = catalog.stateView(KEY);
            assertNotNull(view);
            var first = view.snapshot();
            assertEquals(3, first.get("display"));
            var bindingId = first.get("bindingId");
            catalog.sync(runtime);
            assertSame(view, catalog.stateView(KEY));
            assertSame(first, view.snapshot());

            // Duplicate logical setting keys can appear under different native parents.
            var wrapper = UiNodeSpec.node("branch", UiNodeType.COLUMN, UiStyle.DEFAULT, spec);
            runtime.setTree(UiNodeSpec.root(spec, wrapper));
            assertFalse(view.snapshot().getBoolean(first.schema().fieldId("available")));
            catalog.sync(runtime);
            assertNull(catalog.stateView(KEY));
            assertFalse(view.snapshot().containsKey("display"));
            assertNull(runtime.actions().capture(ACTION, runtime.root().children().getLast().children().getFirst()));

            runtime.setTree(UiNodeSpec.root(spec));
            catalog.sync(runtime);
            assertSame(view, catalog.stateView(KEY));
            assertEquals(bindingId, view.snapshot().get("bindingId"));
            assertTrue(runtime.actions().isCurrent(capture, node));
            runtime.setTree(UiNodeSpec.root(control(COMPONENT, "native.other")));
            catalog.sync(runtime);
            assertNull(catalog.stateView(KEY));
            assertFalse(view.snapshot().containsKey("committed"));
            runtime.setTree(null);
            catalog.sync(runtime);
            assertNull(view.snapshot());
            assertEquals(0L, model.revision());
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void unknownAndForeignRoutesAreNotOverwritten() throws Exception {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var owner = owner()) {
            var model = new NumberValue<>("size", 3, 0, 10);
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(),
                    Map.of(KEY, declaration(model)));
            runtime.setTree(UiNodeSpec.root(control(COMPONENT, ACTION),
                    control("@component:14:SettingControl:7:unknown:", ACTION)));
            var node = runtime.root().children().getFirst();
            var identity = node.componentIdentities().getFirst();
            runtime.actions().scoped(identity.owner()).registerMounted(identity, "settingEdit", UiPointerEvent.class,
                    ref -> true, (ctx, pointer) -> true);
            var foreign = runtime.actions().capture(ACTION, node);
            assertNotNull(foreign);
            catalog.sync(runtime);
            assertNull(catalog.stateView(KEY));
            assertTrue(runtime.actions().isCurrent(foreign, node));
            assertNull(runtime.actions().capture(ACTION, runtime.root().children().getLast()));
            catalog.close();
            assertTrue(runtime.actions().isCurrent(foreign, node));
            assertEquals(0L, model.revision());
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void authoringHelperUsesExistingSemanticAndActionWire() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/catalog-authoring.js");
        var sourceMap = new java.util.LinkedHashMap<UiScriptModuleId, String>();
        for (String file : List.of("setting-control.js", "actions.js", "settings.js", "control.js", "interaction.js", "collection.js")) {
            try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sourceMap.put(UiScriptModuleId.of("combatant:api/" + file), new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        sourceMap.put(entry, """
                import { ui } from '../api/ui.js';
                import { settingControl } from '../api/setting-control.js';
                const Setting = settingControl.define({}, (props, scope, action) =>
                    ui.button({key:scope.key,text:'',onClick:action}));
                const Wrapper = ui.component('Outer', {}, props => Setting({key:props.id}));
                export function render(ctx) { return Wrapper({key:'outer',id:ctx.props.id}); }
                """);
        var handle = new UiScriptModuleHandle(entry);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(new UiScriptModuleLoader.SourceSet(sourceMap)));
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance(); var owner = owner()) {
            var model = new NumberValue<>("size", 3, 0, 10);
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle,
                    Map.of(KEY, declaration(model)));
            var result = instance.renderTracked(handle.module(), new UiScriptRenderContext(
                    1, 0, 0, 100, 40, new UiProps(Map.of("id", KEY))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            runtime.setTree(result.root());
            catalog.sync(runtime);
            var node = runtime.root();
            assertEquals(2, node.componentIdentities().size());
            assertEquals("SettingControl", node.componentIdentities().getLast().componentType());
            assertEquals(ACTION, node.events().get("click"));
            var capture = runtime.actions().capture(ACTION, node);
            assertNotNull(capture);
            assertTrue(runtime.actions().controlLifecycle(capture, node).dragEnabled());
            var identity = node.componentIdentities().getLast();
            runtime.actions().scoped(identity.owner()).registerMounted(identity, "settingEdit", UiPointerEvent.class,
                    ref -> true, (ctx, pointer) -> true);
            var replacement = runtime.actions().capture(ACTION, node);
            assertNotNull(replacement);
            assertFalse(runtime.actions().isCurrent(capture));
            catalog.close();
            assertTrue(runtime.actions().isCurrent(replacement, node));
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void combinedProjectionReusesUnchangedTypedRecordsAndTracksFieldsSeparately() throws Exception {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner(); var consumer = owner()) {
            new UiScriptSources().start(services);
            var size = new NumberValue<>("size", 3, 0, 10);
            long original = 9007199254740993L;
            var wide = new NumberValue<>("wide", original, Long.MIN_VALUE, Long.MAX_VALUE);
            var wideDeclaration = new UiScriptSettingControls.Declaration<>(wide, Long.class,
                    () -> true, () -> true, UiScriptSettingInput.InputMode.CLICK, reply -> fail("Unexpected write"));
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(),
                    Map.of(KEY, declaration(size), "wide", wideDeclaration));
            var view = catalog.renderSource();
            assertSame(view, catalog.renderSource());
            var bootstrap = view.snapshot();
            assertTrue(bootstrap.isNull(bootstrap.schema().fieldId(KEY)));
            assertTrue(bootstrap.isNull(bootstrap.schema().fieldId("wide")));
            assertSame(bootstrap, view.snapshot());
            var firstControl = control(COMPONENT, ACTION);
            var wideControl = control("@component:14:SettingControl:4:wide:", ACTION);
            runtime.setTree(UiNodeSpec.root(firstControl, wideControl));
            catalog.sync(runtime);
            var first = view.snapshot();
            var firstSize = (UiScriptDataStore.Snapshot) first.get(KEY);
            var firstWide = (UiScriptDataStore.Snapshot) first.get("wide");
            assertSame(catalog.stateView(KEY).snapshot(), firstSize);
            assertSame(catalog.stateView("wide").snapshot(), firstWide);
            assertEquals(original, firstWide.getLong(firstWide.schema().fieldId("display")));
            var sizeSub = view.subscribe(consumer, first, first.schema().fieldId(KEY));
            var wideSub = view.subscribe(consumer, first, first.schema().fieldId("wide"));
            assertSame(first, view.snapshot());
            size.set(5);
            var second = view.snapshot();
            assertNotSame(first, second);
            assertEquals(5, ((UiScriptDataStore.Snapshot) second.get(KEY)).get("display"));
            assertSame(firstWide, second.get("wide"));
            assertEquals(1, second.changedCount());
            assertTrue(sizeSub.isDirty());
            assertFalse(wideSub.isDirty());
            assertSame(second, view.snapshot());
            wide.setSensitive(true);
            var redacted = view.snapshot();
            var hidden = (UiScriptDataStore.Snapshot) redacted.get("wide");
            assertEquals(false, hidden.get("available"));
            assertFalse(hidden.containsKey("display"));
            assertTrue(wideSub.isDirty());
            assertEquals(original, firstWide.get("display"));
            runtime.setTree(UiNodeSpec.root(firstControl));
            catalog.sync(runtime);
            assertNull(view.snapshot().get("wide"));
            var oldRoute = runtime.actions().capture(ACTION, runtime.root().children().getFirst());
            assertNotNull(oldRoute);
            runtime.releaseInput();
            assertNull(view.snapshot().get(KEY));
            catalog.sync(runtime);
            assertNull(catalog.stateView(KEY));
            runtime.setTree(UiNodeSpec.root(firstControl));
            catalog.sync(runtime);
            assertNotNull(catalog.stateView(KEY));
            assertFalse(runtime.actions().isCurrent(oldRoute));
            assertEquals(5, ((UiScriptDataStore.Snapshot) view.snapshot().get(KEY)).get("display"));
            cached.reset();
            assertNull(view.snapshot());
            assertNull(catalog.stateView(KEY));
            assertThrows(IllegalStateException.class, catalog::renderSource);
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void cachedBakeMountsCatalogAndRendersExactStateWithoutManualSynchronization() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/catalog-tracked.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(new UiScriptModuleLoader.SourceSet(
                Map.of(id, """
                const Setting = ui.component('SettingControl', {}, (props, scope) =>
                    ui.button({key:scope.key,text:props.text,onClick:'@mounted.settingEdit'}));
                export function render(ctx) {
                    return ui.row({key:'root', children:[
                        Setting({key:'size',text:String(ctx.props.size?.display ?? 'boot')}),
                        ui.text({key:'app',text:String(ctx.props.application?.id ?? 'boot')}),
                        Setting({key:'wide',text:String(ctx.props.wide?.display ?? 'boot')})
                    ]});
                }
                """))));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            case "toString" -> "TestTextRenderer";
                            default -> throw new AssertionError(method);
                        };
                    }
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var cached = new CachedUiScriptRuntime(CachedUiScriptRuntime.Reporter.NOOP, true, owner);
            var size = new NumberValue<>("size", 3, 0, 10);
            long original = 9007199254740993L;
            var wide = new NumberValue<>("wide", original, Long.MIN_VALUE, Long.MAX_VALUE);
            var wideDeclaration = new UiScriptSettingControls.Declaration<>(wide, Long.class,
                    () -> true, () -> true, UiScriptSettingInput.InputMode.CLICK, reply -> fail("Unexpected write"));
            var app = UiScriptSources.register(owner, new UiScriptDataStore.Schema(
                    new UiScriptDataStore.Field("id", UiScriptDataStore.Kind.LONG)));
            try (var update = app.begin(app.view().snapshot().revision())) { update.setLong(0, original); update.commit(); }
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle,
                    Map.of(KEY, declaration(size), "wide", wideDeclaration), Map.of("application", app.view()));
            try {
                Supplier<UiRuntime> bake = () -> cached.bakeSettingControls(handle, handle.module(), "catalog",
                        100, 100, text, 0, 0, 100, 100, null, null);
                // Holding the lane before readiness must block both native publication and catalog admission.
                long initialSettingRevision = size.revision();
                bake.get();
                var decoded = await(() -> {
                    var progress = cached.ownerProgress("catalog");
                    return progress == null ? null : progress.decoded();
                });
                var entered = new java.util.concurrent.CountDownLatch(1);
                var release = new java.util.concurrent.CountDownLatch(1);
                assertTrue(UiScriptWorkerPool.submit(UiScriptWorkerPool.interactiveLane(), () -> {
                    entered.countDown();
                    try { release.await(10, TimeUnit.SECONDS); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                }));
                try {
                    assertTrue(entered.await(5, TimeUnit.SECONDS));
                    var provisional = bake.get();
                    assertNull(provisional);
                    var progress = cached.ownerProgress("catalog");
                    assertSame(decoded, progress.decoded());
                    assertNull(progress.ready());
                    assertNull(progress.applied());
                    assertNull(progress.acknowledged());
                    assertNull(catalog.stateView(KEY));
                    assertNull(catalog.renderSource().snapshot().get(KEY));
                    assertEquals(initialSettingRevision, size.revision());
                } finally { release.countDown(); }
                UiRuntime runtime = await(() -> {
                    var next = bake.get();
                    if (next == null || catalog.stateView(KEY) == null
                            || !"3".equals(next.root().children().getFirst().props().string("text", ""))
                            || !Long.toString(original).equals(next.root().children().get(1).props().string("text", ""))
                            || !Long.toString(original).equals(next.root().children().getLast().props().string("text", ""))) return null;
                    return next;
                });
                var node = runtime.root().children().getFirst();
                var capture = runtime.actions().capture(ACTION, node);
                assertNotNull(capture);
                var view = catalog.stateView(KEY);
                assertNotNull(view);
                size.set(7);
                await(() -> {
                    var next = bake.get();
                    return next != null && catalog.stateView(KEY) == view
                            && "7".equals(next.root().children().getFirst().props().string("text", "")) ? next : null;
                });
                assertSame(node, runtime.root().children().getFirst());
                assertSame(view, catalog.stateView(KEY));
                assertTrue(runtime.actions().isCurrent(capture, node));
                assertEquals(7, view.snapshot().get("display"));
                try (var update = app.begin(app.view().snapshot().revision())) { update.setLong(0, original + 1L); update.commit(); }
                await(() -> {
                    var next = bake.get();
                    return next != null && catalog.stateView(KEY) == view && Long.toString(original + 1L).equals(
                            next.root().children().get(1).props().string("text", "")) ? next : null;
                });
                assertSame(view, catalog.stateView(KEY));
                assertTrue(runtime.actions().isCurrent(capture, node));
                var combined = catalog.renderSource();
                cached.reset();
                assertNull(view.snapshot());
                assertNull(combined.snapshot());
                assertFalse(runtime.actions().isCurrent(capture));
            } finally { cached.reset(); }
        }
    }

    @Test void namedApplicationSourcesAreVisibleDuringBootstrapAndTrackIndependently() throws Exception {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner(); var consumer = owner();
             var appOwner = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var otherOwner = new OwnerScope(Long.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("id", UiScriptDataStore.Kind.LONG));
            var app = UiScriptSources.register(appOwner, schema);
            var other = UiScriptSources.register(otherOwner, schema);
            long exact = 9007199254740993L;
            try (var update = app.begin(app.view().snapshot().revision())) { update.setLong(0, exact); update.commit(); }
            try (var update = other.begin(other.view().snapshot().revision())) { update.setLong(0, 7L); update.commit(); }
            var model = new NumberValue<>("size", 3, 0, 10);
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(),
                    Map.of(KEY, declaration(model)), Map.of("application", app.view(), "other", other.view()));
            var view = catalog.renderSource();
            var bootstrap = view.snapshot();
            assertNull(bootstrap.get(KEY));
            assertSame(app.view().snapshot(), bootstrap.get("application"));
            assertEquals(exact, ((UiScriptDataStore.Snapshot) bootstrap.get("application")).getLong(0));
            assertSame(other.view().snapshot(), bootstrap.get("other"));
            assertSame(bootstrap, view.snapshot());

            runtime.setTree(control(COMPONENT, ACTION));
            catalog.sync(runtime);
            var mounted = view.snapshot();
            assertSame(bootstrap.get("application"), mounted.get("application"));
            assertSame(bootstrap.get("other"), mounted.get("other"));
            assertEquals(1, mounted.changedCount());
            var settingSub = view.subscribe(consumer, mounted, mounted.schema().fieldId(KEY));
            var appSub = view.subscribe(consumer, mounted, mounted.schema().fieldId("application"));
            var otherSub = view.subscribe(consumer, mounted, mounted.schema().fieldId("other"));
            try (var update = app.begin(app.view().snapshot().revision())) { update.setLong(0, exact + 1L); update.commit(); }
            var changed = view.snapshot();
            assertEquals(1, changed.changedCount());
            assertSame(mounted.get(KEY), changed.get(KEY));
            assertSame(mounted.get("other"), changed.get("other"));
            assertEquals(exact + 1L, ((UiScriptDataStore.Snapshot) changed.get("application")).getLong(0));
            assertTrue(appSub.isDirty());
            assertFalse(settingSub.isDirty());
            assertFalse(otherSub.isDirty());
            assertSame(changed, view.snapshot());

            app.close();
            var retired = view.snapshot();
            assertNull(retired.get("application"));
            assertSame(changed.get(KEY), retired.get(KEY));
            assertSame(changed.get("other"), retired.get("other"));
            runtime.releaseInput();
            var released = view.snapshot();
            assertNull(released.get(KEY));
            assertSame(retired.get("other"), released.get("other"));
            catalog.close();
            assertNull(view.snapshot());
            assertNotNull(other.view().snapshot()); // borrowed producer survives catalog retirement
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void publishedCatalogChecksBorrowedRecordsWithoutRefreshingTheAggregate() throws Exception {
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner();
             var firstOwner = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var secondOwner = new OwnerScope(Long.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("id", UiScriptDataStore.Kind.LONG));
            var first = UiScriptSources.register(firstOwner, schema);
            var second = UiScriptSources.register(secondOwner, schema);
            try (var update = first.begin(first.view().snapshot().revision())) { update.setLong(0, 7L); update.commit(); }
            try (var update = second.begin(second.view().snapshot().revision())) { update.setLong(0, 8L); update.commit(); }
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(), Map.of(),
                    Map.of("a", first.view(), "b", second.view()));
            var view = catalog.renderSource();
            var observed = view.snapshot();
            var a = List.of(new UiScriptDependencies.Dependency("value", List.of("props", "a", "id")));
            var b = List.of(new UiScriptDependencies.Dependency("value", List.of("props", "b", "id")));
            assertTrue(catalog.acceptsPublishedRender(view, observed, a, false));
            assertTrue(catalog.acceptsPublishedRender(view, observed, b, true));
            assertFalse(catalog.acceptsPublishedRender(first.view(), observed, a, false));

            try (var update = second.begin(second.view().snapshot().revision())) { update.setLong(0, 9L); update.commit(); }
            // The aggregate itself has not refreshed, so its original exact receipt still matches.
            assertTrue(view.acceptsPublishedMountedPublication(observed, b, true));
            assertTrue(catalog.acceptsPublishedRender(view, observed, a, false));
            assertFalse(catalog.acceptsPublishedRender(view, observed, b, false));
            assertFalse(catalog.acceptsPublishedRender(view, observed, a, true));
            assertTrue(view.acceptsPublishedMountedPublication(observed, b, true)); // no implicit refresh
            var latest = view.snapshot();
            assertTrue(catalog.acceptsPublishedRender(view, latest, b, true));

            first.close();
            assertTrue(view.acceptsPublishedMountedPublication(latest, a, true));
            assertFalse(catalog.acceptsPublishedRender(view, latest, a, false));
            assertTrue(catalog.acceptsPublishedRender(view, latest, b, false));
            var redacted = view.snapshot();
            assertNull(redacted.get("a"));
            assertTrue(catalog.acceptsPublishedRender(view, redacted, a, true));
            catalog.close();
            assertFalse(catalog.acceptsPublishedRender(view, redacted, a, true));
        } finally { cached.reset(); }
    }

    @Test void laterRefreshCannotRepublishRetiredEarlierApplicationSource() throws Exception {
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner(); var producer = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("id", UiScriptDataStore.Kind.LONG));
            var first = UiScriptSources.register(producer, schema);
            try (var update = first.begin(first.view().snapshot().revision())) { update.setLong(0, 7L); update.commit(); }
            var second = UiScriptSources.registerMounted(owner, schema, (source, previous) -> first.close());
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(), Map.of(),
                    Map.of("a", first.view(), "z", second.view()));
            var snapshot = catalog.renderSource().snapshot();
            assertNull(snapshot.get("a"));
            assertSame(second.view().snapshot(), snapshot.get("z"));
        } finally { cached.reset(); }
    }

    @Test void applicationSourceCollisionsCannotReplaceAuthorizedModels() throws Exception {
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var source = UiScriptSources.register(owner, new UiScriptDataStore.Schema(
                    new UiScriptDataStore.Field("id", UiScriptDataStore.Kind.LONG)));
            var model = new NumberValue<>("size", 3, 0, 10);
            var handle = handle();
            assertThrows(IllegalArgumentException.class, () -> UiScriptSettingControls.open(owner, cached,
                    "catalog", handle, Map.of(KEY, declaration(model)), Map.of(KEY, source.view())));
            assertThrows(IllegalArgumentException.class, () -> UiScriptSettingControls.open(owner, cached,
                    "catalog", handle, Map.of(KEY, declaration(model)), Map.of("a", source.view(), "b", source.view())));
            assertNotNull(UiScriptSettingControls.open(owner, cached, "catalog", handle,
                    Map.of(KEY, declaration(model)), Map.of("application", source.view())));
        } finally { cached.reset(); }
    }

    @Test void semanticKitKeepsItsOwnPresentationAndUsesExactLexicalOwner() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/catalog-kit.js");
        var sourceMap = new java.util.LinkedHashMap<UiScriptModuleId, String>();
        for (String file : List.of("setting-control.js", "actions.js", "settings.js", "control.js", "interaction.js", "collection.js")) {
            try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sourceMap.put(UiScriptModuleId.of("combatant:api/" + file), new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        sourceMap.put(entry, """
                import { ui } from '../api/ui.js';
                import { control } from '../api/control.js';
                import { settingControl } from '../api/setting-control.js';
                const Kit = control.defineButton('TestKit', 'toggle', {present: () => ({children: [ui.text('label')]})});
                // The helper deliberately grants no access for absent state, unknown reason codes,
                // or inherited properties (including prototype-sensitive option names).
                const permissions = {available:true, writable:true, optionAccess:{a:'WRITABLE', b:'MODEL_READ_ONLY', c:'HOST_READ_ONLY', d:'invalid'}};
                const check = (actual, expected) => { if (actual !== expected) throw new Error('Bad option access: '+actual); };
                check(settingControl.optionAccess(permissions,'a'),'WRITABLE');
                check(settingControl.optionAccess(permissions,'b'),'MODEL_READ_ONLY');
                check(settingControl.optionAccess(permissions,'c'),'HOST_READ_ONLY');
                check(settingControl.optionAccess(permissions,'d'),'UNAVAILABLE');
                check(settingControl.optionAccess(permissions,'constructor'),'UNAVAILABLE');
                check(settingControl.optionAccess({...permissions,writable:false},'a'),'GROUP_READ_ONLY');
                check(settingControl.optionAccess({...permissions,available:false},'b'),'UNAVAILABLE');
                check(settingControl.optionAccess(null,'a'),'UNAVAILABLE');
                const Wrapped = settingControl.defineKit(1, {}, (props, scope, action) =>
                    Kit({key:'body', selected:true, onClick:action,
                        disabled:props.optionState === undefined ? false : settingControl.optionAccess(props.optionState,'a') !== 'WRITABLE'}));
                const Wrong = settingControl.defineKit(2, {}, (props, scope, action) =>
                    Kit({key:'body', selected:true, onClick:action}));
                export function render(ctx) {
                    const Component = ctx.props.wrong ? Wrong : Wrapped;
                    return Component({key:'size', optionState:ctx.props.optionState, modifiers:ctx.props.bad ? [node => ({...node,
                        events:{...node.events,click:'native.other'}})] : []});
                }
                """);
        var handle = new UiScriptModuleHandle(entry);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(new UiScriptModuleLoader.SourceSet(sourceMap)));
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance(); var owner = owner()) {
            var model = new NumberValue<>("size", 3, 0, 10);
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle, Map.of(KEY, declaration(model)));
            var valid = instance.renderTracked(handle.module(), new UiScriptRenderContext(
                    1, 0, 0, 100, 40, new UiProps(Map.of("wrong", false, "bad", false))));
            assertTrue(valid.success(), () -> String.valueOf(valid.error()));
            runtime.setTree(valid.root());
            catalog.sync(runtime);
            var node = runtime.root();
            assertEquals(2, node.componentIdentities().size());
            assertEquals("SettingControl", node.componentIdentities().getFirst().componentType());
            assertEquals("TestKit", node.componentIdentities().getLast().componentType());
            assertEquals("@mounted.1.settingEdit", node.events().get("click"));
            var captured = runtime.actions().capture("@mounted.1.settingEdit", node);
            assertNotNull(captured);
            assertNull(runtime.actions().capture(ACTION, node));
            assertTrue(runtime.actions().controlLifecycle(captured, node).dragEnabled());
            var locked = instance.renderTracked(handle.module(), new UiScriptRenderContext(
                    2, 0, 0, 100, 40, new UiProps(Map.of("wrong", false, "bad", false,
                    "optionState", Map.of("available", true, "writable", true, "optionAccess", Map.of("a", "HOST_READ_ONLY"))))));
            assertTrue(locked.success(), () -> String.valueOf(locked.error()));
            assertEquals(Boolean.TRUE, locked.root().props().get("disabled"));
            var wrong = instance.renderTracked(handle.module(), new UiScriptRenderContext(
                    3, 0, 0, 100, 40, new UiProps(Map.of("wrong", true, "bad", false))));
            assertTrue(wrong.success(), () -> String.valueOf(wrong.error()));
            runtime.setTree(wrong.root());
            catalog.sync(runtime);
            assertNull(catalog.stateView(KEY));
            assertNull(runtime.actions().capture("@mounted.2.settingEdit", runtime.root()));
            var bad = instance.renderTracked(handle.module(), new UiScriptRenderContext(
                    4, 0, 0, 100, 40, new UiProps(Map.of("wrong", false, "bad", true))));
            assertFalse(bad.success()); // nested kit guard remains active through wrapping
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void passiveCompositeKitSharesOneMountedRegistration() throws Exception {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var model = new NumberValue<>("size", 3, 0, 10);
            var declaration = new UiScriptSettingControls.Declaration<>(model, Integer.class, () -> true, () -> true,
                    UiScriptSettingInput.InputMode.CLICK, reply -> fail("Unexpected write"));
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(), Map.of(KEY, declaration));
            String down = "@mounted.1.settingEdit:decrement", up = "@mounted.1.settingEdit:increment";
            var spec = new UiNodeSpec("@component:21:SettingControlActions:4:size:", UiNodeType.ROW,
                    new UiProps(Map.of("interactive", false, "pointerEvents", "none")), UiStyle.DEFAULT, "",
                    Map.of(), Map.of(), List.of(control("@component:4:Step:4:down:", down),
                            control("@component:4:Step:2:up:", up)));
            runtime.setTree(spec);
            catalog.sync(runtime);
            var a = runtime.root().children().getFirst();
            var b = runtime.root().children().getLast();
            var captureA = runtime.actions().capture(down, a);
            var captureB = runtime.actions().capture(up, b);
            assertNotNull(captureA);
            assertNotNull(captureB);
            var lifecycle = runtime.actions().controlLifecycle(captureA, a);
            assertNotNull(lifecycle);
            assertSame(lifecycle, runtime.actions().controlLifecycle(captureB, b));
            assertFalse(lifecycle.dragEnabled());
            assertNull(runtime.actions().capture("@mounted.settingEdit:increment", b));
            assertNotNull(catalog.stateView(KEY));
            assertFalse(runtime.actions().dispatch("@mounted.1.settingEdit:other",
                    new combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext(b, null,
                            new UiPointerEvent(0, 0, 0))));
            assertEquals(0L, model.revision());
            runtime.setTree(null);
            catalog.sync(runtime);
            assertNull(catalog.stateView(KEY));
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            T result = poll.get();
            if (result != null) return result;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        return fail("Timed out waiting for tracked setting render");
    }

    @Test void duplicateDocumentCatalogIsRejectedAndResetReleasesItsKey() throws Exception {
        var cached = new CachedUiScriptRuntime();
        try (var owner = owner()) {
            var handle = handle();
            var model = new NumberValue<>("size", 3, 0, 10);
            var catalog = UiScriptSettingControls.open(owner, cached, null, handle, Map.of(KEY, declaration(model)));
            assertThrows(IllegalStateException.class, () -> UiScriptSettingControls.open(owner, cached,
                    "default", handle, Map.of(KEY, declaration(model))));
            cached.reset();
            assertThrows(IllegalStateException.class, catalog::renderSource);
            assertNotNull(UiScriptSettingControls.open(owner, cached, "default", handle, Map.of(KEY, declaration(model))));
        } finally { cached.reset(); }
    }

    @Test void duplicateHostModelIsRejected() throws Exception {
        var cached = new CachedUiScriptRuntime();
        try (var owner = owner()) {
            var model = new NumberValue<>("size", 3, 0, 10);
            assertThrows(IllegalArgumentException.class, () -> UiScriptSettingControls.open(owner, cached,
                    "catalog", handle(), Map.of("a", declaration(model), "b", declaration(model))));
        } finally { cached.reset(); }
    }

    @Test void explicitGroupCatalogPublishesWholeStateAndRedactsSensitiveModel() throws Exception {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var model = new combatant.client.config.values.BooleanGroupValue("group", java.util.List.of(
                    combatant.client.config.values.BooleanGroupValue.Member.of("a", false),
                    combatant.client.config.values.BooleanGroupValue.Member.of("b", true)));
            var declaration = new UiScriptSettingControls.BooleanGroupDeclaration(model, () -> true, () -> true, key -> true,
                    UiScriptSettingInput.InputMode.CLICK, ignored -> fail("Unexpected write"));
            var catalog = UiScriptSettingControls.open(owner, cached, "catalog", handle(),
                    Map.of(KEY, declaration));
            runtime.setTree(control(COMPONENT, ACTION));
            catalog.sync(runtime);
            var view = catalog.stateView(KEY);
            assertNotNull(view);
            var aggregate = catalog.renderSource();
            var first = view.snapshot();
            assertEquals(Map.of("a", false, "b", true), first.get("display"));
            assertSame(first, aggregate.snapshot().get(KEY));
            var original = aggregate.snapshot();
            assertSame(original, aggregate.snapshot());
            OptionGroupTestSupport.set(model, "a", true);
            var second = view.snapshot();
            assertEquals(Map.of("a", true, "b", true), second.get("committed"));
            assertSame(second, aggregate.snapshot().get(KEY));
            assertEquals(first.get("bindingId"), second.get("bindingId"));
            model.setSensitive(true);
            var redacted = (UiScriptDataStore.Snapshot) aggregate.snapshot().get(KEY);
            assertFalse(redacted.getBoolean(redacted.schema().fieldId("available")));
            assertFalse(redacted.containsKey("committed"));
            assertFalse(redacted.containsKey("display"));
            assertFalse(redacted.containsKey("optionAccess"));
            assertEquals(Map.of("a", false, "b", true), first.get("display"));
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void groupProjectionDoesNotRecaptureMapsOnBeginOrUnchangedReceipt() {
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var model = new combatant.client.config.values.BooleanGroupValue("group", java.util.List.of(
                    combatant.client.config.values.BooleanGroupValue.Member.of("a", false),
                    combatant.client.config.values.BooleanGroupValue.Member.of("b", false)));
            var binding = combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.openBooleanGroup(
                    owner, model, () -> true, () -> true, key -> true);
            try (var state = new UiScriptSettingState(owner, binding)) {
                var first = state.view().snapshot();
                var committed = first.get("committed");
                var display = first.get("display");
                long id = binding.readCommands().bindingId();
                var begin = binding.execute(new combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.Begin(id, 1, 0));
                state.publishReply(begin);
                var second = state.view().snapshot();
                assertSame(committed, second.get("committed"));
                assertSame(display, second.get("display"));
                assertEquals(first.fieldRevision(first.schema().fieldId("committed")),
                        second.fieldRevision(second.schema().fieldId("committed")));
                assertSame(second, state.view().snapshot());
            }
        }
    }

    @Test void specializedGroupDeclarationKeepsNativeAndHostRestrictions() throws Exception {
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var model = new combatant.client.config.values.TargetFilterValue("targets", true);
            String locked = combatant.client.config.values.TargetFilterFlag.PLAYERS_ONLY.settingId();
            String restricted = combatant.client.config.values.TargetFilterFlag.VISIBLE_ONLY.settingId();
            var declaration = new UiScriptSettingControls.BooleanGroupDeclaration(model, () -> true, () -> true,
                    key -> !restricted.equals(key), UiScriptSettingInput.InputMode.CLICK, ignored -> fail("Unexpected write"));
            var binding = declaration.bind(owner, declaration.available(), declaration.writable());
            try (var state = new UiScriptSettingState(owner, binding)) {
                var before = state.view().snapshot();
                assertEquals(OptionGroupTestSupport.selectedMap(model), before.get("committed"));
                assertEquals(Boolean.TRUE, ((Map<?, ?>) before.get("display")).get(locked));
                var permissions = (Map<?, ?>) before.get("optionAccess");
                assertEquals("MODEL_READ_ONLY", permissions.get(locked));
                assertEquals("HOST_READ_ONLY", permissions.get(restricted));
                assertEquals("WRITABLE", permissions.get(combatant.client.config.values.TargetFilterFlag.IGNORE_FRIENDS.settingId()));
                var candidate = new java.util.LinkedHashMap<>(OptionGroupTestSupport.selectedMap(model));
                candidate.put(restricted, true);
                long id = binding.readCommands().bindingId();
                var reply = binding.execute(new combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.Apply(
                        id, 1, 0, new combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.BooleanGroup(candidate)));
                assertEquals(combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.READ_ONLY, reply.result());
                state.publishReply(reply);
                var after = state.view().snapshot();
                assertSame(before.get("committed"), after.get("committed"));
                assertEquals(0L, model.revision());
                assertEquals("READ_ONLY", after.get("receiptResult"));
            }
        }
    }

    @Test void permissionOnlyChangesPublishWithoutRecapturingValues() {
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var allowB = new java.util.concurrent.atomic.AtomicBoolean(true);
            var groupWritable = new java.util.concurrent.atomic.AtomicBoolean(true);
            var model = new combatant.client.config.values.BooleanGroupValue("options", java.util.List.of(
                    combatant.client.config.values.BooleanGroupValue.Member.of("a", false),
                    combatant.client.config.values.BooleanGroupValue.Member.of("b", true)));
            var binding = combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.openBooleanGroup(
                    owner, model, () -> true, groupWritable::get, key -> !key.equals("b") || allowB.get());
            try (var state = new UiScriptSettingState(owner, binding)) {
                var first = state.view().snapshot();
                assertEquals(Map.of("a", "WRITABLE", "b", "WRITABLE"), first.get("optionAccess"));
                assertSame(first, state.view().snapshot());
                allowB.set(false);
                var second = state.view().snapshot();
                assertEquals(Map.of("a", "WRITABLE", "b", "HOST_READ_ONLY"), second.get("optionAccess"));
                assertEquals(first.get("revision"), second.get("revision"));
                assertSame(first.get("committed"), second.get("committed"));
                assertSame(first.get("display"), second.get("display"));
                assertEquals(1, second.changedCount());
                assertEquals(second.schema().fieldId("optionAccess"), second.changedFieldAt(0));
                assertSame(second, state.view().snapshot());
                groupWritable.set(false);
                var locked = state.view().snapshot();
                assertEquals(Map.of("a", "GROUP_READ_ONLY", "b", "GROUP_READ_ONLY"), locked.get("optionAccess"));
                assertFalse(locked.getBoolean(locked.schema().fieldId("writable")));
                assertSame(second.get("committed"), locked.get("committed"));
                model.setSensitive(true);
                var unavailable = state.view().snapshot();
                assertFalse(unavailable.containsKey("optionAccess"));
                assertFalse(unavailable.containsKey("committed"));
            }
        }
    }

    @Test void projectionRejectsReentrantModelMutationAndRecoversOnNextRead() {
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var mutate = new java.util.concurrent.atomic.AtomicBoolean(false);
            var model = new combatant.client.config.values.BooleanGroupValue("options", java.util.List.of(
                    combatant.client.config.values.BooleanGroupValue.Member.of("a", false),
                    combatant.client.config.values.BooleanGroupValue.Member.of("b", false)));
            var binding = combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.openBooleanGroup(
                    owner, model, () -> true, () -> true, key -> {
                        if (mutate.getAndSet(false)) OptionGroupTestSupport.set(model, "a", true);
                        return true;
                    });
            try (var state = new UiScriptSettingState(owner, binding)) {
                assertTrue(state.view().snapshot().containsKey("optionAccess"));
                mutate.set(true);
                var discarded = state.view().snapshot();
                assertFalse(discarded.containsKey("optionAccess"));
                assertFalse(discarded.containsKey("committed"));
                var next = state.view().snapshot();
                assertEquals(Map.of("a", true, "b", false), next.get("committed"));
                assertEquals(Map.of("a", "WRITABLE", "b", "WRITABLE"), next.get("optionAccess"));
            }
        }
    }

    @Test void scalarProjectionDoesNotExposeGroupPermissions() {
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = owner()) {
            new UiScriptSources().start(services);
            var model = new NumberValue<>("size", 3, 0, 10);
            var binding = combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.open(
                    owner, model, Integer.class, () -> true, () -> true);
            try (var state = new UiScriptSettingState(owner, binding)) {
                var first = state.view().snapshot();
                assertFalse(first.containsKey("optionAccess"));
                assertEquals(3, first.get("committed"));
                assertSame(first, state.view().snapshot());
            }
        }
    }

}
