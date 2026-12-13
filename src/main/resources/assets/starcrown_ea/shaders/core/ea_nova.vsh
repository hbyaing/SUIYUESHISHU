#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec3 normalView;
out vec3 eyePos;
out vec2 uv;
out float opacity;

void main() {
    vec4 eye = ModelViewMat * vec4(Position,1.);
    gl_Position = ProjMat*eye;
    eyePos = eye.xyz;
    normalView = mat3(ModelViewMat)*(2.*Color.rgb-1.);
    opacity = Color.a;
    uv = UV0;
}
