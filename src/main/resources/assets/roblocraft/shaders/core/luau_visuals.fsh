#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform sampler2D Sampler5;
uniform sampler2D Sampler6;
uniform sampler2D Sampler7;
uniform sampler2D Sampler8;
uniform sampler2D Sampler9;
uniform sampler2D Sampler10;
uniform sampler2D Sampler11;
uniform float EnvReady;
uniform float Overlay;
uniform float Stage;
uniform float BlurMix;
uniform mat4 InverseProjection;
uniform mat4 SkyRotation;
uniform mat4 SkyOrientation;
uniform vec2 Texel;
uniform float Exposure;
uniform float SkyExposure;
uniform float ToneMap;
uniform vec3 Correction;
uniform vec3 Tint;
uniform vec3 Bloom;
uniform float Blur;
uniform vec4 Dof;
uniform vec2 Rays;
uniform float HasAtmosphere;
uniform vec4 Atmosphere;
uniform vec3 AtmosColor;
uniform vec3 GlareCurve;
uniform vec2 HazeCurve;
uniform float FogRate;
uniform vec3 Lamp;
uniform vec3 SkyTop;
uniform vec3 SkyBottom;
uniform vec3 SceneFog;
uniform vec2 Fog;
uniform vec2 Cloud;
uniform vec3 CloudColor;
uniform float CloudOn;
uniform float AoOn;
uniform sampler2D AoMap;
uniform float BehindOn;
uniform sampler2D BehindColor;
uniform sampler2D CloudMap;
uniform vec4 Sky;
uniform vec2 Celestial;
uniform vec3 Sun;
uniform vec3 SunTrue;
uniform vec3 SunGlow;
uniform float Time;
in vec2 uv;
out vec4 fragColor;
vec3 irrX0,irrX1,irrY0,irrY1,irrZ0,irrZ1;
float noise(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
float smoothNoise(vec2 p){vec2 a=floor(p),b=fract(p);b=b*b*(3.0-2.0*b);return mix(mix(noise(a),noise(a+vec2(1,0)),b.x),mix(noise(a+vec2(0,1)),noise(a+vec2(1,1)),b.x),b.y);}
vec3 skybox(vec3 ray,float lod){
    vec3 a=abs(ray);vec2 t;
    if(a.x>=a.y&&a.x>=a.z){t=clamp(vec2(ray.x>0.0?ray.z:-ray.z,-ray.y)/a.x*.5+.5,.001,.999);return ray.x>0.0?textureLod(Sampler3,t,lod).rgb:textureLod(Sampler2,t,lod).rgb;}
    if(a.y>=a.x&&a.y>=a.z){t=clamp(vec2(-ray.z,ray.y>0.0?-ray.x:ray.x)/a.y*.5+.5,.001,.999);return ray.y>0.0?textureLod(Sampler4,t,lod).rgb:textureLod(Sampler5,t,lod).rgb;}
    t=clamp(vec2(ray.z>0.0?-ray.x:ray.x,-ray.y)/a.z*.5+.5,.001,.999);return ray.z>0.0?textureLod(Sampler6,t,lod).rgb:textureLod(Sampler7,t,lod).rgb;
}
vec3 faceMean(sampler2D face){vec3 c=textureLod(face,vec2(.5),12.0).rgb;return c*c;}
void hemispheres(){
    vec3 rt=faceMean(Sampler2),lf=faceMean(Sampler3),up=faceMean(Sampler4),dn=faceMean(Sampler5),bk=faceMean(Sampler6),ft=faceMean(Sampler7);
    irrX0=(lf+(up+dn+bk+ft)*.5)/3.0;irrX1=(rt+(up+dn+bk+ft)*.5)/3.0;
    irrY0=(up+(lf+rt+bk+ft)*.5)/3.0;irrY1=(dn+(lf+rt+bk+ft)*.5)/3.0;
    irrZ0=(bk+(lf+rt+up+dn)*.5)/3.0;irrZ1=(ft+(lf+rt+up+dn)*.5)/3.0;
}
vec3 skyLinear(vec3 ray,float lod){
    vec3 tint=mix(SkyBottom,SkyTop,clamp(ray.y/max(max(abs(ray.x),abs(ray.z)),.0001),0.0,1.0));
    vec3 col=skybox((SkyOrientation*vec4(ray,0)).xyz,lod)*tint;
    vec3 lin=col*col;
    if(HazeCurve.x<=0.0)return lin;
    float through=exp(-HazeCurve.x/(.001+pow(max(ray.y,.00001),HazeCurve.y)));
    vec3 p=max(ray,vec3(0)),n=max(-ray,vec3(0));p*=p;n*=n;
    vec3 irradiance=irrX0*p.x+irrX1*n.x+irrY0*p.y+irrY1*n.y+irrZ0*p.z+irrZ1*n.z;
    vec3 glare=Lamp*clamp(pow(vec3(.5+dot(ray,normalize(Sun))*.5),GlareCurve)*(1.0-through),0.0,1.0)*Atmosphere.w;
    return mix(irradiance*AtmosColor*AtmosColor+glare,lin,through);
}
vec3 envLinear(vec3 ray,float level){
    float lod=level+max(log2(float(textureSize(Sampler7,0).x)/256.0),0.0);
    vec3 sum=skyLinear(ray,lod);
    if(level<.25)return sum;
    vec3 side=normalize(cross(ray,abs(ray.y)>.9?vec3(1,0,0):vec3(0,1,0))),up=cross(side,ray);
    float spread=level*.1;
    sum+=skyLinear(normalize(ray+side*spread),lod)+skyLinear(normalize(ray-side*spread),lod)+skyLinear(normalize(ray+up*spread),lod)+skyLinear(normalize(ray-up*spread),lod);
    return sum*.2;
}
vec3 prefiltered(vec3 ray,float level){
    vec3 turned=(SkyOrientation*vec4(ray,0)).xyz;
    vec3 tint=mix(SkyBottom,SkyTop,clamp(ray.y*1.588235,0.0,1.0));
    return textureLod(Sampler11,vec2(atan(turned.z,turned.x+1e-6)*.15915494+.5,acos(clamp(turned.y,-1.0,1.0))*.31830989),level).rgb*tint*tint;
}
vec3 starField(vec3 ray){
    float h=199.4711,w=626.6571;
    vec2 c=vec2((atan(ray.x,ray.z)*.15915494+.5)*w,(ray.y*.5+.5)*h),id=floor(c),dx=dFdx(c),dy=dFdy(c);
    float det=dx.x*dy.y-dx.y*dy.x;
    if(noise(id)>=clamp(Sky.y,0.0,20000.0)/65000.0||abs(dx.x)>w*.5||abs(dy.x)>w*.5||abs(det)<1e-9)return vec3(0);
    vec2 d=id+.2+.6*vec2(noise(id+11.3),noise(id+23.7))-c,px=vec2(d.x*dy.y-d.y*dy.x,d.y*dx.x-d.x*dx.y)/det;
    if(max(abs(px.x),abs(px.y))>1.0)return vec3(0);
    float pick=noise(id+37.1);
    return (pick<.15?vec3(1,.8,.7):pick<.55?vec3(1):pick<.8?vec3(.7,.8,1):vec3(.75,.5,1))*(.18+.75*pow(noise(id+53.9),1.75))*(1.0-abs(px.x))*(1.0-abs(px.y));
}
vec2 sprite(vec3 ray,vec3 at,float size){
    vec3 right=cross(at,(SkyRotation*vec4(0,1,0,0)).xyz);
    right=dot(right,right)>1e-4?normalize(right):normalize(cross(at,vec3(1,0,0)));
    float ahead=dot(ray,at);
    return ahead<=0.0?vec2(-1):vec2(-dot(ray,right),-dot(ray,cross(right,at)))/(ahead*max(tan(radians(size)*.5),.0001))*.5+.5;
}
float occlusion(float depth){
    vec2 size=vec2(textureSize(AoMap,0)),p=uv*size-.5,f=fract(p);
    ivec2 base=ivec2(floor(p)),top=ivec2(size)-1;
    float sum=0.0,total=0.0;
    for(int j=0;j<2;j++)for(int i=0;i<2;i++){
        vec2 tap=texelFetch(AoMap,clamp(base+ivec2(i,j),ivec2(0),top),0).rg;
        float w=(i==0?1.0-f.x:f.x)*(j==0?1.0-f.y:f.y)*(abs(tap.y-depth)<depth*.03+.1?1.0:.001);
        sum+=tap.x*w;total+=w;
    }
    return sum/total;
}
vec3 tone(vec3 t){t=min(t,vec3(1.72));return clamp(t*(.007643951+t*(3.609239+t*(11.10069+t*(-19.9276+t*7.316702))))/(1.0+t*(4.809449+t*(-9.264719+t*(21.48141+t*(-23.26646+t*7.663955))))),0.0,1.0);}
void main(){
    float z=Stage<-.5?1.0:texture(Sampler1,uv).r;
    vec4 view=InverseProjection*vec4(uv*2.0-1.0,z*2.0-1.0,1.0);
    vec3 local=view.xyz/view.w;
    vec3 ray=normalize((SkyRotation*vec4(normalize(local),0.0)).xyz);
    float distance=length(local);
    vec4 scene=texture(Sampler0,uv);
    vec3 color=scene.rgb;
    if(AoOn>.5&&z<.99999&&scene.a<.999){float ao=occlusion(-local.z/.36);color*=sqrt(max(1.0-(1.0-scene.a)*(1.0-ao*ao),0.0));}
    if(Stage>.5){
        float defocus=distance<Dof.w?Dof.x:Dof.y;
        float radius=max(Stage>1.5?Blur:0.0,24.0*defocus*clamp((abs(distance-Dof.w)-Dof.z)/max(Dof.z,.01),0.0,1.0));
        if(radius>.01){
            vec3 sum=color*4.0;
            for(int j=0;j<12;j++){float a=float(j)*.5235987756;sum+=texture(Sampler0,clamp(uv+vec2(cos(a),sin(a))*Texel*radius*.5,Texel,1.0-Texel)).rgb;}
            color=sum/16.0;
        }
    }
    vec3 sun=normalize(Sun);
    float dotSun=max(dot(ray,sun),0.0);
    if(Stage<.5||Stage>1.5){
    if(HazeCurve.x>0.0)hemispheres();
    if(z>=.99999){
        if(Sky.x>.5)color=sqrt(max(skyLinear(ray,0.0)*SkyExposure*(ToneMap>.5?1.03:1.0),vec3(0)));
        if(ToneMap>.5){
            float dark=max(.105,SunTrue.x>0.0?(SunTrue.y>0.0?.904-5.8*SunTrue.y:mix(.89,1.0,clamp((-SunTrue.y-.13)/.14,0.0,1.0))):(SunTrue.y>0.0?.846-5.1*SunTrue.y:min(1.0,.85-1.3*SunTrue.y))),haze=exp(-HazeCurve.x*.5),gain=sqrt(SkyExposure);
            if(ray.y>0.0&&SunTrue.y<.13)color+=starField(ray)*mix(1.0,min(.55,(.125-SunTrue.y)*4.4),smoothstep(-.22,-.15,SunTrue.y))*gain;
            if(Sky.z>.5){
                vec3 moon=vec3(-SunTrue.x,-SunTrue.y,SunTrue.z);
                vec2 at=sprite(ray,moon,Celestial.y);
                if(all(greaterThanEqual(at,vec2(0)))&&all(lessThanEqual(at,vec2(1)))){vec4 disc=texture(Sampler9,at);color+=disc.rgb*disc.a*1.02*dark*haze*gain;}
                at=sprite(ray,SunTrue,Celestial.x);
                if(all(greaterThanEqual(at,vec2(0)))&&all(lessThanEqual(at,vec2(1)))){vec4 disc=texture(Sampler8,at);vec3 lit=disc.rgb*disc.a;color+=lit*.81*clamp(1.0+SunTrue.y*10.0,0.0,1.0)*haze*gain;}
            }
        }else{
        vec2 spherical=vec2(atan(ray.x,ray.z),asin(clamp(ray.y,-1.0,1.0)))*vec2(159.15,318.3);
        float star=noise(floor(spherical));
        if(ray.y>0.0&&star>1.0-clamp(Sky.y,0.0,20000.0)/1000000.0)color+=vec3(pow(star,12.0)*clamp(.2-Sun.y,0.0,1.0));
        if(Sky.z>.5){
            vec3 right=normalize(cross(sun,abs(sun.y)>.99?vec3(1,0,0):vec3(0,1,0))),up=cross(right,sun);
            float angle=radians(Sky.w>.5?Celestial.y:Celestial.x)*.5;
            vec2 tex=vec2(dot(ray,right),dot(ray,up))/max(tan(angle),.0001)*.5+.5;
            if(dotSun>cos(angle)&&all(greaterThanEqual(tex,vec2(0)))&&all(lessThanEqual(tex,vec2(1)))){vec4 disc=Sky.w>.5?texture(Sampler9,tex):texture(Sampler8,tex);if(Sky.w>.5||Stage>1.5)color+=disc.rgb*disc.a*exp(-HazeCurve.x*.5);else color=sqrt(color*color+disc.rgb*disc.a*SunGlow*exp(-HazeCurve.x*.5));}
        }
        }
        if(CloudOn>.5&&ray.y>=-.01){
            vec2 st=1.0/vec2(textureSize(CloudMap,0));
            vec4 layer=(texture(CloudMap,uv)*4.0+texture(CloudMap,uv+st)+texture(CloudMap,uv-st)+texture(CloudMap,uv+vec2(st.x,-st.y))+texture(CloudMap,uv+vec2(-st.x,st.y))+(texture(CloudMap,uv+vec2(st.x,0.0))+texture(CloudMap,uv-vec2(st.x,0.0))+texture(CloudMap,uv+vec2(0.0,st.y))+texture(CloudMap,uv-vec2(0.0,st.y)))*2.0)/16.0;
            if(layer.a>.12)color=mix(color,sqrt(min(max(layer.rgb,vec3(0))*SkyExposure,vec3(4.0))),layer.a*layer.a);
        }
        if(ray.y>.02&&Cloud.x>0.0){vec2 p=ray.xz/max(ray.y,.02)*3.0+vec2(Time*.004,Time*.002);float n=smoothNoise(p)*.6+smoothNoise(p*2.0)*.3+smoothNoise(p*4.0)*.1;float cloud=smoothstep(1.0-Cloud.x,1.05-Cloud.x,n)*Cloud.y*smoothstep(.02,.2,ray.y);color=mix(color,CloudColor,cloud);}
    }else if(HasAtmosphere>.5){
        float clear=exp(-FogRate*distance/.36);
        float level=max(Atmosphere.y,clear)*5.0;
        vec3 fog=Sky.x<=.5?AtmosColor*AtmosColor:EnvReady>.5&&HazeCurve.x<=0.0?prefiltered(ray,level):envLinear(ray,level);
        vec3 fogged=mix(fog*SkyExposure,color*color,clear);
        if(BehindOn>.5&&scene.a<.999){
            vec4 behind=texelFetch(BehindColor,ivec2(gl_FragCoord.xy),0);
            float near=-local.z/.36;
            if(behind.a<0.0||behind.a>near*1.002+.02){
                vec3 under=behind.rgb*behind.rgb,far=under;
                if(behind.a>=0.0){
                    float farClear=exp(-FogRate*distance*behind.a/max(near,.001)/.36);
                    float farLevel=max(Atmosphere.y,farClear)*5.0;
                    vec3 farFog=Sky.x<=.5?AtmosColor*AtmosColor:EnvReady>.5&&HazeCurve.x<=0.0?prefiltered(ray,farLevel):envLinear(ray,farLevel);
                    far=mix(farFog*SkyExposure,under,farClear);
                }
                fogged+=(1.0-scene.a)*(far-mix(fog*SkyExposure,under,clear));
            }
        }
        color=sqrt(max(fogged,vec3(0)));
    }else{
        float fog=clamp((distance-Fog.x)/max(Fog.y-Fog.x,.001),0.0,1.0);
        vec3 fogged=mix(color,SceneFog,fog);
        if(BehindOn>.5&&scene.a<.999){
            vec4 behind=texelFetch(BehindColor,ivec2(gl_FragCoord.xy),0);
            float near=-local.z/.36;
            if(behind.a<0.0||behind.a>near*1.002+.02){
                float farFog=behind.a<0.0?0.0:clamp((distance*behind.a/max(near,.001)-Fog.x)/max(Fog.y-Fog.x,.001),0.0,1.0);
                fogged+=(1.0-scene.a)*(mix(behind.rgb,SceneFog,farFog)-mix(behind.rgb,SceneFog,fog));
            }
        }
        color=fogged;
    }
    if(Overlay>.5){vec4 layer=texture(Sampler10,uv);color=color*(1.0-layer.a)+layer.rgb;}
    }
    if(Stage<.5){fragColor=vec4(min(color,vec3(2.0)),1.0);return;}
    if(Stage<1.5){vec3 lin=color*color+texture(Sampler2,uv).rgb+texture(Sampler4,uv).rgb;if(BlurMix>0.0){vec3 soft=texture(Sampler3,uv).rgb;lin=mix(lin,soft*soft,BlurMix);}color=sqrt(lin);}
    else if(Bloom.x>0.0){vec3 glow=vec3(0);for(int j=0;j<16;j++){float a=float(j)*.3926990817;vec2 offset=vec2(cos(a),sin(a))*Texel*Bloom.y;vec3 tap=texture(Sampler0,clamp(uv+offset,Texel,1.0-Texel)).rgb;glow+=max(tap-vec3(Bloom.z),vec3(0));}color+=glow*(Bloom.x/16.0);}
    if(Stage>1.5&&Rays.x>0.0){vec4 projected=inverse(SkyRotation)*vec4(sun,0);if(projected.z<-.001){vec4 pos=inverse(InverseProjection)*vec4(projected.xyz,1);vec2 sunUv=pos.xy/pos.w*.5+.5;vec2 stepUv=(sunUv-uv)*Rays.y/16.0;float rays=0.0;for(int j=1;j<=16;j++){vec2 at=uv+stepUv*float(j);if(all(greaterThanEqual(at,vec2(0)))&&all(lessThanEqual(at,vec2(1))))rays+=step(.99999,texture(Sampler1,at).r)*(1.0-float(j)/17.0);}color+=vec3(rays*Rays.x*.025);}}
    color*=Exposure;
    if(ToneMap>.5)color=tone(color);
    float gray=dot(color,vec3(.35,.55,.1));
    color=mix(vec3(gray),color,1.0+Correction.z);
    color=(color-.5)*(1.0+Correction.y)+.5+Correction.x;
    color*=Tint;
    fragColor=vec4(clamp(color,0.0,1.0),1.0);
}
