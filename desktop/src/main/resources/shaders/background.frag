#version 330 core
in vec2 vUv;
uniform float uTime;
uniform vec2 uCenter;
uniform float uPx;
uniform vec2 uSize;
out vec4 fragColor;

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

void main() {
    vec2 px = (vUv - 0.5) * uSize;
    vec2 world = uCenter + vec2(px.x, -px.y) / uPx;
    // Deep blue gradient with a slow nebula drift.
    vec3 col = mix(vec3(0.006, 0.010, 0.030), vec3(0.020, 0.030, 0.075), vUv.y);
    float n = sin(world.x * 0.07 + uTime * 0.05) * sin(world.y * 0.09 - uTime * 0.04);
    col += vec3(0.010, 0.006, 0.030) * (0.5 + 0.5 * n);
    // Breadboard grid: dots on every grid point, faint lines every 4.
    vec2 g = fract(world + 0.5) - 0.5;
    float dotMask = 1.0 - smoothstep(0.035, 0.035 + 1.5 / uPx, length(g));
    float pulse = 0.65 + 0.35 * sin(uTime * 0.8 + hash(floor(world + 0.5)) * 6.283);
    col += vec3(0.06, 0.11, 0.24) * dotMask * pulse * clamp(uPx / 24.0, 0.3, 1.0);
    vec2 g4 = abs(fract(world / 4.0 + 0.5) - 0.5) * 4.0;
    float line = 1.0 - smoothstep(0.0, 1.2 / uPx, min(g4.x, g4.y));
    col += vec3(0.006, 0.014, 0.035) * line;
    fragColor = vec4(col, 1.0);
}
