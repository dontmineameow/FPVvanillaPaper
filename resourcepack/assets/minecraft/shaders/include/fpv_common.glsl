// FPVvanilla - Route B: Exact 26.3 Vanilla + Hierarchical Blockbench .fpvmc Shader
//
// Display translation carries identity around (4096 + bank*16,4096,4096).
// 32 banks x 3 custom slots = 96 global animations; vanilla slot 0 is bank 0 only.
// Brightness carries payload only: 26.3 DisplayRenderer strips high marker bits.
// Bone + AnimId encoding in payload:
//   skyLight ((UV2.y & 240) / 16):
//     12..15 -> slot = 0 (vanilla), bone = 1..4
//      8..11 -> slot = 1, bone = 1..4
//      4..7  -> slot = 2, bone = 1..4
//      0..3  -> slot = 3, bone = 1..4
//   blockLight ((UV2.x & 240) / 16):
//     15 = rest; 0..14 = custom start phase (100 ms units, 1.5 s wrap).
//     Vanilla swing uses frames 14..9 instead. Custom duration is limited to 1.2 s.

#ifndef FPV_COMMON_GLSL
#define FPV_COMMON_GLSL

const int FPV_NONE       = 0;
const int FPV_LEFT_ARM   = 1;
const int FPV_RIGHT_ARM  = 2;
const int FPV_MAIN_ITEM  = 3;
const int FPV_OFF_ITEM   = 4;

const float FPV_PI = 3.14159265359;
const vec3 FPV_TRANSPORT_ORIGIN = vec3(4096.0);
const float FPV_BANK_STRIDE = 16.0;
const int FPV_BANK_COUNT = 32;

int fpv_transport_bank(vec3 pos) {
    float bank = floor((pos.x - FPV_TRANSPORT_ORIGIN.x + FPV_BANK_STRIDE * 0.5) / FPV_BANK_STRIDE);
    if (bank < 0.0 || bank >= float(FPV_BANK_COUNT)) return -1;
    return int(bank);
}

vec3 fpv_local_position(vec3 pos) {
    return pos - FPV_TRANSPORT_ORIGIN - vec3(float(fpv_transport_bank(pos)) * FPV_BANK_STRIDE, 0.0, 0.0);
}

int fpv_detect_bone(vec3 pos, ivec2 uv2, float maxDist, out int animId) {
    animId = 0;
    int bank = fpv_transport_bank(pos);
    if (bank < 0) return FPV_NONE;
    // Ordinary nearby equipment stays near the camera, NOT the transport origin.
    // Do not accept old untagged geometry even if its light matches a payload.
    if (length(fpv_local_position(pos)) > maxDist) {
        return FPV_NONE;
    }
    if (any(lessThan(uv2, ivec2(0))) || any(greaterThan(uv2, ivec2(240)))
            || any(notEqual(uv2 & ivec2(15), ivec2(0)))) return FPV_NONE;
    int blockLight = (uv2.x & 240) / 16;
    if (blockLight < 0 || blockLight > 15) {
        return FPV_NONE;
    }
    int sky = (uv2.y & 240) / 16;
    int slot = 3 - sky / 4;
    if (slot == 0 && bank != 0) return FPV_NONE;
    animId = slot == 0 ? 0 : bank * 3 + slot;
    return sky % 4 + 1;
}

float fpv_elapsed_seconds(ivec2 uv2, float gameTime) {
    int blockLight = (uv2.x & 240) / 16;
    if (blockLight >= 15) {
        return 0.0;
    }
    // blockLight (0..14) encodes startPhase = floor(worldTick / 2) % 15 sent ONCE on attack start.
    // Client GameTime * 24000.0 interpolates world ticks; phase precision is 100 ms.
    float clientPhase = mod(gameTime * 12000.0, 15.0);
    float elapsedDoubleTicks = mod(clientPhase - float(blockLight) + 15.0, 15.0);
    // Guard against wraparound to ~14.9 if server tick is slightly ahead of client GameTime
    if (elapsedDoubleTicks > 12.0) {
        elapsedDoubleTicks = 0.0;
    }
    return elapsedDoubleTicks * 0.10;
}

