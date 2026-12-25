#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 FieldClip;
out vec3 localPosition;
out vec2 spriteUV;
out float spriteAlpha;

void main() {
    localPosition = Position;
    spriteUV = UV0;
    spriteAlpha = Color.a;
    gl_Position = FieldClip * vec4(Position, 1.0);
}
