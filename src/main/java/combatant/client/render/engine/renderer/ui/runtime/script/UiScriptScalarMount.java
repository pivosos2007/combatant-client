/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropLayoutDependency;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptScalarDeclaration.NamedDeclaration;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.Objects;

/** Owner-only admission from an actual detached script result. The cached runtime supplies the
 * applied/acknowledged publication fence; this object does not own the native writer's lifetime.
 * The owner resolves the mounted source and detached declaration set before tree reconciliation.
 */
final class UiScriptScalarMount {
    private static final int MAX_ADMISSIONS = 4096;

    /** Resolved by the trusted owner after provenance/ACK validation, never decoded from JS. */
    record Admission(String localId, UiMountedState.Binding owner, UiNode target,
                     UiScriptScalarDeclaration descriptor) {
        Admission {
            if (localId == null || localId.isBlank()) throw new IllegalArgumentException("Missing scalar declaration identity");
            Objects.requireNonNull(owner);
            Objects.requireNonNull(target);
            Objects.requireNonNull(descriptor);
        }
    }

    /** Exact owner receipt from a previously accepted batch; never a detached script value. */
    record Retained(Admission admission, UiComponentFloatBinding writer) {
        Retained {
            Objects.requireNonNull(admission);
            Objects.requireNonNull(writer);
        }
    }

    /** Authored fallback comes from the committed specification, not the current effective prop. */
    record Removal(Retained receipt, float fallback) {
        Removal {
            Objects.requireNonNull(receipt);
            if (!Float.isFinite(fallback)) throw new IllegalArgumentException("Invalid authored scalar fallback");
        }
    }

    /** Exact old receipt explicitly authorized for a same-ID, same-destination replacement. */
    record Replacement(Retained receipt) {
        Replacement { Objects.requireNonNull(receipt); }
    }

    private record DeclarationKey(UiMountedState.Binding owner, String localId) { }

    private record Live(NamedDeclaration declaration, UiComponentFloatBinding writer) { }
    private record PendingRemoval(Live live, float fallback) { }

    private final UiScriptRenderResult.Publication publication;
    private final UiMountedState.Binding mounted;
    private final String rootKey;
    private final String predecessorRootKey;
    private final List<String> componentPath;
    private final List<NamedDeclaration> requested;
    private List<PendingRemoval> removals;
    private List<Live> live;
    private enum AdmissionState { PENDING, SETTLED, REJECTED }

    private AdmissionState admissionState;
    private UiScriptDataStore.Snapshot authorizedSnapshot;

    private UiScriptScalarMount(UiScriptRenderResult.Publication publication, UiMountedState.Binding mounted,
                                String rootKey, String predecessorRootKey, List<String> componentPath,
                                List<NamedDeclaration> requested,
                                List<Live> live, List<PendingRemoval> removals) {
        this.publication = publication;
        this.mounted = mounted;
        this.rootKey = rootKey;
        this.predecessorRootKey = predecessorRootKey;
        this.componentPath = componentPath;
        this.requested = requested;
        this.live = live;
        this.removals = removals;
        admissionState = !requested.isEmpty() && sameDeclarations(requested, live)
                ? AdmissionState.SETTLED : AdmissionState.PENDING;
    }

    private static Live findLive(List<Live> live, String localId) {
        for (var entry : live) if (entry.declaration().localId().equals(localId)) return entry;
        return null;
    }

    private static boolean sameDeclarations(List<NamedDeclaration> requested, List<Live> live) {
        if (requested.size() != live.size()) return false;
        for (var declaration : requested) {
            var active = findLive(live, declaration.localId());
            if (active == null || !active.declaration().equals(declaration)) return false;
        }
        return true;
    }

    static UiScriptScalarMount prepare(UiScriptScalarMount previous, UiRuntime runtime,
                                       UiScriptSources.ReadView source, UiScriptRenderResult result,
                                       boolean supportedPublication) {
        var declarations = locateDeclarations(result.root());
        if (declarations.size() > 1)
            throw new IllegalArgumentException("Multiple scalar components require distinct tracked sources");
        var located = declarations.isEmpty() ? null : declarations.getFirst();
        var path = located != null ? located.path() : previous == null ? List.<String>of() : previous.componentPath;
        if (located == null && previous != null) {
            var authored = resolveSpecAtLeaf(result.root(), path);
            if (authored != null) path = withLeaf(path, authored.key());
        }
        if (previous != null && !leafSlot(previous.componentPath).equals(leafSlot(path))) {
            if (!previous.live.isEmpty() && previous.mounted.ownsRoot(resolveNode(runtime.root(), previous.componentPath)))
                throw new IllegalArgumentException("Live scalar declaration cannot change its component path");
            previous = null;
        }
        var requested = located == null ? List.<NamedDeclaration>of() : located.declarations();
        if (!path.isEmpty() && !retainsAncestors(runtime.root(), result.root(), path)) {
            if (located == null) return null; // Structural retirement belongs to reconciliation.
            throw new IllegalArgumentException("Scalar component requires retained keyed ancestors");
        }
        return prepareComponentSet(previous, runtime, source, result, supportedPublication, path, requested);
    }

    private record LocatedDeclaration(List<String> path, List<NamedDeclaration> declarations) { }

    /** Owner-provided provenance for the source snapshot used by the detached evaluation.
     * Paths are document-relative; neither a path nor a schema field index authorizes a source.
     */
    record SourceAuthorization(UiScriptRenderResult.Publication publication, List<String> path,
                               UiScriptSources.ReadView source, UiScriptDataStore.Snapshot observed) {
        SourceAuthorization {
            Objects.requireNonNull(publication);
            path = List.copyOf(path);
            Objects.requireNonNull(source);
            Objects.requireNonNull(observed);
        }
    }

    /** Owner-provided projection name and exact mounted source. The name is a data key,
     * not a capability; only this owner-side record authorizes the component path. */
    record SourceProjection(String prop, List<String> path, UiScriptSources.ReadView source) {
        SourceProjection {
            if (prop == null || prop.isBlank() || prop.length() > 256)
                throw new IllegalArgumentException("Invalid mounted scalar projection name");
            path = List.copyOf(path);
            for (String segment : path) {
                if (segment.isBlank()) throw new IllegalArgumentException("Scalar projection requires keyed nodes");
                UiComponentIdentity.siblingKey(segment);
            }
            Objects.requireNonNull(source);
        }
    }

    /** Trusted host declaration. The component type/local key select a logical owner
     * even if several semantic components share one primitive root. The definition
     * must be retained for the document lifetime; it is not supplied by JavaScript. */
    record SourceDefinition(String prop, List<String> path, String componentType,
                            String localKey, UiMountedState.Definition definition) {
        SourceDefinition {
            if (prop == null || prop.isBlank() || prop.length() > 256)
                throw new IllegalArgumentException("Invalid mounted scalar projection name");
            path = List.copyOf(path);
            for (String segment : path) {
                if (segment.isBlank()) throw new IllegalArgumentException("Scalar projection requires keyed nodes");
                UiComponentIdentity.siblingKey(segment);
            }
            if (componentType == null || componentType.isBlank() || localKey == null)
                throw new IllegalArgumentException("Exact scalar component identity required");
            Objects.requireNonNull(definition);
        }
    }

    /** Trusted rule for a single virtual owner. The relative path selects one keyed
     * descendant per materialized row (empty means the row root). Projection names
     * use the complete row key, not the window index or a mutable native node. */
    record VirtualRowSource(String propPrefix, String componentType, UiMountedState.Definition definition,
                            List<String> relativePath) {
        VirtualRowSource(String propPrefix, String componentType, UiMountedState.Definition definition) {
            this(propPrefix, componentType, definition, List.of());
        }

        VirtualRowSource {
            if (propPrefix == null || propPrefix.isBlank() || propPrefix.length() > 256
                    || componentType == null || componentType.isBlank())
                throw new IllegalArgumentException("Invalid virtual mounted source rule");
            Objects.requireNonNull(definition);
            relativePath = List.copyOf(relativePath);
            if (relativePath.size() > 256)
                throw new IllegalArgumentException("Virtual mounted source path too deep");
            for (String segment : relativePath) {
                if (segment.isBlank()) throw new IllegalArgumentException("Virtual mounted source requires keyed descendants");
                UiComponentIdentity.siblingKey(segment);
            }
        }
    }

    /** Reject rules that compete for a projection namespace or the same native root,
     * even if the current window has no matching rows. One source per root is admitted. */
    static void validateVirtualSourceRules(List<VirtualRowSource> rules) {
        if (rules.isEmpty() || rules.size() > MAX_ADMISSIONS)
            throw new IllegalArgumentException("Virtual mounted source rule capacity");
        var prefixes = new HashSet<String>();
        var paths = new HashSet<List<String>>();
        for (var rule : rules) {
            if (!prefixes.add(rule.propPrefix()) || !paths.add(rule.relativePath()))
                throw new IllegalArgumentException("Duplicate virtual mounted source rule");
        }
    }