float fpv_attack_value(ivec2 uv2, float gameTime) {
    int blockLight = (uv2.x & 240) / 16;
    if (blockLight >= 15 || blockLight < 9) {
        return 0.0;
    }
    float subTick = fract(gameTime * 24000.0);
    return clamp((float(14 - blockLight) + subTick) / 6.0, 0.0, 1.0);
}

mat4 fpv_translate(float x, float y, float z) {
    return mat4(
        1.0, 0.0, 0.0, 0.0,
        0.0, 1.0, 0.0, 0.0,
        0.0, 0.0, 1.0, 0.0,
        x,   y,   z,   1.0
    );
}

mat4 fpv_rot_x(float deg) {
    float r = radians(deg);
    float c = cos(r), s = sin(r);
    return mat4(
        1.0, 0.0, 0.0, 0.0,
        0.0, c,   s,   0.0,
        0.0, -s,  c,   0.0,
        0.0, 0.0, 0.0, 1.0
    );
}

mat4 fpv_rot_y(float deg) {
    float r = radians(deg);
    float c = cos(r), s = sin(r);
    return mat4(
        c,   0.0, -s,  0.0,
        0.0, 1.0, 0.0, 0.0,
        s,   0.0, c,   0.0,
        0.0, 0.0, 0.0, 1.0
    );
}

mat4 fpv_rot_z(float deg) {
    float r = radians(deg);
    float c = cos(r), s = sin(r);
    return mat4(
        c,   s,   0.0, 0.0,
        -s,  c,   0.0, 0.0,
        0.0, 0.0, 1.0, 0.0,
        0.0, 0.0, 0.0, 1.0
    );
}

// Blockbench ZYX Euler rotation matrix (+X rotates -Y forward to -Z)
mat4 fpv_bb_rot(vec3 deg) {
    return fpv_rot_z(deg.z) * fpv_rot_y(deg.y) * fpv_rot_x(deg.x);
}

#include <minecraft:fpv_anims.glsl>

bool fpv_is_outer_hat(vec3 normal, vec2 uv) {
    if (normal.x >  0.5) return uv.x > 0.30;
    if (normal.y >  0.5 || normal.z < -0.5) return uv.x > 0.40;
    if (normal.y < -0.5 || normal.x < -0.5) return uv.x > 0.55;
    return uv.x > 0.65;
}

mat4 fpv_arm_matrix(bool isLeft, float attackValue, float gameTime) {
    float invert = isLeft ? -1.0 : 1.0;

    float sqrtAttack = sqrt(attackValue);
    float xSwing = -0.3 * sin(sqrtAttack * FPV_PI);
    float ySwing =  0.4 * sin(sqrtAttack * FPV_PI * 2.0);
    float zSwing = -0.4 * sin(attackValue * FPV_PI);
    float zSwingRot = sin(attackValue * attackValue * FPV_PI);
    float ySwingRot = sin(sqrtAttack * FPV_PI);
    float breath = sin(gameTime * 280.0) * 0.004;

    return fpv_translate(invert * (xSwing + 0.62), ySwing - 0.62 + breath, zSwing - 0.76)
         * fpv_rot_y(invert * 45.0)
         * fpv_rot_y(invert * ySwingRot * 70.0)
         * fpv_rot_z(invert * zSwingRot * -20.0)
         * fpv_translate(invert * -1.0, 3.6, 3.5)
         * fpv_rot_z(invert * 120.0)
         * fpv_rot_x(200.0)
         * fpv_rot_y(invert * -135.0)
         * fpv_translate(invert * 5.6, 0.0, 0.0)
         * fpv_translate(invert * -5.0 / 16.0, 2.0 / 16.0, 0.0)
         * fpv_rot_z(degrees(invert * 0.1));
}

