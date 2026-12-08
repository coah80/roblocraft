#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2DShadow Sampler4;
uniform sampler2D Sampler5;
uniform sampler2D Sampler6;
uniform sampler2D Sampler7;
uniform sampler2DShadow Sampler8;
uniform sampler2D Sampler9;
uniform sampler2D Sampler10;
uniform sampler2D Sampler11;
uniform float RbxPlastic;
uniform float RbxOrganic;
uniform float RbxSurface;
uniform vec3 RbxSurfaceTint;
uniform vec3 RbxSurfaceGlow;
uniform float RbxAlphaCut;
uniform vec2 RbxFar;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float RbxGlass;
uniform float RbxTexOpaque;
uniform vec2 RbxScreen;
uniform mat4 RbxShadowMatrix;
uniform float RbxPartShadow;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform int FogShape;

uniform vec3 RbxLightDir;
uniform vec3 RbxLamp0Color;
uniform vec3 RbxAmbient;
uniform vec3 RbxLinAmbient;
uniform vec3 RbxLinSky;
uniform vec3 RbxLinKey;
uniform float RbxSunSpec;
uniform vec3 RbxLinFill;
uniform vec3 RbxCubeX0;
uniform vec3 RbxCubeX1;
uniform vec3 RbxCubeY0;
uniform vec3 RbxCubeY1;
uniform vec3 RbxCubeZ0;
uniform vec3 RbxCubeZ1;
uniform vec3 RbxIndoorSide;
uniform vec3 RbxIndoorTop;
uniform vec3 RbxEnvTop;
uniform vec3 RbxEnvBottom;
uniform float RbxEnvSpec;
uniform float RbxEnvFade;
uniform float RbxShadows;
uniform vec2 RbxSpec;
uniform float RbxReflect;
uniform float RbxEmissive;
uniform vec3 RbxReflectTint;
uniform float RbxStuds;
uniform vec3 RbxOutline;
uniform vec4 RbxCover;
uniform vec4 RbxHaze;
uniform vec2 RbxLightTiles;
uniform float RbxLightTile;
uniform float RbxLightOn;
uniform float RbxGridBias;
uniform sampler3D RbxSkyMap;
uniform float RbxSkyOn;
uniform vec3 RbxSkyOrigin;
uniform float RbxSkyScale;
float partSky = 1.0;
uniform float RbxMatOn;
uniform float RbxMapGain;
uniform float RbxMatNormal;
uniform float RbxMatRough;
uniform float RbxMatMetal;
uniform float RbxMatExposure;
uniform float RbxLinear;
uniform float RbxMark;
uniform float RbxSolid;
float aoShare = 0.0;
const vec3 AO_LUMA = vec3(0.3, 0.59, 0.11);
uniform float RbxMatUv;
uniform float RbxViewport;

in float vertexDistance;
in float viewDepth;
in vec4 vertexColor;
in vec2 texCoord0;
in vec3 diffuseIntensity;
in vec3 voxelLight;
in float sunVisibility;
in float skyShare;
in vec3 worldNormal;
in vec3 viewVector;
flat in ivec2 faceSize;
flat in float partDetail;

out vec4 fragColor;

vec3 environment(vec3 ray) {
    float mx = abs(ray.x), my = abs(ray.y), mz = abs(ray.z), u, v;
    int face;
    if (mx >= my && mx >= mz) { face = ray.x > 0.0 ? 0 : 1; u = (ray.x > 0.0 ? -ray.z : ray.z) / max(mx, 0.001); v = -ray.y / max(mx, 0.001); }
    else if (my >= mz) { face = ray.y > 0.0 ? 2 : 3; u = ray.x / max(my, 0.001); v = (ray.y > 0.0 ? ray.z : -ray.z) / max(my, 0.001); }
    else { face = ray.z > 0.0 ? 4 : 5; u = (ray.z > 0.0 ? ray.x : -ray.x) / max(mz, 0.001); v = -ray.y / max(mz, 0.001); }
    u = (float(face) + clamp(u * 0.5 + 0.5, 0.5 / 256.0, 1.0 - 0.5 / 256.0)) / 6.0;
    v = clamp(v * 0.5 + 0.5, 0.5 / 256.0, 1.0 - 0.5 / 256.0);
    return texture(Sampler1, vec2(u, v)).rgb;
}

