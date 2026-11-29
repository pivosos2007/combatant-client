#version 330 core
#extension GL_ARB_separate_shader_objects : require

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

layout(location = 0) in vec2 v_TexCoord;
layout(location = 0) out vec4 fragColor;

uniform sampler2D u_Input;
layout(std140) uniform HandProjectionBounds {
    vec4 u_Layout; // source and destination dimensions of each half of the reduction grid
    vec4 u_State; // initial mask sampling flag
};
void main() {
    ivec2 srcSize=ivec2(u_Layout.xy), dstSize=ivec2(u_Layout.zw);
    ivec2 outCell=clamp(ivec2(v_TexCoord*vec2(dstSize.x*2,dstSize.y)),ivec2(0),ivec2(dstSize.x*2-1,dstSize.y-1));
    int side=outCell.x/dstSize.x;
    ivec2 first=ivec2(outCell.x%dstSize.x,outCell.y)*4;
    vec2 low=vec2(1), high=vec2(0);
    for(int y=0;y<4;y++) for(int x=0;x<4;x++) {
        ivec2 p=first+ivec2(x,y);
        if(any(greaterThanEqual(p,srcSize))) continue;
        p.x+=side*srcSize.x;
        vec4 bounds;
        if(u_State.x>0.5) {
            vec2 uv=(vec2(p)+0.5)/vec2(srcSize.x*2,srcSize.y);
            if(texture(u_Input,uv).a<=0.02) continue;
            bounds=vec4(uv,uv);
        } else bounds=texelFetch(u_Input,p,0);
        low=min(low,bounds.xy); high=max(high,bounds.zw);
    }
    fragColor=vec4(low,high);
}
