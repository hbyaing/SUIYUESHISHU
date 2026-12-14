#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec4 tint;
out vec2 uv;
out vec3 eye;
void main(){
    vec4 p=ModelViewMat*vec4(Position,1.);
    gl_Position=ProjMat*p;
    eye=p.xyz;
    tint=Color;
    uv=UV0;
}
