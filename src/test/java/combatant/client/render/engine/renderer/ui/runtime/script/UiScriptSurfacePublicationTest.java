/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.renderer.ui.runtime.render.UiScopedAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import combatant.client.runtime.OwnerScope;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

final class UiScriptSurfacePublicationTest {
    private static final String DOCUMENT = "surface";
    private static final List<UiScriptSurfaceTree.Segment> PATH = List.of(
            new UiScriptSurfaceTree.Segment("root", UiNodeType.PANEL),
            new UiScriptSurfaceTree.Segment("material", UiNodeType.PANEL));

    private static UiScriptModuleHandle handle() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/cached_surface_publication.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(
                new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        export function render(ctx) {
                            const surface = ctx.surfaceMaterials;
                            const entry = surface.entries[0];
                            if (entry.path.length !== 2 || entry.path[1].key !== 'material' ||
                                entry.path[1].type !== 'panel' || ![1,2].includes(surface.revision))
                                throw new Error('wrong owner surface metadata');
                            const intensity = entry.material.parameters.find(p => p.name === 'intensity');
                            if (!intensity || 'shader' in entry.material || 'admission' in entry.material)
                                throw new Error('unexpected material metadata');
                            return {type:'panel', key:'root', children:[{type:'panel', key:'material',
                                style:{width:20,height:20}, meta:{overrides:{[intensity.name]:ctx.props.intensity}}}]};
                        }
                        """))));
        return handle;
    }

    private static TextRenderer textRenderer() {
        return (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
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
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long start = System.nanoTime();
        do {
            T value = poll.get();
            if (value != null) return value;
            Thread.sleep(2);
        } while (System.nanoTime() - start < TimeUnit.SECONDS.toNanos(15));
        return fail("Timed out waiting for surface publication");
    }

    private static boolean awaitingOwner(CachedUiScriptRuntime cached) {
        try {
            var states = CachedUiScriptRuntime.class.getDeclaredField("states");
            states.setAccessible(true);
            var state = ((Map<?, ?>) states.get(cached)).get(DOCUMENT);
            var awaiting = state.getClass().getDeclaredField("awaitingOwner");
            awaiting.setAccessible(true);
            return awaiting.getBoolean(state);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static UiScriptRenderResult.Publication stage(CachedUiScriptRuntime cached,
            Supplier<UiRuntime> pump, AtomicInteger policyCalls,
            UiScriptRenderResult.Publication predecessor) throws InterruptedException {
        int before = policyCalls.get();
        var pending = await(() -> {
            pump.get();
            var progress = cached.ownerProgress(DOCUMENT);
            // Policy is invoked by owner projection/preflight, not by the render lane.
            return policyCalls.get() > before && progress.applied() == predecessor
                    && progress.decoded() != predecessor ? progress.decoded() : null;
        });
        await(() -> cached.ownerProgress(DOCUMENT).ready() == pending && !awaitingOwner(cached)
                ? pending : null);
        assertSame(predecessor, cached.ownerProgress(DOCUMENT).acknowledged());
        return pending;
    }

    private static UiRuntime accepted(CachedUiScriptRuntime cached, Supplier<UiRuntime> pump,
            UiScriptRenderResult.Publication predecessor) throws InterruptedException {
        return await(() -> {
            UiRuntime runtime = pump.get();
            var progress = cached.ownerProgress(DOCUMENT);
            return runtime != null && progress.applied() != null && progress.applied() != predecessor
                    && progress.applied() == progress.acknowledged() && progress.ready() == null
                    && !progress.scalarAdmissionPending()
                    ? runtime : null;
        });
    }

    @Test void exactSurfaceGrantRevisionAndPolicyAreRecheckedAfterLaneReadiness() throws Exception {
        var handle = handle();
        var module = handle.module();
        var definition = UiTintBandMaterial.DEFINITION;
        var allow = new AtomicBoolean(true);
        var policyCalls = new AtomicInteger();
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> {
            policyCalls.incrementAndGet();
            return allow.get() && UiMaterialContract.Inputs.NONE.equals(inputs);
        });
        var grant = new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false);
        var conditionalCurrent = new AtomicBoolean(true);
        var conditional = new UiMaterialContract.Admission<>(definition,
                () -> conditionalCurrent.get() ? definition : null, inputs -> {
                    throw new AssertionError("Unused surface must not exercise its input policy");
                });
        var unused = List.of(PATH.getFirst(), new UiScriptSurfaceTree.Segment("unused", UiNodeType.PANEL));
        var unusedGrant = new UiScriptSurfaceTree.Grant(conditional, false, false, false, false, false);
        var grants = Map.of(PATH, grant, unused, unusedGrant);
        var intensity = new AtomicReference<>(.25d);
        try (var owner = new OwnerScope(UiScriptSurfacePublicationTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var mutablePath = new ArrayList<>(PATH);
                var mutableGrants = new HashMap<List<UiScriptSurfaceTree.Segment>, UiScriptSurfaceTree.Grant>();
                mutableGrants.put(mutablePath, grant);
                mutableGrants.put(unused, unusedGrant);
                cached.bindSurfaceGrants(DOCUMENT, module, 1, mutableGrants);
                mutableGrants.clear();
                mutablePath.clear();
                cached.bindSurfaceGrants(DOCUMENT, module, 1, grants); // exact no-op
                assertThrows(IllegalArgumentException.class,
                        () -> cached.bindSurfaceGrants(DOCUMENT, module, 1, Map.of()));
                var text = textRenderer();
                Supplier<UiRuntime> pump = () -> cached.bakeTracked(handle, module, DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, () -> Map.of("intensity", intensity.get()));
                var runtime = accepted(cached, pump, null);
                var root = runtime.root();
                var node = root.children().getFirst();
                var oldMaterial = assertInstanceOf(UiRetainedMaterial.class, node.props().get("backgroundMaterial"));
                var first = cached.ownerProgress(DOCUMENT).applied();
                long firstRevision = runtime.treeRevision();

                intensity.set(.5d);
                var superseded = stage(cached, pump, policyCalls, first);
                assertSame(oldMaterial, node.props().get("backgroundMaterial"));
                assertEquals(firstRevision, runtime.treeRevision());
                // Even equivalent grants are a different authority after an explicit revision change.
                cached.bindSurfaceGrants(DOCUMENT, module, 2, grants);
                pump.get();
                assertSame(root, runtime.root());
                assertSame(oldMaterial, node.props().get("backgroundMaterial"));
                assertEquals(firstRevision, runtime.treeRevision());
                assertSame(first, cached.ownerProgress(DOCUMENT).applied());
                assertSame(first, cached.ownerProgress(DOCUMENT).acknowledged());
                var updated = accepted(cached, pump, first);
                assertSame(runtime, updated);
                var second = cached.ownerProgress(DOCUMENT).applied();
                assertNotSame(superseded, second);
                assertSame(node, runtime.root().children().getFirst());
                var secondMaterial = assertInstanceOf(UiRetainedMaterial.class, node.props().get("backgroundMaterial"));
                assertNotSame(oldMaterial, secondMaterial);
                long secondRevision = runtime.treeRevision();
                assertThrows(IllegalArgumentException.class,
                        () -> cached.bindSurfaceGrants(DOCUMENT, module, 1, grants));

                intensity.set(.75d);
                var denied = stage(cached, pump, policyCalls, second);
                allow.set(false); // deny exact material inputs after preflight, without changing revision
                pump.get();
                assertSame(root, runtime.root());
                assertSame(secondMaterial, node.props().get("backgroundMaterial"));
                assertEquals(secondRevision, runtime.treeRevision());
                assertSame(second, cached.ownerProgress(DOCUMENT).applied());
                assertSame(second, cached.ownerProgress(DOCUMENT).acknowledged());
                allow.set(true);
                accepted(cached, pump, second);
                assertNotSame(denied, cached.ownerProgress(DOCUMENT).applied());
                assertNotSame(secondMaterial, node.props().get("backgroundMaterial"));

                var third = cached.ownerProgress(DOCUMENT).applied();
                var thirdMaterial = node.props().get("backgroundMaterial");
                intensity.set(.8d);
                var staleMetadata = stage(cached, pump, policyCalls, third);
                conditionalCurrent.set(false); // revocation of a described but unused family
                pump.get();
                assertSame(third, cached.ownerProgress(DOCUMENT).applied());
                assertSame(thirdMaterial, node.props().get("backgroundMaterial"));
                conditionalCurrent.set(true);
                accepted(cached, pump, third);
                assertNotSame(staleMetadata, cached.ownerProgress(DOCUMENT).applied());
            } finally { cached.reset(); }
        }
    }

    /** A provider replacement between readiness and commit cannot inherit a surface grant. */
    @Test void surfaceResourceGenerationVetoRequiresNewOwnerRevision() throws Exception {
        var handle = handle();
        var module = handle.module();
        var input = UiMaterialTextureInput.deferred(Map.of("assetType", "pattern", "asset", "test:pattern"));
        var definition = UiShaderMaterialSpec.definition(Identifier.fromNamespaceAndPath("test", "surface_resource"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/retained_test.glsl"),
                List.of(new UiShaderMaterialSpec.Scalar("intensity", UiMaterialContract.Unit.FRACTION, 0f, 1f, .25f)),
                List.of(new UiShaderMaterialSpec.Texture("image", input)));
        var calls = new AtomicInteger();
        var metadataCalls = new AtomicInteger();
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> {
            calls.incrementAndGet();
            return inputs.materialTexture();
        });
        var grants = Map.of(PATH, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false));
        var intensity = new AtomicReference<>(.25d);
        try (var owner = new OwnerScope(UiScriptSurfacePublicationTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var first = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var second = new OwnerScope(Long.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var assets = cached.surfaceAssets(DOCUMENT);
                assertThrows(IllegalArgumentException.class, () -> cached.bindSurfaceGrants(DOCUMENT, module, 1, grants));
                var provider = new UiScopedAssetTextureAccess.Provider() {
                    @Override public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
                        metadataCalls.incrementAndGet();
                        return new UiAssetRef(UiAssetKind.TEXTURE, id, width, height,
                                UiAssetRef.Availability.PENDING, 0L, 1L,
                                UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
                    }

                    @Override public UiAssetTextureAccess.Lease acquire(UiProps request, UiAssetRef expected,
                            RenderResourceManager resources) {
                        throw new AssertionError("Native candidate admission must not acquire a GPU lease");
                    }
                };
                var registered = assets.registerScoped("pattern", UiAssetKind.TEXTURE, first, provider);
                cached.bindSurfaceGrants(DOCUMENT, module, 1, grants);
                var text = textRenderer();
                Supplier<UiRuntime> pump = () -> cached.bakeTracked(handle, module, DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, () -> Map.of("intensity", intensity.get()));
                var runtime = accepted(cached, pump, null);
                assertSame(assets, runtime.assets());
                var node = runtime.root().children().getFirst();
                var material = assertInstanceOf(UiRetainedMaterial.class, node.props().get("backgroundMaterial"));
                assertTrue(material.admitsPublication(assets)); // pending content is legal
                assertEquals(0, metadataCalls.get());
                var predecessor = cached.ownerProgress(DOCUMENT).applied();
                long revision = runtime.treeRevision();

                intensity.set(.75d);
                var denied = stage(cached, pump, calls, predecessor);
                registered.close();
                // Re-register the same provider object/name; the registration capability still differs.
                assets.registerScoped("pattern", UiAssetKind.TEXTURE, second, provider);
                cached.bindSurfaceGrants(DOCUMENT, module, 1, grants); // no recapture on identical revision
                pump.get();
                assertSame(node, runtime.root().children().getFirst());
                assertSame(material, node.props().get("backgroundMaterial"));
                assertEquals(revision, runtime.treeRevision());
                assertSame(predecessor, cached.ownerProgress(DOCUMENT).applied());
                assertSame(predecessor, cached.ownerProgress(DOCUMENT).acknowledged());
                assertFalse(material.admitsPublication(assets)); // old tree retained, revoked texture cannot draw
                assertEquals(0, metadataCalls.get());

                cached.bindSurfaceGrants(DOCUMENT, module, 2, grants);
                accepted(cached, pump, predecessor);
                assertNotSame(denied, cached.ownerProgress(DOCUMENT).applied());
                assertSame(node, runtime.root().children().getFirst());
                var recovered = assertInstanceOf(UiRetainedMaterial.class, node.props().get("backgroundMaterial"));
                assertNotSame(material, recovered);
                assertTrue(recovered.admitsPublication(assets));
                assertEquals(0, metadataCalls.get());
                cached.reset();
                assertFalse(recovered.admitsPublication(assets));
            } finally { cached.reset(); }
        }
    }

    /**
     * New setting slots must not acquire model or action authority on readiness or a
     * rejected native publication. The predecessor's exact click route resumes after veto.
     */
    @Test void surfaceCatalogMountsOnlyAfterAckAndRetainsPredecessorEditOnVeto() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/catalog_surface.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(
                new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        const Setting = ui.component('SettingControl', {}, (props, scope) =>
                            ui.button({key:scope.key,text:props.text,onClick:'@mounted.settingEdit'}));
                        export function render(ctx) {
                            const surface = ctx.surfaceMaterials;
                            if (surface.revision !== 1 || surface.entries[0].path[1].key !== 'material' ||
                                !surface.entries[0].material.parameters.some(p => p.name === 'intensity'))
                                throw new Error('missing material metadata in catalog context');
                            const extra = ctx.props.app?.phase === 1;
                            return {type:'panel',key:'root',children:[
                                Setting({key:'size',text:String(ctx.props.size?.display ?? 'boot')}),
                                {type:'panel',key:'material',style:{width:20,height:20},
                                    meta:{overrides:{intensity:extra ? .75 : .25}}},
                                ...(extra ? [Setting({key:'extra',text:String(ctx.props.extra?.display ?? 'boot')})] : [])
                            ]};
                        }
                        export function settingEdit(ctx) {
                            const p = ctx.props;
                            return ['apply',p.bindingId,p.sequence,p.revision,'i32',p.committed + 1];
                        }
                        """))));
        var module = handle.module();
        var definition = UiTintBandMaterial.DEFINITION;
        var allow = new AtomicBoolean(true);
        var calls = new AtomicInteger();
        var materialAdmission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> {
            calls.incrementAndGet();
            return allow.get() && UiMaterialContract.Inputs.NONE.equals(inputs);
        });
        var grants = Map.of(PATH, new UiScriptSurfaceTree.Grant(materialAdmission, false, false, false, false, false));
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var producer = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var owner = new OwnerScope(UiScriptSurfacePublicationTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var cached = new CachedUiScriptRuntime(null, true, owner);
            var size = new NumberValue<>("size", 3, 0, 10);
            var extra = new NumberValue<>("extra", 5, 0, 10);
            var replies = new ArrayList<UiSettingEditCommand.Reply>();
            var app = UiScriptSources.register(producer, new UiScriptDataStore.Schema(
                    new UiScriptDataStore.Field("phase", UiScriptDataStore.Kind.INT)));
            try (var update = app.begin(app.view().snapshot().revision())) { update.setInt(0, 0); update.commit(); }
            try {
                cached.bindSurfaceGrants(DOCUMENT, module, 1, grants);
                var catalog = UiScriptSettingControls.open(owner, cached, DOCUMENT, handle, Map.of(
                        "size", new UiScriptSettingControls.Declaration<>(size, Integer.class, () -> true,
                                () -> true, UiScriptSettingInput.InputMode.CLICK, replies::add),
                        "extra", new UiScriptSettingControls.Declaration<>(extra, Integer.class, () -> true,
                                () -> true, UiScriptSettingInput.InputMode.CLICK, reply -> fail("Unexpected extra edit"))),
                        Map.of("app", app.view()));
                var text = textRenderer();
                assertThrows(IllegalArgumentException.class, () -> cached.bakeTracked(handle, module, DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, Map::of));
                Supplier<UiRuntime> pump = () -> cached.bakeSettingControls(handle, module, DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, null, null);
                UiRuntime runtime = await(() -> {
                    var next = pump.get();
                    var progress = cached.ownerProgress(DOCUMENT);
                    return next != null && !"boot".equals(next.root().children().getFirst().props().string("text", ""))
                            && catalog.stateView("size") != null && progress.applied() == progress.acknowledged()
                            && progress.ready() == null && !awaitingOwner(cached) ? next : null;
                });
                var root = runtime.root();
                var node = root.children().getFirst();
                var material = root.children().get(1);
                var oldMaterial = assertInstanceOf(UiRetainedMaterial.class, material.props().get("backgroundMaterial"));
                var view = catalog.stateView("size");
                long bindingId = ((Number) view.snapshot().get("bindingId")).longValue();
                var click = "@mounted.settingEdit";
                var capture = runtime.actions().capture(click, node);
                assertNotNull(capture);
                var route = assertInstanceOf(UiScriptSettingInput.class, runtime.actions().controlLifecycle(capture, node));
                var predecessor = cached.ownerProgress(DOCUMENT).applied();
                long revision = runtime.treeRevision();
                assertEquals("3", node.props().string("text", ""));
                assertNull(catalog.stateView("extra"));

                try (var update = app.begin(app.view().snapshot().revision())) { update.setInt(0, 1); update.commit(); }
                var denied = stage(cached, pump, calls, predecessor);
                assertSame(root, runtime.root());
                assertNull(catalog.stateView("extra"));
                assertSame(view, catalog.stateView("size"));
                assertSame(oldMaterial, material.props().get("backgroundMaterial"));
                assertTrue(runtime.actions().isCurrent(capture, node));
                root.setBounds(new UiBounds(0, 0, 100, 100));
                node.setBounds(new UiBounds(0, 0, 100, 100));
                var left = new UiPointerEvent(50, 50, 0);
                assertTrue(runtime.input().pointerDown(root, left));
                assertTrue(runtime.input().pointerUp(root, left));
                assertEquals(CachedUiScriptRuntime.SettingEditStatus.STALE, route.lastAdmission());
                assertEquals(3, size.get().intValue());
                assertTrue(replies.isEmpty());

                // Keep terminal veto queued until the owner returns, preventing an immediate retry
                // from racing the test of predecessor action authority.
                var entered = new CountDownLatch(1);
                var release = new CountDownLatch(1);
                assertTrue(UiScriptWorkerPool.submit(UiScriptWorkerPool.interactiveLane(), () -> {
                    entered.countDown();
                    try { release.await(10, TimeUnit.SECONDS); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                }));
                try {
                    assertTrue(entered.await(5, TimeUnit.SECONDS));
                    allow.set(false);
                    pump.get();
                    assertSame(root, runtime.root());
                    assertSame(oldMaterial, material.props().get("backgroundMaterial"));
                    assertEquals(revision, runtime.treeRevision());
                    assertSame(predecessor, cached.ownerProgress(DOCUMENT).applied());
                    assertSame(predecessor, cached.ownerProgress(DOCUMENT).acknowledged());
                    assertSame(view, catalog.stateView("size"));
                    assertNull(catalog.stateView("extra"));
                } finally { release.countDown(); }
                await(() -> !awaitingOwner(cached) && cached.ownerProgress(DOCUMENT).ready() == null ? Boolean.TRUE : null);
                assertSame(predecessor, cached.ownerProgress(DOCUMENT).acknowledged());
                assertSame(route, runtime.actions().controlLifecycle(capture, node));
                root.setBounds(new UiBounds(0, 0, 100, 100));
                node.setBounds(new UiBounds(0, 0, 100, 100));
                assertTrue(runtime.input().pointerDown(root, left));
                assertTrue(runtime.input().pointerUp(root, left));
                await(() -> { runtime.input().pumpControls(); return replies.size() == 1 ? Boolean.TRUE : null; });
                assertEquals(UiSettingBinding.Result.COMMITTED, replies.getFirst().result());
                assertEquals(4, size.get().intValue());
                assertEquals(bindingId, replies.getFirst().bindingId());
                assertEquals(1L, replies.getFirst().acceptedThrough());

                allow.set(true);
                var approved = stage(cached, pump, calls, predecessor);
                var commitEntered = new CountDownLatch(1);
                var commitRelease = new CountDownLatch(1);
                assertTrue(UiScriptWorkerPool.submit(UiScriptWorkerPool.interactiveLane(), () -> {
                    commitEntered.countDown();
                    try { commitRelease.await(10, TimeUnit.SECONDS); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                }));
                try {
                    assertTrue(commitEntered.await(5, TimeUnit.SECONDS));
                    pump.get();
                    assertSame(approved, cached.ownerProgress(DOCUMENT).applied());
                    assertSame(predecessor, cached.ownerProgress(DOCUMENT).acknowledged());
                    assertEquals(3, root.children().size());
                    assertNull(catalog.stateView("extra"));
                    assertNull(runtime.actions().capture(click, root.children().getLast()));
                } finally { commitRelease.countDown(); }
                await(() -> {
                    var next = pump.get();
                    var progress = cached.ownerProgress(DOCUMENT);
                    return next != null && progress.applied() != predecessor && progress.applied() == progress.acknowledged()
                            && progress.ready() == null && !awaitingOwner(cached) && catalog.stateView("extra") != null
                            && "4".equals(node.props().string("text", ""))
                            && "5".equals(next.root().children().getLast().props().string("text", "")) ? next : null;
                });
                assertNotSame(denied, cached.ownerProgress(DOCUMENT).applied());
                assertSame(root, runtime.root());
                assertSame(node, root.children().getFirst());
                assertSame(view, catalog.stateView("size"));
                assertSame(route, runtime.actions().controlLifecycle(capture, node));
                assertNotSame(oldMaterial, material.props().get("backgroundMaterial"));
                assertEquals(bindingId, ((Number) view.snapshot().get("bindingId")).longValue());
                assertEquals(1L, ((Number) view.snapshot().get("acceptedThrough")).longValue());
                assertEquals(5, extra.get().intValue());
            } finally { cached.reset(); }
        }
    }

    /** Exercises the same retained row through virtual index, material and scalar replacement.
     * The old writer must remain active if the material policy vetoes the terminal transfer.
     */
    @Test void virtualSurfaceAndScalarReplacementShareTheTerminalVeto() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/virtual_surface_scalar.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(
                new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        const Row = ui.component('Row', {}, (props, scope) => ui.node('panel', {
                            key:scope.key, style:{height:20}, props:{runtimeOpacity:1}, meta:{
                                ...(props.material ? {overrides:{intensity:props.alternate ? .75 : .25}} : {}),
                                ...(props.useNative ? {nativeScalar:{
                                    destination:'runtimeOpacity', inputs:[[0,'scalar']],
                                    instructions:[[0,0,-1,-1,0,'scalar'],
                                        [1,-1,-1,-1,props.alternate ? 1 : 2,'scalar'],
                                        [6,0,1,-1,0,'scalar']]
                                }} : {})
                            }
                        }));
                        export function render(ctx) {
                            const entry = ctx.surfaceMaterials.entries[0];
                            if (ctx.surfaceMaterials.revision !== 1 || entry.path[2].key !== '@component:3:Row:1:b:' ||
                                !entry.material.parameters.some(p => p.name === 'intensity'))
                                throw new Error('missing material metadata in virtual context');
                            const rows = ctx.props.rows ?? [];
                            return {type:'panel',key:'root',children:[{type:'scroll',key:'list',
                                style:{width:100,height:40,overflow:'scroll-y'},
                                children:rows.map(key => Row({key,material:key === 'b',
                                    alternate:key === 'b' && rows[0] === 'b',
                                    useNative:ctx.props['row:@component:3:Row:'+key.length+':'+key+':']?.useNative === true}))
                            }]};
                        }
                        """))));
        var module = handle.module();
        String aKey = "@component:3:Row:1:a:";
        String bKey = "@component:3:Row:1:b:";
        String cKey = "@component:3:Row:1:c:";
        var definition = UiTintBandMaterial.DEFINITION;
        var policyCalls = new AtomicInteger();
        var allowThrough = new AtomicInteger(Integer.MAX_VALUE);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                inputs -> policyCalls.incrementAndGet() <= allowThrough.get()
                        && UiMaterialContract.Inputs.NONE.equals(inputs));
        var rowPath = List.of(new UiScriptSurfaceTree.Segment("root", UiNodeType.PANEL),
                new UiScriptSurfaceTree.Segment("list", UiNodeType.SCROLL),
                new UiScriptSurfaceTree.Segment(bKey, UiNodeType.PANEL));
        var grants = Map.of(rowPath, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false));
        var mountedState = new UiMountedState.Definition(
                new UiMountedState.DoubleField("value", UiComponentIdentity.doubleState(.2)),
                new UiMountedState.BooleanField("useNative", UiComponentIdentity.booleanState(true)));
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var producer = new OwnerScope(UiScriptSurfacePublicationTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
             var owner = new OwnerScope(UiRuntime.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE));
            var registration = UiScriptSources.register(producer, schema);
            try (var update = registration.begin(0)) {
                update.setValue(0, List.of("a", "b"));
                update.commit();
            }
            var collection = new UiVirtualCollectionSource(registration.view(), 0, new int[0], new int[0], observed -> {
                var keys = observed.orderedCollection(0).stream().map(String.class::cast)
                        .map(key -> "@component:3:Row:" + key.length() + ":" + key + ":").toArray(String[]::new);
                float[] estimates = new float[keys.length];
                Arrays.fill(estimates, 20);
                return new UiVirtualCollectionSource.Index(keys, estimates, 0, true);
            });
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                cached.bindSurfaceGrants(DOCUMENT, module, 1, grants);
                var text = textRenderer();
                var runtime = accepted(cached, () -> cached.bakeTracked(handle, module, DOCUMENT,
                        100, 40, text, 0, 0, 100, 40, Map::of), null);
                var scroll = runtime.root().children().getFirst();
                scroll.state().virtualViewport(false).replace(new String[0], new float[0], 0, false, 40);
                var rules = List.of(new UiScriptScalarMount.VirtualRowSource("row:", "Row", mountedState));
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedDeclaredVirtualRowsSource(handle, module, DOCUMENT,
                        100, 40, text, 0, 0, 100, 40, List.of(), rules, scroll, 0, collection);
                await(() -> {
                    var next = pump.get();
                    var progress = cached.ownerProgress(DOCUMENT);
                    if (next == null || progress.applied() == null || progress.applied() != progress.acknowledged()
                            || progress.scalarAdmissionPending()) return null;
                    next.render(null);
                    return scroll.children().stream().map(UiNode::key).toList().equals(List.of(aKey, bKey))
                            && scroll.children().stream().allMatch(row -> row.props().number("runtimeOpacity", -1) == .4f)
                            ? next : null;
                });
                var oldA = scroll.children().getFirst();
                var oldB = scroll.children().getLast();
                var oldMaterial = assertInstanceOf(UiRetainedMaterial.class, oldB.props().get("backgroundMaterial"));
                var oldProps = oldB.props();
                var sources = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), rules);
                assertEquals(2, sources.size());
                var retiredSource = sources.getFirst().source();
                var retainedSource = sources.getLast().source();
                var mounted = retainedSource.mountedBinding();
                assertNotNull(mounted);
                var predecessor = cached.ownerProgress(DOCUMENT).applied();
                long revision = runtime.treeRevision();
                long programRevision = runtime.renderProgramRevision();
                var viewport = scroll.state().existingVirtualViewport();
                long index = viewport.generation();
                try (var update = registration.begin(registration.view().snapshot().revision())) {
                    update.setValue(0, List.of("b", "c"));
                    update.commit();
                }
                var denied = stage(cached, pump, policyCalls, predecessor);
                assertNotEquals(0L, viewport.pendingGeneration());
                long pendingIndex = viewport.pendingGeneration();

                // The first terminal resolved material check succeeds. Deny the second
                // check inside PreparedDocument's last reversible authority check.
                int beforeTransfer = policyCalls.get();
                allowThrough.set(beforeTransfer + 1);
                pump.get();
                assertTrue(policyCalls.get() >= beforeTransfer + 2);
                assertSame(predecessor, cached.ownerProgress(DOCUMENT).applied());
                assertSame(predecessor, cached.ownerProgress(DOCUMENT).acknowledged());
                assertEquals(revision, runtime.treeRevision());
                assertEquals(programRevision, runtime.renderProgramRevision());
                assertEquals(index, viewport.generation());
                assertEquals(pendingIndex, viewport.pendingGeneration());
                assertSame(oldA, scroll.children().getFirst());
                assertSame(oldB, scroll.children().getLast());
                assertSame(oldProps, oldB.props());
                assertSame(oldMaterial, oldB.props().get("backgroundMaterial"));
                assertNotNull(retiredSource.snapshot());
                assertEquals(UiMountedState.WriteResult.APPLIED,
                        mounted.writeDouble(mounted.instanceId(), retainedSource.snapshot().revision(), 0, .35));
                runtime.render(null);
                assertEquals(.7f, oldB.props().number("runtimeOpacity", -1));

                allowThrough.set(Integer.MAX_VALUE);
                await(() -> {
                    var next = pump.get();
                    var progress = cached.ownerProgress(DOCUMENT);
                    if (next == null || progress.applied() == null || progress.applied() == predecessor
                            || progress.applied() == denied || progress.applied() != progress.acknowledged()
                            || progress.scalarAdmissionPending()) return null;
                    next.render(null);
                    return scroll.children().stream().map(UiNode::key).toList().equals(List.of(bKey, cKey))
                            && oldB.props().number("runtimeOpacity", -1) == .35f
                            && scroll.children().getLast().props().number("runtimeOpacity", -1) == .4f ? next : null;
                });
                assertSame(oldB, scroll.children().getFirst());
                assertNotSame(oldMaterial, oldB.props().get("backgroundMaterial"));
                assertEquals(pendingIndex, viewport.generation());
                assertNull(retiredSource.snapshot());
                assertNotNull(retainedSource.snapshot());
            } finally { cached.reset(); }
        }
    }
}
