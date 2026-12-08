#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform float SoftParticles;
uniform mat4 ProjMat;
uniform vec4 ModulateColor;
uniform vec4 FogColor;
uniform float FogStart;
uniform float FogEnd;
uniform float BlendRatio;
uniform int ParticleMode;
in vec2 texCoord;
in vec2 stripCoord;
in float viewDepth;
out vec4 fragColor;

void main() {
    // Roblox2016 shaders/source/particle.hlsl:94-173, all four fragment variants.
    vec4 tex = texture(Sampler0, texCoord);
    vec3 color = texture(Sampler1, stripCoord).rgb;
    float alpha = texture(Sampler2, stripCoord).r;
    // Minecraft FogStart/FogEnd. Roblox 2016 default FogEnd is 100000, so in-range particles are unfogged either way.
    float fog = clamp((FogEnd-viewDepth)/(FogEnd-FogStart), 0.0, 1.0);
    vec4 result;
    if (ParticleMode == 0) {
        result.a = tex.a * alpha;
        result.rgb = (tex.rgb + color) * ModulateColor.rgb * result.a;
        result.rgb *= fog;
    } else if (ParticleMode == 1) {
        result.a = tex.a * alpha * ModulateColor.a;
        result.rgb = mix(FogColor.rgb, tex.rgb * color * ModulateColor.rgb, fog);
    } else if (ParticleMode == 2) {
        result.rgb = tex.rgb * ModulateColor.rgb * alpha * tex.a;
        result.a = BlendRatio * tex.a * alpha;
        result *= fog;
    } else {
        result.rgb = tex.a < 0.5 ? color * ModulateColor.rgb * (2.0*tex.a)
            : mix(color * ModulateColor.rgb, tex.rgb, 2.0*tex.a-1.0);
        result.rgb *= alpha;
        result.a = BlendRatio * tex.a * alpha;
        result *= fog;
    }
    if (SoftParticles > 0.5) {
        vec2 screenUV = gl_FragCoord.xy / vec2(textureSize(Sampler3, 0));
        float sceneZ = texture(Sampler3, screenUV).r * 2.0 - 1.0;
        float particleZ = gl_FragCoord.z * 2.0 - 1.0;
        float sceneDepth = ProjMat[3][2] / (sceneZ + ProjMat[2][2]);
        float particleDepth = ProjMat[3][2] / (particleZ + ProjMat[2][2]);
        float fade = smoothstep(0.0, 0.5, max(0.0, sceneDepth - particleDepth));
        if (ParticleMode == 1) result.a *= fade;
        else result *= fade;
    }
    fragColor = result;
}
