#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 FrameToWorld;
uniform mat3 ModelToFrame;
out vec3 observer;
out vec2 uv;
out vec3 framePosition;
out vec3 worldOffset;
out vec4 material;
flat out vec3 worldNormal;

void main() {
    uv = UV0;
    material = Color;
    framePosition = ModelToFrame * Position;
    worldOffset = FrameToWorld * framePosition;
    worldNormal = FrameToWorld * ModelToFrame * Normal;
    observer = FrameToWorld * ModelToFrame * machineObserver(ModelViewMat, ProjMat, Position);
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
