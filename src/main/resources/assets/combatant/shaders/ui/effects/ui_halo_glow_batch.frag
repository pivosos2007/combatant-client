#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 1) in vec4 v_Local;
layout(location = 2) in vec4 v_Color;
layout(location = 3) in vec4 v_Rect;
layout(location = 4) in vec4 v_CornerModes;   // radius, phase, variant, checkedMix
layout(location = 5) in vec4 v_CornerExtentX; // translucent, emphasized(checked), rim(0/1/2), reducedMotion

layout(location = 0) out vec4 fragColor;

layout(std140) uniform UIBatch {
    vec4 uScreen; // xy = framebuffer size, zw = logical size
    vec4 uLayer;
};

#include <combatant:shaders/ui/includes/ui_aa.glsl>
#include <combatant:shaders/ui/includes/ui_geometry.glsl>

#ifdef COMBATANT_ANALYTIC_CLIP
#include <combatant:shaders/ui/includes/ui_clip.glsl>
#endif

vec2 warpedLocal(vec4 local) {
    float invW = abs(local.z) > 0.000001 ? local.z : 1.0;
    return local.xy / invW;
}

float haloEase(float t) {
    return 0.5 - 0.5 * cos(t * 6.28318530718);
}

vec3 haloRamp4(vec3 a, vec3 b, vec3 c, vec3 d, float t) {
    float x = clamp(t, 0.0, 1.0) * 3.0;
    if (x < 1.0) return mix(a, b, x);
    if (x < 2.0) return mix(b, c, x - 1.0);
    return mix(c, d, x - 2.0);
}

vec3 haloRamp3(vec3 a, vec3 b, vec3 c, float t) {
    float x = clamp(t, 0.0, 1.0) * 2.0;
    return x < 1.0 ? mix(a, b, x) : mix(b, c, x - 1.0);
}

vec3 haloRamp5(vec3 a, vec3 b, vec3 c, vec3 d, vec3 e, float t) {
    float x = clamp(t, 0.0, 1.0) * 4.0;
    if (x < 1.0) return mix(a, b, x);
    if (x < 2.0) return mix(b, c, x - 1.0);
    if (x < 3.0) return mix(c, d, x - 2.0);
    return mix(d, e, x - 3.0);
}

float haloAxis(float position, float low, float high, float blur) {
    float outside = max(low - position, position - high);
    float reach = max(blur * 2.0, 0.0001);
    return 1.0 - smoothstep(-reach, reach, outside);
}

vec4 haloOver(vec4 dst, vec3 color, float alpha) {
    float a = clamp(alpha, 0.0, 1.0);
    if (a <= 0.0001) return dst;
    float outA = a + dst.a * (1.0 - a);
    if (outA <= 0.00001) return vec4(0.0);
    vec3 rgb = (color * a + dst.rgb * dst.a * (1.0 - a)) / outA;
    return vec4(rgb, outA);
}

vec4 haloBand4(vec4 dst, vec2 p, vec2 origin, vec2 size, float leftPct,
               float width, float height, float bottomOffset, float blur,
               vec3 c0, vec3 c1, vec3 c2, vec3 c3) {
    float left = origin.x + leftPct * size.x;
    float bottom = origin.y + size.y - bottomOffset;
    float top = bottom - height;
    float alpha = haloAxis(p.x, left, left + width, blur) * haloAxis(p.y, top, bottom, blur);
    if (alpha <= 0.0001) return dst;
    float t = (p.x - left) / max(width, 0.0001);
    return haloOver(dst, haloRamp4(c0, c1, c2, c3, t), alpha);
}

vec4 haloBand3(vec4 dst, vec2 p, vec2 origin, vec2 size, float leftPct,
               float width, float height, float bottomOffset, float blur,
               vec3 c0, vec3 c1, vec3 c2) {
    float left = origin.x + leftPct * size.x;
    float bottom = origin.y + size.y - bottomOffset;
    float top = bottom - height;
    float alpha = haloAxis(p.x, left, left + width, blur) * haloAxis(p.y, top, bottom, blur);
    if (alpha <= 0.0001) return dst;
    float t = (p.x - left) / max(width, 0.0001);
    return haloOver(dst, haloRamp3(c0, c1, c2, t), alpha);
}

