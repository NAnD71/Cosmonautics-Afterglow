#version 150
uniform sampler2D Sampler0;
uniform int Mode;
uniform int Box;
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
    vec3 o=Origin;
    vec3 L=normalize(Sun);
    float b=dot(o,d);
    float impact=length(cross(o,d));
    if(impact>max(1.79,Belt.y)+.25 || (b>0. && length(o)>Belt.y)) discard;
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
        // At orbital altitude a single map pixel can span most of a chunk.
        // Longitude-repeating layers provide finer albedo variation as the viewer approaches.
        float closeup=(1.-smoothstep(.07,.52,hit))*(1.-smoothstep(.91,.995,abs(n.y)));
        if(closeup>0.){
            vec3 medium=texture(Sampler0,fract(uv*11.+vec2(.41,.36))).rgb;
            vec3 micro=texture(Sampler0,fract(uv*53.+vec2(.33,.57))).rgb;
            vec2 tile=abs(fract(uv*11.+vec2(.41,.36))-.5);
            float seam=1.-smoothstep(.39,.5,tile.y);
            vec2 fine=abs(fract(uv*53.+vec2(.33,.57))-.5);
            float fineMask=1.-smoothstep(.41,.5,fine.y);
            float grain=dot(medium-vec3(.45),vec3(.07,.15,.10))*seam+
                        dot(micro-vec3(.47),vec3(.07,.08,.05))*fineMask;
            albedo*=1.+closeup*grain;
        }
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
        float haze=exp(-max(0.,length(nearest)-1.)*37.)*(1.-smoothstep(.14,.23,length(nearest)-1.));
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
