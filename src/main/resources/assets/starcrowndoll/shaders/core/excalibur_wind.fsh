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

void main() {
    // Filter the thin edge across a pixel footprint without sampling a neighbouring atlas row.
    float extent = min(.048, .32*fwidth(texCoord0.y));
    float center = texture(Sampler0, texCoord0).a;
    float row = .5*floor(2.*texCoord0.y);
    vec2 taps = clamp(texCoord0.yy + vec2(-extent,extent), vec2(row+.003), vec2(row+.497));
    float shoulders = texture(Sampler0, vec2(texCoord0.x,taps.x)).a
                    + texture(Sampler0, vec2(texCoord0.x,taps.y)).a;
    float density = (.5 * center + .25 * shoulders) * vertexColor.a * ColorModulator.a;
    if (density < 0.002) discard;
    float opacity = density * (0.86 + 0.14 * density);
    // A restrained scattering term preserves blue shadow edges against a bright sky.
    vec3 tint = vertexColor.rgb * ColorModulator.rgb;
    float scatter = 0.24 * density * (1.0 - density) * smoothstep(0.52, 0.94, tint.r);
    float visibility = linear_fog_fade(vertexDistance, FogStart, FogEnd);
    fragColor = vec4(tint * (opacity + scatter), opacity) * visibility;
}
