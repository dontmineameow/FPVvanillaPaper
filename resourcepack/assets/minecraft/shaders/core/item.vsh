#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:fpv_common.glsl>
#include <minecraft:fpv_vertices.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
#ifdef GLINT_SPECIAL
layout(location = 5) in vec2 UV3;
#endif
layout(location = 6) in vec3 Normal;

#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif
layout(location = 2) out vec4 vertexColor;
#ifndef OIT_ALPHA_ONLY
layout(location = 3) out vec4 lightMapColor;
layout(location = 4) out vec4 overlayColor;
#endif

layout(location = 5) out vec2 texCoord0;
#ifdef GLINT
layout(location = 6) out vec2 texCoordGlint;
#endif

void main() {
    int animId = 0;
    int bone = fpv_detect_bone(Position, UV2, 2.5, animId);
    if (bone != FPV_MAIN_ITEM && bone != FPV_OFF_ITEM) {
        bone = FPV_NONE;
    }
    ivec2 finalUV2 = UV2;
    vec2 finalUV = UV0;
    vec3 fpvFogPos = vec3(0.0);

    if (bone != FPV_NONE) {
        vec3 camPos;
        if (bone == FPV_MAIN_ITEM && animId >= 1) {
            // Custom geometry comes from sprite records, NEVER from camera-relative Position.
            vec3 localVertex;
            mat4 customM;
            float fitScale;
            if (fpv_read_vertex(Sampler0, UV0, localVertex, finalUV)
                    && fpv_eval_custom_matrix(animId, bone, fpv_elapsed_seconds(UV2, GameTime), customM, fitScale)) {
                camPos = (customM * vec4(localVertex / max(fitScale, 0.01), 1.0)).xyz;
            } else {
                // Mixed/old packs lack records. Clip instead of reintroducing the jitter path.
                camPos = vec3(0.0, 0.0, 1.0);
            }
        } else {
            camPos = fpv_transform_to_camera(Position, Normal, bone, animId, UV0, UV2, GameTime);
        }
        fpvFogPos = camPos;
        gl_Position = fpv_apply_depth_remap(fpv_hand_proj(ProjMat) * vec4(camPos, 1.0));
        finalUV2 = ivec2(0, 240);
    } else {
        gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    }

    #ifndef OIT_ALPHA_ONLY
    vec3 fogPos = bone != FPV_NONE ? fpvFogPos : Position;
    sphericalVertexDistance = fog_spherical_distance(fogPos);
    cylindricalVertexDistance = fog_cylindrical_distance(fogPos);
    #endif
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color);
    #ifndef OIT_ALPHA_ONLY
    lightMapColor = sample_lightmap(Sampler2, finalUV2);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    #endif

    texCoord0 = finalUV;
    #ifdef GLINT
    #ifdef GLINT_SPECIAL
    texCoordGlint = (TextureMat * vec4(UV3, 0.0, 1.0)).xy;
    #else
    texCoordGlint = (TextureMat * vec4(finalUV, 0.0, 1.0)).xy;
    #endif
    #endif
}
