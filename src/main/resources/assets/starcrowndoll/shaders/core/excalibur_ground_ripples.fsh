#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

// Continuous pigment variation across each moving crest, in world-space block units.
float grain(vec2 p) {
    vec2 cell = floor(p), d = fract(p);
    d *= d * (3.0 - 2.0*d);
    vec4 ids = dot(cell, vec2(1.0, 57.0)) + vec4(0.0, 1.0, 57.0, 58.0);
    vec4 h = fract(sin(ids) * 4375.17);
    return mix(mix(h.x,h.y,d.x), mix(h.z,h.w,d.x), d.y);
}

void main() {
    vec2 p = texCoord0;
    float r = length(p);
    if (r < 0.36 || r > 6.8) discard;
    float age = dot(vertexColor.rg, vec2(65280.0, 255.0)) / 64.0;
    float envelope = smoothstep(0.36, 0.70, r) * (1.0 - smoothstep(5.45, 6.8, r));
    float falloff = mix(1.0, 0.47, r / 6.8);
    float angle = atan(p.y, p.x);
    // Broad, uneven amber eddies under the raised sword (reference 7:23–7:28).
    float weave = sin(3.0*angle + 0.72*r - 0.039*age);
    float radius = r + (0.11 + 0.028*r) * weave
                     + 0.12 * sin(5.0*angle - 0.43*r + 0.021*age);
    float front = 0.52 + 0.125 * age;
    float spacing = 2.35;
    float behind = mod(front - radius + 0.5 * spacing, spacing) - 0.5 * spacing;
    float aa = max(fwidth(radius), 0.008);
    float width = mix(0.22, 0.13, r / 6.8);
    float crest = 1.0 - smoothstep(width * 0.25, width + aa, abs(behind));
    float belly = 1.0 - smoothstep(0.05, mix(0.80, 0.49, r / 6.8), abs(behind - 0.25));
    float born = smoothstep(-0.12, 0.08, front - radius);
    float shimmer = smoothstep(-0.80, 0.92, sin(2.0*angle - 0.43*r + 0.030*age) + 0.45*weave);
    float peak = crest * born * falloff * (0.12 + 0.72*shimmer);
    vec2 flow = p - vec2(0.014, -0.009)*age;
    float mist = 0.65*grain(flow*1.70) + 0.35*grain(flow*3.80);
    float body = belly * born * falloff * (0.42 + 0.58*shimmer);

    // Rotate the existing invocation texture on the same terrain surfaces as the traveling crests.
    float turn = age * 0.023, c = cos(turn), s = sin(turn);
    float span = mix(6.7, 4.3, smoothstep(10.0, 113.0, age));
    vec2 spiralUV = 0.5 + vec2(c*p.x + s*p.y, -s*p.x + c*p.y) / (2.0 * span);
    float spiral = 0.0;
    if (vertexColor.b > 0.001 && all(greaterThanEqual(spiralUV, vec2(0))) && all(lessThanEqual(spiralUV, vec2(1)))) {
        spiral = texture(Sampler0, (vec2(128.5) + spiralUV*127.0) / 512.0).a * vertexColor.b;
    }
    // Unequal radial splashes run out of the caster's feet as the gold fan opens.
    float spokePhase = 8.0*angle + 0.76*sin(3.0*angle) + 0.11*r + 0.12*weave + 0.65*(mist-0.5);
    float spoke = pow(max(0.0, cos(spokePhase)), 7.0);
    float reach = 3.7 + 2.7*sin(5.0*angle + 0.63);
    float spray = vertexColor.a * spoke * (1.0-smoothstep(reach-0.65, reach, r))
                * (0.55 + 0.45*cos(2.9*r - 0.32*age));
    float gold = (0.49 * body + 0.30 * spiral + 0.18 * mist * born) * (0.47 + 0.9*mist);
    float opacity = min(0.95, 0.33*peak*(0.28+mist) + gold + 1.18*spray) * envelope * smoothstep(0.0, 7.0, age);
    if (opacity < 0.006) discard;
    vec3 tint = mix(vec3(0.89, 0.49, 0.075), vec3(1.0, 0.85, 0.33),
                    clamp(0.40*peak / max(0.02, peak + gold) + spray, 0.0, 1.0));
    float fog = linear_fog_fade(vertexDistance, FogStart, FogEnd);
    fragColor = vec4(tint * opacity * 1.04, opacity) * ColorModulator * fog;
}
