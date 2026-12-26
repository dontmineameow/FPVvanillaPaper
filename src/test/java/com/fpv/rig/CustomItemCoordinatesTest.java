package com.fpv.rig;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class CustomItemCoordinatesTest {
    // Mirrors the verified Minecraft 26.3 path:
    // Mount relative to camera * Display transformation * Y-PI * centered geometry.
    private static Vector3f shaderInput(Vector3f bbLocalBlocks, float fitScale) {
        return shaderInput(bbLocalBlocks, fitScale, 1.8, 1.62);
    }

    private static Vector3f shaderInput(Vector3f bbLocalBlocks, float fitScale,
                                       double mountHeight, double eyeHeight) {
        var display = DisplayBone.customItemTransformation(mountHeight, eyeHeight);
        var pose = new Matrix4f()
                .translate(0f, (float) (mountHeight - eyeHeight), 0f)
                .translate(display.getTranslation())
                .rotate(display.getLeftRotation())
                .scale(display.getScale())
                .rotate(display.getRightRotation())
                .rotateY((float) Math.PI);
        return pose.transformPosition(new Vector3f(bbLocalBlocks).mul(fitScale));
    }

    @Test void zeroPivotStaysZeroForAllFitScales() {
        assertEquals(-.18f, DisplayBone.customItemTransformation(1.8,1.62).getTranslation().y, 1e-6f);
        for (float fit : new float[]{1f, .746875f, .25f}) {
            assertTrue(shaderInput(new Vector3f(), fit).length() < 1e-6f);
        }
    }

    @Test void postureAndScaledPlayerHeightDoNotChangeModelCoordinates() {
        // Standing, crouching, swimming/gliding, and scaled-standing examples.
        for (double[] heights : new double[][]{{1.8,1.62},{1.5,1.27},{.6,.4},{3.6,3.24}}) {
            for (float fit : new float[]{1f,.746875f,.25f}) {
                Vector3f point = new Vector3f(.23f,-.41f,-.72f);
                Vector3f restored = shaderInput(point,fit,heights[0],heights[1]).div(.5f).div(fit);
                assertTrue(point.distance(restored) < 1e-6f, "Mount height must cancel before fit_scale restoration");
            }
        }
    }

    @Test void correctionChangesOnlyTranslationY() {
        var display = DisplayBone.customItemTransformation(1.8,1.62);
        assertEquals(0f, display.getTranslation().x);
        assertEquals(0f, display.getTranslation().z);
        assertEquals(new Vector3f(.5f), display.getScale());
        var direction = new Matrix4f().rotate(display.getLeftRotation())
                .rotate(display.getRightRotation()).rotateY((float)Math.PI)
                .transformDirection(new Vector3f(.13f,.27f,-.4f));
        assertTrue(direction.distance(new Vector3f(.13f,.27f,-.4f)) < 1e-6f);
    }

    @Test void asymmetricVerticesRoundTripWithoutMirroringOrResizing() {
        for (float fit : new float[]{1f, .746875f, .25f}) {
            for (Vector3f point : new Vector3f[]{new Vector3f(.13f,-.7f,.35f), new Vector3f(-.27f,.2f,-.9f)}) {
                Vector3f restored = shaderInput(point, fit).div(.5f).div(fit);
                assertTrue(point.distance(restored) < 1e-6f, "X/Z must not be mirrored and fit_scale must not move vertices");
            }
        }
    }

    @Test void composedBoneMatricesPreserveGripAndDimensionsAcrossNormalization() {
        var pivot = new Vector3f(4.84776f,-15f,-8.23463f).div(16);
        var armOrigin = new Vector3f(6,-6,-4).div(16);
        // Nonzero attack rotations ensure this is not only an identity/rest-pose test.
        for (float angle : new float[]{0f,43.1112f,-136.9293f}) {
            Matrix4f arm = new Matrix4f().translate(armOrigin)
                    .rotateZ((float)Math.toRadians(-32.6477))
                    .rotateY((float)Math.toRadians(-32.7756))
                    .rotateX((float)Math.toRadians(90 + angle))
                    .translate(new Vector3f(armOrigin).negate());
            Matrix4f item = new Matrix4f(arm).translate(pivot).rotateX((float)Math.toRadians(-90 + 22.5));
            for (float fit : new float[]{1f,.746875f}) {
                var local = new Vector3f(.17f,-.8f,.23f);
                Vector3f expected = item.transformPosition(new Vector3f(local));
                Vector3f actual = item.transformPosition(shaderInput(local, fit).div(.5f).div(fit));
                assertTrue(expected.distance(actual) < 1e-6f);
            }
        }
    }

    @Test void shaderCopiesAreSynchronizedWithoutManualOffset() throws Exception {
        String bundled = Files.readString(Path.of("src/main/resources/shaders/include/fpv_common.glsl"));
        assertEquals(bundled, Files.readString(Path.of("resourcepack/assets/minecraft/shaders/include/fpv_common.glsl")));
        assertTrue(bundled.contains("customM * vec4(p / max(fitScale, 0.01), 1.0)"));
        assertFalse(bundled.contains("vec3(0.08, 0.36, 0.0)"));
    }
}
