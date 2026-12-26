package com.fpv.api;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoneTransformTest {

    @Test
    void lerpInterpolatesTranslationAndScale() {
        BoneTransform a = BoneTransform.of(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f);
        BoneTransform b = BoneTransform.of(2f, 4f, -2f, 0f, 90f, 0f, 3f, 3f, 3f);

        BoneTransform mid = a.lerp(b, 0.5f);
        assertEquals(1f, mid.translation().x, 1e-4f);
        assertEquals(2f, mid.translation().y, 1e-4f);
        assertEquals(-1f, mid.translation().z, 1e-4f);
        assertEquals(new Vector3f(2f, 2f, 2f), mid.scale());
    }

    @Test
    void lerpClampsAlphaOutsideZeroOne() {
        BoneTransform a = BoneTransform.IDENTITY;
        BoneTransform b = BoneTransform.of(1f, 0f, 0f, 0f, 0f, 0f);

        assertEquals(0f, a.lerp(b, -0.5f).translation().x, 1e-4f);
        assertEquals(1f, a.lerp(b, 1.5f).translation().x, 1e-4f);
    }
}
