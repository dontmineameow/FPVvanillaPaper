package com.fpv.animation;

import com.fpv.api.BoneTransform;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProceduralMotionTest {

    @Test
    void producesFiniteBoundedOffsets() {
        ProceduralMotion motion = new ProceduralMotion();
        BoneTransform first = motion.update(0f, 0f, 0f, 0.05f);
        BoneTransform turned = motion.update(45f, -15f, 0.25f, 0.05f);

        assertFalse(Float.isNaN(first.translation().x));
        assertFalse(Float.isNaN(turned.translation().x));
        assertTrue(Math.abs(turned.translation().x) < 0.2f);
        assertTrue(Math.abs(turned.translation().y) < 0.2f);
    }
}
