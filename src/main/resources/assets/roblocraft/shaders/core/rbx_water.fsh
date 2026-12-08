#version 150

uniform sampler2DArray RbxNormals;
uniform sampler2D RbxEnvMap;
uniform sampler2DShadow RbxShadowMap;
uniform sampler2D RbxLightMap;
uniform sampler2DShadow RbxLightAtlas;
uniform sampler3D RbxSkyMap;
uniform sampler2D RbxSceneColor;
uniform sampler2D RbxSceneDepth;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 RbxShadowMatrix;
uniform float RbxPartShadow;
uniform vec3 RbxLightDir;
uniform vec3 RbxLinAmbient;
uniform vec3 RbxLinSky;
uniform vec3 RbxLinKey;
uniform float RbxSunSpec;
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
uniform vec4 RbxWave;
uniform vec3 RbxWaterColor;
uniform vec3 RbxWaterShade;
uniform vec2 RbxFrames;
uniform vec2 RbxScreen;

in float viewDepth;
in vec3 viewVector;
in vec4 weights;
in vec2 uvA;
in vec2 uvB;
in vec2 uvC;
in vec3 shadingNormal;
in vec3 axisFlag;
in vec4 clipPosition;

out vec4 fragColor;

const float STUD = 0.36;

float sceneDistance(vec2 uv) {
    return ProjMat[3][2] / (texture(RbxSceneDepth, uv).r * 2.0 - 1.0 + ProjMat[2][2]) / STUD;
}

vec3 sceneLinear(vec2 uv) {
    vec3 color = texture(RbxSceneColor, uv).rgb;
    return color * color / RbxMatExposure;
}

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
vec4 waterMap(vec2 uv) {
    return mix(texture(RbxNormals, vec3(uv, RbxFrames.x)), texture(RbxNormals, vec3(uv, RbxFrames.y)), RbxWave.w);
}

vec2 toScreen(vec4 clip) {
    return clip.xy / clip.w * 0.5 + 0.5;
}

void main() {
    vec4 map = waterMap(uvA) * weights.x + waterMap(uvB) * weights.y + waterMap(uvC) * weights.z;
    vec2 bump = map.wy * 2.0 - 1.0;
    float side = dot(axisFlag, weights.xyz);
    vec3 tangent = mix(vec3(shadingNormal.z, 0.0, -shadingNormal.x), vec3(-shadingNormal.y, shadingNormal.x, 0.0), side);
    vec3 bitangent = mix(vec3(0.0, 1.0, 0.0), vec3(0.0, -shadingNormal.z, shadingNormal.y), side);
    vec3 n = normalize(tangent * bump.x + bitangent * bump.y + shadingNormal * sqrt(clamp(1.0 - dot(bump, bump), 0.0, 1.0)));
    vec3 soft = mix(shadingNormal, n, 0.25);
    vec3 v = normalize(viewVector);
    vec3 r = reflect(-v, soft);

    vec3 geometric = normalize(shadingNormal);
    float open = 1.0;
    if (RbxSkyOn > 0.5) open = texture(RbxSkyMap, ((-viewVector + geometric * RbxGridBias - RbxSkyOrigin) * RbxSkyScale).xzy).r;
    float sunVisible = RbxShadows > 0.5 ? partShadow(geometric) : 1.0;
    float roughness = 0.089 + map.x * 0.911;
    float a2 = roughness * roughness * roughness * roughness;
    localLights(-viewVector, geometric, n, v, vec3(0.02), 1.0, 0.0, a2);
    vec3 nearby = lightDiffuse;

    vec3 square = n * n;
    vec3 above = square * step(0.0, n);
    vec3 below = square - above;
    vec3 outdoor = RbxCubeX0 * above.x + RbxCubeX1 * below.x + RbxCubeY0 * above.y + RbxCubeY1 * below.y + RbxCubeZ0 * above.z + RbxCubeZ1 * below.z;
    vec3 indoor = RbxIndoorSide * (square.x + square.z) + RbxIndoorTop * square.y;
    vec3 body = (nearby + RbxLinAmbient + RbxLinSky * open + mix(indoor, outdoor, open) + RbxLinKey * sunVisible) * RbxWaterColor;

    float w = viewDepth / STUD;
    vec2 here = gl_FragCoord.xy / RbxScreen;
    vec2 bent = clamp(here + n.xz * 0.05, vec2(0.0), vec2(1.0));
    float bentDistance = sceneDistance(bent);
    float behind = clamp(bentDistance - w, 0.0, 1.0);
    vec3 through = mix(sceneLinear(here), sceneLinear(bent), behind);
    float floorDistance = mix(sceneDistance(here), bentDistance, behind);
    float thick = clamp(clamp((floorDistance - w) * RbxWaterShade.x + RbxWaterShade.y, 0.0, 1.0) + clamp(w * 0.004 - 1.0, 0.0, 1.0), 0.0, 1.0);
    vec3 refraction = mix(through, body, thick);

    vec4 direction = ProjMat * ModelViewMat * vec4(r, 0.0);
    float reach = w * 0.2;
    float travel = 1.0;
    vec4 hit = clipPosition + direction * travel;
    for (int i = 0; i < 7; i++) {
        travel += clamp(sceneDistance(clamp(toScreen(hit), vec2(0.0), vec2(1.0))) - hit.w, -reach, reach);
        hit = clipPosition + direction * travel;
    }
    vec2 hitUv = toScreen(hit);
    vec2 hitClamped = clamp(hitUv, vec2(0.0), vec2(1.0));
    float mirror = (abs(hitClamped.x - 0.5) < 0.55 ? 1.0 : 0.0) * (abs(hitClamped.y - 0.5) < 0.5 ? 1.0 : 0.0) * clamp(3.9 - max(w, hit.w) * 0.008, 0.0, 1.0) * (abs(sceneDistance(hitClamped) - hit.w) < 10.0 ? 1.0 : 0.0) * (direction.w > 0.0 ? 1.0 : 0.0);
    vec3 skyReflect = skyEnvironment(r, 0.0) * mix(RbxEnvBottom, RbxEnvTop, clamp(r.y * 1.588235, 0.0, 1.0)) * open;
    vec3 reflection = mix(skyReflect, sceneLinear(hitClamped), mirror) + nearby * 0.1;

    float fresnel = (clamp(0.78 - 2.5 * abs(dot(soft, v)), 0.0, 1.0) + 0.3) * weights.w * RbxWaterShade.z;
    vec3 halfVector = normalize(v + RbxLightDir);
    float ndoth = max(0.001, dot(n, halfVector));
    float ldoth = dot(RbxLightDir, halfVector);
    float k = 1.0 - ldoth;
    float schlick = k * k * k * k * k;
    float d = (ndoth * a2 - ndoth) * ndoth + 1.0;
    vec3 specular = (vec3(schlick) + vec3(0.02) * (1.0 - schlick)) * ((a2 + a2 * a2) / ((d * d) * (ldoth * 3.0 + 0.5) * (ndoth * 0.75 + 0.25))) * clamp(dot(n, RbxLightDir) * sunVisible, 0.0, 1.0) * RbxLinKey * RbxSunSpec * clamp(1.0 - w * RbxEnvFade, 0.0, 1.0);

    vec3 color = mix(refraction, reflection, fresnel) + specular + lightSpecular;
    fragColor = vec4(min(sqrt(max(color * RbxMatExposure, vec3(0.0))), vec3(2.0)), 1.0);
}
