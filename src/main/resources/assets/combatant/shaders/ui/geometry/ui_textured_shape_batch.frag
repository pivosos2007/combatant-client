#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

uniform sampler2D u_Texture;

layout (std140) uniform UIBatch {
    vec4 uScreen;
    vec4 uLayer;
};

#include <combatant:shaders/ui/geometry/ui_textured_shape_body.glsl>
