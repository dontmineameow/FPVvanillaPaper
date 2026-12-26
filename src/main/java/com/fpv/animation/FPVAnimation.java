package com.fpv.animation;

import com.fpv.api.FPVPose;

/**
 * Defines a named multi-track keyframe animation for the 4 FPV bones.
 */
public final class FPVAnimation {

    private final String id;
    private final float durationSeconds;
    private final KeyframeTrack leftArm = new KeyframeTrack();
    private final KeyframeTrack rightArm = new KeyframeTrack();
    private final KeyframeTrack mainItem = new KeyframeTrack();
    private final KeyframeTrack offItem = new KeyframeTrack();

    public FPVAnimation(String id, float durationSeconds) {
        this.id = id;
        this.durationSeconds = Math.max(0.05f, durationSeconds);
    }

    public String getId() {
        return id;
    }

    public float getDurationSeconds() {
        return durationSeconds;
    }

    public KeyframeTrack leftArm() {
        return leftArm;
    }

    public KeyframeTrack rightArm() {
        return rightArm;
    }

    public KeyframeTrack mainItem() {
        return mainItem;
    }

    public KeyframeTrack offItem() {
        return offItem;
    }

    public FPVPose sample(float timeSeconds, boolean loop) {
        float t = loop ? (timeSeconds % durationSeconds) : Math.min(timeSeconds, durationSeconds);
        return new FPVPose(
                leftArm.evaluate(t, FPVPose.DEFAULT_IDLE.leftArm()),
                rightArm.evaluate(t, FPVPose.DEFAULT_IDLE.rightArm()),
                mainItem.evaluate(t, FPVPose.DEFAULT_IDLE.mainItem()),
                offItem.evaluate(t, FPVPose.DEFAULT_IDLE.offItem())
        );
    }
}
