/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.renderer.ui.runtime.render.UiShapePaintAdmission;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialSpec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Owner-side candidate projection for explicitly admitted, keyed surface subtrees. */
public final class UiScriptSurfaceTree {
    private static final Set<String> NATIVE_SLOTS = Set.of("backgroundMaterial", "backgroundPaint",
            "backdropBlur", "blurMask", "borderPaint");
    private static final Set<String> DECLARATIONS = Set.of("overrides", "backdropBlur", "gradientPaint");

    private UiScriptSurfaceTree() { }

    /** Validate root-only routes before lowering any declaration. Descendants must not
     * contain surface declarations that would otherwise be silently discarded. */
    static void requireRootOnly(UiNodeSpec root, Set<String> allowedRootDeclarations) {
        requireRootOnly(Objects.requireNonNull(root, "script root"), allowedRootDeclarations, 0);
    }

    private static void requireRootOnly(UiNodeSpec node, Set<String> allowed, int depth) {
        requireDetachedNode(node, depth);
        for (String declaration : DECLARATIONS) {
            if (node.metadata().containsKey(declaration) && (depth != 0 || !allowed.contains(declaration))) {
                throw new IllegalArgumentException("Surface declaration '" + declaration
                        + "' requires its own owner route at node '" + node.key() + "', depth " + depth);
            }
        }
        for (var child : node.children()) requireRootOnly(child, allowed, depth + 1);
    }

    private static void requireDetachedNode(UiNodeSpec node, int depth) {
        if (depth > UiScriptPacket.MAX_DEPTH || !node.isDetachedSnapshot()) {
            throw new IllegalArgumentException("Surface projection requires a bounded detached candidate");
        }
        if (node.type() == UiNodeType.SHAPE && node.props().containsKey("material")) {
            throw new IllegalArgumentException("Direct native shape material slot at node '" + node.key() + "'");
        }
        for (String slot : NATIVE_SLOTS) {
            if (node.props().containsKey(slot)) {
                throw new IllegalArgumentException("Direct native surface slot '" + slot
                        + "' at node '" + node.key() + "', depth " + depth);
            }
        }
    }

    /**
     * One reconciliation segment. Paths include the root, and preserve the exact key
     * and node type rather than a child index or a delimiter-joined string.
     * Only the document root may be unkeyed on a path to an admitted surface.
     */
    public record Segment(String key, UiNodeType type) {
        public Segment {
            Objects.requireNonNull(key, "node key");
            Objects.requireNonNull(type, "node type");
        }
    }

    /**
     * The exact material admission used to describe this surface to the script, if any,
     * independently admitted current-target backdrop capture, box and shape paint slots. The owner constructs
     * these grants from its current generation; the script never receives them.
     */
    public record Grant(UiMaterialContract.Admission<? extends UiMaterialSpec.Content> material,
                        boolean backdrop, boolean backgroundPaint, boolean borderPaint,
                        boolean shapeFill, boolean shapeStroke) { }

    /**
     * Projects the existing material, blur and gradient declarations in one detached tree. Only
     * paths present in {@code grants} may declare a surface; grants do not inherit down
     * the tree. Unused grants are allowed for conditional children. Paths with empty
     * or duplicate sibling keys cannot acquire a surface. A document root may be unkeyed.
     * Direct native-slot injection is rejected even in unadmitted branches.
     * Background gradient and content material on the same node are refused until
     * the material backend exposes exact combined-paint capability. Independent
     * border paint and backdrop capture may coexist with a box material. Shape materials
     * use the same exact owner admission and native shape classification; an independently
     * admitted stroke gradient is legal, but variable-stop fill and box backdrop are not.
     *
     * <p>Call on the owner publication lane with grants from the exact candidate's owner
     * generation. This does not resolve class styles, acquire a GPU lease, mutate a
     * mounted node, or acknowledge a worker result. The owner must still validate
     * generation, capture permission and resolved styles before reconcile/ACK. A failure
     * discards the entire candidate. Unchanged detached subtrees are shared by identity;
     * modified ancestors become native shells and must not enter the detached packet bank.</p>
     *
     * @param registry exact document asset registry
     * @param root original detached candidate
     * @param grants owner-local permissions keyed by complete root-to-node paths
     * @return projected native candidate, or the same detached root if nothing changed
     * @throws IllegalArgumentException for invalid grants, nodes, declarations or ambiguous paths
     * @throws NullPointerException for null required inputs
     */
    public static UiNodeSpec project(UiAssetRegistry registry, UiNodeSpec root,
                                     Map<List<Segment>, Grant> grants) {
        return prepare(registry, root, grants).root();
    }

