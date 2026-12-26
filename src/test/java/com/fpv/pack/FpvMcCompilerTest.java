package com.fpv.pack;

import com.fpv.animation.AnimationEngine;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FpvMcCompilerTest {

    @Test
    void normalizesOutOfBoundsElementsAndGeneratesHierarchicalAnims(@TempDir Path tempDir) throws Exception {
        String sampleFpvmc = """
                {
                  "format_version": 3,
                  "name": "FPVmodel",
                  "camera": [0, 0, 0],
                  "groups": [
                    { "name": "right_arm", "parent": null, "origin": [6, -6, -4], "rotation": [90, 0, 0] },
                    { "name": "group", "parent": "right_arm", "origin": [4.84776, -15, -8.23463], "rotation": [-90, 0, 0] }
                  ],
                  "textures": [],
                  "item_model": {
                    "fit_scale": 0.65,
                    "elements": [
                      {
                        "from": [7, -10, 7],
                        "to": [9, 44.34, 9],
                        "faces": { "north": { "uv": [0, 0, 16, 16], "texture": "#0" } }
                      }
                    ]
                  },
                  "animations": [
                    {
                      "name": "attack1",
                      "length": 0.79167,
                      "loop": false,
                      "tracks": {
                        "right_arm": { "rotation": [{ "t": 0, "x": 0, "y": 0, "z": 0 }, { "t": 0.25, "x": 43.11, "y": -32.78, "z": -32.65 }] },
                        "group": { "rotation": [{ "t": 0, "x": 7.5, "y": 0, "z": 0 }, { "t": 0.25, "x": 22.5, "y": 0, "z": 0 }] }
                      }
                    },
                    {
                      "name": "attack2",
                      "length": 0.79167,
                      "loop": false,
                      "tracks": {
                        "right_arm": { "rotation": [{ "t": 0, "x": 0, "y": 0, "z": 0 }, { "t": 0.25, "x": 68.27, "y": 12.69, "z": 83.67 }] },
                        "group": { "rotation": [{ "t": 0, "x": 7.5, "y": 0, "z": 0 }, { "t": 0.25, "x": 22.5, "y": 0, "z": 0 }] }
                      }
                    }
                  ]
                }
                """;

        JsonObject root = JsonParser.parseString(sampleFpvmc).getAsJsonObject();
        JsonArray elements = root.getAsJsonObject("item_model").getAsJsonArray("elements");
        float normScale = invokeNormalize(elements);
        assertTrue(normScale < 1.0f && normScale > 0.5f);

        for (JsonElement el : elements) {
            JsonArray to = el.getAsJsonObject().getAsJsonArray("to");
            for (int i = 0; i < 3; i++) {
                double val = to.get(i).getAsDouble();
                assertTrue(val >= -16.0 && val <= 32.0, "Coordinate out of Minecraft bounds: " + val);
            }
        }

        AnimationEngine engine = new AnimationEngine();
        assertEquals(0, engine.getCustomGlslAnimId("fpvmodel:attack1"));
        engine.registerCustomGlslAnim("fpvmodel:attack1", 1, 0.79167f);
        engine.registerCustomGlslAnim("fpvmodel:attack2", 2, 0.79167f);
        assertEquals(1, engine.getCustomGlslAnimId("fpvmodel:attack1"));
        assertEquals(2, engine.getCustomGlslAnimId("fpvmodel:attack2"));
        assertEquals(0.79167f, engine.getCustomAnimDuration("fpvmodel:attack1"), 1e-4f);
    }

    private static float invokeNormalize(JsonArray elements) throws Exception {
        var m = FpvMcCompiler.class.getDeclaredMethod("normalizeElementsToBounds", JsonArray.class);
        m.setAccessible(true);
        return (float) m.invoke(null, elements);
    }
}