vec3 lightDiffuse = vec3(0.0);
vec3 lightSpecular = vec3(0.0);

float localShadow(vec3 d, vec4 a, vec4 c, vec4 e, vec4 f, float first) {
    float depth;
    vec2 st;
    float face = 0.0;
    float back = 0.0;
    if (dot(c.xyz, c.xyz) < 0.5) {
        vec3 q = abs(d);
        if (q.x >= q.y && q.x >= q.z) {
            depth = q.x;
            face = d.x > 0.0 ? 0.0 : 1.0;
            st = vec2(d.x > 0.0 ? d.z : -d.z, d.y) / q.x;
        } else if (q.y >= q.z) {
            depth = q.y;
            face = d.y > 0.0 ? 2.0 : 3.0;
            st = vec2(d.y > 0.0 ? d.x : -d.x, d.z) / q.y;
        } else {
            depth = q.z;
            face = d.z > 0.0 ? 4.0 : 5.0;
            st = vec2(d.z > 0.0 ? -d.x : d.x, d.y) / q.z;
        }
    } else {
        float spread = c.w > 0.26 ? min(sqrt(max(1.0 - c.w * c.w, 1e-6)) / c.w, 3.73) : 3.73;
        back = max(e.w, f.w) / spread;
        depth = dot(d, c.xyz) + back;
        if (depth <= 0.0) return 1.0;
        st = vec2(dot(d, e.xyz), dot(d, f.xyz)) / (depth * spread);
        if (abs(st.x) > 1.0 || abs(st.y) > 1.0) return 1.0;
    }
    float tile = first + face;
    float far = 2.0 * (a.w + e.w + f.w + back);
    float near = 0.02 + back;
    float reference = 0.5 * ((far + near) / (far - near) - 2.0 * far * near / ((far - near) * depth)) + 0.5;
    vec2 uv = (vec2(mod(tile, 8.0), floor(tile / 8.0)) + clamp(st * 0.5 + 0.5, vec2(0.004), vec2(0.996))) * 0.125;
    float texel = 0.35 / 2048.0;
    return 0.25 * (texture(Sampler4, vec3(uv + vec2(-texel, -texel), reference)) + texture(Sampler4, vec3(uv + vec2(texel, -texel), reference)) + texture(Sampler4, vec3(uv + vec2(-texel, texel), reference)) + texture(Sampler4, vec3(uv + vec2(texel, texel), reference)));
}

