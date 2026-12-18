// Camera-relative world to ship coordinates, two groups of four lights and their linear tints.
#define SABLE_WINDOW_LIGHT
// 8x8x8 ship-local probes. RGB8 is exactly representable in a float.
uniform mat4 shipLight21,shipLight22,shipLight23,shipLight24,shipLight25,shipLight26,shipLight27,shipLight28;
uniform mat4 shipLight29,shipLight30,shipLight31,shipLight32,shipLight33,shipLight34,shipLight35,shipLight36;
uniform mat4 shipLight37,shipLight38,shipLight39,shipLight40,shipLight41,shipLight42,shipLight43,shipLight44;
uniform mat4 shipLight45,shipLight46,shipLight47,shipLight48,shipLight49,shipLight50,shipLight51,shipLight52;
int shipIrradianceAt(ivec3 c) {
    int i=c.x+8*c.y+64*c.z;
    int a=(i>>2)&3, b=i&3;
    switch(i>>4) {
        case 0:return int(shipLight21[a][b]);
        case 1:return int(shipLight22[a][b]);
        case 2:return int(shipLight23[a][b]);
        case 3:return int(shipLight24[a][b]);
        case 4:return int(shipLight25[a][b]);
        case 5:return int(shipLight26[a][b]);
        case 6:return int(shipLight27[a][b]);
        case 7:return int(shipLight28[a][b]);
        case 8:return int(shipLight29[a][b]);
        case 9:return int(shipLight30[a][b]);
        case 10:return int(shipLight31[a][b]);
        case 11:return int(shipLight32[a][b]);
        case 12:return int(shipLight33[a][b]);
        case 13:return int(shipLight34[a][b]);
        case 14:return int(shipLight35[a][b]);
        case 15:return int(shipLight36[a][b]);
        case 16:return int(shipLight37[a][b]);
        case 17:return int(shipLight38[a][b]);
        case 18:return int(shipLight39[a][b]);
        case 19:return int(shipLight40[a][b]);
        case 20:return int(shipLight41[a][b]);
        case 21:return int(shipLight42[a][b]);
        case 22:return int(shipLight43[a][b]);
        case 23:return int(shipLight44[a][b]);
        case 24:return int(shipLight45[a][b]);
        case 25:return int(shipLight46[a][b]);
        case 26:return int(shipLight47[a][b]);
        case 27:return int(shipLight48[a][b]);
        case 28:return int(shipLight49[a][b]);
        case 29:return int(shipLight50[a][b]);
        case 30:return int(shipLight51[a][b]);
        case 31:return int(shipLight52[a][b]);
    }
    return -1;
}
vec3 shipBounce(vec3 face) {
    vec3 s=face-4.5;
    vec3 border=min(s+1.0,8.0-s);
    float fade=smoothstep(0.0,1.25,min(border.x,min(border.y,border.z)));
    if(fade<=0.0)return vec3(0.0);
    s=clamp(s,vec3(0.0),vec3(6.9999));
    ivec3 cell=ivec3(floor(s));
    vec3 f=fract(s);
    vec4 accum=vec4(0.0);
    for(int k=0;k<8;k++){
        ivec3 corner=ivec3(k&1,(k>>1)&1,k>>2);
        int bits=shipIrradianceAt(cell+corner);
        if(bits<0)continue;
        vec3 wt=mix(1.0-f,f,vec3(corner));
        vec3 e=vec3(bits&255,(bits>>8)&255,(bits>>16)&255)/255.0;
        accum+=vec4(e*e,1.0)*(wt.x*wt.y*wt.z);
    }
    return fade*accum.rgb/max(accum.w,0.25);
}
// Each grid slice stores 16 rows of 16 bits as exactly representable positive floats.
uniform mat4 shipLight0,shipLight1,shipLight2,shipLight3,shipLight4;
uniform mat4 shipLight5,shipLight6,shipLight7,shipLight8,shipLight9,shipLight10,shipLight11,shipLight12;
uniform mat4 shipLight13,shipLight14,shipLight15,shipLight16,shipLight17,shipLight18,shipLight19,shipLight20;
int shipLightRow(ivec3 c) {
    int a=c.y>>2,b=c.y&3;
    switch(c.z) {
        case 0:return int(shipLight5[a][b]); case 1:return int(shipLight6[a][b]);
        case 2:return int(shipLight7[a][b]); case 3:return int(shipLight8[a][b]);
        case 4:return int(shipLight9[a][b]); case 5:return int(shipLight10[a][b]);
        case 6:return int(shipLight11[a][b]); case 7:return int(shipLight12[a][b]);
        case 8:return int(shipLight13[a][b]); case 9:return int(shipLight14[a][b]);
        case 10:return int(shipLight15[a][b]); case 11:return int(shipLight16[a][b]);
        case 12:return int(shipLight17[a][b]); case 13:return int(shipLight18[a][b]);
        case 14:return int(shipLight19[a][b]); default:return int(shipLight20[a][b]);
    }
}
bool shipLightTrace(vec3 p, vec3 endPoint, bool sky){
    vec3 ray=endPoint-p;
    ivec3 cell=ivec3(floor(p)),dest=ivec3(floor(endPoint));
    ivec3 dir=ivec3(sign(ray));
    vec3 delta=1.0/max(abs(ray),vec3(0.000001));
    vec3 t=mix(fract(p),1.0-fract(p),greaterThan(ray,vec3(0.0)))*delta;
    if(dir.x==0)t.x=1e7;
    if(dir.y==0)t.y=1e7;
    if(dir.z==0)t.z=1e7;
    for(int k=0;k<49;k++){
        if(all(equal(cell,dest)))return true;
        if(any(lessThan(cell,ivec3(0))) || any(greaterThan(cell,ivec3(15))))return sky;
        if(((shipLightRow(cell)>>cell.x)&1)!=0)return false;
        if(t.x<min(t.y,t.z)){t.x+=delta.x;cell.x+=dir.x;}
        else if(t.y<t.z){t.y+=delta.y;cell.y+=dir.y;}
        else {t.z+=delta.z;cell.z+=dir.z;}
    }
    return false;
}
// A point on a shaded face can still see a broad sky through a side window.
// Trace in the ship frame so the apertures rotate with the vessel. Keep Iris'
// existing glass transmission, thin window-frame shadows, and local emission.
void shipWindowLight(vec3 playerPos, vec3 worldNormal, vec3 sun, vec3 planet,
                     vec3 planetLight, inout vec3 direct, inout vec3 indirect){
    if(shipLight0[3].w<0.5 || dot(worldNormal,worldNormal)<0.25)return;
    vec3 n=normalize(mat3(shipLight0)*worldNormal);
    vec3 p=(shipLight0*vec4(playerPos,1.0)).xyz+n*0.055;
    vec3 border=min(p,16.0-p);
    float blend=smoothstep(0.0,1.25,min(border.x,min(border.y,border.z)));
    if(blend<=0.0)return;
    vec3 key=mat3(shipLight0)*sun;
    vec3 fill=mat3(shipLight0)*planet;
    float unblocked=shipLightTrace(p,p+key*32.0,true)?1.0:0.0;
    float visible=dot(fill,fill)>0.5 && shipLightTrace(p,p+fill*32.0,true)?1.0:0.0;
    float openFace=shipLightTrace(p,p+n*32.0,true)?1.0:0.0;
    // The parent shader squares lighting. Combine indirect energy linearly.
    float sky=0.36+0.34*unblocked+0.19*openFace+0.11*visible;
    vec3 ambient=(indirect-planetLight)*sky + planetLight*(0.78*visible+0.22*openFace);
    ambient=sqrt(ambient*ambient+shipBounce(p+n*0.445));
    indirect=mix(indirect,ambient,blend);
    direct*=mix(1.0,unblocked,blend);
}
vec3 shipLightDiffuse(vec3 playerPos,vec3 worldNormal){
    if(shipLight0[3].w<0.5 || shipLight1[0].w<=0.0)return vec3(0.0);
    vec3 p=(shipLight0*vec4(playerPos,1.0)).xyz;
    if(any(lessThan(p,vec3(0.0))) || any(greaterThan(p,vec3(16.0))))return vec3(0.0);
    vec3 n=normalize(mat3(shipLight0)*worldNormal);
    vec3 result=vec3(0.0);
    for(int i=0;i<8;i++){
        vec4 lamp=i<4?shipLight1[i]:shipLight2[i-4];
        if(lamp.w<=0.0)break;
        vec3 d=lamp.xyz-p;
        float r2=dot(d,d);
        float range2=49.0*lamp.w*lamp.w;
        if(r2>=range2 || r2<0.01)continue;
        float incidence=dot(n,d)*inversesqrt(r2);
        if(incidence<=0.0 || !shipLightTrace(p+n*0.067,lamp.xyz,false))continue;
        float falloff=1.0-r2/range2;
        vec3 tint=i<4?shipLight3[i].rgb:shipLight4[i-4].rgb;
        result+=tint*lamp.w*lamp.w*incidence*falloff*falloff*3.6/(1.0+0.60*r2);
    }
    return result/(1.0+0.28*max(result.r,max(result.g,result.b)));
}
