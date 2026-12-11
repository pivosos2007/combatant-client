/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Analytic shape-clip contract. Included only by COMBATANT_ANALYTIC_CLIP variants. */
#include <combatant:shaders/ui/includes/ui_geometry.glsl>

const float COMBATANT_CLIP_RECT = 0.0;
const float COMBATANT_CLIP_ROUNDED = 1.0;
const float COMBATANT_CLIP_CHAMFER = 2.0;
const float COMBATANT_CLIP_CIRCLE = 3.0;
const float COMBATANT_CLIP_QUAD = 4.0;
const float COMBATANT_CLIP_SQUIRCLE = 5.0;
const float COMBATANT_CLIP_POLYGON_BASE = 8.0;

#ifdef COMBATANT_CLIP_READ_TABLE
#include <combatant:shaders/ui/includes/ui_clip_table.glsl>
#else
const int COMBATANT_MAX_ANALYTIC_CLIPS = 8;
layout (std140) uniform UIClip {
    vec4 uClipHeader; // x = primitive count
    vec4 uClipKinds[2];
    vec4 uClipBounds[COMBATANT_MAX_ANALYTIC_CLIPS];
    vec4 uClipParams0[COMBATANT_MAX_ANALYTIC_CLIPS];
    vec4 uClipParams1[COMBATANT_MAX_ANALYTIC_CLIPS];
    vec4 uClipParams2[COMBATANT_MAX_ANALYTIC_CLIPS];
    vec4 uClipParams3[COMBATANT_MAX_ANALYTIC_CLIPS];
};

#define COMBATANT_CLIP_KIND(i) uClipKinds[(i) / 4][(i) % 4]
#define COMBATANT_CLIP_BOUNDS(i) uClipBounds[i]
#define COMBATANT_CLIP_PARAMS0(i) uClipParams0[i]
#define COMBATANT_CLIP_PARAMS1(i) uClipParams1[i]
#define COMBATANT_CLIP_PARAMS2(i) uClipParams2[i]
#define COMBATANT_CLIP_PARAMS3(i) uClipParams3[i]

int combatantClipCount() {
    return clamp(int(uClipHeader.x + 0.5), 0, COMBATANT_MAX_ANALYTIC_CLIPS);
}
#endif

vec2 combatantLogicalFragCoord() {
    vec2 framebuffer = max(uScreen.xy, vec2(1.0));
    vec2 logical = max(uScreen.zw, vec2(1.0));
    vec2 logicalScale = logical / framebuffer;
#ifdef COMBATANT_CLIP_NATIVE_COORDS
#ifdef VULKAN
    // Native Vulkan graphics uses a positive-height viewport and an upper-left fragment origin.
    return uLayer.xy + gl_FragCoord.xy * logicalScale;
#endif
#endif
    return vec2(
        uLayer.x + gl_FragCoord.x * logicalScale.x,
        uLayer.y + uLayer.w - gl_FragCoord.y * logicalScale.y
    );
}

float combatantRectSdf(vec2 p, vec2 halfSize) {
    vec2 q = abs(p) - halfSize;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0));
}

vec2 combatantClipPolygonPoint(int vertex, vec4 xs0, vec4 ys0, vec4 xs1, vec4 ys1) {
    if (vertex < 4) return vec2(xs0[vertex], ys0[vertex]);
    return vec2(xs1[vertex - 4], ys1[vertex - 4]);
}

float combatantClipPolygonDistance(int clip, int count, vec2 p) {
    float minDistance2 = 1e20;
    bool inside = false;
    vec4 xs0 = COMBATANT_CLIP_PARAMS0(clip);
    vec4 ys0 = COMBATANT_CLIP_PARAMS1(clip);
    vec4 xs1 = vec4(0.0);
    vec4 ys1 = vec4(0.0);
    if (count > 4) {
        xs1 = COMBATANT_CLIP_PARAMS2(clip);
        ys1 = COMBATANT_CLIP_PARAMS3(clip);
    }
    vec2 a = combatantClipPolygonPoint(count - 1, xs0, ys0, xs1, ys1);
    for (int i = 0; i < count; i++) {
        vec2 b = combatantClipPolygonPoint(i, xs0, ys0, xs1, ys1);
        vec2 edge = b - a;
        vec2 delta = p - a;
        vec2 nearest = delta - edge * clamp(dot(delta, edge) / max(dot(edge, edge), 1e-20), 0.0, 1.0);
        minDistance2 = min(minDistance2, dot(nearest, nearest));
        // Half-open crossing rule avoids counting a shared vertex twice.
        if ((a.y > p.y) != (b.y > p.y)) {
            if (p.x < a.x + (p.y - a.y) * edge.x / edge.y) inside = !inside;
        }
        a = b;
    }
    return sqrt(minDistance2) * (inside ? -1.0 : 1.0);
}

float combatantClipPrimitiveDistance(int index, vec2 logicalPosition) {
    vec4 bounds = COMBATANT_CLIP_BOUNDS(index);
    vec2 size = max(bounds.zw, vec2(0.0001));
    vec2 halfSize = size * 0.5;
    vec2 p = logicalPosition - (bounds.xy + halfSize);
    float kind = COMBATANT_CLIP_KIND(index);

    if (kind < 0.5) return combatantRectSdf(p, halfSize);
    if (kind < 1.5) return roundedCornersSdf(p, halfSize, normalizeRadii(COMBATANT_CLIP_PARAMS0(index), size));
    if (kind < 2.5) {
        vec4 cutX = clamp(COMBATANT_CLIP_PARAMS0(index), 0.0, size.x);
        vec4 cutY = clamp(COMBATANT_CLIP_PARAMS1(index), 0.0, size.y);
        return chamferSdf(p, halfSize, cutX, cutY);
    }
    if (kind < 3.5) return length(p) - min(halfSize.x, halfSize.y);
    if (kind == COMBATANT_CLIP_SQUIRCLE) return squircleSdf(p, halfSize, COMBATANT_CLIP_PARAMS0(index).x);
    if (kind > COMBATANT_CLIP_POLYGON_BASE) {
        int count = clamp(int(kind - COMBATANT_CLIP_POLYGON_BASE), 3, 8);
        return combatantClipPolygonDistance(index, count, logicalPosition - bounds.xy);
    }
    vec4 xs = COMBATANT_CLIP_PARAMS0(index);
    vec4 ys = COMBATANT_CLIP_PARAMS1(index);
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
    int count = combatantClipCount();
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
