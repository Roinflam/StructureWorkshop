#version 150

// 简化体素：只有位置和颜色，面明暗已经乘进顶点色
in vec3 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out float modelY;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    modelY = Position.y;
}