    /** Expands the rules only over committed materialized rows and their exact keyed
     * relative paths. Validation of the combined set precedes any state allocation. */
    static List<SourceProjection> resolveVirtualSourceDefinitions(UiRuntime runtime, UiNode owner,
            List<SourceDefinition> fixed, List<VirtualRowSource> rules) {
        rules = List.copyOf(rules);
        validateVirtualSourceRules(rules);
        fixed = List.copyOf(fixed);
        if (!fixed.isEmpty()) validateSourceDefinitions(fixed);
        if (owner == null || owner.type() != UiNodeType.SCROLL
                || owner.state().existingVirtualViewport() == null
                || owner.state().existingVirtualViewport().generation() == 0)
            throw new IllegalArgumentException("Virtual mounted source owner required");
        var ownerPath = new ArrayList<String>();
        var root = runtime.root();
        UiNode ancestor = owner;
        while (ancestor != root) {
            if (ancestor == null || ancestor.key().isBlank() || ownerPath.size() == 256)
                throw new IllegalArgumentException("Foreign or unkeyed virtual mounted source owner");
            ownerPath.add(ancestor.key());
            ancestor = ancestor.parent();
        }
        if (root == null) throw new IllegalArgumentException("Virtual mounted source document unavailable");
        Collections.reverse(ownerPath);
        if (resolveNode(root, ownerPath) != owner)
            throw new IllegalArgumentException("Retired virtual mounted source owner");
        // Bound candidate inspections as well as successful admissions: absent optional
        // branches must not turn a large rule set into an unbounded rows × rules scan.
        int rowCount = owner.children().size();
        if ((long) rowCount * rules.size() > MAX_ADMISSIONS)
            throw new IllegalArgumentException("Virtual mounted source expansion capacity");
        for (var rule : rules) {
            if (ownerPath.size() + 1 + rule.relativePath().size() > 256)
                throw new IllegalArgumentException("Virtual mounted source document path too deep");
        }
        var rows = new ArrayList<SourceDefinition>();
        for (var row : owner.children()) {
            for (var rule : rules) {
                var target = resolveNode(row, rule.relativePath());
                if (target == null) continue; // An optional branch is not materialized in this row.
                UiComponentIdentity match = null;
                for (var identity : target.componentIdentities()) {
                    if (!identity.componentType().equals(rule.componentType())) continue;
                    if (match != null) throw new IllegalArgumentException("Ambiguous virtual mounted source identity");
                    match = identity;
                }
                if (match == null) continue;
                if (fixed.size() + rows.size() >= MAX_ADMISSIONS)
                    throw new IllegalArgumentException("Virtual mounted source capacity");
                var path = new ArrayList<>(ownerPath);
                path.add(row.key());
                path.addAll(rule.relativePath());
                rows.add(new SourceDefinition(rule.propPrefix() + row.key(), path,
                        rule.componentType(), match.localKey(), rule.definition()));
            }
        }
        // Reorder must not invalidate an otherwise identical set of source projections.
        rows.sort(java.util.Comparator.comparing(SourceDefinition::prop));
        var definitions = new ArrayList<SourceDefinition>(fixed.size() + rows.size());
        definitions.addAll(fixed);
        definitions.addAll(rows);
        return definitions.isEmpty() ? List.of() : resolveSourceDefinitions(runtime, definitions);
    }

    static void validateSourceDefinitions(List<SourceDefinition> definitions) {
        if (definitions.isEmpty() || definitions.size() > MAX_ADMISSIONS)
            throw new IllegalArgumentException("Mounted scalar definition capacity");
        var paths = new HashSet<List<String>>();
        var names = new HashSet<String>();
        for (var definition : definitions) {
            if (!paths.add(definition.path()) || !names.add(definition.prop()))
                throw new IllegalArgumentException("Duplicate mounted scalar definition");
        }
    }

    /** Resolves every address before allocating any component state. Only committed
     * logical identities are eligible. Missing paths are unmaterialized components;
     * a present but unavailable or mismatched owner withholds the whole set. */
    static List<SourceProjection> resolveSourceDefinitions(UiRuntime runtime, List<SourceDefinition> definitions) {
        validateSourceDefinitions(definitions);
        if (runtime.root() == null) return null;
        var identities = new ArrayList<UiComponentIdentity>(definitions.size());
        var seen = new IdentityHashMap<UiComponentIdentity, Boolean>();
        long revision = runtime.treeRevision();
        for (var definition : definitions) {
            var node = resolveNodeAtLeaf(runtime.root(), definition.path());
            if (node == null) {
                identities.add(null);
                continue;
            }
            var path = definition.path();
            boolean remapped = !path.isEmpty() && !node.key().equals(path.getLast());
            UiComponentIdentity match = null;
            for (var identity : node.componentIdentities()) {
                if (!identity.componentType().equals(definition.componentType())
                        || !identity.localKey().equals(definition.localKey())) continue;
                // A fixed host definition may follow only its original semantic prefix.
                if (remapped && !UiComponentIdentity.retainsInstance(path.getLast(),
                        node.componentIdentities(), identity.instanceId())) continue;
                if (match != null) throw new IllegalArgumentException("Ambiguous scalar component identity");
                match = identity;
            }
            // The former suffix is unmaterialized, just like an absent exact path.
            if (remapped && match == null) {
                identities.add(null);
                continue;
            }
            if (match == null || !match.isMounted() || !match.acceptsInput()) return null;
            if (seen.put(match, Boolean.TRUE) != null)
                throw new IllegalArgumentException("Duplicate scalar definition owner");
            identities.add(match);
        }
        var projections = new ArrayList<SourceProjection>(definitions.size());
        for (int i = 0; i < definitions.size(); i++) {
            if (runtime.treeRevision() != revision) throw new IllegalStateException("Scalar definition tree changed");
            var identity = identities.get(i);
            if (identity == null) continue;
            var definition = definitions.get(i);
            var binding = definition.definition().bind(identity);
            if (resolveProjectedOwner(runtime.root(), definition.path(), binding) == null)
                throw new IllegalStateException("Scalar definition owner retired during mount");
            projections.add(new SourceProjection(definition.prop(), definition.path(), binding.view()));
        }
        return List.copyOf(projections);
    }

    private record CapturedSource(SourceProjection projection, UiScriptDataStore.Snapshot snapshot) { }

    /** One evaluation's owner-only source provenance. The projected map contains only
     * immutable snapshot values; the existing snapshot encoder detaches it for the lane.
     * Never send this capture or its source views to the worker. */
    static final class SourceCapture {
        private final List<CapturedSource> sources;
        private final Map<String, Object> props;

        private SourceCapture(List<CapturedSource> sources, Map<String, Object> props) {
            this.sources = List.copyOf(sources);
            this.props = Collections.unmodifiableMap(props);
        }

        Map<String, Object> props() { return props; }

        /** Keep the virtual window's detached fields and the exact mounted projections in
         * the same evaluation. A name collision is an authoring error, not an override. */
        Map<String, Object> withWindowSnapshot(UiScriptDataStore.Snapshot window) {
            Objects.requireNonNull(window);
            if (props.isEmpty()) return window;
            var merged = new LinkedHashMap<String, Object>(window);
            for (var entry : props.entrySet()) {
                if (merged.containsKey(entry.getKey()))
                    throw new IllegalArgumentException("Mounted source conflicts with virtual field: " + entry.getKey());
                merged.put(entry.getKey(), entry.getValue());
            }
            return Collections.unmodifiableMap(merged);
        }

        boolean current(UiRuntime runtime) {
            return current(runtime, false, null);
        }

        /** Final precommit check after path ownership was validated against the committed tree.
         * Reconciliation may have provisionally removed rows; do not resolve paths or refresh
         * sources until the transaction has either committed or restored its before-images.
         */
        boolean snapshotsStillPublished() {
            for (var entry : sources) {
                if (!entry.projection().source().isPublished(entry.snapshot())) return false;
            }
            return true;
        }

        /** Rechecks every captured grant after writer reservation, without refreshing sources.
         * Sources retired by the committed topology may be absent, but a replacement at the
         * same path must not inherit the retired source's authorization.
         */
        boolean snapshotsStillPublishedAfterCommit(UiRuntime runtime) {
            for (var entry : sources) {
                var projection = entry.projection();
                var owner = projection.source().mountedBinding();
                var root = resolveNode(runtime.root(), projection.path());
                if (runtime.root() != null && root == null && owner == null) continue;
                if (owner == null || (!owner.ownsRoot(root)
                        && resolveProjectedOwner(runtime.root(), projection.path(), owner) == null)
                        || !projection.source().isPublished(entry.snapshot())) return false;
            }
            return true;
        }

        /** Structural disposal may retire sources at absent paths. Pending writer admission
         * requires exact snapshots; null dependencies retain the same conservative policy. */
        boolean currentAfterCommit(UiRuntime runtime) {
            return currentAfterCommit(runtime, null);
        }

        /** Settled declarations can reuse the captured source generation when every
         * observed JS field remains current. Native writer inputs are tracked separately. */
        boolean currentAfterCommit(UiRuntime runtime, List<UiScriptDependencies.Dependency> dependencies) {
            return current(runtime, true, dependencies);
        }

        private boolean current(UiRuntime runtime, boolean committed,
                                List<UiScriptDependencies.Dependency> dependencies) {
            for (var entry : sources) {
                var projection = entry.projection();
                var owner = projection.source().mountedBinding();
                var root = resolveNode(runtime.root(), projection.path());
                if (committed && runtime.root() != null && root == null && owner == null) continue;
                if (committed && owner != null && !owner.ownsRoot(root))
                    root = resolveProjectedOwner(runtime.root(), projection.path(), owner);
                if (owner == null || !owner.ownsRoot(root)) return false;
                var observed = entry.snapshot();
                var latest = projection.source().snapshot();
                if (latest != observed && !projectedFieldsUnchanged(projection.prop(), observed, latest, dependencies))
                    return false;
            }
            return true;
        }

        /** A projection path is data, never an owner capability. Compare schema-local field
         * revisions only after generation and owner checks. Whole-record or untracked reads
         * conservatively require the exact snapshot. */
        private static boolean projectedFieldsUnchanged(String prop, UiScriptDataStore.Snapshot before,
                UiScriptDataStore.Snapshot after, List<UiScriptDependencies.Dependency> dependencies) {
            if (dependencies == null || after == null || before.schema() != after.schema()
                    || !before.sameSource(after)) return false;
            for (var dependency : dependencies) {
                var path = dependency.path();
                if (path.isEmpty()) return false;
                if (!"props".equals(path.getFirst())) continue;
                if (path.size() == 1) return false;
                if (!prop.equals(path.get(1))) continue;
                if (path.size() == 2) return false;
                int field = before.schema().fieldId(path.get(2));
                if (field >= 0 && before.fieldRevision(field) != after.fieldRevision(field)) return false;
            }
            return true;
        }

