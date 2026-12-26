package com.fpv.rig;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class CameraEyeHeightTest {
    @Test void swimTransitionUsesCameraFilterRatherThanInstantEyeHeight() {
        var camera = new CameraEyeHeight();
        camera.reset(1.62);
        assertEquals(1.01, camera.tick(.4), 1e-9);
        assertEquals(.705, camera.tick(.4), 1e-9);
        assertEquals(.5525, camera.tick(.4), 1e-9);
    }

    @Test void crouchAndReturnRemainContinuousIncludingRapidReversal() {
        var camera = new CameraEyeHeight();
        camera.reset(1.62);
        assertEquals(1.445, camera.tick(1.27), 1e-9);
        assertEquals(1.5325, camera.tick(1.62), 1e-9);
        assertEquals(.96625, camera.tick(.4), 1e-9);
        assertEquals(1.118125, camera.tick(1.27), 1e-9);
    }

    @Test void resetDoesNotCarryOldPostureAcrossRigRecreation() {
        var camera = new CameraEyeHeight();
        camera.reset(1.62);
        camera.tick(.4);
        camera.reset(1.27);
        assertEquals(1.27, camera.tick(1.27), 1e-9);
        camera.reset(.4);
        assertEquals(.4, camera.tick(.4), 1e-9);
    }

    @Test void stablePoseConvergesWithoutOvershootForNormalAndScaledPlayers() {
        for (double scale : new double[]{.5, 1, 2}) {
            var camera = new CameraEyeHeight();
            camera.reset(1.62 * scale);
            double previous = 1.62 * scale;
            for (int tick = 0; tick < 60; tick++) {
                double next = camera.tick(.4 * scale);
                assertTrue(next <= previous && next >= .4 * scale);
                previous = next;
            }
            assertEquals(.4 * scale, previous, 1e-9);
        }
    }

    @Test void customGeometryStaysLocalAtSynchronizedTickEndpointsDuringTransitions() {
        // Models the tick-aligned client filter. Not a network or partial-frame simulation.
        var camera = new CameraEyeHeight();
        camera.reset(1.62);
        double[][] sequence = {{1.5,1.27},{.6,.4},{.6,.4},{1.8,1.62},{1.5,1.27}};
        for (double[] pose : sequence) {
            double eye = camera.tick(pose[1]);
            var display = DisplayBone.cameraTransformation((float)(eye - pose[0]),0,0,true);
            Matrix4f matrix = new Matrix4f().translate(0,(float)(pose[0]-eye),0)
                    .translate(display.getTranslation()).rotate(display.getLeftRotation())
                    .scale(display.getScale()).rotate(display.getRightRotation()).rotateY((float)Math.PI);
            for (float fit : new float[]{1,.746875f,.25f}) {
                Vector3f vertex = new Vector3f(.23f,-.41f,-.72f);
                Vector3f result = matrix.transformPosition(new Vector3f(vertex).mul(fit)).div(.5f * fit);
                assertTrue(vertex.distance(result) < 1e-6f);
            }
        }
    }

    @Test void vanillaSwayAddsToCameraAnchorWithoutChangingScaleOrRotation() {
        var display = DisplayBone.cameraTransformation(.41f,.12f,-.08f,false);
        assertEquals(new Vector3f(.12f,.41f-.08f,0),display.getTranslation());
        assertEquals(new Vector3f(.5f),display.getScale());
        assertEquals(0f,display.getLeftRotation().angle(),1e-6f);
        var standing = DisplayBone.cameraTransformation(-.18f,0,0,true);
        assertEquals(new Vector3f(0,-.18f,0),standing.getTranslation());
        assertEquals(new Vector3f(.5f),standing.getScale());
    }

    @Test void armDetectionCoversPoseTransitionWithoutDroppingProximityGuard() throws Exception {
        String shader = Files.readString(Path.of("src/main/resources/shaders/core/entity.vsh"));
        assertEquals(shader, Files.readString(Path.of("resourcepack/assets/minecraft/shaders/core/entity.vsh")));
        assertTrue(shader.contains("fpv_detect_bone(Position, UV2, 2.5, animId)"));
        assertTrue(shader.contains("UV0.y > 0.251"));
        // Conservative head half-size plus full stand/swim eye-height mismatch.
        // Even if server and client switch pose on different ticks, stay inside the gate.
        for (float x : new float[]{-.3f,.3f}) {
            for (float y : new float[]{-1.72f,1.72f}) {
                assertTrue(new Vector3f(x,y,.3f).length() < 2.5f);
            }
        }
        String common = Files.readString(Path.of("src/main/resources/shaders/include/fpv_common.glsl"));
        assertTrue(common.contains("length(fpv_local_position(pos)) > maxDist"));
    }
}
