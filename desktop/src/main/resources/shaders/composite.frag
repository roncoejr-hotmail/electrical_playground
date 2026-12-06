#version 330 core
in vec2 vUv;
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform sampler2D uHeat;
uniform float uTime;
uniform float uBloomStrength;
uniform float uFlash;
uniform vec2 uSize;
out vec4 fragColor;

vec3 aces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }

void main() {
    // Heat shimmer: hot parts write into uHeat; rising wobble above them.
    float heat = texture(uHeat, vUv).r;
    vec2 wob = vec2(sin(vUv.y * 90.0 - uTime * 7.0 + vUv.x * 13.0), cos(vUv.x * 70.0 + uTime * 5.0)) * heat * 0.006;
    vec2 uv = vUv + wob;
    // Subtle chromatic fringe toward the edges.
    vec2 c = uv - 0.5;
    float edge = dot(c, c);
    vec3 scene;
    scene.r = texture(uScene, uv + c * edge * 0.012).r;
    scene.g = texture(uScene, uv).g;
    scene.b = texture(uScene, uv - c * edge * 0.012).b;
    vec3 bloom = texture(uBloom, uv).rgb;
    vec3 col = scene + bloom * uBloomStrength;
    col += vec3(1.0, 0.85, 0.6) * uFlash;
    col = aces(col * 1.05);
    col *= 1.0 - edge * 0.9;
    col += (hash(vUv * uSize + uTime) - 0.5) * 0.015;
    fragColor = vec4(pow(col, vec3(1.0 / 2.2)), 1.0);
}
