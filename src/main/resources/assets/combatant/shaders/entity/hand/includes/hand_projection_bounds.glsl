/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

uniform sampler2D u_Bounds;
vec2 handLocalUv(vec2 uv) {
    vec4 left=texelFetch(u_Bounds,ivec2(0,0),0), right=texelFetch(u_Bounds,ivec2(1,0),0);
    bool hasLeft=all(greaterThan(left.zw-left.xy,vec2(0.001)));
    bool hasRight=all(greaterThan(right.zw-right.xy,vec2(0.001)));
    vec4 bounds;
    if(hasLeft&&hasRight) {
        bounds=right.x-left.z>0.04?(uv.x<(left.z+right.x)*0.5?left:right):vec4(min(left.xy,right.xy),max(left.zw,right.zw));
    } else if(hasLeft) bounds=left;
    else if(hasRight) bounds=right;
    else return uv;
    return clamp((uv-bounds.xy)/max(bounds.zw-bounds.xy,vec2(0.001)),0.0,1.0);
}