        /** Called by the owner only for the result of the exact captured render context. */
        List<SourceAuthorization> authorize(UiScriptRenderResult.Publication publication) {
            if (publication == null) throw new IllegalArgumentException("Mounted source capture requires a publication");
            var grants = new ArrayList<SourceAuthorization>(sources.size());
            for (var entry : sources) {
                var projection = entry.projection();
                grants.add(new SourceAuthorization(publication, projection.path(), projection.source(), entry.snapshot()));
            }
            return List.copyOf(grants);
        }
    }

    /** Captures the same snapshots for JS data and native authorization. Null means a
     * temporarily unavailable or retired source; no partial projection is returned. */
    static SourceCapture captureSources(UiRuntime runtime, List<SourceProjection> projections) {
        if (projections.size() > MAX_ADMISSIONS)
            throw new IllegalArgumentException("Mounted scalar projection capacity");
        var entries = new ArrayList<CapturedSource>(projections.size());
        var props = new LinkedHashMap<String, Object>(projections.size());
        var paths = new HashSet<List<String>>();
        var owners = new IdentityHashMap<UiMountedState.Binding, Boolean>();
        for (var projection : projections) {
            if (!paths.add(leafSlot(projection.path())) || props.containsKey(projection.prop()))
                throw new IllegalArgumentException("Duplicate mounted scalar projection");
            var source = projection.source();
            var owner = source.mountedBinding();
            if (owner == null) return null;
            var target = resolveProjectedOwner(runtime.root(), projection.path(), owner);
            if (target == null) throw new IllegalArgumentException("Foreign mounted scalar projection");
            if (owners.put(owner, Boolean.TRUE) != null)
                throw new IllegalArgumentException("Duplicate mounted scalar source");
            var snapshot = source.snapshot();
            if (snapshot == null) return null;
            var path = withLeaf(projection.path(), target.key());
            var exact = path == projection.path() ? projection : new SourceProjection(projection.prop(), path, source);
            entries.add(new CapturedSource(exact, snapshot));
            props.put(projection.prop(), snapshot);
        }
        return new SourceCapture(entries, props);
    }

    /** Prepares all named declaration sets in one detached result. Only the trusted
     * owner may supply the exact snapshots captured for that evaluation. A retained component
     * with removed metadata still requires its own authorization; structural retirement is
     * handled by reconciliation. No writer is installed or retired during this preflight.
     */
    static List<UiScriptScalarMount> prepareAuthorizedDocument(List<UiScriptScalarMount> previous,
            UiRuntime runtime, UiScriptRenderResult result, boolean supportedPublication,
            List<SourceAuthorization> authorizations) {
        if (previous.size() > MAX_ADMISSIONS || authorizations.size() > MAX_ADMISSIONS)
            throw new IllegalArgumentException("Scalar document authorization capacity");
        var oldByPath = indexSets(previous);
        var grants = new HashMap<List<String>, SourceAuthorization>();
        var sources = new IdentityHashMap<UiMountedState.Binding, Boolean>();
        for (var grant : List.copyOf(authorizations)) {
            var owner = grant.source().mountedBinding();
            if (!grant.publication().equals(result.publication()) || owner == null
                    || !owner.ownsRoot(resolveNode(runtime.root(), grant.path()))
                    || grant.source().snapshot() != grant.observed())
                throw new IllegalArgumentException("Scalar source authorization is foreign or stale");
            if (grants.putIfAbsent(leafSlot(grant.path()), grant) != null || sources.put(owner, Boolean.TRUE) != null)
                throw new IllegalArgumentException("Duplicate scalar source authorization");
        }
        var next = new ArrayList<UiScriptScalarMount>();
        for (var located : locateDeclarations(result.root())) {
            var path = located.path();
            var slot = leafSlot(path);
            var old = oldByPath.remove(slot);
            next.add(prepareAuthorizedSet(old, runtime, result, supportedPublication, grants.remove(slot), path,
                    located.declarations()));
        }
        // Preserve the previous document order for removals, not HashMap iteration order.
        for (var old : previous) {
            var path = old.componentPath;
            var slot = leafSlot(path);
            if (oldByPath.remove(slot) == null || old.live.isEmpty()) continue;
            var current = resolveNode(runtime.root(), path);
            var authored = resolveSpecAtLeaf(result.root(), path);
            if (!retainsAddressedOwner(current, authored, old.mounted)
                    || !retainsAncestors(runtime.root(), result.root(), path)) continue;
            next.add(prepareAuthorizedSet(old, runtime, result, supportedPublication, grants.remove(slot),
                    withLeaf(path, authored.key()), List.of()));
        }
        if (next.stream().noneMatch(UiScriptScalarMount::pending))
            for (var set : next) set.authorizedSnapshot = null;
        return List.copyOf(next);
    }

    private static UiScriptScalarMount prepareAuthorizedSet(UiScriptScalarMount previous, UiRuntime runtime,
            UiScriptRenderResult result, boolean supportedPublication, SourceAuthorization grant,
            List<String> path, List<NamedDeclaration> declarations) {
        if (grant == null || !leafSlot(grant.path()).equals(leafSlot(path))
                || !retainsAncestors(runtime.root(), result.root(), path))
            throw new IllegalArgumentException("Scalar component requires its exact source and retained ancestors");
        var prepared = prepareComponentSet(previous, runtime, grant.source(), result, supportedPublication, path, declarations);
        if (prepared == null) throw new IllegalStateException("Authorized scalar set was not prepared");
        prepared.authorizedSnapshot = grant.observed();
        return prepared;
    }

    /** Correlates two addresses at the same reconciliation slot. This is not a source grant:
     * the strict ancestors, exact predecessor and retained owner must still be checked. */
    private static List<String> leafSlot(List<String> path) {
        return path.isEmpty() ? path : withLeaf(path, UiComponentIdentity.siblingKey(path.getLast()));
    }

    private static List<String> withLeaf(List<String> path, String key) {
        if (path.isEmpty() || path.getLast().equals(key)) return path;
        var exact = new ArrayList<>(path);
        exact.set(exact.size() - 1, key);
        return List.copyOf(exact);
    }

    private static HashMap<List<String>, UiScriptScalarMount> indexSets(List<UiScriptScalarMount> sets) {
        var index = new HashMap<List<String>, UiScriptScalarMount>();
        for (var set : List.copyOf(sets)) {
            if (index.putIfAbsent(leafSlot(set.componentPath), set) != null)
                throw new IllegalArgumentException("Duplicate scalar component path");
        }
        return index;
    }

    /**
     * Tests whether a prepared document needs no writer reservation before native commit.
     * Every surviving set must transfer its exact live receipts to the same logical owner.
     * A primitive replacement may carry unchanged scoped outputs to fresh storage.
     * An unchanged receipt can also follow a retained semantic prefix at the same leaf slot.
     * An omitted set qualifies only if the reconciler retires its exact mounted owner,
     * including a removed semantic suffix on a directly replaced native root.
     * Empty documents qualify. The owner must still revalidate all captured source grants.
     *
     * @param runtime committed predecessor document, accessed on its owner thread
     * @param authored detached candidate root
     * @return true if no writer must be added, replaced or removed from a surviving owner
     */
    static boolean canDeferDocumentReceipts(UiRuntime runtime, UiNodeSpec authored,
            List<UiScriptScalarMount> previous, List<UiScriptScalarMount> next) {
        if (next.size() > previous.size()) return false;
        if (previous.isEmpty()) return true;
        var root = runtime.root();
        var oldByPath = indexSets(previous);
        for (var candidate : next) {
            var old = oldByPath.remove(leafSlot(candidate.componentPath));
            if (old == null || !candidate.settled() || old.live.isEmpty()
                    || candidate.live != old.live || candidate.mounted != old.mounted
                    || !candidate.removals.isEmpty()) return false;
            var current = resolveNode(root, withLeaf(candidate.componentPath, candidate.predecessorRootKey));
            var target = resolveSpec(authored, candidate.componentPath);
            // Both the predecessor address and the successor address must be exact.
            // The exact logical owner must survive the final key change.
            if (current == null || target == null || !old.rootKey.equals(current.key())
                    || !candidate.rootKey.equals(target.key())
                    || !retainsAddressedOwner(current, target, candidate.mounted)
                    || !retainsAncestors(root, authored, candidate.componentPath)) return false;
        }
        return disposesMissingOwners(root, authored, oldByPath.values());
    }

    /** Eligibility for the terminal retained-root transaction. First admission, additions,
     * replacements and declaration removals address already mounted logical owners.
     * Omitted predecessor sets must belong to branches whose owners are certainly retired.
     * Primitive replacements and leaf semantic suffix changes may retain a logical prefix.
     * The terminal journal must prove the exact owner before receipt transfer;
     * a replacement of any strict ancestor of a surviving owner remains forbidden.
     */
    static boolean canCommitRetainedDocument(UiRuntime runtime, UiNodeSpec authored,
            List<UiScriptScalarMount> previous, List<UiScriptScalarMount> next) {
        var root = runtime.root();
        if (root == null || authored == null || next.isEmpty()
                || (!root.sameIdentity(authored) && (!UiComponentIdentity.isSemanticKey(root.key())
                    || !UiComponentIdentity.siblingKey(root.key()).equals(UiComponentIdentity.siblingKey(authored.key())))))
            return false;
        var oldByPath = indexSets(previous);
        for (var candidate : next) {
            var old = oldByPath.remove(leafSlot(candidate.componentPath));
            if (candidate.admissionState == AdmissionState.REJECTED) return false;
            if (old != null) {
                if (candidate.live != old.live || candidate.mounted != old.mounted
                        || !candidate.predecessorRootKey.equals(old.rootKey)) return false;
            } else if (!candidate.live.isEmpty()) return false;
            var current = resolveNode(root, withLeaf(candidate.componentPath, candidate.predecessorRootKey));
            var target = resolveSpec(authored, candidate.componentPath);
            if (current == null || target == null || !candidate.predecessorRootKey.equals(current.key())
                    || !candidate.rootKey.equals(target.key())
                    || !retainsAddressedOwner(current, target, candidate.mounted)
                    || !retainsAncestors(root, authored, candidate.componentPath)) return false;
        }
        return disposesMissingOwners(root, authored, oldByPath.values());
    }

