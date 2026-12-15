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
    private final List<String> componentPath;
    private final List<NamedDeclaration> requested;
    private List<PendingRemoval> removals;
    private List<Live> live;
    private enum AdmissionState { PENDING, SETTLED, REJECTED }

    private AdmissionState admissionState;
    private UiScriptDataStore.Snapshot authorizedSnapshot;

    private UiScriptScalarMount(UiScriptRenderResult.Publication publication, UiMountedState.Binding mounted,
                                String rootKey, List<String> componentPath, List<NamedDeclaration> requested,
                                List<Live> live, List<PendingRemoval> removals) {
        this.publication = publication;
        this.mounted = mounted;
        this.rootKey = rootKey;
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
        if (previous != null && !previous.componentPath.equals(path)) {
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
            var node = resolveNode(runtime.root(), definition.path());
            if (node == null) {
                identities.add(null);
                continue;
            }
            UiComponentIdentity match = null;
            for (var identity : node.componentIdentities()) {
                if (!identity.componentType().equals(definition.componentType())
                        || !identity.localKey().equals(definition.localKey())) continue;
                if (match != null) throw new IllegalArgumentException("Ambiguous scalar component identity");
                match = identity;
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
            if (!binding.ownsRoot(resolveNode(runtime.root(), definition.path())))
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
            if (!paths.add(projection.path()) || props.containsKey(projection.prop()))
                throw new IllegalArgumentException("Duplicate mounted scalar projection");
            var source = projection.source();
            var owner = source.mountedBinding();
            if (owner == null) return null;
            if (!owner.ownsRoot(resolveNode(runtime.root(), projection.path())))
                throw new IllegalArgumentException("Foreign mounted scalar projection");
            if (owners.put(owner, Boolean.TRUE) != null)
                throw new IllegalArgumentException("Duplicate mounted scalar source");
            var snapshot = source.snapshot();
            if (snapshot == null) return null;
            entries.add(new CapturedSource(projection, snapshot));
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
            if (grants.putIfAbsent(grant.path(), grant) != null || sources.put(owner, Boolean.TRUE) != null)
                throw new IllegalArgumentException("Duplicate scalar source authorization");
        }
        var next = new ArrayList<UiScriptScalarMount>();
        for (var located : locateDeclarations(result.root())) {
            var path = located.path();
            var old = oldByPath.remove(path);
            next.add(prepareAuthorizedSet(old, runtime, result, supportedPublication, grants.remove(path), path,
                    located.declarations()));
        }
        // Preserve the previous document order for removals, not HashMap iteration order.
        for (var old : previous) {
            var path = old.componentPath;
            if (oldByPath.remove(path) == null || old.live.isEmpty()) continue;
            var current = resolveNode(runtime.root(), path);
            var authored = resolveSpec(result.root(), path);
            if (!old.mounted.ownsRoot(current) || authored == null
                    || !retainsAncestors(runtime.root(), result.root(), path)
                    || !current.key().equals(authored.key())) continue;
            next.add(prepareAuthorizedSet(old, runtime, result, supportedPublication, grants.remove(path), path, List.of()));
        }
        if (next.stream().noneMatch(UiScriptScalarMount::pending))
            for (var set : next) set.authorizedSnapshot = null;
        return List.copyOf(next);
    }

    private static UiScriptScalarMount prepareAuthorizedSet(UiScriptScalarMount previous, UiRuntime runtime,
            UiScriptRenderResult result, boolean supportedPublication, SourceAuthorization grant,
            List<String> path, List<NamedDeclaration> declarations) {
        if (grant == null || !retainsAncestors(runtime.root(), result.root(), path))
            throw new IllegalArgumentException("Scalar component requires its exact source and retained ancestors");
        var prepared = prepareComponentSet(previous, runtime, grant.source(), result, supportedPublication, path, declarations);
        if (prepared == null) throw new IllegalStateException("Authorized scalar set was not prepared");
        prepared.authorizedSnapshot = grant.observed();
        return prepared;
    }

    private static HashMap<List<String>, UiScriptScalarMount> indexSets(List<UiScriptScalarMount> sets) {
        var index = new HashMap<List<String>, UiScriptScalarMount>();
        for (var set : List.copyOf(sets)) {
            if (index.putIfAbsent(set.componentPath, set) != null)
                throw new IllegalArgumentException("Duplicate scalar component path");
        }
        return index;
    }

    /** Transfers receipts after successful tree reconciliation, before admission of the next ACK. */
    static void retireDocumentAfterCommit(List<UiScriptScalarMount> previous, List<UiScriptScalarMount> next,
            UiRuntime runtime, UiNodeSpec authored) {
        var byPath = indexSets(next);
        for (var old : previous) old.retireAfterCommit(byPath.get(old.componentPath), runtime, authored);
    }

    private static List<LocatedDeclaration> locateDeclarations(UiNodeSpec root) {
        var found = new ArrayList<LocatedDeclaration>();
        locateDeclarations(root, new ArrayList<>(), found, MAX_ADMISSIONS);
        return found;
    }

    /** Bound the total number of programs, not just component roots, before admission. */
    private static int locateDeclarations(UiNodeSpec node, ArrayList<String> path,
                                           ArrayList<LocatedDeclaration> found, int remaining) {
        if (node == null) return remaining;
        var declarations = UiScriptScalarDeclaration.decodeSet(node.metadata());
        if (!declarations.isEmpty()) {
            if (declarations.size() > remaining) throw new IllegalArgumentException("Scalar document declaration capacity");
            remaining -= declarations.size();
            found.add(new LocatedDeclaration(List.copyOf(path), declarations));
        }
        for (var child : node.children()) {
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
        if (previous != null && !previous.componentPath.equals(componentPath))
            throw new IllegalArgumentException("Scalar component publication path changed");
        if (declarations.size() > UiScalarProperty.values().length)
            throw new IllegalArgumentException("Scalar component destination capacity");
        var requested = List.copyOf(declarations);
        var document = result.root();
        var next = resolveSpec(document, componentPath);
        var current = resolveNode(runtime.root(), componentPath);
        boolean retained = previous != null && previous.mounted.ownsRoot(current) && next != null
                && UiComponentIdentity.siblingKey(previous.rootKey).equals(UiComponentIdentity.siblingKey(next.key()));
        var live = retained ? previous.live : List.<Live>of();
        if (requested.isEmpty() && (live.isEmpty() || !previous.rootKey.equals(next.key()))) return null;
        var publication = result.publication();
        if (!supportedPublication || publication == null || publication.generation() <= 0
                || publication.instance() <= 0 || publication.revision() <= 0 || next == null
                || !document.isDetachedSnapshot() || !next.isDetachedSnapshot())
            throw new IllegalArgumentException("Native scalar requires a detached tracked component publication");
        var mounted = source == null ? null : source.mountedBinding();
        if (mounted == null || !mounted.ownsRoot(current) || !current.key().equals(next.key()))
            throw new IllegalArgumentException("Native scalar requires the mounted source of the addressed component");
        if (retained && (previous.mounted != mounted || source != previous.source()))
            throw new IllegalArgumentException("Retained scalar source cannot be replaced");
        if (!live.isEmpty() && !previous.rootKey.equals(next.key()))
            throw new IllegalArgumentException("Scalar replacement requires the same live root");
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
        return new UiScriptScalarMount(publication, mounted, next.key(), componentPath, requested, live,
                List.copyOf(removals));
    }

    private static UiNodeSpec resolveSpec(UiNodeSpec node, List<String> path) {
        for (String key : path) {
            if (node == null) return null;
            UiNodeSpec match = null;
            String sibling = UiComponentIdentity.siblingKey(key);
            for (var child : node.children()) {
                if (!UiComponentIdentity.siblingKey(child.key()).equals(sibling)) continue;
                if (match != null) throw new IllegalArgumentException("Ambiguous scalar component path");
                match = child;
            }
            node = match != null && match.key().equals(key) ? match : null;
        }
        return node;
    }

    private static UiNode resolveNode(UiNode node, List<String> path) {
        for (String key : path) {
            if (node == null) return null;
            UiNode match = null;
            String sibling = UiComponentIdentity.siblingKey(key);
            for (var child : node.children()) {
                if (!child.siblingKey().equals(sibling)) continue;
                if (match != null) throw new IllegalArgumentException("Ambiguous mounted scalar component path");
                match = child;
            }
            node = match != null && match.key().equals(key) ? match : null;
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
        var root = resolveNode(runtime.root(), componentPath);
        var authoredTarget = resolveSpec(authored, componentPath);
        if (!(next != null && next.componentPath.equals(componentPath) && next.live == live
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
        boolean admitted = false;
        try {
            for (var set : sets) {
                if (set.admissionState == AdmissionState.REJECTED)
                    throw new IllegalStateException("Scalar publication rejected");
                if (set.pending() && set.authorizedSnapshot == null)
                    throw new IllegalStateException("Scalar publication has no source authorization");
                if (set.authorizedSnapshot != null && set.source().snapshot() != set.authorizedSnapshot)
                    throw new IllegalStateException("Scalar source changed after publication authorization");
                var root = resolveNode(runtime.root(), set.componentPath);
                if (set.source().mountedBinding() != set.mounted || !set.mounted.ownsRoot(root)
                        || !set.rootKey.equals(root.key()))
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
            var writers = reconcileAll(runtime, requests, retained, retired, replacements, () -> {
                for (var set : sets) {
                    if (set.authorizedSnapshot != null && !set.source().isPublished(set.authorizedSnapshot))
                        return false;
                }
                return stillAdmitted == null || stillAdmitted.getAsBoolean();
            });
            var result = new ArrayList<List<UiComponentFloatBinding>>(sets.size());
            int offset = 0;
            for (var set : sets) {
                var group = writers.subList(offset, offset + set.requested.size());
                var next = new ArrayList<Live>(group.size());
                for (int i = 0; i < group.size(); i++) next.add(new Live(set.requested.get(i), group.get(i)));
                set.live = List.copyOf(next);
                set.removals = List.of();
                result.add(List.copyOf(group));
                offset += group.size();
            }
            var published = List.copyOf(result);
            admitted = true;
            return published;
        } finally {
            for (var set : sets) {
                set.admissionState = admitted ? AdmissionState.SETTLED : AdmissionState.REJECTED;
                set.authorizedSnapshot = null;
            }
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
        if (admissions.isEmpty() && retained.isEmpty() && retiring.isEmpty() && replacing.isEmpty()) {
            if (stillAdmitted != null && !stillAdmitted.getAsBoolean()) throw new PublicationRevoked();
            return List.of();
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
            if (!owner.ownsRoot(target) || !inDocument(runtime, target)
                    || owner.view().mountedBinding() != owner || owner.view().snapshot() == null)
                throw new IllegalArgumentException("Scalar admission target or source retired");
            if (removedKeys.contains(new DeclarationKey(owner, admission.localId())))
                throw new IllegalArgumentException("Removed scalar identity also requested in next batch");
            if (!identities.computeIfAbsent(owner.instanceId(), ignored -> new HashSet<>()).add(admission.localId()))
                throw new IllegalArgumentException("Duplicate scalar declaration identity: " + admission.localId());
            var destination = declaration.destination();
            if (!destinations.computeIfAbsent(target, ignored -> EnumSet.noneOf(UiScalarProperty.class)).add(destination))
                throw new IllegalArgumentException("Duplicate scalar destination: " + destination.property());
            if (!(target.props().get(destination.property()) instanceof Float value) || !Float.isFinite(value)
                    || (destination != UiScalarProperty.RUNTIME_OPACITY
                        && !UiPropLayoutDependency.affectsLayout(target.type(), destination.property())))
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
        List<UiComponentFloatBinding> accepted;
        try {
            for (int i = 0; i < admissions.size(); i++) {
                var admission = admissions.get(i);
                if (runtime.treeRevision() != tree || !admission.owner().ownsRoot(admission.target())
                        || !inDocument(runtime, admission.target()))
                    throw new IllegalStateException("Scalar admission tree changed");
                if (writers[i] != null) continue;
                var predecessor = predecessors[i];
                if (predecessor != null) {
                    var reservation = admission.owner().reserveDetachedReplacement(runtime, admission.localId(),
                            predecessor.admission().descriptor(), predecessor.writer(), admission.descriptor());
                    prepared[i] = reservation;
                    writers[i] = reservation.writer();
                } else {
                    writers[i] = admission.owner().bindDetachedScalar(runtime, admission.localId(), admission.descriptor());
                    created[createdCount++] = i;
                }
            }
            if (runtime.treeRevision() != tree) throw new IllegalStateException("Scalar admission tree changed");
            for (var removal : retiring) validateRemoval(runtime, removal);
            for (var reservation : prepared) if (reservation != null) reservation.prepareCommit();
            accepted = List.of(writers);
            // No old scope has been retired yet. Use the same rollback as reservation failures.
            if (stillAdmitted != null && !stillAdmitted.getAsBoolean()) throw new PublicationRevoked();
            if (runtime.treeRevision() != tree) throw new IllegalStateException("Scalar admission tree changed");
        } catch (RuntimeException | Error failure) {
            for (int i = prepared.length - 1; i >= 0; i--) {
                if (prepared[i] == null) continue;
                try {
                    prepared[i].close();
                } catch (RuntimeException | Error cleanup) {
                    if (cleanup != failure) failure.addSuppressed(cleanup);
                }
            }
            for (int j = createdCount - 1; j >= 0; j--) {
                int i = created[j];
                var admission = admissions.get(i);
                try {
                    admission.owner().retireDetachedScalar(admission.descriptor(), writers[i]);
                } catch (RuntimeException | Error cleanup) {
                    if (cleanup != failure) failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
        for (var reservation : prepared) if (reservation != null) reservation.commit();
        for (var removal : retiring) {
            var receipt = removal.receipt();
            var old = receipt.admission();
            old.owner().retireDetachedScalar(old.descriptor(), receipt.writer());
            old.target().patchFloatProp(old.descriptor().destination().property(), removal.fallback());
        }
        return accepted;
    }

    private static void validateRemoval(UiRuntime runtime, Removal removal) {
        var receipt = removal.receipt();
        var old = receipt.admission();
        var owner = old.owner();
        var target = old.target();
        var destination = old.descriptor().destination();
        if (!owner.ownsRoot(target) || !inDocument(runtime, target)
                || owner.view().mountedBinding() != owner
                || !owner.ownsDetachedScalar(runtime, old.localId(), old.descriptor(), receipt.writer())
                || !(target.props().get(destination.property()) instanceof Float))
            throw new IllegalArgumentException("Stale scalar removal receipt or destination");
        UiComponentFloatBinding.requireScalarDestinationAvailable(target, destination, receipt.writer());
    }

    private static boolean inDocument(UiRuntime runtime, UiNode node) {
        while (node != runtime.root()) {
            var parent = node.parent();
            if (parent == null || !parent.children().contains(node)) return false;
            node = parent;
        }
        return true;
    }
}
