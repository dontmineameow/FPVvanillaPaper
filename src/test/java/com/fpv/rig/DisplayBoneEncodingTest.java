package com.fpv.rig;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DisplayBoneEncodingTest {
    @Test void brightnessRoundTripsForEveryAnimationAndBone() {
        for (int anim = 0; anim <= 3; anim++) {
            for (int tag = 11; tag <= 14; tag++) {
                int sky = DisplayBone.encodeSkyLight(anim, tag);
                assertTrue(sky >= 0 && sky <= 15);
                assertEquals(anim, 3 - sky / 4);
                assertEquals(tag - 10, sky % 4 + 1);
            }
        }
        assertEquals(12, DisplayBone.encodeSkyLight(0, 11));
        assertEquals(13, DisplayBone.encodeSkyLight(0, 12));
        assertEquals(14, DisplayBone.encodeSkyLight(0, 13));
        assertThrows(IllegalArgumentException.class, () -> DisplayBone.encodeSkyLight(com.fpv.animation.AnimationTransport.MAX_ANIMATION_ID + 1, 11));
        assertThrows(IllegalArgumentException.class, () -> DisplayBone.encodeSkyLight(0, 10));
    }
}
