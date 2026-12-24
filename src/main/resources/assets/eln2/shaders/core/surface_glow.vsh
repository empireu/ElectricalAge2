#version 150

in vec3 Position;

uniform sampler2D DepthSampler;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 InverseViewProjectionMatrix;
uniform vec3 Center;
uniform float CoreRadius;
uniform float HaloRadius;

out vec2 offsetFromCenter;
flat out vec3 surfaceCenter;
flat out float coreVisibility;

const int VISIBILITY_SAMPLE_COUNT = 16;
const float GOLDEN_ANGLE = 2.39996323;
const float VISIBLE_FRACTION = 0.25;
const float MAXIMUM_SURFACE_OFFSET = 0.5;
const float QUAD_MARGIN = 1.1;

vec4 clipPosition(vec3 position) {
    return ProjMat * ModelViewMat * vec4(position, 1.0);
}

float sceneDistance(vec3 position) {
    vec4 clip = clipPosition(position);
    vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
    float depth = textureLod(DepthSampler, uv, 0.0).r;
    vec4 scenePosition = InverseViewProjectionMatrix * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);

    return length(scenePosition.xyz / scenePosition.w);
}

float computeCoreVisibility(vec3 right, vec3 up) {
    float visibleCount = 0.0;

    for (int sampleIndex = 0; sampleIndex < VISIBILITY_SAMPLE_COUNT; sampleIndex++) {
        float radius = CoreRadius * sqrt((float(sampleIndex) + 0.5) / float(VISIBILITY_SAMPLE_COUNT));
        float angle = float(sampleIndex) * GOLDEN_ANGLE;
        vec3 samplePosition = surfaceCenter + (right * cos(angle) + up * sin(angle)) * radius;

        if (sceneDistance(samplePosition) >= length(samplePosition) - CoreRadius) {
            visibleCount += 1.0;
        }
    }

    return smoothstep(0.0, VISIBLE_FRACTION, visibleCount / float(VISIBILITY_SAMPLE_COUNT));
}

void main() {
    float centerDistance = length(Center);

    offsetFromCenter = vec2(0.0);
    surfaceCenter = Center;
    coreVisibility = 0.0;

    if (clipPosition(Center).w <= 0.0 || centerDistance < 1.0e-4) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }

    vec3 direction = Center / centerDistance;
    vec3 right = normalize(cross(direction, vec3(0.0, 1.0, 0.0)));
    vec3 up = cross(right, direction);
    float surfaceDistance = sceneDistance(Center);

    if (abs(surfaceDistance - centerDistance) < MAXIMUM_SURFACE_OFFSET) {
        surfaceCenter = direction * surfaceDistance;
    }

    coreVisibility = computeCoreVisibility(right, up);
    offsetFromCenter = Position.xy * max(CoreRadius, HaloRadius) * QUAD_MARGIN;
    gl_Position = clipPosition(surfaceCenter + right * offsetFromCenter.x + up * offsetFromCenter.y);
}
