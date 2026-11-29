/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
layout(std140) uniform LogoFrame {
    vec4 u_View; // x/y clip scale, pitch, yaw
    vec4 u_Animation; // reveal, emission, light sweep, halo strength
    vec4 u_CColor;
    vec4 u_COptics;
    vec4 u_BColor;
    vec4 u_BOptics;
    vec4 u_RedColor;
    vec4 u_RedOptics;
    vec4 u_Bevel; // C, B, red, spill radius
    vec4 u_EmissionLight; // sRGB color, intensity
    vec4 u_Effects; // core, spill, contact, mesh depth scale
};
