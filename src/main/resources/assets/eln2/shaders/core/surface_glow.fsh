#version 150

uniform sampler2D DepthSampler;
uniform mat4 InverseViewProjectionMatrix;
uniform vec3 GlowColor;
uniform float CoreRadius;
uniform float CoreStrength;
uniform float HaloRadius;
uniform float HaloStrength;

in vec2 offsetFromCenter;
flat in vec3 surfaceCenter;
flat in float coreVisibility;

out vec4 fragColor;

const float FALLOFF_EXPONENT = 2.4;

float falloff(float distanceFraction) {
    return pow(max(1.0 - distanceFraction, 0.0), FALLOFF_EXPONENT);
}

vec3 scenePosition() {
    vec2 uv = gl_FragCoord.xy / vec2(textureSize(DepthSampler, 0));
    float depth = texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r;
    vec4 position = InverseViewProjectionMatrix * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);

    return position.xyz / position.w;
}

void main() {
    float halo = falloff(distance(scenePosition(), surfaceCenter) / HaloRadius);
    float core = falloff(length(offsetFromCenter) / CoreRadius) * coreVisibility;

    vec3 color = GlowColor * HaloStrength * halo + mix(GlowColor, vec3(1.0), core) * CoreStrength * core;

    fragColor = vec4(color, max(max(color.r, color.g), color.b));
}
