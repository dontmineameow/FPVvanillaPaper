package com.fpv.animation;

import com.fpv.api.BoneTransform;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Computes procedural idle breathing, walk bobbing, and camera-turn inertia offsets.
 */
public final class ProceduralMotion {

    private float lastYaw;
    private float lastPitch;
    private float swayYaw;
    private float swayPitch;
    private float walkPhase;
    private float breathPhase;
    private boolean initialized = false;

    public BoneTransform update(float currentYaw, float currentPitch, float horizontalSpeed, float deltaSeconds) {
        if (!initialized) {
            lastYaw = currentYaw;
            lastPitch = currentPitch;
            initialized = true;
        }

        float dYaw = wrapDegrees(currentYaw - lastYaw);
        float dPitch = currentPitch - lastPitch;
        lastYaw = currentYaw;
        lastPitch = currentPitch;

        // Damped spring-like camera sway
        float damping = Math.max(0f, 1f - 10f * deltaSeconds);
        swayYaw = clamp(swayYaw * damping - dYaw * 0.0025f, -0.06f, 0.06f);
        swayPitch = clamp(swayPitch * damping + dPitch * 0.0025f, -0.06f, 0.06f);

        // Breathing
        breathPhase += deltaSeconds * 2.2f;
        float breathY = (float) Math.sin(breathPhase) * 0.005f;

        // Walk bobbing
        float speedFactor = clamp(horizontalSpeed / 0.22f, 0f, 1.5f);
        walkPhase += deltaSeconds * (6.5f + speedFactor * 4.0f);
        float bobX = (float) Math.cos(walkPhase * 0.5f) * 0.015f * speedFactor;
        float bobY = (float) Math.abs(Math.sin(walkPhase)) * -0.02f * speedFactor;

        Vector3f offsetTrans = new Vector3f(swayYaw + bobX, swayPitch + breathY + bobY, 0f);
        Quaternionf offsetRot = new Quaternionf().rotateYXZ(swayYaw * 1.5f, swayPitch * 1.5f, 0f);
        return new BoneTransform(offsetTrans, offsetRot, new Vector3f(1f, 1f, 1f));
    }

    private static float wrapDegrees(float deg) {
        float wrapped = deg % 360f;
        if (wrapped >= 180f) wrapped -= 360f;
        if (wrapped < -180f) wrapped += 360f;
        return wrapped;
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