    /** A changed suffix may retain the exact logical owner at a matched native slot.
     * Callers separately validate the strict ancestors and the two exact leaf addresses.
     * A sibling key by itself never authorizes transfer of a writer.
     */
    private static boolean retainsAddressedOwner(UiNode current, UiNodeSpec next,
            UiMountedState.Binding owner) {
        return current != null && next != null && owner != null && owner.ownsRoot(current)
                && (current.key().equals(next.key())
                    || UiComponentIdentity.retainsInstance(next.key(), current.componentIdentities(), owner.instanceId()));
    }

    private static boolean disposesMissingOwners(UiNode root, UiNodeSpec authored,
            java.util.Collection<UiScriptScalarMount> omitted) {
        for (var old : omitted) {
            var current = resolveNode(root, old.componentPath);
            if (current == null || !old.mounted.ownsRoot(current) || !old.rootKey.equals(current.key())
                    || !disposesKeyedOwner(root, authored, old.componentPath, old.mounted.instanceId())) return false;
        }
        return true;
    }

    /** Empty removal-only sets have no live receipt to carry into the next evaluation. */
    boolean hasRequestedDeclarations() { return !requested.isEmpty(); }

    /** A changed semantic address with pending writers cannot publish before their terminal transfer. */
    boolean requiresSemanticTransfer() { return pending() && changesSemanticAddress(); }

    boolean changesSemanticAddress() { return !predecessorRootKey.equals(rootKey); }

    /** The terminal transaction transferred or retained surviving receipts; the committed
     * reconciliation disposed omitted owners. Drop old bookkeeping without closing
     * transferred writers. Call only after a successful canCommitRetainedDocument transaction.
     */
    static void forgetTransferredDocument(List<UiScriptScalarMount> previous) {
        for (var old : previous) {
            old.live = List.of();
            old.removals = List.of();
            old.reject();
        }
    }

    /** Mirrors the reconciler's replacement boundary: a replaced node may transfer its own
     * component prefix, but its old children are retired without retaining any identities.
     * At the owner itself, only retirement of its exact instance proves disposal. */
    private static boolean disposesKeyedOwner(UiNode current, UiNodeSpec authored, List<String> path,
            long ownerId) {
        if (authored == null) return true;
        for (String segment : path) {
            if (current == null) return false;
            // There is still a path segment to traverse, so this is a strict ancestor.
            if (!current.sameIdentity(authored)) return true;
            String sibling = UiComponentIdentity.siblingKey(segment);
            UiNodeSpec match = null;
            for (var child : authored.children()) {
                if (!UiComponentIdentity.siblingKey(child.key()).equals(sibling)) continue;
                if (match != null) return false;
                match = child;
            }
            if (match == null) return true;
            // Follow the exact predecessor path even when the candidate shares only its
            // sibling key. At the final node, distinguish a retained prefix from a retired suffix.
            current = resolveNode(current, List.of(segment));
            authored = match;
        }
        return current != null && !current.sameIdentity(authored)
                && !UiComponentIdentity.retainsInstance(authored.key(), current.componentIdentities(), ownerId);
    }

    /** Transfers receipts after successful tree reconciliation, before admission of the next ACK. */
    static void retireDocumentAfterCommit(List<UiScriptScalarMount> previous, List<UiScriptScalarMount> next,
            UiRuntime runtime, UiNodeSpec authored) {
        var byPath = indexSets(next);
        for (var old : previous) old.retireAfterCommit(byPath.get(leafSlot(old.componentPath)), runtime, authored);
    }

    private static List<LocatedDeclaration> locateDeclarations(UiNodeSpec root) {
        if (root == null || !root.hasSubtreeMetadata()) return List.of();
        var found = new ArrayList<LocatedDeclaration>();
        locateDeclarations(root, new ArrayList<>(), found, MAX_ADMISSIONS);
        return found;
    }

    /** Bound the total number of programs, not just component roots, before admission. */
    private static int locateDeclarations(UiNodeSpec node, ArrayList<String> path,
                                           ArrayList<LocatedDeclaration> found, int remaining) {
        if (node == null) return remaining;
        var metadata = node.metadata();
        if (!metadata.isEmpty()) {
            var declarations = UiScriptScalarDeclaration.decodeSet(metadata);
            if (!declarations.isEmpty()) {
                if (declarations.size() > remaining) throw new IllegalArgumentException("Scalar document declaration capacity");
                remaining -= declarations.size();
                found.add(new LocatedDeclaration(List.copyOf(path), declarations));
            }
        }
        var children = node.children();
        for (int i = 0, size = children.size(); i < size; i++) {
            var child = children.get(i);
            if (!child.hasSubtreeMetadata()) continue;
            path.add(child.key());
            remaining = locateDeclarations(child, path, found, remaining);
            path.removeLast();
        }
        return remaining;
    }

    /** The existing source belongs to a mounted identity; a replaced ancestor would retire
     * that identity before the ACK can be consumed. */
    private static boolean retainsAncestors(UiNode current, UiNodeSpec next, List<String> path) {
        for (int i = 0; i < path.size(); i++) {
            if (current == null || next == null || !current.key().equals(next.key()) || current.type() != next.type())
                return false;
            var segment = List.of(path.get(i));
            current = resolveNode(current, segment);
            next = resolveSpec(next, segment);
        }
        return true;
    }

    /** Owner-side boundary for an already decoded declaration set from {@code result}.
     * Preflight cannot retire or activate a writer.
     */
    static UiScriptScalarMount prepareRootSet(UiScriptScalarMount previous, UiRuntime runtime,
            UiScriptSources.ReadView source, UiScriptRenderResult result, boolean supportedPublication,
            List<NamedDeclaration> declarations) {
        return prepareComponentSet(previous, runtime, source, result, supportedPublication, List.of(), declarations);
    }

    /** The trusted owner supplies an exact keyed path from the document root (excluded) to an
     * already mounted component. Full semantic keys are required, not just local component keys.
     * An empty path addresses the document root. Child order is not part of the address.
     */
    static UiScriptScalarMount prepareComponentSet(UiScriptScalarMount previous, UiRuntime runtime,
            UiScriptSources.ReadView source, UiScriptRenderResult result, boolean supportedPublication,
            List<String> path, List<NamedDeclaration> declarations) {
        var componentPath = List.copyOf(path);
        for (String key : componentPath) {
            if (key.isBlank()) throw new IllegalArgumentException("Scalar component path requires keyed nodes");
            UiComponentIdentity.siblingKey(key);
        }
        if (previous != null && !leafSlot(previous.componentPath).equals(leafSlot(componentPath)))
            throw new IllegalArgumentException("Scalar component publication slot changed");
        if (declarations.size() > UiScalarProperty.values().length)
            throw new IllegalArgumentException("Scalar component destination capacity");
        var requested = List.copyOf(declarations);
        var document = result.root();
        var next = resolveSpec(document, componentPath);
        var current = resolveNodeAtLeaf(runtime.root(), componentPath);
        if (current != null && next != null && !retainsAncestors(runtime.root(), document, componentPath))
            throw new IllegalArgumentException("Scalar component requires retained keyed ancestors");
        boolean retained = previous != null && retainsAddressedOwner(current, next, previous.mounted)
                && previous.rootKey.equals(current.key())
                && previous.componentPath.equals(withLeaf(componentPath, current.key()));
        var live = retained ? previous.live : List.<Live>of();
        if (requested.isEmpty() && live.isEmpty()) return null;
        var publication = result.publication();
        if (!supportedPublication || publication == null || publication.generation() <= 0
                || publication.instance() <= 0 || publication.revision() <= 0 || next == null
                || !document.isDetachedSnapshot() || !next.isDetachedSnapshot())
            throw new IllegalArgumentException("Native scalar requires a detached tracked component publication");
        var mounted = source == null ? null : source.mountedBinding();
        if (!retainsAddressedOwner(current, next, mounted))
            throw new IllegalArgumentException("Native scalar requires the mounted source of the addressed component");
        if (previous != null && !previous.live.isEmpty() && !retained)
            throw new IllegalArgumentException("Previous scalar receipts do not belong to the retained owner");
        if (retained && (previous.mounted != mounted || source != previous.source()))
            throw new IllegalArgumentException("Retained scalar source cannot be replaced");
        // The exact mounted owner was proven above. A changed receipt set on a semantic
        // replacement must enter the terminal native journal, never structural-first admission.
        var identities = new HashSet<String>();
        var destinations = EnumSet.noneOf(UiScalarProperty.class);
        int additionalWriters = 0;
        for (var declaration : requested) {
            var descriptor = declaration.descriptor();
            var destination = descriptor.destination();
            if (!identities.add(declaration.localId()) || !destinations.add(destination))
                throw new IllegalArgumentException("Duplicate scalar root declaration identity or destination");
            if (!(next.props().get(destination.property()) instanceof Float value) || !Float.isFinite(value)
                    || !compatible(next, destination))
                throw new IllegalArgumentException("Native scalar destination missing or incompatible in authored root");
            var old = findLive(live, declaration.localId());
            var claim = old == null ? null : old.writer();
            if (old != null && (old.declaration().descriptor().destination() != destination
                    || !mounted.ownsDetachedScalar(runtime, declaration.localId(), old.declaration().descriptor(), claim)))
                throw new IllegalArgumentException("Scalar replacement requires the same live destination and receipt");
            UiComponentFloatBinding.requireScalarDestinationAvailable(current, destination, claim);
            if (claim == null) mounted.requireNewDetachedScalar(descriptor);
            boolean changed = old == null || !old.declaration().equals(declaration);
            mounted.validateDetachedMount(runtime, declaration.localId(), descriptor, claim, changed);
            if (changed) additionalWriters++;
        }
        mounted.requireDetachedCapacity(additionalWriters);
        // The native reconciler preserves effective scoped outputs in candidate storage.
        // Validate every existing destination and prepare only the authored removal values here.
        var removals = new ArrayList<PendingRemoval>();
        for (var old : live) {
            var property = old.declaration().descriptor().destination().property();
            if (!(current.props().get(property) instanceof Float effective) || !Float.isFinite(effective))
                throw new IllegalArgumentException("Live scalar requires a finite effective value");
            var declaration = old.declaration();
            if (identities.contains(declaration.localId())) continue;
            var descriptor = declaration.descriptor();
            var destination = descriptor.destination();
            if (!mounted.ownsDetachedScalar(runtime, declaration.localId(), descriptor, old.writer()))
                throw new IllegalArgumentException("Stale scalar removal receipt");
            if (!(next.props().get(destination.property()) instanceof Number authored)
                    || !Float.isFinite(authored.floatValue())
                    || !compatible(next, destination))
                throw new IllegalArgumentException("Scalar removal requires a finite authored fallback");
            UiComponentFloatBinding.requireScalarDestinationAvailable(current, destination, old.writer());
            removals.add(new PendingRemoval(old, authored.floatValue()));
        }
        return new UiScriptScalarMount(publication, mounted, next.key(), current.key(), componentPath, requested, live,
                List.copyOf(removals));
    }

