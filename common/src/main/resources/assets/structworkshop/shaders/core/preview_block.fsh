#version 150

// 不读光照图：顶点色里已有 AO 和面明暗，预览一律全亮
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float ClipY;
uniform float AlphaCutout;

in vec4 vertexColor;
in vec2 texCoord0;
in float modelY;

out vec4 fragColor;

void main() {
    if (modelY > ClipY) {
        discard;
    }
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    if (color.a < AlphaCutout) {
        discard;
    }
    fragColor = color;
}
