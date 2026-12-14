#version 150
uniform sampler2D Sampler0; // scene colour, before the local wind
uniform sampler2D Sampler1; // matching scene depth
uniform sampler2D Sampler2; // seamless cloud body, brushed shear, erosion and stars
uniform mat4 InverseVP;
uniform vec4 Source;      // cast foot point relative to the eye, optical weight
uniform vec4 Phase;       // authored tick, continuous seconds, azimuth, key phase
uniform vec4 Cycle;       // red illumination, gold, electrical return, external pipeline
in vec2 uv;
out vec4 fragColor;

const float TAU=6.28318530718;
float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
vec3 position(float z){
    vec4 p=InverseVP*vec4(uv*2.-1.,z*2.-1.,1.);
    return p.xyz/max(1.e-7,p.w);
}
float glitter(vec3 rd,float seconds){
    // Octahedral directions stay stable as the camera turns or the player moves.
    vec2 p=rd.xz/(abs(rd.x)+abs(rd.y)+abs(rd.z)+.0001);
    vec4 n=texture(Sampler2,p*.94+vec2(.29,.51));
    float dust=texture(Sampler2,p*3.04+.27).a;
    float twinkle=.77+.23*sin(seconds*3.4+n.x*18.+n.y*21.);
    return (1.84*n.a+.52*dust)*twinkle*(.31+1.55*n.x);
}
vec3 night(vec3 rd,float storm,float seconds){
    float horizon=exp(-max(rd.y,0.)*5.);
    vec3 low=vec3(.055,.083,.233),high=vec3(.005,.009,.044);
    vec3 base=mix(high,low,horizon);
    vec2 p=rd.xz/(.6+abs(rd.y));
    vec3 n=texture(Sampler2,p*.14+.1).rgb;
    float dust=smoothstep(.20,.86,n.r+.21*n.b);
    float river=exp(-sq((rd.x+.76*rd.y-.18+.29*n.x)*3.4));
    base+=vec3(.043,.119,.37)*river*dust;
    base+=vec3(.11,.23,.55)*n.b*dust*.31;
    base+=vec3(.54,.74,1.)*glitter(rd,seconds)*(1.-.35*storm);
    return base+vec3(.085,.008,.054)*Cycle.x*horizon;
}

// Stack sheared strata in world space. The view ray stops at the nearest opaque
// surface, so ridges, roofs and mountains can occlude part or all of the wind.
vec3 cyclone(vec3 backdrop,vec3 ray,vec3 start,float limit,float storm){
    if(storm<.002 || abs(ray.y)<.004)return backdrop;
    float heat=Cycle.x,seconds=Phase.y;
    float speed=seconds*.017+.05*heat;
    vec3 L=vec3(0.);
    float T=1.;
    for(int i=0;i<6;i++){
        float j=ray.y>0.?float(i):5.-float(i);
        float h=10.5+5.6*j;
        float d=(h-start.y)/ray.y;
        if(d<=0. || d>=limit)continue;
        vec3 p=start+ray*d;
        float radius=length(p.xz);
        if(radius>202.)continue;
        float r=log(1.+radius*.091);
        float turn=atan(p.z,p.x+.00001)/TAU;
        float a=turn+Phase.z/TAU+.126*r+speed*(1.-.088*j)+j*.063;
        vec2 coord=vec2(a,r*.58-.024*seconds+j*.247);
        vec4 field=texture(Sampler2,coord);
        vec2 warp=vec2(field.r-.5,field.b-.5);
        vec4 shear=texture(Sampler2,vec2(a*2.-seconds*.021,r*.21+j*.417)+warp*vec2(.074,.024));
        float wisp=texture(Sampler2,coord*vec2(4.,2.)+warp*.13).r;
        float blade=sin(TAU*(r*1.24-2.*a-.016*seconds+j*.36)+field.r*2.4+shear.g*.94);
        float shape=.40*field.r+.25*shear.g+.19*wisp+.16*shear.r+.157*blade;
        float aperture=(4.4+j*1.16+sin(TAU*3.*turn+seconds*.7+j)*1.7)*(1.-heat*.41);
        float support=smoothstep(aperture,aperture+4.2,radius)*(1.-smoothstep(112.,202.,radius));
        support*=smoothstep(0.,2.,limit-d)*smoothstep(0.,3.5,d);
        float cover=smoothstep(.36,.69,shape)*support;
        if(cover<.005)continue;
        float ridge=exp(-sq((shape-.56)*14.));
        float light=sat(.08+.78*shear.g+.23*field.b+.42*ridge+.12*blade);
        float tear=smoothstep(.50,.56,shape)*(1.-smoothstep(.562,.595,shape));
        float active=heat*exp(-radius*.012);
        float inner=1.-smoothstep(aperture+7.,aperture+35.,radius);
        float beds=.63+.35*sin(3.*a*TAU+r*4.7+1.7*field.r-Phase.y*.34);
        float scarlet=smoothstep(.25,.91,active*(.43+.48*inner+.68*blade+.24*beds)+.23*ridge*heat);
        vec3 blue=mix(vec3(.010,.012,.068),vec3(.177,.255,.55),light*light);
        blue+=vec3(.10,.074,.18)*ridge+vec3(.13,.21,.41)*tear;
        vec3 red=mix(vec3(.145,.006,.091),vec3(1.05,.048,.245),light);
        red+=vec3(.56,.32,.46)*pow(max(ridge,0.),4.)*(.47+.53*shear.g);
        vec3 cloud=mix(blue,red,scarlet);
        cloud+=vec3(.64,.051,.23)*active*inner*(.08+.75*ridge)*beds;
        cloud*=.55+.45*smoothstep(.08,.66,shear.r+.22*blade);
        cloud+=vec3(.27,.24,.47)*Cycle.z*pow(shear.r,2.)*(.53+ridge);
        float transmission=exp(-cover*(1.13+.62*storm)*storm);
        L+=T*(1.-transmission)*cloud;
        T*=transmission;
        if(T<.009)break;
    }
    return backdrop*T+L;
}