void localLights(vec3 point, vec3 geometric, vec3 n, vec3 v, vec3 f0, float keep, float specular, float a2) {
    if (RbxLightOn < 0.5) return;
    ivec2 tile = clamp(ivec2(gl_FragCoord.xy / RbxLightTile), ivec2(0), ivec2(RbxLightTiles) - 1);
    int row = tile.y * int(RbxLightTiles.x) + tile.x;
    for (int i = 0; i < 32; i++) {
        int base = i * 5;
        vec4 a = texelFetch(Sampler3, ivec2(base, row), 0);
        if (a.w <= 0.0) break;
        vec4 e = texelFetch(Sampler3, ivec2(base + 3, row), 0);
        vec4 f = texelFetch(Sampler3, ivec2(base + 4, row), 0);
        vec3 offset = point - a.xyz;
        vec3 toLight = a.xyz + e.xyz * clamp(dot(offset, e.xyz), -e.w, e.w) + f.xyz * clamp(dot(offset, f.xyz), -f.w, f.w) - point;
        float squared = dot(toLight, toLight);
        if (squared >= a.w * a.w) continue;
        squared = max(squared, 1e-7);
        float inverse = inversesqrt(squared);
        float distance = squared * inverse;
        vec3 l = toLight * inverse;
        float ndotl = clamp(dot(l, n) + sqrt(e.w * f.w) * inverse, 0.0, 1.0);
        if (ndotl <= 0.0) continue;
        vec4 c = texelFetch(Sampler3, ivec2(base + 2, row), 0);
        float cone = 1.0;
        if (c.w != 0.0) {
            cone = clamp((dot(c.xyz, -l) - c.w) / (1.0 - c.w), 0.0, 1.0);
            if (cone <= 0.0) continue;
            cone *= cone;
        }
        float start = a.w * 0.71;
        float x = max(distance - start, 0.0);
        float t = x / (a.w - start);
        float studs = x / 0.36;
        float level = 110.0 / (studs * studs + 110.0) * (t * t * (2.0 * t - 3.0) + 1.0) * cone * ndotl;
        if (level <= 0.0) continue;
        vec4 b = texelFetch(Sampler3, ivec2(base + 1, row), 0);
        if (b.w >= 0.0) level *= localShadow(offset + geometric * (0.03 + 0.05 * (1.0 - clamp(dot(geometric, l), 0.0, 1.0))), a, c, e, f, b.w);
        if (level <= 0.0) continue;
        vec3 h = l + v;
        h *= inversesqrt(max(dot(h, h), 0.0001));
        float ndoth = max(dot(n, h), 0.001);
        float ldoth = dot(l, h);
        float k = 1.0 - ldoth;
        float schlick = k * k * k * k * k;
        vec3 fresnel = vec3(schlick) + f0 * (1.0 - schlick);
        float d = (ndoth * a2 - ndoth) * ndoth + 1.0;
        lightDiffuse += (keep - fresnel * (specular * keep)) * b.rgb * level;
        lightSpecular += fresnel * ((a2 + a2 * a2) / ((d * d) * (ldoth * 3.0 + 0.5) * (ndoth * 0.75 + 0.25))) * level * b.rgb;
    }
}

vec3 skyEnvironment(vec3 ray, float lod) {
    return textureLod(Sampler6, vec2(atan(ray.z, ray.x + 1e-6) * 0.15915494 + 0.5, acos(clamp(ray.y, -1.0, 1.0)) * 0.31830989), lod).rgb;
}

float partShadow(vec3 normal) {
    if (RbxPartShadow < 0.5) return 1.0;
    float slope = 1.0 - clamp(dot(normal, RbxLightDir), 0.0, 1.0);
    vec3 at = (RbxShadowMatrix * vec4(normal * (0.02 + 0.06 * slope) - viewVector, 1.0)).xyz * 0.5 + 0.5;
    float edge = max(abs(at.x - 0.5), abs(at.y - 0.5)) * 2.0;
    if (edge >= 1.0) return 1.0;
    float texel = 0.35 / 2048.0;
    float shade = 0.25 * (texture(Sampler8, at + vec3(-texel, -texel, 0.0)) + texture(Sampler8, at + vec3(texel, -texel, 0.0)) + texture(Sampler8, at + vec3(-texel, texel, 0.0)) + texture(Sampler8, at + vec3(texel, texel, 0.0)));
    return mix(1.0, shade, clamp((1.0 - edge) * 10.0, 0.0, 1.0));
}