    /** Snapshot trusted paths before a detached evaluation can be dispatched. */
    static Map<List<Segment>, Grant> snapshotGrants(Map<List<Segment>, Grant> grants) {
        var snapshot = new HashMap<List<Segment>, Grant>();
        for (var entry : Objects.requireNonNull(grants, "surface grants").entrySet()) {
            var path = List.copyOf(entry.getKey());
            if (path.isEmpty() || path.size() > UiScriptPacket.MAX_DEPTH + 1) {
                throw new IllegalArgumentException("Invalid surface grant path length");
            }
            for (int i = 1; i < path.size(); i++) {
                if (path.get(i).key().isBlank()) throw new IllegalArgumentException("Unkeyed surface grant path");
            }
            if (snapshot.putIfAbsent(path, Objects.requireNonNull(entry.getValue(), "surface grant")) != null) {
                throw new IllegalArgumentException("Duplicate surface grant path");
            }
        }
        return Map.copyOf(snapshot);
    }

    /**
     * Describes only the material families admitted at the given keyed paths. The
     * detached record is informational, not a grant. It may be shared across all
     * evaluations of this revision, including conditional and virtual children.
     */
    static Map<String, Object> describeMaterials(long revision, Map<List<Segment>, Grant> grants) {
        var entries = new ArrayList<Map<String, Object>>();
        var paths = new ArrayList<>(grants.keySet());
        paths.sort((left, right) -> {
            for (int i = 0; i < Math.min(left.size(), right.size()); i++) {
                int order = left.get(i).key().compareTo(right.get(i).key());
                if (order == 0) order = left.get(i).type().name().compareTo(right.get(i).type().name());
                if (order != 0) return order;
            }
            return Integer.compare(left.size(), right.size());
        });
        var described = new IdentityHashMap<UiMaterialContract.Admission<?>, Map<String, Object>>();
        for (var path : paths) {
            var admission = grants.get(path).material();
            if (admission == null) continue;
            var metadata = described.computeIfAbsent(admission, UiScriptMaterialMetadata::describe);
            var segments = path.stream().map(segment -> Map.of("key", segment.key(),
                    "type", segment.type().name().toLowerCase(java.util.Locale.ROOT))).toList();
            entries.add(Map.of("path", segments, "material", metadata));
        }
        // A later definition callback must not leave an earlier description stale.
        for (var admission : described.keySet()) admission.requireCurrent();
        var result = UiScriptSnapshot.capture(Map.of("revision", revision, "entries", entries));
        new UiScriptPacket().measureDetachedField(result);
        return result;
    }

    /**
     * Captures each exact material's texture registrations once per owner surface grant revision.
     * Conditional grants must also have their required providers registered, although their
     * content may still be pending. No request metadata or GPU resource is resolved here.
     */
    static Map<UiMaterialContract.Admission<?>, UiRetainedMaterial.ResourceGrants> captureResources(
            UiAssetRegistry registry, Map<List<Segment>, Grant> grants) {
        var result = new IdentityHashMap<UiMaterialContract.Admission<?>, UiRetainedMaterial.ResourceGrants>();
        for (var grant : grants.values()) {
            var admission = grant.material();
            if (admission != null && !result.containsKey(admission))
                result.put(admission, UiRetainedMaterial.ResourceGrants.capture(registry, admission));
        }
        for (var grantsForMaterial : result.values()) {
            if (!grantsForMaterial.isCurrent())
                throw new IllegalArgumentException("Surface resource authority changed during capture");
        }
        return Collections.unmodifiableMap(result);
    }

    /** Owner-confined native projection, never a worker packet or a mounted resource lease. */
    static Prepared prepare(UiAssetRegistry registry, UiNodeSpec root, Map<List<Segment>, Grant> grants) {
        return prepare(registry, root, grants, null);
    }

