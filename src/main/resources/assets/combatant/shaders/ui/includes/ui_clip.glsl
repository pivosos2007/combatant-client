/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Analytic shape-clip contract. Included only by COMBATANT_ANALYTIC_CLIP variants. */
#include <combatant:shaders/ui/includes/ui_geometry.glsl>

const int COMBATANT_MAX_ANALYTIC_CLIPS = 4;
const float COMBATANT_CLIP_RECT = 0.0;
const float COMBATANT_CLIP_ROUNDED = 1.0;
const float COMBATANT_CLIP_CHAMFER = 2.0;
const float COMBATANT_CLIP_CIRCLE = 3.0;
const float COMBATANT_CLIP_QUAD = 4.0;

layout (std140) uniform UIClip {
    vec4 uClipHeader; // x = primitive count
    vec4 uClipKinds;
    vec4 uClipBounds[COMBATANT_MAX_ANALYTIC_CLIPS];
    vec4 uClipParams0[COMBATANT_MAX_ANALYTIC_CLIPS];
    vec4 uClipParams1[COMBATANT_MAX_ANALYTIC_CLIPS];
};

vec2 combatantLogicalFragCoord() {
    vec2 framebuffer = max(uScreen.xy, vec2(1.0));
    vec2 logical = max(uScreen.zw, vec2(1.0));
    vec2 logicalScale = logical / framebuffer;
    return vec2(
        uLayer.x + gl_FragCoord.x * logicalScale.x,
        uLayer.y + uLayer.w - gl_FragCoord.y * logicalScale.y
    );
}

float combatantRectSdf(vec2 p, vec2 halfSize) {
    vec2 q = abs(p) - halfSize;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0));
}

float combatantClipPrimitiveDistance(int index, vec2 logicalPosition) {
    vec4 bounds = uClipBounds[index];
    vec2 size = max(bounds.zw, vec2(0.0001));
    vec2 halfSize = size * 0.5;
    vec2 p = logicalPosition - (bounds.xy + halfSize);
    float kind = uClipKinds[index];

    if (kind < 0.5) return combatantRectSdf(p, halfSize);
    if (kind < 1.5) return roundedCornersSdf(p, halfSize, normalizeRadii(uClipParams0[index], size));
    if (kind < 2.5) {
        vec4 cutX = clamp(uClipParams0[index], 0.0, size.x);
        vec4 cutY = clamp(uClipParams1[index], 0.0, size.y);
        return chamferSdf(p, halfSize, cutX, cutY);
    }
    if (kind < 3.5) return length(p) - min(halfSize.x, halfSize.y);
    vec4 xs = uClipParams0[index];
    vec4 ys = uClipParams1[index];
    vec2 local = logicalPosition - bounds.xy;
    vec2 e0 = vec2(xs.y - xs.x, ys.y - ys.x);
    vec2 e1 = vec2(xs.z - xs.y, ys.z - ys.y);
    float winding = sign(e0.x * e1.y - e0.y * e1.x);
    float distance = -1e20;
    for (int i = 0; i < 4; i++) {
        int next = (i + 1) % 4;
        vec2 a = vec2(xs[i], ys[i]);
        vec2 edge = vec2(xs[next], ys[next]) - a;
        vec2 delta = local - a;
        distance = max(distance, -winding * (edge.x * delta.y - edge.y * delta.x) / max(length(edge), 0.0001));
    }
    return distance;
}

float combatantClipDistance(vec2 logicalPosition) {
    int count = clamp(int(uClipHeader.x + 0.5), 0, COMBATANT_MAX_ANALYTIC_CLIPS);
    if (count == 0) return -1e20;
    // Most controls have one active rounded/rect clip: no per-pixel loop.
    float distanceToIntersection = combatantClipPrimitiveDistance(0, logicalPosition);
    if (count == 1) return distanceToIntersection;
    for (int i = 1; i < count; i++) {
        distanceToIntersection = max(distanceToIntersection,
                combatantClipPrimitiveDistance(i, logicalPosition));
    }
    return distanceToIntersection;
}

float combatantClipCoverage(float clipDistance, vec2 logicalScale) {
    float aa = max(max(logicalScale.x, logicalScale.y), max(fwidth(clipDistance) * 0.75, 0.0001));
    return clamp(0.5 - clipDistance / aa, 0.0, 1.0);
}
