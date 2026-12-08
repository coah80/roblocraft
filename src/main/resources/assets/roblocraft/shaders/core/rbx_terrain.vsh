#version 150

in vec4 Position;
in vec4 Color;
in vec4 UV0;
in vec4 UV1;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 RbxChunk;
uniform vec3 RbxChunkStuds;
uniform vec4 RbxRow[69];

out float viewDepth;
out vec3 viewVector;
out vec3 weights;
out vec3 uvA;
out vec3 uvB;
out vec3 uvC;
out vec3 shadingNormal;
out vec3 axisFlag;
out vec3 textures;
out float sunSpecular;

const vec3 AXIS_U[18] = vec3[18](vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, 1.0), vec3(1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0), vec3(0.7, 0.0, -0.7), vec3(-0.7, 0.0, -0.7), vec3(0.7, 0.0, 0.7), vec3(-0.7, 0.0, 0.7), vec3(-1.0, 0.0, 0.0), vec3(-0.7, 0.7, 0.0), vec3(-0.7, -0.7, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-0.7, -0.7, 0.0), vec3(-0.7, 0.7, 0.0), vec3(-1.0, 0.0, 0.0), vec3(-1.0, 0.0, 0.0));
const vec3 AXIS_V[18] = vec3[18](vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.7, -0.7), vec3(0.0, -0.7, -0.7), vec3(0.0, 0.0, 1.0), vec3(0.0, 0.0, 1.0), vec3(0.0, 0.0, 1.0), vec3(0.0, 0.7, 0.7), vec3(0.0, -0.7, 0.7));

vec3 layerUv(vec3 p, int axis, int texture, float random) {
    vec4 row = RbxRow[texture];
    vec2 uv = vec2(dot(p, AXIS_U[axis]), dot(p, AXIS_V[axis])) * row.x;
    float r = (random * 0.0078125 - 1.0) * row.z;
    return vec3(uv * sqrt(1.0 - r * r) + uv.yx * vec2(r, -r) + vec2(random, floor(random * 2.6651442)) * row.y, row.w);
}

void main() {
    vec3 local = Position.xyz / 128.0;
    vec3 place = local * 0.36 + RbxChunk;
    vec3 p = local + RbxChunkStuds;
    vec4 clip = ProjMat * ModelViewMat * vec4(place, 1.0);
    gl_Position = clip;
    viewDepth = clip.w;
    viewVector = -place;
    int corner = int(Position.w) & 3;
    sunSpecular = (int(Position.w) & 8) != 0 ? 0.0 : 1.0;
    weights = vec3(corner == 1 ? 1.0 : 0.0, corner == 2 ? 1.0 : 0.0, corner == 3 ? 1.0 : 0.0);
    uvA = layerUv(p, int(UV1.x), int(UV0.x), Color.w);
    uvB = layerUv(p, int(UV1.y), int(UV0.y), UV0.w);
    uvC = layerUv(p, int(UV1.z), int(UV0.z), UV1.w);
    shadingNormal = Color.xyz * 0.007874015718698502 - vec3(1.0);
    axisFlag = vec3(UV1.x > 7.5 ? 1.0 : 0.0, UV1.y > 7.5 ? 1.0 : 0.0, UV1.z > 7.5 ? 1.0 : 0.0);
    textures = UV0.xyz;
}
