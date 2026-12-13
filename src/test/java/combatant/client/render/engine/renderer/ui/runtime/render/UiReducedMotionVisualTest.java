/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiReducedMotionVisualTest {
    private static final String PARENT = "@component:5:Outer:1:a:";
    private static final String CHILD = "@component:5:Inner:1:b:";
    private static final Map<String, Object> LINEAR = Map.of(
            "stateMotions", Map.of("hover", Map.of("durationMs", 1000, "easing", "linear")));

    private static UiNodeSpec node(String key, Map<String, ?> props, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.PANEL, new UiProps(props), UiStyle.DEFAULT, "", List.of(children));
    }

    private static UiEnvironment reduced(boolean value) {
        return UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, value);
    }

    private static float sample(UiNode node, long millis) {
        return UiReactiveVisual.signal(node, "hover", millis * 1_000_000L);
    }

    @Test void policyChangeSnapsActiveSignalWithoutRetargetOrTreeRebuild() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(node("surface", LINEAR));
            var surface = runtime.root();
            assertEquals(0.0f, sample(surface, 0));
            surface.state().setHovered(true);
            assertEquals(0.0f, sample(surface, 10));
            assertEquals(0.25f, sample(surface, 260), 0.0001f);
            long tree = runtime.treeRevision();
            long layout = runtime.layoutRevision();
            long program = runtime.renderProgramRevision();
            runtime.setEnvironment(reduced(true));
            assertSame(surface, runtime.root());
            assertEquals(tree, runtime.treeRevision());
            assertEquals(layout, runtime.layoutRevision());
            assertEquals(program, runtime.renderProgramRevision());
            assertEquals(1.0f, sample(surface, 261));
            surface.state().setHovered(false);
            assertEquals(0.0f, sample(surface, 262));
            runtime.setEnvironment(UiEnvironment.EMPTY);
            assertEquals(0.0f, sample(surface, 263));
            surface.state().setHovered(true);
            assertEquals(0.0f, sample(surface, 264));
            assertEquals(0.5f, sample(surface, 764), 0.0001f);
            assertEquals(1.0f, sample(surface, 1264));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void parentOwnedSignalIgnoresContradictoryChildOverride() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(node(PARENT, LINEAR,
                    node(CHILD, Map.of("stateSource", "parent")),
                    node("sibling", Map.of("stateSource", "parent"))));
            var parent = runtime.root();
            var child = parent.children().get(0);
            var sibling = parent.children().get(1);
            var childComponent = child.componentIdentities().getFirst();
            var parentComponent = parent.componentIdentities().getFirst();
            runtime.setComponentEnvironment(childComponent, reduced(true));
            assertEquals(0.0f, sample(child, 0));
            parent.state().setHovered(true);
            assertEquals(0.0f, sample(sibling, 10));
            assertEquals(0.5f, sample(child, 510), 0.0001f);
            assertEquals(0.5f, sample(parent, 510), 0.0001f);
            assertEquals(0.5f, sample(sibling, 510), 0.0001f);

            runtime.setComponentEnvironment(parentComponent, reduced(true));
            runtime.setComponentEnvironment(childComponent, reduced(false));
            assertEquals(1.0f, sample(child, 511));
            assertEquals(1.0f, sample(sibling, 511));
            parent.state().setHovered(false);
            assertEquals(0.0f, sample(child, 512));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void selfOwnedSignalUsesInheritedPolicyAndExplicitFalseMasksParent() {
        var runtime = new UiRuntime();
        try {
            runtime.setEnvironment(reduced(true));
            runtime.setTree(node(PARENT, LINEAR, node(CHILD, LINEAR), node("inherited", LINEAR)));
            var child = runtime.root().children().get(0);
            var inherited = runtime.root().children().get(1);
            runtime.setComponentEnvironment(child.componentIdentities().getFirst(), reduced(false));
            assertEquals(0.0f, sample(child, 0));
            assertEquals(0.0f, sample(inherited, 0));
            child.state().setHovered(true);
            inherited.state().setHovered(true);
            assertEquals(0.0f, sample(child, 10));
            assertEquals(1.0f, sample(inherited, 10));
            assertEquals(0.5f, sample(child, 510), 0.0001f);
            runtime.setComponentEnvironment(child.componentIdentities().getFirst(), UiEnvironment.EMPTY);
            assertEquals(1.0f, sample(child, 511));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void authoredZeroDurationRemainsInstantWithNormalMotion() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(node("surface", Map.of("stateMotions", Map.of("hover", 0))));
            var surface = runtime.root();
            assertEquals(0.0f, sample(surface, 0));
            surface.state().setHovered(true);
            assertEquals(1.0f, sample(surface, 1));
            runtime.setEnvironment(reduced(true));
            runtime.setEnvironment(reduced(false));
            surface.state().setHovered(false);
            assertEquals(0.0f, sample(surface, 2));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void remountedComponentDoesNotInheritRetiredSignalOrOverride() {
        var runtime = new UiRuntime();
        try {
            var spec = UiNodeSpec.root(node(CHILD, LINEAR));
            runtime.setTree(spec);
            var previous = runtime.root().children().getFirst();
            var identity = previous.componentIdentities().getFirst();
            runtime.setComponentEnvironment(identity, reduced(true));
            previous.state().setHovered(true);
            assertEquals(1.0f, sample(previous, 0));
            runtime.setTree(UiNodeSpec.root());
            assertFalse(identity.isMounted());
            runtime.setTree(spec);
            var current = runtime.root().children().getFirst();
            assertNotSame(previous, current);
            assertNotSame(identity, current.componentIdentities().getFirst());
            assertEquals(0.0f, sample(current, 1));
            current.state().setHovered(true);
            assertEquals(0.0f, sample(current, 2));
            assertEquals(0.5f, sample(current, 502), 0.0001f);
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void reactiveColorUsesAuthoritativeTargetOnNextPaint() {
        var runtime = new UiRuntime();
        try {
            runtime.setEnvironment(reduced(true));
            runtime.setTree(node("surface", Map.of("colorReactive", Map.of(
                    "base", 0xff000000, "mix", 0xffffffff, "mixTerms", Map.of("hover", 1.0f)))));
            var surface = runtime.root();
            assertEquals(0xff000000, UiReactiveVisual.color(surface, "color", 0));
            surface.state().setHovered(true);
            assertEquals(0xffffffff, UiReactiveVisual.color(surface, "color", 0));
        } finally {
            runtime.releaseDocument();
        }
    }
}
