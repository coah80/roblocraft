#version 150

uniform sampler2DShadow RbxShadowMap;
uniform sampler2D RbxLightMap;
uniform sampler2DShadow RbxLightAtlas;
uniform sampler3D RbxSkyMap;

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
uniform float RbxShadows;
uniform vec2 RbxLightTiles;
uniform float RbxLightTile;
uniform float RbxLightOn;
uniform float RbxGridBias;
uniform float RbxSkyOn;
uniform vec3 RbxSkyOrigin;
uniform float RbxSkyScale;
uniform float RbxMatExposure;
uniform vec3 RbxGrassColor;

in vec3 viewVector;
in vec3 bladeNormal;
in vec4 bladeLight;
in float sunLight;
in float bladeBase;

out vec4 fragColor;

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
    return texture(RbxLightAtlas, vec3(uv, reference));
}

void localLights(vec3 point, vec3 n, vec3 v) {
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
        if (level <= 0.0) continue;
        if (b.w >= 0.0) level *= localShadow(offset + vec3(0.0, 0.03, 0.0), a, c, e, f, b.w);
        if (level <= 0.0) continue;
        vec3 h = normalize(l + v);
        float ndl = min(abs(dot(l, n) + sqrt(e.w * f.w) * inverse), 1.0);
        float grad = exp2(-clamp(bladeBase, 0.0, 1.0) * (2.2 - 1.7 * abs(l.y)));
        float ndh = abs(dot(n, h));
        ndh *= ndh;
        ndh *= ndh;
        ndh *= ndh;
        float back = (ndl * 0.5 + 0.5);
        back = clamp(back * back * back * dot(v, -l), 0.0, 1.0);
        lightDiffuse += b.rgb * grad * ((ndl + 0.9) * 0.526316 + back) * level;
        lightSpecular += b.rgb * grad * pow(clamp(h.y, 0.0, 1.0), 12.0) * ndh * level;
    }
}

float sunShadow() {
    if (RbxPartShadow < 0.5) return 1.0;
    vec3 at = (RbxShadowMatrix * vec4(vec3(0.0, 0.03, 0.0) - viewVector, 1.0)).xyz * 0.5 + 0.5;
    float edge = max(abs(at.x - 0.5), abs(at.y - 0.5)) * 2.0;
    if (edge >= 1.0) return 1.0;
    return mix(1.0, texture(RbxShadowMap, at), clamp((1.0 - edge) * 10.0, 0.0, 1.0));
}

void main() {
    vec3 v = normalize(viewVector);
    float open = 1.0;
    if (RbxSkyOn > 0.5) open = texture(RbxSkyMap, ((-viewVector + vec3(0.0, RbxGridBias, 0.0) - RbxSkyOrigin) * RbxSkyScale).xzy).r;
    float shade = RbxShadows > 0.5 ? sunShadow() : 1.0;
    localLights(-viewVector, normalize(bladeNormal), v);
    vec3 outdoor = (RbxCubeX0 + RbxCubeX1 + RbxCubeY0 + RbxCubeY1 + RbxCubeZ0 + RbxCubeZ1) / 6.0;
    vec3 indoor = (RbxIndoorSide * 2.0 + RbxIndoorTop) / 3.0;
    vec3 ambient = RbxLinAmbient + RbxLinSky * (RbxShadows > 0.5 ? open : 1.0) + mix(indoor, outdoor, RbxShadows > 0.5 ? open : 1.0);
    float cubed = bladeLight.x * bladeLight.x * bladeLight.x;
    float glow = clamp(cubed * bladeLight.z, 0.0, 1.0);
    float shine = pow(clamp(bladeLight.y, 0.0, 1.0), 12.0) * bladeLight.w * RbxSunSpec;
    vec3 light = (ambient + RbxLinKey * sunLight * shade + lightDiffuse) * RbxGrassColor + lightSpecular + (RbxGrassColor * glow + shine) * shade * RbxLinKey;
    float aoShare = clamp(dot(ambient * RbxGrassColor, vec3(0.3, 0.59, 0.11)) / max(dot(light, vec3(0.3, 0.59, 0.11)), 0.00001), 0.0, 1.0);
    fragColor = vec4(min(sqrt(max(light * RbxMatExposure, vec3(0.0))), vec3(2.0)), 1.0 - aoShare);
}
