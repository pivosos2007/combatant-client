/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialSpec;

import java.util.HashMap;
import java.util.Objects;
import java.util.Set;

/** Owner-side composition of the existing retained background and backdrop routes on one root. */
public final class UiScriptSurface {
    private static final Set<String> RESERVED_PROPS = Set.of("material");

    private UiScriptSurface() { }

    /**
     * Opts a synchronous presentation into both owner-selected content material and
     * current-target backdrop filtering. Define once per owner generation; the supplied
     * owner must have admitted backdrop capture independently of material input policy.
     * The script receives only detached material metadata. Either modifier may be omitted.
     *
     * @param presentation synchronous detached script component
     * @param registry exact document asset registry
     * @param admission exact current material admission, also used to describe the material
     * @param <T> native content material value type
     * @return component producing one native publication candidate, without mounting it
     * @throws IllegalArgumentException if the material admission or authored data is invalid
     * @throws NullPointerException if a required argument is null
     */
    public static <T extends UiMaterialSpec.Content> UiComponent<UiScriptRenderContext> bind(
            UiScriptComponent presentation, UiAssetRegistry registry, UiMaterialContract.Admission<T> admission) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(registry, "document registry");
        var metadata = UiScriptMaterialMetadata.describe(Objects.requireNonNull(admission, "owner admission"));
        return context -> {
            admission.requireCurrent();
            var props = UiScriptPresentation.authoredProps(context, RESERVED_PROPS, "surface");
            props.put("material", metadata);
            return project(registry, admission, UiScriptPresentation.render(presentation, context, props));
        };
    }

    /**
     * Resolves both declarations against the same detached root before reconciliation.
     * Neither projector consumes the other's native result. Only the known native slots
     * are combined; no arbitrary prop patch, registry lookup, capture or GPU acquisition
     * is performed. An absent declaration removes that slot from the next candidate;
     * an explicit empty material override record selects native defaults. Other root
     * declarations, descendant declarations and direct native slots are rejected.
     *
     * <p>Call on the owner publication lane after admitting current-target backdrop
     * capture and checking the candidate generation. The owner still owns generation,
     * resolved class-style admission and the final reconcile/ACK transaction. A failure
     * here returns no candidate and must not acknowledge or replace the mounted root.</p>
     *
     * @param registry exact document asset registry
     * @param admission same exact material authority used for the script's metadata
     * @param root original detached script candidate
     * @param <T> native content material value type
     * @return original root if neither declaration is present, otherwise a native shell
     * @throws IllegalArgumentException if either declaration, root or authority is invalid
     * @throws NullPointerException if a required argument is null
     */
    public static <T extends UiMaterialSpec.Content> UiNodeSpec project(UiAssetRegistry registry,
            UiMaterialContract.Admission<T> admission, UiNodeSpec root) {
        UiScriptSurfaceTree.requireRootOnly(root, Set.of("overrides", "backdropBlur"));
        return projectNode(registry, admission, root);
    }

    /** Local lowering for the keyed tree route; never traverses or consumes child declarations. */
    static <T extends UiMaterialSpec.Content> UiNodeSpec projectNode(UiAssetRegistry registry,
            UiMaterialContract.Admission<T> admission, UiNodeSpec root) {
        return projectNode(registry, admission, root, null);
    }

    /** Local lowering with the same grant revision's resource authority, when deferred. */
    static <T extends UiMaterialSpec.Content> UiNodeSpec projectNode(UiAssetRegistry registry,
            UiMaterialContract.Admission<T> admission, UiNodeSpec root,
            UiRetainedMaterial.ResourceGrants resourceGrants) {
        Objects.requireNonNull(registry, "document registry");
        Objects.requireNonNull(admission, "owner admission").requireCurrent();
        boolean material = root.metadata().containsKey("overrides");
        boolean blur = root.metadata().containsKey("backdropBlur");
        if (material || blur) {
            switch (root.type()) {
                case PANEL, ROW, COLUMN, STACK -> { }
                default -> throw new IllegalArgumentException("Unsupported surface root: " + root.type());
            }
            if (root.props().bool("materialRippleSurface", false)) {
                throw new IllegalArgumentException("Conflicting surface route");
            }
        }
        var blurred = UiScriptBackdropBlur.projectNode(root);
        var painted = material ? UiScriptMaterials.projectBackgroundNode(registry, admission,
                root, root.metadata().get("overrides"), resourceGrants) : root;
        UiNodeSpec result;
        if (!material) result = blurred;
        else if (!blur) result = painted;
        else {
            var props = new HashMap<>(painted.props().values());
            props.put("backdropBlur", blurred.props().get("backdropBlur"));
            if (blurred.props().containsKey("blurMask")) props.put("blurMask", blurred.props().get("blurMask"));
            result = new UiNodeSpec(root.key(), root.type(), new UiProps(props), root.style(), root.styleClass(),
                    root.inlineStyle(), root.events(), root.metadata(), root.children());
        }
        admission.requireCurrent();
        return result;
    }
}
