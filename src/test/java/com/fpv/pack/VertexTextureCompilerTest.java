package com.fpv.pack;

import com.google.gson.*;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

class VertexTextureCompilerTest {
    @TempDir Path dir;
    private static final String[] FACES = {"down", "up", "north", "south", "west", "east"};

    private JsonObject cube() {
        return JsonParser.parseString("""
            {"from":[0,0,0],"to":[16,16,16],"faces":{}}
            """).getAsJsonObject();
    }

    private Path texture(int width, int height) throws Exception {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            image.setRGB(x, y, 0xff000000 | ((x * 3 & 255) << 16) | ((y * 5 & 255) << 8) | 73);
        }
        Path path = dir.resolve("source.png");
        ImageIO.write(image, "png", path.toFile());
        return path;
    }

    private JsonArray elements(JsonObject cube) {
        var array = new JsonArray(); array.add(cube); return array;
    }

    private JsonObject face(String uv, int rotation) {
        return JsonParser.parseString("{\"texture\":\"#0\",\"uv\":" + uv + ",\"rotation\":" + rotation + "}").getAsJsonObject();
    }

    private double field(BufferedImage sprite, int corner, int field) {
        int[] p = VertexTextureCompiler.cornerPixel(corner, sprite.getWidth(), sprite.getHeight());
        return VertexTextureCompiler.decode(sprite.getRGB(p[0] + (corner < 2 ? 1 : -1) * (field + 1), p[1]), field < 3 ? 65536 : 256);
    }

    @Test void fixedPointPreservesSignedCoordinatesAndRejectsOverflow() {
        for (double v : new double[]{-127, -1.23456, 0, .123456, 127}) {
            int encoded = VertexTextureCompiler.encode(v, 65536);
            assertEquals(255, encoded >>> 24);
            assertEquals(v, VertexTextureCompiler.decode(encoded, 65536), .50001 / 65536);
        }
        assertThrows(IllegalArgumentException.class, () -> VertexTextureCompiler.encode(128, 65536));
        assertThrows(IllegalArgumentException.class, () -> VertexTextureCompiler.encode(Double.NaN, 256));
        assertEquals(128, VertexTextureCompiler.size(64));
        assertThrows(IllegalArgumentException.class, () -> VertexTextureCompiler.size(1025));
    }

    @Test void allSixFacesUseVanillaCornerOrderWithoutChangingGeometry() throws Exception {
        JsonObject cube = cube();
        for (String face : FACES) cube.getAsJsonObject("faces").add(face, face("[0,0,16,16]", 0));
        JsonArray from = cube.getAsJsonArray("from").deepCopy(), to = cube.getAsJsonArray("to").deepCopy();
        assertEquals(6, VertexTextureCompiler.compile(dir, "test", texture(32, 64), elements(cube), new JsonObject()));
        // Independent FaceInfo expected coordinates, TL / BL / BR / TR.
        String[] expected = {"001000100101", "010011111110", "110100000010", "011001101111", "010000001011", "111101100110"};
        for (int face = 0; face < 6; face++) {
            BufferedImage sprite = ImageIO.read(dir.resolve("test_vertex_" + face + ".png").toFile());
            for (int corner = 0; corner < 4; corner++) {
                int[] p = VertexTextureCompiler.cornerPixel(corner, sprite.getWidth(), sprite.getHeight());
                assertEquals(0xff465056 + corner, sprite.getRGB(p[0], p[1]));
                for (int axis = 0; axis < 3; axis++) assertEquals(expected[face].charAt(corner * 3 + axis) - '0' - .5, field(sprite, corner, axis), 1e-8);
            }
            JsonObject output = cube.getAsJsonObject("faces").getAsJsonObject(FACES[face]);
            assertEquals("#vertex_" + face, output.get("texture").getAsString());
            assertFalse(output.has("rotation"));
        }
        assertEquals(from, cube.get("from")); assertEquals(to, cube.get("to"));
    }

    @Test void mirroredAndRotatedUvsRoundTripAtArbitraryAtlasOrigin() throws Exception {
        Path original = texture(64, 32);
        for (int rotation = 0; rotation <= 270; rotation += 90) {
            JsonObject cube = cube(); cube.getAsJsonObject("faces").add("north", face("[14.25,15.5,13.75,16]", rotation));
            VertexTextureCompiler.compile(dir, "uv" + rotation, original, elements(cube), new JsonObject());
            BufferedImage sprite = ImageIO.read(dir.resolve("uv" + rotation + "_vertex_0.png").toFile());
            for (int corner = 0; corner < 4; corner++) {
                int shifted = (corner + rotation / 90) % 4;
                double expectedU = 16 + (shifted < 2 ? 14.25 : 13.75) * 64 / 16;
                double expectedV = 16 + (shifted == 0 || shifted == 3 ? 15.5 : 16) * 32 / 16;
                int[] p = VertexTextureCompiler.cornerPixel(corner, sprite.getWidth(), sprite.getHeight());
                // Shader adds deltas to the actual atlas pixel (not to the sprite's own origin).
                assertEquals((512 + expectedU) / 2048, (512 + p[0] + .5 + field(sprite, corner, 3)) / 2048, .002 / 2048);
                assertEquals((256 + expectedV) / 1024, (256 + p[1] + .5 + field(sprite, corner, 4)) / 1024, .002 / 1024);
            }
            BufferedImage source = ImageIO.read(original.toFile());
            for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) assertEquals(source.getRGB(x,y), sprite.getRGB(x+16,y+16));
        }
    }

    @Test void rotatesAroundNonzeroPivotWithVanillaRescale() {
        for (String axis : new String[]{"x", "y", "z"}) {
            JsonObject cube = cube();
            cube.add("rotation", JsonParser.parseString("{\"origin\":[4,4,4],\"axis\":\"" + axis + "\",\"angle\":45,\"rescale\":true}"));
            // east TL before rotation = (1,1,1); relative to pivot = (.75,.75,.75).
            // Rotation 45 + rescale makes the two perpendicular coordinates (0,1.5) or (1.5,0).
            Vector3f p = VertexTextureCompiler.vertex(cube, "east", 0);
            Vector3f expected = switch(axis) {
                case "x" -> new Vector3f(.5f,-.25f,1.25f);
                case "y" -> new Vector3f(1.25f,.5f,-.25f);
                default -> new Vector3f(-.25f,1.25f,.5f);
            };
            assertEquals(expected.x, p.x, 1e-6); assertEquals(expected.y, p.y, 1e-6); assertEquals(expected.z, p.z, 1e-6);
        }
    }

    @Test void defaultUvsAreBakedRatherThanRegeneratedFromMarkerRectangle() throws Exception {
        JsonObject cube = cube(); cube.getAsJsonObject("faces").add("north", JsonParser.parseString("{\"texture\":\"#0\"}"));
        VertexTextureCompiler.compile(dir, "default", texture(64,64), elements(cube), new JsonObject());
        BufferedImage sprite = ImageIO.read(dir.resolve("default_vertex_0.png").toFile());
        for (int corner=0; corner<4; corner++) {
            int[] p=VertexTextureCompiler.cornerPixel(corner,128,128);
            assertEquals(16 + (corner<2 ? 0 : 64), p[0]+.5+field(sprite,corner,3), .002);
            assertEquals(16 + (corner==0||corner==3 ? 0 : 64), p[1]+.5+field(sprite,corner,4), .002);
        }
    }

    @Test void malformedTexturesUvsAndBudgetFailExplicitly() throws Exception {
        Path original = texture(64,64);
        JsonObject cube = cube(); cube.getAsJsonObject("faces").add("north", face("[0,0,16,16]",45));
        assertThrows(IllegalArgumentException.class, () -> VertexTextureCompiler.compile(dir,"bad",original,elements(cube),new JsonObject()));
        cube.getAsJsonObject("faces").add("north", face("[-1,0,16,16]",0));
        assertThrows(IllegalArgumentException.class, () -> VertexTextureCompiler.compile(dir,"bad",original,elements(cube),new JsonObject()));
        cube.getAsJsonObject("faces").add("north", face("[0,0,16,16]",0));
        cube.getAsJsonObject("faces").getAsJsonObject("north").addProperty("texture","#1");
        assertThrows(IllegalArgumentException.class, () -> VertexTextureCompiler.compile(dir,"bad",original,elements(cube),new JsonObject()));
        cube.getAsJsonObject("faces").getAsJsonObject("north").addProperty("texture","#0");
        assertThrows(java.io.IOException.class, () -> VertexTextureCompiler.compile(dir,"bad",dir.resolve("missing.png"),elements(cube),new JsonObject()));
        // A 1024 source becomes a 2048 sprite; at most four fit the decoded-pixel budget.
        Path large = texture(1024,1024);
        for (String face:FACES) cube.getAsJsonObject("faces").add(face,face("[0,0,16,16]",0));
        assertThrows(IllegalArgumentException.class, () -> VertexTextureCompiler.compile(dir,"large",large,elements(cube),new JsonObject()));
    }

    @Test void customShaderUsesMetadataNotMountDependentPositionAndSourcesMatch() throws Exception {
        String shader = Files.readString(Path.of("src/main/resources/shaders/core/item.vsh"));
        String custom = shader.substring(shader.indexOf("if (bone == FPV_MAIN_ITEM && animId >= 1)"), shader.indexOf("} else {\n            camPos = fpv_transform_to_camera"));
        assertTrue(custom.contains("fpv_read_vertex(Sampler0, UV0, localVertex, finalUV)"));
        assertTrue(custom.contains("customM * vec4(localVertex / max(fitScale, 0.01), 1.0)"));
        assertFalse(custom.contains("fpv_transform_to_camera("));
        assertFalse(custom.contains("fpv_local_position("));
        assertFalse(custom.contains("vec4(Position"));
        assertTrue(shader.contains("texCoord0 = finalUV;"));
        for (String file : new String[]{"core/item.vsh", "include/fpv_vertices.glsl"}) {
            assertEquals(Files.readString(Path.of("src/main/resources/shaders/"+file)), Files.readString(Path.of("resourcepack/assets/minecraft/shaders/"+file)));
        }
    }
}