vec3 placeLight(vec3 n, vec3 geometric, vec3 v, vec3 albedo, float roughness, float metalness, float sunVisible) {
    float specular = RbxEnvSpec * clamp(1.0 - viewDepth / 0.36 * RbxEnvFade, 0.0, 1.0);
    float metal = metalness * specular;
    float keep = 1.0 - metal;
    vec3 f0 = mix(vec3(0.04), albedo, metal);
    vec2 brdf = textureLod(Sampler7, vec2(roughness, max(dot(n, v), 0.0001)), 0.0).rg;
    vec3 fenv = (f0 * brdf.x + brdf.y) / (brdf.x + brdf.y);
    float open = RbxShadows > 0.5 ? partSky : 1.0;
    vec3 square = n * n;
    vec3 above = square * step(0.0, n);
    vec3 below = square - above;
    vec3 outdoor = RbxCubeX0 * above.x + RbxCubeX1 * below.x + RbxCubeY0 * above.y + RbxCubeY1 * below.y + RbxCubeZ0 * above.z + RbxCubeZ1 * below.z;
    vec3 indoor = RbxIndoorSide * (square.x + square.z) + RbxIndoorTop * square.y;
    float sun = dot(n, RbxLightDir) * (RbxShadows > 0.5 ? sunVisible : 1.0);
    float direct = clamp(sun, 0.0, 1.0);
    vec3 halfVector = normalize(RbxLightDir + v);
    float ndoth = max(0.001, dot(n, halfVector));
    float ldoth = dot(RbxLightDir, halfVector);
    float k = 1.0 - ldoth;
    float fresnel = k * k * k * k * k;
    vec3 fsun = vec3(fresnel) + f0 * (1.0 - fresnel);
    float a2 = roughness * roughness * roughness * roughness;
    float d = (ndoth * a2 - ndoth) * ndoth + 1.0;
    localLights(-viewVector, geometric, n, v, f0, keep, specular, a2);
    vec3 light = (keep - fenv * (specular * keep)) * mix(indoor, outdoor, open) + RbxLinAmbient + RbxLinSky * open
        + (keep - fsun * (specular * keep)) * RbxLinKey * direct + RbxLinFill * keep * clamp(-sun, 0.0, 1.0) + lightDiffuse;
    vec3 r = reflect(-v, n);
    vec3 skyLight = skyEnvironment(r, RbxReflect > 0.0 ? 0.0 : roughness * 5.0) * mix(RbxEnvBottom, RbxEnvTop, clamp(r.y * 1.588235, 0.0, 1.0));
    vec3 environmentLight = mix(RbxIndoorTop, skyLight, open);
    vec3 surfaceColor = mix(albedo, skyLight, RbxReflect);
    vec3 shaded = light * surfaceColor + environmentLight * fenv * specular + fsun * ((a2 + a2 * a2) / ((d * d) * (ldoth * 3.0 + 0.5) * (ndoth * 0.75 + 0.25))) * direct * RbxLinKey * RbxSunSpec + lightSpecular;
    vec3 occluded = ((keep - fenv * (specular * keep)) * mix(indoor, outdoor, open) + RbxLinAmbient + RbxLinSky * open) * surfaceColor;
    aoShare = clamp(dot(occluded, AO_LUMA) / max(dot(shaded, AO_LUMA), 0.00001), 0.0, 1.0);
    return shaded;
}

float sceneStuds(vec2 uv) {
    return ProjMat[3][2] / (texture(Sampler10, clamp(uv, 0.0, 1.0)).r * 2.0 - 1.0 + ProjMat[2][2]) / 0.36;
}

vec3 sceneBehind(vec2 uv, vec3 ray) {
    if (texture(Sampler10, uv).r >= 1.0) return skyEnvironment(ray, 0.0);
    vec3 c = texture(Sampler9, uv).rgb;
    return c * c;
}

