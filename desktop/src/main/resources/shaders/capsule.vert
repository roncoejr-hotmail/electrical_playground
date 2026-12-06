#version 330 core
layout(location = 0) in vec2 aCorner;
layout(location = 1) in vec4 aSeg;
layout(location = 2) in vec4 aColor;
layout(location = 3) in vec4 aParams;

uniform vec4 uView;
uniform float uPx;

out vec2 vLocal;
out vec2 vA;
out vec2 vB;
flat out vec4 vColor;
flat out vec4 vParams;

void main() {
    vec2 a = aSeg.xy;
    vec2 b = aSeg.zw;
    float extent = aParams.x + aParams.y * 3.0 + 1.5 / uPx;
    vec2 d = b - a;
    float len = length(d);
    vec2 dir = len > 1e-6 ? d / len : vec2(1.0, 0.0);
    vec2 nrm = vec2(-dir.y, dir.x);
    vec2 mid = (a + b) * 0.5;
    vec2 p = mid + dir * aCorner.x * (len * 0.5 + extent) + nrm * aCorner.y * extent;
    vLocal = p;
    vA = a;
    vB = b;
    vColor = aColor;
    vParams = aParams;
    gl_Position = vec4((p - uView.xy) * uView.zw, 0.0, 1.0);
}
