package com.fpv.api;

/**
 * Represents a full-body-part pose for the first-person rig at a point in time.
 */
public record FPVPose(
        BoneTransform leftArm,
        BoneTransform rightArm,
        BoneTransform mainItem,
        BoneTransform offItem
) {
    public static final FPVPose DEFAULT_IDLE = new FPVPose(
            BoneTransform.of(-0.34f, -0.42f, -0.52f, -15f, 10f, -8f, 0.25f, 0.75f, 0.25f),
            BoneTransform.of(0.34f, -0.42f, -0.52f, -15f, -10f, 8f, 0.25f, 0.75f, 0.25f),
            BoneTransform.of(0.38f, -0.32f, -0.68f, 15f, 5f, 0f, 0.45f, 0.45f, 0.45f),
            BoneTransform.of(-0.38f, -0.34f, -0.66f, 15f, -5f, 0f, 0.40f, 0.40f, 0.40f)
    );

    public FPVPose lerp(FPVPose target, float alpha) {
        return new FPVPose(
                leftArm.lerp(target.leftArm, alpha),
                rightArm.lerp(target.rightArm, alpha),
                mainItem.lerp(target.mainItem, alpha),
                offItem.lerp(target.offItem, alpha)
        );
    }

    public FPVPose addOffset(BoneTransform sharedOffset) {
        return new FPVPose(
                leftArm.add(sharedOffset),
                rightArm.add(sharedOffset),
                mainItem.add(sharedOffset),
                offItem.add(sharedOffset)
        );
    }
}
