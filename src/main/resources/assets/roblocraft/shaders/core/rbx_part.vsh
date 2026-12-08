#version 150

#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;
in vec4 InstancePosition;
in vec4 InstanceRotation;
in vec4 InstanceSize;
in vec4 InstanceColor;
in vec4 InstanceLight;
uniform int RbxInstanced;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

uniform vec3 RbxOrigin;
uniform vec3 RbxLightDir;
uniform vec3 RbxLamp0Color;
uniform vec3 RbxLamp1Color;
uniform vec3 RbxSkyAmbient;
uniform float RbxBlockScale;
uniform sampler2D Sampler2;
uniform float RbxBlend;
uniform vec3 RbxKey;
uniform vec3 RbxFill;
uniform float RbxAmb;
uniform float RbxHemi;
uniform float RbxFloor;

out float vertexDistance;
out float viewDepth;
out vec4 vertexColor;
out vec2 texCoord0;
out vec3 diffuseIntensity;
out vec3 voxelLight;
out float sunVisibility;
out float skyShare;
out vec3 worldNormal;
out vec3 viewVector;
flat out ivec2 faceSize;
flat out float partDetail;

vec3 partRotate(vec3 v, vec4 q) {
    return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v);
}

// default.hlsl DefaultVS (PIN_HQ): the key and fill diffuse are per vertex, the specular is finished per pixel.
void main() {
    vec3 place = Position + RbxOrigin;
    vec3 normal = Normal;
    ivec2 light = UV2;
    vec4 color = Color;
    vec2 uv = UV0;
    ivec2 size = UV1;
    partDetail = 0.0;
    if (RbxInstanced >= 2) {
        place = partRotate(Position * InstanceSize.xyz, InstanceRotation) + InstancePosition.xyz;
        normal = partRotate(Normal / InstanceSize.xyz, InstanceRotation);
        light = ivec2(InstanceLight.xy);
        float instanceAlpha = fract(InstanceLight.x);
        color = vec4(InstanceColor.rgb, instanceAlpha >= .985 ? 1.0 : instanceAlpha);
        size = ivec2(0);
        if (RbxInstanced == 3) {
            vec3 tile = Position * InstanceSize.xyz / 2.88 - vec3(InstancePosition.w, InstanceSize.w, InstanceColor.w);
            int rule = int(UV0.x + 0.5);
            uv = (rule == 0 ? vec2(-tile.x, -tile.z) : rule == 1 ? vec2(-tile.x, tile.z) : rule == 2 ? vec2(tile.x, -tile.y) : rule == 3 ? vec2(-tile.x, -tile.y) : rule == 4 ? vec2(-tile.z, -tile.y) : vec2(tile.z, -tile.y)) + InstanceLight.zw;
        }
    } else if (RbxInstanced != 0) {
        place = partRotate(Position * InstanceSize.xyz, InstanceRotation) + InstancePosition.xyz;
        normal = partRotate(Normal, InstanceRotation);
        light = ivec2(InstanceLight.xy);
        color = InstanceColor;
        bool tiled = abs(Normal.y) > 0.5;
        vec2 studs = abs(Normal.y) > 0.5 ? InstanceSize.xz / 0.36 : abs(Normal.z) > 0.5 ? InstanceSize.xy / 0.36 : InstanceSize.zy / 0.36;
        if (tiled) uv *= studs * 0.5;
        size = ivec2(clamp(floor(studs * 16.0 + 0.5), vec2(1.0), vec2(32767.0)));
        if (tiled) size.y = -size.y;
        partDetail = InstanceLight.z;
        if (partDetail > 0.5) size = ivec2(0);
    }
    vec4 clip = ProjMat * ModelViewMat * vec4(place, 1.0);
    gl_Position = clip;
    vertexDistance = fog_distance(place, FogShape);
    viewDepth = clip.w;

    vec3 n = normalize(normal);
    float ndotl = dot(n, RbxLightDir);
    diffuseIntensity = max(ndotl, 0.0) * RbxLamp0Color + max(-ndotl, 0.0) * RbxLamp1Color;

    float sky = clamp(float(light.y & 255) / 240.0, 0.0, 1.0);
    skyShare = 1.0 - pow(1.0 - sky, 4.0);
    // Sun visibility: sky exposure from the Minecraft light level, and the rays SunShade traced through the blocks (high bits of UV2.y, 0 = not traced).
    int traced = (light.y >> 8) & 127;
    float visible = min(clamp((sky * 15.0 - 12.0) / 3.0, 0.0, 1.0), traced == 0 ? 1.0 : float(traced - 1) / 126.0);
    if (RbxBlend > 0.5) {
        ivec2 level = ivec2((light.x & 255) / 16, (light.y & 255) / 16);
        vec3 total = texelFetch(Sampler2, level, 0).rgb;
        vec3 skyOnly = texelFetch(Sampler2, ivec2(0, level.y), 0).rgb;
        vec3 blockOnly = max(total - skyOnly, vec3(0.0));
        float hemi = 0.775 + 0.225 * n.y;
        diffuseIntensity = skyOnly * (RbxKey * max(ndotl, 0.0) + RbxFill * max(-ndotl, 0.0));
        voxelLight = skyOnly * (RbxAmb + RbxHemi * hemi) + blockOnly * hemi * RbxBlockScale;
        sunVisibility = mix(RbxFloor, 1.0, visible);
    } else {
        float block = clamp(float(light.x & 255) / 240.0, 0.0, 1.0);
        float skylight = (252.0 / 255.0) * (1.0 - pow(1.0 - sky, 4.0));
        float g = block / (4.0 - 3.0 * block);
        vec3 torch = vec3(g, g * ((g * 0.6 + 0.4) * 0.6 + 0.4), g * (g * g * 0.6 + 0.4));
        voxelLight = skylight * RbxSkyAmbient + torch * RbxBlockScale;
        sunVisibility = visible;
    }

    worldNormal = n;
    viewVector = -place;
    vertexColor = color;
    texCoord0 = uv;
    faceSize = size;
}
