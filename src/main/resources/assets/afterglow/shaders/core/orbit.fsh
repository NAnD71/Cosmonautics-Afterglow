#version 150
uniform sampler2D Sampler0;
uniform int Mode;
uniform int Box;
uniform int Relief;
uniform float Alpha;
uniform float Surface;
uniform vec3 Origin;
uniform vec3 Sun;
uniform vec4 Spin;
uniform vec3 Halo;
uniform vec4 Belt;
uniform vec3 BeltColor;
in vec3 Ray;
out vec4 fragColor;
const float PI=3.14159265;
vec2 longitude(vec3 p){
    return vec2(atan(p.x,-p.z)/(2.*PI)+.5,asin(clamp(p.y,-1.,1.))/PI+.5);
}
vec3 local(vec3 p){ return p+2.*cross(Spin.xyz,cross(Spin.xyz,p)+Spin.w*p); }
// BEGIN LOW ORBIT. Kept in sync with the post-Iris pass by tools/preview_orbit.py.
// Lattice interpolation in planet coordinates. No polar UV scale or repeating atlas tiles.
vec4 noiseHash(uvec4 v) {
    v^=v>>16u; v*=0x7feb352du;
    v^=v>>15u; v*=0x846ca68bu;
    return vec4(v^(v>>16u))*(1./4294967296.);
}
float terrainNoise(vec3 p) {
    vec3 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    uvec3 cell=uvec3(ivec3(i));
    uvec4 k=cell.x+cell.y*198491317u+cell.z*6542989u+uvec4(0u,1u,198491317u,198491318u);
    vec4 v=mix(noiseHash(k),noiseHash(k+6542989u),f.z);
    return mix(mix(v.x,v.y,f.x),mix(v.z,v.w,f.x),f.y)-.5;
}
const mat3 twist=mat3(.00,.80,.60, -.80,.36,-.48, -.60,-.48,.64);
float strata(vec3 p, float footprint) {
    float h=0., amp=.62;
    for(int i=0;i<7;i++){
        if(footprint>=.8)break;
        h+=terrainNoise(p)*amp*(1.-smoothstep(.23,.8,footprint));
        p=twist*p*2.13+vec3(31.7,13.4,7.);
        amp*=.58; footprint*=2.13;
    }
    return h;
}
float billows(vec3 p,float pixel){
    // Wind and the smaller filaments use the same, continuous body-fixed domain.
    vec3 flow=vec3(terrainNoise(p),terrainNoise(p.yzx+11.),terrainNoise(p.zxy-21.));
    vec3 q=p+flow*.72;
    q+=.25*vec3(terrainNoise(q*3.2),terrainNoise(q.zxy*3.2),terrainNoise(q.yzx*3.2));
    return strata(q*2.,pixel*4.)+.42*strata(q*13.8,pixel*27.);
}
vec3 nearOrbit(vec3 base, vec3 n, vec3 normal, vec3 d, vec3 light,
               float pixel, float mu, float lit, float limb) {
    vec3 q=n*86.;
    vec3 fold=vec3(terrainNoise(q),terrainNoise(q.yzx+7.),terrainNoise(q.zxy-3.));
    q+=fold*.64;
    float h=strata(q*2.7,pixel*420.);
    float fine=strata(q*15.,pixel*2200.);
    float ridges=1.-smoothstep(.01,.26,abs(h+fine*.24));
    float height=.35*h+ridges*.16+.23*fine;
    float level=dot(base,vec3(.25,.6,.15));
    float sea=0.;
    vec3 cloudColor,rocks;
    float cover;
    if(Relief==1){
        // The original atlas includes baked clouds. Reconstruct the broad basins
        // underneath, then light a separate high cloud layer.
        float basin=strata(n*33.+vec3(1.8,7.6,1.2),pixel*33.);
        float crust=.43*level+.21+.59*basin+.38*h+.11*fine;
        sea=1.-smoothstep(.376,.431,crust);
        vec3 shoals=mix(vec3(.012,.061,.145),vec3(.018,.31,.37),smoothstep(.14,.37,crust));
        shoals+=vec3(.08,.36,.27)*smoothstep(.345,.41,crust);
        rocks=mix(vec3(.06,.21,.22),vec3(.69,.45,.25),smoothstep(.46,.62,crust+.1*ridges));
        rocks=mix(rocks,vec3(.81,.91,.91),smoothstep(.61,.77,crust+.095*ridges));
        rocks=mix(rocks,shoals,sea);
        cloudColor=vec3(.89,.963,1.); cover=.058;
    }else if(Relief==2){
        float basalt=base.r+.41*h+.15*fine;
        rocks=mix(vec3(.145,.045,.07),vec3(.76,.265,.107),smoothstep(.18,.7,basalt));
        rocks=mix(rocks,vec3(.97,.66,.38),smoothstep(.70,.94,basalt+.18*ridges));
        cloudColor=vec3(1.,.71,.46); cover=.135;
    }else{
        rocks=mix(vec3(.028,.036,.12),vec3(.024,.39,.32),smoothstep(.08,.44,base.g+.49*h+.15*fine));
        rocks=mix(rocks,vec3(.52,.34,.71),smoothstep(.27,.63,base.b+.28*h+.16*ridges));
        cloudColor=vec3(.78,.74,1.); cover=.055;
    }
    // The same tangent step on every frame avoids 2x2 derivative blocks on lit peaks.
    vec3 stepSun=(light-n*dot(n,light))*.21;
    float delta=terrainNoise(q*2.7+stepSun)-terrainNoise(q*2.7-stepSun);
    float detail=terrainNoise(q*8.+stepSun)-terrainNoise(q*8.-stepSun);
    float relief=delta*(.46-1.56*smoothstep(.0,.07,abs(h))*sign(h)*ridges);
    relief=clamp(relief+.37*detail*(1.-smoothstep(.00022,.00075,pixel)),-.235,.235);
    relief*=1.-smoothstep(.00055,.0026,pixel);
    rocks=mix(rocks,base,.19)*(1.+(.38*height-relief)*(1.-sea));
    float spec=pow(max(0.,dot(reflect(d,normal),light)),72.);
    vec3 surface=rocks*(lit+.06)+sea*spec*lit*vec3(.44,.58,.67);
    // Thin cloud shell. Project rays and sunlight to different positions for parallax and shadow.
    float depth=min(.0021,max(0.,length(Origin)-1.)*.42);
    vec3 eyeCloud=normalize(n-d*(depth/max(.18,-dot(d,n))));
    vec3 sunCloud=normalize(n+light*(depth/max(.24,mu)));
    float weather=billows(eyeCloud*35.,pixel*35.)+.33*strata(eyeCloud*1050.,pixel*1400.);
    float shade=billows(sunCloud*35.,pixel*35.)+.33*strata(sunCloud*1050.,pixel*1400.);
    float thick=smoothstep(cover-.083,cover+.23,weather);
    surface*=1.-.36*smoothstep(cover-.06,cover+.23,shade)*smoothstep(.02,.38,mu);
    float edge=clamp((weather-shade)*.58,-.14,.14);
    float opacity=Relief==2?.43:.85;
    vec3 vapor=cloudColor*(.06+lit*(.84+edge+.12*thick));
    surface=mix(surface,vapor,thick*opacity);
    float day=smoothstep(-.31,.46,mu);
    vec3 air=mix(Halo,vec3(.93,.96,1.),.27)*(.10+.79*day);
    surface=mix(surface,air,.024+.65*limb);
    surface+=vec3(.006,.011,.027)+Halo*limb*(.04+.16*day);
    return surface+vec3(1.,.39,.13)*.13*exp(-abs(mu)*10.)*(.38+limb);
}
// END LOW ORBIT
float density(float r) {
    float innerRadius=Box==0 ? Belt.x : max(1.734,Belt.x);
    float u=(r-innerRadius)/max(.001,Belt.y-innerRadius);
    if(u<=0.||u>=1.) return 0.;
    float fade=smoothstep(0.,.054,u)*(1.-smoothstep(.90,1.,u));
    float spread=clamp(fwidth(u)*115.,0.,1.);
    float grooves=.52+.11*sin(125.*u)+.05*sin(215.*u)+(.09*sin(470.*u)+.06*sin(820.*u))*(1.-spread);
    float division = smoothstep(.014,.024,abs(u-.65))*(.34+.66*smoothstep(.004,.009,abs(u-.836)));
    float gap=.46+.54*smoothstep(.001,.033,abs(u-.238));
    return fade*gap*division*grooves*(.74+.27*sin(u*14.+2.)+.31*smoothstep(.20,.3,u));
}
float intersect(vec3 o,vec3 d) {
    if(Box==0){
        float b=dot(o,d);
        float h=1.-dot(cross(o,d),cross(o,d));
        return h<0. ? -1. : -b-sqrt(max(h,0.));
    }
    vec3 inv=1./(d+vec3(1e-8));
    vec3 a=(-vec3(1)-o)*inv, b=(vec3(1)-o)*inv;
    vec3 lo=min(a,b), hi=max(a,b);
    float near=max(lo.x,max(lo.y,lo.z)), far=min(hi.x,min(hi.y,hi.z));
    return far>=near ? near : -1.;
}
void main() {
    if(Mode==2){
        fragColor=vec4(texture(Sampler0,Ray.xy*.5+.5).rgb,Alpha);
        return;
    }
    vec3 d=normalize(Ray);
    if(Mode==0){
        fragColor=vec4(texture(Sampler0,longitude(d)).rgb,Alpha);
        return;
    }
    d=local(d);
    float rayPixel=max(length(dFdx(d)),length(dFdy(d)));
    vec3 o=Origin;
    vec3 L=normalize(Sun);
    float b=dot(o,d);
    float impact=length(cross(o,d));
    if(impact>max(1.79,Belt.y)+.25 || (b>0. && length(o)>max(1.23,Belt.y))) discard;
    float hit=intersect(o,d);
    vec3 axis=normalize(vec3(sin(Belt.z),cos(Belt.z),Belt.w));
    vec3 color=vec3(0.);
    float alpha=0.;
    if(hit>0.){
        vec3 p=o+d*hit;
        vec3 n=normalize(p);
        vec3 face = step(max(max(abs(p.x),abs(p.y)),abs(p.z))-.00003,abs(p))*sign(p);
        vec3 normal= Box==0 ? n : normalize(mix(n,face,.82));
        vec2 uv=longitude(n);
        vec3 albedo=texture(Sampler0,uv).rgb;
        float mu=dot(normal,L);
        float daylight=smoothstep(-.18,.16,mu);
        float limb=pow(clamp(1.+dot(d,normal),0.,1.),2.3);
        float shadow=0.;
        if(Belt.y>0. && abs(dot(L,axis))>.0001){
            float t=-dot(p,axis)/dot(L,axis);
            if(t>0.) shadow=density(length(p+t*L));
        }
        float lit=(.16*daylight+.82*sqrt(max(mu,0.)))*(1.-.75*shadow);
        color=albedo*(lit+.063)+vec3(.008,.012,.034);
        color+=Halo*limb*(.17+.58*smoothstep(-.42,.58,mu));
        color+=vec3(1.,.37,.11)*.10*exp(-abs(mu)*9.)*(.42+limb);
        color+=vec3(.6,.94,1.)*pow(max(0.,dot(reflect(d,normal),L)),32.)*.28
                *smoothstep(.02,.24,albedo.b-albedo.r);
        // Fade in by eye-to-hit distance, not altitude alone. Keep the far disc intact.
        if(Relief!=0 && hit<.89){
            float pixel=rayPixel*hit/max(.085,abs(dot(d,normal)));
            float closeup=1.-smoothstep(.20,.89,hit);
            color=mix(color,nearOrbit(albedo,n,normal,d,L,pixel,mu,lit,limb),closeup);
        }
        // Soft highlight shoulder to retain the ice and cloud highlights at the limb.
        vec3 excess=max(vec3(0.),color-.78);
        color=min(color,vec3(.78))+.22*(1.-exp(-excess/.22));
        color*=Surface;
        alpha=Surface;
    } else if (Box==0 && length(o)>1. && impact<1.23) {
        // Outward rays inside the upper atmosphere still see mist. Integrate from
        // the camera, avoiding a hard boundary where the tangent passes behind it.
        vec3 nearest=o-min(0.,b)*d;
        vec3 n=normalize(nearest);
        float haze=exp(-max(0.,length(nearest)-1.)*mix(62.,37.,smoothstep(1.15,1.7,length(o))))*(1.-smoothstep(.14,.23,length(nearest)-1.));
        float halo=haze*(1.-smoothstep(-.16,.35,b))*(.15+.84*smoothstep(-.42,.5,dot(n,L)));
        color=Halo*halo*Surface;
        alpha=halo*Surface;
    }
    if(Belt.y>0. && abs(dot(d,axis))>.00001){
        float t=-dot(o,axis)/dot(d,axis);
        if(t>0. && (hit<0. || t<hit)){
            vec3 p=o+t*d;
            float r=length(p);
            float opacity=density(r);
            if(opacity>0.){
                float shade=(intersect(p,L)>0.) ? .12 : 1.;
                if(Box==0 && dot(p,L)<0.) shade=.14+.86*smoothstep(.92,1.08,length(cross(p,L)));
                float lit=.48+.74*sqrt(abs(dot(L,axis)));
                vec3 dust=mix(BeltColor,vec3(.95,.97,1.),.20+.18*sin(r*19.))*lit*shade;
                float a=1.-exp(-opacity*1.45/max(.22,abs(dot(d,axis))));
                color=color*(1.-a)+dust*a;
                alpha+=a*(1.-alpha);
            }
        }
    }
    if(alpha<.001) discard;
    fragColor=vec4(color/max(alpha,.001),alpha*Alpha);
}
