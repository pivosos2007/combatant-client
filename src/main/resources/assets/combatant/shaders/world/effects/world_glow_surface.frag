#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shared/scene_color.glsl>

layout(location = 0) in vec4 v_Color;
layout(location = 1) in vec2 v_UV;
layout(location = 2) in vec3 v_ViewNormal;
layout(location = 3) in vec3 v_ViewPosition;
layout(location = 4) in vec4 v_Fx;
layout(location = 5) in float v_Rim;
layout(location = 6) in vec4 v_Local;
layout(location = 0) out vec4 fragColor;

// The stable effect API. Custom visualizations can override the included GLSL with a resource pack.
#include <combatant:shaders/world/includes/world_glow_animations.glsl>
#include <combatant:shaders/world/includes/world_glow_block_styles.glsl>

void main() {
    vec4 material = combatantMaterial(v_Color);
    float fade = clamp(v_Fx.x, 0.0, 1.0);
    float seconds = v_Fx.y;
    float phaseAndPreset = v_Fx.z;
    int preset = int(floor(phaseAndPreset));
    float phase = fract(phaseAndPreset);
    float accentWeight = clamp(v_Fx.w, 0.0, 1.0);

    CombatantGlowVisual visual = combatantGlowAnimation(preset, v_UV, v_ViewPosition, seconds, phase);
    float body = clamp(visual.body, 0.0, 2.0);
    float accent = clamp(visual.accent * accentWeight, 0.0, 2.0);
#ifdef COMBATANT_SCENE_LINEAR_COLOR
    vec3 base = material.rgb * combatantMaterialColor(visual.tint);
#else
    vec3 base = clamp(v_Color.rgb * visual.tint, 0.0, 1.0);
#endif
    vec3 hot = mix(base, vec3(1.0), 0.24);

    if (v_Rim < -0.5) {
        // Ribbon edges use the same batch/pipeline as faces but an independent glow intensity.
        // Params.w carries line thickness for ribbons; its envelope is screen-space sized by the caller.
        float lineThickness = clamp(v_Fx.x, 0.5, 4.0);
        float lineGlow = clamp(-v_Rim - 1.0, 0.0, 4.0);
        vec2 width = max(fwidth(v_UV), vec2(1.0e-5));
        float centerPx = abs(v_UV.y - 0.5) / width.y;
        float core = 1.0 - smoothstep(0.45, 0.45 + 1.40 * lineThickness, centerPx);
        float halo = exp(-centerPx * 0.30);
        float ribbonEdge = smoothstep(0.0, 0.22, min(v_UV.y, 1.0 - v_UV.y));
        core *= ribbonEdge;
        halo *= ribbonEdge;
        float energy = lineGlow * body;
        vec3 rgb = base * (0.78 + 0.22 * body) + hot * (core * 0.55 + halo * 0.25 + accent * 0.18) * energy;
        float alpha = material.a * (core * 0.85 + halo * 0.40) * clamp(0.75 + lineGlow * 0.3, 0.0, 2.0);
        alpha += core * energy * 0.22 + halo * energy * 0.12 + accent * energy * 0.08 * halo;
        if (alpha <= 0.003) discard;
        fragColor = vec4(combatantMaterialOutput(rgb), clamp(alpha, 0.0, 1.0));
        return;
    }

    if (preset >= 6) {
        float packed = max(v_Local.w, 0.0);
        float pulseWidth = mod(packed, 4.0);
        if (pulseWidth < 0.05) pulseWidth = 1.2;
        int flags = int(floor(packed / 4.0 + 0.0001));
        bool distortion = (flags & 1) != 0;
        bool chromatic = (flags & 2) != 0;
        float glow = clamp(max(v_Rim, 0.0) * 2.3, 0.0, 4.0);
        CombatantBlockGlow block = combatantBlockGlowStyle(preset, base, hot, v_UV, v_Local.xyz,
                seconds, accentWeight, glow, material.a, fade, pulseWidth, distortion, chromatic);
        if (block.alpha <= 0.003) discard;
        fragColor = vec4(combatantMaterialOutput(block.rgb), clamp(block.alpha, 0.0, 1.0));
        return;
    }

    vec3 normal = normalize(v_ViewNormal);
    vec3 viewDir = normalize(-v_ViewPosition);
    float fresnel = pow(1.0 - abs(dot(normal, viewDir)), 2.2);
    vec2 fw = max(fwidth(v_UV), vec2(1.0e-5));
    vec2 edgePx = min(v_UV, 1.0 - v_UV) / fw;
    float edge = min(edgePx.x, edgePx.y);
    float core = 1.0 - smoothstep(0.7, 1.9, edge);
    float halo = exp(-edge * 0.26);

    float rimWeight = max(v_Rim, 0.0) * (0.12 + 0.88 * fade);
    float rim = core * 0.92 + halo * 0.34 + fresnel * 0.22;
    // Interior modulation is deliberate: animated presets remain visible across the quads,
    // not only in the border pixels. Tint stays saturated for AnimatedRenderColors Rainbow.
    float faceEnergy = clamp(0.28 + body * 0.58 + accent * 0.22, 0.0, 1.85);
    vec3 rgb = base * faceEnergy
            + hot * (core * 0.85 + halo * 0.15 + fresnel * 0.18 + accent * 0.26)
                    * clamp(rimWeight * body * 1.6, 0.0, 2.0);
    float alpha = material.a * clamp(0.30 + 0.66 * body + 0.16 * accent, 0.0, 1.6)
            + rimWeight * rim * body + max(v_Rim, 0.0) * accent * fade * 0.23;
    if (alpha <= 0.003) discard;
    fragColor = vec4(combatantMaterialOutput(rgb), clamp(alpha, 0.0, 1.0));
}
