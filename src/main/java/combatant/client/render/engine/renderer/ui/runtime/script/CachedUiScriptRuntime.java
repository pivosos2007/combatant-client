/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiDynamicPatchBuffer;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.logging.DebugLog;
import net.minecraft.util.Util;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.task.TaskScope;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Caches script output as persistent runtime trees.
 *
 * <p>The caller owns only the structural signature: it decides when script execution is required
 * because the declarative tree shape/template changed. Runtime patch invalidation is derived from
 * the actual patch map, and layout invalidation is derived from the actual layout inputs. This
 * prevents callers from maintaining parallel data/layout hashes that can silently drift away from
 * the values they are supposed to describe.</p>
 *
 * <p>Performance rules for hosts: use {@link #bakeTracked} for data-driven trees so unchanged
 * tracked inputs skip snapshotting, dispatch and reconciliation; cache host props/view models by
 * revision and rebuild them only on real state/theme/locale/size changes; put pointer/hover/
 * animation updates through the patch factories ({@link RuntimePatchFactory},
 * {@link BoundsPatchFactory}, {@link DynamicPatchFactory}) instead of requesting a new tree every
 * frame; never allocate props/snapshot maps per steady-state frame.</p>
 */
// TODO: Integrate script-authored components with shared control behavior, scoped state and bindings while preserving cached templates, dependency tracking, dynamic patches and worker/thread boundaries. Do not rebuild script trees per pointer movement.
public final class CachedUiScriptRuntime {
    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;
    private static final FrameStats FRAME_STATS = new FrameStats();
    private static final AtomicInteger ASYNC_REJECTED = new AtomicInteger();

    private final LinkedHashMap<String, State> states = new LinkedHashMap<>();
    private final Reporter reporter;
    private final int workerLane;
    private final OwnerScope ownerScope;
    private final Object editTicketIdentity = new Object();
    private volatile Thread documentThread;
    private volatile long generation;
    private long frame;
    private long lastFrameMs;

    public CachedUiScriptRuntime() {
        this(Reporter.NOOP);
    }

    public CachedUiScriptRuntime(Reporter reporter) {
        this(reporter, false);
    }

    /** Interactive templates use a lane that cannot queue behind continuously updating HUD scripts. */
    public CachedUiScriptRuntime(Reporter reporter, boolean interactive) {
        this(reporter, interactive, null);
    }

    /** The document owner must close on the UI owner thread; closing it retires all cached states. */
    public CachedUiScriptRuntime(Reporter reporter, boolean interactive, OwnerScope ownerScope) {
        if (ownerScope != null) ownerScope.requireOpen();
        this.ownerScope = ownerScope;
        this.reporter = reporter != null ? reporter : Reporter.NOOP;
        workerLane = interactive ? UiScriptWorkerPool.interactiveLane() : UiScriptWorkerPool.selectLane();
        if (ownerScope != null) ownerScope.own(this::reset);
    }

    private boolean ownerActive() {
        if (ownerScope == null) return true;
        if (!ownerScope.isActive()) return false;
        ownerScope.requireOpen();
        return true;
    }

    boolean ownedBy(OwnerScope owner) {
        return ownerScope == owner;
    }

    /**
     * Trusted host admission for the currently applied and acknowledged script publication.
     * No session is created for speculative results or inactive documents. The runtime
     * passes the detached endpoint to the owning script lane; the host registers targets here.
     */
    public UiScriptAnimationSession openAnimationSession(String key, UiScriptModuleHandle handle,
            int routes, int commands, int slots, int inputBytes, int outputBytes) {
        requireDocumentThread();
        if (!ownerActive() || handle == null) throw new IllegalStateException("UI document owner inactive");
        State state = states.get(key != null && !key.isEmpty() ? key : "default");
        UiScriptModule module = handle.module();
        if (state == null || !editPublicationCurrent(state, handle, module, state.appliedPublication)
                || state.workerThread == null)
            throw new IllegalStateException("Animation requires an acknowledged script publication");
        if (state.animationSession != null && state.animationSession.isCurrent())
            throw new IllegalStateException("Animation publication already has a session");
        state.retireAnimationSession();
        var publication = state.appliedPublication;
        // The linked graph may survive a catalog-only reload. Fence the exact ACK,
        // worker instance and native tree instead of the current SourceSet generation.
        var instance = state.workerInstance;
        long treeRevision = state.appliedTreeRevision;
        if (instance == null || !instance.ownsAcknowledgedPublication(publication))
            throw new IllegalStateException("Animation publication retired before admission");
        long epoch = state.bindingEpoch;
        Thread lane = state.workerThread;
        var session = new UiScriptAnimationSession(state.runtime, publication,
                () -> !state.disposed && ownerActive() && !state.blocked && state.treeReady
                        && state.bindingEpoch == epoch && state.workerThread == lane
                        && state.treeModule == module && handle.module() == module && !handle.isRuntimeBlocked()
                        && state.workerInstance == instance
                        && state.runtime.isTreePublicationCurrent(treeRevision)
                        && publication == state.appliedPublication
                        && publication == state.currentAcknowledgement()
                        && instance.ownsAcknowledgedPublication(publication),
                lane, routes, commands, slots, inputBytes, outputBytes);
        var endpoint = session.endpoint();
        state.animationSession = session;
        state.animationLane = new AnimationLane(module, publication, treeRevision, endpoint);
        return session;
    }

    /** The lane ACK must settle before the owner admits writers, mounted sources or virtual windows.
     * Publications with no new writers still validate the exact source lease and window ticket.
     * The next evaluation waits until this owner-only fence is released.
     */
    private void finishScalarAdmission(State state, UiScriptModuleHandle handle, UiScriptModule module) {
        var fence = state.scalarAdmissionFence;
        if (fence == null || state.awaitingOwner) return;
        var sets = state.scalarMounts;
        try {
            boolean pendingWriters = sets.stream().anyMatch(UiScriptScalarMount::pending);
            if (!acknowledgedPublicationCurrent(state, handle, module, fence)) {
                // A failed ACK is not a successful tracked evaluation, even if its JS
                // dependencies still compare equal. Preserve live receipts and retry.
                reconcilePublicationFence(state, module);
                if (state.scalarAdmissionFence != null) state.invalidateBinding();
                return;
            }
            if (state.virtualBinding != null && state.committedWindow != state.virtualWindow) {
                // The tree was acknowledged, but its window is no longer the requested one.
                // Preserve the committed window and retry native admission with the current ticket.
                state.rejectStaleScalarAdmission();
                return;
            }
            if (state.appliedScalarCapture != null) {
                // Pending writers need exact native inputs. Settled writers already track
                // their native dependencies; only the projected JS read fields must be current.
                if (!state.appliedScalarCapture.currentAfterCommit(state.runtime,
                        pendingWriters ? null : state.trackedDependencies)) {
                    // Reject stale owner grants before authorizing the publication.
                    state.rejectStaleScalarAdmission();
                    return;
                }
            } else if (pendingWriters) {
                var scalar = sets.getFirst();
                if (sets.size() != 1 || state.source != scalar.source() || !state.sourceAvailable
                        || !scalar.pendingSnapshotCurrent()) {
                    // A change to a native-only input may leave the JS read set equal.
                    // Invalidate the evaluation baseline so the denied admission retries.
                    state.rejectStaleScalarAdmission();
                    return;
                }
            } else if (state.source != null) {
                // A singleton mounted source can have only settled writers (or none).
                // Recheck the JS fields, not the entire revision: existing native writers
                // already track their own input fields independently of a visual evaluation.
                if (!state.sourceAvailable || state.source.mountedBinding() == null
                        || state.trackedCommittedContext == null
                        || !(state.trackedCommittedContext.props().values() instanceof UiScriptDataStore.Snapshot observed)
                        || !state.source.acceptsMountedPublication(observed, state.trackedDependencies)) {
                    state.rejectStaleScalarAdmission();
                    return;
                }
            }
            if (state.virtualSource != null && !state.virtualSource.acceptsScalarPublication(state.committedWindow)) {
                state.rejectStaleScalarAdmission();
                return;
            }
            if (pendingWriters) UiScriptScalarMount.mountDocument(state.runtime, fence, sets,
                    () -> acknowledgedPublicationCurrent(state, handle, module, fence)
                            && (state.virtualBinding == null || state.committedWindow == state.virtualWindow)
                            && (state.appliedScalarCapture == null
                                || state.appliedScalarCapture.snapshotsStillPublishedAfterCommit(state.runtime))
                            && (state.virtualSource == null
                                || state.virtualSource.acceptsScalarPublication(state.committedWindow)));
            state.clearScalarRetry();
        } catch (RuntimeException failure) {
            if (failure instanceof UiScriptScalarMount.PublicationRevoked && failure.getSuppressed().length == 0) {
                state.rejectStaleScalarAdmission();
                return;
            }
            state.sourceAdmissionRejected = true;
            sets.forEach(UiScriptScalarMount::reject);
            FailureBoundary.requireRecoverable(failure);
            state.deferScalarRetry(module, System.nanoTime());
            reportTreeError(state, handle, new UiScriptRuntimeError(module.getId(), "scalar-mount", failure.getMessage(), failure));
            if (UiRuntimeValidation.enabled()) throw failure;
        } finally {
            state.appliedScalarCapture = null;
            state.scalarAdmissionFence = null;
            if (state.mailbox.get() != null || state.animationRequested.get()) schedule(state);
        }
    }

    /** Returns the existing singleton writer for an exact, acknowledged and settled publication.
     * The source and declaration must match the admitted receipt. Pending admission is completed
     * only by the owner bake boundary, never by a capability lookup. This method does not install,
     * replace or reactivate a writer.
     */
    public combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding bindMountedScalar(
            String key, UiScriptModuleHandle handle, UiScriptRenderResult.Publication expected,
            UiMountedState.Binding mounted, UiScriptScalarDeclaration declaration) {
        requireDocumentThread();
        if (!ownerActive() || handle == null || expected == null || mounted == null || declaration == null)
            throw new IllegalStateException("No current mounted scalar publication");
        State state = states.get(key != null && !key.isEmpty() ? key : "default");
        if (state == null || !editPublicationCurrent(state, handle, handle.module(), expected)
                || state.source != mounted.view() || !state.sourceAvailable
                || state.trackedCommittedContext == null
                || !(state.trackedCommittedContext.props().values() instanceof UiScriptDataStore.Snapshot observed)
                || !state.source.acceptsMountedPublication(
                        state.sourceAcknowledgedPublication == expected ? state.sourceAcknowledgedSnapshot : observed,
                        state.trackedDependencies))
            throw new IllegalStateException("Mounted scalar publication is stale or foreign");
        var scalar = state.scalarMounts.size() == 1 ? state.scalarMounts.getFirst() : null;
        if (scalar == null || !scalar.matches(expected, mounted, declaration))
            throw new IllegalArgumentException("Scalar declaration was not in the acknowledged root");
        return scalar.settledSingletonWriter(state.runtime);
    }

    void attachSettingControls(String key, UiScriptSettingControls catalog) {
        if (!ownerActive()) throw new IllegalStateException("UI document owner inactive");
        State state = state(key);
        state.surfaceSetup = false;
        if (state.settingControls != null) throw new IllegalStateException("Setting catalog already attached");
        if (state.surfaceGrants != null && state.nextTrackedSerial != 0)
            throw new IllegalStateException("Attach the surface catalog before the first tracked dispatch; otherwise reset");
        state.settingControls = catalog;
    }

    void detachSettingControls(String key, UiScriptSettingControls catalog) {
        requireDocumentThread();
        State state = states.get(key != null && !key.isEmpty() ? key : "default");
        if (state != null && state.settingControls == catalog) state.settingControls = null;
    }

    /** Bakes a document whose props are the authorized scalar catalog, using the existing tracked source path. */
    public UiRuntime bakeSettingControls(UiScriptModuleHandle handle, UiScriptModule module, String key,
            float scriptWidth, float scriptHeight, TextRenderer textRenderer,
            float layoutX, float layoutY, float layoutW, float layoutH,
            RuntimePatchFactory patchFactory, BoundsPatchFactory boundsPatchFactory) {
        requireDocumentThread();
        if (!ownerActive()) return null;
        if (ownerScope == null) throw new IllegalStateException("Setting render source requires an owner-scoped runtime");
        State state = states.get(key != null && !key.isEmpty() ? key : "default");
        if (state == null || state.settingControls == null) throw new IllegalStateException("No attached setting catalog");
        var catalog = state.settingControls;
        if (!catalog.matches(handle, module)) {
            catalog.sync(null);
            return null;
        }
        return bakeTrackedSource(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, catalog.renderSource(), patchFactory, boundsPatchFactory);
    }

    private static String runtimeLabel(UiScriptModuleHandle handle, String key) {
        String id = handle != null && handle.getId() != null ? handle.getId().toString() : "unknown";
        String k = key != null && !key.isBlank() ? key : "default";
        return id + ":" + k;
    }

    public static void resetFrameStats() {
        FRAME_STATS.reset();
        ASYNC_REJECTED.set(0);
    }

    public static FrameStatsSnapshot frameStatsSnapshot() {
        return FRAME_STATS.snapshot();
    }

    /** Stable deep signature for maps used as script props or runtime patch payloads. */
    public static long signature(Map<String, ?> values) {
        return mixMap(FNV_OFFSET, values);
    }

    public static long mix(long hash, boolean value) {
        return mix(hash, value ? 1 : 0);
    }

    public static long mix(long hash, int value) {
        hash ^= value;
        return hash * FNV_PRIME;
    }

    public static long mix(long hash, long value) {
        hash = mix(hash, (int) value);
        return mix(hash, (int) (value >>> 32));
    }

    public static long mix(long hash, float value) {
        return mix(hash, Float.floatToIntBits(value));
    }

    public static long mix(long hash, String value) {
        return mix(hash, value != null ? value.hashCode() : 0);
    }

    /**
     * Deeply mixes common script payload shapes. Maps are order-independent; iterables and arrays
     * retain order because UI point/row sequences are semantically ordered.
     */
    public static long mixObject(long hash, Object value) {
        if (value == null) return mix(hash, 0);
        if (value instanceof Boolean b) return mix(hash, b);
        if (value instanceof Byte || value instanceof Short || value instanceof Integer) {
            return mix(hash, ((Number) value).intValue());
        }
        if (value instanceof Long l) return mix(hash, l.longValue());
        if (value instanceof Float f) return mix(hash, f.floatValue());
        if (value instanceof Double d) return mix(hash, Double.doubleToLongBits(d));
        if (value instanceof Number n) return mix(hash, Double.doubleToLongBits(n.doubleValue()));
        if (value instanceof CharSequence chars) return mix(hash, chars.toString());
        if (value instanceof Enum<?> e) return mix(hash, e.name());
        if (value instanceof Map<?, ?> map) return mixMapAny(hash, map);
        if (value instanceof Iterable<?> iterable) {
            long h = mix(hash, 0x49544552); // ITER
            for (Object element : iterable) h = mixObject(h, element);
            return h;
        }
        Class<?> type = value.getClass();
        if (type.isArray()) {
            long h = mix(hash, 0x41525259); // ARRY
            int length = Array.getLength(value);
            h = mix(h, length);
            for (int i = 0; i < length; i++) h = mixObject(h, Array.get(value, i));
            return h;
        }
        return mix(hash, value.toString());
    }

    private static long mixMap(long hash, Map<String, ?> values) {
        if (values == null || values.isEmpty()) return mix(hash, 0);
        long combined = 0L;
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            long e = FNV_OFFSET;
            e = mix(e, entry.getKey());
            e = mixObject(e, entry.getValue());
            combined ^= e;
        }
        return mix(mix(hash, values.size()), combined);
    }

    private static long mixMapAny(long hash, Map<?, ?> values) {
        if (values == null || values.isEmpty()) return mix(hash, 0);
        long combined = 0L;
        for (Map.Entry<?, ?> entry : values.entrySet()) {
            long e = FNV_OFFSET;
            e = mixObject(e, entry.getKey());
            e = mixObject(e, entry.getValue());
            combined ^= e;
        }
        return mix(mix(hash, values.size()), combined);
    }

    public UiRuntime bake(UiScriptModuleHandle handle,
                          UiScriptModule module,
                          String key,
                          long treeSignature,
                          float scriptWidth,
                          float scriptHeight,
                          TextRenderer textRenderer,
                          float layoutX,
                          float layoutY,
                          float layoutW,
                          float layoutH,
                          PropsFactory propsFactory) {
        return bake(handle, module, key, treeSignature, scriptWidth, scriptHeight,
                textRenderer, layoutX, layoutY, layoutW, layoutH, propsFactory, null, null);
    }

    public UiRuntime bake(UiScriptModuleHandle handle,
                          UiScriptModule module,
                          String key,
                          long treeSignature,
                          float scriptWidth,
                          float scriptHeight,
                          TextRenderer textRenderer,
                          float layoutX,
                          float layoutY,
                          float layoutW,
                          float layoutH,
                          PropsFactory propsFactory,
                          RuntimePatchFactory patchFactory) {
        return bake(handle, module, key, treeSignature, scriptWidth, scriptHeight,
                textRenderer, layoutX, layoutY, layoutW, layoutH, propsFactory, patchFactory, null);
    }

    /**
     * Cached tree path for scripts whose initial props already contain current dynamic values.
     * Patches are applied only after the tree exists and the actual patch payload changes.
     */
    public UiRuntime bake(UiScriptModuleHandle handle,
                          UiScriptModule module,
                          String key,
                          long treeSignature,
                          float scriptWidth,
                          float scriptHeight,
                          TextRenderer textRenderer,
                          float layoutX,
                          float layoutY,
                          float layoutW,
                          float layoutH,
                          PropsFactory propsFactory,
                          RuntimePatchFactory patchFactory,
                          BoundsPatchFactory boundsPatchFactory) {
        FRAME_STATS.bakeCalls++;
        if (!ownerActive() || handle == null || module == null || textRenderer == null || propsFactory == null) return null;
        if (handle.isRuntimeBlocked()) {
            FRAME_STATS.blockedCalls++;
            State previous = states.get(key != null && !key.isEmpty() ? key : "default");
            if (previous == null) return null;
            previous.suspendBlocked();
            acceptCompleted(previous, handle, module, key);
            if (!previous.treeReady) return null;
            ensureLayout(previous, handle, key, textRenderer, layoutX, layoutY, layoutW, layoutH);
            return previous.runtime;
        }

        State state = state(key);
        state.surfaceSetup = false;
        resetPatchCounters(state);
        TreeUpdate treeUpdate = ensureTree(
                state, handle, module, key, treeSignature, scriptWidth, scriptHeight, propsFactory
        );
        if (treeUpdate == TreeUpdate.FAILED || !state.treeReady) return null;

        if (patchFactory != null) {
            // UiProps.withPatch() already performs exact per-node change detection.
            // Do not deeply hash the entire patch object graph before doing the same work.
            // Always replay on a newly received async tree: its snapshot may be older than
            // the current frame's dynamic values.
            applyPropPatches(state, handle, key, safePatches(patchFactory));
            if (state.runtime.lastPropPatchRequiresLayout()) state.layoutReady = false;
        }

        ensureLayout(state, handle, key, textRenderer, layoutX, layoutY, layoutW, layoutH);
        applyBoundsPatches(state, handle, key, boundsPatchFactory);
        reporter.reportRenderState(handle, state.runtime, scriptWidth, scriptHeight);
        return state.runtime;
    }

    /**
     * Returns the exact cached document asset registry for owner-side provider registration.
     * Reserve it before the first surface grant binding, or use the same registry to replace
     * an existing provider before advancing the grant revision. No separate asset registry or
     * ownership is created. Reset revokes its registrations through the native document lifecycle.
     *
     * @param key cached document key
     * @return borrowed registry on the document owner thread
     * @throws IllegalStateException for an inactive/unscoped owner or an already started non-surface document
     */
    public UiAssetRegistry surfaceAssets(String key) {
        requireDocumentThread();
        if (ownerScope == null || !ownerActive())
            throw new IllegalStateException("Surface assets require an active document owner");
        var existing = states.get(key != null && !key.isEmpty() ? key : "default");
        if (existing != null && existing.surfaceGrants == null && !existing.surfaceSetup)
            throw new IllegalStateException("Reserve surface assets before the first document bake");
        State state = state(key);
        if (state.surfaceGrants == null) state.surfaceSetup = true;
        return state.runtime.assets();
    }

    /**
     * Installs an immutable owner-local surface grant revision before the first tracked bake,
     * or advance it for the same document. Use the same admissions to describe material
     * metadata to the script. Neither grants nor native projected values enter the lane packet.
     * Admission suppliers and input policies must be read-only on the document owner thread.
     * Register native texture providers via {@link #surfaceAssets} first. Each revision
     * captures the exact scoped registrations for its material defaults. Content readiness
     * and updates within a registration resolve during recording; replacement needs a new revision.
     *
     * <p>Tracked source and virtual-window routes may share these grants with scalar
     * declarations that can settle in the reversible native transaction. Bind grants before
     * opening a setting catalog; its exact combined source is admitted through
     * {@link #bakeSettingControls}, with new controls mounted only after terminal ACK.
     * Structural-first scalar fallback and runtime prop/bounds patches are not admitted
     * on this route. Reset to leave it. A new revision cancels only speculative work;
     * the accepted document remains authoritative.</p>
     *
     * @param key cached document key
     * @param module exact linked module authorized for this revision
     * @param revision positive, strictly increasing grant revision (identical rebind is a no-op)
     * @param grants exact owner-selected keyed surface grants
     */
    public void bindSurfaceGrants(String key, UiScriptModule module, long revision,
            Map<java.util.List<UiScriptSurfaceTree.Segment>, UiScriptSurfaceTree.Grant> grants) {
        requireDocumentThread();
        if (ownerScope == null || !ownerActive())
            throw new IllegalStateException("Surface grants require an active document owner");
        java.util.Objects.requireNonNull(module, "surface module");
        if (revision <= 0) throw new IllegalArgumentException("Invalid surface grant revision");
        var snapshot = UiScriptSurfaceTree.snapshotGrants(grants);
        var existing = states.get(key != null && !key.isEmpty() ? key : "default");
        if (existing != null && existing.surfaceGrants == null && !existing.surfaceSetup)
            throw new IllegalStateException("Bind surface grants before the first document bake");
        State state = state(key);
        var previous = state.surfaceGrants;
        if (previous != null && revision <= previous.revision()) {
            if (revision == previous.revision() && module == previous.module()
                    && snapshot.equals(previous.grants())) return;
            throw new IllegalArgumentException("Stale or changed surface grant revision");
        }
        if (previous == null) state.surfaceSetup = true;
        var metadata = UiScriptSurfaceTree.describeMaterials(revision, snapshot);
        var resources = UiScriptSurfaceTree.captureResources(state.runtime.assets(), snapshot);
        if (!ownerActive() || state.disposed || state.surfaceGrants != previous
                || previous == null && !state.surfaceSetup)
            throw new IllegalStateException("Surface setup changed during resource admission");
        state.surfaceGrants = new SurfaceGrants(module, revision, snapshot, resources, metadata);
        state.surfaceSetup = false;
        // Keep the accepted tree, ACK and animation lease. An old completed context
        // cannot borrow these new grants, even if its detached props compare equal.
        state.mailbox.set(null);
        state.requestedModule = null;
        state.trackedRequestedContext = null;
        state.requestedScalarCapture = null;
        state.trackedFailedContext = null;
        state.failedModule = null;
        state.failedSignature = Long.MIN_VALUE;
    }

    /**
     * Automatic read dependency tracking. On an unchanged set of JS-observed
     * values this path does not snapshot props, enter V8, or reconcile a tree.
     * The factory runs on the owning thread; it must never be invoked by V8.
     * Callers no longer maintain a structural signature. Dynamic HUDs that
     * already have direct native patch handles should keep using bakeDynamic.
     */
    public UiRuntime bakeTracked(UiScriptModuleHandle handle,
                                 UiScriptModule module,
                                 String key,
                                 float scriptWidth,
                                 float scriptHeight,
                                 TextRenderer textRenderer,
                                 float layoutX,
                                 float layoutY,
                                 float layoutW,
                                 float layoutH,
                                 PropsFactory propsFactory) {
        return bakeTracked(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, propsFactory, null, null);
    }

    public UiRuntime bakeTracked(UiScriptModuleHandle handle,
                                 UiScriptModule module,
                                 String key,
                                 float scriptWidth,
                                 float scriptHeight,
                                 TextRenderer textRenderer,
                                 float layoutX,
                                 float layoutY,
                                 float layoutW,
                                 float layoutH,
                                 PropsFactory propsFactory,
                                 RuntimePatchFactory patchFactory,
                                 BoundsPatchFactory boundsPatchFactory) {
        return bakeTrackedInternal(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, propsFactory, null, null, 0.0f, null, null, patchFactory, boundsPatchFactory);
    }

    /** Binds a document to a typed source generation. The runtime must have a document owner.
     * A retired or temporarily unavailable source retains the last successful tree until a
     * live view is supplied; the source view and subscription never cross the worker boundary.
     */
    public UiRuntime bakeTrackedSource(UiScriptModuleHandle handle,
                                       UiScriptModule module,
                                       String key,
                                       float scriptWidth,
                                       float scriptHeight,
                                       TextRenderer textRenderer,
                                       float layoutX,
                                       float layoutY,
                                       float layoutW,
                                       float layoutH,
                                       UiScriptSources.ReadView source,
                                       RuntimePatchFactory patchFactory,
                                       BoundsPatchFactory boundsPatchFactory) {
        if (ownerScope == null) throw new IllegalStateException("Typed UI source requires an owner-scoped runtime");
        if (source == null) throw new IllegalArgumentException("Typed UI source view required");
        return bakeTrackedInternal(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, null, source, null, 0.0f, null, null, patchFactory, boundsPatchFactory);
    }

    /**
     * Evaluates one indexed collection window using this document's ordinary worker mailbox.
     * Bootstrap the stable scroll owner first; publish its index on the document owner.
     * The projection supplies only the requested keys through an immutable typed snapshot.
     * Window identity is checked independently of JS read dependencies.
     */
    public UiRuntime bakeTrackedVirtual(UiScriptModuleHandle handle,
                                        UiScriptModule module,
                                        String key,
                                        float scriptWidth,
                                        float scriptHeight,
                                        TextRenderer textRenderer,
                                        float layoutX,
                                        float layoutY,
                                        float layoutW,
                                        float layoutH,
                                        UiNode virtualOwner,
                                        float overscan,
                                        VirtualProjection projection) {
        if (virtualOwner == null || projection == null) throw new IllegalArgumentException("Virtual owner and projection required");
        return bakeTrackedInternal(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, null, null, virtualOwner, overscan, projection, null, null, null);
    }

    /**
     * Binds the stable initialized virtual owner to an authoritative source. Source
     * subscriptions, staged revisions and projected snapshots are owned by this cached
     * document and retired on rebinding/reset. Keep the definition instance stable.
     */
    public UiRuntime bakeTrackedVirtualSource(UiScriptModuleHandle handle,
                                              UiScriptModule module,
                                              String key,
                                              float scriptWidth,
                                              float scriptHeight,
                                              TextRenderer textRenderer,
                                              float layoutX,
                                              float layoutY,
                                              float layoutW,
                                              float layoutH,
                                              UiNode virtualOwner,
                                              float overscan,
                                              UiVirtualCollectionSource definition) {
        if (ownerScope == null) throw new IllegalStateException("Virtual source requires an owner-scoped runtime");
        if (virtualOwner == null || definition == null) throw new IllegalArgumentException("Virtual owner and source required");
        return bakeTrackedInternal(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, null, null, virtualOwner, overscan, null, definition, null, null);
    }

    /** Bootstraps a tracked document, then resolves stable host declarations against its
     * acknowledged component identities. The bootstrap must not emit reactive metadata
     * for sources that have not yet been projected. No JS capability discovery is used. */
    UiRuntime bakeTrackedDeclaredSources(UiScriptModuleHandle handle, UiScriptModule module, String key,
            float scriptWidth, float scriptHeight, TextRenderer textRenderer,
            float layoutX, float layoutY, float layoutW, float layoutH,
            java.util.List<UiScriptScalarMount.SourceDefinition> definitions) {
        return bakeTrackedDeclaredSources(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, definitions, java.util.List.of(), null, 0.0f, null, null);
    }

    /** Evaluates a window of an initialized virtual owner with its authorized mounted sources.
     * Newly materialized identities are resolved only after the window publication is acknowledged. */
    UiRuntime bakeTrackedDeclaredVirtual(UiScriptModuleHandle handle, UiScriptModule module, String key,
            float scriptWidth, float scriptHeight, TextRenderer textRenderer,
            float layoutX, float layoutY, float layoutW, float layoutH,
            java.util.List<UiScriptScalarMount.SourceDefinition> definitions,
            UiNode virtualOwner, float overscan, VirtualProjection projection) {
        if (virtualOwner == null || projection == null)
            throw new IllegalArgumentException("Virtual owner and projection required");
        return bakeTrackedDeclaredSources(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, definitions, java.util.List.of(), virtualOwner, overscan, projection, null);
    }

    /** Declares a stable set of source rules for the materialized rows of the existing virtual owner.
     * No full-collection enumeration or source capability is sent to JavaScript. */
    UiRuntime bakeTrackedDeclaredVirtualRows(UiScriptModuleHandle handle, UiScriptModule module, String key,
            float scriptWidth, float scriptHeight, TextRenderer textRenderer,
            float layoutX, float layoutY, float layoutW, float layoutH,
            java.util.List<UiScriptScalarMount.SourceDefinition> fixed,
            java.util.List<UiScriptScalarMount.VirtualRowSource> rows,
            UiNode virtualOwner, float overscan, VirtualProjection projection) {
        if (rows == null || rows.isEmpty() || virtualOwner == null || projection == null)
            throw new IllegalArgumentException("Virtual row rules, owner and projection required");
        return bakeTrackedDeclaredSources(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, fixed, rows, virtualOwner, overscan, projection, null);
    }

    /** Binds declared row sources to the authoritative collection's existing window lease. */
    UiRuntime bakeTrackedDeclaredVirtualRowsSource(UiScriptModuleHandle handle, UiScriptModule module, String key,
            float scriptWidth, float scriptHeight, TextRenderer textRenderer,
            float layoutX, float layoutY, float layoutW, float layoutH,
            java.util.List<UiScriptScalarMount.SourceDefinition> fixed,
            java.util.List<UiScriptScalarMount.VirtualRowSource> rows,
            UiNode virtualOwner, float overscan, UiVirtualCollectionSource collection) {
        if (rows == null || rows.isEmpty() || virtualOwner == null || collection == null)
            throw new IllegalArgumentException("Virtual row rules, owner and collection required");
        return bakeTrackedDeclaredSources(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, fixed, rows, virtualOwner, overscan, null, collection);
    }

    private UiRuntime bakeTrackedDeclaredSources(UiScriptModuleHandle handle, UiScriptModule module, String key,
            float scriptWidth, float scriptHeight, TextRenderer textRenderer,
            float layoutX, float layoutY, float layoutW, float layoutH,
            java.util.List<UiScriptScalarMount.SourceDefinition> definitions,
            java.util.List<UiScriptScalarMount.VirtualRowSource> rows,
            UiNode virtualOwner, float overscan, VirtualProjection projection, UiVirtualCollectionSource collection) {
        requireDocumentThread();
        if (ownerScope == null) throw new IllegalStateException("Mounted sources require an owner-scoped runtime");
        if (!ownerActive() || handle == null || module == null || textRenderer == null) return null;
        var declared = java.util.List.copyOf(definitions);
        var rowRules = java.util.List.copyOf(rows);
        State state = state(key);
        state.surfaceSetup = false;
        if (!rowRules.isEmpty() && state.virtualBinding != null && !state.virtualBinding.owns(virtualOwner))
            throw new IllegalArgumentException("Reset before replacing the declared virtual owner");
        if (collection != null && state.virtualSource != null && !state.virtualSource.matches(collection))
            throw new IllegalArgumentException("Reset before replacing the declared virtual collection");
        if (!state.hasDeclaredSources()) {
            if (!state.scalarSources.isEmpty())
                throw new IllegalStateException("Reset before changing mounted source admission mode");
            if (rowRules.isEmpty() || !declared.isEmpty()) UiScriptScalarMount.validateSourceDefinitions(declared);
            if (!rowRules.isEmpty()) UiScriptScalarMount.validateVirtualSourceRules(rowRules);
            state.scalarDefinitions = declared;
            state.scalarRowSources = rowRules;
            state.scalarCollectionSource = collection;
        } else if (!state.scalarDefinitions.equals(declared)
                || !state.scalarRowSources.equals(rowRules)
                || state.scalarCollectionSource != collection) {
            throw new IllegalArgumentException("Mounted source definitions must remain stable until reset");
        }
        var projections = state.scalarSources;
        if (editPublicationCurrent(state, handle, module, state.appliedPublication)) {
            long revision = state.runtime.treeRevision();
            var window = rowRules.isEmpty() ? null : state.committedWindow;
            if (state.scalarDefinitionTree != revision || state.scalarDefinitionWindow != window) {
                // Resolve new source owners only after both lane ACK and native admission.
                var resolved = !rowRules.isEmpty() && window != null && state.virtualBinding != null
                        && state.virtualBinding.owns(virtualOwner)
                        ? UiScriptScalarMount.resolveVirtualSourceDefinitions(state.runtime, virtualOwner,
                                state.scalarDefinitions, rowRules)
                        : state.scalarDefinitions.isEmpty() ? java.util.List.<UiScriptScalarMount.SourceProjection>of()
                        : UiScriptScalarMount.resolveSourceDefinitions(state.runtime, state.scalarDefinitions);
                if (resolved != null) {
                    state.scalarDefinitionTree = revision;
                    state.scalarDefinitionWindow = window;
                    projections = resolved;
                }
            }
        } else if (state.treeReady && state.treeModule == module && !state.awaitingOwner
                && state.scalarAdmissionFence == null && !state.blocked && !handle.isRuntimeBlocked()
                && appliedPublicationStale(state)) {
            // Retry only with previously authorized, still live sources. Never bind a
            // new identity from an unacknowledged or superseded native tree.
            reconcilePublicationFence(state, module);
            if (state.treeModule == null)
                projections = projections.stream().filter(p -> p.source().mountedBinding() != null).toList();
        } else if (state.treeReady && state.treeModule == null && !state.awaitingOwner
                && state.scalarAdmissionFence == null) {
            // A stale admission may have invalidated the binding after structural disposal.
            projections = projections.stream().filter(p -> p.source().mountedBinding() != null).toList();
        }
        // Empty is a valid declared projection: bootstrap or all components absent.
        // Keep this on the authorized document path, not the singleton source path.
        return bakeTrackedInternal(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, Map::of, null, virtualOwner, overscan,
                projection, collection, null, null, projections);
    }

    /** Trusted owner entry for an already mounted set of component sources. Projection
     * names are ordinary props; the source capabilities remain on the document owner. */
    UiRuntime bakeTrackedMountedSources(UiScriptModuleHandle handle, UiScriptModule module, String key,
            float scriptWidth, float scriptHeight, TextRenderer textRenderer,
            float layoutX, float layoutY, float layoutW, float layoutH,
            java.util.List<UiScriptScalarMount.SourceProjection> sources) {
        requireDocumentThread();
        if (ownerScope == null) throw new IllegalStateException("Mounted sources require an owner-scoped runtime");
        var projections = java.util.List.copyOf(sources);
        if (projections.isEmpty()) throw new IllegalArgumentException("Mounted sources required");
        return bakeTrackedInternal(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, null, null, null, 0.0f, null, null, null, null, projections);
    }

    private UiRuntime bakeTrackedInternal(UiScriptModuleHandle handle,
                                          UiScriptModule module,
                                          String key,
                                          float scriptWidth,
                                          float scriptHeight,
                                          TextRenderer textRenderer,
                                          float layoutX,
                                          float layoutY,
                                          float layoutW,
                                          float layoutH,
                                          PropsFactory propsFactory,
                                          UiScriptSources.ReadView source,
                                          UiNode virtualOwner,
                                          float overscan,
                                          VirtualProjection projection,
                                          UiVirtualCollectionSource virtualSource,
                                          RuntimePatchFactory patchFactory,
                                          BoundsPatchFactory boundsPatchFactory) {
        requireDocumentThread();
        var existing = states.get(key != null && !key.isEmpty() ? key : "default");
        if (existing != null && existing.scalarCollectionSource != null)
            throw new IllegalArgumentException("Reset before leaving the declared virtual collection");
        return bakeTrackedInternal(handle, module, key, scriptWidth, scriptHeight, textRenderer,
                layoutX, layoutY, layoutW, layoutH, propsFactory, source, virtualOwner, overscan,
                projection, virtualSource, patchFactory, boundsPatchFactory, java.util.List.of());
    }

    private UiRuntime bakeTrackedInternal(UiScriptModuleHandle handle,
                                          UiScriptModule module,
                                          String key,
                                          float scriptWidth,
                                          float scriptHeight,
                                          TextRenderer textRenderer,
                                          float layoutX,
                                          float layoutY,
                                          float layoutW,
                                          float layoutH,
                                          PropsFactory propsFactory,
                                          UiScriptSources.ReadView source,
                                          UiNode virtualOwner,
                                          float overscan,
                                          VirtualProjection projection,
                                          UiVirtualCollectionSource virtualSource,
                                          RuntimePatchFactory patchFactory,
                                          BoundsPatchFactory boundsPatchFactory,
                                          java.util.List<UiScriptScalarMount.SourceProjection> scalarSources) {
        FRAME_STATS.bakeCalls++;
        if (!ownerActive() || handle == null || module == null || textRenderer == null
                || source == null && propsFactory == null && projection == null && virtualSource == null
                && scalarSources.isEmpty()) return null;
        State state = state(key);
        state.surfaceSetup = false;
        if (state.surfaceGrants != null) {
            var catalog = state.settingControls;
            if (state.surfaceGrants.module() != module || patchFactory != null || boundsPatchFactory != null
                    || catalog != null && (!catalog.matches(handle, module) || !catalog.ownsRenderSource(source)))
                throw new IllegalArgumentException("Surface document requires its bound module, exact catalog source (if attached) and no runtime patches");
        }
        if (state.scalarCollectionSource != null && state.scalarCollectionSource != virtualSource)
            throw new IllegalArgumentException("Reset before changing the declared virtual collection");
        state.bindScalarSources(scalarSources);
        state.bindSource(source);
        state.bindVirtual(virtualOwner, overscan);
        state.bindVirtualSource(virtualSource, ownerScope);
        resetPatchCounters(state);
        if (handle.isRuntimeBlocked()) {
            FRAME_STATS.blockedCalls++;
            state.suspendBlocked();
            acceptCompleted(state, handle, module, key);
            if (!state.treeReady) return null;
            ensureLayout(state, handle, key, textRenderer, layoutX, layoutY, layoutW, layoutH);
            return state.runtime;
        }
        if (state.virtualBinding != null && state.treeReady) {
            // Resize and index geometry must be established before sampling or accepting a window.
            ensureLayout(state, handle, key, textRenderer, layoutX, layoutY, layoutW, layoutH);
        }
        ensureTrackedTree(state, handle, module, key, scriptWidth, scriptHeight, propsFactory,
                state.virtualSource == null ? projection : state.virtualSource);
        if (!state.treeReady) return null;
        if (patchFactory != null) {
            applyPropPatches(state, handle, key, safePatches(patchFactory));
            if (state.runtime.lastPropPatchRequiresLayout()) state.layoutReady = false;
        }
        ensureLayout(state, handle, key, textRenderer, layoutX, layoutY, layoutW, layoutH);
        applyBoundsPatches(state, handle, key, boundsPatchFactory);
        reporter.reportRenderState(handle, state.runtime, scriptWidth, scriptHeight);
        return state.runtime;
    }

    private void ensureTrackedTree(State state,
                                   UiScriptModuleHandle handle,
                                   UiScriptModule module,
                                   String key,
                                   float scriptWidth,
                                   float scriptHeight,
                                   PropsFactory propsFactory,
                                   VirtualProjection projection) {
        state.blocked = false;
        if (state.virtualSource != null) {
            try {
                if (!state.virtualSource.synchronize()) {
                    if (!state.virtualSourceSuspended) {
                        state.invalidateBinding();
                        state.virtualSourceSuspended = true;
                    }
                    acceptCompleted(state, handle, module, key);
                    return;
                }
                state.virtualSourceSuspended = false;
            } catch (RuntimeException failure) {
                FailureBoundary.requireRecoverable(failure);
                state.invalidateBinding();
                acceptCompleted(state, handle, module, key);
                FRAME_STATS.failedRenders++;
                reportTreeError(state, handle, new UiScriptRuntimeError(module.getId(), "virtual-source", failure.getMessage(), failure));
                if (UiRuntimeValidation.enabled()) throw failure;
                return;
            }
        }
        state.sampleVirtualWindow();
        boolean catalogSource = state.settingControls != null && state.settingControls.ownsRenderSource(state.source);
        UiScriptDataStore.Snapshot sourceSnapshot = catalogSource || state.source == null ? null : state.source.snapshot();
        if (state.source != null && !catalogSource) {
            if (sourceSnapshot == null) {
                state.suspendSource();
                acceptCompleted(state, handle, module, key);
                return;
            }
            state.sourceAvailable = true;
        }
        acceptCompleted(state, handle, module, key);
        if (state.disposed || state.pendingCommit != null) return;
        // Do not sample a catalog between native reconciliation and owner admission. Even
        // if the lane ACK arrives now, its topology has not yet been synchronized.
        if (catalogSource && state.catalogSyncDeferred) return;
        // Publication can mount a new catalog slot or consume an edit receipt. Read the
        // combined source after that boundary, instead of dispatching a pre-commit snapshot.
        if (catalogSource) {
            sourceSnapshot = state.source == null ? null : state.source.snapshot();
            if (state.disposed) return;
            if (sourceSnapshot == null) {
                state.suspendSource();
                return;
            }
            state.sourceAvailable = true;
        }
        if (state.virtualSource != null) state.virtualSource.observePublication();
        if (state.virtualBinding != null && state.virtualWindow == null) state.sampleVirtualWindow();
        if (state.virtualSource != null && !state.virtualSource.hasSnapshot(state.virtualWindow)) return;
        long retryNow = System.nanoTime();
        if (state.memoryRetryDeferred(module, retryNow) || state.scalarRetryDeferred(module, retryNow)) return;
        try {
            // The typed source already owns an immutable snapshot. Ordinary factories
            // still run on the UI owner and are detached only on dispatch.
            var projections = state.scalarSources;
            if (state.hasDeclaredSources() && state.treeModule == module
                    && (state.scalarDefinitionTree != state.runtime.treeRevision()
                        || !state.scalarRowSources.isEmpty() && state.scalarDefinitionWindow != state.committedWindow)) {
                // A rejected scalar batch must be retried without admitting source owners
                // from its new topology. Normally the next owner call resolves the sources.
                if (state.awaitingOwner || state.scalarAdmissionFence != null
                        || !state.sourceAdmissionRejected) return;
                // Drop only retired grants from this capture. Keep the definition checkpoint
                // and binding epoch unchanged until an admitted publication can expand them.
                projections = projections.stream().filter(p -> p.source().mountedBinding() != null).toList();
            }
            var scalarCapture = projections.isEmpty() && !state.hasDeclaredSources() ? null
                    : UiScriptScalarMount.captureSources(state.runtime, projections);
            if (!projections.isEmpty() || state.hasDeclaredSources()) {
                if (scalarCapture == null) {
                    state.suspendSource();
                    return;
                }
                state.sourceAvailable = true;
            }
            Map<String, ?> live;
            if (projection != null) {
                var windowSnapshot = projection.project(state.virtualWindow);
                if (windowSnapshot == null) throw new IllegalStateException("Virtual projection must supply a typed snapshot");
                if (state.virtualSource != null
                        && !state.virtualSource.acceptsScalarPublication(state.virtualWindow)) return;
                live = scalarCapture == null ? windowSnapshot : scalarCapture.withWindowSnapshot(windowSnapshot);
            } else {
                live = scalarCapture != null ? scalarCapture.props()
                        : sourceSnapshot != null ? sourceSnapshot : propsFactory.create();
            }
            if (live == null) live = Map.of();
            boolean stableProps = propsFactory != null && propsFactory.stableIdentity()
                    && scalarCapture == null && sourceSnapshot == null && projection == null;
            long now = Util.getMillis();
            double delta = lastFrameMs > 0 ? Math.max(0.0, (now - lastFrameMs) / 1000.0) : 0.0;
            lastFrameMs = now;
            UiScriptDependencies.Inputs current = new UiScriptDependencies.Inputs(
                    frame++, now / 1000.0, delta, scriptWidth, scriptHeight, live,
                    state.surfaceGrants == null ? null : state.surfaceGrants.metadata());
            UiScriptDependencies.Inputs baseline = state.trackedCommittedContext == null ? null
                    : UiScriptDependencies.Inputs.from(state.trackedCommittedContext);
            FRAME_STATS.trackedComparisons++;
            boolean cleanSource = sourceSnapshot != null && state.sourceSubscription != null
                    && state.sourceReadSet != null
                    && state.appliedPublication != null
                    && state.appliedPublication.equals(state.sourceAcknowledgedPublication)
                    && !state.sourceSubscription.isDirty() && state.trackedDependencies != null;
            boolean stableLive = stableProps && state.trackedCommittedContext != null
                    && state.trackedCommittedLive == live;
            boolean sameTree = state.treeReady && state.treeModule == module
                    && (state.surfaceGrants == null || state.surfaceGrants.revision() == state.appliedSurfaceRevision)
                    && state.committedWindow == state.virtualWindow
                    && (stableLive
                        ? UiScriptDependencies.equivalentIgnoringProps(state.trackedDependencies, baseline, current)
                        : UiScriptDependencies.equivalent(cleanSource ? state.sourceReadSet.context
                            : state.trackedDependencies, baseline, current));
            if (sameTree) {
                FRAME_STATS.trackedSkips++;
                // A stale speculative request must not overwrite this tree if
                // the data changes back before the worker completes.
                if (state.trackedRequestedContext != null
                        && state.requestedGeneration == generation
                        && state.requestedModule == module
                        && state.requestedSignature != state.treeSignature) {
                    state.requestedSignature = ++state.nextTrackedSerial;
                    state.trackedRequestedContext = null;
                    state.requestedScalarCapture = null;
                    state.mailbox.set(null);
                }
                if (sourceSnapshot != null && !cleanSource
                        && editPublicationCurrent(state, handle, module, state.appliedPublication)) {
                    // Exact equivalence permits advancing only an admitted source receipt.
                    acknowledgeSource(state, sourceSnapshot, state.trackedDependencies);
                }
                return;
            }

            boolean pending = state.requestedGeneration == generation
                    && state.requestedWindow == state.virtualWindow
                    && state.requestedTracked
                    && state.requestedModule == module && state.trackedRequestedContext != null
                    && state.requestedSignature != state.treeSignature
                    && !(state.failedModule == module && state.failedSignature == state.requestedSignature);
            if (pending) {
                // Before the very first tracked result we cannot know which
                // inputs matter. Do not churn the mailbox while it is running.
                if (!state.treeReady || state.trackedCommittedContext == null
                        || UiScriptDependencies.equivalent(state.trackedDependencies,
                            UiScriptDependencies.Inputs.from(state.trackedRequestedContext), current)) {
                    if (state.mailbox.get() != null) schedule(state);
                    return;
                }
            }
            if (state.failedModule == module && state.trackedFailedContext != null
                    && state.failedWindow == state.virtualWindow
                    && UiScriptDependencies.samePayload(
                        UiScriptDependencies.Inputs.from(state.trackedFailedContext), current)) return;

            long started = System.nanoTime();
            Map<String, Object> captured = UiScriptSnapshot.capture(live);
            FRAME_STATS.snapshotNanos += System.nanoTime() - started;
            long serial = ++state.nextTrackedSerial;
            UiScriptRenderContext ctx = new UiScriptRenderContext(current.frame(), current.time(),
                    current.delta(), scriptWidth, scriptHeight, UiProps.fromDetachedSnapshot(captured),
                    current.surfaceMaterials());
            RenderRequest request = new RenderRequest(generation, state.bindingEpoch, module, serial, ctx, System.nanoTime(), true, state.virtualWindow);
            state.requestedWindow = state.virtualWindow;
            state.trackedRequestedContext = ctx;
            state.trackedRequestedLive = stableProps ? live : null;
            state.requestedScalarCapture = scalarCapture;
            state.requestedTracked = true;
            state.requestedSignature = serial;
            state.requestedModule = module;
            state.requestedGeneration = generation;
            if (state.mailbox.getAndSet(request) != null) FRAME_STATS.asyncCoalesced++;
            FRAME_STATS.trackedDispatches++;
            schedule(state);
        } catch (RuntimeException error) {
            FRAME_STATS.failedRenders++;
            reportTreeError(state, handle, new UiScriptRuntimeError(module.getId(), "snapshot", error.getMessage(), error));
            if (UiRuntimeValidation.enabled()) throw error;
        }
        if (state.mailbox.get() != null) schedule(state);
    }

    /**
     * Dynamic-patch bake for HUDs whose initial tree contains live data and
     * whose per-frame props are updated without rebuilding nested patch maps.
     * The typed writer runs on the owning render thread, before layout; async
     * JavaScript only receives the safe snapshot from ensureTree().
     */
    public UiRuntime bakeDynamic(UiScriptModuleHandle handle,
                                 UiScriptModule module,
                                 String key,
                                 long treeSignature,
                                 float scriptWidth,
                                 float scriptHeight,
                                 TextRenderer textRenderer,
                                 float layoutX,
                                 float layoutY,
                                 float layoutW,
                                 float layoutH,
                                 PropsFactory propsFactory,
                                 DynamicPatchFactory dynamicPatchFactory) {
        return updatePersistentInternal(handle, module, key, treeSignature,
                scriptWidth, scriptHeight, textRenderer, layoutX, layoutY,
                layoutW, layoutH, propsFactory, null, null, dynamicPatchFactory);
    }

    public UiRuntime updatePersistent(UiScriptModuleHandle handle,
                                      UiScriptModule module,
                                      String key,
                                      long treeSignature,
                                      float scriptWidth,
                                      float scriptHeight,
                                      TextRenderer textRenderer,
                                      float layoutX,
                                      float layoutY,
                                      float layoutW,
                                      float layoutH,
                                      PropsFactory templatePropsFactory,
                                      RuntimePatchFactory patchFactory) {
        return updatePersistent(handle, module, key, treeSignature, scriptWidth, scriptHeight,
                textRenderer, layoutX, layoutY, layoutW, layoutH, templatePropsFactory, patchFactory, null);
    }

    /**
     * Preallocated, typed-patch variant for frequently updated retained UI.
     * The writer operates on the render thread. It must not retain Minecraft
     * objects in worker snapshots; it only updates the local render tree.
     */
    public UiRuntime updatePersistent(UiScriptModuleHandle handle,
                                      UiScriptModule module,
                                      String key,
                                      long treeSignature,
                                      float scriptWidth,
                                      float scriptHeight,
                                      TextRenderer textRenderer,
                                      float layoutX,
                                      float layoutY,
                                      float layoutW,
                                      float layoutH,
                                      PropsFactory templatePropsFactory,
                                      DynamicPatchFactory dynamicPatchFactory) {
        return updatePersistentInternal(handle, module, key, treeSignature, scriptWidth, scriptHeight,
                textRenderer, layoutX, layoutY, layoutW, layoutH, templatePropsFactory,
                null, null, dynamicPatchFactory);
    }

    /**
     * Forces a property patch after rebuilding a persistent template because template properties
     * can contain placeholders. Subsequent patches are driven by their payloads.
     */
    public UiRuntime updatePersistent(UiScriptModuleHandle handle,
                                      UiScriptModule module,
                                      String key,
                                      long treeSignature,
                                      float scriptWidth,
                                      float scriptHeight,
                                      TextRenderer textRenderer,
                                      float layoutX,
                                      float layoutY,
                                      float layoutW,
                                      float layoutH,
                                      PropsFactory templatePropsFactory,
                                      RuntimePatchFactory patchFactory,
                                      BoundsPatchFactory boundsPatchFactory) {
        return updatePersistentInternal(handle, module, key, treeSignature, scriptWidth, scriptHeight,
                textRenderer, layoutX, layoutY, layoutW, layoutH, templatePropsFactory,
                patchFactory, boundsPatchFactory, null);
    }

    private UiRuntime updatePersistentInternal(UiScriptModuleHandle handle,
                                               UiScriptModule module,
                                               String key,
                                               long treeSignature,
                                               float scriptWidth,
                                               float scriptHeight,
                                               TextRenderer textRenderer,
                                               float layoutX,
                                               float layoutY,
                                               float layoutW,
                                               float layoutH,
                                               PropsFactory templatePropsFactory,
                                               RuntimePatchFactory patchFactory,
                                               BoundsPatchFactory boundsPatchFactory,
                                               DynamicPatchFactory dynamicPatchFactory) {
        if (!ownerActive() || handle == null || module == null || textRenderer == null || templatePropsFactory == null) return null;
        if (handle.isRuntimeBlocked()) {
            FRAME_STATS.blockedCalls++;
            State previous = states.get(key != null && !key.isEmpty() ? key : "default");
            if (previous == null) return null;
            previous.suspendBlocked();
            acceptCompleted(previous, handle, module, key);
            if (!previous.treeReady) return null;
            ensureLayout(previous, handle, key, textRenderer, layoutX, layoutY, layoutW, layoutH);
            return previous.runtime;
        }

        State state = state(key);
        state.surfaceSetup = false;
        resetPatchCounters(state);
        boolean treeNeedsRebuild = !state.treeReady || state.treeSignature != treeSignature;
        if (treeNeedsRebuild) FRAME_STATS.bakeCalls++;
        TreeUpdate treeUpdate = ensureTree(
                state, handle, module, key, treeSignature, scriptWidth, scriptHeight, templatePropsFactory
        );
        if (treeUpdate == TreeUpdate.FAILED || !state.treeReady) return null;

        if (dynamicPatchFactory != null) {
            UiDynamicPatchBuffer patches = state.dynamicPatches;
            patches.beginFrame();
            dynamicPatchFactory.write(patches);
            FRAME_STATS.propPatchPasses++;
            FRAME_STATS.propPatches += state.runtime.applyDynamicProps(patches);
            if (state.runtime.lastPropPatchRequiresLayout()) state.layoutReady = false;
        } else if (patchFactory != null) {
            applyPropPatches(state, handle, key, safePatches(patchFactory));
            if (state.runtime.lastPropPatchRequiresLayout()) state.layoutReady = false;
        }

        ensureLayout(state, handle, key, textRenderer, layoutX, layoutY, layoutW, layoutH);
        if (dynamicPatchFactory != null) {
            FRAME_STATS.boundsPatchPasses++;
            FRAME_STATS.boundsPatches += state.runtime.applyDynamicBounds(state.dynamicPatches);
        } else {
            applyBoundsPatches(state, handle, key, boundsPatchFactory);
        }
        reporter.reportRenderState(handle, state.runtime, scriptWidth, scriptHeight);
        return state.runtime;
    }

    /**
     * Poll-only render-thread path. A new tree is evaluated off-thread, then committed here.
     * The previous successful runtime remains renderable while a new result is pending.
     */
    private TreeUpdate acceptCompleted(State state, UiScriptModuleHandle handle, UiScriptModule module, String key) {
        if (!state.disposed && state.completed.get() == null && state.pendingCommit == null
                && state.pendingSettingEdit == null && state.ownerDecision.get() == null
                && state.animationSession == null && !state.awaitingOwner && !state.catalogSyncDeferred
                && state.ownerDecisionFailureEpoch == Long.MIN_VALUE
                && state.scalarAdmissionFence == null && state.settingControls == null
                && state.source == null && state.surfaceGrants == null
                && (state.appliedPublication == null || !appliedPublicationStale(state, false))) {
            return TreeUpdate.UNCHANGED;
        }
        // Resolve an uncertain ACK before consuming another result or admitting scalars.
        reconcilePublicationFence(state, module);
        finishScalarAdmission(state, handle, module);
        TreeUpdate update = acceptCompletedInternal(state, handle, module, key);
        var animation = state.animationSession;
        if (animation != null) {
            if (!animation.isCurrent()) state.retireAnimationSession();
            // Temporary readiness/native admission fences pause the exchange, not its lease.
            // In particular, a late veto must leave queued predecessor commands untouched.
            else if (!state.workerBlocked()) {
                try {
                    animation.pump(System.nanoTime());
                    if (animation.isCurrent()) {
                        state.animationRequested.set(true);
                        schedule(state);
                    } else state.retireAnimationSession();
                } catch (RuntimeException failure) {
                    state.retireAnimationSession();
                    FailureBoundary.requireRecoverable(failure);
                    DebugLog.errorOnce("ui-animation-session:" + runtimeLabel(handle, key),
                            "[UI Scripts] Animation exchange retired: %s", failure.getMessage(), failure);
                    if (UiRuntimeValidation.enabled()) throw failure;
                }
            }
        }
        var catalog = state.settingControls;
        state.catalogSyncDeferred = false;
        if (catalog != null && !state.disposed) {
            try {
                if (!state.treeReady || state.blocked || state.treeModule != module
                        || !catalog.matches(handle, module)) {
                    catalog.sync(null);
                } else if (state.awaitingOwner || state.pendingCommit != null || state.scalarAdmissionFence != null) {
                    // Preserve existing slots; new topology must not acquire model bindings
                    // until the exact lane ACK and native scalar admission have settled.
                    state.catalogSyncDeferred = true;
                } else if (editPublicationCurrent(state, handle, module, state.appliedPublication)) {
                    catalog.sync(state.runtime);
                }
            } catch (RuntimeException failure) {
                FailureBoundary.requireRecoverable(failure);
                catalog.sync(null);
                DebugLog.errorOnce("ui-setting-catalog:" + runtimeLabel(handle, key),
                        "[UI Scripts] Setting catalog synchronization failed: %s", failure.getMessage(), failure);
                if (UiRuntimeValidation.enabled()) throw failure;
            }
        }
        // The source read set belongs to the admitted publication, not just the native
        // reconciliation. Retain the previous subscription through pending or rejected ACKs.
        if (state.source != null && state.sourceAvailable && !state.catalogSyncDeferred
                && state.trackedCommittedContext != null
                && !java.util.Objects.equals(state.sourceAcknowledgedPublication, state.appliedPublication)
                && editPublicationCurrent(state, handle, module, state.appliedPublication)
                && state.trackedCommittedContext.props().values() instanceof UiScriptDataStore.Snapshot observed) {
            acknowledgeSource(state, observed, state.trackedDependencies);
        }
        return state.disposed ? TreeUpdate.FAILED : update;
    }

    private TreeUpdate acceptCompletedInternal(State state, UiScriptModuleHandle handle, UiScriptModule module, String key) {
        SettingEditTicket edit = state.pendingSettingEdit;
        if (edit != null && !edit.delivering) {
            if (edit.pending.request.module != module) finishSettingEdit(edit, SettingEditStatus.STALE, null);
            else pollSettingEdit(edit);
            if (state.disposed) return TreeUpdate.FAILED;
        }
        if (state.ownerDecision.get() != null) schedule(state);
        var staged = state.pendingCommit;
        if (staged != null && state.awaitingOwner) return TreeUpdate.PENDING;
        Completed completed = staged == null ? state.completed.getAndSet(null) : staged.completed;
        boolean applied = false;
        try {
            if (staged != null && (!state.runtime.isTreePublicationCurrent(staged.treeRevision)
                    || completed.result.publication() != state.readyPublication
                    || !lanePublicationLive(state, completed.result.publication()))) return TreeUpdate.UNCHANGED;
            if (completed != null && completed.generation == generation
                    && completed.bindingEpoch == state.bindingEpoch
                    && completed.tracked == state.requestedTracked
                    && completed.window == state.virtualWindow
                    && (completed.signature == state.requestedSignature
                        || completed.result.success() && completed.tracked && state.trackedRequestedContext != null)
                    && completed.module == state.requestedModule
                    && completed.module == module) {
                if (staged == null) {
                    FRAME_STATS.queueWaitNanos += completed.queueWaitNanos;
                    FRAME_STATS.asyncRunNanos += completed.runNanos;
                    FRAME_STATS.asyncResults++;
                }
                UiScriptRenderResult result = completed.result;
                var surfaceGrants = state.surfaceGrants;
                if (surfaceGrants != null && (!completed.tracked || surfaceGrants.module() != module
                        || completed.context != state.trackedRequestedContext
                        || completed.context.surfaceMaterials() != surfaceGrants.metadata())) return TreeUpdate.UNCHANGED;
                UiScriptScalarMount.SourceCapture scalarCapture = null;
                if (!state.scalarSources.isEmpty() || state.hasDeclaredSources()) {
                    // The owner retains only the latest capture. An older coalesced result
                    // cannot borrow its successor's source grants, even with equal values.
                    if (completed.context != state.trackedRequestedContext) return TreeUpdate.UNCHANGED;
                    // On the second owner pass use only the capture retained by this exact
                    // candidate. A later request cannot lend its source grants to an old ACK.
                    scalarCapture = staged == null ? state.requestedScalarCapture : staged.sourceCapture;
                    if (staged == null) state.requestedScalarCapture = null;
                    if (scalarCapture == null || !scalarCapture.current(state.runtime)) {
                        state.requestedModule = null;
                        state.trackedRequestedContext = null;
                        return TreeUpdate.UNCHANGED;
                    }
                }
                // Retain the exact catalog authority across readiness. A replacement or
                // detached aggregate cannot lend its source to an already decoded candidate.
                var attachedCatalog = state.settingControls;
                var catalogSource = attachedCatalog != null && attachedCatalog.ownsRenderSource(state.source)
                        ? attachedCatalog : null;
                if (staged != null && staged.catalog != catalogSource
                        || surfaceGrants != null && attachedCatalog != null && catalogSource == null)
                    return TreeUpdate.UNCHANGED;
                if (state.source != null) {
                    var observed = completed.context.props().values() instanceof UiScriptDataStore.Snapshot snapshot ? snapshot : null;
                    if (!state.source.acceptsMountedPublication(observed, result.success() ? result.dependencies() : null)) {
                        // Reject before tree mutation. The existing finally block sends the negative owner ACK.
                        if (completed.signature == state.requestedSignature) {
                            state.requestedModule = null;
                            state.trackedRequestedContext = null;
                        }
                        return TreeUpdate.UNCHANGED;
                    }
                }
                if (!result.success()) {
                    FRAME_STATS.failedRenders++;
                    if (result.error() != null && result.error().cause() instanceof UiScriptMemoryAdmission.Denied) {
                        state.noteMemoryDenial(module, System.nanoTime());
                        if (state.memoryDenials == 1) {
                            DebugLog.errorOnce("ui-memory-admission:" + runtimeLabel(handle, key),
                                    "[UI Scripts] Memory admission deferred %s: %s",
                                    runtimeLabel(handle, key), result.error().message(), result.error().cause());
                        }
                        return TreeUpdate.UNCHANGED;
                    }
                    state.clearMemoryRetry();
                    if (completed.window != null && state.virtualBinding.reject(completed.window)) state.virtualWindow = null;
                    reportTreeError(state, handle, result.error());
                    if (UiRuntimeValidation.enabled()) {
                        UiScriptRuntimeError error = result.error();
                        String phase = error != null && !error.phase().isBlank() ? error.phase() : "render";
                        String message = error != null && !error.message().isBlank() ? error.message() : "unknown script error";
                        Throwable cause = error != null ? error.cause() : null;
                        throw new IllegalStateException(
                                "UI script " + phase + " failed for " + runtimeLabel(handle, key) + ": " + message,
                                cause
                        );
                    }
                    // Don't retry a broken module every frame; keep the last successful tree.
                    state.failedSignature = completed.signature;
                    state.failedModule = completed.module;
                    state.failedWindow = completed.window;
                    if (completed.tracked) state.trackedFailedContext = completed.context;
                } else {
                    state.clearMemoryRetry();
                    try {
                        // A virtual ticket guards a complete detached document. Only the exact
                        // owner-captured source set may authorize its scalar declarations.
                        if (completed.window != null && scalarCapture == null && !state.scalarMounts.isEmpty()
                                && state.scalarMounts.stream().anyMatch(set -> set.retainsRoot(state.runtime)))
                            throw new IllegalArgumentException("Virtual scalar publication requires mounted source capture");
                        var supportedScalarPublication = completed.tracked
                                && (completed.window == null || scalarCapture != null);
                        java.util.List<UiScriptScalarMount> scalars;
                        if (scalarCapture != null) {
                            scalars = UiScriptScalarMount.prepareAuthorizedDocument(state.scalarMounts, state.runtime,
                                    result, supportedScalarPublication, scalarCapture.authorize(result.publication()));
                        } else {
                            var retainedSets = state.scalarMounts.isEmpty() ? state.scalarMounts
                                    : state.scalarMounts.stream().filter(set -> set.retainsRoot(state.runtime)).toList();
                            if (retainedSets.size() > 1)
                                throw new IllegalArgumentException("Remove mounted scalar sets before switching source mode");
                            var scalar = UiScriptScalarMount.prepare(retainedSets.isEmpty() ? null : retainedSets.getFirst(),
                                    state.runtime, state.source, result, supportedScalarPublication);
                            if (scalar != null && scalar.pending()
                                    && !scalar.authorizePendingSnapshot(completed.context.props().values()
                                            instanceof UiScriptDataStore.Snapshot observed ? observed : null)) {
                                state.requestedModule = null;
                                state.trackedRequestedContext = null;
                                return TreeUpdate.UNCHANGED;
                            }
                            scalars = scalar == null ? java.util.List.of() : java.util.List.of(scalar);
                        }
                        if (surfaceGrants != null && result.publication() == null)
                            throw new IllegalArgumentException("Surface projection requires an exact lane publication");
                        var surface = surfaceGrants == null ? null : staged == null
                                ? new SurfaceCandidate(surfaceGrants, result.publication(),
                                        UiScriptSurfaceTree.prepare(state.runtime.assets(), result.root(), surfaceGrants.grants(),
                                                surfaceGrants.resources()))
                                : staged.surface;
                        if (surfaceGrants != null && (surface == null || surface.grants() != surfaceGrants
                                || surface.publication() != result.publication())) return TreeUpdate.UNCHANGED;
                        var projection = surface == null ? null : surface.projection();
                        var retainedRoot = projection == null ? result.root() : projection.rootFor(result.root());
                        if (state.virtualSource != null
                                && !state.virtualSource.acceptsScalarPublication(completed.window)) {
                            state.requestedModule = null;
                            state.trackedRequestedContext = null;
                            return TreeUpdate.UNCHANGED;
                        }
                        // Capture provenance before reconciliation, which can retire the source owner.
                        boolean singletonMountedSource = completed.tracked && state.source != null
                                && state.source.mountedBinding() != null;
                        // Revalidate the exact source leases before the native transaction publishes
                        // topology, render tape, virtual index or lifecycle scopes. No refresh or JS
                        // callbacks may run while the reconciler holds provisional node fields.
                        var capture = scalarCapture;
                        var observed = completed.context.props().values() instanceof UiScriptDataStore.Snapshot snapshot
                                ? snapshot : null;
                        boolean pendingWriters = scalars.stream().anyMatch(UiScriptScalarMount::pending);
                        java.util.function.BooleanSupplier admission = () -> !state.disposed && !state.blocked
                                && completed.generation == generation && completed.bindingEpoch == state.bindingEpoch
                                && completed.module == state.requestedModule && handle.module() == module
                                && !handle.isRuntimeBlocked() && completed.window == state.virtualWindow
                                && (capture == null || capture.snapshotsStillPublished())
                                && (catalogSource == null
                                    ? state.source == null || state.source.acceptsPublishedMountedPublication(
                                            observed, result.dependencies(), pendingWriters)
                                    : state.settingControls == catalogSource && catalogSource.matches(handle, module)
                                        && catalogSource.acceptsPublishedRender(state.source, observed,
                                                result.dependencies(), pendingWriters))
                                && (state.virtualSource == null || state.virtualSource.acceptsScalarPublication(completed.window))
                                && (surface == null || ownerActive() && state.surfaceGrants == surface.grants())
                                && lanePublicationLive(state, result.publication())
                                && (staged == null || state.runtime.isTreePublicationCurrent(staged.treeRevision)
                                    && result.publication() == state.readyPublication);
                        // Validate the actual candidate storage and identities, not the old root or
                        // the authored spec alone. Check the asynchronous authority last.
                        java.util.function.Predicate<UiNode> surfaceAdmission = candidate ->
                                surface == null || state.surfaceGrants == surface.grants()
                                        && ownerActive() && projection.admits(candidate);
                        java.util.function.Predicate<UiNode> candidateAdmission = candidate ->
                                UiScriptScalarMount.candidateTargetsCurrent(state.runtime, candidate, scalars)
                                        && surfaceAdmission.test(candidate) && admission.getAsBoolean();
                        // First admission and retained-root changes can reserve and transfer
                        // their writers in the terminal native journal after lane readiness. No reservation
                        // survives the asynchronous gap. Do not silently downgrade a staged
                        // transaction to the legacy structural-first route on the second pass.
                        boolean preparedScalars = pendingWriters
                                && UiScriptScalarMount.canCommitRetainedDocument(state.runtime, result.root(),
                                        state.scalarMounts, scalars);
                        if (!preparedScalars && scalars.stream().anyMatch(UiScriptScalarMount::requiresSemanticTransfer))
                            throw new IllegalArgumentException("Semantic scalar replacement requires a retained-owner transaction");
                        boolean deferReceipts = preparedScalars || UiScriptScalarMount.canDeferDocumentReceipts(
                                state.runtime, result.root(), state.scalarMounts, scalars);
                        // A surface must never force an ACK-first flag onto writers that
                        // require structural-first mounting: a subsequent scalar denial
                        // would otherwise leave its material/tree already published.
                        if (surface != null && !deferReceipts)
                            throw new IllegalArgumentException("Surface scalar publication requires a reversible receipt transaction");
                        if (!deferReceipts && scalars.stream().anyMatch(UiScriptScalarMount::changesSemanticAddress))
                            throw new IllegalArgumentException("Semantic scalar replacement requires ACK-first publication");
                        if (staged != null && (!deferReceipts || staged.preparedScalars != preparedScalars))
                            return TreeUpdate.UNCHANGED;
                        if (staged == null && result.publication() != null && deferReceipts) {
                            long predecessor = state.runtime.treeRevision();
                            boolean[] validated = { false };
                            java.util.function.Predicate<UiNode> preflight = candidate -> {
                                validated[0] = candidateAdmission.test(candidate);
                                return false;
                            };
                            if (completed.window != null)
                                state.virtualBinding.tryPublishCandidate(completed.window, result.root(), projection, preflight, null);
                            else state.runtime.trySetTreeCandidate(retainedRoot, preflight);
                            if (state.disposed) return TreeUpdate.FAILED;
                            String error = state.runtime.diagnostics().counters().lastError();
                            if (error != null && !error.isBlank()) throw new IllegalStateException(error);
                            if (!validated[0] || !state.runtime.isTreePublicationCurrent(predecessor)) {
                                state.requestedModule = null;
                                state.trackedRequestedContext = null;
                                state.requestedScalarCapture = null;
                                return TreeUpdate.UNCHANGED;
                            }
                            state.pendingCommit = new PendingCommit(completed, predecessor, scalarCapture,
                                    preparedScalars, surface, catalogSource);
                            applied = true; // Request readiness; the final owner decision follows native commit.
                            return TreeUpdate.PENDING;
                        }
                        // Prepare the published list before the terminal commit. Empty removal-only
                        // sets must not later masquerade as live predecessor receipts.
                        var publishedScalars = preparedScalars
                                ? scalars.stream().filter(UiScriptScalarMount::hasRequestedDeclarations).toList()
                                : scalars;
                        boolean published;
                        if (preparedScalars) {
                            if (staged == null || !admission.getAsBoolean()) return TreeUpdate.UNCHANGED;
                            try (var prepared = UiScriptScalarMount.reserveDocument(state.runtime, result.publication(), scalars)) {
                                // Reservations now own destination claims. The terminal batch
                                // validates them against candidate storage; the earlier read-only
                                // candidate check was intentionally performed before reservation.
                                // The original target check cannot run against reserved
                                // slots. PreparedDocument validates those slots itself.
                                // Recheck resolved surface authority both before transfer
                                // and at its final reversible lease check.
                                java.util.function.Predicate<UiNode> beforeTransfer = candidate ->
                                        surfaceAdmission.test(candidate) && admission.getAsBoolean();
                                java.util.function.Predicate<UiNode> transfer = candidate ->
                                        prepared.commitCandidate(candidate, () -> beforeTransfer.test(candidate));
                                published = completed.window != null
                                        ? state.virtualBinding.tryPublishCandidate(completed.window, result.root(), projection,
                                                beforeTransfer, transfer)
                                        : state.runtime.trySetTreeWithPreparedScalars(retainedRoot, beforeTransfer, transfer);
                            }
                        } else {
                            published = completed.window != null
                                    ? state.virtualBinding.tryPublishCandidate(completed.window, result.root(), projection,
                                            candidateAdmission, null)
                                    : state.runtime.trySetTreeCandidate(retainedRoot, candidateAdmission);
                        }
                        if (state.disposed) return TreeUpdate.FAILED;
                        String reconcileError = state.runtime.diagnostics().counters().lastError();
                        if (reconcileError != null && !reconcileError.isBlank()) {
                            throw new IllegalStateException(reconcileError);
                        }
                        if (!published) {
                            // Transient lease denial: keep the predecessor and the staged virtual
                            // candidate. The existing negative ACK and request retry own recovery.
                            state.requestedModule = null;
                            state.trackedRequestedContext = null;
                            state.requestedScalarCapture = null;
                            return TreeUpdate.UNCHANGED;
                        }
                        // An atomic receipt transfer already consumed the predecessor claims.
                        // Do not invoke ordinary retirement on its unchanged live writers.
                        if (preparedScalars) UiScriptScalarMount.forgetTransferredDocument(state.scalarMounts);
                        else if (!state.scalarMounts.isEmpty())
                            UiScriptScalarMount.retireDocumentAfterCommit(state.scalarMounts, scalars, state.runtime, result.root());
                        state.treeSignature = completed.signature;
                        state.committedWindow = completed.window;
                        state.treeModule = completed.module;
                        state.treeReady = true;
                        FRAME_STATS.jsRenders++;
                        if (completed.tracked) {
                            state.trackedCommittedContext = completed.context;
                            state.trackedCommittedLive = completed.context == state.trackedRequestedContext
                                    ? state.trackedRequestedLive : null;
                            state.trackedDependencies = result.dependencies();
                            state.trackedFailedContext = null;
                        } else {
                            state.trackedCommittedContext = null;
                            state.trackedCommittedLive = null;
                            state.trackedDependencies = null;
                        }
                        state.failedModule = null;
                        state.failedSignature = Long.MIN_VALUE;
                        state.scalarMounts = publishedScalars;
                        state.sourceAdmissionRejected = false;
                        boolean capturedSources = scalarCapture != null && !scalarCapture.props().isEmpty();
                        // A virtual ticket is an owner capability even without mounted scalar sources.
                        // The terminal batch already validated lane readiness and source leases.
                        // Do not reopen an admitted receipt transaction on a subsequent frame.
                        state.scalarAdmissionFence = !preparedScalars && (completed.window != null || capturedSources
                                || singletonMountedSource || scalars.stream().anyMatch(UiScriptScalarMount::pending))
                                ? result.publication() : null;
                        state.appliedScalarCapture = state.scalarAdmissionFence == null ? null : scalarCapture;
                        if (state.scalarAdmissionFence == null) state.clearScalarRetry();
                        state.appliedSurfaceRevision = surfaceGrants == null ? 0L : surfaceGrants.revision();
                        state.appliedTreeRevision = state.runtime.treeRevision();
                        state.appliedPublication = result.publication();
                        applied = true;
                        return TreeUpdate.REBUILT;
                    } catch (RuntimeException error) {
                        FailureBoundary.requireRecoverable(error);
                        if (state.disposed) return TreeUpdate.FAILED;
                        FRAME_STATS.failedRenders++;
                        if (error instanceof UiMountedState.InitialScalarOutputRejected
                                || error instanceof UiMountedState.ScalarCapacityDeferred) {
                            // The source may have acknowledged its staged index already. A temporary
                            // scalar denial must not cancel that candidate and strand its revision.
                            state.deferScalarRetry(module, System.nanoTime());
                            reportTreeError(state, handle, new UiScriptRuntimeError(
                                    module.getId(), "reconcile", error.getMessage(), error));
                            if (UiRuntimeValidation.enabled()) throw error;
                            return TreeUpdate.UNCHANGED;
                        }
                        if (completed.window != null && state.virtualBinding.reject(completed.window)) state.virtualWindow = null;
                        reportTreeError(state, handle, new UiScriptRuntimeError(
                                module.getId(), "reconcile", error.getMessage(), error));
                        if (UiRuntimeValidation.enabled()) throw error;
                        state.failedSignature = completed.signature;
                        state.failedModule = completed.module;
                        state.failedWindow = completed.window;
                        if (completed.tracked) state.trackedFailedContext = completed.context;
                    }
                }
            }
            return TreeUpdate.UNCHANGED;
        } finally {
            if (staged != null) {
                // Readiness never promotes the lane candidate. The terminal owner pass must
                // send its actual commit/veto; a rejected candidate retains the old live ACK.
                try {
                    if (!applied && !state.disposed && completed.generation == generation
                            && completed.bindingEpoch == state.bindingEpoch) {
                        if (!state.runtime.isTreePublicationCurrent(staged.treeRevision)) state.invalidateBinding();
                        else if (state.appliedPublication != null
                                && state.appliedPublication == state.currentAcknowledgement()
                                && laneAcknowledgementLive(state, state.appliedPublication)) {
                            // Discard only the attempted evaluation. The predecessor's action,
                            // source and animation capabilities remain bound to its live ACK.
                            state.mailbox.set(null);
                            state.requestedModule = null;
                            state.trackedRequestedContext = null;
                            state.requestedScalarCapture = null;
                        } else state.retryUnacknowledgedPublication();
                    }
                } finally {
                    if (state.ownerDecisionFailureEpoch == completed.bindingEpoch)
                        state.ownerDecisionFailureEpoch = Long.MIN_VALUE;
                    // A failed/revoked readiness may have already rejected the pending result
                    // on its lane. Otherwise the exact pending result needs its final decision.
                    // Install the scheduling fence before removing the staged owner payload.
                    boolean finish = !state.disposed && lanePublicationLive(state, completed.result.publication());
                    if (finish) {
                        state.awaitingOwner = true;
                        state.ownerDecision.set(new OwnerDecision(completed.generation, completed.bindingEpoch,
                                applied ? state.appliedTreeRevision : Long.MIN_VALUE, completed.result, applied, false));
                    }
                    state.pendingCommit = null;
                    if (finish) schedule(state);
                }
            } else if (completed != null && completed.result.publication() != null && !state.disposed) {
                var pending = state.pendingCommit;
                long revision = pending == null ? state.appliedTreeRevision : pending.treeRevision;
                state.ownerDecision.set(new OwnerDecision(completed.generation, completed.bindingEpoch,
                        applied ? revision : Long.MIN_VALUE, completed.result, applied, pending != null));
                schedule(state);
            }
        }
    }

    private void acknowledgeSource(State state, UiScriptDataStore.Snapshot observed,
                                   java.util.List<UiScriptDependencies.Dependency> dependencies) {
        try {
            var readSet = UiScriptDependencies.fieldReadSet(observed.schema(), dependencies);
            if (state.sourceSubscription == null) {
                state.sourceSubscription = state.source.subscribeRuntime(ownerScope, observed, readSet.fields);
            } else {
                state.sourceSubscription.replace(observed, readSet.fields);
            }
            state.sourceReadSet = readSet;
            // A value-equivalent update can advance field revisions without a new JS render.
            state.sourceAcknowledgedSnapshot = observed;
            state.sourceAcknowledgedPublication = state.appliedPublication;
        } catch (RuntimeException failure) {
            // The retained tree may already be committed. Lose only the subscription shortcut,
            // not the publication acknowledgement or the exact dependency comparison.
            state.releaseSourceSubscription();
            DebugLog.errorOnce("ui-source-subscription:" + state.source.getClass().getName(),
                    "[UI Scripts] Source subscription failed: %s", failure.getMessage(), failure);
        }
    }

    private TreeUpdate ensureTree(State state,
                                  UiScriptModuleHandle handle,
                                  UiScriptModule module,
                                  String key,
                                  long treeSignature,
                                  float scriptWidth,
                                  float scriptHeight,
                                  PropsFactory propsFactory) {
        if (state.scalarCollectionSource != null)
            throw new IllegalArgumentException("Reset before leaving the declared virtual collection");
        if (state.surfaceGrants != null)
            throw new IllegalArgumentException("Surface document requires a tracked bake");
        state.blocked = false;
        state.bindScalarSources(java.util.List.of());
        state.bindVirtual(null, 0.0f);
        state.bindSource(null);
        TreeUpdate accepted = acceptCompleted(state, handle, module, key);
        if (state.disposed) return TreeUpdate.FAILED;
        if (accepted == TreeUpdate.REBUILT) return accepted;
        if (state.pendingCommit != null) return TreeUpdate.PENDING;
        if (state.treeReady && !state.sourceAdmissionRejected
                && state.treeSignature == treeSignature && state.treeModule == module) {
            return TreeUpdate.UNCHANGED;
        }
        if (state.memoryRetryDeferred(module, System.nanoTime())) {
            return state.treeReady ? TreeUpdate.PENDING : TreeUpdate.FAILED;
        }
        if (!state.requestMatches(generation, module, treeSignature)
                && !(state.failedSignature == treeSignature && state.failedModule == module)) {
            // Factories read live Minecraft state. Snapshot on the owning thread, before dispatch.
            try {
                long snapshotStarted = System.nanoTime();
                Map<String, Object> props = UiScriptSnapshot.capture(propsFactory.create());
                FRAME_STATS.snapshotNanos += System.nanoTime() - snapshotStarted;
                long now = Util.getMillis();
                double delta = lastFrameMs > 0L ? Math.max(0.0, (now - lastFrameMs) / 1000.0) : 0.0;
                lastFrameMs = now;
                RenderRequest request = new RenderRequest(
                        generation, state.bindingEpoch, module, treeSignature,
                        new UiScriptRenderContext(frame++, now / 1000.0, delta,
                                scriptWidth, scriptHeight, UiProps.fromDetachedSnapshot(props)), System.nanoTime(), false, null);
                state.requestedSignature = treeSignature;
                state.requestedTracked = false;
                state.requestedModule = module;
                state.requestedGeneration = generation;
                if (state.mailbox.getAndSet(request) != null) FRAME_STATS.asyncCoalesced++;
                schedule(state);
            } catch (RuntimeException error) {
                FRAME_STATS.failedRenders++;
                UiScriptRuntimeError runtimeError = new UiScriptRuntimeError(
                        module.getId(), "snapshot", error.getMessage(), error);
                reportTreeError(state, handle, runtimeError);
                if (UiRuntimeValidation.enabled()) throw error;
                state.failedSignature = treeSignature;
                state.failedModule = module;
            }
        }
        if (state.mailbox.get() != null) schedule(state); // retry after queue saturation
        // An old tree is still useful until the new one has been successfully committed.
        return state.treeReady ? TreeUpdate.PENDING : TreeUpdate.FAILED;
    }

    private void reportTreeError(State state, UiScriptModuleHandle handle, UiScriptRuntimeError error) {
        if (!state.treeReady) {
            // No usable tree: preserve the existing failure-isolation behaviour.
            reporter.reportRuntimeError(handle, error);
            return;
        }
        // A failed speculative rebuild must not disable an already-working HUD.
        // Log it once and retain its working tree until the script changes again.
        String id = runtimeLabel(handle, "async");
        String phase = error != null ? error.phase() : "render";
        String message = error != null ? error.message() : "unknown";
        DebugLog.errorOnce("ui-async-last-good:" + id + ":" + phase + ":" + message,
                "[UI Scripts] %s %s failed, retained the last successful UI: %s",
                id, phase, message, error != null ? error.cause() : null);
    }

    public enum SettingEditStatus {
        PENDING, DELIVERED, NO_COMMAND, BUSY, BACKPRESSURE, STALE, UNAVAILABLE, FAILED, RETIRED
    }

    public record SettingEditSubmission(SettingEditStatus status, SettingEditTicket ticket) { }
    public record SettingEditReceipt(SettingEditStatus status, UiSettingEditCommand.Reply reply) { }

    /** Owner-only ticket. The worker receives only its detached request and completion slot. */
    public static final class SettingEditTicket {
        private final Object runtimeIdentity;
        private PendingSettingEdit pending;
        private boolean delivering;
        private SettingEditReceipt receipt = new SettingEditReceipt(SettingEditStatus.PENDING, null);

        private SettingEditTicket(Object runtimeIdentity, PendingSettingEdit pending) {
            this.runtimeIdentity = runtimeIdentity;
            this.pending = pending;
        }
    }

    /**
     * Submit one explicit setting callback for the committed module and mounted registration.
     * A state admits one request until its owner receipt is consumed; no visual coalescing or
     * automatic retry. Authoritative correlation and value fields replace same-named caller
     * props and originate from one admitted read, not an earlier visual snapshot.
     */
    public SettingEditSubmission submitSettingEdit(String key, UiScriptModuleHandle handle, UiNode origin,
            String action, UiSettingBinding<?> binding, UiScriptRenderContext event) {
        requireDocumentThread();
        State state = states.get(key != null && !key.isEmpty() ? key : "default");
        if (state == null || state.disposed || !ownerActive()) return rejectedEdit(SettingEditStatus.RETIRED);
        if (state.pendingSettingEdit != null) return rejectedEdit(SettingEditStatus.BUSY);
        if (handle == null || origin == null || binding == null || event == null
                || action == null || !action.startsWith("@mounted.")) return rejectedEdit(SettingEditStatus.UNAVAILABLE);
        UiScriptModule module = handle.module();
        var publication = state.appliedPublication;
        long epoch = state.bindingEpoch;
        long documentGeneration = generation;
        if (!editPublicationCurrent(state, handle, module, publication)) return rejectedEdit(SettingEditStatus.STALE);
        var capture = state.runtime.actions().capture(action, origin);
        if (capture == null) return rejectedEdit(SettingEditStatus.STALE);
        var view = binding.readScriptCommands(false);
        if (view == null || !view.value().writable() || view.acceptedThrough() == Long.MAX_VALUE) {
            return rejectedEdit(SettingEditStatus.UNAVAILABLE);
        }
        UiScriptRenderContext detached;
        try {
            var props = new LinkedHashMap<String, Object>(event.props().values());
            props.put("bindingId", view.bindingId());
            props.put("sequence", view.acceptedThrough() + 1L);
            props.put("revision", view.value().revision());
            props.put("editId", view.editId());
            props.put("committed", view.value().committed());
            props.put("display", view.value().display());
            props.put("editing", view.value().editing());
            props.put("writable", view.value().writable());
            detached = new UiScriptRenderContext(event.frame(), event.time(), event.delta(),
                    event.width(), event.height(), UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(props)));
        } catch (RuntimeException failure) {
            FailureBoundary.requireRecoverable(failure);
            return rejectedEdit(SettingEditStatus.FAILED);
        }
        if (state.pendingSettingEdit != null) return rejectedEdit(SettingEditStatus.BUSY);
        if (generation != documentGeneration || state.bindingEpoch != epoch
                || !editPublicationCurrent(state, handle, module, publication)
                || !state.runtime.actions().isCurrent(capture, origin)) return rejectedEdit(SettingEditStatus.STALE);
        var request = new SettingEditRequest(documentGeneration, epoch, module, module.sources().generation(),
                publication, view.bindingId(), view.acceptedThrough() + 1L, view.value().revision(), view.editId(), detached);
        var completion = new AtomicReference<SettingEditCompletion>();
        var ticket = new SettingEditTicket(editTicketIdentity,
                new PendingSettingEdit(state, handle, origin, capture, binding, request, completion));
        state.pendingSettingEdit = ticket;
        state.settingEditInFlight = true;
        if (!UiScriptWorkerPool.submit(workerLane, state.tasks, task -> evaluateSettingEdit(state, request, completion, task))) {
            state.pendingSettingEdit = null;
            state.settingEditInFlight = false;
            if (state.ownerDecision.get() != null || state.mailbox.get() != null) schedule(state);
            return rejectedEdit(SettingEditStatus.BACKPRESSURE);
        }
        return new SettingEditSubmission(SettingEditStatus.PENDING, ticket);
    }

    private static SettingEditSubmission rejectedEdit(SettingEditStatus status) {
        return new SettingEditSubmission(status, null);
    }

    private static boolean editPublicationCurrent(State state, UiScriptModuleHandle handle, UiScriptModule module,
            UiScriptRenderResult.Publication publication) {
        if (state.scalarAdmissionFence != null || state.sourceAdmissionRejected || state.scalarRetryFailures != 0
                || !acknowledgedPublicationCurrent(state, handle, module, publication))
            return false;
        // A lane ACK confirms the detached tree, not the native scalar transaction.
        // Rejected batches keep predecessor writers but cannot authorize new interaction.
        for (var set : state.scalarMounts) {
            if (!set.settled()) return false;
        }
        return true;
    }

    private static boolean lanePublicationLive(State state, UiScriptRenderResult.Publication publication) {
        var instance = state.workerInstance;
        return instance != null && instance.ownsPublication(publication);
    }

    private static boolean laneAcknowledgementLive(State state, UiScriptRenderResult.Publication publication) {
        var instance = state.workerInstance;
        return instance != null && instance.ownsAcknowledgedPublication(publication);
    }

    /** Owner-side recovery. An ACK failure is not a source rebind or a native tree replacement.
     * Keep the committed window, source subscription and live writer receipts when the native
     * revision still matches. A new lane publication must authorize interaction again.
     */
    private static void reconcilePublicationFence(State state, UiScriptModule module) {
        // A staged candidate owns its readiness/final-decision recovery, not the general ACK fence.
        if (state.pendingCommit != null) return;
        // Read the release of awaitingOwner before reading the lane's failure marker.
        boolean awaiting = state.awaitingOwner;
        long failureEpoch = awaiting ? Long.MIN_VALUE : state.ownerDecisionFailureEpoch;
        boolean laneFailed = failureEpoch != Long.MIN_VALUE && failureEpoch == state.bindingEpoch;
        // A failure from a revoked binding must not invalidate its successor. While any
        // failure is pending the lane remains blocked, so no newer failure can be lost here.
        if (failureEpoch != Long.MIN_VALUE && !laneFailed)
            state.ownerDecisionFailureEpoch = Long.MIN_VALUE;
        if (!laneFailed && !(state.treeReady && state.treeModule != null
                && appliedPublicationStale(state, awaiting))) return;
        if (!awaiting && state.treeReady && state.treeModule == module
                && state.appliedPublication != null && state.runtime.isTreePublicationCurrent(state.appliedTreeRevision)) {
            state.retryUnacknowledgedPublication();
        } else {
            state.invalidateBinding();
        }
        if (laneFailed) state.ownerDecisionFailureEpoch = Long.MIN_VALUE;
    }

    /** Owner-only baseline check. An outstanding lane ACK is not itself a failure, but
     * a superseded native tree must never authorize the previous publication.
     */
    private static boolean appliedPublicationStale(State state) {
        return appliedPublicationStale(state, state.awaitingOwner);
    }

    private static boolean appliedPublicationStale(State state, boolean awaiting) {
        return state.appliedPublication != null
                && (!state.runtime.isTreePublicationCurrent(state.appliedTreeRevision)
                    || !awaiting && (state.appliedPublication != state.currentAcknowledgement()
                        || !laneAcknowledgementLive(state, state.appliedPublication)));
    }

    private static boolean acknowledgedPublicationCurrent(State state, UiScriptModuleHandle handle, UiScriptModule module,
            UiScriptRenderResult.Publication publication) {
        return !state.disposed && !state.blocked && state.treeReady && !state.awaitingOwner
                && state.pendingCommit == null
                && module != null && handle.module() == module && !handle.isRuntimeBlocked()
                && state.treeModule == module && publication != null && publication.revision() > 0
                && state.runtime.isTreePublicationCurrent(state.appliedTreeRevision)
                && publication == state.appliedPublication && publication == state.currentAcknowledgement()
                && laneAcknowledgementLive(state, publication);
    }

    private void evaluateSettingEdit(State state, SettingEditRequest request,
            AtomicReference<SettingEditCompletion> completion, TaskScope.Task task) {
        SettingEditCompletion result = new SettingEditCompletion(SettingEditStatus.STALE, null);
        try {
            var instance = state.workerInstance;
            if (task.isCurrent() && !state.disposed && generation == request.generation
                    && state.bindingEpoch == request.bindingEpoch && !state.awaitingOwner
                    && state.pendingCommit == null
                    && request.publication == state.currentAcknowledgement()
                    && request.sourceGeneration == request.module.sources().generation()
                    && instance != null && instance.ownsAcknowledgedPublication(request.publication)) {
                var command = instance.settingEditForOwner(request.module, request.context,
                        request.publication.revision());
                result = command == null ? new SettingEditCompletion(SettingEditStatus.NO_COMMAND, null)
                        : new SettingEditCompletion(SettingEditStatus.DELIVERED, command);
            }
        } catch (RuntimeException failure) {
            result = new SettingEditCompletion(SettingEditStatus.FAILED, null);
            DebugLog.error("[UI Scripts] Setting edit callback failed", failure);
        } catch (Error failure) {
            task.tryCommit(() -> completion.set(new SettingEditCompletion(SettingEditStatus.FAILED, null)));
            throw failure;
        }
        SettingEditCompletion detached = result;
        task.tryCommit(() -> completion.set(detached));
    }

    /** Poll on the document owner. Repeated polls return the same receipt and never redispatch. */
    public SettingEditReceipt pollSettingEdit(SettingEditTicket ticket) {
        requireDocumentThread();
        if (ticket == null || ticket.runtimeIdentity != editTicketIdentity) {
            throw new IllegalArgumentException("Foreign setting edit ticket");
        }
        PendingSettingEdit pending = ticket.pending;
        if (pending == null || ticket.delivering) return ticket.receipt;
        State state = pending.state;
        SettingEditRequest request = pending.request;
        if (state.disposed || !ownerActive() || generation != request.generation) {
            return finishSettingEdit(ticket, SettingEditStatus.RETIRED, null);
        }
        if (!currentSettingEdit(pending)) return finishSettingEdit(ticket, SettingEditStatus.STALE, null);
        SettingEditCompletion completion = pending.completion.get();
        if (completion == null) return ticket.receipt;
        if (completion.status != SettingEditStatus.DELIVERED) return finishSettingEdit(ticket, completion.status, null);
        ticket.delivering = true;
        try {
            var view = pending.binding.readCommands();
            if (view == null || !view.value().writable()) return finishSettingEdit(ticket, SettingEditStatus.UNAVAILABLE, null);
            var command = completion.command;
            if (view.bindingId() != request.bindingId || view.acceptedThrough() != request.sequence - 1L
                    || view.editId() != request.editId || view.value().revision() != request.revision
                    || !matchesSettingEdit(request, command) || !currentSettingEdit(pending)) {
                return finishSettingEdit(ticket, SettingEditStatus.STALE, null);
            }
            var reply = pending.binding.dispatchMountedCommand(state.runtime.actions(), pending.capture, pending.origin, command);
            if (state.disposed || !ownerActive()) return finishSettingEdit(ticket, SettingEditStatus.RETIRED, null);
            if (reply == null) {
                abandonUncertainEdit(pending);
                return finishSettingEdit(ticket, SettingEditStatus.FAILED, null);
            }
            return finishSettingEdit(ticket, SettingEditStatus.DELIVERED, reply);
        } catch (RuntimeException failure) {
            FailureBoundary.requireRecoverable(failure);
            abandonUncertainEdit(pending);
            DebugLog.error("[UI Scripts] Setting edit owner delivery failed", failure);
            return finishSettingEdit(ticket, SettingEditStatus.FAILED, null);
        } finally {
            ticket.delivering = false;
        }
    }

    private boolean currentSettingEdit(PendingSettingEdit pending) {
        var request = pending.request;
        var state = pending.state;
        return generation == request.generation && state.bindingEpoch == request.bindingEpoch
                && request.sourceGeneration == request.module.sources().generation()
                && editPublicationCurrent(state, pending.handle, request.module, request.publication)
                && state.runtime.actions().isCurrent(pending.capture, pending.origin);
    }

    private static boolean matchesSettingEdit(SettingEditRequest request, UiSettingEditCommand command) {
        if (command == null || command.bindingId() != request.bindingId || command.sequence() != request.sequence) return false;
        return switch (command) {
            case UiSettingEditCommand.Begin begin -> begin.expectedRevision() == request.revision;
            case UiSettingEditCommand.Apply apply -> request.editId == 0L && apply.expectedRevision() == request.revision;
            case UiSettingEditCommand.Preview preview -> request.editId > 0 && preview.editId() == request.editId;
            case UiSettingEditCommand.Commit commit -> request.editId > 0 && commit.editId() == request.editId;
            case UiSettingEditCommand.Cancel cancel -> request.editId > 0 && cancel.editId() == request.editId;
        };
    }

    private static void abandonUncertainEdit(PendingSettingEdit pending) {
        var request = pending.request;
        pending.binding.abandonCommands(request.sequence, request.editId);
        pending.binding.abandonCommands(request.sequence, request.sequence);
    }

    private SettingEditReceipt finishSettingEdit(SettingEditTicket ticket, SettingEditStatus status,
            UiSettingEditCommand.Reply reply) {
        PendingSettingEdit pending = ticket.pending;
        if (pending == null) return ticket.receipt;
        if (status != SettingEditStatus.DELIVERED && status != SettingEditStatus.NO_COMMAND) {
            pending.binding.abandonCommands(pending.request.sequence - 1L, pending.request.editId);
        }
        ticket.receipt = new SettingEditReceipt(status, reply);
        ticket.pending = null;
        State state = pending.state;
        if (state.pendingSettingEdit == ticket) {
            state.pendingSettingEdit = null;
            state.settingEditInFlight = false;
            if (!state.disposed && (state.ownerDecision.get() != null || state.mailbox.get() != null)) schedule(state);
        }
        return ticket.receipt;
    }

    private record SettingEditRequest(long generation, long bindingEpoch, UiScriptModule module, long sourceGeneration,
            UiScriptRenderResult.Publication publication, long bindingId, long sequence, long revision,
            long editId, UiScriptRenderContext context) { }
    private record SettingEditCompletion(SettingEditStatus status, UiSettingEditCommand command) { }
    private record PendingSettingEdit(State state, UiScriptModuleHandle handle, UiNode origin,
            UiActionRegistry.CapturedAction capture, UiSettingBinding<?> binding, SettingEditRequest request,
            AtomicReference<SettingEditCompletion> completion) { }

    private void schedule(State state) {
        if (state.disposed || state.workerBlocked() && state.ownerDecision.get() == null) return;
        if (!state.scheduled.compareAndSet(false, true)) return;
        boolean accepted = state.ownerDecision.get() != null
                ? UiScriptWorkerPool.submitOwnerDecision(workerLane, state.tasks, task -> evaluate(state, task))
                : UiScriptWorkerPool.submit(workerLane, state.tasks, task -> evaluate(state, task));
        if (!accepted) {
            ASYNC_REJECTED.incrementAndGet();
            state.scheduled.set(false);
            // The decision is non-replaceable. Retry on lane drain even if the document stops pumping.
            if (!state.disposed && state.ownerDecision.get() != null) {
                UiScriptWorkerPool.requestOwnerDecisionRetry(workerLane);
            }
        }
    }

    private void evaluate(State state, TaskScope.Task task) {
        try {
            OwnerDecision decision = state.ownerDecision.getAndSet(null);
            if (decision != null) {
                resolveOwnerDecision(state, decision);
                // Yield the lane after ACK; a new visual evaluation takes its own FIFO turn.
                return;
            }
            if (state.workerBlocked()) return;
            RenderRequest request = state.mailbox.getAndSet(null);
            if (request == null) {
                exchangeAnimation(state);
                return;
            }
            if (state.disposed || request.generation != generation
                    || request.bindingEpoch != state.bindingEpoch) return;
            long start = System.nanoTime();
            long queueWaitNanos = Math.max(0L, start - request.enqueuedNanos);
            try {
                if (state.workerInstance == null) {
                    state.workerInstance = UiScriptWorkerPool.openInstance(workerLane, () -> !state.disposed,
                            () -> {
                                if (state.ownerDecision.get() != null) schedule(state);
                            });
                }
                state.workerThread = Thread.currentThread();
                UiScriptRenderResult result = state.workerInstance.renderForOwner(request.module, request.context, request.tracked);
                boolean pending = result.publication() != null;
                boolean delivered = false;
                if (pending) {
                    state.decodedPublication = result.publication();
                    state.awaitingOwner = true;
                }
                try {
                    if (request.generation == generation && request.bindingEpoch == state.bindingEpoch) {
                        Completed completion = new Completed(request.generation, request.bindingEpoch, request.module,
                                request.signature, result, request.context, request.tracked, request.window,
                                queueWaitNanos, System.nanoTime() - start);
                        delivered = task.tryCommit(() -> state.completed.set(completion));
                        // Binding invalidation may race with publication. Reclaim only a result
                        // the UI owner has not taken; a taken result receives its own decision.
                        if (delivered && request.bindingEpoch != state.bindingEpoch
                                && state.completed.compareAndSet(completion, null)) delivered = false;
                    }
                } finally {
                    if (pending && !delivered) {
                        resolveOwnerDecision(state, new OwnerDecision(request.generation, request.bindingEpoch,
                                Long.MIN_VALUE, result, false, false));
                    }
                }
            } catch (Throwable error) {
                if (request.generation == generation && request.bindingEpoch == state.bindingEpoch) {
                    task.tryCommit(() -> state.completed.set(new Completed(request.generation, request.bindingEpoch, request.module, request.signature,
                            UiScriptRenderResult.failed(new UiScriptRuntimeError(
                                    request.module.getId(), "render", error.getMessage(), error)),
                            request.context, request.tracked, request.window, queueWaitNanos, System.nanoTime() - start)));
                }
            }
        } finally {
            state.scheduled.set(false);
            if (state.ownerDecision.get() != null
                    || !state.workerBlocked()
                    && (state.mailbox.get() != null || state.animationRequested.get())) schedule(state);
        }
    }

    /** Coalesced owner request. A native response is consumed only on this script lane. */
    private void exchangeAnimation(State state) {
        // A temporary publication fence must not consume the coalesced request.
        if (state.workerBlocked() || !state.animationRequested.getAndSet(false)) return;
        var lane = state.animationLane;
        var instance = state.workerInstance;
        if (lane == null || lane.endpoint.isClosed() || state.disposed || instance == null
                || lane.publication != state.currentAcknowledgement()
                || !instance.ownsAcknowledgedPublication(lane.publication)
                || !state.runtime.isTreePublicationCurrent(lane.treeRevision)
                || state.animationLane != lane || state.workerInstance != instance) return;
        try {
            instance.exchangeAnimations(lane.module, lane.publication, lane.endpoint);
        } catch (RuntimeException | Error failure) {
            lane.endpoint.fail();
            FailureBoundary.requireRecoverable(failure);
            DebugLog.errorOnce("ui-animation-lane:" + lane.module.id(),
                    "[UI Scripts] Animation lane exchange failed: %s", failure.getMessage(), failure);
            if (failure instanceof Error fatal) throw fatal;
        }
    }

    /** The owner may revoke a queued decision without entering V8 or waiting for the lane. */
    private boolean decisionEpochCurrent(State state, OwnerDecision decision) {
        return !state.disposed && generation == decision.generation && state.bindingEpoch == decision.bindingEpoch;
    }

    /** A native replacement or teardown can revoke the decision without a cached-runtime pump. */
    private boolean decisionCurrent(State state, OwnerDecision decision) {
        return decisionEpochCurrent(state, decision)
                && (!decision.applied || state.runtime.isTreePublicationCurrent(decision.treeRevision));
    }

    /** Resolves the exact result on its lane. A revoked decision must still release the decoder's
     * pending result, but it cannot promote a candidate or authorize a new owner publication.
     * If revocation races with positive completion, the promoted instance is no longer reusable.
     */
    private void resolveOwnerDecision(State state, OwnerDecision decision) {
        try {
            boolean applied = decision.applied && decisionCurrent(state, decision);
            var instance = state.workerInstance;
            if (decision.prepareOnly) {
                state.readyPublication = null;
                // No graph promotion, callback authority change or codec reset on readiness.
                // If readiness was revoked, reject now even if the owner never pumps again.
                if (applied && instance.prepareOwnerRender(decision.result) && decisionCurrent(state, decision)) {
                    state.readyPublication = decision.result.publication();
                } else {
                    instance.completeOwnerRender(decision.result, false);
                }
                return;
            }
            state.readyPublication = null;
            boolean acknowledged = instance.completeOwnerRender(decision.result, applied);
            if (applied) {
                if (!acknowledged) throw new IllegalStateException("Applied UI publication was not acknowledged");
                if (!decisionCurrent(state, decision)) {
                    retireLaneInstance(state);
                    return;
                }
                // Publish token and epoch together. Even revocation immediately after this check
                // cannot expose an ACK to a different owner binding.
                state.acknowledgedPublication = new LaneAcknowledgement(decision.bindingEpoch,
                        decision.result.publication());
                if (!decisionCurrent(state, decision)) retireLaneInstance(state);
            }
        } catch (RuntimeException | Error failure) {
            // The codec may have committed before the failure. Do not retry an uncertain
            // ACK or reuse its instance; the last detached Java tree remains valid.
            // The epoch travels with the failure: revocation may race with this write.
            if (decisionEpochCurrent(state, decision)) state.ownerDecisionFailureEpoch = decision.bindingEpoch;
            retireLaneInstance(state);
            DebugLog.errorOnce("ui-owner-decision:" + failure.getClass().getName(),
                    "[UI Scripts] Owner decision failed; retired the script instance: %s", failure.getMessage(), failure);
            if (failure instanceof Error fatal) throw fatal;
        } finally {
            state.awaitingOwner = false;
        }
    }

    /** Revokes lane authority before closing its exact instance; called only on that lane. */
    private void retireLaneInstance(State state) {
        UiScriptEngine.Instance retired = state.workerInstance;
        state.readyPublication = null;
        state.workerInstance = null;
        state.acknowledgedPublication = null;
        if (retired != null) UiScriptWorkerPool.retireInstance(workerLane, retired);
    }

    private static void resetPatchCounters(State state) {
        state.runtime.diagnostics().counters().setPatchNanos(0L);
        state.runtime.diagnostics().counters().setPropPatchCount(0);
        state.runtime.diagnostics().counters().setBoundsPatchCount(0);
    }

    private static Map<String, ? extends Map<String, ?>> safePatches(RuntimePatchFactory patchFactory) {
        Map<String, ? extends Map<String, ?>> patches = patchFactory.create();
        return patches != null ? patches : Map.of();
    }

    private static int applyPropPatches(State state,
                                        UiScriptModuleHandle handle,
                                        String key,
                                        Map<String, ? extends Map<String, ?>> patches) {
        FRAME_STATS.propPatchPasses++;
        {
            int patched = state.runtime.patchPropsByKey(patches);
            FRAME_STATS.propPatches += patched;
            return patched;
        }
    }

    private static void applyBoundsPatches(State state,
                                           UiScriptModuleHandle handle,
                                           String key,
                                           BoundsPatchFactory boundsPatchFactory) {
        if (boundsPatchFactory == null) return;
        Map<String, UiBounds> patches = boundsPatchFactory.create();
        if (patches == null || patches.isEmpty()) return;
        FRAME_STATS.boundsPatchPasses++;
        FRAME_STATS.boundsPatches += state.runtime.patchBoundsByKey(patches);
    }

    private static void ensureLayout(State state,
                                     UiScriptModuleHandle handle,
                                     String key,
                                     TextRenderer textRenderer,
                                     float layoutX,
                                     float layoutY,
                                     float layoutW,
                                     float layoutH) {
        long fontGeneration = Fonts.generation();
        if (state.layoutReady
                && (state.virtualBinding == null || state.runtime.root() == null || !state.runtime.root().assignmentDirty())
                && state.layoutTreeRevision == state.runtime.layoutRevision()
                && state.layoutFontGeneration == fontGeneration
                && state.layoutTextRenderer == textRenderer
                && Float.floatToIntBits(state.layoutX) == Float.floatToIntBits(layoutX)
                && Float.floatToIntBits(state.layoutY) == Float.floatToIntBits(layoutY)
                && Float.floatToIntBits(state.layoutW) == Float.floatToIntBits(layoutW)
                && Float.floatToIntBits(state.layoutH) == Float.floatToIntBits(layoutH)) {
            return;
        }

        FRAME_STATS.layoutPasses++;
        state.runtime.layout(textRenderer, layoutX, layoutY, layoutW, layoutH);
        state.layoutTextRenderer = textRenderer;
        state.layoutFontGeneration = fontGeneration;
        state.layoutTreeRevision = state.runtime.layoutRevision();
        state.layoutX = layoutX;
        state.layoutY = layoutY;
        state.layoutW = layoutW;
        state.layoutH = layoutH;
        state.layoutReady = true;
    }

    public void reset() {
        requireDocumentThread();
        generation++; // invalidates in-flight results and queued work without waiting
        var retired = new ArrayList<>(states.values());
        states.clear();
        lastFrameMs = 0L;
        for (State state : retired) {
            state.disposed = true;
            state.treeReady = false;
            state.surfaceGrants = null;
            state.appliedSurfaceRevision = 0L;
            state.scalarMounts = java.util.List.of();
            state.scalarSources = java.util.List.of();
            state.scalarDefinitions = java.util.List.of();
            state.scalarRowSources = java.util.List.of();
            state.scalarCollectionSource = null;
            state.scalarDefinitionTree = Long.MIN_VALUE;
            state.scalarDefinitionWindow = null;
            state.requestedScalarCapture = null;
            state.appliedScalarCapture = null;
            state.scalarAdmissionFence = null;
            state.pendingCommit = null;
        }
        RuntimeException failure = null;
        try {
            for (State state : retired) {
                try {
                    try {
                        state.tasks.close();
                        if (state.pendingSettingEdit != null && !state.pendingSettingEdit.delivering) {
                            finishSettingEdit(state.pendingSettingEdit, SettingEditStatus.RETIRED, null);
                        }
                        state.mailbox.set(null);
                        state.completed.set(null);
                        state.ownerDecision.set(null);
                        state.releaseSourceSubscription();
                        state.source = null;
                        state.releaseVirtualBinding();
                    } finally {
                        try {
                            var catalog = state.settingControls;
                            state.settingControls = null;
                            if (catalog != null) catalog.close();
                        } finally {
                            try {
                                state.retireAnimationSession();
                            } finally {
                                state.runtime.releaseDocument();
                            }
                        }
                    }
                } catch (RuntimeException error) {
                    FailureBoundary.requireRecoverable(error);
                    if (failure == null) failure = error;
                    else if (failure != error) failure.addSuppressed(error);
                }
            }
        } finally {
            UiScriptWorkerPool.invalidate(workerLane);
        }
        if (failure != null) throw failure;
    }

    private void requireDocumentThread() {
        if (documentThread != null && documentThread != Thread.currentThread()) {
            throw new IllegalStateException("UI document owner thread required");
        }
    }

    private State state(String key) {
        requireDocumentThread();
        if (documentThread == null) documentThread = Thread.currentThread();
        String resolved = key != null && !key.isEmpty() ? key : "default";
        State existing = states.get(resolved);
        if (existing != null) return existing;
        State created = new State();
        states.put(resolved, created);
        return created;
    }

    public interface Reporter {
        Reporter NOOP = new Reporter() {
            @Override
            public void reportRuntimeError(UiScriptModuleHandle handle, UiScriptRuntimeError error) {
            }

            @Override
            public void reportRenderState(UiScriptModuleHandle handle, UiRuntime runtime, float width, float height) {
            }
        };

        void reportRuntimeError(UiScriptModuleHandle handle, UiScriptRuntimeError error);

        void reportRenderState(UiScriptModuleHandle handle, UiRuntime runtime, float width, float height);
    }

    public interface PropsFactory {
        Map<String, ?> create();

        /** True when the factory returns a new immutable snapshot on each change and otherwise
         * reuses the exact previous map instance without mutating it in place. */
        default boolean stableIdentity() {
            return false;
        }
    }

    @FunctionalInterface
    public interface VirtualProjection {
        UiScriptDataStore.Snapshot project(UiVirtualViewport.Window window);
    }

    public interface RuntimePatchFactory {
        Map<String, ? extends Map<String, ?>> create();
    }

    public interface BoundsPatchFactory {
        Map<String, UiBounds> create();
    }

    @FunctionalInterface
    public interface DynamicPatchFactory {
        void write(UiDynamicPatchBuffer patches);
    }

    public record FrameStatsSnapshot(int bakeCalls,
                                     int jsRenders,
                                     int propPatchPasses,
                                     int propPatches,
                                     int boundsPatchPasses,
                                     int boundsPatches,
                                     int layoutPasses,
                                     int blockedCalls,
                                     int failedRenders,
                                     int asyncResults,
                                     int asyncCoalesced,
                                     int asyncRejected,
                                     long snapshotNanos,
                                     long queueWaitNanos,
                                     long asyncRunNanos,
                                     int trackedComparisons,
                                     int trackedSkips,
                                     int trackedDispatches) {
    }

    private static final class FrameStats {
        private int bakeCalls;
        private int jsRenders;
        private int propPatchPasses;
        private int propPatches;
        private int boundsPatchPasses;
        private int boundsPatches;
        private int layoutPasses;
        private int blockedCalls;
        private int failedRenders;
        private int asyncResults;
        private int asyncCoalesced;
        private long snapshotNanos;
        private long queueWaitNanos;
        private long asyncRunNanos;
        private int trackedComparisons;
        private int trackedSkips;
        private int trackedDispatches;

        private void reset() {
            bakeCalls = 0;
            jsRenders = 0;
            propPatchPasses = 0;
            propPatches = 0;
            boundsPatchPasses = 0;
            boundsPatches = 0;
            layoutPasses = 0;
            blockedCalls = 0;
            failedRenders = 0;
            asyncResults = 0;
            asyncCoalesced = 0;
            snapshotNanos = 0L;
            queueWaitNanos = 0L;
            asyncRunNanos = 0L;
            trackedComparisons = 0;
            trackedSkips = 0;
            trackedDispatches = 0;
        }

        private FrameStatsSnapshot snapshot() {
            return new FrameStatsSnapshot(
                    bakeCalls,
                    jsRenders,
                    propPatchPasses,
                    propPatches,
                    boundsPatchPasses,
                    boundsPatches,
                    layoutPasses,
                    blockedCalls,
                    failedRenders,
                    asyncResults,
                    asyncCoalesced,
                    ASYNC_REJECTED.get(),
                    snapshotNanos,
                    queueWaitNanos,
                    asyncRunNanos,
                    trackedComparisons,
                    trackedSkips,
                    trackedDispatches
            );
        }
    }


    private enum TreeUpdate {
        UNCHANGED,
        REBUILT,
        PENDING,
        FAILED
    }

    private record RenderRequest(long generation, long bindingEpoch, UiScriptModule module,
                                 long signature, UiScriptRenderContext context,
                                 long enqueuedNanos, boolean tracked, UiVirtualViewport.Window window) {
    }

    private record Completed(long generation, long bindingEpoch, UiScriptModule module,
                             long signature, UiScriptRenderResult result, UiScriptRenderContext context,
                             boolean tracked, UiVirtualViewport.Window window, long queueWaitNanos, long runNanos) {
    }

    /** Owner-confined candidate and its exact mounted-source provenance. Only presence is
     * observed by the lane; no provisional native nodes or scopes survive the preflight.
     */
    private record PendingCommit(Completed completed, long treeRevision,
                                       UiScriptScalarMount.SourceCapture sourceCapture,
                                       boolean preparedScalars, SurfaceCandidate surface,
                                       UiScriptSettingControls catalog) { }

    private record SurfaceGrants(UiScriptModule module, long revision,
            Map<java.util.List<UiScriptSurfaceTree.Segment>, UiScriptSurfaceTree.Grant> grants,
            Map<UiMaterialContract.Admission<?>, UiRetainedMaterial.ResourceGrants> resources,
            Map<String, Object> metadata) { }

    private record SurfaceCandidate(SurfaceGrants grants, UiScriptRenderResult.Publication publication,
                                    UiScriptSurfaceTree.Prepared projection) { }

    private record OwnerDecision(long generation, long bindingEpoch, long treeRevision,
                                  UiScriptRenderResult result, boolean applied, boolean prepareOnly) { }
    private record LaneAcknowledgement(long bindingEpoch, UiScriptRenderResult.Publication publication) { }
    private record AnimationLane(UiScriptModule module, UiScriptRenderResult.Publication publication,
                                 long treeRevision, UiScriptAnimationSession.Endpoint endpoint) { }

    record OwnerProgress(UiScriptRenderResult.Publication decoded, UiScriptRenderResult.Publication applied,
                          UiScriptRenderResult.Publication acknowledged, boolean scalarAdmissionPending,
                         UiScriptRenderResult.Publication ready) { }

    OwnerProgress ownerProgress(String key) {
        State state = states.get(key != null && !key.isEmpty() ? key : "default");
        return state == null ? null : new OwnerProgress(state.decodedPublication, state.appliedPublication,
                 state.currentAcknowledgement(), state.scalarAdmissionFence != null, state.readyPublication);
    }

    private static final class State {
        private volatile boolean disposed;
        private volatile boolean awaitingOwner;
        // Lane writes before releasing awaitingOwner; only the document owner clears it.
        private volatile long ownerDecisionFailureEpoch = Long.MIN_VALUE;
        private volatile boolean settingEditInFlight;
        private SettingEditTicket pendingSettingEdit;
        private final AtomicReference<OwnerDecision> ownerDecision = new AtomicReference<>();
        // Only the owner accesses the payload; the lane observes presence as a scheduling fence.
        private volatile PendingCommit pendingCommit;
        // Lane-only readiness token, published before releasing awaitingOwner; not a callback ACK.
        private volatile UiScriptRenderResult.Publication readyPublication;
        private volatile UiScriptRenderResult.Publication decodedPublication;
        private volatile LaneAcknowledgement acknowledgedPublication;
        private UiScriptRenderResult.Publication appliedPublication;
        private SurfaceGrants surfaceGrants;
        // An asset-only reservation precedes any catalog, bake or initial grant publication.
        private boolean surfaceSetup;
        private long appliedSurfaceRevision;
        // A rejected captured-source lease can have zero scalar receipts to mark rejected.
        private boolean sourceAdmissionRejected;
        private long appliedTreeRevision = Long.MIN_VALUE;
        private java.util.List<UiScriptScalarMount> scalarMounts = java.util.List.of();
        private java.util.List<UiScriptScalarMount.SourceProjection> scalarSources = java.util.List.of();
        private java.util.List<UiScriptScalarMount.SourceDefinition> scalarDefinitions = java.util.List.of();
        private java.util.List<UiScriptScalarMount.VirtualRowSource> scalarRowSources = java.util.List.of();
        private UiVirtualCollectionSource scalarCollectionSource;
        private long scalarDefinitionTree = Long.MIN_VALUE;
        private UiVirtualViewport.Window scalarDefinitionWindow;
        private UiScriptScalarMount.SourceCapture requestedScalarCapture, appliedScalarCapture;
        private volatile UiScriptRenderResult.Publication scalarAdmissionFence;
        private UiScriptModule scalarRetryModule;
        private long scalarRetryStartedAt;
        private int scalarRetryFailures;
        // A running evaluation may enqueue its single successor before leaving TaskScope.execute().
        private final TaskScope tasks = new TaskScope(2, () -> !disposed);
        private volatile UiScriptEngine.Instance workerInstance;
        private volatile Thread workerThread;
        private UiScriptAnimationSession animationSession;
        private volatile AnimationLane animationLane;
        private final AtomicBoolean animationRequested = new AtomicBoolean();
        private final UiRuntime runtime = new UiRuntime();
        private UiScriptSettingControls settingControls;
        private boolean catalogSyncDeferred;
        private final UiDynamicPatchBuffer dynamicPatches = new UiDynamicPatchBuffer();
        private final AtomicReference<RenderRequest> mailbox = new AtomicReference<>();
        private final AtomicReference<Completed> completed = new AtomicReference<>();
        private final AtomicBoolean scheduled = new AtomicBoolean();
        private UiScriptModule requestedModule;
        private boolean requestedTracked;
        private UiScriptModule treeModule;
        private UiScriptModule failedModule;
        private UiScriptModule memoryDeferredModule;
        private int memoryDenials;
        private long memoryDeniedAt, memoryReleaseEpoch;
        private long requestedSignature = Long.MIN_VALUE;
        private long requestedGeneration = Long.MIN_VALUE;
        private long failedSignature = Long.MIN_VALUE;
        private long treeSignature = Long.MIN_VALUE;
        private TextRenderer layoutTextRenderer;
        private long layoutFontGeneration = Long.MIN_VALUE;
        private long layoutTreeRevision = Long.MIN_VALUE;
        private float layoutX;
        private float layoutY;
        private float layoutW;
        private float layoutH;
        private boolean treeReady;
        private long nextTrackedSerial;
        private UiScriptRenderContext trackedRequestedContext;
        private Map<String, ?> trackedRequestedLive;
        private UiScriptRenderContext trackedCommittedContext;
        private Map<String, ?> trackedCommittedLive;
        private UiScriptRenderContext trackedFailedContext;
        private java.util.List<UiScriptDependencies.Dependency> trackedDependencies;
        private boolean layoutReady;
        private UiScriptSources.ReadView source;
        private UiScriptSources.Subscription sourceSubscription;
        private UiScriptDependencies.FieldReadSet sourceReadSet;
        private UiScriptRenderResult.Publication sourceAcknowledgedPublication;
        private UiScriptDataStore.Snapshot sourceAcknowledgedSnapshot;
        private boolean sourceAvailable;
        private UiVirtualWindowBinding virtualBinding;
        private UiVirtualCollectionSource.Binding virtualSource;
        private boolean virtualSourceSuspended;
        private UiVirtualViewport.Window virtualWindow, requestedWindow, committedWindow, failedWindow;
        private boolean blocked;
        private volatile long bindingEpoch;

        private void bindVirtual(UiNode owner, float overscan) {
            if (virtualBinding != null && virtualBinding.owns(owner)) {
                virtualBinding.setOverscan(overscan);
                return;
            }
            if (owner == null && virtualBinding == null) return;
            UiVirtualWindowBinding next = owner == null ? null : new UiVirtualWindowBinding(runtime, owner, overscan);
            releaseVirtualBinding();
            invalidateBinding();
            virtualBinding = next;
            layoutReady = false;
        }

        private void sampleVirtualWindow() {
            UiVirtualViewport.Window next = virtualBinding == null ? null : virtualBinding.sample();
            if (next == virtualWindow) return;
            virtualWindow = next;
            // Do not run a queued obsolete window while the owner projects its successor.
            // A request already taken by the lane is retired at the publication boundary.
            RenderRequest queued = mailbox.get();
            if (queued != null && queued.window != next) mailbox.compareAndSet(queued, null);
        }

        private void bindVirtualSource(UiVirtualCollectionSource definition, OwnerScope owner) {
            if (virtualSource != null && virtualSource.matches(definition)) return;
            if (definition == null && virtualSource == null) return;
            releaseVirtualSource();
            invalidateBinding();
            if (definition != null) virtualSource = definition.bind(owner, virtualBinding);
        }

        private void releaseVirtualSource() {
            if (virtualSource != null) virtualSource.close();
            virtualSource = null;
            virtualSourceSuspended = false;
        }

        private void releaseVirtualBinding() {
            releaseVirtualSource();
            if (virtualBinding != null) virtualBinding.release();
            virtualBinding = null;
            virtualWindow = requestedWindow = committedWindow = failedWindow = null;
        }

        private void bindSource(UiScriptSources.ReadView next) {
            if (source == next) return;
            invalidateBinding();
            source = next;
        }

        private void suspendSource() {
            if (sourceAvailable) invalidateBinding();
        }

        private void suspendBlocked() {
            if (blocked) return;
            blocked = true;
            if (virtualSource != null) virtualSource.suspend();
            invalidateBinding();
        }

        private void retireAnimationSession() {
            var retired = animationSession;
            animationSession = null;
            animationLane = null;
            animationRequested.set(false);
            if (retired != null) retired.close();
        }

        /** A successful lane ACK does not authorize stale native grants. Retain the committed
         * tree/window and source bindings while forcing an evaluation of the current inputs.
         * Normal source/window supersession is not a resource failure and needs no backoff.
         */
        private void rejectStaleScalarAdmission() {
            sourceAdmissionRejected = true;
            scalarMounts.forEach(UiScriptScalarMount::reject);
            discardScalarEvaluation();
            clearScalarRetry();
        }

        /** Discards the failed evaluation baseline without retiring the committed tree or live writers. */
        private void discardScalarEvaluation() {
            mailbox.set(null);
            requestedModule = null;
            trackedRequestedContext = null;
            trackedRequestedLive = null;
            requestedScalarCapture = null;
            trackedCommittedContext = null;
            trackedCommittedLive = null;
            trackedDependencies = null;
            trackedFailedContext = null;
            failedModule = null;
            failedSignature = Long.MIN_VALUE;
        }

        private void deferScalarRetry(UiScriptModule module, long now) {
            discardScalarEvaluation();
            if (scalarRetryModule != module) clearScalarRetry();
            scalarRetryModule = module;
            scalarRetryStartedAt = now;
            scalarRetryFailures = Math.min(5, scalarRetryFailures + 1);
        }

        private boolean scalarRetryDeferred(UiScriptModule module, long now) {
            if (scalarRetryFailures == 0) return false;
            if (scalarRetryModule != module) {
                clearScalarRetry();
                return false;
            }
            return now - scalarRetryStartedAt < (50_000_000L << (scalarRetryFailures - 1));
        }

        private void clearScalarRetry() {
            scalarRetryModule = null;
            scalarRetryStartedAt = 0;
            scalarRetryFailures = 0;
        }

        /** Lane ACKs are capabilities of one binding epoch, not just of one native tree revision. */
        private UiScriptRenderResult.Publication currentAcknowledgement() {
            var ack = acknowledgedPublication;
            return ack != null && !disposed && ack.bindingEpoch == bindingEpoch ? ack.publication : null;
        }

        private boolean workerBlocked() {
            return awaitingOwner || ownerDecisionFailureEpoch != Long.MIN_VALUE
                    || pendingCommit != null || scalarAdmissionFence != null || settingEditInFlight;
        }

        private boolean hasDeclaredSources() {
            return !scalarRowSources.isEmpty() || !scalarDefinitions.isEmpty();
        }

        private void bindScalarSources(java.util.List<UiScriptScalarMount.SourceProjection> next) {
            if (scalarSources.equals(next)) return;
            invalidateBinding();
            scalarSources = next;
        }

        /** Retire uncertain lane authority without dropping the native source subscription.
         * Clearing the evaluation baseline forces a fresh publication even for equal inputs.
         */
        private void retryUnacknowledgedPublication() {
            retireAnimationSession();
            bindingEpoch++;
            rejectStaleScalarAdmission();
            appliedPublication = null;
            appliedTreeRevision = Long.MIN_VALUE;
            appliedScalarCapture = null;
            scalarAdmissionFence = null;
        }

        private void invalidateBinding() {
            retireAnimationSession();
            bindingEpoch++;
            sourceAvailable = false;
            releaseSourceSubscription();
            mailbox.set(null);
            requestedModule = null;
            trackedRequestedContext = null;
            trackedRequestedLive = null;
            trackedCommittedContext = null;
            trackedCommittedLive = null;
            trackedFailedContext = null;
            trackedDependencies = null;
            virtualWindow = requestedWindow = committedWindow = failedWindow = null;
            failedModule = null;
            failedSignature = Long.MIN_VALUE;
            treeModule = null;
            clearMemoryRetry();
            clearScalarRetry();
            requestedScalarCapture = null;
            appliedScalarCapture = null;
            if (scalarAdmissionFence != null) {
                scalarMounts.forEach(UiScriptScalarMount::reject);
                scalarAdmissionFence = null;
            }
        }

        private void releaseSourceSubscription() {
            if (sourceSubscription != null) sourceSubscription.close();
            sourceSubscription = null;
            sourceReadSet = null;
            sourceAcknowledgedPublication = null;
            sourceAcknowledgedSnapshot = null;
        }

        private void noteMemoryDenial(UiScriptModule module, long now) {
            if (memoryDeferredModule != module) clearMemoryRetry();
            memoryDeferredModule = module;
            memoryDenials = Math.min(6, memoryDenials + 1);
            memoryDeniedAt = now;
            memoryReleaseEpoch = UiScriptMemoryAdmission.SHARED.releaseEpoch();
            // The failed request was consumed; an unchanged signature may be submitted again.
            requestedModule = null;
            trackedRequestedContext = null;
            failedModule = null;
            failedSignature = Long.MIN_VALUE;
            trackedFailedContext = null;
        }

        private boolean memoryRetryDeferred(UiScriptModule module, long now) {
            if (memoryDeferredModule != module) {
                clearMemoryRetry();
                return false;
            }
            return memoryDenials != 0 && UiScriptMemoryAdmission.retryDeferred(now, memoryDeniedAt, memoryDenials,
                    memoryReleaseEpoch != UiScriptMemoryAdmission.SHARED.releaseEpoch());
        }

        private void clearMemoryRetry() {
            memoryDeferredModule = null;
            memoryDenials = 0;
            memoryDeniedAt = memoryReleaseEpoch = 0;
        }

        private boolean requestMatches(long generation, UiScriptModule module, long signature) {
            return !requestedTracked && requestedGeneration == generation && requestedModule == module
                    && requestedSignature == signature;
        }
    }
}
