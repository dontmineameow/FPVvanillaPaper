#version 330
#extension GL_ARB_separate_shader_objects : require

#if defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING)
#include <minecraft:light.glsl>
#endif
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:fpv_common.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler1;
#endif

#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;

#ifdef PER_FACE_LIGHTING
layout(location = 2) out vec4 vertexPerFaceColorBack;
layout(location = 3) out vec4 vertexPerFaceColorFront;
#else
layout(location = 2) out vec4 vertexColor;
#endif

#ifndef EMISSIVE
layout(location = 4) out vec4 lightMapColor;
#endif

#ifndef NO_OVERLAY
layout(location = 5) out vec4 overlayColor;
#endif

layout(location = 6) out vec2 texCoord0;
#ifdef GLINT
layout(location = 7) out vec2 texCoordGlint;
#endif

void main() {
    int animId = 0;
    // A standing-to-swimming transition changes camera eye height by 1.22 blocks.
    // The old 0.50 gate could reject individual head vertices and tear a single quad.
    // Retain the bounded proximity, brightness, bone and UV guards.
    int bone = fpv_detect_bone(Position, UV2, 2.5, animId);
    if ((bone != FPV_LEFT_ARM && bone != FPV_RIGHT_ARM) || UV0.y > 0.251) {
        bone = FPV_NONE;
    }
    vec2 finalUV = UV0;
    ivec2 finalUV2 = UV2;
    vec3 finalNormal = Normal;

    if (bone != FPV_NONE) {
        vec3 camPos = fpv_transform_to_camera(Position, Normal, bone, animId, UV0, UV2, GameTime);
        gl_Position = fpv_apply_depth_remap(fpv_hand_proj(ProjMat) * vec4(camPos, 1.0));
        finalNormal = fpv_transform_normal(Normal, bone, animId, UV2, GameTime);
        if (bone == FPV_LEFT_ARM || bone == FPV_RIGHT_ARM) {
            finalUV = fpv_remap_arm_uv(UV0, Normal, bone == FPV_LEFT_ARM);
        }
        finalUV2 = ivec2(0, 240);
    } else {
        gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    }

    vec3 fogPos = bone != FPV_NONE ? fpv_local_position(Position) : Position;
    sphericalVertexDistance = fog_spherical_distance(fogPos);
    cylindricalVertexDistance = fog_cylindrical_distance(fogPos);

#ifdef PER_FACE_LIGHTING
    vec2 light = minecraft_compute_light(Light0_Direction, Light1_Direction, finalNormal);
    vertexPerFaceColorBack = minecraft_mix_light_separate(-light, Color);
    vertexPerFaceColorFront = minecraft_mix_light_separate(light, Color);
#elif defined(NO_CARDINAL_LIGHTING)
    vertexColor = Color;
#else
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, finalNormal, Color);
#endif

#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
    lightMapColor = sample_lightmap(Sampler2, finalUV2);
#endif

#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
    overlayColor = texelFetch(Sampler1, UV1, 0);
#endif

    texCoord0 = finalUV;

#ifdef APPLY_TEXTURE_MATRIX
    texCoord0 = (TextureMat * vec4(finalUV, 0.0, 1.0)).xy;
#endif

#ifdef GLINT
    texCoordGlint = (TextureMat * vec4(finalUV, 0.0, 1.0)).xy;
#endif
}