vec3 glassLight(vec3 n, vec3 geometric, vec3 v, vec3 tint, float alpha, float map, vec3 albedo, float roughness, float sunVisible) {
    float tinted = clamp(alpha * 2.0, 0.0, 1.0);
    float body = clamp(alpha * 2.0 - 1.0 + map, 0.0, 1.0);
    float specular = RbxEnvSpec * clamp(1.0 - viewDepth / 0.36 * RbxEnvFade, 0.0, 1.0);
    float ndotv = max(dot(n, v), 0.0001);
    vec2 brdf = textureLod(Sampler7, vec2(roughness, ndotv), 0.0).rg;
    float fenv = (0.04 * brdf.x + brdf.y) / (brdf.x + brdf.y);
    float open = RbxShadows > 0.5 ? partSky : 1.0;
    vec3 square = n * n;
    vec3 above = square * step(0.0, n);
    vec3 below = square - above;
    vec3 outdoor = RbxCubeX0 * above.x + RbxCubeX1 * below.x + RbxCubeY0 * above.y + RbxCubeY1 * below.y + RbxCubeZ0 * above.z + RbxCubeZ1 * below.z;
    vec3 indoor = RbxIndoorSide * (square.x + square.z) + RbxIndoorTop * square.y;
    float sun = dot(n, RbxLightDir) * (RbxShadows > 0.5 ? sunVisible : 1.0);
    float direct = clamp(sun, 0.0, 1.0);
    vec3 halfVector = normalize(RbxLightDir + v);
    float ndoth = max(0.001, dot(n, halfVector));
    float ldoth = dot(RbxLightDir, halfVector);
    float k = 1.0 - ldoth;
    float fresnel = k * k * k * k * k;
    float fsun = fresnel + 0.04 * (1.0 - fresnel);
    float a2 = roughness * roughness * roughness * roughness;
    float d = (ndoth * a2 - ndoth) * ndoth + 1.0;
    localLights(-viewVector, geometric, n, v, vec3(0.04), 1.0, specular, a2);
    vec3 nearby = lightDiffuse;
    vec3 r = reflect(-v, n);
    vec3 sky = skyEnvironment(r, roughness * 5.0) * mix(RbxEnvBottom, RbxEnvTop, clamp(r.y * 1.588235, 0.0, 1.0));
    vec3 mirror = mix(nearby, sky, open) * mix(vec3(1.0), albedo, 0.5);
    vec3 solid = ((1.0 - fenv * specular) * mix(indoor, outdoor, open) * body + RbxLinAmbient + RbxLinSky * open + (1.0 - fsun * specular) * RbxLinKey * direct + RbxLinFill * clamp(-sun, 0.0, 1.0) + nearby) * albedo * body;
    float bend = mix(0.66, 1.0, (1.0 - alpha) * (1.0 - alpha));
    vec3 eye = viewVector / 0.36;
    vec3 beyond = eye * (1.0 + 3.0 * bend / max(dot(eye, n), 0.01)) + n * (3.0 * (1.0 - bend));
    vec4 clip = ProjMat * ModelViewMat * vec4(-beyond * 0.36, 1.0);
    vec2 here = gl_FragCoord.xy / RbxScreen;
    vec2 there = clip.xy / clip.w * 0.5 + 0.5;
    vec2 centered = there - 0.5;
    vec2 shift = (there - here) * clamp(vec2(1.0) - centered * centered * 4.0, vec2(0.0), vec2(1.0));
    vec2 side = length(shift) > 1e-6 ? normalize(shift) * 0.002 : vec2(0.0);
    float gap = min(sceneStuds(there + side), sceneStuds(there - side)) - viewDepth / 0.36;
    vec3 behind = sceneBehind(here + shift * clamp(gap, 0.0, 1.0), -normalize(beyond)) * mix(vec3(1.0), tint, tinted);
    return mix(mix(behind, mix(solid, mirror, RbxReflect), body), mirror, (1.0 - ndotv) * (1.0 - ndotv) * 0.8 * tinted)
        + mix(RbxIndoorTop, sky, open) * fenv * specular * body
        + fsun * ((a2 + a2 * a2) / ((d * d) * (ldoth * 3.0 + 0.5) * (ndoth * 0.75 + 0.25))) * direct * RbxLinKey * RbxSunSpec;
}

