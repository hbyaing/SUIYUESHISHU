#version 150
#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
in vec3 waterEye;
flat in int footfall;
out vec4 fragColor;

const float TAU = 6.28318531;

float sq(float a) { return a*a; }

// A point disturbance followed by a weaker opposite crest. Analytic derivatives
// let capillary waves interfere in the surface normal before it is shaded.
vec2 dropSlope(vec2 p, float age, float a, float offset, float radius) {
    float elapsed = mod(age + offset, 46.0);
    float turn = a + 2.4*floor((age+offset)/46.0);
    vec2 q = p - radius * vec2(cos(turn), sin(turn));
    float r = max(length(q), 0.01);
    float d = r - 0.099*elapsed;
    float gate = smoothstep(0., 3., elapsed) * (1.-smoothstep(13., 46., elapsed));
    float slope = sin(d*14.) * exp(-d*d*5.) * gate * 0.135 / (0.86+r);
    return slope * q/r;
}

// A brief compression followed by two capillary crests. No opaque disc under the foot.
vec4 lakeStep(vec2 p) {
    float t = dot(vertexColor.rg, vec2(65280.,255.)) / 65535.;
    float power = vertexColor.a;
    float turn = TAU * vertexColor.b;
    float d = max(length(p),.001);
    float phi = atan(p.y,p.x) - turn;
    float front = .075 + (.47 + .61*power) * t * (1.38 - .38*t);
    float noise = sin(5.*phi+1.7*t)+.44*cos(9.*phi-4.*t)+.32*sin(15.*phi+3.*t);
    float r = d + front*(.021*noise + .037*cos(3.*phi-.63*t));
    float aa = clamp(fwidth(d), .003, .085);
    float w = .009 + .015*power + .55*aa;
    float a = r-front;
    float wave = exp(-sq(a/w));
    float echo = exp(-sq((a+.12+.115*t)/(.67*w))) * smoothstep(.06,.33,t);
    float foam = .58 + .27*sin(3.*phi+2.*noise+1.) + .15*cos(8.*phi-3.*t);
    float glints = pow(max(0.,cos(13.*phi+.76*noise+3.*t)), 10.);
    float fade = smoothstep(0.,.062,t) * (1.-smoothstep(.13,.94,t)) * power;
    float back = .5 + .5*cos(phi + 1.5708);
    float broken = smoothstep(.16, .64, foam + .11*sin(phi*17.+t));
    float wake = mix(1., .36 + .64*back, smoothstep(.39,.86,power)*(1.-smoothstep(.92,1.,power)));
    float crest = (wave*(.18+.77*broken) + echo*(.05+.51*foam*foam))*wake;
    float specks = glints * exp(-sq((a-.074-.047*noise)/(.013+aa))) * smoothstep(.44,.92,power);
    float halo = exp(-sq(a/(.087+.041*power))) + .72*exp(-sq((a+.17)/.09));
    vec3 light = vec3(.17,.78,.78)*(.17*halo + .27*crest)
               + vec3(.86,1.,.98)*(.92*crest + .91*specks)
               + vec3(.84,.99,1.)*exp(-sq(d/.24))*(1.-smoothstep(.0,.38,t))*.43;
    return vec4(light, min(.88,.12*halo+.54*crest+.46*specks))*fade*ColorModulator
            *linear_fog_fade(vertexDistance,FogStart,FogEnd);
}

