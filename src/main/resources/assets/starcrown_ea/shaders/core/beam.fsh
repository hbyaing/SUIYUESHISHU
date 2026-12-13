#version 150
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float Time;
uniform float GlowPass;
in vec4 vertexColor;
in vec2 texCoord;
in vec3 viewPosition;
out vec4 fragColor;

void main() {
    // Flow in world-distance UVs. Warp only the brush strokes, never the sprite rows.
    float row = floor(texCoord.y*8.);
    float v = texCoord.y*8.-row;
    float u = texCoord.x;
    float dist = length(viewPosition);
    float footprint = fwidth(u);
    if (row < 2.5 || row > 6.5) {
        float bend = sin(12.56637*u + 4.3*v - Time*4.1)
                   + .45*sin(31.41593*u - 8.7*v + Time*6.7);
        v += v*(1.-v)*.19*bend*(1.-smoothstep(.01,.12,footprint));
        u += .018*sin(11.*v+Time*2.6);
    }
    vec2 uv = vec2(u, (row + clamp(v,.002,.998))*.125);
    vec4 ink = texture(Sampler0,uv);
    // Keep distant streaks legible without a full-screen blur or a second scene copy.
    if (footprint > .012 && row < 2.5) {
        vec2 du = vec2(min(footprint*.33,.13),0.);
        vec4 avg = .5*(texture(Sampler0,uv+du)+texture(Sampler0,uv-du));
        ink = mix(ink,avg,.65*smoothstep(.012,.07,footprint));
    }
    vec4 result = ink * vertexColor * ColorModulator;
    result.a *= smoothstep(.18,1.08,dist);
    if (result.a < .003) discard;
    if (GlowPass > .5) {
        // Straight-alpha light, paired with SRC_ALPHA/ONE in the JSON.
        result.rgb *= vec3(1.,.89,.86);
    } else {
        float after = smoothstep(7.3,9.3,Time);
        vec3 violet = vec3(.65*ink.r+.24*ink.b,.39*ink.g,.98*ink.r+.24*ink.b);
        if (row < 1.5 || row > 6.5)
            result.rgb = mix(result.rgb,violet*vertexColor.rgb,after*.83);
    }
    fragColor = result;
}
