#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 InverseVP;
uniform vec4 Lamp;
uniform vec4 Target;
uniform vec3 HitNormal;
uniform vec3 Front;
uniform float Strength;
in vec2 uv;
out vec4 fragColor;
vec3 world(float z){
    vec4 q=InverseVP*vec4(uv*2.-1.,2.*z-1.,1.);
    return q.xyz/max(.0000001,q.w);
}
float peak(float t,float mid,float width){float x=(t-mid)/width;return exp(-x*x);}
void main(){
    vec4 raw=texture(Sampler0,uv);
    float z=texture(Sampler1,uv).r;
    vec3 start=world(0.),pos=world(z),dir=normalize(world(.99)-start);
    vec3 n=cross(dFdx(pos),dFdy(pos));
    n/=max(.000001,length(n));
    if(dot(n,dir)>0.)n=-n;
    bool release=Target.w>.5;
    float t=Lamp.w;
    float ascent=release?0.:smoothstep(90.,106.,t)*(1.-.28*smoothstep(142.,178.,t));
    float impact=release?smoothstep(16.,17.,t)*(1.-smoothstep(41.,79.,t)):0.;
    float blaze=release?peak(t,1.,3.5)+step(16.,t)*.94*peak(t,16.8,3.):.73*peak(t,104.,3.3)+.38*peak(t,230.,4.4);
    float charge=release?1.-smoothstep(6.,24.,t):.27+.46*smoothstep(2.,96.,t)+.38*ascent+.42*smoothstep(162.,227.,t);
    float phase=release?t+232.:t;
    vec3 base=raw.rgb, col;
    float luma=dot(base,vec3(.23,.62,.15));
    vec3 gold=vec3(1.,.56,.115);
    vec3 cast=Lamp.xyz+vec3(0.,release?0.:2.,0.);
    bool solid=dot(HitNormal,HitNormal)>.5;
    vec3 flash=Target.xyz+(solid?HitNormal:vec3(0.,1.,0.))*4.;
    float horizon=exp(-abs(dir.y)*7.);
    if(z>=.999999){
        vec2 st=dir.xz/(.98+abs(dir.y));
        vec4 noise=texture(Sampler2,st*.82+vec2(.17,.71));
        vec3 sky=mix(vec3(.008,.015,.065),vec3(.072,.143,.291),horizon);
        vec4 haze=texture(Sampler2,st*.32+vec2(.34,.21)+vec2(phase*.00025,0.));
        sky+=vec3(.034,.057,.16)*smoothstep(.23,.83,haze.r+.17*haze.g);
        sky+=vec3(.59,.77,1.)*noise.a*(.45+.25*sin(phase*.07+noise.b*19.));
        sky+=vec3(.17,.071,.045)*horizon*(.16+ascent+impact);
        col=sky+.038*base;
    }else{
        vec3 d=cast-pos;
        float rr=length(d.xz);
        float fall=exp(-.147*rr-.17*abs(d.y));
        float face=.25+.75*max(0.,dot(n,d/max(length(d),.01)));
        float glint=smoothstep(.24,.64,base.r-base.b)*smoothstep(.48,.94,base.r);
        float foreground=1.-smoothstep(.59,1.48,length(pos));
        float farFog=1.-exp(-.009*length(pos));
        col=base*vec3(.20,.26,.44)+vec3(.016,.019,.054)+vec3(.028,.052,.13)*luma;
        col=mix(col,vec3(.046,.071,.142),farFog*.65);
        float striae=.84+.16*sin(2.*rr-.23*phase+.71*horizon);
        vec3 delta=flash-pos;
        float hitLight=impact*exp(-length(delta)*.044)*(.4+.6*max(0.,dot(n,delta/max(.01,length(delta)))));
        col+=gold*(.35+.83*luma)*(fall*face*charge*striae+.94*hitLight);
        if(release){
            vec3 path=Target.xyz-cast;
            float reach=.05+.95*smoothstep(0.,16.,t);
            float tail=smoothstep(7.75,19.5,t);
            float s=clamp(dot(pos-cast,path)/max(dot(path,path),.01),tail,reach);
            float dist=length(cast+s*path-pos);
            vec3 bow=pos-Front;
            float spread=smoothstep(1.,9.,length(path)*reach);
            bow.y-=2.6*spread;
            float head=length(bow*mix(vec3(1.,1.6,1.),vec3(.74,.89,.74),spread));
            col+=vec3(1.,.66,.18)*exp(-head*.19)*1.36*smoothstep(0.,3.,t)*(1.-smoothstep(15.,19.,t));
            col+=gold*exp(-dist/(2.4+2.5*s+2.8*smoothstep(1.,9.,length(path)*s)))*1.02*(1.-smoothstep(12.,20.,t));
            if(solid && t>=16. && t<59.){
                vec3 v=pos-Target.xyz;
                float elevation=dot(v,HitNormal);
                float distanceToHit=length(v-elevation*HitNormal);
                float bounce=exp(-.32*abs(elevation))*(.24+.76*max(0.,dot(n,HitNormal)));
                float wave=0.;
                for(int i=0;i<3;++i){
                    float j=float(i);
                    float local=t-18.-3.89*j;
                    float q=1.-clamp(local/(24.+4.5*j),0.,1.);
                    float radius=1.+(1.-q*q)*(44.-4.7*j);
                    float power=smoothstep(0.,2.5,local)*smoothstep(0.,.37,q*q);
                    wave+=power*(.68*peak(distanceToHit,radius,1.15)+.48*peak(distanceToHit,radius,4.2));
                }
                col+=gold*bounce*wave*(.24+.81*luma);
            }
        }
        col=mix(col,base,max(max(glint,.77*foreground),smoothstep(.80,1.,luma)*.60));
    }
    // Light reaches the lens only when the light source is in front of the visible surface.
    vec3 src=impact>.01?flash:cast;
    float along=dot(src-start,dir);
    float lit=smoothstep(.12,1.,along)*smoothstep(-.28,.35,length(pos-start)-along);
    float r=length((src-start)-along*dir);
    col+=lit*gold*exp(-r*(impact>.01?.115:.48))*(.18*charge+.23*ascent+.37*impact+.46*blaze);
    col+=vec3(.17,.114,.052)*blaze;
    fragColor=vec4(mix(base,col,Strength),raw.a);
}
