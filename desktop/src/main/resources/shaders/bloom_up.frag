#version 330 core
in vec2 vUv;
uniform sampler2D uSrc;
uniform vec2 uTexel;
out vec4 fragColor;

void main() {
    vec3 s = vec3(0.0);
    s += texture(uSrc, vUv + vec2(-1, 1) * uTexel).rgb;
    s += texture(uSrc, vUv + vec2(0, 1) * uTexel).rgb * 2.0;
    s += texture(uSrc, vUv + vec2(1, 1) * uTexel).rgb;
    s += texture(uSrc, vUv + vec2(-1, 0) * uTexel).rgb * 2.0;
    s += texture(uSrc, vUv).rgb * 4.0;
    s += texture(uSrc, vUv + vec2(1, 0) * uTexel).rgb * 2.0;
    s += texture(uSrc, vUv + vec2(-1, -1) * uTexel).rgb;
    s += texture(uSrc, vUv + vec2(0, -1) * uTexel).rgb * 2.0;
    s += texture(uSrc, vUv + vec2(1, -1) * uTexel).rgb;
    fragColor = vec4(s / 16.0, 1.0);
}
