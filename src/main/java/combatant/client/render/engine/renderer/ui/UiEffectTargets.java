/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;

/** Logical target identities shared by declaration planning and execution. Both owner and name
 * participate in the RHI pool key. Descriptors carry no physical allocation or frame contents.
 */
final class UiEffectTargets {
    private UiEffectTargets() {}

    enum Attachment {
        MATERIAL_OUTPUT("combatant-ui-material-output", "UI.materialOutput"),
        EFFECTS("combatant-ui-effects", "UI.effects"),
        CAPTURED_SCENE("combatant-ui-glass-source", "UI.glassSource"),
        CURRENT_TARGET_SNAPSHOT("combatant-ui-current-target-snapshot", "UI.currentTargetSnapshot"),
        UI_UNDERLAY("combatant-ui-underlay", "UI.uiUnderlay"),
        GLASS_OVERLAY("combatant-ui-glass-overlay", "UI.glassOverlay"),
        AUXILIARY_TARGET_SNAPSHOT("combatant-ui-auxiliary-target-snapshot", "UI.auxiliaryTargetSnapshot"),
        COMPOSITE_SOURCE("combatant-ui-composite-source", "UI.compositeSource");

        private final String name;
        private final String owner;

        Attachment(String name, String owner) {
            this.name = name;
            this.owner = owner;
        }

        TransientTargetDescriptor descriptor(int width, int height) {
            return TransientTargetDescriptor.frame(name, width, height, false, owner);
        }
    }

    enum Domain {
        CAPTURED_WORLD("captured-world"), UI_UNDERLAY("ui-underlay"),
        CURRENT_TARGET("current-target"), SURFACE("surface");

        final String key;
        private final String[] levelNames = new String[UiBlurQuality.ULTRA.iterations];
        private final String fineHorizontal;
        private final String fineVertical;

        Domain(String key) {
            this.key = key;
            fineHorizontal = "ui-blur-" + key + "-fine-horizontal";
            fineVertical = "ui-blur-" + key + "-fine-vertical";
            for (int level = 0; level < levelNames.length; level++) {
                levelNames[level] = "ui-blur-" + key + "-level-" + level;
            }
        }

        /** Distinct full-size scratch for the two separable passes; neither aliases a pyramid level. */
        TransientTargetDescriptor fineDescriptor(int width, int height, boolean vertical) {
            return TransientTargetDescriptor.frame(vertical ? fineVertical : fineHorizontal,
                    width, height, false, "UiPassCompiler.blur");
        }

        TransientTargetDescriptor descriptor(int framebufferWidth, int framebufferHeight, int level) {
            int divisor = 1 << (level + 1);
            return TransientTargetDescriptor.frame(levelNames[level],
                    Math.max(1, framebufferWidth / divisor), Math.max(1, framebufferHeight / divisor),
                    false, "UiPassCompiler.blur");
        }
    }
}
