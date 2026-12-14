#version 150
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 IViewRotMat;
uniform int FogShape;
uniform mat4 WindClip;
uniform int WindSpace;
out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;

void main() {
    if (WindSpace == 0) {
        gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
        vertexDistance = fog_distance(ModelViewMat, IViewRotMat * Position, FogShape);
    } else {
        // Preserve the captured hand FOV rather than re-projecting the weapon with the world camera.
        gl_Position = WindClip * vec4(Position, 1.0);
        if (WindSpace == 2) gl_Position.z = 0.87 * gl_Position.w;
        vertexDistance = WindSpace == 2 ? 0.0 : length(Position);
    }
    texCoord0 = UV0;
    vertexColor = Color;
}
