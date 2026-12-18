#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
in vec2 GlassUV;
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
// Smooth, planet-fixed weather. Reduce each octave when a pixel footprint
// approaches the size of a cell, especially in the foreshortened limb.
float seed2(vec2 v){
    vec3 a=fract(v.xyx*vec3(.1031,.1030,.0973));
    a+=dot(a,a.yzx+33.33);
    return fract((a.x+a.y)*a.z);
}
float cells(vec2 p){
    vec2 i=floor(p),f=fract(p);
    f=f*f*f*(f*(f*6.-15.)+10.);
    return mix(mix(seed2(i),seed2(i+vec2(1,0)),f.x),
               mix(seed2(i+vec2(0,1)),seed2(i+vec2(1)),f.x),f.y);
}
float weather(vec2 p){
    float res=max(length(dFdx(p)),length(dFdy(p)));
    float v=.5,a=.49;
    for(int i=0;i<6;i++){
        float fade=1.-smoothstep(.16,.62,res);
        v+=a*fade*(cells(p)-.5);
        p=mat2(1.66,-1.24,1.24,1.66)*p+vec2(17.3,12.4);
        res*=2.072;
        a*=.512;
    }
    return v;
}
vec3 marble(vec3 n){
    vec2 p=n.xy+vec2(.37,-.51)*(n.z-1.);
    vec2 base=p*61.+vec2(23.73,12.49);
    float hill=weather(base+vec2(1.27,-.32));
    float relief=weather(base*3.8+vec2(8.37,6.53)+hill*1.5);
    float land=hill*.70+relief*.30;
    vec3 sea=mix(vec3(.012,.065,.165),vec3(.018,.26,.43),smoothstep(.20,.51,land));
    sea=mix(sea,vec3(.055,.57,.61),smoothstep(.49,.541,land));
    vec3 coast=mix(vec3(.032,.23,.21),vec3(.42,.54,.395),smoothstep(.30,.78,relief));
    vec3 color=mix(sea,coast,smoothstep(.54,.554,land));
    color=mix(color,vec3(.76,.855,.86),smoothstep(.67,.76,land+.11*(relief-.5)));
    color=mix(color,vec3(.73,.87,.94),smoothstep(.77,.95,abs(n.y)+.12*(hill-.5)));
    // Wind bends the broad fronts before higher-frequency filaments are added.
    vec2 wind=vec2(weather(base*.80+vec2(1.9,4.1)),weather(base*.66+vec2(-1.3,2.7)))-.5;
    vec2 q=(p*mat2(.93,.36,-.36,.93))*vec2(104.,266.)+vec2(4.92,12.72);
    q+=wind*vec2(2.,3.5);
    float vapor=weather(q);
    float streak=weather(q*vec2(3.8,6.1)+wind*3.5);
    float cloud=.76*vapor+.24*streak;
    float cover=smoothstep(.44,.659,cloud);
    color*=1.-.14*smoothstep(.41,.58,cloud);
    vec3 silver=mix(vec3(.61,.77,.86),vec3(.96,.985,1.),smoothstep(.39,.70,cloud+.16*(streak-.5)));
    return mix(color,silver,cover*.96);
}
vec4 blueWorld(vec3 o,vec3 d,vec3 L){
    float h=length(o),hit=intersect(o,d);
    float theta=acos(clamp(dot(-d,normalize(o)),-1.,1.));
    float beta=asin(clamp(1./h,0.,1.));
    float width=clamp(.014*beta,.0002,.016);
    float edge=theta-beta;
    if(hit<=0.){
        if(Box!=0 || edge>width*4.) discard;
        vec3 v=normalize(o-d*min(dot(o,d),0.));
        float glow=exp(-max(edge,0.)/width);
        float light=.22+.78*smoothstep(-.32,.51,dot(v,L));
        vec3 tint=mix(vec3(.035,.20,.6),vec3(.22,.76,.98),glow);
        return vec4(tint*light,glow*.94);
    }
    vec3 p=o+d*hit;
    vec3 n=normalize(p);
    float mu=dot(n,L);
    float day=smoothstep(-.22,.16,mu);
    float sun=.37+.63*sqrt(max(mu,0.));
    vec3 color=marble(n)*(.11+day*sun);
    color+=vec3(.006,.018,.054);
    float rim=Box==0?exp(-abs(edge)/(width*1.4)):pow(max(0.,1.+dot(d,n)),8.);
    float air=(1.-exp(-hit*13.))*(.86-.70*smoothstep(1.07,1.75,h));
    color=mix(color,vec3(.075,.375,.64)*(.21+.79*day),air);
    color+=vec3(.10,.42,.58)*rim*(.28+.5*day);
    color+=vec3(.91,.361,.162)*(.05+.21*rim)*exp(-abs(mu)*15.);
    return vec4(min(color,vec3(1.)),1.);
}
vec4 stellarDisc(vec3 d){
    vec3 center=normalize(Sun);
    if(dot(d,center)<=0.)discard;
    float px=max(length(dFdx(d)),length(dFdy(d)));
    float radius=max(Surface,px*.78);
    vec3 transverse=d-center*dot(d,center);
    float r=length(transverse)/radius;
    if(r>6.)discard;
    vec3 ex=normalize(cross(abs(center.y)>.98?vec3(1,0,0):vec3(0,1,0),center));
    vec2 uv=vec2(dot(transverse,ex),dot(transverse,cross(center,ex)))/radius;
    float aa=clamp(.72*px/radius,.0004,.68);
    float disk=1.-smoothstep(1.-aa,1.+aa,r);
    float mu=sqrt(max(0.,1.-r*r));
    float plasma=weather(uv*6.3+vec2(47.,9.));
    vec3 core=mix(vec3(1.,.78,.47),vec3(1.,.993,.935),smoothstep(0.,.85,mu));
    core+=vec3(0.,.055,.14)*(plasma-.44);
    float u=max(0.,r-1.);
    vec2 radial=uv/max(.01,r);
    float stream=cells(radial*17.+vec2(4.,12.))*.65+cells(radial*40.)*.35;
    float haze=.61*exp(-u*6.)+(.16+.23*stream)*exp(-u*1.34)+.11*exp(-u*.73);
    haze*=1.-smoothstep(3.,5.,u);
    vec3 corona=mix(vec3(1.,.55,.22),vec3(1.,.89,.65),exp(-u*2.7));
    float fade=smoothstep(0.,.6,Surface/max(px,1e-6));
    return vec4(mix(corona,core,disk),mix(min(.93,haze),1.,disk)*fade*Alpha);
}
void celestial() {
    if(Mode==2){
        fragColor=vec4(texture(Sampler0,Ray.xy*.5+.5).rgb,Alpha);
        return;
    }
    vec3 d=normalize(Ray);
    if(Mode==4){fragColor=stellarDisc(d);return;}
    if(Mode==0){
        fragColor=vec4(texture(Sampler0,longitude(d)).rgb,Alpha);
        return;
    }
    d=local(d);
    vec3 o=Origin;
    vec3 L=normalize(Sun);
    if(Mode==3){
        vec4 blue=blueWorld(o,d,L);
        fragColor=vec4(blue.rgb,blue.a*Alpha);
        return;
    }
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
void main(){
    if(GlassUV.x<0.){celestial();return;}
    // Iris depthtex1 still includes the opaque hull and cargo behind the pane.
    // Leave Bliss in charge of those pixels and all unrelated translucency.
    ivec2 px=ivec2(gl_FragCoord.xy);
    if(any(greaterThanEqual(px,textureSize(Sampler1,0))) || texelFetch(Sampler1,px,0).r<.99999994)discard;
    vec4 glass=texture(Sampler2,GlassUV);
    if(glass.a<.004)discard;
    celestial();
    vec3 filterColor=mix(vec3(1.),glass.rgb,.74*glass.a);
    fragColor.rgb=mix(fragColor.rgb*filterColor,glass.rgb*.68,.54*glass.a);
}
