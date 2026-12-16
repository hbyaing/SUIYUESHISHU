#version 150
uniform sampler2D ScenePatch;
uniform vec2 BladeBase;
uniform vec2 BladeTip;
uniform vec2 CropOrigin;
uniform vec2 PatchSize;
uniform vec2 CopiedSize;
uniform float BladeRadius;
uniform float TipRadius;
uniform float Time;
uniform float PixelScale;
uniform float Pressure;
uniform float AirGain;
out vec4 fragColor;

void main() {
    vec2 blade = BladeTip - BladeBase;
    float len = length(blade);
    if (len < 2.0) discard;
    vec2 up = blade / len;
    vec2 side = vec2(-up.y,up.x);
    vec2 p = gl_FragCoord.xy - BladeBase;
    float q = dot(p,up) / len;
    if(q<=0.0 || q>=1.0)discard;
    // Projective interpolation keeps the refractive envelope on the two real grip sockets
    // even when a swing carries the far end towards the camera.
    float rawRadius = mix(BladeRadius,TipRadius,q);
    float h = q*TipRadius/max(0.01,rawRadius);
    float taper = (1.0-.21*h)*(1.0-.91*smoothstep(.81,1.0,h));
    float r = rawRadius*taper*(.80+.16*Pressure);
    float x = dot(p,side)/max(r,.01);
    if(abs(x)>=1.0)discard;
    float depth = sqrt(max(.0,1.0-x*x));
    float angle = atan(x,depth);
    float w = smoothstep(.0,.058,h)*(1.0-smoothstep(.92,1.0,h))*(1.0-smoothstep(.81,1.0,abs(x)));
    float swirl = .32*sin(11.0*h+angle*2.2-Time*.15) + .16*sin(26.0*h-Time*.23-angle);
    float phase = 10.4*h-Time*.134+swirl;
    float ridge = sin(phase+angle*2.35);
    float back = cos(1.31*phase-3.52*angle+1.6);
    float fine = sin(phase*2.1+angle*4.4-1.2);
    float roll = ridge*.66 + .32*back + .15*fine;
    float broad = x*(.75+depth)*1.6;
    float height = smoothstep(.04,.58,abs(x));
    float power = w*(.76+.54*Pressure)*min(PixelScale,max(.5,rawRadius*.043));
    vec2 shift = (side*(broad+3.6*roll)+up*(1.38*back-.9*ridge))*power;
    vec2 at = gl_FragCoord.xy-CropOrigin;
    vec2 lo=vec2(.5), hi=CopiedSize-lo;
    vec3 body=texture(ScenePatch,clamp(at+shift,lo,hi)/PatchSize).rgb;
    vec3 glint=texture(ScenePatch,clamp(at+shift*1.31,lo,hi)/PatchSize).rgb;
    vec3 base=texelFetch(ScenePatch,ivec2(clamp(floor(at),vec2(0),CopiedSize-1.0)),0).rgb;
    float rim = mix(.012,.069,height)*w*(.72+.28*back);
    float streak = (1.0-smoothstep(.015,.085+fwidth(ridge),abs(ridge)))*(.5+.5*back)*height*w;
    vec3 air=mix(base,mix(body,glint,vec3(.0,.16,.38)),w*.96);
    air=mix(air,vec3(.66,.89,.99),rim);
    air+=vec3(.69,.91,1.0)*(.135+.08*Pressure)*streak;
    fragColor=vec4(mix(base,air,AirGain),1.0);
}
