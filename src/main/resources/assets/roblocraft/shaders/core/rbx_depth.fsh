#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

in vec2 uv;
out vec4 fragColor;

// Carries the depth of the Roblox things into the main depth buffer: Sampler0 is the opaque depth after they were drawn, Sampler1 the opaque depth before.
void main() {
    float drawn = texture(Sampler0, uv).r;
    float before = texture(Sampler1, uv).r;
    if (drawn >= before) discard;
    gl_FragDepth = drawn;
    fragColor = vec4(0.0);
}
