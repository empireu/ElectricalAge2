#version 150

const vec3 COLOR = vec3(0.43, 1.0, 0.55);
const float HALO_BRIGHTNESS = 0.4;
const vec2 SCREEN_SIZE = vec2(10.0, 8.0);

uniform vec2 u_width;
uniform float u_strength;

in vec2 v_position;
in vec2 v_line;
flat in float v_length;
in float v_light;

out vec4 fragColor;

void main() {
    if (any(lessThan(v_position, vec2(0.0))) || any(greaterThan(v_position, SCREEN_SIZE))) {
        discard;
    }

    float distance = length(vec2(v_line.x - clamp(v_line.x, 0.0, v_length), v_line.y));
    float core = 1.0 - smoothstep(0.6 * u_width.x, 1.2 * u_width.x, distance);
    float halo = max(0.0, 1.0 - distance / u_width.y);
    float light = max(core, HALO_BRIGHTNESS * halo * halo) * v_light * u_strength;

    if (light < 0.004) {
        discard;
    }

    fragColor = vec4(COLOR * light, 0.0);
}