void main(){
    vec4 sampleColor=texture(Sampler0,uv);
    float depth=texture(Sampler1,uv).r;
    vec3 nearP=position(0.);
    vec3 hit=position(depth);
    vec3 ray=normalize(position(.99)-nearP);
    vec3 start=nearP-Source.xyz;
    vec3 p=hit-Source.xyz;
    float distance=length(hit-nearP);
    float age=Phase.x,heat=Cycle.x,gold=Cycle.y,flash=Cycle.z;
    bool key=Phase.w>.5;
    float storm=key?0.:smoothstep(28.,150.,age);
    float up=max(ray.y,0.);
    bool sky=depth>=.999999;
    float limit=sky?550.:distance;
    float shadow=1.-smoothstep(85.,206.,length(start));
    float weight=Source.w*shadow;
    vec3 base=sampleColor.rgb;
    float luma=dot(base,vec3(.23,.63,.14));
    float hot=max(0.,base.r-max(base.g,base.b));
    float keepLight=smoothstep(.32,.91,hot);
    vec3 col;
    if(sky){
        col=night(ray,storm,Phase.y);
        if(key)col=mix(col,vec3(.034,.003,.059),.6*heat);
    }else{
        float r=length(p.xz);
        float falloff=exp(-r*.060);
        float vertical=exp(-abs(p.y-1.)*.124);
        vec3 n=cross(dFdx(hit),dFdy(hit));
        n/=max(.0001,length(n));
        if(dot(n,ray)>0.)n=-n;
        vec3 lamp=vec3(0.,key?3.5:6.,0.)-p;
        float incidence=.28+.72*max(0.,dot(n,lamp/max(length(lamp),.01)));
        float surface=(.27+.83*luma)*falloff*vertical*(.38+.62*incidence);
        float haze=1.-exp(-distance*.016);
        vec3 ink=mix(vec3(.054,.085,.201),vec3(.141,.200,.395),.62*up+.33*storm);
        col=base*vec3(.18,.20,.28)+ink*luma+vec3(.008,.008,.03);
        col=mix(col,vec3(.037,.042,.118)+heat*vec3(.078,.008,.063),haze*.63);
        vec3 red=mix(vec3(1.,.009,.064),vec3(1.,.052,.223),storm);
        vec3 glow=mix(red,vec3(1.,.52,.105),gold);
        float angle=atan(p.z,p.x+.0001);
        float sweep=.75+.25*sin(r*.57+2.*angle+Phase.y*4.);
        col+=surface*mix(vec3(.075,.16,.5),glow,heat)*(.26+.91*heat)*sweep;
        col+=surface*flash*vec3(.32,.12,.32);
        // Preserve luminous details and the readability of character skins at short range.
        col=mix(col,base,max(keepLight*.85,smoothstep(.87,1.,luma)*.44));
        if(Cycle.w>.5)col=mix(col,base,.14+.74*(1.-smoothstep(.65,1.65,distance)));
    }
    col=cyclone(col,ray,start,limit,storm);
    // A lens-shaped eye at a real elevation above the caster, clipped by terrain.
    if(storm>0.){
        vec3 focus=vec3(0.,21.,0.)-start;
        float plane=dot(ray,focus);
        vec3 offset=ray*plane-focus;
        float core=length(offset);
        float line=abs(dot(offset,normalize(vec3(.001,1.,.003))));
        float visible=smoothstep(.25,2.,plane)*smoothstep(0.,3.,limit-plane);
        float bloom=exp(-core*.103)*(.42+.48*heat);
        float slit=exp(-line*3.8)*exp(-core*.125)+1.78*exp(-core*1.5);
        col+=visible*storm*(vec3(.77,.006,.13)*bloom+vec3(1.,.35,.51)*slit);
    }
    fragColor=vec4(mix(base,col,sat(weight)),sampleColor.a);
}
