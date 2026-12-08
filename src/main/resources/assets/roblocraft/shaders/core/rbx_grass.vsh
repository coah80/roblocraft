#version 150

in vec4 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 RbxChunk;
uniform vec4 RbxGrassFrame;
uniform vec4 RbxGrassWind;
uniform vec4 RbxGrassRange;
uniform vec2 RbxGrassHeight;
uniform vec3 RbxLightDir;

out vec3 viewVector;
out vec3 bladeNormal;
out vec4 bladeLight;
out float sunLight;
out float bladeBase;

float cellNoise(vec2 cell) {
    vec2 q = fract(cell * 0.3183099 + vec2(0.71, 0.113)) * 50.0;
    return -1.0 + 2.0 * fract(q.x * q.y * (q.x + q.y));
}

float smoothNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(cellNoise(i), cellNoise(i + vec2(1.0, 0.0)), u.x), mix(cellNoise(i + vec2(0.0, 1.0)), cellNoise(i + vec2(1.0, 1.0)), u.x), u.y);
}

void main() {
    vec4 p = Position / 128.0;
    float base = Color.w > 127.5 ? 1.0 : 0.0;
    vec2 phase = RbxGrassWind.zw + 0.5 * RbxGrassFrame.y;
    vec3 lean = vec3(RbxGrassWind.x, 0.0, RbxGrassWind.y);
    float tip = (base > 0.1 ? 0.0 : 0.4) * RbxGrassRange.z;
    vec3 world = p.xyz + lean * smoothNoise(p.xz + phase * 2.0) * tip + lean * tip * RbxGrassFrame.z;
    world.y -= 0.25 * tip * RbxGrassFrame.z * (smoothNoise(p.xz * 0.08 - 0.9 * phase) + 1.5);
    vec3 place = world * 0.36 + RbxChunk;
    world.y -= smoothstep(0.0, 1.0, 1.0 - (RbxGrassRange.x - length(place) / 0.36) * RbxGrassRange.y) * p.w;
    place = world * 0.36 + RbxChunk;
    gl_Position = ProjMat * ModelViewMat * vec4(place, 1.0);
    viewVector = -place;
    vec3 n = Color.xyz / 255.0 * 2.0 - 1.0;
    float ndl = abs(dot(n, RbxLightDir));
    float grad = exp2((RbxGrassHeight.y - base * RbxGrassHeight.x) * (2.2 - 1.7 * RbxLightDir.y));
    float distance = length(place);
    vec3 v = -place / distance;
    vec3 h = normalize(RbxLightDir + v);
    float fade = 1.0 - clamp((distance / 0.36 - RbxGrassFrame.x + 40.0) * 0.025, 0.0, 1.0);
    bladeLight = vec4(ndl * 0.5 + 0.5, abs(dot(h, n)), dot(v, -RbxLightDir) * fade * grad, pow(clamp(h.y, 0.0, 1.0), 8.0) * fade * grad);
    sunLight = clamp((ndl + 0.9) * 0.5263158, 0.0, 1.0) * grad;
    bladeNormal = n;
    bladeBase = base;
}
