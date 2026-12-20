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
layout(location = 6) in vec3 v_ViewPosition;
layout(location = 7) in vec3 v_ViewNormal;
layout(location = 0) out vec4 color;

const float TAU = 6.283185307179586;
const float FRESNEL_F0 = 0.04;

float sat(float x) { return clamp(x, 0.0, 1.0); }

void main() {
    vec4 material = combatantMaterial(v_Color);
    vec3 viewDir = normalize(-v_ViewPosition);
    vec3 geometricNormal = normalize(v_ViewNormal);
    float signedFacing = dot(geometricNormal, viewDir);
    float backFace = signedFacing < 0.0 ? 1.0 : 0.0;
    vec3 normal = backFace > 0.5 ? -geometricNormal : geometricNormal;
    float ndv = sat(abs(signedFacing));

    // Schlick Fresnel: frontal dielectric reflectance is F0 and approaches one at grazing angles.
    float grazing = pow(1.0 - ndv, 5.0);
    float fresnel = FRESNEL_F0 + (1.0 - FRESNEL_F0) * grazing;
    float rim = grazing;

    float time = v_Params.x;
    float finish = v_Params.y;
    float hit = sat(v_Params.z);
    float strength = clamp(v_Params.w, 0.0, 2.0);
    float faceted = 1.0 - step(0.5, finish);
    float fresnelFinish = step(0.5, finish) * (1.0 - step(1.5, finish));
    float emissiveFinish = step(1.5, finish);
    float facetContrast = mix(1.0, clamp(strength, 0.25, 2.0), faceted);
    float rimBoost = fresnelFinish * strength;
    float emitStrength = emissiveFinish * strength;
    float facetPhase = fract(v_Params2.w) * TAU;
    vec2 uv = v_TexCoord;

    vec3 keyDir = normalize(vec3(-0.38, 0.62, 0.68));
    vec3 fillDir = normalize(vec3(0.64, -0.22, 0.74));
    float keyLit = sat(dot(normal, keyDir));
    float fillLit = sat(dot(normal, fillDir));
    float facetTone = 0.94 + 0.06 * sin(facetPhase + time * 0.32);
    float facetLight = (0.30 + (0.56 * keyLit + 0.22 * fillLit) * facetContrast) * facetTone;

    float edgeDistance = min(uv.y, min(2.0 * uv.x - uv.y, 2.0 - 2.0 * uv.x - uv.y));
    float facetEdge = 1.0 - smoothstep(0.018, 0.14, edgeDistance);
    float diag0 = 1.0 - smoothstep(0.025, 0.135, abs(uv.y - uv.x));
    float diag1 = 1.0 - smoothstep(0.025, 0.135, abs(uv.y - (1.0 - uv.x)));
    float spine = max(diag0, diag1);
    float internalFacet = spine * (0.20 + ndv * 0.34 + rim * 0.46);

    float internalA = 0.5 + 0.5 * sin(uv.x * 8.0 + uv.y * 3.0 + facetPhase - time * 0.74 + backFace * 1.3);
    float internalB = 0.5 + 0.5 * sin(uv.x * -4.0 + uv.y * 9.0 - facetPhase * 0.7 + time * 0.53
            - backFace * 0.8);
    float internalBand = smoothstep(0.66, 0.94, internalA * 0.58 + internalB * 0.42);

    vec3 base = max(material.rgb, combatantMaterialColor(vec3(0.001)));
    vec3 cold = mix(base, combatantMaterialColor(vec3(0.55, 0.78, 1.0)), 0.34);
    vec3 hot = mix(base, combatantMaterialColor(vec3(0.94, 0.98, 1.0)), 0.74);
    vec3 spectral = mix(cold, vec3(
            0.5 + 0.5 * sin(facetPhase + rim * 1.7),
            0.5 + 0.5 * sin(facetPhase + rim * 1.7 + 2.0943951),
            0.5 + 0.5 * sin(facetPhase + rim * 1.7 + 4.1887902)
    ), 0.16 + rim * 0.24);

    // Back walls transmit tinted light and absorb contrast; front facets carry lit body and specular.
    vec3 body = base * facetLight;
    body = mix(body, cold * (0.34 + facetLight * 0.30) + base * 0.08, backFace);
    vec3 outColor = body;
    outColor += cold * internalBand * (0.07 + 0.06 * ndv + 0.18 * backFace);
    outColor += hot * internalFacet * (0.12 + 0.08 * backFace);
    outColor += hot * facetEdge * (0.05 + 0.12 * rim) * (1.0 - backFace * 0.45);
    outColor += spectral * fresnel * (0.20 + rimBoost * 0.62);
    outColor += hot * smoothstep(0.55, 1.0, rim) * (0.12 + rimBoost * 0.38);

    if (emitStrength > 0.001) {
        float emission = facetEdge * 0.58 + rim * 0.66 + internalBand * 0.26
                + spine * 0.18 + backFace * 0.12;
        vec3 emissionTint = mix(base, combatantMaterialColor(vec3(0.94, 0.98, 1.0)), 0.5);
        outColor += emissionTint * emission * emitStrength * 1.32;
    }

    vec3 hitTint = combatantMaterialColor(vec3(1.0, 0.075, 0.055));
    outColor = mix(outColor, hitTint * (0.48 + outColor * 0.52), hit * 0.52);
#ifndef COMBATANT_SCENE_LINEAR_COLOR
    outColor = outColor / (1.0 + outColor * 0.08);
#endif

    float coverage = 0.34 + ndv * 0.14 + rim * (0.30 + rimBoost * 0.16)
            + internalFacet * 0.08 + internalBand * 0.05 + emitStrength * (0.05 + rim * 0.08)
            + backFace * 0.06;
    float alpha = material.a * coverage;
    if (alpha <= 0.003) discard;
    color = vec4(outColor, sat(alpha));
}
