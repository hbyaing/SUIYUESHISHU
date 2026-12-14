#version 150
uniform float Mode;
uniform float Age;
uniform float HandSide;
in vec3 localPos;
in vec2 texCoord;
in vec4 vertexColor;
out vec4 fragColor;
float sat(float x){return clamp(x,0.0,1.0);}
float hash(vec3 p){return fract(sin(dot(p,vec3(127.1,311.7,74.7)))*43758.5453);}
float noise(vec3 p){
    vec3 i=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);
    return mix(mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x),mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x),f.y),
               mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x),mix(hash(i+vec3(0,1,1)),hash(i+vec3(1,1,1)),f.x),f.y),f.z);
}
void main(){
    if(Mode<1.5){
        vec2 q=vec2(fract(texCoord.x*.5)*2.,texCoord.y)*2.-1.;
        vec2 d=abs(q);
        float alpha,hot;
        if(texCoord.x<1.5){
            hot=1.-smoothstep(.05,.40,d.y);
            alpha=hot+.34*exp(-4.7*d.y*d.y);
        }else{
            float x=exp(-d.y*(38.+115.*d.x)-2.65*d.x);
            float y=exp(-d.x*(63.+115.*d.y)-4.8*d.y);
            hot=max(x,y);
            alpha=hot*1.65+.68*exp(-6.2*length(q*vec2(1.,.63)));
            alpha*=1.-smoothstep(.76,1.,max(d.x,d.y));
        }
        alpha=sat(alpha)*vertexColor.a;
        if(alpha<.012)discard;
        vec3 color=vertexColor.rgb*(.53+.68*hot);
        if(Mode>.5)fragColor=vec4(1.85*color*alpha,gl_FragCoord.z);
        else fragColor=vec4(color,alpha);
        return;
    }
    if(Mode<2.5){
        vec2 q=texCoord*2.0-1.0;
        float opening=smoothstep(80.0,87.0,Age)*(1.0-.17*smoothstep(110.0,114.0,Age));
        if(opening<.005)discard;
        q/=opening;
        float r=length(q),time=Age*.075;
        float depth=sqrt(max(0.0,1.0-r*r/.74));
        vec3 sphere=vec3(q,depth);
        float clouds=noise(sphere*5.2+vec3(0.,time*.25,-time*.48))*.65
                    +noise(sphere*14.8+vec3(time*.39,0.,time*.27))*.35;
        float edge=abs(r-.84);
        float shell=exp(-edge*edge/.00020);
        float rim=exp(-edge*edge/.0070);
        float interior=(1.0-smoothstep(.72,.85,r));
        float liquid=smoothstep(.27,.74,clouds+.52*(1.0-r));
        float flare=exp(-abs(q.y)*110.0-abs(q.x)*1.65);
        vec3 orange=vec3(.97,.53,.19),gold=vec3(1.0,.88,.32),whiteGold=vec3(1.,.987,.67);
        vec3 body=mix(orange,gold,liquid);
        body=mix(body,whiteGold,smoothstep(.33,.95,depth+clouds*.36));
        body=mix(body,vec3(1.,.77,.36),rim*.55)+vec3(.15,.16,.13)*shell+flare*.38;
        float halo=exp(-max(r-.84,0.0)*19.0)*.52;
        float alpha=sat(interior+rim*.85+halo+flare*.9)*(1.0-smoothstep(.95,1.0,max(abs(q.x),abs(q.y))));
        fragColor=vec4(body,alpha*opening);return;
    }
    vec2 q=localPos.xy*vec2(HandSide,1.);
    float r=length(q);
    bool localLight=Mode>4.5;
    bool spectator=Mode>3.5&&!localLight;
    float extent=spectator?1.-smoothstep(1.05,1.42,r):1.;
    if(extent<.002)discard;
    vec3 col=vec3(.004,.003,.009);
    float alpha=localLight?0.:1.;
    if(Age>=111.&&Age<119.){
        float impulse=smoothstep(111.,113.5,Age)*(1.-smoothstep(116.,119.,Age));
        float ring=(Age-112.)*.45;
        float phi=atan(q.y,q.x);
        float streak=pow(.5+.5*cos(phi*127.+5.*sin(phi*9.)),7.)*(.45+.55*sin(phi*11.5+r*13.));
        float red=exp(-abs(r-ring)*4.)+.18*streak;
        float cyan=exp(-abs(r-ring-.045)*58.);
        float violet=exp(-abs(r-ring+.035)*75.);
        col=mix(vec3(.96,.006,.027)*(.64+red),vec3(.0,1.,.86),cyan);
        col=mix(col,vec3(.66,.04,.94),violet);
        if(localLight)alpha=impulse*(Age<114.?.76:.15+.62*max(cyan,violet));else col*=impulse;
    }
    if(localLight&&Age>=125.&&Age<144.){
        float ignition=smoothstep(125.,130.,Age)*(1.-smoothstep(141.,144.,Age));
        float core=exp(-r*r/.0038);
        float halo=.77*exp(-r*r/.022);
        float lines=0.,fringe=0.;
        vec2 directions[4]=vec2[4](normalize(vec2(-.30,.96)),normalize(vec2(-.60,-.80)),
                                     normalize(vec2(.46,-.89)),normalize(vec2(1.,-.29)));
        for(int i=0;i<4;i++){
            vec2 beam=directions[i];
            float axial=dot(q,beam);
            float width=(i==3?.012:.022)+max(axial,0.)*(i==0?.027:.006);
            float distance=abs(q.x*beam.y-q.y*beam.x)/width;
            float outward=smoothstep(-.02,.025,axial);
            lines=max(lines,outward*exp(-distance*distance));
            fringe=max(fringe,.56*outward*exp(-distance*distance*.14));
        }
        float edge=max(abs(q.x),abs(q.y));
        float falloff=Mode>5.5?1.-smoothstep(1.05,1.6,edge):1.;
        float white=max(core,lines);
        // Straight-alpha foreground: the energy envelope is applied once by the blend state.
        col=mix(vec3(.76,.82,1.),vec3(1.),smoothstep(.02,.83,white));
        alpha=clamp(white+max(fringe,halo),0.,1.)*ignition*falloff;
        float sweep=smoothstep(139.5,140.4,Age)*(1.-smoothstep(141.,143.5,Age));
        float slash=exp(-pow((q.y-.56*q.x-(Age-141.)*.6)/.29,2.))*sweep*falloff;
        col=mix(col,vec3(1.),slash);alpha=max(alpha,slash);
    }
    if(!localLight&&Age>140.){
        float seed=fract(sin(dot(texCoord,vec2(127.1,311.7)))*43758.5453);
        float flight=smoothstep(140.,148.,Age);
        vec3 px=vertexColor.rgb/max(fwidth(vertexColor.rgb),vec3(.0001));
        float bevel=1.-smoothstep(.35,1.9,min(px.r,min(px.g,px.b)));
        float face=sin((Age-140.)*(.29+seed*.28)+seed*9.);
        float edgeLight=bevel*(.25+.75*max(0.,face));
        float gleam=smoothstep(.72,.985,seed)*smoothstep(.1,.96,face);
        vec3 shard=mix(vec3(.008,.006,.019),vec3(.85,.88,1.),gleam);
        col=mix(col,shard+edgeLight*vec3(.28,.26,.42),flight);
    }
    if(alpha<.002)discard;
    fragColor=vec4(col,alpha*extent);
}