    private static UiNodeSpec resolveSpec(UiNodeSpec node, List<String> path) {
        return resolveSpec(node, path, false);
    }

    private static UiNodeSpec resolveSpecAtLeaf(UiNodeSpec node, List<String> path) {
        return resolveSpec(node, path, true);
    }

    private static UiNodeSpec resolveSpec(UiNodeSpec node, List<String> path, boolean matchLeafSlot) {
        for (int i = 0; i < path.size(); i++) {
            String key = path.get(i);
            if (node == null) return null;
            UiNodeSpec match = null;
            String sibling = UiComponentIdentity.siblingKey(key);
            for (var child : node.children()) {
                if (!UiComponentIdentity.siblingKey(child.key()).equals(sibling)) continue;
                if (match != null) throw new IllegalArgumentException("Ambiguous scalar component path");
                match = child;
            }
            node = match != null && (match.key().equals(key) || (matchLeafSlot && i == path.size() - 1))
                    ? match : null;
        }
        return node;
    }

    private static UiNode resolveNode(UiNode node, List<String> path) {
        return resolveNode(node, path, false);
    }

    private static UiNode resolveProjectedOwner(UiNode root, List<String> path, UiMountedState.Binding owner) {
        var current = resolveNodeAtLeaf(root, path);
        if (owner == null || !owner.ownsRoot(current)) return null;
        if (path.isEmpty() || current.key().equals(path.getLast())) return current;
        return UiComponentIdentity.retainsInstance(path.getLast(), current.componentIdentities(), owner.instanceId())
                ? current : null;
    }

    private static UiNode resolveNodeAtLeaf(UiNode node, List<String> path) {
        return resolveNode(node, path, true);
    }

    private static UiNode resolveNode(UiNode node, List<String> path, boolean matchLeafSlot) {
        for (int i = 0; i < path.size(); i++) {
            String key = path.get(i);
            if (node == null) return null;
            UiNode match = null;
            String sibling = UiComponentIdentity.siblingKey(key);
            for (var child : node.children()) {
                if (!child.siblingKey().equals(sibling)) continue;
                if (match != null) throw new IllegalArgumentException("Ambiguous mounted scalar component path");
                match = child;
            }
            node = match != null && (match.key().equals(key) || (matchLeafSlot && i == path.size() - 1))
                    ? match : null;
        }
        return node;
    }

    private static boolean compatible(UiNodeSpec spec, UiScalarProperty destination) {
        return destination == UiScalarProperty.RUNTIME_OPACITY
                || UiPropLayoutDependency.affectsLayout(spec.type(), destination.property());
    }

    /** Transfers live receipts after reconciliation. Compatible scoped outputs have already
     * been preserved by native reconciliation before the tree became visible.
     */
    void retireAfterCommit(UiScriptScalarMount next, UiRuntime runtime, UiNodeSpec authored) {
        if (live.isEmpty()) {
            // A superseded first admission has no writer to retire, but its ACK must not activate one.
            reject();
            removals = List.of();
            return;
        }
        var path = next != null && next.mounted == mounted
                && leafSlot(next.componentPath).equals(leafSlot(componentPath)) ? next.componentPath : componentPath;
        var root = resolveNode(runtime.root(), path);
        var authoredTarget = resolveSpec(authored, path);
        if (!(next != null && next.componentPath.equals(path) && next.mounted == mounted && next.live == live
                && next.mounted.ownsRoot(root) && next.rootKey.equals(root.key()))) {
            for (var entry : live) {
                var descriptor = entry.declaration().descriptor();
                if (mounted.retireDetachedScalar(descriptor, entry.writer()) && authoredTarget != null
                        && mounted.ownsRoot(root) && root.key().equals(authoredTarget.key())) {
                    var property = descriptor.destination().property();
                    if (authoredTarget.props().get(property) instanceof Float fallback && Float.isFinite(fallback))
                        root.patchFloatProp(property, fallback);
                }
            }
        }
        live = List.of();
        removals = List.of();
        reject();
    }

    UiScriptRenderResult.Publication publication() { return publication; }
    UiScriptSources.ReadView source() { return mounted.view(); }
    boolean retainsRoot(UiRuntime runtime) {
        return (!requested.isEmpty() || !live.isEmpty()) && mounted.ownsRoot(resolveNode(runtime.root(), componentPath));
    }
    boolean pending() { return admissionState == AdmissionState.PENDING; }

    /** True only when this publication's complete declaration set has been admitted.
     * A rejected set may still own live receipts from its predecessor.
     */
    boolean settled() { return admissionState == AdmissionState.SETTLED; }

    /** The singleton tracked path must authorize the same snapshot as a document batch.
     * Unchanged live declarations need no new admission or snapshot lease. */
    boolean authorizePendingSnapshot(UiScriptDataStore.Snapshot observed) {
        if (!pending() || authorizedSnapshot != null) return false;
        if (observed == null || source().snapshot() != observed) {
            reject();
            return false;
        }
        authorizedSnapshot = observed;
        return true;
    }

    /** Check the captured snapshot again after native reconciliation and the lane ACK. */
    boolean pendingSnapshotCurrent() {
        return pending() && authorizedSnapshot != null && source().snapshot() == authorizedSnapshot;
    }

    void reject() { admissionState = AdmissionState.REJECTED; authorizedSnapshot = null; }

    boolean matches(UiScriptRenderResult.Publication expected, UiMountedState.Binding owner,
                    UiScriptScalarDeclaration descriptor) {
        return admissionState != AdmissionState.REJECTED && requested.size() == 1
                && requested.getFirst().localId().equals(UiScriptScalarDeclaration.METADATA_KEY)
                && publication.equals(expected) && mounted == owner && requested.getFirst().descriptor().equals(descriptor);
    }

    /** Borrow the exact live singleton receipt without reopening its admission transaction.
     * A stale or retired capability cannot consume another publication's authorization.
     */
    UiComponentFloatBinding settledSingletonWriter(UiRuntime runtime) {
        if (!settled() || requested.size() != 1 || live.size() != 1
                || !requested.getFirst().equals(live.getFirst().declaration()))
            throw new IllegalStateException("Scalar singleton publication is not settled");
        var root = resolveNode(runtime.root(), componentPath);
        var entry = live.getFirst();
        var declaration = entry.declaration();
        if (source().mountedBinding() != mounted || !mounted.ownsRoot(root)
                || !rootKey.equals(root.key())
                || !mounted.ownsDetachedScalar(runtime, declaration.localId(), declaration.descriptor(), entry.writer()))
            throw new IllegalStateException("Scalar singleton receipt is stale");
        return entry.writer();
    }

    /** Singleton compatibility entry for the current wire ingress. */
    UiComponentFloatBinding mount(UiRuntime runtime) {
        if (requested.size() > 1) throw new IllegalStateException("Scalar set requires batch admission");
        var writers = mountAll(runtime);
        return writers.isEmpty() ? null : writers.getFirst();
    }

    /** Called only after the owner confirms the exact ACK and tracked source. */
    List<UiComponentFloatBinding> mountAll(UiRuntime runtime) {
        return mountDocument(runtime, publication, List.of(this)).getFirst();
    }

    /** The owner supplies the exact acknowledged publication and its complete prepared sets.
     * All mounted sources share one admission transaction; no set advances its live receipts
     * until the transaction succeeds. Pending sets require an exact source snapshot authorization.
     */
    static List<List<UiComponentFloatBinding>> mountDocument(UiRuntime runtime,
            UiScriptRenderResult.Publication acknowledged, List<UiScriptScalarMount> preparedSets) {
        return mountDocument(runtime, acknowledged, preparedSets, null);
    }

    /** The optional owner check runs after all reservations, before replacing any live receipt.
     * It must be nonblocking and must not mutate the tree or invoke script/refresh callbacks.
     * Denial rolls back staged writers and rejects the candidate, retaining predecessor receipts.
     */
    static List<List<UiComponentFloatBinding>> mountDocument(UiRuntime runtime,
            UiScriptRenderResult.Publication acknowledged, List<UiScriptScalarMount> preparedSets,
            java.util.function.BooleanSupplier stillAdmitted) {
        try (var document = reserveDocument(runtime, acknowledged, preparedSets, false)) {
            return document.commit(stillAdmitted);
        }
    }

