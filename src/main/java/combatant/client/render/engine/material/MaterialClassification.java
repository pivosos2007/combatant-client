/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.material;

/**
 * Producer-side semantic classification independent from texture maps and scalar BRDF values.
 * Domain, traits, routing and provenance are separate inputs; construction does not infer
 * one from another or validate their compatibility.
 *
 * @param domain surface domain; null becomes {@link MaterialDomain#UNKNOWN}
 * @param traitMask bitwise combination of {@link MaterialTrait} bits; retained unchanged
 * @param route submission route; null becomes {@link MaterialSubmissionRoute#COMPATIBILITY}
 * @param source classification provenance; null becomes {@link MaterialResolutionSource#UNKNOWN}
 */
public record MaterialClassification(
        MaterialDomain domain,
        int traitMask,
        MaterialSubmissionRoute route,
        MaterialResolutionSource source
) {
    public static final MaterialClassification UNKNOWN = new MaterialClassification(
            MaterialDomain.UNKNOWN, 0, MaterialSubmissionRoute.COMPATIBILITY, MaterialResolutionSource.UNKNOWN
    );

    public MaterialClassification {
        if (domain == null) domain = MaterialDomain.UNKNOWN;
        if (route == null) route = MaterialSubmissionRoute.COMPATIBILITY;
        if (source == null) source = MaterialResolutionSource.UNKNOWN;
    }

    /**
     * Tests whether a producer trait is present.
     *
     * @param trait trait to test, or null
     * @return true if the trait is non-null and its bit is set
     */
    public boolean has(MaterialTrait trait) {
        return trait != null && (traitMask & trait.bit()) != 0;
    }

    /**
     * Returns a classification with a replacement domain, retaining traits, route and provenance.
     * The submission route is not recomputed.
     *
     * @param newDomain replacement domain; null becomes unknown
     * @return a new classification
     */
    public MaterialClassification withDomain(MaterialDomain newDomain) {
        return new MaterialClassification(newDomain, traitMask, route, source);
    }
}
