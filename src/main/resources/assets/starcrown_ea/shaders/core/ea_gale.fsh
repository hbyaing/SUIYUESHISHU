#version 150
uniform sampler2D Sampler0;
in vec4 tint;
in vec2 uv;
in vec3 eye;
out vec4 fragColor;
void main(){
    vec4 shade=texture(Sampler0,uv);
    vec4 c=shade*tint;
    c.a*=smoothstep(.65,2.35,length(eye));
    if(c.a<.003)discard;
    fragColor=c;
}
