/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.UiEffectTargets.Attachment;
import combatant.client.render.engine.renderer.ui.UiEffectTargets.Domain;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Compiler-owned cache of immutable resource declarations. Identity includes the framebuffer
 * extent and the exact first-use order of logical targets. Contains no GPU handles or callbacks;
 * the executor must still acquire the declared resources in the active frame.
 */
final class UiTransientTargetPlan {
    private static final Domain[] DOMAINS = Domain.values();
    private static final Attachment[] ATTACHMENTS = Attachment.values();
    private static final int LEVELS = UiBlurQuality.ULTRA.iterations;
    private static final int BLUR_SLOTS = DOMAINS.length * LEVELS;
    private static final int SLOT_COUNT = BLUR_SLOTS + ATTACHMENTS.length;
    private static final int FRAGMENT_LIMIT = 4;

    private record Fragment(int[] order, List<TransientTargetDescriptor> targets) {}

    private final TransientTargetDescriptor[] descriptors = new TransientTargetDescriptor[SLOT_COUNT];
    private final Fragment[] fragments = new Fragment[FRAGMENT_LIMIT];
    private final int[] order = new int[SLOT_COUNT];
    private final boolean[] seen = new boolean[SLOT_COUNT];
    private int width, height, size, nextFragment;
    private int requests, hits, descriptorsCreated;

    void begin(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid framebuffer extent");
        if (this.width != width || this.height != height) {
            this.width = width;
            this.height = height;
            Arrays.fill(descriptors, null);
            Arrays.fill(fragments, null);
            nextFragment = 0;
        }
        for (int i = 0; i < size; i++) seen[order[i]] = false;
        size = 0;
    }

    void requireBlur(Domain domain, int iterations) {
        int levels = Math.max(1, Math.min(LEVELS, iterations));
        int base = domain.ordinal() * LEVELS;
        for (int i = 0; i < levels; i++) requireSlot(base + i);
    }

    /** Text optics use one scene input; the secondary UI mix is not sampled by the text pipeline. */
    void requireTextSceneBlur(UiBackdropRequest request) {
        if (!request.sceneBlur().enabled()) return;
        Domain domain = switch (request.sceneSource()) {
            case CAPTURED_SCENE, STACKED_LENSES -> Domain.CAPTURED_WORLD;
            case CURRENT_TARGET -> Domain.CURRENT_TARGET;
            case UI_UNDERLAY -> Domain.UI_UNDERLAY;
            case NONE -> null;
        };
        if (domain != null) requireBlur(domain, request.sceneBlur().quality().iterations);
    }

    /** Potential read isolation for captured-scene or underlay text replay. Actual allocation
     * remains on demand and is performed only when the resolved texture aliases an output. */
    void requireTextReplaySnapshot(UiBackdropRequest request) {
        if (!request.requiresCapturedScene() && !request.usesUiUnderlayAsScene()) return;
        require(Attachment.CURRENT_TARGET_SNAPSHOT);
        if (request.sceneBlur().enabled()) requireBlur(Domain.CURRENT_TARGET, request.sceneBlur().quality().iterations);
    }

    void require(Attachment attachment) {
        requireSlot(BLUR_SLOTS + attachment.ordinal());
    }

    private void requireSlot(int slot) {
        if (seen[slot]) return;
        seen[slot] = true;
        order[size++] = slot;
    }

    List<TransientTargetDescriptor> finish() {
        if (size == 0) return List.of();
        requests++;
        for (Fragment fragment : fragments) {
            if (fragment != null && Arrays.equals(order, 0, size, fragment.order(), 0, fragment.order().length)) {
                hits++;
                return fragment.targets();
            }
        }
        ArrayList<TransientTargetDescriptor> targets = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            int slot = order[i];
            TransientTargetDescriptor descriptor = descriptors[slot];
            if (descriptor == null) {
                descriptors[slot] = descriptor = create(slot);
                descriptorsCreated++;
            }
            targets.add(descriptor);
        }
        List<TransientTargetDescriptor> frozen = List.copyOf(targets);
        fragments[nextFragment] = new Fragment(Arrays.copyOf(order, size), frozen);
        nextFragment = (nextFragment + 1) % FRAGMENT_LIMIT;
        return frozen;
    }

    private TransientTargetDescriptor create(int slot) {
        if (slot < BLUR_SLOTS) {
            Domain domain = DOMAINS[slot / LEVELS];
            int level = slot % LEVELS;
            return domain.descriptor(width, height, level);
        }
        Attachment attachment = ATTACHMENTS[slot - BLUR_SLOTS];
        return attachment.descriptor(width, height);
    }

    void resetMetrics() { requests = hits = descriptorsCreated = 0; }
    int requests() { return requests; }
    int hits() { return hits; }
    int descriptorsCreated() { return descriptorsCreated; }
}
