#version 150

const int CAPACITY = 2048;
const float TIME_PERIOD = 1024.0;
const float HALF_HEIGHT = 4.0;
const float FADE_EXPONENT = 1.2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform sampler2D Sampler0;
uniform ivec4 u_trace;
uniform vec4 u_canvas;
uniform vec2 u_clock;
uniform vec2 u_width;

out vec2 v_position;
out vec2 v_line;
flat out float v_length;
out float v_light;

vec4 fetchPoint(int index) {
    return texelFetch(Sampler0, ivec2((u_trace.x + index) % CAPACITY, u_trace.z), 0);
}

vec2 catmullRom(vec2 p0, vec2 p1, vec2 p2, vec2 p3, float t) {
    float t2 = t * t;
    float t3 = t2 * t;

    return 0.5 * (2.0 * p1 + (p2 - p0) * t + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2 + (3.0 * p1 - p0 - 3.0 * p2 + p3) * t3);
}

float ageOf(vec4 point) {
    float age = u_clock.x - point.z;

    return age < -0.5 * TIME_PERIOD ? age + TIME_PERIOD : age;
}

void main() {
    int corner = gl_VertexID % 6;
    int piece = gl_VertexID / 6;
    int segment = piece / u_trace.w;
    int piecesBefore = piece % u_trace.w;

    vec4 start = fetchPoint(segment);
    vec4 end = fetchPoint(segment + 1);

    if (end.w < 0.5) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        v_position = vec2(-1.0);
        v_line = vec2(0.0);
        v_length = 0.0;
        v_light = 0.0;

        return;
    }

    vec4 before = segment > 0 && start.w > 0.5 ? fetchPoint(segment - 1) : start;
    vec4 after = end;

    if (segment + 2 < u_trace.y) {
        vec4 next = fetchPoint(segment + 2);

        if (next.w > 0.5) {
            after = next;
        }
    }

    float firstProgress = float(piecesBefore) / float(u_trace.w);
    float lastProgress = float(piecesBefore + 1) / float(u_trace.w);
    vec2 first = catmullRom(before.xy, start.xy, end.xy, after.xy, firstProgress);
    vec2 last = catmullRom(before.xy, start.xy, end.xy, after.xy, lastProgress);
    float lineLength = distance(first, last);
    vec2 along = lineLength > 1e-6 ? (last - first) / lineLength : vec2(1.0, 0.0);
    vec2 across = vec2(-along.y, along.x);

    bool isLast = corner == 1 || corner == 2 || corner == 4;
    float side = corner == 2 || corner == 4 || corner == 5 ? 1.0 : -1.0;

    v_length = lineLength;
    v_line = vec2(isLast ? lineLength + u_width.y : -u_width.y, side * u_width.y);

    vec2 position = first + along * v_line.x + across * v_line.y;
    float age = mix(ageOf(start), ageOf(end), isLast ? lastProgress : firstProgress);

    v_position = vec2(position.x, position.y + HALF_HEIGHT);
    v_light = pow(clamp(1.0 - age / u_clock.y, 0.0, 1.0), FADE_EXPONENT);

    gl_Position = ProjMat * ModelViewMat * vec4(u_canvas.xy + v_position * u_canvas.zw, 0.0, 1.0);
}