void main() {
    vec2 p = texCoord0;
    if (footfall == 1) {
        fragColor = lakeStep(p);
        return;
    }
    float r = max(length(p), .001);
    float aa = max(fwidth(r), .008);
    if (r < .19 || r > 6.8) discard;
    float age = dot(vertexColor.rg, vec2(65280., 255.)) / 64.;
    float lift = vertexColor.a;
    vec2 radial = p / r;
    float phi = atan(p.y,p.x);
    float growth = smoothstep(0., 7., age);
    float rim = (1.-smoothstep(5.28,6.8,r))*smoothstep(.19,.55,r);
    float front = .54 + .125*age;
    float wake = smoothstep(-.35,.12,front-r);
    float energy = growth*rim*wake;
    if (energy < .003) discard;

    // Height packets travel in block units on the chant clock. Phase modulation
    // bends their crests without moving the material along with the camera.
    vec2 swell = vec2(dot(p,vec2(2.31,1.72))-.071*age, dot(p,vec2(-1.43,2.87))+.062*age);
    vec2 cap = vec2(dot(p,vec2(6.36,-3.82))-.116*age, dot(p,vec2(2.38,8.17))-.141*age);
    float warp = dot(sin(swell),vec2(.059,.054)) + .068*sin(3.*phi+.82*r-.033*age);
    vec2 waves = vec2(1.0, .74)*cos(swell);
    vec2 chop = sin(cap+.74*waves);
    float phase = TAU*(r + warp - front)/2.35;
    float crest = pow(.5+.5*cos(phase),8.);
    float fine = 1.-smoothstep(.055,.235,aa);
    float slope = -.102*sin(phase) - .124*sin(phase*2.) - .056*sin(phase*3.);
    slope += fine*(.057*sin(5.*phase+.26*age)+.029*sin(r*27.-age*2.02+chop.x));
    vec2 grad = radial*slope*(1.-.36*r/6.8)+.030*waves+.024*fine*chop;
    grad += fine*(dropSlope(p,age,.4,0.,3.75)+dropSlope(p,age,2.9,14.,2.36)
          + dropSlope(p,age,4.15,24.,4.47)+dropSlope(p,age,1.72,36.,3.27));
    vec3 n = normalize(vec3(-grad.x,1.,-grad.y));
    vec3 view = normalize(vec3(waterEye.x,max(waterEye.y,.04),waterEye.z));
    vec3 ray = reflect(-view,n);
    float fresnel = .045+.955*pow(1.-clamp(dot(n,view),0.,1.),5.);
    float skyline = exp(-abs(ray.y)*6.);
    vec3 sky = mix(vec3(.034,.084,.188),vec3(.35,.55,.74),skyline);
    vec3 deep = vec3(.019,.109,.178);
    vec3 water = mix(deep,sky,.22+.78*fresnel);
    // A broken reflection of the vertical gold light, integrated over its
    // apparent height. The reflection fragments into lines as the eye lowers.
    float along = max(0.,-dot(p,ray.xz)/max(dot(ray.xz,ray.xz),.001));
    vec2 miss = p+along*ray.xz;
    float height = along*ray.y;
    float reflected = exp(-dot(miss,miss)/(.106+.042*along+.085*lift*along))
            *smoothstep(.0,.52,height)*(1.-smoothstep(5.+6.*lift,12.+34.*lift,height));
    float glints = pow(max(0.,dot(ray,normalize(vec3(-.48,.56,.67)))),85.);
    float lace = .52+.24*cos(swell.x+chop.y)+.19*sin(swell.y+.91*chop.x);
    float edge = exp(-sq(sin(phase*.5+.021*chop.y))/(.006+aa*aa*1.44));
    float ridge = (crest*(.25+.75*lace)+.51*edge)*(.93-.27*r/6.8);
    float echo = exp(-sq(sin(phase*.5+.58)) / (.009+aa*aa)) * fine;
    float caustic = pow(max(0.,cos(phase*2.+chop.x*.56)*cos(swell.y+.51*chop.y)),5.);
    float spin = age*.023;
    vec2 uv = .5 + mat2(cos(spin),-sin(spin),sin(spin),cos(spin))*p /
                  (2.*mix(6.7,4.3,smoothstep(10.,113.,age)));
    uv += grad*.031;
    float sigil = 0.;
    if (vertexColor.b>.001 && all(greaterThan(uv,vec2(0.))) && all(lessThan(uv,vec2(1.))))
        sigil = texture(Sampler0,(vec2(128.5)+uv*127.)/512.).a*vertexColor.b;

    vec3 amber = vec3(1.,.54,.082);
    vec3 gold = vec3(1.,.806,.348);
    vec3 pearl = vec3(.985,.993,1.);
    float surface = .57+.19*skyline+.14*fresnel;
    // A soft, disturbed horizon on the backs of the waves and a second
    // train of cool glints in the shallows around the reflection.
    float horizonBand = exp(-sq((ray.y-.14)*6.6));
    float tip = pow(.5+.5*sin(phase*2.0+.52*chop.y+.28*waves.x),8.);
    water += vec3(.115,.20,.26)*horizonBand*(.68+.32*lace);
    water += vec3(.11,.18,.22)*tip*(.54+.42*chop.x)*fine;
    vec3 light = amber*(.26*crest+.16*sigil+.15*caustic+.13*echo)
               + gold*(.66*ridge+.14*echo+.17*lift*lace)
               + mix(amber,pearl,.4+.31*crest)*reflected*(.77+.55*lift)
               + pearl*(1.48*glints+.39*edge*lace+.12*fresnel+.33*horizonBand*tip+.125*echo);
    float strength = energy*linear_fog_fade(vertexDistance, FogStart, FogEnd);
    float cover = min(.96,surface+.29*ridge+.34*reflected);
    fragColor = vec4(water*surface+light,cover)*ColorModulator*strength;
}
