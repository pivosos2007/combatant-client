#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

#include <combatant:shared/scene_color.glsl>

layout(location = 0) in vec2 v_TexCoord;
layout(location = 2) in vec4 v_Color;
layout(location = 4) in vec4 v_Params;
layout(location = 5) in vec4 v_Params2;
layout(location = 6) in vec3 v_WorldPosition;
layout(location = 7) in vec3 v_WorldNormal;
layout(location = 0) out vec4 color;

const float TAU = 6.283185307179586;
const float FRESNEL_F0 = 0.04;

float sat(float x) { return clamp(x, 0.0, 1.0); }

void main() {
    vec4 material = combatantMaterial(v_Color);
    vec3 base = max(material.rgb, combatantMaterialColor(vec3(0.03)));
    vec3 viewDir = normalize(-v_WorldPosition);
    vec3 geometricNormal = normalize(v_WorldNormal);
    float signedFacing = dot(geometricNormal, viewDir);
    float backFace = signedFacing < 0.0 ? 1.0 : 0.0;
    vec3 normal = backFace > 0.5 ? -geometricNormal : geometricNormal;
    float facing = sat(abs(signedFacing));

    // Schlick Fresnel with dielectric F0=0.04 (IOR ~1.5).
    float grazing = pow(1.0 - facing, 5.0);
    float fresnel = FRESNEL_F0 + (1.0 - FRESNEL_F0) * grazing;

    float time = v_Params.x;
    float mode = v_Params.y;
    float hit = sat(v_Params.z);
    float intensity = clamp(v_Params.w, 0.0, 2.0);

    vec3 keyDir = normalize(vec3(-0.42, 0.74, 0.52));
    vec3 fillDir = normalize(vec3(0.62, -0.16, 0.77));
    float keyLit = sat(dot(normal, keyDir));
    float fillLit = sat(dot(normal, fillDir));
    float keySpec = pow(sat(dot(normal, normalize(keyDir + viewDir))), 72.0);
    float fillSpec = pow(sat(dot(normal, normalize(fillDir + viewDir))), 32.0);

    // Real facet-edge distance in pixels; both derivative sets are evaluated in uniform control flow.
    vec2 uv = v_TexCoord;
    float faceKind = floor(v_Params2.w);
    float phase = fract(v_Params2.w);
    vec2 uvWidth = max(fwidth(uv), vec2(1.0e-5));
    float sideEdgePx = min(min(uv.x, 1.0 - uv.x) / uvWidth.x,
            min(uv.y, 1.0 - uv.y) / uvWidth.y);
    float l0 = 1.0 - uv.x - 0.5 * uv.y;
    float l1 = uv.x - 0.5 * uv.y;
    float l2 = uv.y;
    float capEdgePx = min(min(l0 / max(fwidth(l0), 1.0e-5), l1 / max(fwidth(l1), 1.0e-5)),
            l2 / max(fwidth(l2), 1.0e-5));
    float edgePx = max(faceKind < 0.5 ? sideEdgePx : capEdgePx, 0.0);
    float edgeCore = 1.0 - smoothstep(0.5, 2.2, edgePx);
    float edgeSoft = exp(-edgePx * 0.16);

    vec3 hot = mix(base, combatantMaterialColor(vec3(0.96, 0.98, 1.0)), 0.78);
    vec3 cool = mix(base, combatantMaterialColor(vec3(0.62, 0.82, 1.0)), 0.34);
    float frontBody = 0.52 + 0.48 * keyLit + 0.20 * fillLit;
    vec3 body = base * frontBody;
    body = mix(body, cool * (0.38 + 0.36 * keyLit + 0.16 * fillLit) + base * 0.12, backFace);
    body *= 0.94 + 0.06 * sin(phase * TAU + time * 0.5);
    body += hot * (keySpec * 1.20 + fillSpec * 0.42) * mix(1.0, 0.65, backFace);

    float fresnelMode = 1.0 - step(0.5, mode);
    float emissiveMode = step(0.5, mode);
    vec3 outColor = body;

    // Fresnel: angle-dependent light restricted to real facet edges; intensity gates the added light.
    float fresnelProfile = fresnel * (0.14 + 0.86 * edgeCore) * (0.60 + 0.40 * edgeSoft);
    vec3 fresnelColor = mix(base, hot, 0.62);
    outColor += fresnelColor * fresnelMode * intensity * fresnelProfile * 1.65;

    // Emissive: volumetric light through front and back walls, brightest through the face center.
    float volume = mix(0.38, 1.0, pow(facing, 1.15));
    float innerFlow = 0.88 + 0.12 * sin(phase * TAU * 2.0 + time * 1.15 + uv.y * 2.1 + uv.x * 1.3);
    float edgeFade = mix(1.0, 0.72, edgeCore);
    vec3 emissiveColor = mix(base, hot, 0.38);
    outColor += emissiveColor * emissiveMode * intensity * volume * innerFlow * edgeFade
            * mix(0.78, 1.12, backFace) * 1.15;

    vec3 hitTint = combatantMaterialColor(vec3(1.0, 0.075, 0.055));
    outColor = mix(outColor, hitTint * (0.60 + 0.40 * outColor), hit * 0.62);
    outColor = combatantMaterialOutput(outColor);

    float baseCoverage = mix(0.56 + 0.10 * facing, 0.38 + 0.06 * facing, backFace);
    float fresnelCoverage = fresnelMode * intensity * fresnelProfile * 0.55;
    float emissiveCoverage = emissiveMode * intensity * volume * edgeFade * 0.26;
    float alpha = material.a * clamp(baseCoverage + fresnelCoverage + emissiveCoverage, 0.0, 1.0);
    if (alpha <= 0.003) discard;
    color = vec4(outColor, alpha);
}
