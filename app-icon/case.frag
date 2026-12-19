#version 300 es
/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
precision highp float;
// render.cjs supplies a mipmapped SVG mask on texture unit zero. Alpha carries
// coverage and green selects silver (1) or enamel (0) within the covered region.
// Mode indices 0, 1 and 2 select Redline, Titanium and Intake respectively.
// The WebGL canvas receives display RGB with independent straight alpha.
uniform sampler2D logo;
uniform int mode;
out vec4 pixel;

float noise(vec2 p) {
    vec3 a = fract(p.xyx * vec3(.1031,.1030,.0973));
    a += dot(a, a.yzx + 33.33);
    return fract((a.x + a.y) * a.z) - .5;
}
float bell(float x) { return exp(-x*x); }
// Centered canvas coordinates use a downward Y axis. Preserve the SVG viewBox
// aspect ratio and transparent margin when sampling offsets outside the mark.
vec4 mark(vec2 p) {
    vec2 uv = (p - vec2(.003,.002)) / vec2(.81,.81*440./1025.) + .5;
    return texture(logo,clamp(uv,0.,1.));
}
// Distances are fractions of a 3072 px square. Positive d lies inside the case.
// The cut coordinate is an unnormalized projection shared by the seams and ribs.
void main() {
    vec2 p = gl_FragCoord.xy / 3072. - .5;
    p.y = -p.y;
    vec2 q = abs(p)-.264;
    float d = .218-length(max(q,0.))-min(max(q.x,q.y),0.);
    vec2 n = normalize(max(q,0.)+.00001)*sign(p);
    float key = dot(n,vec2(-.52,-.85));
    float cut = p.x+.606*p.y;
    float stripe = p.x+1.09*p.y;
    float grain = noise(floor(p*1100.));
    float brush = noise(floor(vec2(p.y*8.,cut*1480.)));
    float hot = bell((p.x-.369)*3.)*bell((p.y+.39)*3.);
    vec3 red = vec3(1.,.056,.085);
    vec3 c = vec3(.078,.082,.099) + .105*bell((p.x+.38)*2.)*bell((p.y+.53)*2.);
    c *= 1.-.44*smoothstep(-.1,.48,p.y);
    float shine = .09+.22*max(key,0.)+.14*bell((key+.84)*6.);
    if (mode == 0) {
        float beam = bell((stripe-.177)*7.);
        c += red*hot*(.185+.26*beam);
        c += red*hot*(.44*exp(-d*23.)+.26*exp(-d*65.));
        c += .038*bell((stripe+.38)*5.)*smoothstep(.0,.4,-p.y);
    } else {
        float rightCut = cut - (mode == 2 ? .038 : 0.);
        float plane = smoothstep(-.001,.001,cut+.357)-smoothstep(-.001,.001,rightCut-.345);
        c += (.045+.094*plane)*bell((p.y+.37)*2.) + .032*brush;
        c += .16*bell((cut+.357)*850.)+.21*bell((rightCut-.345)*740.);
        c *= 1.-.47*bell((rightCut-.365)*35.);
        if (mode == 2) {
            float edge = max(-cut,rightCut)-.385;
            float slot = smoothstep(0.,.005,edge);
            float rib = fract((edge-.005)*39.);
            float light = bell((rightCut-.44)*10.)*bell((p.y+.19)*4.);
            vec3 fins = vec3(.036)+red*light*(.28+1.1*bell((rib-.13)*5.));
            fins = mix(fins,vec3(.09+.115*(1.-rib)+.24*bell((rib-.37)*24.)-.07*p.y)
                +red*light*.23,smoothstep(.31,.36,rib));
            c = mix(c,fins,slot*smoothstep(.024,.029,d));
            c += .19*bell(edge*700.);
        }
    }
    c += .021*grain;
    c *= 1.-.45*bell((d-.016)*190.);
    vec3 bevel = vec3(.061,.067,.08)+shine*(.4+bell((d-.005)*157.));
    bevel += .37*bell((d-.002)*900.)*(.46+.45*key);
    bevel += .22*bell((d-.012)*1100.)*max(key,0.);
    c = mix(bevel,c,smoothstep(.012,.014,d));
    if (mode == 0) {
        c += hot*red*(1.55*bell((d-.008)*165.)+.47*bell((d-.008)*61.));
        c += hot*vec3(1.,.56,.42)*bell((d-.007)*450.);
    }
    vec4 m = mark(p);
    float shadow = 0.;
    for(int i=0;i<16;i++){
        float a = float(i)*2.4;
        shadow += mark(p-vec2(.004,.012)+vec2(cos(a),sin(a))*.004*sqrt(float(i))).a;
    }
    c *= 1.-.039*shadow;
    // Sweep the silhouette through the extrusion so acute tips stay connected.
    vec4 base = vec4(0.);
    for (int i = 1; i <= 16; ++i) {
        vec4 layer = mark(p - vec2(.001,.004) * (float(i) / 16.));
        if (layer.a > base.a) base = layer;
    }
    vec3 side = mix(vec3(.48,.012,.025),vec3(.28,.29,.33),base.g);
    c = mix(c,side,base.a);
    float rim = mark(p+vec2(.0015,.002)).a-mark(p-vec2(.0015,.002)).a;
    vec3 silver = vec3(.922,.936,.959)-.49*p.y+.055*bell((cut+.11)*7.)+.013*grain;
    vec3 enamel = vec3(1.,.175,.21)+vec3(0.,.14,.11)*bell((p.x-.258)*13.);
    c += red*.22*bell((p.x-.28)*12.)*bell((p.y+.14)*20.);
    c = mix(c,mix(enamel,silver,m.g)+.18*rim,m.a);
    pixel = vec4(c,smoothstep(-.0002,.0002,d));
}
