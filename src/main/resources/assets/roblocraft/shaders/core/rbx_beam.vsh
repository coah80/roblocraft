#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec3 surface;
out vec4 tint;
out vec3 params;
out vec3 viewVector;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    float q = float(UV1.x) / 32767.0;
    surface = vec3(UV0 * q, q);
    tint = Color;
    params = vec3(float(UV1.y) / 32767.0, float(UV2.y) / 32767.0, float(UV2.x) / 256.0);
    viewVector = -Position;
}
