#version 150

in vec4 Position;
in vec4 Color;
in vec4 UV0;
in vec4 UV1;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 RbxChunk;
uniform vec3 RbxChunkStuds;
uniform vec4 RbxWave;
uniform float RbxEnvFade;

out float viewDepth;
out vec3 viewVector;
out vec4 weights;
out vec2 uvA;
out vec2 uvB;
out vec2 uvC;
out vec3 shadingNormal;
out vec3 axisFlag;
out vec4 clipPosition;

const vec3 AXIS_U[18] = vec3[18](vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, 1.0), vec3(1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0), vec3(0.7, 0.0, -0.7), vec3(-0.7, 0.0, -0.7), vec3(0.7, 0.0, 0.7), vec3(-0.7, 0.0, 0.7), vec3(-1.0, 0.0, 0.0), vec3(-0.7, 0.7, 0.0), vec3(-0.7, -0.7, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-0.7, -0.7, 0.0), vec3(-0.7, 0.7, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0));
const vec3 AXIS_V[18] = vec3[18](vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.7, -0.7), vec3(0.0, -0.7, -0.7), vec3(0.0, 0.0, 1.0), vec3(0.0, 0.0, 1.0), vec3(0.0, 0.0, 1.0), vec3(0.0, 0.7, 0.7), vec3(0.0, -0.7, 0.7));

vec2 waterUv(vec3 p, int axis, float random) {
    return vec2(dot(p, AXIS_U[axis]), dot(p, AXIS_V[axis])) * 0.05 + vec2(random, floor(random * 2.6651442)) * 0.1;
}

void main() {
    vec3 local = Position.xyz / 128.0;
    vec3 place = local * 0.36 + RbxChunk;
    vec3 p = local + RbxChunkStuds;
    int corner = int(abs(Position.w));
    vec3 bary = vec3(corner == 1 ? 1.0 : 0.0, corner == 2 ? 1.0 : 0.0, corner == 3 ? 1.0 : 0.0);
    float wave = dot(bary, UV0.xyz) / 255.0;
    float depthNow = -(ModelViewMat * vec4(place, 1.0)).z / 0.36;
    float lift = (sin((p.z - p.x) * RbxWave.x - RbxWave.y) + sin((p.z + p.x) * RbxWave.x + RbxWave.y)) * RbxWave.z * wave * clamp(1.0 - depthNow * RbxEnvFade, 0.0, 1.0);
    p.y += lift;
    place.y += lift * 0.36;
    vec4 clip = ProjMat * ModelViewMat * vec4(place, 1.0);
    clipPosition = clip / 0.36;
    gl_Position = clip;
    viewDepth = clip.w;
    viewVector = -place;
    weights = vec4(bary, wave);
    uvA = waterUv(p, int(UV1.x), Color.w);
    uvB = waterUv(p, int(UV1.y), UV0.w);
    uvC = waterUv(p, int(UV1.z), UV1.w);
    shadingNormal = Color.xyz * 0.007874015718698502 - vec3(1.0);
    axisFlag = vec3(UV1.x > 7.5 ? 1.0 : 0.0, UV1.y > 7.5 ? 1.0 : 0.0, UV1.z > 7.5 ? 1.0 : 0.0);
}