    /**
     * Checks prepared declarations against the actual provisional native tree. The candidate
     * is borrowed from the reconciliation journal and may differ from runtime.root(). No
     * source refresh, expression evaluation, queue registration or receipt transfer is allowed.
     * Validate every destination and exact predecessor before structural publication.
     *
     * @return false if an addressed owner, slot or old receipt is no longer current
     * @throws IllegalArgumentException if two declarations compete for one candidate destination
     */
    static boolean candidateTargetsCurrent(UiRuntime runtime, UiNode candidateRoot,
            List<UiScriptScalarMount> sets) {
        if (sets.isEmpty()) return true;
        var destinations = new IdentityHashMap<UiNode, EnumSet<UiScalarProperty>>();
        for (var set : sets) {
            if (set.admissionState == AdmissionState.REJECTED) return false;
            var target = resolveNode(candidateRoot, set.componentPath);
            if (!set.mounted.ownsRoot(target) || !set.rootKey.equals(target.key())) return false;
            var claimed = destinations.computeIfAbsent(target, ignored -> EnumSet.noneOf(UiScalarProperty.class));
            for (var declaration : set.requested) {
                var old = findLive(set.live, declaration.localId());
                if (!candidateDestinationCurrent(runtime, set, target, declaration.descriptor().destination(), old, claimed))
                    return false;
            }
            for (var removal : set.removals) {
                var old = removal.live();
                if (!candidateDestinationCurrent(runtime, set, target, old.declaration().descriptor().destination(), old, claimed))
                    return false;
            }
        }
        return true;
    }

    private static boolean candidateDestinationCurrent(UiRuntime runtime, UiScriptScalarMount set, UiNode target,
            UiScalarProperty destination, Live old, EnumSet<UiScalarProperty> claimed) {
        if (!claimed.add(destination)) throw new IllegalArgumentException("Conflicting scalar candidate destination: " + destination);
        if (!(target.props().get(destination.property()) instanceof Float value) || !Float.isFinite(value)
                || (destination != UiScalarProperty.RUNTIME_OPACITY
                    && !UiPropLayoutDependency.affectsLayout(target.type(), destination.property()))) return false;
        if (old != null && (old.declaration().descriptor().destination() != destination
                || !set.mounted.ownsDetachedScalar(runtime, old.declaration().localId(), old.declaration().descriptor(), old.writer())))
            return false;
        UiComponentFloatBinding.requireScalarDestinationAvailable(target, destination, old == null ? null : old.writer());
        return true;
    }

    /**
     * Reserves the exact acknowledged document's writers and prepares all successor receipt lists.
     * The owner must close or commit in the same uninterrupted owner turn. No predecessor
     * receipt is transferred by this method. The handle may enter only the explicit retained-root
     * native transaction through PreparedDocument.commitCandidate; it must not cross a frame,
     * another reconciliation, source mutation or publication drain.
     *
     * @return owner-local document reservation; closing it rejects only the candidate sets
     */
    static PreparedDocument reserveDocument(UiRuntime runtime,
            UiScriptRenderResult.Publication acknowledged, List<UiScriptScalarMount> preparedSets) {
        return reserveDocument(runtime, acknowledged, preparedSets, true);
    }

