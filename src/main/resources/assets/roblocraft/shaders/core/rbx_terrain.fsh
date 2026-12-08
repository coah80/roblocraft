#version 150

uniform sampler2DArray RbxAlbedo;
uniform sampler2DArray RbxSurfaceMap;
uniform sampler2DArray RbxEmissiveMap;
uniform sampler2D RbxEnvMap;
uniform sampler2D RbxBrdfMap;
uniform sampler2DShadow RbxShadowMap;
uniform sampler2D RbxLightMap;
uniform sampler2DShadow RbxLightAtlas;
uniform sampler3D RbxSkyMap;
uniform vec4 RbxTint[69];
uniform vec4 RbxBlend[69];

uniform mat4 RbxShadowMatrix;
uniform float RbxPartShadow;
uniform vec3 RbxLightDir;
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
uniform vec2 RbxLightTiles;
uniform float RbxLightTile;
uniform float RbxLightOn;
uniform float RbxGridBias;
uniform float RbxSkyOn;
uniform vec3 RbxSkyOrigin;
uniform float RbxSkyScale;
uniform float RbxMatExposure;

in float viewDepth;
in vec3 viewVector;
in vec3 weights;
in vec3 uvA;
in vec3 uvB;
in vec3 uvC;
in vec3 shadingNormal;
in vec3 axisFlag;
in vec3 textures;

out vec4 fragColor;
float aoShare = 0.0;

float partSky = 1.0;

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
    return 0.25 * (texture(RbxLightAtlas, vec3(uv + vec2(-texel, -texel), reference)) + texture(RbxLightAtlas, vec3(uv + vec2(texel, -texel), reference)) + texture(RbxLightAtlas, vec3(uv + vec2(-texel, texel), reference)) + texture(RbxLightAtlas, vec3(uv + vec2(texel, texel), reference)));
}

