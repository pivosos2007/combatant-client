/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** A reusable declaration, not a mounted instance. Context types belong to the author. */
@FunctionalInterface
public interface UiComponent<C> {
    UiNodeSpec render(C context);

    /** Reuse a component with a different typed input contract. Define once, not per frame. */
    default <P> UiComponent<P> mapContext(Function<? super P, ? extends C> projection) {
        Objects.requireNonNull(projection, "projection");
        return context -> render(projection.apply(context));
    }

    /** Compose a new presentation around the existing root; the wrapper owns its returned tree. */
    default UiComponent<C> wrap(RootWrapper<? super C> wrapper) {
        Objects.requireNonNull(wrapper, "wrapper");
        return context -> Objects.requireNonNull(wrapper.wrap(context,
                Objects.requireNonNull(render(context), "component root")), "wrapper root");
    }

    /** Introduce a parent-local semantic identity using the same UTF-16 grammar as ui.component. */
    default UiComponent<C> named(String type, Function<? super C, String> localKey) {
        String prefix = UiComponentRoots.prefix(type);
        Objects.requireNonNull(localKey, "localKey");
        return context -> UiComponentRoots.identify(prefix, localKey.apply(context), render(context));
    }

    @FunctionalInterface
    interface RootWrapper<C> {
        UiNodeSpec wrap(C context, UiNodeSpec root);
    }
}

/** Shared Java authoring path; parsing and mounted lifetime remain in UiComponentIdentity. */
final class UiComponentRoots {
    private static final String PREFIX = "@component:";

    private UiComponentRoots() { }

    static String prefix(String type) {
        Objects.requireNonNull(type, "component type");
        String prefix = PREFIX + type.length() + ':' + type + ':';
        // Validate through the existing native parser, including the JS whitespace rules.
        UiComponentIdentity.siblingKey(prefix + "0::");
        return prefix;
    }

    static UiNodeSpec identify(String prefix, String localKey, UiNodeSpec root) {
        Objects.requireNonNull(root, "component root");
        String local = localKey == null ? "" : localKey;
        String key = prefix + local.length() + ':' + local + ':';
        if (UiComponentIdentity.isSemanticKey(root.key())) {
            UiComponentIdentity.siblingKey(root.key());
            key += root.key();
        }
        return copy(root, key, root.children(), root.isDetachedSnapshot());
    }

    /** Validate and extract the outer parent-local key using the native parser. */
    static String localKey(String key) {
        if (!UiComponentIdentity.isSemanticKey(key)) return key;
        String outer = UiComponentIdentity.siblingKey(key);
        int colon = outer.indexOf(':', PREFIX.length());
        int typeLength = Integer.parseInt(outer, PREFIX.length(), colon, 10);
        int localLengthEnd = outer.indexOf(':', colon + 1 + typeLength + 1);
        return outer.substring(localLengthEnd + 1, outer.length() - 1);
    }

    /** Preserve detachment only if both the shell and every supplied child are detached. */
    static UiNodeSpec withChildren(UiNodeSpec shell, List<UiNodeSpec> children) {
        if (children.isEmpty() && shell.children().isEmpty()) return shell;
        boolean detached = shell.isDetachedSnapshot();
        if (detached) {
            for (UiNodeSpec child : children) {
                if (!child.isDetachedSnapshot()) {
                    detached = false;
                    break;
                }
            }
        }
        return copy(shell, shell.key(), children, detached);
    }

    private static UiNodeSpec copy(UiNodeSpec root, String key, List<UiNodeSpec> children, boolean detached) {
        if (detached) {
            return UiNodeSpec.fromDetachedSnapshot(key, root.type(), root.props(), root.style(),
                    root.styleClass(), root.inlineStyle(), root.events(), root.metadata(), children);
        }
        return new UiNodeSpec(key, root.type(), root.props(), root.style(), root.styleClass(),
                root.inlineStyle(), root.events(), root.metadata(), children);
    }
}
