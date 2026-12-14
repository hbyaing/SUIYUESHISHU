#version 150
in vec4 tint;
in vec2 uv;
in vec3 eye;
out vec4 fragColor;
void main(){
    float r=length(uv);
    float aa=min(.28,max(.015,.55*fwidth(r)));
    // The same falloff is used on the segment and its round joint.
    float core=1.-smoothstep(.035-aa,.126+aa,r);
    float halo=.93*exp(-r*r*24.)+.41*exp(-r*r*5.8);
    float falloff=tint.a*smoothstep(.65,2.35,length(eye))*(1.-smoothstep(.79,1.,r));
    vec3 glow=halo*tint.rgb+vec3(1.,.87,.99)*core;
    fragColor=vec4(glow*falloff,falloff);
}