vec3 haloRimColor(int rim, int layer, float t) {
    const vec3 pink = vec3(1.0, 0.0, 0.5019608);
    const vec3 purple = vec3(0.4745098, 0.15686275, 0.7921569);
    const vec3 cyan = vec3(0.0, 0.8313726, 1.0);
    const vec3 blue = vec3(0.0, 0.4392157, 0.9529412);
    const vec3 warmRed = vec3(1.0, 0.3019608, 0.3019608);
    const vec3 gold = vec3(0.9764706, 0.7960784, 0.15686275);
    if (rim == 1) {
        if (layer == 0) return haloRamp5(vec3(0.0156863, 0.4705882, 0.3411765),
                vec3(0.0196078, 0.5882353, 0.4117647), vec3(0.0627451, 0.7254902, 0.5058824),
                vec3(0.0784314, 0.7215686, 0.6509804), vec3(0.0509804, 0.5803922, 0.5333333), t);
        if (layer == 1) return haloRamp4(vec3(0.2039216, 0.827451, 0.6),
                vec3(0.4313726, 0.9058824, 0.7176471), vec3(0.1764706, 0.8313726, 0.7490196),
                vec3(0.3686275, 0.9215686, 0.8313726), t);
        return haloRamp3(vec3(0.0235294, 0.372549, 0.2745098),
                vec3(0.0156863, 0.4705882, 0.3411765), vec3(0.0588235, 0.4627451, 0.4313726), t);
    }
    if (rim == 2) {
        if (layer == 0) return haloRamp5(vec3(0.6, 0.1058824, 0.1058824),
                vec3(0.8627451, 0.1490196, 0.1490196), vec3(0.8823529, 0.1137255, 0.2823529),
                vec3(0.9568627, 0.2470588, 0.3686275), vec3(0.7450981, 0.0705882, 0.2352941), t);
        if (layer == 1) return haloRamp4(vec3(0.9843137, 0.4431373, 0.5215687),
                vec3(0.9921569, 0.6431373, 0.6862745), vec3(0.972549, 0.4431373, 0.4431373),
                vec3(0.9960784, 0.8039216, 0.827451), t);
        return haloRamp3(vec3(0.4980392, 0.1137255, 0.1137255),
                vec3(0.7254902, 0.1098039, 0.1098039), vec3(0.8627451, 0.1490196, 0.1490196), t);
    }
    if (layer == 0) return haloRamp4(pink, purple, cyan, blue, t);
    if (layer == 1) return haloRamp3(warmRed, gold, pink, t);
    return haloRamp3(blue, cyan, purple, t);
}

vec4 haloBandRim(vec4 dst, vec2 p, vec2 origin, vec2 size, float leftPct,
                 float width, float height, float bottomOffset, float blur, int rim, int layer) {
    float left = origin.x + leftPct * size.x;
    float bottom = origin.y + size.y - bottomOffset;
    float top = bottom - height;
    float alpha = haloAxis(p.x, left, left + width, blur) * haloAxis(p.y, top, bottom, blur);
    if (alpha <= 0.0001) return dst;
    float t = (p.x - left) / max(width, 0.0001);
    return haloOver(dst, haloRimColor(rim, layer, t), alpha);
}

vec4 haloRadial(vec4 dst, vec2 p, vec2 center, vec2 radii,
                vec3 inner, vec3 mid, float innerAlpha, float midAlpha, float opacity) {
    float r = length((p - center) / max(radii, vec2(0.0001))) / 0.62;
    if (r >= 1.0) return dst;
    float stop = 0.48 / 0.62;
    vec3 color;
    float alpha;
    if (r < stop) {
        float t = r / stop;
        color = mix(inner, mid, t);
        alpha = mix(innerAlpha, midAlpha, t);
    } else {
        float t = (r - stop) / (1.0 - stop);
        color = mix(mid, vec3(0.0), t);
        alpha = mix(midAlpha, 0.0, t);
    }
    return haloOver(dst, color, alpha * opacity);
}

void applyClipAndWrite(vec4 color) {
#ifdef COMBATANT_ANALYTIC_CLIP
    vec2 clipPixel = uScreen.zw / max(uScreen.xy, vec2(1.0));
    color.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), clipPixel);
#endif
    if (color.a <= 0.001) discard;
    fragColor = color;
}

