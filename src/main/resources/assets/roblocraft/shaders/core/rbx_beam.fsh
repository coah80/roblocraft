#version 150

uniform sampler2D Sampler0;
uniform sampler2DShadow Sampler1;
uniform sampler3D RbxSkyMap;

uniform mat4 RbxShadowMatrix;
uniform float RbxPartShadow;
uniform float RbxShadows;
uniform vec3 RbxLinAmbient;
uniform vec3 RbxLinSky;
uniform vec3 RbxLinKey;
uniform float RbxSkyOn;
uniform vec3 RbxSkyOrigin;
uniform float RbxSkyScale;
uniform float RbxMatExposure;

in vec3 surface;
in vec4 tint;
in vec3 params;
in vec3 viewVector;

out vec4 fragColor;

const float UNLIT = 1.03;
const float LIT = 0.975;

float sunVisible() {
    if (RbxShadows < 0.5 || RbxPartShadow < 0.5) return 1.0;
    vec3 at = (RbxShadowMatrix * vec4(-viewVector, 1.0)).xyz * 0.5 + 0.5;
    float edge = max(abs(at.x - 0.5), abs(at.y - 0.5)) * 2.0;
    if (edge >= 1.0) return 1.0;
    return mix(1.0, texture(Sampler1, at), clamp((1.0 - edge) * 10.0, 0.0, 1.0));
}

void main() {
    vec4 tex = texture(Sampler0, surface.xy / surface.z);
    vec3 albedo = tex.rgb * tint.rgb;
    albedo *= albedo;
    vec3 lit = vec3(0.0);
    if (params.y > 0.0) {
        float open = RbxSkyOn > 0.5 ? texture(RbxSkyMap, ((-viewVector - RbxSkyOrigin) * RbxSkyScale).xzy).r : 1.0;
        lit = LIT * (RbxLinAmbient + RbxLinSky * open + RbxLinKey * sunVisible());
    }
    vec3 light = mix(min(albedo * params.z * UNLIT * RbxMatExposure, vec3(4.0)), lit * albedo * RbxMatExposure, params.y);
    float alpha = tint.a * tex.a;
    fragColor = vec4(min(sqrt(max(light, vec3(0.0))), vec3(2.0)) * alpha, alpha * (1.0 - params.x));
}
