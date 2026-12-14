#version 150
uniform sampler2D Sampler0;
uniform float Age;
uniform float Aspect;
in vec2 uv;
out vec4 fragColor;
void main(){
    vec2 p=uv*2.-1.;
    p.x*=Aspect;
    // The white stroke opens out from a hairline, reaching full white at the break cue.
    float open=smoothstep(139.5,141.1,Age);
    float cut=p.y-.061*p.x;
    float field=1.-smoothstep(-.025,.15,abs(cut)-(1.06+.061*Aspect)*open);
    float exit=smoothstep(145.1,148.5,Age);
    float alpha=field*smoothstep(139.5,139.95,Age)*(1.-exit);
    // Three independent em squares: upper left, middle, lower right.
    float advance=min(1.07,.57*Aspect);
    float side=step(.5*advance,p.x)-step(p.x,-.5*advance);
    vec2 center=side*vec2(advance,-.385);
    float scale=min(.59,Aspect*.45)*(1.+.055*(1.-smoothstep(140.,142.,Age))+.033*exit);
    vec2 letter=(p-center)*vec2(1.,-1.)/scale;
    float split=letter.y+.11*letter.x;
    float tear=smoothstep(144.7,147.7,Age);
    letter.x+=sign(split)*.22*tear*tear;
    vec2 st=vec2(.5+side*(624./2048.)+.25*letter.x,.5+letter.y);
    float inside=1.-step(.4999,max(abs(letter.x),abs(letter.y)));
    float brush=texture(Sampler0,clamp(st,0.,1.)).a*inside;
    float appear=smoothstep(140.2,141.2,Age);
    float slit=1.-smoothstep(.0008,.004+.016*tear,abs(split));
    float ink=brush*appear*(1.-tear)*(1.-slit*smoothstep(144.35,145.25,Age));
    vec3 col=mix(vec3(1.),vec3(.039,.026,.038),ink);
    fragColor=vec4(col,alpha);
}
