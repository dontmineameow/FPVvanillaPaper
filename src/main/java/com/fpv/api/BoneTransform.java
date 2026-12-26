package com.fpv.api;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Immutable 3D transform for a single FPV bone (translation, rotation, scale).
 */
public record BoneTransform(
        Vector3f translation,
        Quaternionf rotation,
        Vector3f scale
) {
    public static final BoneTransform IDENTITY = new BoneTransform(
            new Vector3f(0f, 0f, 0f),
            new Quaternionf(),
            new Vector3f(1f, 1f, 1f)
    );

    public BoneTransform {
        translation = new Vector3f(translation);
        rotation = new Quaternionf(rotation);
        scale = new Vector3f(scale);
    }

    public static BoneTransform of(float tx, float ty, float tz, float rxDeg, float ryDeg, float rzDeg) {
        Quaternionf q = new Quaternionf().rotateYXZ(
                (float) Math.toRadians(ryDeg),
                (float) Math.toRadians(rxDeg),
                (float) Math.toRadians(rzDeg)
        );
        return new BoneTransform(new Vector3f(tx, ty, tz), q, new Vector3f(1f, 1f, 1f));
    }

    public static BoneTransform of(float tx, float ty, float tz, float rxDeg, float ryDeg, float rzDeg, float sx, float sy, float sz) {
        Quaternionf q = new Quaternionf().rotateYXZ(
                (float) Math.toRadians(ryDeg),
                (float) Math.toRadians(rxDeg),
                (float) Math.toRadians(rzDeg)
        );
        return new BoneTransform(new Vector3f(tx, ty, tz), q, new Vector3f(sx, sy, sz));
    }

    public BoneTransform lerp(BoneTransform target, float alpha) {
        float t = Math.max(0f, Math.min(1f, alpha));
        Vector3f outTrans = new Vector3f(this.translation).lerp(target.translation, t);
        Quaternionf outRot = new Quaternionf(this.rotation).slerp(target.rotation, t);
        Vector3f outScale = new Vector3f(this.scale).lerp(target.scale, t);
        return new BoneTransform(outTrans, outRot, outScale);
    }

    public BoneTransform add(BoneTransform offset) {
        Vector3f outTrans = new Vector3f(this.translation).add(offset.translation);
        Quaternionf outRot = new Quaternionf(this.rotation).mul(offset.rotation);
        Vector3f outScale = new Vector3f(this.scale).mul(offset.scale);
        return new BoneTransform(outTrans, outRot, outScale);
    }
}
