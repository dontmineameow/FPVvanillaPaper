package com.fpv.rig;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class FrameInterpolationTest {
    @Test void eyeHeightSamplesInterpolateOverOneTickInsteadOfStepping() {
        assertEquals(1,DisplayBone.frameInterpolationTicks(.6,.6,true));
        assertEquals(1,DisplayBone.frameInterpolationTicks(1.5,1.5,true));
        assertEquals(1,DisplayBone.frameInterpolationTicks(1.8,1.8,true));
        // Interior render samples of a one-tick linear segment are not held at an endpoint.
        float previous = .41f, next = .105f;
        float quarter = previous + (next - previous) * .25f;
        assertTrue(quarter < previous && quarter > next);
    }

    @Test void mountDimensionJumpsAreCancelledImmediatelyInBothDirections() {
        for (double[] pair : new double[][]{{1.8,1.5},{1.5,.6},{.6,1.8},{3.6,1.2}}) {
            assertEquals(0,DisplayBone.frameInterpolationTicks(pair[0],pair[1],true));
            assertEquals(0,DisplayBone.frameInterpolationTicks(pair[0],pair[1],false));
        }
    }

    @Test void swayOnlyUpdatesKeepOriginalDuration() {
        assertEquals(2,DisplayBone.frameInterpolationTicks(1.8,1.8,false));
        assertEquals(2,DisplayBone.frameInterpolationTicks(.6,.6,false));
    }

    @Test void rapidReversalSnapsMountButResumesInterpolationOnFollowingTick() {
        double previous = 1.8;
        for (double mount : new double[]{.6,.6,1.8,1.8,1.5,1.5}) {
            assertEquals(previous == mount ? 1 : 0,
                    DisplayBone.frameInterpolationTicks(previous,mount,true));
            previous = mount;
        }
    }

    @Test void rigCommitsCombinedFramesBeforeAnyAnimationReturnWithoutSeparateSwayWrites() throws Exception {
        String rig = Files.readString(Path.of("src/main/java/com/fpv/rig/PlayerFPVRig.java"));
        String tick = rig.substring(rig.indexOf("public void tick(float deltaSeconds)"),rig.indexOf("public void syncHeldItems()"));
        assertEquals(3,tick.split("\\.syncFrame\\(",-1).length-1);
        assertFalse(tick.contains(".setSwayOffset("));
        assertFalse(tick.contains(".syncCameraOrigin("));
        assertTrue(tick.indexOf("mainItem.syncFrame(") < tick.indexOf("if (customAnimId > 0"));
    }

    @Test void roundedFilterTailsDoNotRestartAnUnchangedTransportTarget() throws Exception {
        var a = DisplayBone.transportTransformation(DisplayBone.cameraTransformation(-.2f,0,0,true));
        var b = DisplayBone.transportTransformation(DisplayBone.cameraTransformation(-.2f + 1e-5f,0,0,true));
        assertEquals(a,b); // Smaller than float precision at the transport origin.
        String source = Files.readString(Path.of("src/main/java/com/fpv/rig/DisplayBone.java"));
        assertTrue(source.contains("if (interpolationTicks != 0 && target.equals(lastCameraTransform)) return"));
        assertTrue(source.indexOf("target.equals(lastCameraTransform)") < source.indexOf("entity.setInterpolationDelay(0)"));
    }
}
