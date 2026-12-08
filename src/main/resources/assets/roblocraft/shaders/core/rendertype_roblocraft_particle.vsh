#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float ZOffset;
out vec2 texCoord;
out vec2 stripCoord;
out float viewDepth;

void main() {
    vec4 srl = vec4(float(UV1.x), float(UV1.y), float(UV2.x), float(UV2.y));
    srl *= vec4(1.0/256.0, 1.0/256.0, 2.0 * 3.1415926 / 32767.0, 1.0/32767.0);
    srl.xy += 127.0;
    float cr = cos(srl.z);
    float sr = sin(srl.z);
    vec4 rs = vec4(cr * srl.x, -sr * srl.x, sr * srl.y, cr * srl.y);
    vec2 disp = UV0 * 2.0 - 1.0;
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    view.x += dot(disp, rs.xy);
    view.y += dot(disp, rs.zw);
    vec4 clip = ProjMat * view;
    vec4 shifted = view;
    shifted.z += ZOffset;
    vec4 clip2 = ProjMat * shifted;
    gl_Position = vec4(clip.xy, clip2.z * clip.w / clip2.w, clip.w);
    texCoord = vec2(UV0.x, 1.0 - UV0.y);
    float cline = floor(Color.r * 255.0 + 0.5) + floor(Color.g * 255.0 + 0.5) * 256.0;
    stripCoord = vec2(1.0 - clamp(srl.w, 0.0, 1.0), cline / 32767.0);
    viewDepth = clip.w;
}