    /**
     * Projects the detached root under the original deferred grant revision. A non-null
     * resource map is exact and complete; candidates cannot recapture replacement providers.
     * Null retains the synchronous projection contract.
     */
    static Prepared prepare(UiAssetRegistry registry, UiNodeSpec root, Map<List<Segment>, Grant> grants,
            Map<UiMaterialContract.Admission<?>, UiRetainedMaterial.ResourceGrants> resources) {
        Objects.requireNonNull(registry, "document registry");
        Objects.requireNonNull(root, "script root");
        Set<UiMaterialContract.Admission<?>> used = Collections.newSetFromMap(new IdentityHashMap<>());
        var result = projectNode(registry, root, snapshotGrants(grants), resources, new ArrayList<>(), true, used);
        // A later sibling's admission policy may revoke an earlier material while
        // preparing the same candidate. Never return that partially stale candidate.
        for (var admission : used) admission.requireCurrent();
        // Deferred evaluations can read metadata for a conditional grant even when
        // its surface was not emitted. Validate every described family, not only
        // the materials instantiated by this candidate.
        if (resources != null) {
            for (var grant : resources.values()) {
                if (!grant.isCurrent())
                    throw new IllegalArgumentException("Surface resource authority changed during projection");
            }
        }
        return new Prepared(registry, root, result, List.copyOf(used), resources);
    }

    /**
     * Owner-local projection of one exact detached root. The detached proof remains
     * available for window and scalar admission; the native root is used only for
     * reconciliation. Neither native properties nor this handle may enter the lane packet.
     *
     * @param registry exact document asset registry
     * @param source original detached root, by identity
     * @param root projected native root for that source
     * @param used material admissions exercised by the projection
     * @param resources exact deferred resource grants, or null for a synchronous projection
     */
    record Prepared(UiAssetRegistry registry, UiNodeSpec source, UiNodeSpec root,
                    List<UiMaterialContract.Admission<?>> used,
                    Map<UiMaterialContract.Admission<?>, UiRetainedMaterial.ResourceGrants> resources) {
        /** Returns the native root only for its exact detached window proof. */
        UiNodeSpec rootFor(UiNodeSpec detached) {
            if (source != detached) throw new IllegalArgumentException("Foreign surface projection");
            return root;
        }

        /** Revalidates resolved slots and owner policies against a borrowed candidate.
         * Admission callbacks must not mutate native state.
         */
        boolean admits(UiNode candidate) {
            if (!matches(root, candidate)) return false;
            try {
                if (resources == null) {
                    for (var admission : used) admission.requireCurrent();
                } else {
                    for (var grant : resources.values()) if (!grant.isCurrent()) return false;
                }
                return true;
            } catch (IllegalArgumentException rejected) {
                return false;
            }
        }

        private boolean matches(UiNodeSpec spec, UiNode node) {
            if (node == null || !spec.key().equals(node.key()) || spec.type() != node.type()) return false;
            // An unchanged detached subtree contains no projected native slots.
            if (spec.isDetachedSnapshot()) return true;
            for (String slot : NATIVE_SLOTS) {
                if (spec.props().containsKey(slot) && spec.props().get(slot) != node.props().get(slot))
                    return false;
            }
            if (spec.props().containsKey("backdropBlur") && node.style().liquidGlass()) return false;
            if (spec.props().get("backgroundMaterial") instanceof UiRetainedMaterial<?> material
                    && !material.admitsPublication(registry)) return false;
            if (spec.type() == UiNodeType.SHAPE) {
                if (spec.props().get("material") instanceof UiRetainedMaterial<?> material
                        && (node.props().get("material") != material || !material.admitsPublication(registry)))
                    return false;
                for (String slot : List.of("fill", "stroke")) {
                    if (spec.props().get(slot) instanceof UiGradientDescriptor.Binding gradient
                            && node.props().get(slot) != gradient) return false;
                }
            }
            if (node.children().size() != spec.children().size()) return false;
            for (int i = 0; i < spec.children().size(); i++) {
                if (!matches(spec.children().get(i), node.children().get(i))) return false;
            }
            return true;
        }
    }

