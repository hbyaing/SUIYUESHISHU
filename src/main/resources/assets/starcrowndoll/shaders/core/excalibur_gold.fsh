#version 150
#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform mat4 ProjMat;
uniform vec4 GuardUV;
uniform vec4 SwordUV;
uniform float BladeCharge;
uniform float Surge;
uniform float Shimmer;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec4 vertexColor;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;
in vec4 normal;
out vec4 fragColor;

void main() {
    vec4 surface = texture(Sampler0, texCoord0);
    if (surface.a < 0.1) discard;

    if (all(greaterThan(texCoord0, GuardUV.xy)) && all(lessThan(texCoord0, GuardUV.zw))) {
        vec2 uv = (texCoord0 - GuardUV.xy) / (GuardUV.zw - GuardUV.xy);
        // Recover the transverse normal from the vanilla entity vertex shader in both GUI and held views.
        vec2 facing = clamp(normal.xy / vec2(ProjMat[0][0], ProjMat[1][1]), -1.0, 1.0);
        float along = uv.x + 0.10 * (uv.y - 0.5) + 0.36 * facing.x - 0.15 * facing.y;
        float reflection = 1.0 - smoothstep(0.025, 0.24, abs(along - 0.48));
        float gold = smoothstep(0.04, 0.24, surface.r - surface.b);
        surface.rgb = mix(surface.rgb, vec3(1.0, 0.91, 0.70), gold * reflection * 0.38);
    }

    vec4 lit = surface * vertexColor * ColorModulator;
    lit.rgb = mix(overlayColor.rgb, lit.rgb, overlayColor.a);
    lit *= lightMapColor;
    if (BladeCharge > 0.0 || Surge > 0.0) {
        // Coordinates in the source OBJ's 512 x 1024 atlas, independent of Minecraft atlas packing.
        vec2 p = (texCoord0 - SwordUV.xy) / SwordUV.zw * vec2(512.0, 1024.0);
        bool blade = p.x >= 7.0 && p.x <= 217.0 && p.y >= 7.0 && p.y <= 1017.0;
        bool baseCap = abs(p.x - 422.5) < 2.0 && abs(p.y - 954.4) < 1.5;
        if (blade || baseCap) {
            float width = max(1.5, 103.5 * sqrt(clamp((p.y - 8.5) / 98.0, 0.0, 1.0)));
            float across = baseCap ? 0.0 : min(1.0, abs(p.x - 112.0) / width);
            float edge = smoothstep(.64, .94, across);
            float ridge = 1.0 - smoothstep(.02, .38, across);
            float silver = dot(surface.rgb, vec3(.2126, .7152, .0722));
            vec2 facing = normal.xy / vec2(ProjMat[0][0], ProjMat[1][1]);
            float bevel = clamp(dot(facing, vec2(.82, .25)), -1.0, 1.0);
            vec3 emission = mix(vec3(.98, .815, .59), vec3(1.0, .98, .875), edge);
            emission += vec3(.055, .065, .085) * ridge;
            emission *= .91 + .09 * silver + .038 * bevel * (1.0 - .6 * edge);
            lit.rgb = mix(lit.rgb, max(lit.rgb, emission * ColorModulator.rgb), BladeCharge);
            if (Surge > 0.0) {
                // Warm facets, dark engraved lettering and a narrow hot bevel on the original OBJ.
                float y = baseCap ? 0.0 : clamp((1016.-p.y)/1008.,0.,1.);
                float ignite = smoothstep(-.075,.075,Surge*1.17-.085-y);
                float drain = smoothstep(-.075,.075,(Surge-1.)*1.17-.085-(1.-y));
                float travel = pow(.5+.5*cos(6.283185*(1.3*y-Shimmer*.75+.11*across)),9.);
                float face = smoothstep(.34,.93,silver+.10*bevel);
                vec3 metal = mix(vec3(.99,.48,.016),vec3(1.,.90,.22),face);
                metal = mix(metal,vec3(1.,.998,.71),edge*.92);
                metal += (.48*ridge+travel)*vec3(.06,.102,.21);
                metal *= mix(vec3(.68,.55,.31),vec3(1.),smoothstep(.29,.60,silver));
                lit.rgb=mix(lit.rgb,metal*ColorModulator.rgb,ignite*(1.-drain));
            }
        }
    }
    fragColor = linear_fog(lit, vertexDistance, FogStart, FogEnd, FogColor);
}
