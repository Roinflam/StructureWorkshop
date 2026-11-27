#version 150

uniform vec4 ColorModulator;
uniform float ClipY;
uniform float AlphaCutout;

in vec4 vertexColor;
in float modelY;

out vec4 fragColor;

void main() {
    if (modelY > ClipY) {
        discard;
    }
    vec4 color = vertexColor * ColorModulator;
    if (color.a < AlphaCutout) {
        discard;
    }
    fragColor = color;
}