    private static PreparedDocument reserveDocument(UiRuntime runtime,
            UiScriptRenderResult.Publication acknowledged, List<UiScriptScalarMount> preparedSets,
            boolean predecessor) {
        Objects.requireNonNull(runtime);
        Objects.requireNonNull(acknowledged);
        if (preparedSets.size() > MAX_ADMISSIONS) throw new IllegalArgumentException("Scalar set capacity");
        var sets = List.copyOf(preparedSets);
        var owners = new IdentityHashMap<UiMountedState.Binding, Boolean>();
        int total = 0;
        int oldTotal = 0;
        for (var set : sets) {
            if (!acknowledged.equals(set.publication))
                throw new IllegalArgumentException("Scalar set publication does not match ACK");
            if (owners.put(set.mounted, Boolean.TRUE) != null)
                throw new IllegalArgumentException("Duplicate mounted scalar source in document publication");
            if (set.requested.size() > MAX_ADMISSIONS - total || set.live.size() > MAX_ADMISSIONS - oldTotal)
                throw new IllegalArgumentException("Scalar document admission capacity");
            total += set.requested.size();
            oldTotal += set.live.size();
        }
        var requests = new ArrayList<Admission>(total);
        var retained = new ArrayList<Retained>();
        var replacements = new ArrayList<Replacement>();
        var retired = new ArrayList<Removal>();
        long tree = runtime.treeRevision();
        var snapshots = new UiScriptDataStore.Snapshot[sets.size()];
        var states = new AdmissionState[sets.size()];
        try {
            for (int index = 0; index < sets.size(); index++) {
                var set = sets.get(index);
                snapshots[index] = set.authorizedSnapshot;
                states[index] = set.admissionState;
                if (set.admissionState == AdmissionState.REJECTED)
                    throw new IllegalStateException("Scalar publication rejected");
                if (!predecessor && set.requiresSemanticTransfer())
                    throw new IllegalStateException("Semantic scalar replacement requires native candidate transfer");
                if (set.pending() && set.authorizedSnapshot == null)
                    throw new IllegalStateException("Scalar publication has no source authorization");
                if (set.authorizedSnapshot != null && set.source().snapshot() != set.authorizedSnapshot)
                    throw new IllegalStateException("Scalar source changed after publication authorization");
                var root = resolveNode(runtime.root(), predecessor
                        ? withLeaf(set.componentPath, set.predecessorRootKey) : set.componentPath);
                if (set.source().mountedBinding() != set.mounted || !set.mounted.ownsRoot(root)
                        || !(predecessor ? set.predecessorRootKey : set.rootKey).equals(root.key()))
                    throw new IllegalStateException("Scalar publication root retired");
                if (set.admissionState == AdmissionState.SETTLED
                        && (set.requested.isEmpty() || !sameDeclarations(set.requested, set.live)))
                    throw new IllegalStateException("Scalar admission already attempted for this publication");
                for (var declaration : set.requested) {
                    requests.add(new Admission(declaration.localId(), set.mounted, root, declaration.descriptor()));
                    var old = findLive(set.live, declaration.localId());
                    if (old == null) continue;
                    var receipt = set.receipt(old, root);
                    if (old.declaration().equals(declaration)) retained.add(receipt);
                    else replacements.add(new Replacement(receipt));
                }
                for (var removal : set.removals)
                    retired.add(new Removal(set.receipt(removal.live(), root), removal.fallback()));
            }
            if (runtime.treeRevision() != tree) throw new IllegalStateException("Scalar publication tree changed");
            var batch = reserveAll(runtime, requests, retained, retired, replacements, predecessor);
            try {
                return new PreparedDocument(sets, batch, snapshots, states);
            } catch (RuntimeException | Error failure) {
                try { batch.close(); }
                catch (RuntimeException | Error cleanup) {
                    if (cleanup != failure) failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        } catch (RuntimeException | Error failure) {
            sets.forEach(UiScriptScalarMount::reject);
            throw failure;
        }
    }

    /** Same-turn document reservation. All receipt allocations precede destructive transfer. */
    static final class PreparedDocument implements AutoCloseable {
        private final List<UiScriptScalarMount> sets;
        private final PreparedBatch batch;
        private final List<List<Live>> nextReceipts;
        private final List<List<UiComponentFloatBinding>> result;
        private final UiScriptDataStore.Snapshot[] snapshots;
        private final AdmissionState[] states;
        private boolean finished;

        private PreparedDocument(List<UiScriptScalarMount> sets, PreparedBatch batch,
                UiScriptDataStore.Snapshot[] snapshots, AdmissionState[] states) {
            this.sets = sets;
            this.batch = batch;
            this.snapshots = snapshots;
            this.states = states;
            var writers = batch.accepted;
            var receipts = new ArrayList<List<Live>>(sets.size());
            var groups = new ArrayList<List<UiComponentFloatBinding>>(sets.size());
            int offset = 0;
            for (int index = 0; index < sets.size(); index++) {
                var set = sets.get(index);
                var group = List.copyOf(writers.subList(offset, offset + set.requested.size()));
                var next = new ArrayList<Live>(group.size());
                for (int i = 0; i < group.size(); i++) next.add(new Live(set.requested.get(i), group.get(i)));
                receipts.add(List.copyOf(next));
                groups.add(group);
                offset += group.size();
            }
            nextReceipts = List.copyOf(receipts);
            result = List.copyOf(groups);
        }

        /**
         * Commits additions, replacements and removals for exact retained logical owners inside
         * the terminal native journal boundary. Reservations are acquired on the predecessor.
         * On primitive or semantic root replacement the journal proves that the reserved predecessor
         * transfers the specific logical owner; candidate slots are checked separately and
         * fallbacks are staged only on the candidate.
         * Old writers are not retired until all checks succeed.
         * A normal lease veto returns false so native reconciliation restores its journal.
         * The caller owns this handle until the native transaction returns, including on denial.
         *
         * @param candidate borrowed retained root from the native terminal transfer
         * @param stillAdmitted final pure owner authority check
         * @return true if every reservation was transferred; false on target or lease denial
         */
        boolean commitCandidate(UiNode candidate, java.util.function.BooleanSupplier stillAdmitted) {
            batch.requireOwner();
            if (finished) throw new IllegalStateException("Scalar document already consumed");
            if (!batch.runtime.isPreparedScalarCommitCurrent(candidate, batch.tree)) return false;
            int offset = 0;
            int removalOffset = 0;
            for (var set : sets) {
                var target = resolveNode(candidate, set.componentPath);
                if (!set.mounted.ownsRoot(target) || !set.rootKey.equals(target.key())) return false;
                for (var declaration : set.requested) {
                    var reserved = batch.admissions.get(offset++);
                    if (!retainsReservedTarget(set, target, reserved.target())) return false;
                    var destination = declaration.descriptor().destination();
                    if (!(target.props().get(destination.property()) instanceof Float value) || !Float.isFinite(value)
                            || (destination != UiScalarProperty.RUNTIME_OPACITY
                                && !UiPropLayoutDependency.affectsLayout(target.type(), destination.property()))) return false;
                }
                for (var removal : set.removals) {
                    var reserved = batch.retiring.get(removalOffset++);
                    var old = reserved.receipt().admission();
                    var destination = old.descriptor().destination();
                    if (!retainsReservedTarget(set, target, old.target())
                            || !(target.props().get(destination.property()) instanceof Float value)
                            || !Float.isFinite(value)
                            || (destination != UiScalarProperty.RUNTIME_OPACITY
                                && !UiPropLayoutDependency.affectsLayout(target.type(), destination.property()))) return false;
                    validateRemoval(batch.runtime, reserved);
                }
            }
            // Do not patch live slots during receipt retirement. In particular, a skipped
            // detached subtree may share the predecessor's runtime-owned prop storage.
            removalOffset = 0;
            for (var set : sets) {
                var target = resolveNode(candidate, set.componentPath);
                for (var ignored : set.removals) {
                    var removal = batch.retiring.get(removalOffset++);
                    batch.runtime.stagePreparedScalarFallback(target,
                            removal.receipt().admission().descriptor().destination(), removal.fallback());
                }
            }
            try {
                commit(stillAdmitted, true);
                return true;
            } catch (PublicationRevoked revoked) {
                if (revoked.getSuppressed().length != 0) throw revoked;
                return false;
            }
        }

        /** Exact mounted ownership of the candidate was checked above. The journal must
         * also recognize the predecessor, even if provisional child lists no longer contain it. */
        private boolean retainsReservedTarget(UiScriptScalarMount set, UiNode target, UiNode predecessor) {
            return predecessor != null && set.predecessorRootKey.equals(predecessor.key())
                    && set.rootKey.equals(target.key()) && set.mounted.ownsRoot(target)
                    && batch.runtime.isScalarReservationTargetCurrent(predecessor, set.mounted.instanceId());
        }

        /** Transfers the prepared document only if every captured grant and the owner fence remain live. */
        List<List<UiComponentFloatBinding>> commit(java.util.function.BooleanSupplier stillAdmitted) {
            batch.requireOwner();
            for (var set : sets) {
                var root = resolveNode(batch.runtime.root(), set.componentPath);
                if (!set.mounted.ownsRoot(root) || !set.rootKey.equals(root.key()))
                    throw new IllegalStateException("Scalar reservation requires native candidate transfer");
            }
            return commit(stillAdmitted, false);
        }

        private List<List<UiComponentFloatBinding>> commit(java.util.function.BooleanSupplier stillAdmitted,
                boolean fallbacksStaged) {
            batch.requireOwner();
            if (finished) throw new IllegalStateException("Scalar document already consumed");
            finished = true;
            boolean admitted = false;
            try (batch) {
                batch.commit(() -> grantsCurrent()
                        && (stillAdmitted == null || stillAdmitted.getAsBoolean())
                        && grantsCurrent(), fallbacksStaged);
                for (int index = 0; index < sets.size(); index++) {
                    var set = sets.get(index);
                    set.live = nextReceipts.get(index);
                    set.removals = List.of();
                    set.admissionState = AdmissionState.SETTLED;
                    set.authorizedSnapshot = null;
                }
                admitted = true;
                return result;
            } finally {
                if (!admitted) sets.forEach(UiScriptScalarMount::reject);
            }
        }

        /** Pure check; do not refresh a source while reservations are held. */
        private boolean grantsCurrent() {
            for (int index = 0; index < sets.size(); index++) {
                var set = sets.get(index);
                var snapshot = snapshots[index];
                if (set.admissionState != states[index] || set.authorizedSnapshot != snapshot
                        || snapshot != null && !set.source().isPublished(snapshot)) return false;
            }
            return true;
        }

        /** Releases the candidate reservations without transferring predecessor receipts. */
        @Override public void close() {
            batch.requireOwner();
            if (finished) return;
            finished = true;
            try { batch.close(); }
            finally { sets.forEach(UiScriptScalarMount::reject); }
        }
    }

    private Retained receipt(Live entry, UiNode root) {
        var declaration = entry.declaration();
        return new Retained(new Admission(declaration.localId(), mounted, root, declaration.descriptor()), entry.writer());
    }

    /** Admits a set of new writers against one committed tree. Call only on the document owner
     * thread after the publication fence. No old writer is replaced by this operation. A failure
     * closes exactly the scopes installed by this call, before the next owner publication pass.
     */
    static List<UiComponentFloatBinding> admitAll(UiRuntime runtime, List<Admission> requests) {
        return retainAndAdmitAll(runtime, requests, List.of());
    }

    /** Keeps explicitly supplied, unchanged receipts while adding new writers. The complete next
     * set must contain each retained declaration. Changed or removed declarations require a
     * replacement transaction. Rollback closes only writers created by this invocation.
     */
    static List<UiComponentFloatBinding> retainAndAdmitAll(UiRuntime runtime, List<Admission> requests,
                                                           List<Retained> previous) {
        return reconcileAll(runtime, requests, previous, List.of());
    }

    /** Reconciles independent additions, retained receipts and explicit removals on a committed
     * tree after ACK. Removed destinations remain reserved until every addition succeeds.
     * Use the replacement overload to transfer explicitly authorized live destinations.
     */
    static List<UiComponentFloatBinding> reconcileAll(UiRuntime runtime, List<Admission> requests,
                                                      List<Retained> previous, List<Removal> removals) {
        return reconcileAll(runtime, requests, previous, removals, List.of());
    }

    /** Stages all additions and same-destination replacements before retiring any old receipt.
     * The owner must call after ACK, outside publication draining, without interleaved layout.
     */
    static List<UiComponentFloatBinding> reconcileAll(UiRuntime runtime, List<Admission> requests,
                                                      List<Retained> previous, List<Removal> removals,
                                                      List<Replacement> replacements) {
        return reconcileAll(runtime, requests, previous, removals, replacements, null);
    }

    /** A normal publication supersession, distinct from a reservation or cleanup failure. */
    static final class PublicationRevoked extends IllegalStateException {
        private PublicationRevoked() { super("Scalar publication revoked before receipt commit"); }
    }

    private static List<UiComponentFloatBinding> reconcileAll(UiRuntime runtime, List<Admission> requests,
            List<Retained> previous, List<Removal> removals, List<Replacement> replacements,
            java.util.function.BooleanSupplier stillAdmitted) {
        try (var batch = reserveAll(runtime, requests, previous, removals, replacements)) {
            return batch.commit(stillAdmitted);
        }
    }

    /**
     * Reserves the complete batch on the committed tree without transferring predecessor receipts.
     * The owner must close or commit in the same uninterrupted owner turn. No layout, rendering,
     * source writes, publication draining or arbitrary reconciliation may occur while it is open:
     * newly registered writers own queue entries but their outputs are not yet published.
     * Only PreparedDocument.commitCandidate may consume this batch in the terminal native journal.
     *
     * @return the owner-local reservation, which must be closed even if admission is denied
     */
    static PreparedBatch reserveAll(UiRuntime runtime, List<Admission> requests,
            List<Retained> previous, List<Removal> removals, List<Replacement> replacements) {
        return reserveAll(runtime, requests, previous, removals, replacements, false);
    }

    private static PreparedBatch reserveAll(UiRuntime runtime, List<Admission> requests,
            List<Retained> previous, List<Removal> removals, List<Replacement> replacements,
            boolean preparingCandidate) {
        Objects.requireNonNull(runtime);
        if (requests.size() > MAX_ADMISSIONS || previous.size() > MAX_ADMISSIONS
                || removals.size() > MAX_ADMISSIONS - previous.size()
                || replacements.size() > MAX_ADMISSIONS - previous.size() - removals.size())
            throw new IllegalArgumentException("Scalar admission capacity");
        var admissions = List.copyOf(requests);
        var retained = new HashMap<DeclarationKey, Retained>();
        for (var receipt : List.copyOf(previous)) {
            var old = receipt.admission();
            if (retained.putIfAbsent(new DeclarationKey(old.owner(), old.localId()), receipt) != null)
                throw new IllegalArgumentException("Duplicate retained scalar declaration identity");
        }
        var retiring = List.copyOf(removals);
        var replacing = new HashMap<DeclarationKey, Retained>();
        for (var replacement : List.copyOf(replacements)) {
            var receipt = replacement.receipt();
            var old = receipt.admission();
            var key = new DeclarationKey(old.owner(), old.localId());
            if (retained.containsKey(key) || replacing.putIfAbsent(key, receipt) != null)
                throw new IllegalArgumentException("Duplicate scalar replacement identity");
        }
        long tree = runtime.treeRevision();
        var removedKeys = new HashSet<DeclarationKey>();
        for (var removal : retiring) {
            var old = removal.receipt().admission();
            var key = new DeclarationKey(old.owner(), old.localId());
            if (retained.containsKey(key) || replacing.containsKey(key) || !removedKeys.add(key))
                throw new IllegalArgumentException("Duplicate scalar removal identity");
            validateRemoval(runtime, removal);
        }
        var identities = new HashMap<Long, HashSet<String>>();
        var destinations = new IdentityHashMap<UiNode, EnumSet<UiScalarProperty>>();
        var writers = new UiComponentFloatBinding[admissions.size()];
        var predecessors = new Retained[admissions.size()];
        var prepared = new UiMountedState.Binding.PreparedReplacement[admissions.size()];
        for (int i = 0; i < admissions.size(); i++) {
            var admission = admissions.get(i);
            var owner = admission.owner();
            var target = admission.target();
            var declaration = admission.descriptor();
            if (!owner.ownsRoot(target) || !runtime.isScalarReservationTargetCurrent(target, owner.instanceId())
                    || owner.view().mountedBinding() != owner || owner.view().snapshot() == null)
                throw new IllegalArgumentException("Scalar admission target or source retired");
            if (removedKeys.contains(new DeclarationKey(owner, admission.localId())))
                throw new IllegalArgumentException("Removed scalar identity also requested in next batch");
            if (!identities.computeIfAbsent(owner.instanceId(), ignored -> new HashSet<>()).add(admission.localId()))
                throw new IllegalArgumentException("Duplicate scalar declaration identity: " + admission.localId());
            var destination = declaration.destination();
            if (!destinations.computeIfAbsent(target, ignored -> EnumSet.noneOf(UiScalarProperty.class)).add(destination))
                throw new IllegalArgumentException("Duplicate scalar destination: " + destination.property());
            // A new slot can first appear in the candidate. commitCandidate validates its
            // resolved storage before the batch may transfer any predecessor receipt.
            if (!preparingCandidate && (!(target.props().get(destination.property()) instanceof Float value) || !Float.isFinite(value)
                    || (destination != UiScalarProperty.RUNTIME_OPACITY
                        && !UiPropLayoutDependency.affectsLayout(target.type(), destination.property()))))
                throw new IllegalArgumentException("Missing or incompatible native scalar destination");
            var receipt = retained.remove(new DeclarationKey(owner, admission.localId()));
            if (receipt != null) {
                if (!declaration.equals(receipt.admission().descriptor())
                        || !owner.ownsDetachedScalar(runtime, admission.localId(), declaration, receipt.writer()))
                    throw new IllegalArgumentException("Changed or stale retained scalar receipt");
                writers[i] = receipt.writer();
            }
            var replacement = replacing.remove(new DeclarationKey(owner, admission.localId()));
            if (replacement != null) {
                var old = replacement.admission();
                if (old.descriptor().destination() != destination || old.descriptor().equals(declaration)
                        || !owner.ownsDetachedScalar(runtime, admission.localId(), old.descriptor(), replacement.writer()))
                    throw new IllegalArgumentException("Changed destination or stale scalar replacement receipt");
                predecessors[i] = replacement;
            }
            var claim = replacement == null ? writers[i] : replacement.writer();
            UiComponentFloatBinding.requireScalarDestinationAvailable(target, destination, claim);
            owner.validateDetachedMount(runtime, admission.localId(), declaration, claim, false);
            if (claim == null) owner.requireNewDetachedScalar(declaration);
        }
        if (!retained.isEmpty() || !replacing.isEmpty())
            throw new IllegalArgumentException("Missing retained or replacement declaration");
        int[] created = new int[admissions.size()];
        int createdCount = 0;
        try {
            for (int i = 0; i < admissions.size(); i++) {
                var admission = admissions.get(i);
                if (runtime.treeRevision() != tree || !admission.owner().ownsRoot(admission.target())
                        || !runtime.isScalarReservationTargetCurrent(admission.target(), admission.owner().instanceId()))
                    throw new IllegalStateException("Scalar admission tree changed");
                if (writers[i] != null) continue;
                var predecessor = predecessors[i];
                if (predecessor != null) {
                    var reservation = admission.owner().reserveDetachedReplacement(runtime, admission.localId(),
                            predecessor.admission().descriptor(), predecessor.writer(), admission.descriptor());
                    prepared[i] = reservation;
                    writers[i] = reservation.writer();
                } else {
                    writers[i] = admission.owner().bindDetachedScalar(runtime, admission.localId(), admission.descriptor(),
                            preparingCandidate);
                    created[createdCount++] = i;
                }
            }
            return new PreparedBatch(runtime, tree, admissions, retiring, writers, prepared, created, createdCount);
        } catch (RuntimeException | Error failure) {
            releaseReservations(admissions, writers, prepared, created, createdCount, failure);
            throw failure;
        }
    }

    /** Same-turn reservation; not a transferable capability or an asynchronous publication. */
    static final class PreparedBatch implements AutoCloseable {
        private final Thread owner = Thread.currentThread();
        private final UiRuntime runtime;
        private final long tree;
        private final List<Admission> admissions;
        private final List<Removal> retiring;
        private final UiComponentFloatBinding[] writers;
        private final List<UiComponentFloatBinding> accepted;
        private final UiMountedState.Binding.PreparedReplacement[] prepared;
        private final int[] created;
        private final int createdCount;
        private boolean finished;

        private PreparedBatch(UiRuntime runtime, long tree, List<Admission> admissions, List<Removal> retiring,
                UiComponentFloatBinding[] writers, UiMountedState.Binding.PreparedReplacement[] prepared,
                int[] created, int createdCount) {
            this.runtime = runtime;
            this.tree = tree;
            this.admissions = admissions;
            this.retiring = retiring;
            this.writers = writers;
            this.accepted = List.of(writers);
            this.prepared = prepared;
            this.created = created;
            this.createdCount = createdCount;
        }

        /**
         * Validates all transfers before retiring any predecessor. The final owner predicate must
         * not mutate source state, tree or queue. A denied or failed preparation consumes and releases
         * the batch; the destructive phase retains the existing no-interleaving contract of prepared transfers.
         *
         * @return exact committed writers in request order
         * @throws PublicationRevoked if the final owner predicate denies admission
         * @throws IllegalStateException if the batch was consumed or its tree is stale
         */
        List<UiComponentFloatBinding> commit(java.util.function.BooleanSupplier stillAdmitted) {
            return commit(stillAdmitted, false);
        }

        private List<UiComponentFloatBinding> commit(java.util.function.BooleanSupplier stillAdmitted,
                boolean fallbacksStaged) {
            requireOwner();
            if (finished) throw new IllegalStateException("Scalar batch already consumed");
            try {
                if (!runtime.isTreePublicationCurrent(tree)) throw new IllegalStateException("Scalar admission tree changed");
                for (var removal : retiring) validateRemoval(runtime, removal);
                for (var reservation : prepared) if (reservation != null) reservation.prepareCommit();
                if (stillAdmitted != null && !stillAdmitted.getAsBoolean()) throw new PublicationRevoked();
                if (!runtime.isTreePublicationCurrent(tree)) throw new IllegalStateException("Scalar admission tree changed");
                // The final predicate is the last external callback. Check the entire batch again
                // before transferring the first receipt, rather than discovering a stale later
                // transfer after a predecessor has already been retired.
                for (var removal : retiring) validateRemoval(runtime, removal);
                for (int i = 0; i < admissions.size(); i++) {
                    var reservation = prepared[i];
                    if (reservation != null) {
                        reservation.validatePreparedCommit();
                        continue;
                    }
                    var admission = admissions.get(i);
                    var target = admission.target();
                    var descriptor = admission.descriptor();
                    if (!admission.owner().ownsRoot(target) || !runtime.isScalarReservationTargetCurrent(target, admission.owner().instanceId())
                            || !admission.owner().ownsDetachedScalar(runtime, admission.localId(), descriptor, writers[i])
                            || !(target.props().get(descriptor.destination().property()) instanceof Float value)
                            || !Float.isFinite(value))
                        throw new IllegalStateException("Scalar admission receipt changed");
                    UiComponentFloatBinding.requireScalarDestinationAvailable(target, descriptor.destination(), writers[i]);
                }
            } catch (RuntimeException | Error failure) {
                finished = true;
                releaseReservations(admissions, writers, prepared, created, createdCount, failure);
                throw failure;
            }
            finished = true;
            for (var reservation : prepared) if (reservation != null) reservation.commit();
            for (var removal : retiring) {
                var receipt = removal.receipt();
                var old = receipt.admission();
                old.owner().retireDetachedScalar(old.descriptor(), receipt.writer());
                if (!fallbacksStaged)
                    old.target().patchFloatProp(old.descriptor().destination().property(), removal.fallback());
            }
            return accepted;
        }

        private void requireOwner() {
            if (Thread.currentThread() != owner) throw new IllegalStateException("Scalar batch owner thread required");
        }

        @Override public void close() {
            requireOwner();
            if (finished) return;
            finished = true;
            releaseReservations(admissions, writers, prepared, created, createdCount, null);
        }
    }

    /** Reverse-order rollback; a cleanup failure must not prevent release of later reservations. */
    private static void releaseReservations(List<Admission> admissions, UiComponentFloatBinding[] writers,
            UiMountedState.Binding.PreparedReplacement[] prepared, int[] created, int createdCount, Throwable failure) {
        Throwable primary = failure;
        for (int i = prepared.length - 1; i >= 0; i--) {
            if (prepared[i] == null) continue;
            try {
                prepared[i].close();
            } catch (RuntimeException | Error cleanup) {
                if (primary == null) primary = cleanup;
                else if (cleanup != primary) primary.addSuppressed(cleanup);
            }
        }
        for (int j = createdCount - 1; j >= 0; j--) {
            int i = created[j];
            var admission = admissions.get(i);
            try {
                admission.owner().retireDetachedScalar(admission.descriptor(), writers[i]);
            } catch (RuntimeException | Error cleanup) {
                if (primary == null) primary = cleanup;
                else if (cleanup != primary) primary.addSuppressed(cleanup);
            }
        }
        if (failure == null && primary != null) {
            if (primary instanceof RuntimeException error) throw error;
            throw (Error) primary;
        }
    }

    private static void validateRemoval(UiRuntime runtime, Removal removal) {
        var receipt = removal.receipt();
        var old = receipt.admission();
        var owner = old.owner();
        var target = old.target();
        var destination = old.descriptor().destination();
        if (!owner.ownsRoot(target) || !runtime.isScalarReservationTargetCurrent(target, owner.instanceId())
                || owner.view().mountedBinding() != owner
                || !owner.ownsDetachedScalar(runtime, old.localId(), old.descriptor(), receipt.writer())
                || !(target.props().get(destination.property()) instanceof Float))
            throw new IllegalArgumentException("Stale scalar removal receipt or destination");
        UiComponentFloatBinding.requireScalarDestinationAvailable(target, destination, receipt.writer());
    }

}
