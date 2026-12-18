/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.blit;

import combatant.client.render.engine.rhi.RhiCapabilities;

import java.util.Locale;

/**
 * Selects a texture transfer path from request metadata and the copy-image policy.
 * The result is a classification, not a validation of bounds, resource usage or backend support.
 */
public final class RhiCopyPlanner {
    private RhiCopyPlanner() {
    }

    /**
     * Classifies the request without submitting GPU work.
     * Missing or identical views, including distinct views of the same texture, take precedence
     * over conversion. Format or material conversion takes precedence over sample-count handling;
     * a multisample-to-single-sample transfer is classified as a resolve even if its regions differ.
     *
     * @param request the transfer intent; {@code null} is classified as {@link RhiCopyPath#NO_OP}
     * @param capabilities the capability snapshot used for raw image-copy admission, or {@code null}
     *                     to disable that path
     * @return the selected path, which may still be refused by the executing backend
     */
    public static RhiCopyPath plan(RhiCopyRequest request, RhiCapabilities capabilities) {
        if (request == null || request.source() == null || request.destination() == null
                || request.source() == request.destination()
                || request.source().texture() == request.destination().texture()) {
            return RhiCopyPath.NO_OP;
        }
        if (request.materialConversion() || !request.sameFormat()) {
            return RhiCopyPath.SHADER_CONVERSION;
        }
        if (request.sourceSamples() > 1 && request.destinationSamples() == 1) {
            return RhiCopyPath.FRAMEBUFFER_RESOLVE;
        }
        if (request.sourceSamples() != request.destinationSamples()) {
            return RhiCopyPath.SHADER_CONVERSION;
        }
        if (request.scales() || request.filter() == RhiCopyRequest.Filter.LINEAR) {
            return RhiCopyPath.FRAMEBUFFER_BLIT;
        }
        if (copyImageRequested(capabilities) && capabilities != null && capabilities.copyImage()) {
            return RhiCopyPath.GL_COPY_IMAGE;
        }
        return RhiCopyPath.BACKEND_COPY;
    }

    /**
     * Reads the {@code combatant.rhi.copy.glCopyImage} system property for each candidate.
     * The values {@code off}, {@code false} and {@code baseline} disable raw copies;
     * {@code force}, {@code on} and {@code true} bypass the automatic renderer policy.
     * All other values use the automatic policy. The caller must still check copy-image support.
     */
    private static boolean copyImageRequested(RhiCapabilities capabilities) {
        String mode = System.getProperty("combatant.rhi.copy.glCopyImage", "auto")
                .trim().toLowerCase(Locale.ROOT);
        if (mode.equals("off") || mode.equals("false") || mode.equals("baseline")) return false;
        if (mode.equals("force") || mode.equals("on") || mode.equals("true")) return true;
        return capabilities != null && capabilities.copyImageAutoSafe();
    }
}