void localLights(vec3 point, vec3 geometric, vec3 n, vec3 v, vec3 f0, float keep, float specular, float a2) {
    if (RbxLightOn < 0.5) return;
    ivec2 tile = clamp(ivec2(gl_FragCoord.xy / RbxLightTile), ivec2(0), ivec2(RbxLightTiles) - 1);
    int row = tile.y * int(RbxLightTiles.x) + tile.x;
    for (int i = 0; i < 32; i++) {
        int base = i * 5;
        vec4 a = texelFetch(RbxLightMap, ivec2(base, row), 0);
        if (a.w <= 0.0) break;
        vec4 b = texelFetch(RbxLightMap, ivec2(base + 1, row), 0);
        vec4 c = texelFetch(RbxLightMap, ivec2(base + 2, row), 0);
        vec4 e = texelFetch(RbxLightMap, ivec2(base + 3, row), 0);
        vec4 f = texelFetch(RbxLightMap, ivec2(base + 4, row), 0);
        vec3 offset = point - a.xyz;
        vec3 toLight = a.xyz + e.xyz * clamp(dot(offset, e.xyz), -e.w, e.w) + f.xyz * clamp(dot(offset, f.xyz), -f.w, f.w) - point;
        float squared = max(dot(toLight, toLight), 1e-7);
        float inverse = 1.0 / sqrt(squared);
        float distance = squared * inverse;
        if (distance >= a.w) continue;
        vec3 l = toLight * inverse;
        float start = a.w * 0.71;
        float x = max(distance - start, 0.0);
        float t = x / (a.w - start);
        float studs = x / 0.36;
        float level = 110.0 / (studs * studs + 110.0) * (t * t * (2.0 * t - 3.0) + 1.0);
        if (c.w != 0.0) {
            float cone = clamp((dot(c.xyz, -l) - c.w) / (1.0 - c.w), 0.0, 1.0);
            level *= cone * cone;
        }
        level *= clamp(dot(l, n) + sqrt(e.w * f.w) * inverse, 0.0, 1.0);
        if (level <= 0.0) continue;
        if (b.w >= 0.0) level *= localShadow(offset + geometric * (0.03 + 0.05 * (1.0 - clamp(dot(geometric, l), 0.0, 1.0))), a, c, e, f, b.w);
        if (level <= 0.0) continue;
        vec3 h = l + v;
        h /= sqrt(max(dot(h, h), 0.0001));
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

in float sunSpecular;

vec3 skyEnvironment(vec3 ray, float lod) {
    return textureLod(RbxEnvMap, vec2(atan(ray.z, ray.x + 1e-6) * 0.15915494 + 0.5, acos(clamp(ray.y, -1.0, 1.0)) * 0.31830989), lod).rgb;
}

float partShadow(vec3 normal) {
    if (RbxPartShadow < 0.5) return 1.0;
    float slope = 1.0 - clamp(dot(normal, RbxLightDir), 0.0, 1.0);
    vec3 at = (RbxShadowMatrix * vec4(normal * (0.02 + 0.06 * slope) - viewVector, 1.0)).xyz * 0.5 + 0.5;
    float edge = max(abs(at.x - 0.5), abs(at.y - 0.5)) * 2.0;
    if (edge >= 1.0) return 1.0;
    float texel = 0.35 / 2048.0;
    float shade = 0.25 * (texture(RbxShadowMap, at + vec3(-texel, -texel, 0.0)) + texture(RbxShadowMap, at + vec3(texel, -texel, 0.0)) + texture(RbxShadowMap, at + vec3(-texel, texel, 0.0)) + texture(RbxShadowMap, at + vec3(texel, texel, 0.0)));
    return mix(1.0, shade, clamp((1.0 - edge) * 10.0, 0.0, 1.0));
}

vec3 placeLight(vec3 n, vec3 geometric, vec3 v, vec3 albedo, float roughness, float metalness, float sunVisible) {
    float specularFade = clamp(1.0 - viewDepth / 0.36 * RbxEnvFade, 0.0, 1.0);
    float specular = RbxEnvSpec * specularFade;
    float metal = metalness * specular;
    float keep = 1.0 - metal;
    vec3 f0 = mix(vec3(0.04), albedo, metal);
    vec2 brdf = textureLod(RbxBrdfMap, vec2(roughness, max(dot(n, v), 0.0001)), 0.0).rg;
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
    vec3 skyLight = skyEnvironment(r, roughness * 5.0) * mix(RbxEnvBottom, RbxEnvTop, clamp(r.y * 1.588235, 0.0, 1.0));
    vec3 environmentLight = mix(RbxIndoorTop, skyLight, open);
    vec3 shaded = light * albedo + environmentLight * fenv * specular + fsun * ((a2 + a2 * a2) / ((d * d) * (ldoth * 3.0 + 0.5) * (ndoth * 0.75 + 0.25))) * direct * RbxLinKey * RbxSunSpec * specularFade * sunSpecular + lightSpecular;
    vec3 occluded = ((keep - fenv * (specular * keep)) * mix(indoor, outdoor, open) + RbxLinAmbient + RbxLinSky * open) * albedo;
    aoShare = clamp(dot(occluded, vec3(0.3, 0.59, 0.11)) / max(dot(shaded, vec3(0.3, 0.59, 0.11)), 0.00001), 0.0, 1.0);
    return shaded;
}

vec3 tinted(vec4 texel, int index) {
    vec4 tint = RbxTint[index];
    if (tint.w != 0.0) return mix(vec3(1.0), tint.xyz, texel.w) * texel.xyz;
    float y = 0.25 * texel.x + 0.5 * texel.y + 0.25 * texel.z;
    float co = 0.5 * texel.x - 0.5 * texel.z;
    float cg = -0.25 * texel.x + 0.5 * texel.y - 0.25 * texel.z;
    float luma = tint.x * y;
    float a = tint.y * co - tint.z * cg;
    float b = tint.z * co + tint.y * cg;
    float base = luma - b;
    return vec3(base, luma, base) + vec3(a, b, a) * vec3(1.0, 1.0, -1.0);
}

float emissiveMask(vec3 uv, int index) {
    float layer = RbxBlend[index].w;
    return layer > 0.0 ? texture(RbxEmissiveMap, vec3(uv.xy, layer - 1.0)).r : 0.0;
}

void main() {
    vec4 surfaceA = texture(RbxSurfaceMap, uvA);
    vec4 surfaceB = texture(RbxSurfaceMap, uvB);
    vec4 surfaceC = texture(RbxSurfaceMap, uvC);
    ivec3 rows = ivec3(textures + 0.5);
    vec4 blendA = RbxBlend[rows.x];
    vec4 blendB = RbxBlend[rows.y];
    vec4 blendC = RbxBlend[rows.z];
    float blendScale = dot(weights, vec3(blendA.z, blendB.z, blendC.z));
    vec3 heighted = clamp(vec3(surfaceA.w * blendA.x + blendA.y, surfaceB.w * blendB.x + blendB.y, surfaceC.w * blendC.x + blendC.y), 0.0, 1.0) * weights;
    vec3 sharp = clamp((heighted - max(heighted.zzy, heighted.yxx) + 0.5 * blendScale) / blendScale, 0.0, 1.0);
    sharp /= sharp.x + sharp.y + sharp.z;
    vec2 uvDx = dFdx(uvA.xy);
    vec2 uvDy = dFdy(uvA.xy);
    vec3 mixed = mix(sharp, weights, min(sqrt(max(dot(uvDx, uvDx), dot(uvDy, uvDy))) * 7.0, 1.0));
    vec4 surface = surfaceA * mixed.x + surfaceB * mixed.y + surfaceC * mixed.z;
    vec2 bump = surface.xy * 2.0 - 1.0;
    float side = dot(axisFlag, mixed);
    vec3 tangent = mix(vec3(shadingNormal.z, 0.0, -shadingNormal.x), vec3(-shadingNormal.y, shadingNormal.x, 0.0), side);
    vec3 bitangent = mix(vec3(0.0, 1.0, 0.0), vec3(0.0, -shadingNormal.z, shadingNormal.y), side);
    vec3 detail = (vec3(bump, sqrt(clamp(1.0 - dot(bump, bump), 0.0, 1.0))) - vec3(0.0, 0.0, 1.0)) * inversesqrt(dot(mixed, mixed)) + vec3(0.0, 0.0, 1.0);
    detail = normalize(detail);
    vec3 n = normalize(tangent * detail.x + bitangent * detail.y + shadingNormal * detail.z);
    vec3 color = tinted(texture(RbxAlbedo, uvA), rows.x) * mixed.x + tinted(texture(RbxAlbedo, uvB), rows.y) * mixed.y + tinted(texture(RbxAlbedo, uvC), rows.z) * mixed.z;
    vec3 v = normalize(viewVector);
    vec3 geometric = normalize(shadingNormal);
    if (RbxSkyOn > 0.5) partSky = texture(RbxSkyMap, ((-viewVector + geometric * RbxGridBias - RbxSkyOrigin) * RbxSkyScale).xzy).r;
    float roughness = 0.089 + surface.z * 0.911;
    vec3 albedo = color * color;
    vec3 light = placeLight(n, geometric, v, albedo, roughness, 0.0, partShadow(geometric));
    float glow = emissiveMask(uvA, rows.x) * mixed.x + emissiveMask(uvB, rows.y) * mixed.y + emissiveMask(uvC, rows.z) * mixed.z;
    if (glow > 0.0) {
        vec3 emitted = 8.0 * glow * albedo;
        aoShare *= dot(light, vec3(0.3, 0.59, 0.11)) / max(dot(light + emitted, vec3(0.3, 0.59, 0.11)), 0.00001);
        light += emitted;
    }
    fragColor = vec4(min(sqrt(max(light * RbxMatExposure, vec3(0.0))), vec3(2.0)), 1.0 - aoShare);
}
