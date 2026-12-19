#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform vec3 Horizon; // Local camera Y, VSS radius in blocks, orbital blend
in vec2 GlassUV;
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
// Periodic three-axis mapping avoids poles, face seams and abrupt LOD swaps.
// Fade a band before its texels shrink below the projected footprint.
vec3 materialBand(vec3 n,float f) {
    vec3 w=n*n; w*=w; w/=dot(w,vec3(1.));
    vec3 p=n*f;
    return texture(Sampler4,p.yz).rgb*w.x+texture(Sampler4,p.zx+.315).rgb*w.y+
           texture(Sampler4,p.xy-.173).rgb*w.z;
}
vec3 lithosphere(vec3 base,vec3 n,float depth,float footprint,vec3 light,float water,int style){
    float regional=(1.-smoothstep(.035,.22,depth))*(1.-smoothstep(.00052,.0012,footprint));
    if(regional<.001)return base;
    float closeup=(1.-smoothstep(.005,.04,depth))*(1.-smoothstep(.000070,.00019,footprint));
    vec3 region=materialBand(n,7.53)-.5;
    vec3 grains=vec3(0.);
    if(closeup>.001)grains=materialBand(n,43.37)-.5;
    float stratum=region.x+.26*region.y+closeup*(.36*grains.x+.28*grains.y);
    float bump=(region.b+.37*closeup*grains.b)*dot(light,normalize(vec3(.8,.46,.38)));
    float relief=clamp(.65*stratum+.45*bump,-.33,.35);
    vec3 rock=base*(1.+relief);
    if(style==2){
        rock+=vec3(.29,.096,.018)*smoothstep(.15,.48,region.g+.24*grains.g*closeup);
    }else if(style==3){
        rock+=vec3(.064,.006,.104)*smoothstep(.02,.45,stratum);
    }else{
        // Let shallow banks take a sea-green tint and keep open water calm.
        rock=mix(rock,base+vec3(.01,.064,.067)*smoothstep(.0,.32,stratum),water);
        rock=mix(rock,vec3(.80,.89,.89),.53*(1.-water)*smoothstep(.28,.55,stratum));
    }
    return mix(base,rock,regional);
}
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
               float pixel, float mu, float lit, float limb, float travel) {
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
    rocks=lithosphere(rocks,n,travel,pixel,light,sea,Relief);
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
vec3 marble(vec3 n,float travel,float px,vec3 light){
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
    color=lithosphere(color,n,travel,px,light,1.-smoothstep(.52,.554,land),0);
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
    float pixel=max(length(dFdx(n)),length(dFdy(n)));
    vec3 color=marble(n,hit,pixel,L)*(.11+day*sun);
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
// Local high-altitude weather. Sample along the world ray, with the light
// offset in the same coordinates so the shading stays attached in a turn.
vec4 cloudSea(vec3 d){
    float down=-d.y;
    vec2 p=Origin.xz+d.xz*(Origin.y/max(.024,down));
    vec2 wind=vec2(cells(p*.38+19.),cells(p*.41-11.))-.5;
    vec2 q=p+.68*wind;
    vec2 L=normalize(Sun.xz);
    float bank=weather(q*.78+vec2(12.5,-7.4));
    float tufts=weather(q*4.7+.4*wind);
    float veil=weather(q*vec2(1.8,9.4)+9.);
    float body=.77*bank+.18*tufts+.05*veil;
    float edge=.67-.33*Surface;
    float mass=smoothstep(edge-.068,edge+.117,body);
    float sunward=weather((q+L*.065)*.78+vec2(12.5,-7.4));
    float face=clamp(.52+3.6*(bank-sunward)+1.15*(tufts-.5),0.,1.);
    float day=smoothstep(-.23,.28,Sun.y);
    float rim=pow(max(0.,dot(normalize(d.xz+vec2(1.e-5)),L)),4.);
    float haze=1.-smoothstep(.04,.46,down);
    vec3 top=mix(Halo,BeltColor,face*.77+.18*mass);
    top+=vec3(.19,.093,.046)*rim*(1.-smoothstep(.05,.43,abs(Sun.y)))*face;
    top=mix(top,Halo,.46*haze);
    top*=mix(vec3(.33,.39,.58),vec3(1.),day);
    float cover=mass*.92+.075*smoothstep(.52,.70,veil);
    float alpha=smoothstep(.012,.115,down)*clamp(cover,0.,1.)*Alpha;
    if(alpha<.002)discard;
    return vec4(top,alpha);
}
// Atmospheric perspective in the strip between VSS coverage and orbital relief.
// Reconstruct the footprint at sea level rather than stretching the last LOD row.
float lodSample(vec2 uv){
    float z=texture(Sampler3,clamp(uv,vec2(.001),vec2(.999))).r;
    return z>0. && z<1. ? 1. : 0.;
}
// Fade toward the map inside the active Voxy footprint, even while VSS is
// still delivering tiles. Never reveal empty sky on the unpopulated side.
float lodCoverage(){
    vec2 screen=vec2(textureSize(Sampler1,0));
    vec2 uv=gl_FragCoord.xy/screen;
    if(lodSample(uv)==0.)return 0.;
    vec2 r=vec2(screen.y*.034)/screen;
    float count=0.;
    for(int i=0;i<8;i++){
        float a=6.2831853*(float(i)/8.);
        vec2 v=vec2(cos(a),sin(a))*r;
        count+=lodSample(uv+v)+lodSample(uv+v*.32);
    }
    return smoothstep(.42,.98,count/16.);
}
vec4 horizon(vec3 d){
    float down=-d.y;
    // Retain daylight scattering as Bliss leaves its atmosphere. Mode 6
    // is depth masked, and its alpha falls as the orbital layer takes over.
    float airIn=smoothstep(950.,2150.,Horizon.x);
    float twilight=smoothstep(-.20,.28,Sun.x);
    float rim=exp(-max(0.,d.y)*4.);
    float density=airIn*(1.-smoothstep(2100.,8700.,Horizon.x))*twilight;
    vec3 scatter=mix(vec3(.055,.17,.365),vec3(.355,.545,.765),rim);
    if(down<=0.)return vec4(scatter,Alpha*density);
    float height=max(1.,Horizon.x-64.);
    float reach=Horizon.y;
    float t=height/max(.025,down);
    float dist=t*length(d.xz);
    float farEdge=smoothstep(.52,.99,dist/reach);
    // Reduce the local map only where Bliss has produced actual terrain.
    // Use logarithmic height so a fast terminal approach does not pop in one frame.
    float climb=smoothstep(log2(240.),log2(max(1800.,reach*3.)),log2(height));
    float strength=smoothstep(95.,310.,Horizon.x)*smoothstep(.004,.105,down);
    float haze=exp(-t/5000.)*smoothstep(.0,.32,down);
    vec2 p=(Origin.xz+d.xz*t)/2600.;
    float base=weather(p*.87+19.);
    float ridge=weather(p*3.8+vec2(7.8,11.1));
    float land;
    vec2 pos=p*.91+vec2(.75,1.33);
    vec3 mat=texture(Sampler4,pos).rgb-.5;
    float mass=.51*base+.29*ridge+.20*weather(p*11.+.17*mat.y)+.18*mat.r;
    land=smoothstep(.413,.467,mass);
    vec3 banks=mix(vec3(.022,.15,.275),vec3(.041,.47,.50),smoothstep(.29,.444,mass));
    vec3 relief=mix(banks,mix(vec3(.047,.225,.18),vec3(.47,.54,.36),
            smoothstep(.38,.8,mass+.20*mat.g))*(.87+.33*mat.b+.21*mat.g),land);
    vec2 wind=vec2(weather(p*.66-11.),weather(p*.64+23.))-.5;
    vec2 q=p*vec2(1.96,3.75)+wind*.85+vec2(8.4,1.7);
    float rolls=weather(q);
    float thread=weather(q*vec2(4.2,7.6)+wind+.32*rolls);
    float wisps=smoothstep(.445,.638,.71*rolls+.29*thread+.045*mat.g);
    vec3 silver=mix(vec3(.43,.60,.76),vec3(.93,.966,1.),smoothstep(.40,.68,rolls+.22*(thread-.5)));
    relief=mix(relief,silver,wisps*mix(.15,.90,smoothstep(235.,685.,height)));
    vec3 air=mix(vec3(.32,.455,.635),vec3(.21,.40,.63),climb);
    vec3 col=mix(air,relief,haze*mix(.53,.98,smoothstep(145.,540.,height)));
    col*=mix(vec3(.09,.13,.24),vec3(1.),smoothstep(-.24,.35,Sun.x));
    float cover=1.-(1.-farEdge)*(1.-climb)*lodCoverage();
    // Keep unfilled LOD tiles under a distant atmospheric layer.
    col=mix(col,air,(1.-climb)*.48*farEdge);
    float overlay=cover*strength;
    float band=density*(1.-smoothstep(.0,.115,down))*(1.-overlay);
    return vec4((col*overlay+scatter*band)/max(.0001,overlay+band),Alpha*(overlay+band));
}
void celestial() {
    if(Mode==2){
        fragColor=vec4(texture(Sampler0,Ray.xy*.5+.5).rgb,Alpha);
        return;
    }
    vec3 d=normalize(Ray);
    if(Mode==6){fragColor=horizon(d);return;}
    if(Mode==5){fragColor=cloudSea(d);return;}
    if(Mode==4 || Mode==7){
        fragColor=stellarDisc(d);
        // Fade only the dossier corona before the square viewport boundary.
        if(Mode==7)fragColor.a*=1.-smoothstep(.164,.254,length(d.xy));
        return;
    }
    if(Mode==0){
        fragColor=vec4(texture(Sampler0,longitude(d)).rgb,Alpha);
        return;
    }
    d=local(d);
    float rayPixel=max(length(dFdx(d)),length(dFdy(d)));
    vec3 o=Origin;
    vec3 L=normalize(Sun);
    if(Mode==3){
        vec4 blue=blueWorld(o,d,L);
        fragColor=vec4(blue.rgb,blue.a*Alpha);
        return;
    }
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
        vec3 normal= Box==0 ? n : normalize(mix(n, p*p*p, .28));
        vec2 uv=longitude(n);
        vec3 albedo=texture(Sampler0,uv).rgb;
        if(Mode==8){
            // Only for the atlas while the server-generated lunar map is absent.
            float hills=strata(n*5.,rayPixel*hit*5.);
            float maria=smoothstep(-.16,.06,hills);
            float rough=strata(n*67.,rayPixel*hit*67.);
            float dust=.41+.26*maria+.29*hills+.40*rough;
            for(int i=0;i<3;i++){
                float f=5.*exp2(float(i)*1.7);
                vec3 cell=floor(n*f+.5);
                vec3 c=normalize(cell);
                float r=.1+.32*(terrainNoise(cell)+.5);
                float edge=(length(n-c)*f-r)/max(r,.08);
                dust+=.16*exp(-edge*edge*36.)-.10*(1.-smoothstep(-.65,0.,edge));
            }
            albedo=vec3(.96,.98,1.)*clamp(dust,.12,.90);
        }
        float mu=dot(normal,L);
        float daylight=smoothstep(-.30,.28,mu);
        float limb=pow(clamp(1.+dot(d,normal),0.,1.),2.3);
        float shadow=0.;
        if(Belt.y>0. && abs(dot(L,axis))>.0001){
            float t=-dot(p,axis)/dot(L,axis);
            if(t>0.) shadow=density(length(p+t*L));
        }
        float lit=(.16*daylight+.82*sqrt(max(0.,mu*.5+.5*sqrt(mu*mu+.012)*daylight)))*(1.-.75*shadow);
        color=albedo*(lit+.063)+vec3(.008,.012,.034);
        color+=Halo*limb*(.17+.58*smoothstep(-.42,.58,mu));
        color+=vec3(1.,.37,.11)*.10*exp(-abs(mu)*9.)*(.42+limb);
        color+=vec3(.6,.94,1.)*pow(max(0.,dot(reflect(d,normal),L)),32.)*.28
                *smoothstep(.02,.24,albedo.b-albedo.r);
        // Fade in by eye-to-hit distance, not altitude alone. Keep the far disc intact.
        if(Relief!=0 && hit<.89){
            float pixel=rayPixel*hit/max(.085,abs(dot(d,normal)));
            float closeup=1.-smoothstep(.20,.89,hit);
            color=mix(color,nearOrbit(albedo,n,normal,d,L,pixel,mu,lit,limb,hit),closeup);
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
