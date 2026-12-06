#version 330 core
in vec2 vLocal;
in vec2 vA;
in vec2 vB;
flat in vec4 vColor;
flat in vec4 vParams;

uniform float uPx;

out vec4 fragColor;

void main() {
    vec2 pa = vLocal - vA;
    vec2 ba = vB - vA;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-9), 0.0, 1.0);
    float d = length(pa - ba * h);
    float r = vParams.x;
    float aa = 1.0 / uPx;
    float core = 1.0 - smoothstep(r - aa, r + aa, d);
    float glow = vParams.y > 0.0 ? exp(-pow(max(d - r, 0.0) / vParams.y, 2.0)) * vParams.z : 0.0;
    float k = max(core, glow);
    if (k < 0.002) discard;
    // Hot white-ish center on the core so bright strokes read as light sources.
    vec3 c = vColor.rgb * (core + glow) + vec3(core * max(0.0, max(vColor.r, max(vColor.g, vColor.b)) - 1.0) * 0.35);
    fragColor = vec4(c, vColor.a * clamp(k, 0.0, 1.0));
}
