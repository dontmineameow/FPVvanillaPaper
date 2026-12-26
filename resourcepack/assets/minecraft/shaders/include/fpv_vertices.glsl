// Generated face sprites: header (70,80,86+corner), then xyz Q16 and UV deltas Q8.
#ifndef FPV_VERTICES_GLSL
#define FPV_VERTICES_GLSL

float fpv_vertex_number(sampler2D atlas, ivec2 pixel, float scale) {
    ivec3 bytes = ivec3(round(texelFetch(atlas, pixel, 0).rgb * 255.0));
    int value = (bytes.r << 16) | (bytes.g << 8) | bytes.b;
    return float(value - 8388608) / scale;
}

bool fpv_read_vertex(sampler2D atlas, vec2 uv, out vec3 localVertex, out vec2 originalUv) {
    localVertex = vec3(0.0);
    originalUv = uv;
    ivec2 size = textureSize(atlas, 0);
    ivec2 pixel = ivec2(floor(uv * vec2(size)));
    if (any(lessThan(pixel, ivec2(0))) || any(greaterThanEqual(pixel, size))) return false;
    ivec4 header = ivec4(round(texelFetch(atlas, pixel, 0) * 255.0));
    if (header.r != 70 || header.g != 80 || header.b < 86 || header.b > 89 || header.a != 255) return false;
    int corner = header.b - 86;
    int stepX = corner < 2 ? 1 : -1;
    ivec2 end = pixel + ivec2(stepX * 5, 0);
    if (end.x < 0 || end.x >= size.x) return false;
    localVertex = vec3(
        fpv_vertex_number(atlas, pixel + ivec2(stepX, 0), 65536.0),
        fpv_vertex_number(atlas, pixel + ivec2(stepX * 2, 0), 65536.0),
        fpv_vertex_number(atlas, pixel + ivec2(stepX * 3, 0), 65536.0));
    vec2 delta = vec2(
        fpv_vertex_number(atlas, pixel + ivec2(stepX * 4, 0), 256.0),
        fpv_vertex_number(atlas, pixel + ivec2(stepX * 5, 0), 256.0));
    originalUv = (vec2(pixel) + vec2(0.5) + delta) / vec2(size);
    return true;
}
#endif
