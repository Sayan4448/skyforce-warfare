#version 150

// Bends the already rendered scene around up to 4 screen points (gravitational lens + hot-air shimmer).
// LensN = (centre u, centre v, shadow radius as a fraction of the screen height, strength); radius 0 = unused.
uniform sampler2D Sampler0;
uniform vec4 Lens0;
uniform vec4 Lens1;
uniform vec4 Lens2;
uniform vec4 Lens3;
uniform float Aspect;
uniform float Time;

in vec2 texCoord;
out vec4 fragColor;

vec2 bend(vec2 uv, vec4 l) {
    if (l.z <= 0.0) return vec2(0.0);
    vec2 d = (uv - l.xy) * vec2(Aspect, 1.0);
    float len = length(d);
    float r = len / l.z;
    if (r >= 5.0 || len < 1.0e-5) return vec2(0.0);
    float fall = 1.0 - smoothstep(1.0, 5.0, r);
    fall *= fall;
    float pull = l.w * fall / max(r, 0.6);
    float haze = 0.05 * l.w * fall * sin(r * 7.0 - Time * 0.25 + atan(d.y, d.x) * 3.0);
    // light is bent toward the mass: what shows here comes from nearer the centre
    return -(d / len) * (pull + haze) * l.z / vec2(Aspect, 1.0);
}

void main() {
    vec2 uv = texCoord + bend(texCoord, Lens0) + bend(texCoord, Lens1) + bend(texCoord, Lens2) + bend(texCoord, Lens3);
    fragColor = vec4(texture(Sampler0, clamp(uv, 0.001, 0.999)).rgb, 1.0);
}
