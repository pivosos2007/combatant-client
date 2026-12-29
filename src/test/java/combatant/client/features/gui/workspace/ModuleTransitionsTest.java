/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleTransitionsTest {
    @Test
    void subcategoryIndicatorIsTwoFullMovingBoxesRatherThanSplitHalves() {
        UiNodeSpec rootSpec = new UiNodeSpec("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(
                new UiNodeSpec("groups:test", UiNodeType.SCROLL, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(
                        new UiNodeSpec("groups:test:strip", UiNodeType.STACK, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(
                                new UiNodeSpec("groups:test:a", UiNodeType.BUTTON,
                                        new UiProps(Map.of("stateValues", Map.of("selected", true))),
                                        UiStyle.DEFAULT, "", List.of()),
                                new UiNodeSpec("groups:test:b", UiNodeType.BUTTON,
                                        new UiProps(Map.of("stateValues", Map.of("selected", false))),
                                        UiStyle.DEFAULT, "", List.of())
                        ))
                ))
        ));
        UiNode root = UiNode.fromSpec(rootSpec);
        UiNode strip = find(root, "groups:test:strip");
        UiNode firstTab = find(root, "groups:test:a");
        UiNode secondTab = find(root, "groups:test:b");
        assertNotNull(strip);
        assertNotNull(firstTab);
        assertNotNull(secondTab);
        strip.setBounds(new UiBounds(100f, 50f, 200f, 20f));
        firstTab.setBounds(new UiBounds(110f, 50f, 40f, 20f));
        secondTab.setBounds(new UiBounds(170f, 50f, 50f, 20f));

        ModuleTransitions transitions = new ModuleTransitions();
        transitions.selectGroup(secondTab, 0L);
        Map<String, Map<String, ?>> patches = new HashMap<>();
        transitions.patchIndicators(patches, 165_000_000L);

        Map<String, ?> geometry = patches.get("groups:test:indicator");
        assertNotNull(geometry);
        @SuppressWarnings("unchecked")
        Map<String, Number> trail = (Map<String, Number>) geometry.get("first");
        @SuppressWarnings("unchecked")
        Map<String, Number> lead = (Map<String, Number>) geometry.get("second");
        assertNotNull(trail);
        assertNotNull(lead);
        float trailLeft = trail.get("x").floatValue();
        float trailWidth = trail.get("width").floatValue();
        float leadLeft = lead.get("x").floatValue();
        float leadWidth = lead.get("width").floatValue();
        assertEquals(20f, trail.get("height").floatValue(), 0.0001f);
        assertEquals(20f, lead.get("height").floatValue(), 0.0001f);
        // Both moving shapes keep their authored full box sizes instead of being chopped into
        // halves of one stretched rectangle.
        assertTrue(trailWidth > 40f && trailWidth < 45f, "trail width " + trailWidth);
        assertTrue(leadWidth > 48f && leadWidth <= 50f, "lead width " + leadWidth);
        assertTrue(leadLeft > trailLeft + 40f, "lead travels ahead of trail");
        float gap = leadLeft - (trailLeft + trailWidth);
        float smoothing = ((Number) geometry.get("smoothing")).floatValue();
        assertTrue(smoothing > gap * 0.5f, "smooth-min radius must bridge the lobes");
        assertTrue(smoothing > 5f && smoothing < 8f, "smoothing " + smoothing);
        assertEquals(patches.get("groups:test:indicator"), patches.get("groups:test:tint"));
    }


    @Test
    void choiceTransitionPaintsMovingGradientAcrossTheLabelsThemselves() {
        Map<String, Object> labelProps = new HashMap<>();
        labelProps.put("selectGradient", true);
        labelProps.put("textGradient", true);
        labelProps.put("gradientAngle", 0);
        labelProps.put("optionAccent", "#FF00FF00");
        labelProps.put("optionMuted", "#80FFFFFF");
        UiNodeSpec rootSpec = new UiNodeSpec("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(
                new UiNodeSpec("mode:option:a", UiNodeType.BUTTON,
                        new UiProps(Map.of("stateValues", Map.of("selected", false))), UiStyle.DEFAULT, "", List.of(
                        new UiNodeSpec("mode:option:a:label", UiNodeType.TEXT, new UiProps(labelProps),
                                UiStyle.DEFAULT, "", List.of()))),
                new UiNodeSpec("mode:option:b", UiNodeType.BUTTON,
                        new UiProps(Map.of("stateValues", Map.of("selected", true))), UiStyle.DEFAULT, "", List.of(
                        new UiNodeSpec("mode:option:b:label", UiNodeType.TEXT, new UiProps(labelProps),
                                UiStyle.DEFAULT, "", List.of()))),
                new UiNodeSpec("mode:option:c", UiNodeType.BUTTON,
                        new UiProps(Map.of("stateValues", Map.of("selected", false))), UiStyle.DEFAULT, "", List.of(
                        new UiNodeSpec("mode:option:c:label", UiNodeType.TEXT, new UiProps(labelProps),
                                UiStyle.DEFAULT, "", List.of())))
        ));
        UiNode root = UiNode.fromSpec(rootSpec);
        UiNode oldLabel = find(root, "mode:option:a:label");
        UiNode newLabel = find(root, "mode:option:b:label");
        assertNotNull(oldLabel);
        assertNotNull(newLabel);
        oldLabel.setBounds(new UiBounds(0f, 0f, 30f, 10f));
        newLabel.setBounds(new UiBounds(50f, 0f, 30f, 10f));

        ModuleTransitions transitions = new ModuleTransitions();
        transitions.selectOption("mode", "a", "b", 0L);
        Map<String, Map<String, ?>> startPatches = new HashMap<>();
        transitions.patchOptions(root, startPatches, 0L);
        Map<String, ?> oldStart = startPatches.get("mode:option:a:label");
        Map<String, ?> newStart = startPatches.get("mode:option:b:label");
        assertNotNull(oldStart, "old label must carry the leaving side of the gradient");
        assertNotNull(newStart, "new label must carry the arriving side of the gradient");
        assertEquals(oldStart.get("gradientStartColor"), oldStart.get("gradientEndColor"));
        assertEquals("#FF00FF00", oldStart.get("gradientStartColor"));
        assertEquals(newStart.get("gradientStartColor"), newStart.get("gradientEndColor"));
        assertEquals("#80FFFFFF", newStart.get("gradientStartColor"));
        assertFalse(startPatches.containsKey("mode:option:c:label"), "neighbor labels must not animate");

        Map<String, Map<String, ?>> patches = new HashMap<>();
        transitions.patchOptions(root, patches, 110_000_000L);
        Map<String, ?> oldPatch = patches.get("mode:option:a:label");
        Map<String, ?> newPatch = patches.get("mode:option:b:label");
        assertNotNull(oldPatch, "old label must carry the leaving side of the gradient");
        assertNotNull(newPatch, "new label must carry the arriving side of the gradient");
        assertTrue(!oldPatch.get("gradientStartColor").equals(oldPatch.get("gradientEndColor")),
                "old label text itself must be a horizontal gradient at mid-sweep");
        assertTrue(!newPatch.get("gradientStartColor").equals(newPatch.get("gradientEndColor")),
                "new label text itself must be a horizontal gradient at mid-sweep");
        assertFalse(patches.containsKey("mode:option:c:label"), "neighbor labels must stay untouched");

        Map<String, Map<String, ?>> endPatches = new HashMap<>();
        transitions.patchOptions(root, endPatches, 220_000_000L);
        Map<String, ?> oldEnd = endPatches.get("mode:option:a:label");
        Map<String, ?> newEnd = endPatches.get("mode:option:b:label");
        assertNotNull(oldEnd);
        assertNotNull(newEnd);
        assertEquals("#80FFFFFF", oldEnd.get("gradientStartColor"));
        assertEquals(oldEnd.get("gradientStartColor"), oldEnd.get("gradientEndColor"));
        assertEquals("#FF00FF00", newEnd.get("gradientStartColor"));
        assertEquals(newEnd.get("gradientStartColor"), newEnd.get("gradientEndColor"));
        assertFalse(endPatches.containsKey("mode:option:c:label"), "neighbor labels stay untouched at end");
    }

    private static UiNode find(UiNode node, String key) {
        if (node == null) return null;
        if (key.equals(node.key())) return node;
        for (UiNode child : node.children()) {
            UiNode found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }
}
