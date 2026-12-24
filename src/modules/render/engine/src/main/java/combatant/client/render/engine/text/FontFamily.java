/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.text;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class FontFamily {
    public enum Origin { RESOURCE, SYSTEM, FILE }

    public record Id(Origin origin, String namespace, String family) {
        public Id {
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(namespace, "namespace");
            family = Objects.requireNonNull(family, "family").trim().toLowerCase(Locale.ROOT);
        }

        public String persistentId() {
            return origin.name().toLowerCase(Locale.ROOT) + ":" + namespace + ":" + family;
        }

        public static Id of(FontFace face) {
            return switch (face.source()) {
                case FontFace.Resource resource -> new Id(Origin.RESOURCE, resource.id().getNamespace(), face.info.family());
                case FontFace.SystemFile file -> new Id(Origin.SYSTEM, "", face.info.family());
                case FontFace.ExternalFile file -> new Id(Origin.FILE, "", face.info.family());
            };
        }
    }

    private final Id id;
    private final String name;
    private final List<FontFace> faces;

    FontFamily(Id id, List<FontFace> faces) {
        this.id = id;
        this.faces = faces.stream().sorted(Comparator.comparing(face -> face.source().toString())).toList();
        this.name = this.faces.getFirst().info.family();
    }

    public Id id() { return id; }
    public String getName() { return name; }
    public List<FontFace> faces() { return faces; }

    public FontFace get(FontInfo request) {
        return get(request, null);
    }

    FontFace get(FontInfo request, FontFace.Purpose purpose) {
        FontFace best = null;
        int bestWidth = Integer.MAX_VALUE;
        int bestStyle = Integer.MAX_VALUE;
        int bestWeight = Integer.MAX_VALUE;
        for (FontFace face : faces) {
            if (purpose != null && face.purpose() != purpose) continue;
            FontInfo candidate = face.info;
            int width = directionalRank(candidate.width(), request.width(), 5);
            int style = styleRank(candidate.style(), request.style());
            int weight = weightRank(candidate.weight(), request.weight());
            if (width < bestWidth || width == bestWidth && (style < bestStyle
                    || style == bestStyle && weight < bestWeight)) {
                best = face;
                bestWidth = width;
                bestStyle = style;
                bestWeight = weight;
            }
        }
        return best;
    }

    FontFace accessibleFace(FontFace ordinary, int authoredWeight) {
        if (authoredWeight >= 600 || ordinary.info.weight() >= 600) return ordinary;
        int target = authoredWeight < 400 ? 500 : 600;
        FontInfo base = ordinary.info;
        FontFace heavier = null;
        int best = Integer.MAX_VALUE;
        for (FontFace candidate : faces) {
            FontInfo info = candidate.info;
            if (candidate.purpose() != FontFace.Purpose.TEXT || info.style() != base.style()
                    || info.width() != base.width() || info.weight() <= base.weight()
                    || info.weight() > 700) continue;
            int distance = Math.abs(info.weight() - target);
            // Prefer a heavier face on a tie, but never jump to ExtraBold.
            int rank = distance * 2 + (info.weight() < target ? 1 : 0);
            if (rank < best) {
                heavier = candidate;
                best = rank;
            }
        }
        return heavier != null ? heavier : ordinary;
    }

    List<FontFace> matchingTextFaces(FontInfo request) {
        return faces.stream().filter(face -> face.purpose() == FontFace.Purpose.TEXT)
                .sorted(Comparator.comparingInt((FontFace face) -> directionalRank(face.info.width(), request.width(), 5))
                        .thenComparingInt(face -> styleRank(face.info.style(), request.style()))
                        .thenComparingInt(face -> weightRank(face.info.weight(), request.weight())))
                .toList();
    }

    private static int styleRank(FontInfo.Style actual, FontInfo.Style wanted) {
        if (actual == wanted) return 0;
        return switch (wanted) {
            case NORMAL -> actual == FontInfo.Style.OBLIQUE ? 1 : 2;
            case ITALIC -> actual == FontInfo.Style.OBLIQUE ? 1 : 2;
            case OBLIQUE -> actual == FontInfo.Style.ITALIC ? 1 : 2;
        };
    }

    private static int directionalRank(int actual, int wanted, int pivot) {
        int delta = Math.abs(actual - wanted);
        boolean preferred = wanted <= pivot ? actual <= wanted : actual >= wanted;
        return (preferred ? 0 : 1000) + delta;
    }

    // CSS Fonts: 400–500 first searches upward to 500, then downward, then above 500.
    private static int weightRank(int actual, int wanted) {
        if (wanted < 400 || wanted > 500) return directionalRank(actual, wanted, 500);
        if (actual >= wanted && actual <= 500) return actual - wanted;
        if (actual < wanted) return 1000 + wanted - actual;
        return 2000 + actual - 500;
    }
}
