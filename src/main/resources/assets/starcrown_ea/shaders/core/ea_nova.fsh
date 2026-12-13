#version 150
uniform float Age;
uniform sampler2D Sampler0;
in vec3 normalView;
in vec3 eyePos;
in vec2 uv;
in float opacity;
out vec4 fragColor;

void main(){
    vec3 n=normalize(normalView);
    float face=clamp(dot(n,normalize(-eyePos)),0.,1.);
    float rim=1.-face;
    float seam=sin(uv.y*3.14159265);
    float t=Age*.05;
    vec2 q=vec2(uv.x+.047*t,uv.y);
    float a=texture(Sampler0,q).a;
    q.x+=.24*(a-.75)*seam;
    q.y=clamp(uv.y+.085*seam*sin(uv.x*18.849556-2.8*t+5.*a),.003,.997);
    vec4 broad=texture(Sampler0,q);
    float lace=texture(Sampler0,vec2(2.*q.x-.19*t,clamp(q.y+.04*sin(t*4.)*seam,.003,.997))).a;
    float hot=clamp(((broad.a*.67+.33*lace)-.52)/.48,0.,1.);
    float crack=1.-smoothstep(.001,.034,abs(hot-.57+.06*sin(16.*uv.y-t*5.)));
    float collapse=smoothstep(90.,120.,Age);
    float flash=1.-smoothstep(.5,6.5,Age);
    float pulse=.044*sin(t*7.+hot*3.)+.026*sin(t*4.+uv.y*5.);
    float thermal=hot+.32*face+.52*flash-.39*collapse+pulse;
    vec3 c=mix(vec3(.071,.002,.049),vec3(.92,.006,.03),smoothstep(.10,.44,thermal));
    c=mix(c,vec3(1.,.29,.026),smoothstep(.38,.73,thermal));
    c=mix(c,vec3(1.,.997,.78),smoothstep(.67,.92,thermal));
    c=mix(c,vec3(.58,.035,.76)*(.48+hot),collapse*.59);
    c+=vec3(1.,.63,.32)*crack*.66+vec3(1.,.54,.17)*pow(rim,5.);
    float alpha=opacity*smoothstep(collapse*1.12-.21,collapse*1.12+.04,hot+.15*rim);
    if(alpha<.004)discard;
    fragColor=vec4(c,alpha);
}