    private static UiNodeSpec projectNode(UiAssetRegistry registry, UiNodeSpec node,
            Map<List<Segment>, Grant> grants,
            Map<UiMaterialContract.Admission<?>, UiRetainedMaterial.ResourceGrants> resources,
            ArrayList<Segment> path, boolean stable, Set<UiMaterialContract.Admission<?>> used) {
        requireDetachedNode(node, path.size());
        path.add(new Segment(node.key(), node.type()));
        try {
            boolean material = node.metadata().containsKey("overrides");
            boolean blur = node.metadata().containsKey("backdropBlur");
            boolean gradient = node.metadata().containsKey("gradientPaint");
            UiNodeSpec projected = node;
            if (material || blur || gradient) {
                var grant = stable ? grants.get(path) : null;
                if (grant == null || (material && grant.material() == null) || (blur && !grant.backdrop())) {
                    throw new IllegalArgumentException("Surface declaration lacks an exact owner grant at " + path);
                }
                var resourceGrants = material && resources != null ? resources.get(grant.material()) : null;
                if (material && resources != null && resourceGrants == null)
                    throw new IllegalArgumentException("Surface material lacks its captured resource authority at " + path);
                if (material && gradient && node.metadata().get("gradientPaint") instanceof Map<?, ?> slots
                        && slots.containsKey(node.type() == UiNodeType.SHAPE ? "fill" : "background")) {
                    throw new IllegalArgumentException("Material and gradient fill require combined native paint admission at " + path);
                }
                // Each decoder receives the same original detached node. Native
                // intermediate shells must never be treated as script input.
                var painted = gradient ? UiScriptGradients.projectNode(node, grant.backgroundPaint(),
                        grant.borderPaint(), grant.shapeFill(), grant.shapeStroke()) : node;
                if (node.type() == UiNodeType.SHAPE) {
                    if (blur) throw new IllegalArgumentException("Box backdrop is not admitted on SHAPE at " + path);
                    projected = material ? projectShapeMaterial(registry, grant.material(), node, painted, resourceGrants) : painted;
                    if (material) used.add(grant.material());
                } else {
                    if (material) {
                        projected = UiScriptSurface.projectNode(registry, grant.material(), node, resourceGrants);
                        used.add(grant.material());
                    } else if (blur) {
                        projected = UiScriptBackdropBlur.projectNode(node);
                    }
                    if (painted != node) {
                        if (projected == node) projected = painted;
                        else {
                            var props = new HashMap<>(projected.props().values());
                            if (painted.props().containsKey("backgroundPaint")) {
                                props.put("backgroundPaint", painted.props().get("backgroundPaint"));
                            }
                            if (painted.props().containsKey("borderPaint")) {
                                props.put("borderPaint", painted.props().get("borderPaint"));
                            }
                            projected = new UiNodeSpec(node.key(), node.type(), new UiProps(props), node.style(),
                                    node.styleClass(), node.inlineStyle(), node.events(), node.metadata(), node.children());
                        }
                    }
                }
            }

            var children = node.children();
            if (children.isEmpty()) return projected;
            // Duplicate keys are ambiguous even when the colliding node kinds differ.
            Set<String> duplicate = Set.of();
            if (stable && children.size() > 1) {
                var seen = new HashSet<String>();
                var collisions = new HashSet<String>();
                for (var child : children) {
                    if (!seen.add(child.key())) collisions.add(child.key());
                }
                duplicate = collisions;
            }
            ArrayList<UiNodeSpec> changed = null;
            for (int i = 0; i < children.size(); i++) {
                var child = children.get(i);
                boolean childStable = stable && !child.key().isBlank() && !duplicate.contains(child.key());
                var next = projectNode(registry, child, grants, resources, path, childStable, used);
                if (next != child) {
                    if (changed == null) changed = new ArrayList<>(children);
                    changed.set(i, next);
                }
            }
            if (changed == null) return projected;
            return new UiNodeSpec(projected.key(), projected.type(), projected.props(), projected.style(),
                    projected.styleClass(), projected.inlineStyle(), projected.events(), projected.metadata(), changed);
        } finally {
            path.removeLast();
        }
    }

    /** Combines already validated shape stroke paint with the exact material admission.
     * The detached source, not a projected shell, supplies the material overrides. */
    private static <T extends UiMaterialSpec.Content> UiNodeSpec projectShapeMaterial(
            UiAssetRegistry registry, UiMaterialContract.Admission<T> admission,
            UiNodeSpec source, UiNodeSpec painted, UiRetainedMaterial.ResourceGrants resourceGrants) {
        UiShapePaintAdmission.requireMaterial(painted.props());
        var instance = UiScriptMaterials.instantiate(admission, source.metadata().get("overrides"));
        var binding = new UiRetainedMaterial<>(registry, admission, instance, resourceGrants);
        var props = new HashMap<>(painted.props().values());
        props.put("material", binding);
        return new UiNodeSpec(source.key(), source.type(), new UiProps(props), source.style(),
                source.styleClass(), source.inlineStyle(), source.events(), source.metadata(), source.children());
    }
}
