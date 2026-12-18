#version 330
// Offline projection of a direction-space density field. No seams at longitude zero.
in vec2 uv;
out vec4 pixel;
uniform int Layer;
const float PI = 3.14159265;
float hash(vec3 p) {
    vec3 q = fract(p * vec3(.1031,.11369,.13787));
    q += dot(q, q.yzx + 19.19);
    return fract((q.x+q.y)*q.z);
}
float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f*f*(3.-2.*f);
    vec2 a = vec2(hash(i),hash(i+vec3(0,0,1)));
    vec2 b = vec2(hash(i+vec3(1,0,0)),hash(i+vec3(1,0,1)));
    vec2 c = vec2(hash(i+vec3(0,1,0)),hash(i+vec3(0,1,1)));
    vec2 d = vec2(hash(i+vec3(1,1,0)),hash(i+vec3(1,1,1)));
    vec2 r=mix(mix(a,b,f.x),mix(c,d,f.x),f.y);
    return mix(r.x,r.y,f.z);
}
float fBm(vec3 p,int n) {
    float s=0.,a=.51;
    for(int i=0; i<n; i++){
        s+=a*noise(p);
        p=mat3(.0,.8,.6, -.8,.36,-.48, -.60,-.48,.64)*p*2.09+vec3(3.2,2.4,4.9);
        a*=.52;
    }
    return s;
}
float bell(float x){return exp(-x*x);}
vec3 starfield(vec3 ray,float count,float density,float width){
    vec3 cell = ray*count;
    vec3 id = floor(cell);
    float k=hash(id);
    if(k>density) return vec3(0);
    vec3 p=(fract(cell)-.5)*2.;
    vec3 center=vec3(hash(id+3.),hash(id+7.),hash(id-11.))-.5;
    p-=center*.55;
    vec3 t=p-dot(ray,p)*ray;
    float dist = length(t)/width;
    float a=pow(hash(id-6.),7.);
    float s=(.16+.96*a)*(bell(dist)+.17*a*bell(.32*dist)+.055*a*bell(.135*dist));
    return s*mix(vec3(.58,.76,1.),vec3(1.,.82,.57),hash(id+50.))*(1.-smoothstep(.62,.99,max(max(abs(p.x),abs(p.y)),abs(p.z))));
}
vec3 galaxy(vec3 d){
    vec3 r=d*vec3(1,1,-1);
    float warp = fBm(r*4.6+8.,6)-.5;
    float h=dot(normalize(vec3(-.39,1.,.065)),r) + .18*warp;
    float cx=dot(r,normalize(vec3(-.56,-.23,1.)));
    float cy=dot(r,normalize(vec3(.72,.44,1.)));
    float core=exp(5.5*(cx-1.));
    float arc=exp(5.*(cy-1.));
    vec3 p=r*vec3(3.7,7.,3.7)+vec3(12.2,1.7,7.15);
    float cloud=fBm(p+2.8*warp,8);
    float strand=fBm(p*2.8+cloud*2.1,7);
    float detail=fBm(p*13.5+strand,6);
    float lane=abs(h + .105*(cloud-.5)+.05*(strand-.5));
    float gas=clamp(1.6*cloud+.9*strand+.52*detail-.97,.0,1.3);
    float dust=smoothstep(.35,.74,cloud*.45+strand*.38+detail*.17);
    float hot=bell(lane/.095);
    float disk=bell(lane/.31);
    vec3 color = vec3(.011,.019,.049)+vec3(.008,.019,.05)*noise(4.*r);
    color += mix(vec3(.08,.085,.21),vec3(.06,.26,.38),arc)*bell(h/.5)*(.2+gas)*(.6+.6*core);
    color += vec3(.21,.072,.16)*bell((h+.16+warp*.35)/.13)*gas*(.8+core);
    vec3 palette = mix(vec3(.26,.24,.51), vec3(.06,.57,.67),arc);
    palette = mix(palette,vec3(1.22,.58,.31),core);
    color += palette * gas * (disk*.40+hot*.52) * (.40+core+.35*arc);
    color += vec3(1.,.72,.49)*core*(.35+.8*gas)*bell((lane-.052)/.075);
    color += vec3(.98,.84,.68)*core*core*bell(lane/.042)*.72;
    float smoke = bell((h+warp*.32+.038)/(.016+.14*dust));
    color *= exp(-smoke*(dust*4.7+.22)-disk*dust*.53);
    color += (.4+core)*vec3(.13,.18,.30)*disk*pow(detail*1.4,4.)*(1.-dust);
    color += starfield(r,672.,.094*disk*(1.-dust)+.012,1.06)*(.20+.30*hot);
    color += starfield(r,311.,.026,.52)*.6+starfield(r,124.,.049,.27)*1.15+starfield(r,59.,.036,.22)*1.4;
    return 1.-exp(-color*1.2);
}
vec3 surface(vec3 d, bool warm){
    float shift=fBm(d*2.4+13.1,6)-.5;
    vec3 p=d*4.1 + vec3(12.2,3.9,7.05) + 1.85*shift;
    float plates=fBm(p*.91,8);
    float bands=fBm(p*2.45+plates*3.8,7);
    float cracks=abs(bands-.48);
    float high=fBm(p*9.+2.*bands,6);
    float ice=abs(d.y)+.29*(high-.5);
    vec3 base;
    if(Layer==3){
        float trees=smoothstep(.38,.61,plates*.8+high*.2);
        base=mix(vec3(.031,.045,.155),vec3(.088,.48,.39),trees);
        base=mix(base,vec3(.33,.18,.47),smoothstep(.53,.66,plates+.2*cracks));
        base+=vec3(.48,.92,.56)*(1.-smoothstep(.0,.012,cracks))*trees*high;
        vec3 q=d*vec3(4.3,7.5,4.3)+shift+bands*.39;
        float mist=fBm(q+.41*fBm(q*3.,6),8);
        base=mix(base,vec3(.76,.72,.99),smoothstep(.47,.72,mist)*.90);
        base+=vec3(.19,.73,.59)*bell((ice-.75-shift*.23)/.052)*(.45+.55*bands);
    }else if(warm){
        base=mix(vec3(.155,.078,.128),vec3(.91,.34,.125),smoothstep(.28,.68,plates));
        base=mix(base,vec3(.985,.69,.34),smoothstep(.55,.73,bands));
        base+=vec3(.63,.24,.05)*(1.-smoothstep(.0,.014,cracks))*smoothstep(.38,.66,plates);
        base*=.7+high*.64;
        base=mix(base,vec3(.89,.74,.57),smoothstep(.81,.94,ice));
    }else{
        float height=plates*.84+bands*.16;
        base=mix(vec3(.025,.074,.175),vec3(.024,.34,.4),smoothstep(.24,.497,height));
        base=mix(base,vec3(.22,.78,.66),smoothstep(.481,.515,height));
        base=mix(base,vec3(.105,.325,.335),smoothstep(.514,.547,height));
        base=mix(base,vec3(.82,.60,.34),smoothstep(.53,.61,height-.53*cracks));
        base=mix(base,vec3(.79,.91,.88),smoothstep(.56,.71,height+.22*(high-.51)));
        base*=.66+high*.75;
        base=mix(base,vec3(.83,.944,.97),smoothstep(.74,.965,ice));
        // Advection in sheared latitude bands gives the ice clouds a distinct flow.
        float phi=3.*sin(d.y*5.+shift*1.3);
        vec3 q=vec3(d.x*cos(phi)+d.z*sin(phi),d.y*1.9,d.z*cos(phi)-d.x*sin(phi));
        float cloud=fBm(q*4.5+vec3(0,high*.42,0),8);
        base=mix(base,vec3(.94,.98,.985),smoothstep(.49,.73,cloud)*.84);
    }
    return base;
}
void main() {
    float a=(uv.x-.5)*2.*PI, b=(uv.y-.5)*PI;
    vec3 d=vec3(sin(a)*cos(b),sin(b),-cos(a)*cos(b));
    pixel=vec4(Layer==0 ? galaxy(d) : surface(d,Layer==2),1.);
}