vec3 fpv_transform_normal(vec3 normal, int bone, int animId, ivec2 uv2, float gameTime) {
    if (bone == FPV_LEFT_ARM || bone == FPV_RIGHT_ARM) {
        if (animId >= 1) {
            mat4 customM;
            float fitScale;
            if (fpv_eval_custom_matrix(animId, bone, fpv_elapsed_seconds(uv2, gameTime), customM, fitScale)) {
                return normalize(mat3(customM) * normal);
            }
        }
        mat4 m = fpv_arm_matrix(bone == FPV_LEFT_ARM, 0.0, 0.0);
        return normalize(mat3(m) * normal);
    }
    return normal;
}

// Reconstruct exact [-1, 1] cube vertex purely from (Normal, UV0) — 100% immune to walking/bobbing Position jitter!
vec3 fpv_cube_norm_from_uv(vec3 normal, vec2 uv0, bool outer) {
    float u = outer ? clamp((uv0.x - 0.5) * 2.0, 0.0, 1.0) : clamp(uv0.x * 2.0, 0.0, 1.0);
    float v = clamp(uv0.y * 4.0, 0.0, 1.0);
    float sideY = 1.0 - clamp((v - 0.5) * 2.0, 0.0, 1.0) * 2.0;
    if (normal.y > 0.5) {
        float lx = 1.0 - clamp((u - 0.25) * 4.0, 0.0, 1.0) * 2.0;
        float lz = 1.0 - clamp(v * 2.0, 0.0, 1.0) * 2.0;
        return vec3(lx, 1.0, lz);
    }
    if (normal.y < -0.5) {
        float lx = 1.0 - clamp((u - 0.50) * 4.0, 0.0, 1.0) * 2.0;
        float lz = 1.0 - clamp(v * 2.0, 0.0, 1.0) * 2.0;
        return vec3(lx, -1.0, lz);
    }
    if (normal.z < -0.5) {
        float lx = 1.0 - clamp((u - 0.25) * 4.0, 0.0, 1.0) * 2.0;
        return vec3(lx, sideY, -1.0);
    }
    if (normal.z > 0.5) {
        float lx = clamp((u - 0.75) * 4.0, 0.0, 1.0) * 2.0 - 1.0;
        return vec3(lx, sideY, 1.0);
    }
    if (normal.x > 0.5) {
        float lz = 1.0 - clamp(u * 4.0, 0.0, 1.0) * 2.0;
        return vec3(1.0, sideY, lz);
    }
    float lz = clamp((u - 0.50) * 4.0, 0.0, 1.0) * 2.0 - 1.0;
    return vec3(-1.0, sideY, lz);
}

