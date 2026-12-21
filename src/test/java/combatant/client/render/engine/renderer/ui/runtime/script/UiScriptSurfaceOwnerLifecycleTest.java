/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.renderer.ui.runtime.render.UiScopedAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import combatant.client.runtime.OwnerScope;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

final class UiScriptSurfaceOwnerLifecycleTest {
    private static final String DOCUMENT = "surface-owner";
    private static final List<UiScriptSurfaceTree.Segment> PATH = List.of(
            new UiScriptSurfaceTree.Segment("root", UiNodeType.PANEL),
            new UiScriptSurfaceTree.Segment("material", UiNodeType.PANEL));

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
        return fail("Timed out waiting for surface owner publication");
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

    private static Object pendingNativeCommit(CachedUiScriptRuntime cached) {
        try {
            var states = CachedUiScriptRuntime.class.getDeclaredField("states");
            states.setAccessible(true);
            var state = ((Map<?, ?>) states.get(cached)).get(DOCUMENT);
            if (state == null) return null;
            var pending = state.getClass().getDeclaredField("pendingNativeCommit");
            pending.setAccessible(true);
            return pending.get(state);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static UiRuntime accepted(CachedUiScriptRuntime cached, Supplier<UiRuntime> pump,
            UiScriptRenderResult.Publication predecessor) throws InterruptedException {
        return await(() -> {
            UiRuntime runtime = pump.get();
            var progress = cached.ownerProgress(DOCUMENT);
            return runtime != null && progress.applied() != null
                    && progress.applied() != predecessor
                    && progress.applied() == progress.acknowledged()
                    && progress.ready() == null && !progress.scalarAdmissionPending()
                    && !awaitingOwner(cached) ? runtime : null;
        });
    }

    private static UiNode componentNode(UiNode root, String componentType) {
        var pending = new ArrayDeque<UiNode>();
        pending.push(root);
        while (!pending.isEmpty()) {
            var node = pending.pop();
            for (var identity : node.componentIdentities()) {
                if (componentType.equals(identity.componentType())) return node;
            }
            for (var child : node.children()) pending.push(child);
        }
        return null;
    }

    private static UiComponentIdentity component(UiNode node, String componentType) {
        for (var identity : node.componentIdentities()) {
            if (componentType.equals(identity.componentType())) return identity;
        }
        return null;
    }

    @Test void ownerHostRetainsDocumentAcrossFailuresAndRevokesReplacedAuthorityOnce() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/surface_owner_lifecycle.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(
                new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        const Action = ui.component('Action', {}, (props, scope) =>
                            ui.button({key:scope.key, text:'act', onClick:'@mounted.run'}));
                        export function render(ctx) {
                            const surface = ctx.surfaceMaterials;
                            const entry = surface.entries[0];
                            if ((surface.revision !== 1 && surface.revision !== 2) ||
                                entry.path.length !== 2 || entry.path[1].key !== 'material' ||
                                entry.path[1].type !== 'panel' ||
                                !entry.material.parameters.some(p => p.name === 'intensity'))
                                throw new Error('wrong owner surface metadata');
                            if (ctx.props.invalid === true) {
                                return {type:'panel', key:'root', children:[
                                    {type:'panel', key:'material', style:{width:20,height:20},
                                        meta:{overrides:{intensity:.25}}},
                                    {type:'panel', key:'ungranted', style:{width:10,height:10},
                                        meta:{overrides:{intensity:.5}}}
                                ]};
                            }
                            const children = [];
                            if (ctx.props.showAction !== false)
                                children.push(Action({key:'action', text:'act'}));
                            children.push({type:'panel', key:'material', style:{width:20,height:20},
                                meta:{overrides:{intensity:ctx.props.intensity ?? .25}}});
                            return {type:'panel', key:'root', children};
                        }
                        export function animationExchange(buffer) { }
                        """))));
        var definition = UiTintBandMaterial.DEFINITION;
        var currentDefinition = new AtomicReference<>(definition);
        var policyCalls = new AtomicInteger();
        var admission = new UiMaterialContract.Admission<>(definition, currentDefinition::get, inputs -> {
            policyCalls.incrementAndGet();
            return UiMaterialContract.Inputs.NONE.equals(inputs);
        });
        var grants = Map.of(PATH, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false));
        var invalid = new AtomicBoolean(false);
        var showAction = new AtomicBoolean(true);
        var intensity = new AtomicReference<>(.25d);
        try (var owner = new OwnerScope(UiScriptSurfaceOwnerLifecycleTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptSurfaceHost.open(owner, new CachedUiScriptRuntime(), DOCUMENT, handle));
                var unloaded = new UiScriptModuleHandle(UiScriptModuleId.of("combatant:test/not_loaded.js"));
                assertThrows(IllegalStateException.class,
                        () -> UiScriptSurfaceHost.open(owner, cached, DOCUMENT, unloaded).bind(1, Map.of()));
                var host = UiScriptSurfaceHost.open(owner, cached, DOCUMENT, handle);
                host.bind(1, grants);
                host.bind(1, grants); // repeating the exact owner revision is a no-op
                var text = textRenderer();
                Supplier<UiRuntime> pump = () -> cached.bakeTracked(handle, handle.module(), DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, () -> Map.of("invalid", invalid.get(),
                                "showAction", showAction.get(), "intensity", intensity.get()));
                var runtime = accepted(cached, pump, null);
                var first = cached.ownerProgress(DOCUMENT).applied();
                var root = runtime.root();
                var actionNode = componentNode(root, "Action");
                assertNotNull(actionNode);
                var actionComponent = component(actionNode, "Action");
                assertNotNull(actionComponent);
                var revocations = new AtomicInteger();
                actionComponent.owner().own(() -> {
                    revocations.incrementAndGet();
                });
                var materialNode = root.children().stream().filter(node -> "material".equals(node.key()))
                        .findFirst().orElseThrow();
                var oldMaterial = assertInstanceOf(UiRetainedMaterial.class,
                        materialNode.props().get("backgroundMaterial"));
                long firstRevision = runtime.treeRevision();

                var dispatches = new AtomicInteger();
                runtime.actions().scoped(actionComponent.owner()).registerMounted(actionComponent, "run",
                        Object.class, ref -> ref.argument().isEmpty(), (context, event) -> {
                            dispatches.incrementAndGet();
                            return true;
                        });
                var actionCapture = runtime.actions().capture("@mounted.run", actionNode);
                assertNotNull(actionCapture);
                assertTrue(runtime.actions().dispatchCaptured(actionCapture,
                        new UiActionContext(actionNode, null, "event")));
                assertEquals(1, dispatches.get());
                var session = cached.openAnimationSession(DOCUMENT, handle, 4, 4, 2, 4096, 4096);
                var endpoint = session.endpoint();
                assertTrue(session.isCurrent());
                assertFalse(endpoint.isClosed());

                // A failed owner grant advance must not disturb the accepted document, handler or animation.
                currentDefinition.set(null);
                assertThrows(IllegalArgumentException.class, () -> host.bind(2, grants));
                assertSame(first, cached.ownerProgress(DOCUMENT).applied());
                assertSame(first, cached.ownerProgress(DOCUMENT).acknowledged());
                assertSame(root, runtime.root());
                assertEquals(firstRevision, runtime.treeRevision());
                assertSame(oldMaterial, materialNode.props().get("backgroundMaterial"));
                int policyBeforeRepeat = policyCalls.get();
                host.bind(1, grants);
                assertEquals(policyBeforeRepeat, policyCalls.get());
                assertTrue(runtime.actions().isCurrent(actionCapture, actionNode));
                assertTrue(runtime.actions().dispatchCaptured(actionCapture,
                        new UiActionContext(actionNode, null, "event")));
                assertEquals(2, dispatches.get());
                assertTrue(session.isCurrent());
                assertFalse(endpoint.isClosed());

                // Retry the same revision, then reject a structural surface change before confirmation.
                currentDefinition.set(definition);
                host.bind(2, grants);
                invalid.set(true);
                int policyBeforeRejection = policyCalls.get();
                await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress(DOCUMENT);
                    return policyCalls.get() > policyBeforeRejection && !awaitingOwner(cached)
                            && progress.applied() == first && progress.acknowledged() == first
                            && progress.ready() == null ? Boolean.TRUE : null;
                });
                assertSame(first, cached.ownerProgress(DOCUMENT).applied());
                assertSame(first, cached.ownerProgress(DOCUMENT).acknowledged());
                assertNull(cached.ownerProgress(DOCUMENT).ready());
                assertSame(root, runtime.root());
                assertEquals(firstRevision, runtime.treeRevision());
                assertSame(oldMaterial, materialNode.props().get("backgroundMaterial"));
                assertTrue(runtime.actions().isCurrent(actionCapture, actionNode));
                assertEquals(0, revocations.get());
                assertTrue(session.isCurrent());
                assertFalse(endpoint.isClosed());

                // The accepted retry replaces material and structure once, retiring the old authority.
                invalid.set(false);
                showAction.set(false);
                intensity.set(.5d);
                var second = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress(DOCUMENT);
                    return progress.applied() != null && progress.applied() != first
                            && progress.applied() == progress.acknowledged() && progress.ready() == null
                            && !progress.scalarAdmissionPending() && !awaitingOwner(cached)
                            ? progress.applied() : null;
                });
                assertEquals(1, root.children().size());
                assertSame(materialNode, root.children().getFirst());
                assertNotSame(oldMaterial, materialNode.props().get("backgroundMaterial"));
                assertFalse(runtime.actions().isCurrent(actionCapture, actionNode));
                assertFalse(runtime.actions().dispatchCaptured(actionCapture,
                        new UiActionContext(actionNode, null, "event")));
                assertEquals(2, dispatches.get());
                assertFalse(actionComponent.acceptsInput());
                assertEquals(1, revocations.get());
                assertFalse(session.isCurrent());
                assertTrue(endpoint.isClosed());
                assertThrows(IllegalStateException.class, session::endpoint);
                var replacementSession = cached.openAnimationSession(DOCUMENT, handle, 4, 4, 2, 4096, 4096);
                try {
                    assertTrue(replacementSession.isCurrent());
                    assertFalse(replacementSession.endpoint().isClosed());
                } finally {
                    replacementSession.close();
                }
                long secondRevision = runtime.treeRevision();
                for (int i = 0; i < 3; i++) pump.get();
                assertSame(second, cached.ownerProgress(DOCUMENT).applied());
                assertSame(second, cached.ownerProgress(DOCUMENT).acknowledged());
                assertEquals(secondRevision, runtime.treeRevision());
                assertEquals(1, revocations.get());
                host.bind(2, grants);

                // Owner closure retires the document, session and action authority; host calls fail closed.
                owner.close();
                assertEquals(1, revocations.get());
                assertFalse(host.isActive());
                assertThrows(IllegalStateException.class, host::assets);
                assertThrows(IllegalStateException.class, () -> host.bind(3, grants));
                assertFalse(session.isCurrent());
                assertTrue(endpoint.isClosed());
                assertFalse(runtime.actions().dispatchCaptured(actionCapture,
                        new UiActionContext(actionNode, null, "event")));
                assertThrows(IllegalStateException.class,
                        () -> cached.openAnimationSession(DOCUMENT, handle, 4, 4, 2, 4096, 4096));
            } finally {
                cached.reset();
            }
        }
    }

    @Test void resetRetiresLiveTextureSurfaceAndCancelsStagedCandidate() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/surface_owner_reset.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(
                new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        export function render(ctx) {
                            const surface = ctx.surfaceMaterials;
                            const entry = surface.entries[0];
                            if (surface.revision !== 1 || entry.path.length !== 2 ||
                                entry.path[1].key !== 'material')
                                throw new Error('wrong owner reset metadata');
                            return {type:'panel', key:'root', children:[
                                {type:'panel', key:'material', style:{width:20,height:20},
                                    meta:{overrides:{intensity:ctx.props.intensity ?? .25}}}
                            ]};
                        }
                        export function animationExchange(buffer) { }
                        """))));
        var input = UiMaterialTextureInput.deferred(Map.of("assetType", "pattern", "asset", "test:pattern"));
        var definition = UiShaderMaterialSpec.definition(Identifier.fromNamespaceAndPath("test", "owner_reset"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/retained_test.glsl"),
                List.of(new UiShaderMaterialSpec.Scalar("intensity", UiMaterialContract.Unit.FRACTION, 0f, 1f, .25f)),
                List.of(new UiShaderMaterialSpec.Texture("image", input)));
        var metadataCalls = new AtomicInteger();
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                inputs -> inputs.materialTexture());
        var grants = Map.of(PATH, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false));
        var provider = new UiScopedAssetTextureAccess.Provider() {
            @Override public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
                metadataCalls.incrementAndGet();
                return new UiAssetRef(UiAssetKind.TEXTURE, "test:pattern", width, height,
                        UiAssetRef.Availability.PENDING, 0L, 1L,
                        UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
            }

            @Override public UiAssetTextureAccess.Lease acquire(UiProps request, UiAssetRef expected,
                    RenderResourceManager resources) {
                throw new AssertionError("Owner admission must not acquire a GPU lease");
            }
        };
        try (var owner = new OwnerScope(UiScriptSurfaceOwnerLifecycleTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var host = UiScriptSurfaceHost.open(owner, cached, DOCUMENT, handle);
                var assets = host.assets();
                assets.registerScoped("pattern", UiAssetKind.TEXTURE, owner, provider);
                host.bind(1, grants);
                var text = textRenderer();
                var intensity = new AtomicReference<>(.25d);
                Supplier<UiRuntime> pump = () -> cached.bakeTracked(handle, handle.module(), DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, () -> Map.of("intensity", intensity.get()));
                var runtime = accepted(cached, pump, null);
                var predecessor = cached.ownerProgress(DOCUMENT).applied();
                var node = runtime.root().children().getFirst();
                var oldMaterial = assertInstanceOf(UiRetainedMaterial.class,
                        node.props().get("backgroundMaterial"));
                assertTrue(oldMaterial.admitsPublication(assets));
                runtime.actions().register("test:reset", context -> true);
                var capture = runtime.actions().capture("test:reset");
                assertNotNull(capture);
                var session = cached.openAnimationSession(DOCUMENT, handle, 4, 4, 2, 4096, 4096);
                var endpoint = session.endpoint();
                assertTrue(session.isCurrent());

                intensity.set(.75d);
                await(() -> {
                    pump.get();
                    return pendingNativeCommit(cached) != null
                            && cached.ownerProgress(DOCUMENT).applied() == predecessor
                            ? Boolean.TRUE : null;
                });
                assertEquals(predecessor, cached.ownerProgress(DOCUMENT).applied());

                cached.reset();
                assertNull(cached.ownerProgress(DOCUMENT));
                assertNull(runtime.root());
                assertFalse(oldMaterial.admitsPublication(assets));
                assertEquals(0, metadataCalls.get());
                assertFalse(runtime.actions().isCurrent(capture));
                assertFalse(runtime.actions().dispatchCaptured(capture,
                        new UiActionContext(node, null, "event")));
                assertFalse(session.isCurrent());
                assertTrue(endpoint.isClosed());
                assertThrows(IllegalStateException.class,
                        () -> cached.openAnimationSession(DOCUMENT, handle, 4, 4, 2, 4096, 4096));

                var replacementAssets = host.assets();
                assertNotSame(assets, replacementAssets);
                replacementAssets.registerScoped("pattern", UiAssetKind.TEXTURE, owner, provider);
                host.bind(1, grants);
                intensity.set(.25d);
                var restarted = accepted(cached, pump, null);
                assertNotSame(runtime, restarted);
                var replacement = assertInstanceOf(UiRetainedMaterial.class,
                        restarted.root().children().getFirst().props().get("backgroundMaterial"));
                assertNotSame(oldMaterial, replacement);
                assertTrue(replacement.admitsPublication(replacementAssets));
                assertFalse(oldMaterial.admitsPublication(assets));
                assertEquals(0, metadataCalls.get());
            } finally {
                cached.reset();
            }
        }
    }

    @Test void ownerCloseRetiresTextureGrantedSurfaceActionsAndAnimation() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/surface_owner_texture_close.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(
                new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        export function render(ctx) {
                            const surface = ctx.surfaceMaterials;
                            const entry = surface.entries[0];
                            if (surface.revision !== 1 || entry.path.length !== 2 ||
                                entry.path[1].key !== 'material' ||
                                !entry.material.parameters.some(p => p.name === 'intensity'))
                                throw new Error('wrong owner texture metadata');
                            return {type:'panel', key:'root', children:[
                                {type:'panel', key:'material', style:{width:20,height:20},
                                    meta:{overrides:{intensity:ctx.props.intensity ?? .25}}}
                            ]};
                        }
                        export function animationExchange(buffer) { }
                        """))));
        var input = UiMaterialTextureInput.deferred(Map.of("assetType", "pattern", "asset", "test:pattern"));
        var definition = UiShaderMaterialSpec.definition(Identifier.fromNamespaceAndPath("test", "owner_close"),
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/retained_test.glsl"),
                List.of(new UiShaderMaterialSpec.Scalar("intensity", UiMaterialContract.Unit.FRACTION, 0f, 1f, .25f)),
                List.of(new UiShaderMaterialSpec.Texture("image", input)));
        var metadataCalls = new AtomicInteger();
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> {
            return inputs.materialTexture();
        });
        var grants = Map.of(PATH, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false));
        try (var owner = new OwnerScope(UiScriptSurfaceOwnerLifecycleTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var host = UiScriptSurfaceHost.open(owner, cached, DOCUMENT, handle);
                var assets = host.assets();
                assets.registerScoped("pattern", UiAssetKind.TEXTURE, owner, new UiScopedAssetTextureAccess.Provider() {
                    @Override public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
                        metadataCalls.incrementAndGet();
                        return new UiAssetRef(UiAssetKind.TEXTURE, "test:pattern", width, height,
                                UiAssetRef.Availability.PENDING, 0L, 1L,
                                UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
                    }

                    @Override public UiAssetTextureAccess.Lease acquire(UiProps request, UiAssetRef expected,
                            RenderResourceManager resources) {
                        throw new AssertionError("Owner admission must not acquire a GPU lease");
                    }
                });
                host.bind(1, grants);
                var text = textRenderer();
                var runtime = accepted(cached, () -> cached.bakeTracked(handle, handle.module(), DOCUMENT,
                        100, 100, text, 0, 0, 100, 100, () -> Map.of("intensity", .25d)), null);
                var node = runtime.root().children().getFirst();
                var material = assertInstanceOf(UiRetainedMaterial.class, node.props().get("backgroundMaterial"));
                assertTrue(material.admitsPublication(assets));
                assertEquals(0, metadataCalls.get());
                var handled = new AtomicInteger();
                runtime.actions().register("test:ownerClose", context -> {
                    handled.incrementAndGet();
                    return true;
                });
                var capture = runtime.actions().capture("test:ownerClose");
                assertNotNull(capture);
                var session = cached.openAnimationSession(DOCUMENT, handle, 4, 4, 2, 4096, 4096);
                var endpoint = session.endpoint();
                assertTrue(session.isCurrent());

                owner.close();
                assertFalse(host.isActive());
                assertThrows(IllegalStateException.class, host::assets);
                assertThrows(IllegalStateException.class, () -> host.bind(2, grants));
                assertFalse(material.admitsPublication(assets));
                assertEquals(0, metadataCalls.get());
                assertFalse(runtime.actions().isCurrent(capture));
                assertFalse(runtime.actions().dispatchCaptured(capture,
                        new UiActionContext(node, null, "event")));
                assertEquals(0, handled.get());
                assertFalse(session.isCurrent());
                assertTrue(endpoint.isClosed());
                assertThrows(IllegalStateException.class, () -> cached.surfaceAssets(DOCUMENT));
            } finally {
                cached.reset();
            }
        }
    }
}