void main() {
    vec2 logicalScale = uScreen.zw / max(uScreen.xy, vec2(1.0));
    vec2 fragPx = warpedLocal(v_Local);
    vec2 p = fragPx * logicalScale;
    vec2 rectSize = max(v_Rect.zw * logicalScale, vec2(0.0001));
    vec2 origin = v_Rect.xy * logicalScale;
    float radius = max(v_CornerModes.x * logicalScale.x, 0.0);
    float phase = v_CornerModes.y;
    float variant = v_CornerModes.z;
    float checkedMix = clamp(v_CornerModes.w, 0.0, 1.0);
    float translucent = v_CornerExtentX.x;
    float emphasis = clamp(v_CornerExtentX.y, 0.0, 1.0);
    int rim = int(clamp(floor(v_CornerExtentX.z + 0.5), 0.0, 2.0));
    bool reducedMotion = v_CornerExtentX.w > 0.5;

    vec2 center = origin + rectSize * 0.5;
    float d = roundedBoxSdf(p - center, rectSize * 0.5, radius);
    float aa = analyticAa(d, logicalScale, 0.0);
    float coverage = clamp(0.5 - d / max(aa, 0.0001), 0.0, 1.0);
    if (coverage <= 0.0005) discard;

    if (variant > 3.5 && variant < 4.5) {
        // HaloSwitch track fill: checkedMix carries the 0..1 transition, emphasized stays the target flag.
        // Source colours are translucent oklch mixes; these are their composites over the shell.
        float y = clamp((p.y - origin.y) / max(rectSize.y, 0.0001), 0.0, 1.0);
        const vec3 s0 = vec3(0.3451, 0.3294, 0.3490);
        const vec3 s1 = vec3(0.3373, 0.3412, 0.3686);
        const vec3 s2 = vec3(0.3255, 0.3451, 0.3647);
        const vec3 s3 = vec3(0.3216, 0.3333, 0.3569);
        vec3 checked = y < 0.36 ? mix(s0, s1, y / 0.36)
                : y < 0.70 ? mix(s1, s2, (y - 0.36) / 0.34)
                : mix(s2, s3, (y - 0.70) / 0.30);
        vec3 col = mix(vec3(0.2980, 0.2980, 0.3020), checked, checkedMix);
        applyClipAndWrite(vec4(col, coverage * v_Color.a));
        return;
    }

    if (variant > 6.5 && variant < 7.5) {
        // HaloProgress indeterminate strip: 40% track width, translateX -45% to 145%, 1.15 s.
        float loop = phase * (6.0 / 1.15);
        float ease = 0.5 - 0.5 * cos(loop * 6.28318530718);
        float left = reducedMotion ? origin.x
                : origin.x + mix(-0.18, 0.58, ease) * rectSize.x;
        float width = 0.40 * rectSize.x;
        float right = left + width;
        float edge = max(aa, 0.0001);
        float fx = clamp((p.x - left) / max(width, 0.0001), 0.0, 1.0);
        float xmask = clamp((p.x - left) / edge + 0.5, 0.0, 1.0)
                * clamp((right - p.x) / edge + 0.5, 0.0, 1.0);
        float shade = 0.25 + 0.75 * (1.0 - abs(fx * 2.0 - 1.0));
        applyClipAndWrite(vec4(vec3(0.9294), coverage * xmask * shade * v_Color.a));
        return;
    }

    if (variant > 8.5 && variant < 9.5) {
        // HaloBadge live dot: current-color circle with 0.35..1 opacity pulse, 1.15 s.
        float pulse = reducedMotion ? 1.0
                : 0.35 + 0.65 * haloEase(phase * 6.0 / 1.15);
        applyClipAndWrite(vec4(v_Color.rgb, coverage * pulse * v_Color.a));
        return;
    }

    if (variant > 9.5 && variant < 10.5) {
        // HaloButton/Search spinner: faint full ring plus a rotating quarter arc (1 s per turn).
        vec2 rel = (p - center) / max(rectSize.x * 0.5, 0.0001);
        float r = length(rel);
        float fw = max(aa / max(rectSize.x * 0.5, 0.0001), 0.0001);
        float ring = clamp((r - 0.65625) / fw + 0.5, 0.0, 1.0)
                * clamp((0.84375 - r) / fw + 0.5, 0.0, 1.0);
        float angle = atan(rel.y, rel.x) / 6.28318530718;
        float turn = fract(angle - phase * 6.0);
        float edge = 0.018;
        float arc = smoothstep(0.0, edge, turn) * (1.0 - smoothstep(0.232, 0.25, turn));
        float alpha = ring * (0.22 + 0.78 * arc) * coverage;
        applyClipAndWrite(vec4(v_Color.rgb, alpha * v_Color.a));
        return;
    }

    if (variant > 10.5 && variant < 11.5) {
        // HaloSearch AI blob avatar: procedural swirled gradient/checks disc (native approximation of Warp).
        vec2 q = (p - center) / max(rectSize.x * 0.5, 1.0);
        float t = phase * 6.28318530718 * 0.55;
        float swirl = 0.55 * sin(length(q) * 4.0 - t) + 0.25 * cos(q.x * 3.0 + t * 0.8);
        float ca = cos(swirl), sa = sin(swirl);
        vec2 w = mat2(ca, -sa, sa, ca) * q;
        w += 0.16 * vec2(sin(w.y * 3.1 + t * 0.6), cos(w.x * 3.4 - t * 0.5));
        float ramp = 0.5 + 0.5 * sin((w.x * 1.7 + w.y * 1.3) * 2.2 + t);
        vec3 base = haloRamp4(vec3(0.992, 0.643, 0.686), vec3(0.0, 0.439, 0.953),
                vec3(0.980, 0.573, 0.220), vec3(0.956, 0.447, 0.714), ramp);
        float checks = smoothstep(-0.25, 0.25, sin(w.x * 7.0 + t * 0.7) * sin(w.y * 7.0 - t * 0.5));
        vec3 accent = haloRamp4(vec3(0.474, 0.157, 0.792), vec3(0.0, 0.831, 1.0),
                vec3(1.0, 0.0, 0.502), vec3(0.0, 0.439, 0.953), ramp);
        vec3 col = mix(base, accent, checks * 0.35) * (0.86 + 0.14 * checks);
        applyClipAndWrite(vec4(col, coverage * v_Color.a));
        return;
    }

    const vec3 pink = vec3(1.0, 0.0, 0.5019608);
    const vec3 purple = vec3(0.4745098, 0.15686275, 0.7921569);
    const vec3 cyan = vec3(0.0, 0.8313726, 1.0);
    const vec3 blue = vec3(0.0, 0.4392157, 0.9529412);
    const vec3 warmRed = vec3(1.0, 0.3019608, 0.3019608);
    const vec3 gold = vec3(0.9764706, 0.7960784, 0.15686275);

    vec4 under = vec4(0.0);
    bool radialShell = (variant > 1.5 && variant < 3.5) || (variant > 7.5);
    if (radialShell && translucent > 0.5) {
        float radialOpacity = reducedMotion ? 0.5 * 0.76 : 0.5;
        vec2 bottomCenter = origin + vec2(rectSize.x * 0.5, rectSize.y);
        under = haloRadial(under, p, bottomCenter, rectSize * vec2(0.9, 0.7),
                pink, purple, 0.28, 0.12, radialOpacity);
        vec2 topCenter = origin + vec2(rectSize.x * 0.3, 0.0);
        under = haloRadial(under, p, topCenter, rectSize * vec2(0.7, 0.55),
                cyan, blue, 0.22, 0.08, radialOpacity * 0.7);
    }

    vec4 bands = vec4(0.0);
    float layerOpacity = mix(translucent > 0.5 ? 0.72 : 0.5,
            translucent > 0.5 ? 0.92 : 0.78, emphasis);
    if (variant > 7.5) {
        // HaloBadge: primary w-28 h-10 -bottom-2 blur-xl; secondary w-20 h-8 -bottom-1.5 blur-lg;
        // tertiary w-16 h-6 -bottom-1 blur-md.
        float lp = mix(-0.05, 0.75, haloEase(phase));
        bands = haloBandRim(bands, p, origin, rectSize, lp, 112.0, 40.0, -8.0, 24.0, rim, 0);
        float ls = mix(0.65, 0.10, haloEase(phase * 6.0 / 5.0));
        bands = haloBandRim(bands, p, origin, rectSize, ls, 80.0, 32.0, -6.0, 16.0, rim, 1);
        float lt = mix(0.25, 0.55, haloEase(phase * 6.0 / 4.0));
        bands = haloBandRim(bands, p, origin, rectSize, lt, 64.0, 24.0, -4.0, 12.0, rim, 2);
    } else if (variant > 5.5) {
        // HaloProgress: -bottom-3 h-10 w-32 blur-xl, 5.5 s loop, opacity 0.55 / 0.4.
        float lp = mix(-0.08, 0.72, haloEase(phase * 6.0 / 5.5));
        bands = haloBand4(bands, p, origin, rectSize, lp, 128.0, 40.0, -12.0, 24.0,
                blue, purple, cyan, pink);
        layerOpacity = translucent > 0.5 ? 0.55 : 0.4;
    } else if (variant > 4.5) {
        // HaloSegmented / HaloToggleGroup: two bottom bands (h-14 w-44, h-11 w-36).
        float lp = mix(-0.05, 0.75, haloEase(phase));
        bands = haloBandRim(bands, p, origin, rectSize, lp, 176.0, 56.0, -16.0, 24.0, rim, 0);
        float ls = mix(0.65, 0.10, haloEase(phase * 6.0 / 5.0));
        bands = haloBandRim(bands, p, origin, rectSize, ls, 144.0, 44.0, -12.0, 16.0, rim, 1);
    } else if (variant > 2.5) {
        // Shell radial underlay only (HaloSwitch shell).
    } else if (variant > 1.5) {
        // AnimatedControlShell: primary h-14 w-44 (-bottom-4 blur-xl), secondary h-11 w-36 (-bottom-3 blur-lg).
        float lp = mix(-0.05, 0.75, haloEase(phase));
        bands = haloBandRim(bands, p, origin, rectSize, lp, 176.0, 56.0, -16.0, 24.0, rim, 0);
        float ls = mix(0.65, 0.10, haloEase(phase * 6.0 / 5.0));
        bands = haloBandRim(bands, p, origin, rectSize, ls, 144.0, 44.0, -12.0, 16.0, rim, 1);
    } else if (variant > 0.5) {
        // HaloCard: primary h-32 w-88 (-bottom-10 blur-2xl), secondary h-24 w-52 (-bottom-7 blur-2xl),
        // tertiary h-20 w-44 (-bottom-5 blur-xl).
        float lp = mix(-0.05, 0.75, haloEase(phase));
        bands = haloBandRim(bands, p, origin, rectSize, lp, 352.0, 128.0, -40.0, 40.0, rim, 0);
        float ls = mix(0.65, 0.10, haloEase(phase * 6.0 / 5.0));
        bands = haloBandRim(bands, p, origin, rectSize, ls, 208.0, 96.0, -28.0, 40.0, rim, 1);
        float lt = mix(0.25, 0.55, haloEase(phase * 6.0 / 4.0));
        bands = haloBandRim(bands, p, origin, rectSize, lt, 176.0, 80.0, -20.0, 24.0, rim, 2);
    } else {
        // HaloButton: primary h-16 w-48 (-bottom-4 blur-xl), secondary h-12 w-32 (-bottom-3 blur-lg),
        // tertiary h-10 w-24 (-bottom-2 blur-lg).
        float lp = mix(-0.05, 0.75, haloEase(phase));
        bands = haloBandRim(bands, p, origin, rectSize, lp, 192.0, 64.0, -16.0, 24.0, rim, 0);
        float ls = mix(0.65, 0.10, haloEase(phase * 6.0 / 5.0));
        bands = haloBandRim(bands, p, origin, rectSize, ls, 128.0, 48.0, -12.0, 16.0, rim, 1);
        float lt = mix(0.25, 0.55, haloEase(phase * 6.0 / 4.0));
        bands = haloBandRim(bands, p, origin, rectSize, lt, 96.0, 40.0, -8.0, 16.0, rim, 2);
    }

    if (reducedMotion && (variant < 1.5 || variant > 7.5)) {
        layerOpacity *= 0.82;
    }
    float bandsAlpha = bands.a * layerOpacity;
    vec4 dst = under;
    if (bandsAlpha > 0.0001) dst = haloOver(dst, bands.rgb, bandsAlpha);

    if (variant > 0.5 && variant < 1.5 && emphasis > 0.001 && !reducedMotion) {
        // HaloCard border trail: a feathered comet travels along the rim every 5.25 s.
        vec2 q = p - center;
        float angle = atan(q.y, q.x) / 6.28318530718;
        float head = fract(phase * 6.0 / 5.25);
        float delta = fract(angle - head + 0.5) - 0.5;
        float perimeter = 2.0 * (rectSize.x + rectSize.y) - 8.0 * radius + 6.28318530718 * radius;
        float arcPx = delta * max(perimeter / 6.28318530718, 1.0);
        float coreAlong = exp(-pow(arcPx / 72.0, 2.0));
        float ambientAlong = exp(-pow(arcPx / 118.0, 2.0));
        float coreAcross = exp(-pow(abs(d) / 2.2, 2.0));
        float ambientAcross = exp(-pow(abs(d) / 10.0, 2.0));
        float trailT = clamp(0.5 + delta * 2.4, 0.0, 1.0);
        vec3 trailColor = haloRamp4(pink, purple, cyan, blue, trailT);
        float trailAlpha = emphasis * coverage * v_Color.a
                * (coreAlong * coreAcross * 0.95 + ambientAlong * ambientAcross * 0.28);
        if (trailAlpha > 0.0001) dst = haloOver(dst, trailColor, trailAlpha);
    }

    if (dst.a <= 0.0005) discard;
    applyClipAndWrite(vec4(clamp(dst.rgb, 0.0, 1.0), clamp(dst.a * coverage * v_Color.a, 0.0, 1.0)));
}