vec3 fpv_transform_to_camera(vec3 localPos, vec3 normal, int bone, int animId, vec2 uv0, ivec2 uv2, float gameTime) {
    localPos = fpv_local_position(localPos);
    float timeSec = fpv_elapsed_seconds(uv2, gameTime);

    if (bone == FPV_LEFT_ARM || bone == FPV_RIGHT_ARM) {
        bool isLeft = (bone == FPV_LEFT_ARM);
        bool outer = fpv_is_outer_hat(normal, uv0);
        vec3 norm = fpv_cube_norm_from_uv(normal, uv0, outer);
        float grow = outer ? 0.25 : 0.0;

        if (animId >= 1) {
            mat4 customM;
            float fitScale;
            if (fpv_eval_custom_matrix(animId, bone, timeSec, customM, fitScale)) {
                // Blockbench rig arm mesh: [4,-18,-6]..[8,-6,-2] (right) or [-8,-18,-6]..[-4,-6,-2] (left)
                vec3 armCenterPx = vec3(isLeft ? -6.0 : 6.0, -12.0, -4.0);
                vec3 armHalfPx   = vec3(2.0 + grow, 6.0 + grow, 2.0 + grow);
                vec3 armWorldBlocks = (armCenterPx + norm * armHalfPx) / 16.0;
                return (customM * vec4(armWorldBlocks, 1.0)).xyz;
            }
        }

        vec3 armCenterPx = vec3(isLeft ? 1.0 : -1.0, 4.0, 0.0);
        vec3 armHalfPx   = vec3(2.0 + grow, 6.0 + grow, 2.0 + grow);
        vec3 armBlockPos = ((armCenterPx + norm * armHalfPx) / 16.0) * 0.80;
        mat4 m = fpv_arm_matrix(isLeft, fpv_attack_value(uv2, gameTime), gameTime);
        return (m * vec4(armBlockPos, 1.0)).xyz;
    }

    if (bone == FPV_MAIN_ITEM || bone == FPV_OFF_ITEM) {
        vec3 p = localPos / 0.5;
        if (animId >= 1) {
            mat4 customM;
            float fitScale;
            if (fpv_eval_custom_matrix(animId, bone, timeSec, customM, fitScale)) {
                // Custom main-item Display cancels mount-to-eye height and vanilla's Y-PI rotation.
                // p is centered model geometry: undo fit_scale only, then apply the BB pivot matrix.
                return (customM * vec4(p / max(fitScale, 0.01), 1.0)).xyz;
            }
        }

        float invert = (bone == FPV_OFF_ITEM) ? -1.0 : 1.0;
        float attackValue = fpv_attack_value(uv2, gameTime);
        float sqrtAttack = sqrt(attackValue);
        float xSwing = -0.4 * sin(sqrtAttack * FPV_PI);
        float ySwing =  0.2 * sin(sqrtAttack * FPV_PI * 2.0);
        float zSwing = -0.2 * sin(attackValue * FPV_PI);
        float breath = sin(gameTime * 280.0) * 0.004;
        return p * 0.55 + vec3(invert * (0.58 + xSwing), -0.58 + ySwing + breath, -0.68 + zSwing);
    }
    return localPos;
}

mat4 fpv_hand_proj(mat4 worldProj) {
    mat4 p = worldProj;
    float f70 = 1.0 / tan(radians(70.0) * 0.5);
    float s = f70 / worldProj[1][1];
    p[0][0] *= s;
    p[1][1] = f70;
    return p;
}

vec4 fpv_apply_depth_remap(vec4 clipPos) {
    vec4 nearClip = ProjMat * vec4(0.0, 0.0, -0.06, 1.0);
    float nearNdc = nearClip.z / nearClip.w;
    float realNdc = clipPos.z / clipPos.w;
    float ndcZ = mix(nearNdc, realNdc, 0.15);
    return vec4(clipPos.xy, ndcZ * clipPos.w, clipPos.w);
}

vec2 fpv_remap_arm_uv(vec2 uv, vec3 normal, bool isLeftArm) {
    bool isOuterLayer = fpv_is_outer_hat(normal, uv);
    float u = isOuterLayer ? clamp((uv.x - 0.5) * 2.0, 0.0, 1.0) : clamp(uv.x * 2.0, 0.0, 1.0);
    float v = clamp(uv.y * 4.0, 0.0, 1.0);

    vec2 base;
    if (isLeftArm) {
        base = isOuterLayer ? vec2(48.0, 48.0) : vec2(32.0, 48.0);
    } else {
        base = isOuterLayer ? vec2(40.0, 32.0) : vec2(40.0, 16.0);
    }

    vec2 px;
    if (v < 0.5) {
        px.x = 4.0 + clamp((u - 0.25) * 2.0, 0.0, 1.0) * 8.0;
        px.y = (v * 2.0) * 4.0;
    } else {
        px.x = u * 16.0;
        px.y = 4.0 + ((v - 0.5) * 2.0) * 12.0;
    }
    return (base + px) / 64.0;
}

#endif
