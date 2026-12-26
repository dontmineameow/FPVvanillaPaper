package com.fpv.animation;

import com.fpv.api.BoneTransform;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeyframeTrackTest {

    @Test
    void evaluatesEmptyTrackWithFallback() {
        KeyframeTrack track = new KeyframeTrack();
        BoneTransform result = track.evaluate(0.5f, BoneTransform.IDENTITY);
        assertEquals(BoneTransform.IDENTITY.translation(), result.translation());
    }

    @Test
    void interpolatesBetweenKeyframes() {
        KeyframeTrack track = new KeyframeTrack();
        track.addKeyframe(0.0f, BoneTransform.of(0f, 0f, 0f, 0f, 0f, 0f));
        track.addKeyframe(1.0f, BoneTransform.of(10f, 0f, 0f, 0f, 0f, 0f));

        BoneTransform mid = track.evaluate(0.25f, BoneTransform.IDENTITY);
        assertEquals(2.5f, mid.translation().x, 1e-4f);
    }

    @Test
    void clampsBeforeFirstAndAfterLastKeyframe() {
        KeyframeTrack track = new KeyframeTrack();
        track.addKeyframe(0.5f, BoneTransform.of(1f, 0f, 0f, 0f, 0f, 0f));
        track.addKeyframe(1.5f, BoneTransform.of(3f, 0f, 0f, 0f, 0f, 0f));

        assertEquals(1f, track.evaluate(0.0f, BoneTransform.IDENTITY).translation().x, 1e-4f);
        assertEquals(3f, track.evaluate(2.0f, BoneTransform.IDENTITY).translation().x, 1e-4f);
    }
}
