#version 150
#moj_import <fog.glsl>
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float WindPhase;
in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

// Integrate a Gaussian ridge over the fragment footprint. The material identifier
// shares the UV channel with the legacy fallback. No image lookup in this pass.
float ridge(float position, float radius, float footprint) {
    float r2 = radius * radius;
    float scale = inversesqrt(r2 + .12 * footprint * footprint);
    float d = position * scale;
    return radius * scale * exp2(-1.35 * d * d);
}
void main() {
    vec2 cell = texCoord0 * vec2(4.,2.);
    vec2 local = clamp((fract(cell) * 256. - 1.5) / 253., 0., 1.);
    int kind = int(floor(cell.x)) + 4*int(floor(cell.y));
    float s = local.x;
    float y = 2. * local.y - 1.;
    float taper = clamp(4. * s * (1. - s),0.,1.);
    float arc = 6.2831853 * s;
    float flow = sin(arc - 5.*WindPhase);
    float ripple = sin(2.*arc - 9.*WindPhase + 1.1);
    float drift = (.096*flow + .05*ripple) * taper;
    float width = .42 + .58 * taper;
    float d = y - drift;
    float fp = min(fwidth(d), 3.);
    float x = 2.*s - 1.;
    float edge = smoothstep(0., .26, 1.-abs(y)) * smoothstep(0., .22, taper);
    float a;
    float vertexShade=1.0;
    // A long, torn leading edge and a broad translucent belly. The two rails
    // are in 3-D and the frayed ends follow the local flow instead of the screen.
    float radiance = 0.;
    if(kind == 8) {
        float fibre = y + .08*flow + .04*ripple;
        float teeth = sin(14.*fibre+1.7*flow)+.57*sin(29.*fibre-1.6*ripple)+.28*sin(63.*fibre);
        teeth *= 1.-smoothstep(.032,.21,fp);
        float fray = .29*teeth*(1.-smoothstep(.18,.54,s));
        float lip = .74-.14*flow+.085*ripple;
        float belly = y + .14*flow;
        float brim = smoothstep(-.83,-.27,belly+.15*teeth)*(1.-smoothstep(lip-.17,lip+.07,belly));
        float cut = smoothstep(.135,.185,s+fray-.15*fibre)*(1.-smoothstep(.76,.995,s));
        float filament = ridge(belly-lip+.19,.085,fp)+.44*ridge(belly-lip+.41,.029,fp);
        a = cut*(.84*brim + .16*filament + .14*ridge(belly,.82,fp));
        radiance = cut*(.14*brim+.54*filament+.063*ridge(belly,.90,fp));
    } else if(kind == 9) {
        // Fog with a luminous centre, preserving the scenery behind the eye.
        float radial=x*x+y*y;
        a = exp2(-6.*radial)*(1.-smoothstep(.43,1.,radial));
        radiance = 1.24*a;
        a *= .29;
    } else if(kind == 10) {
        float slab=max(abs(x+.24*y),abs(y-.20*x));
        a=(1.-smoothstep(.71,.77,slab))*(1.-smoothstep(.99,1.13,abs(x)+abs(y)));
        vertexShade = .49+.28*step(-.09,x+.46*y)+.37*step(.17,y-.23*x);
    } else if(kind == 11) {
        float fold=y-.17*flow-.07*ripple;
        float rim=ridge(fold,.21*width,fp);
        float fringe=ridge(fold+.46*width,.08*width,fp);
        a = (.61*rim+.29*fringe+.34*ridge(fold,.58*width,fp))*sqrt(taper);
        radiance=(.70*rim+.38*fringe+.31*ridge(fold,.70*width,fp))*taper;
    } else if (kind <= 1) {
        // A thin bright vortex filament and a wider, displaced halo. The split
        // rides along the centreline and fades back in before the end of the arc.
        float core = kind == 0 ? .145 : .234;
        float body = ridge(d,core*width,fp);
        float glint = ridge(d+.34*taper+.087*ripple,.089*width,fp);
        a = (.80*body + .28*ridge(d,.46*width,fp) + .38*glint*taper)
              * (.88+.12*flow) * sqrt(taper);
    } else if (kind == 2 || kind == 3) {
        float curl = d+.21*taper*flow;
        float veil = ridge(curl, .55*width,fp);
        float rim = ridge(curl-.37*width, .103*width,fp);
        float striation = ridge(curl+.31*width, .079*width,fp);
        a = (.44*veil + .34*rim + .16*striation)*taper*(.82+.18*ripple);
        if(kind == 3) a *= .76;
    } else if (kind == 5) {
        // A fast mote is rounded in length as well as across its width.
        a = (.80*ridge(y,.133*width,fp) + .25*ridge(y,.437*width,fp))*taper*taper;
    } else {
        float radial = x*x+y*y;
        a = exp2(-4.9*radial)*(1.-smoothstep(.37,1.,radial));
        if(kind == 4) a *= .79+.16*flow+.05*ripple;
        if(kind == 7) a = .48*a+.65*(1.-smoothstep(.03,.73,abs(x)+abs(y)));
    }
    float density = clamp(a*edge*vertexColor.a*ColorModulator.a,0.,1.);
    if(density < .001) discard;
    vec3 tint = vertexColor.rgb*ColorModulator.rgb;
    float scatter = .27*density*(1.-density)*smoothstep(.51,.94,tint.r);
    float fog = linear_fog_fade(vertexDistance,FogStart,FogEnd);
    float glow=radiance*edge*vertexColor.a*ColorModulator.a;
    fragColor = vec4(tint*(vertexShade*density+scatter+glow),density)*fog;
}