void main() {
    vec2 materialUv = texCoord0 * RbxMatUv;
    bool surfaceAppearance = RbxSurface > 0.5 && RbxMatOn > 0.5;
    bool organic = RbxOrganic > 0.5 && RbxMatOn > 0.5;
    bool farTiled = RbxFar.x > 0.0 && RbxMatOn > 0.5;
    vec2 organicA = materialUv, organicB = materialUv, organicDx = dFdx(materialUv), organicDy = dFdy(materialUv);
    float organicBlend = 0.0;
    if (organic) {
        float noiseValue = textureLod(Sampler11, materialUv * 0.03, 0.0).r * 8.0;
        float noiseStep = floor(noiseValue);
        organicBlend = noiseValue - noiseStep;
        organicA = materialUv + sin(vec2(3.0, 7.0) * noiseStep);
        organicB = materialUv + sin(vec2(3.0, 7.0) * (noiseStep + 1.0));
    }
    float farBlend = farTiled ? clamp(1.0 - viewDepth / 0.36 / RbxFar.y, 0.0, 1.0) : 1.0;
    bool plastic = RbxPlastic > 0.5;
    float plasticRow = float(faceSize.y) - 1.0;
    bool connectorPiece = plastic && plasticRow > 8.0;
    bool flatPlastic = plasticRow < 0.0 || connectorPiece;
    vec2 atlasUv = vec2(materialUv.x * 4.0, (fract(materialUv.y) + plasticRow) * 0.25);
    vec4 texel = partDetail > 0.5 ? vec4(1.0) : plastic ? (flatPlastic ? vec4(vec3(1.004), 1.0) : vec4(vec3(texture(Sampler0, atlasUv).r * 2.0), 1.0)) : organic ? mix(textureGrad(Sampler0, organicA, organicDx, organicDy), textureGrad(Sampler0, organicB, organicDx, organicDy), organicBlend) : farTiled ? mix(texture(Sampler0, materialUv * RbxFar.x), texture(Sampler0, materialUv), farBlend) : texture(Sampler0, RbxMatOn > 0.5 ? materialUv : texCoord0);
    if (RbxTexOpaque > 0.5) texel.a = 1.0;
    if (RbxStuds > 0.0 && partDetail < 0.5) texel = vec4(vec3(texel.r * 2.0), texel.a);
    if (RbxLinear > 0.5 && RbxMatOn > 0.5 && !plastic) texel.rgb *= RbxMapGain;
    vec4 albedo = texel * vertexColor * ColorModulator;
    if (RbxMatOn > 0.5 && RbxGlass < 0.5) albedo = vec4(mix(texel.rgb, albedo.rgb, texel.a), vertexColor.a * ColorModulator.a);
    if (surfaceAppearance) {
        vec3 tinted = texel.rgb * RbxSurfaceTint;
        float partAlpha = vertexColor.a * ColorModulator.a;
        albedo = RbxSurface < 1.5 ? vec4(mix(vertexColor.rgb, tinted, texel.a), partAlpha) : RbxSurface < 2.5 ? vec4(tinted, partAlpha * texel.a) : RbxSurface < 3.5 ? vec4(mix(texel.rgb, tinted, texel.a), partAlpha) : RbxSurface < 4.5 ? vec4(tinted, partAlpha) : vec4(vertexColor.rgb, partAlpha);
        if (texel.a < RbxAlphaCut) discard;
    }
    if (RbxGlass < 0.5 && ((RbxMatOn < 0.5 && texel.a * ColorModulator.a < 0.1) || albedo.a <= 0.004)) discard;

    vec3 n = normalize(worldNormal);
    if (surfaceAppearance && !gl_FrontFacing) n = -n;
    vec3 geometricNormal = n;
    vec3 v = normalize(viewVector);
    float roughness = RbxMatRough;
    float metalness = RbxMatMetal;
    if (RbxMatOn > 0.5) {
        vec4 surfaceA = vec4(0.5), surfaceB = vec4(0.5);
        if (organic) {
            surfaceA = textureGrad(Sampler5, organicA, organicDx, organicDy);
            surfaceB = textureGrad(Sampler5, organicB, organicDx, organicDy);
        }
        vec4 surface = plastic ? (flatPlastic ? vec4(0.5) : texture(Sampler5, atlasUv)) : organic ? mix(surfaceA, surfaceB, organicBlend) : farTiled ? mix(texture(Sampler5, materialUv * RbxFar.x), texture(Sampler5, materialUv), farBlend) : texture(Sampler5, materialUv);
        vec2 bump = surface.xy * 2.0 - 1.0;
        vec3 position = -viewVector;
        vec3 dpx = dFdx(position), dpy = dFdy(position);
        vec2 dux = dFdx(materialUv), duy = dFdy(materialUv);
        float uvSign = sign(dux.x * duy.y - dux.y * duy.x);
        vec3 dpdu = (dpx * duy.y - dpy * dux.y) * uvSign;
        vec3 dpdv = (dpy * dux.x - dpx * duy.x) * uvSign;
        vec3 tangent = dpdu - n * dot(n, dpdu);
        tangent *= inversesqrt(max(dot(tangent, tangent), 1e-30));
        vec3 bitangent = cross(n, tangent);
        if (dot(bitangent, dpdv) > 0.0) bitangent = -bitangent;
        vec2 bumpA = surfaceA.xy * 2.0 - 1.0, bumpB = surfaceB.xy * 2.0 - 1.0;
        float bumpZ = organic ? mix(sqrt(max(1.0 - dot(bumpA, bumpA), 0.0)), sqrt(max(1.0 - dot(bumpB, bumpB), 0.0)), organicBlend) : sqrt(max(1.0 - dot(bump, bump), 0.0));
        if (!plastic) bump *= clamp(1.0 - viewDepth / 0.36 * RbxEnvFade, 0.0, 1.0);
        if (plastic && !connectorPiece) bump = (bump + (texture(Sampler11, materialUv * RbxPlastic).xy * 2.0 - 1.0) * clamp(vertexColor.a - 0.5, 0.0, 1.0) * clamp(1.0 - 2.0 * RbxReflect, 0.0, 1.0)) * clamp(1.0 - viewDepth / 0.36 * RbxEnvFade, 0.0, 1.0);
        n = normalize(tangent * bump.x * RbxMatNormal + bitangent * bump.y * RbxMatNormal + n * bumpZ * (RbxGlass > 0.5 ? 10.0 : 1.0));
        roughness = plastic ? RbxMatRough : 0.089 + surface.z * 0.911;
        metalness = plastic ? 0.0 : surface.w;
    }
    if (RbxReflect > 0.0 && RbxGlass < 0.5 && RbxLinear < 0.5) albedo.rgb = mix(albedo.rgb, environment(reflect(-v, n)) * RbxReflectTint, RbxReflect);

    float shadow = sunVisibility;
    if (RbxSkyOn > 0.5 && RbxMark > 0.5) partSky = texture(RbxSkyMap, ((-viewVector + geometricNormal * RbxGridBias - RbxSkyOrigin) * RbxSkyScale).xzy).r;
    float lit = dot(n, RbxLightDir) > 0.0 ? 1.0 : 0.0;
    vec3 color;
    if (RbxLinear > 0.5) {
        if (RbxGlass > 0.5) color = sqrt(max(glassLight(dot(geometricNormal, v) < 0.0 ? -n : n, geometricNormal, v, vertexColor.rgb * ColorModulator.rgb, vertexColor.a * ColorModulator.a, texel.a, albedo.rgb * albedo.rgb, roughness, RbxShadows > 0.5 ? partShadow(geometricNormal) : 1.0), vec3(0.0)));
        else if (connectorPiece) color = albedo.rgb * max(sqrt(RbxLinKey) * (1.17 * clamp(dot(n, RbxLightDir) * (RbxShadows > 0.5 ? partShadow(geometricNormal) : 1.0), 0.0, 1.0) - 0.11), sqrt(RbxLinAmbient));
        else {
            vec3 surfaceGlow = surfaceAppearance && dot(RbxSurfaceGlow, RbxSurfaceGlow) > 0.0 ? RbxSurfaceGlow * texture(Sampler11, materialUv).r * albedo.rgb * albedo.rgb : vec3(0.0);
            color = sqrt(max((placeLight(n, geometricNormal, v, albedo.rgb * albedo.rgb, roughness, metalness, RbxShadows > 0.5 ? partShadow(geometricNormal) : 1.0) + surfaceGlow) * RbxMatExposure, vec3(0.0)));
        }
    } else if (RbxViewport > 0.5) {
        vec3 shaded = clamp((RbxAmbient + diffuseIntensity) * albedo.rgb, 0.0, 1.0);
        float h = dot(n, normalize(RbxLightDir + v));
        float d = 1.0 - 0.96 * h * h;
        color = pow(pow(shaded, vec3(2.2)) + lit * 0.000368 / (d * d), vec3(1.0 / 2.2));
    } else {
        localLights(-viewVector, geometricNormal, n, v, vec3(0.04), 1.0, 0.0, 0.06);
        vec3 diffuse = (RbxAmbient + diffuseIntensity * shadow + voxelLight + lightDiffuse) * albedo.rgb;
        vec3 specular = RbxLamp0Color * (RbxSpec.x * lit * shadow * pow(clamp(dot(n, normalize(RbxLightDir + v)), 0.0, 1.0), RbxSpec.y));
        color = diffuse + specular;
    }
    if (RbxEmissive > 0.0) { aoShare = 0.0; color = RbxLinear > 0.5 ? albedo.rgb * albedo.rgb * 3.65 : albedo.rgb; }
    else if (faceSize.x != 0 && RbxOutline.z > 0.0) {
        // default.hlsl 306-312: the nearer a pixel is to the edge of its face, the darker, fading out with distance (RenderView.cpp 1006-1017: 50..160 of 255, thickness 40).
        float studsDepth = viewDepth / 0.36;
        if (studsDepth < RbxOutline.y) {
            vec2 size = vec2(float(faceSize.x), float(abs(faceSize.y))) / 16.0;
            vec2 across = faceSize.y < 0 ? size * 0.5 : vec2(1.0);
            vec2 s = clamp(texCoord0 / across, 0.0, 1.0);
            vec2 edge = min(s, 1.0 - s) * size;
            float nearest = min(edge.x, edge.y);
            float outlineFade = clamp(studsDepth / RbxOutline.y * (110.0 / 255.0) + 50.0 / 255.0, 0.0, 1.0);
            float m = 0.5 + RbxOutline.x * nearest / studsDepth;
            color *= clamp(outlineFade * (1.5 - m) + m, 0.0, 1.0);
        }
    }

    if (RbxLinear > 0.5) color = RbxMark > 0.5 ? min(color, vec3(2.0)) : mix(color, min(0.9 + (color - 0.9) / 11.0, vec3(1.0)), step(0.9, color));
    // Shader packs only: something translucent in front of this pixel (water, glass) tints it, and under water everything fades into the colour of the pack's own water haze.
    if (RbxCover.w > 0.0 && texelFetch(Sampler2, ivec2(gl_FragCoord.xy), 0).r + 2e-6 < gl_FragCoord.z) color *= RbxCover.rgb;
    if (RbxHaze.w > 0.0) {
        float haze = 1.0 - exp(-viewDepth * RbxHaze.w);
        color = mix(color * mix(vec3(1.0), RbxHaze.rgb / max(max(RbxHaze.r, RbxHaze.g), max(RbxHaze.b, 0.001)), 0.5), RbxHaze.rgb, haze);
    }
    fragColor = RbxLinear > 0.5 ? vec4(color, RbxSolid > 0.5 ? 1.0 - aoShare : albedo.a) : linear_fog(vec4(color, albedo.a), fog_distance(-viewVector, FogShape), FogStart, FogEnd, FogColor);
}
