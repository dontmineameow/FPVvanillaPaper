package com.fpv.rig;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FpvTransportTest {
    // Port of the verified 26.3 DisplayRenderer -> EntityRenderer light path:
    // extract each 4-bit light level, then LightCoordsUtil.pack it again.
    private static int clientLight(int packed) {
        return ((packed >> 4 & 15) << 4) | ((packed >> 20 & 15) << 20);
    }

    // Mirrors the GLSL identity + canonical payload gates; source contract tested below.
    private static boolean detected(Vector3f pos, int blockUv, int skyUv) {
        return new Vector3f(pos).sub(DisplayBone.TRANSPORT_ORIGIN, DisplayBone.TRANSPORT_ORIGIN,
                DisplayBone.TRANSPORT_ORIGIN).length() <= 2.5f
                && blockUv >= 0 && blockUv <= 240 && skyUv >= 0 && skyUv <= 240
                && (blockUv & 15) == 0 && (skyUv & 15) == 0;
    }

    @Test void reproducesWhyOldBrightnessMarkerFailsBeforeVertexSubmission() {
        int old = 0x40004000 | FpvBrightness.pack(15,13);
        assertNotEquals(old, clientLight(old));
        assertEquals(FpvBrightness.pack(15,13), clientLight(old));
        assertEquals(0, clientLight(old) & 0x40004000);
    }

    @Test void everyBoneAnimationAndPhaseSurvivesClientLightCanonicalization() {
        Vector3f taggedHead = new Vector3f(DisplayBone.TRANSPORT_ORIGIN).add(.2f,-.3f,.2f);
        for (int anim = 0; anim < 4; anim++) {
            for (int tag = 11; tag <= 14; tag++) {
                int sky = DisplayBone.encodeSkyLight(anim, tag);
                for (int phase = 0; phase < 16; phase++) {
                    int raw = FpvBrightness.pack(phase,sky);
                    int rendered = clientLight(raw);
                    assertEquals(raw,rendered);
                    int x = (short)rendered, y = (short)(rendered >>> 16);
                    assertTrue(detected(taggedHead,x,y));
                    assertEquals(phase,(x & 240)/16);
                    assertEquals(anim,3-(y/16)/4);
                    assertEquals(tag-10,(y/16)%4+1);
                }
            }
        }
    }

    @Test void nearbyOrdinaryItemsRejectAll65536WorldAndSmoothLightPairs() {
        Vector3f mobBowVertex = new Vector3f(.8f,-.7f,-1.2f);
        for (int block = 0; block < 256; block++) {
            for (int sky = 0; sky < 256; sky++) assertFalse(detected(mobBowVertex,block,sky));
        }
    }

    @Test void worldGeometryThroughoutNormalEntityRangeCannotMatchTransportOrigin() {
        for (float x : new float[]{-1024,0,1024}) {
            for (float y : new float[]{-1024,0,1024}) {
                for (float z : new float[]{-1024,0,1024}) {
                    assertFalse(detected(new Vector3f(x,y,z),240,224));
                }
            }
        }
        Vector3f marker = new Vector3f(DisplayBone.TRANSPORT_ORIGIN);
        assertTrue(detected(marker,240,224));
        assertFalse(detected(new Vector3f(marker).add(3,0,0),240,224));
        assertFalse(detected(new Vector3f(),240,224)); // No untagged fallback, even at camera origin.
    }

    @Test void rejectsNoncanonicalPayloadEvenAtTransportOrigin() {
        var marker = new Vector3f(DisplayBone.TRANSPORT_ORIGIN);
        for (int bad : new int[]{-1,1,15,241,256,16384}) {
            assertFalse(detected(marker,bad,224));
            assertFalse(detected(marker,240,bad));
        }
        assertThrows(IllegalArgumentException.class, () -> FpvBrightness.pack(-1,0));
        assertThrows(IllegalArgumentException.class, () -> FpvBrightness.pack(0,16));
    }

    @Test void transportPreservesRotationScaleAndDoesNotMutateLocalTransformation() {
        var local = DisplayBone.cameraTransformation(-.18f,.12f,.08f,true);
        var saved = new Vector3f(local.getTranslation());
        var tagged = DisplayBone.transportTransformation(local);
        assertEquals(saved,local.getTranslation());
        assertEquals(local.getLeftRotation(),tagged.getLeftRotation());
        assertEquals(local.getRightRotation(),tagged.getRightRotation());
        assertEquals(local.getScale(),tagged.getScale());
        assertEquals(new Vector3f(saved).add(4096,4096,4096),tagged.getTranslation());
    }

    @Test void actualTaggedMatrixRoundTripsGeometryWithBoundedFloatPrecision() {
        float origin = DisplayBone.TRANSPORT_ORIGIN;
        for (double[] heights : new double[][]{{1.8,1.62},{1.5,1.27},{.6,.4},{3.6,3.24}}) {
            var display = DisplayBone.transportTransformation(DisplayBone.customItemTransformation(heights[0],heights[1]));
            var matrix = new Matrix4f().translate(0,(float)(heights[0]-heights[1]),0)
                    .translate(display.getTranslation()).rotate(display.getLeftRotation())
                    .scale(display.getScale()).rotate(display.getRightRotation()).rotateY((float)Math.PI);
            for (float fit : new float[]{1,.746875f,.25f}) {
                var expected = new Vector3f(.23f,-.41f,-.72f);
                var vertex = matrix.transformPosition(new Vector3f(expected).mul(fit));
                assertTrue(detected(vertex,240,224));
                var restored = vertex.sub(origin,origin,origin).div(.5f*fit);
                // The offset transport costs float precision, not an intentional size/position change.
                assertTrue(expected.distance(restored) < .006f, expected+" != "+restored);
            }
        }
    }

    @Test void shaderContractsKeepIdentityAndFogInTheCorrectCoordinateSpaces() throws Exception {
        String common = Files.readString(Path.of("src/main/resources/shaders/include/fpv_common.glsl"));
        assertEquals(common,Files.readString(Path.of("resourcepack/assets/minecraft/shaders/include/fpv_common.glsl")));
        assertEquals(4096f,DisplayBone.TRANSPORT_ORIGIN);
        assertTrue(common.contains("const vec3 FPV_TRANSPORT_ORIGIN = vec3(4096.0)"));
        assertTrue(common.contains("length(fpv_local_position(pos)) > maxDist"));
        assertTrue(common.contains("localPos = fpv_local_position(localPos)"));
        assertFalse(common.contains("!= 16384"));
        for (String file : new String[]{"item.vsh","entity.vsh"}) {
            String entry = Files.readString(Path.of("src/main/resources/shaders/core",file));
            assertEquals(entry,Files.readString(Path.of("resourcepack/assets/minecraft/shaders/core",file)));
            assertTrue(entry.contains(file.equals("item.vsh")
                    ? "bone != FPV_NONE ? fpvFogPos : Position"
                    : "bone != FPV_NONE ? fpv_local_position(Position) : Position"));
            assertTrue(entry.contains("gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0)"));
        }
    }

    @Test void allDisplayTransformationWritersTagGeometryAndUseOnlyBukkitBrightness() throws Exception {
        String bone = Files.readString(Path.of("src/main/java/com/fpv/rig/DisplayBone.java"));
        assertEquals(3,bone.split("\\.setTransformation\\(",-1).length-1);
        assertEquals(2,bone.split("\\.setTransformation\\(transportTransformation\\(",-1).length-1);
        assertTrue(bone.contains("Transformation target = transportTransformation(cameraTransformation("));
        assertTrue(bone.contains("entity.setTransformation(target)"));
        String brightness = Files.readString(Path.of("src/main/java/com/fpv/rig/FpvBrightness.java"));
        assertTrue(brightness.contains("display.setBrightness(new Display.Brightness(phase, sky))"));
        assertFalse(brightness.contains("Class.forName"));
    }
}
