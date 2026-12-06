#version 330 core
in vec2 vUv;
uniform sampler2D uSrc;
uniform vec2 uTexel;
uniform float uThreshold;
out vec4 fragColor;

vec3 tap(vec2 o) { return texture(uSrc, vUv + o * uTexel).rgb; }

void main() {
    // 13-tap downsample (Call of Duty: AW style) keeps bloom stable while things move.
    vec3 a = tap(vec2(-2, 2)), b = tap(vec2(0, 2)), c = tap(vec2(2, 2));
    vec3 d = tap(vec2(-2, 0)), e = tap(vec2(0, 0)), f = tap(vec2(2, 0));
    vec3 g = tap(vec2(-2, -2)), h = tap(vec2(0, -2)), i = tap(vec2(2, -2));
    vec3 j = tap(vec2(-1, 1)), k = tap(vec2(1, 1)), l = tap(vec2(-1, -1)), m = tap(vec2(1, -1));
    vec3 col = e * 0.125 + (a + c + g + i) * 0.03125 + (b + d + f + h) * 0.0625 + (j + k + l + m) * 0.125;
    if (uThreshold > 0.0) {
        float br = max(col.r, max(col.g, col.b));
        col *= smoothstep(0.35, 1.2, br);
    }
    fragColor = vec4(min(col, vec3(64.0)), 1.0);
}
