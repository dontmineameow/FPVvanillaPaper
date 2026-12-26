package com.fpv.pack;

import com.fpv.animation.AnimationEngine;
import com.google.gson.JsonParser;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import static org.junit.jupiter.api.Assertions.*;

class CompilerTransactionTest {
    private static final String MODEL = """
        {"format_version":4,"name":"test","groups":[
          {"name":"item_anchor","origin":[6,-6,-14]},
          {"name":"right_arm","origin":[6,-6,-4],"rotation":[90,0,0]},
          {"name":"group","parent":"right_arm","origin":[4,-15,-8],"rotation":[-90,0,0]}],
        "item_model":{"group":"group","origin":[4,-15,-8],"fit_scale":1,
          "elements":[{"from":[8,8,8],"to":[9,9,9]}]},
        "animations":[{"name":"idle","length":0,"loop":true,"tracks":{}}]}
        """;

    private FpvMcCompiler compiler(Path dir, AnimationEngine engine, String merge) throws Exception {
        Files.createDirectories(dir.resolve("models"));
        var config = new YamlConfiguration();
        config.set("resourcepack.output-dir", dir.resolve("generated").toString());
        config.set("resourcepack.merge-dir", merge);
        Plugin plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class[]{Plugin.class}, (p, m, a) -> switch (m.getName()) {
            case "getDataFolder" -> dir.toFile();
            case "getConfig" -> config;
            case "getLogger" -> Logger.getLogger("CompilerTransactionTest");
            case "getResource" -> getClass().getClassLoader().getResourceAsStream((String) a[0]);
            default -> throw new UnsupportedOperationException(m.getName());
        });
        return new FpvMcCompiler(plugin, engine);
    }

    @Test void cleanReloadAndFailedCompilePreserveState(@TempDir Path dir) throws Exception {
        var engine = new AnimationEngine();
        var compiler = compiler(dir, engine, "");
        Path model = dir.resolve("models/test.fpvmc");
        Files.writeString(model, MODEL);
        assertEquals(1, compiler.compileAndDeploy());
        assertTrue(engine.hasModel("test"));
        assertTrue(engine.isCustomAnimLoop("test:idle"));
        Path shader = dir.resolve("generated/assets/minecraft/shaders/include/fpv_anims.glsl");
        String oldShader = Files.readString(shader);
        Files.writeString(model, MODEL.replace("\"length\":0", "\"length\":2"));
        assertEquals(-1, compiler.compileAndDeploy());
        assertEquals(oldShader, Files.readString(shader));
        assertEquals(1, engine.getCustomGlslAnimId("test:idle"));
        Files.writeString(model, MODEL.replace("\"name\":\"test\"", "\"name\":\"new\""));
        Files.move(model,dir.resolve("models/new.fpvmc"));
        assertEquals(1, compiler.compileAndDeploy());
        assertFalse(engine.hasModel("test"));
        assertTrue(engine.hasModel("new"));
        assertFalse(Files.exists(dir.resolve("generated/assets/fpv/items/test.json")));
    }

    @Test void legacyPivotRecentersButV4DoesNotShiftTwice(@TempDir Path dir) throws Exception {
        var engine = new AnimationEngine();
        var compiler = compiler(dir, engine, "");
        Path model = dir.resolve("models/test.fpvmc");
        Files.writeString(model, MODEL);
        assertEquals(1, compiler.compileAndDeploy());
        Path json = dir.resolve("generated/assets/fpv/models/item/test.json");
        var from = JsonParser.parseString(Files.readString(json)).getAsJsonObject().getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonArray("from");
        assertEquals(8, from.get(0).getAsDouble());
        Files.writeString(model, MODEL.replace("\"group\":\"group\",\"origin\":[4,-15,-8],", ""));
        assertEquals(1, compiler.compileAndDeploy());
        from = JsonParser.parseString(Files.readString(json)).getAsJsonObject().getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonArray("from");
        assertEquals(10, from.get(0).getAsDouble());
        assertEquals(17, from.get(1).getAsDouble());
        assertEquals(2, from.get(2).getAsDouble());
    }

    @Test void mergePreservesUnrelatedFilesAndRejectsSourceOverlap(@TempDir Path dir) throws Exception {
        var engine = new AnimationEngine();
        Path merge = dir.resolve("merged");
        Files.createDirectories(merge);
        Files.writeString(merge.resolve("other.txt"), "other pack");
        var compiler = compiler(dir, engine, merge.toString());
        Files.writeString(dir.resolve("models/test.fpvmc"), MODEL);
        assertEquals(1, compiler.compileAndDeploy());
        assertEquals("other pack", Files.readString(merge.resolve("other.txt")));
        String generated = Files.readString(dir.resolve("generated/pack.mcmeta"));
        compiler = compiler(dir, engine, dir.resolve("models/invalid").toString());
        assertEquals(-1, compiler.compileAndDeploy());
        assertEquals(generated, Files.readString(dir.resolve("generated/pack.mcmeta")));
        assertTrue(engine.hasModel("test"));
    }

    @Test void rejectsOverflowAndMalformedTracksWithoutReplacingLiveRegistry(@TempDir Path dir) throws Exception {
        var engine = new AnimationEngine();
        var compiler = compiler(dir, engine, "");
        Path model = dir.resolve("models/test.fpvmc");
        Files.writeString(model, MODEL);
        assertEquals(1, compiler.compileAndDeploy());
        var root = JsonParser.parseString(MODEL).getAsJsonObject();
        for (int i = 1; i <= com.fpv.animation.AnimationTransport.MAX_ANIMATION_ID; i++) {
            var anim = root.getAsJsonArray("animations").get(0).deepCopy().getAsJsonObject();
            anim.addProperty("name", "attack" + i);
            root.getAsJsonArray("animations").add(anim);
        }
        Files.writeString(model, root.toString());
        assertEquals(-1, compiler.compileAndDeploy());
        assertEquals(1, engine.getCustomGlslAnimId("test:idle"));
        Files.writeString(model, MODEL.replace("\"tracks\":{}", "\"tracks\":{\"right_arm\":{\"rotation\":[{\"t\":0,\"x\":null,\"y\":0,\"z\":0}]}}"));
        assertEquals(-1, compiler.compileAndDeploy());
        assertEquals(1, engine.getCustomGlslAnimId("test:idle"));
    }

    @Test void vertexCompilationFailureDoesNotInstallPackOrRegistry(@TempDir Path dir) throws Exception {
        var engine = new AnimationEngine();
        var compiler = compiler(dir, engine, "");
        Path model = dir.resolve("models/test.fpvmc");
        Files.writeString(model, MODEL);
        assertEquals(1, compiler.compileAndDeploy());
        Path shader = dir.resolve("generated/assets/minecraft/shaders/include/fpv_anims.glsl");
        String original = Files.readString(shader);
        JsonObject root = JsonParser.parseString(MODEL).getAsJsonObject();
        root.addProperty("name", "broken");
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB), "png", png);
        JsonObject texture = new JsonObject();
        texture.addProperty("data_url", "data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray()));
        JsonArray textures = new JsonArray(); textures.add(texture); root.add("textures",textures);
        root.getAsJsonObject("item_model").getAsJsonArray("elements").get(0).getAsJsonObject().add("faces",
                JsonParser.parseString("{\"north\":{\"texture\":\"#0\",\"uv\":[0,0,17,16]}}"));
        Files.writeString(model,root.toString());
        assertEquals(-1, compiler.compileAndDeploy());
        assertEquals(original,Files.readString(shader));
        assertTrue(engine.hasModel("test")); assertFalse(engine.hasModel("broken"));
        assertFalse(Files.exists(dir.resolve("generated/assets/fpv/items/broken.json")));
    }

    // Opt-in, read-only source integration check; ordinary builds need no local server files.
    @Test
    @EnabledIfEnvironmentVariable(named="FPV_TEST_MODEL", matches=".+")
    void actualFpvModelPreservesSizeAndAll456Vertices(@TempDir Path dir) throws Exception {
        Path source = Path.of(System.getenv("FPV_TEST_MODEL"));
        byte[] originalBytes = Files.readAllBytes(source);
        JsonObject baseline = JsonParser.parseString(new String(originalBytes, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        JsonArray elements = baseline.getAsJsonObject("item_model").getAsJsonArray("elements");
        var recenter = FpvMcCompiler.class.getDeclaredMethod("recenterLegacyElements",JsonObject.class,JsonArray.class,float.class);
        recenter.setAccessible(true); recenter.invoke(null,baseline,elements,1f);
        JsonArray unnormalized = elements.deepCopy();
        var normalize = FpvMcCompiler.class.getDeclaredMethod("normalizeElementsToBounds",JsonArray.class);
        normalize.setAccessible(true); float fit = (float)normalize.invoke(null,elements);
        assertEquals(.746875,fit,1e-6);

        var engine = new AnimationEngine();
        var compiler = compiler(dir,engine,"");
        Files.write(dir.resolve("models/FPVmodel.fpvmc"), originalBytes);
        assertEquals(1,compiler.compileAndDeploy());
        JsonObject generated = JsonParser.parseString(Files.readString(dir.resolve("generated/assets/fpv/models/item/fpvmodel.json"))).getAsJsonObject();
        JsonArray generatedElements = generated.getAsJsonArray("elements");
        assertEquals(19,generatedElements.size());
        int count=0;
        for(int index=0;index<elements.size();index++) {
            JsonObject expected = elements.get(index).getAsJsonObject();
            JsonObject actual = generatedElements.get(index).getAsJsonObject();
            assertEquals(expected.get("from"),actual.get("from"));
            assertEquals(expected.get("to"),actual.get("to"));
            assertEquals(expected.get("rotation"),actual.get("rotation"));
            for(var entry : expected.getAsJsonObject("faces").entrySet()) {
                JsonObject oldFace = entry.getValue().getAsJsonObject();
                String key = actual.getAsJsonObject("faces").getAsJsonObject(entry.getKey()).get("texture").getAsString().substring(1);
                String spriteName = generated.getAsJsonObject("textures").get(key).getAsString().substring("fpv:item/".length());
                BufferedImage sprite = ImageIO.read(dir.resolve("generated/assets/fpv/textures/item/"+spriteName+".png").toFile());
                assertEquals(128,sprite.getWidth()); assertEquals(128,sprite.getHeight());
                for(int corner=0;corner<4;corner++) {
                    int[] p=VertexTextureCompiler.cornerPixel(corner,128,128);
                    int step=corner<2?1:-1;
                    assertEquals(0xff465056+corner,sprite.getRGB(p[0],p[1]));
                    double[] stable = new double[3];
                    double[] raw = independentVertex(unnormalized.get(index).getAsJsonObject(),entry.getKey(),corner);
                    for(int axis=0;axis<3;axis++) {
                        stable[axis]=VertexTextureCompiler.decode(sprite.getRGB(p[0]+step*(axis+1),p[1]),65536)/fit;
                        assertEquals(raw[axis],stable[axis],1.2e-5,"Unfit vertex must preserve previous geometry size");
                    }
                    // All posture residuals retain the identity envelope; they do not enter stable geometry.
                    for(double residualY:new double[]{-.8,-.3,0,.3,.8}) {
                        double radius=Math.sqrt(Math.pow(stable[0]*fit*.5,2)+Math.pow(stable[1]*fit*.5+residualY,2)+Math.pow(stable[2]*fit*.5,2));
                        assertTrue(radius<2.5,"Vertex must not switch projection during a posture transition");
                    }
                    JsonArray uv = oldFace.getAsJsonArray("uv");
                    int uvCorner=(corner+(oldFace.has("rotation")?oldFace.get("rotation").getAsInt()/90:0))%4;
                    double u=uv.get(uvCorner<2?0:2).getAsDouble(),v=uv.get(uvCorner==0||uvCorner==3?1:3).getAsDouble();
                    assertEquals(16+u*4,p[0]+.5+VertexTextureCompiler.decode(sprite.getRGB(p[0]+step*4,p[1]),256),.002);
                    assertEquals(16+v*4,p[1]+.5+VertexTextureCompiler.decode(sprite.getRGB(p[0]+step*5,p[1]),256),.002);
                }
                count++;
            }
        }
        assertEquals(114,count);
        assertTrue(Files.exists(dir.resolve("generated/assets/minecraft/shaders/include/fpv_vertices.glsl")));
        assertArrayEquals(originalBytes,Files.readAllBytes(source),"Source model must stay untouched");
    }

    private double[] independentVertex(JsonObject element,String face,int corner) {
        String choices=switch(face) {
            case "down" -> "001000100101"; case "up" -> "010011111110";
            case "north" -> "110100000010"; case "south" -> "011001101111";
            case "west" -> "010000001011"; case "east" -> "111101100110";
            default -> throw new AssertionError(face);
        };
        double[] p=new double[3];
        for(int axis=0;axis<3;axis++) p[axis]=element.getAsJsonArray(choices.charAt(corner*3+axis)=='0'?"from":"to").get(axis).getAsDouble()/16;
        if(element.has("rotation")) {
            JsonObject r=element.getAsJsonObject("rotation");
            double angle=Math.toRadians(r.get("angle").getAsDouble()),sin=Math.sin(angle),cos=Math.cos(angle);
            int axis="xyz".indexOf(r.get("axis").getAsString()),a=(axis+1)%3,b=(axis+2)%3;
            double[] origin=new double[3];
            for(int i=0;i<3;i++) {origin[i]=r.getAsJsonArray("origin").get(i).getAsDouble()/16;p[i]-=origin[i];}
            double x=p[a],y=p[b]; p[a]=x*cos-y*sin; p[b]=x*sin+y*cos;
            if(r.has("rescale")&&r.get("rescale").getAsBoolean()) {p[a]/=cos;p[b]/=cos;}
            for(int i=0;i<3;i++) p[i]+=origin[i];
        }
        for(int i=0;i<3;i++) p[i]-=.5;
        return p;
    }

    @Test void filenamesSeparateModelsWithIdenticalInternalNamesAndMoreThanThreeAnimations(@TempDir Path dir) throws Exception {
        var engine=new AnimationEngine(); var compiler=compiler(dir,engine,"");
        JsonObject first=JsonParser.parseString(MODEL).getAsJsonObject();
        for(String name:new String[]{"attack1","attack2"}) {
            var animation=first.getAsJsonArray("animations").get(0).deepCopy().getAsJsonObject();
            animation.addProperty("name",name); first.getAsJsonArray("animations").add(animation);
        }
        Files.writeString(dir.resolve("models/FPVmodel.fpvmc"),first.toString());
        Files.writeString(dir.resolve("models/FPVmodelA.fpvmc"),MODEL);
        assertEquals(2,compiler.compileAndDeploy());
        assertTrue(engine.hasModel("fpvmodel")); assertTrue(engine.hasModel("fpvmodela"));
        assertEquals(4,engine.getCustomGlslAnimId("fpvmodela:idle"));
        assertEquals(4,engine.getModelDefaultAnimId("fpvmodela"));
        assertEquals("fpvmodela:idle",engine.getModelDefaultAnimation("fpvmodela"));
        String shader=Files.readString(dir.resolve("generated/assets/minecraft/shaders/include/fpv_anims.glsl"));
        assertTrue(shader.contains("if (animId == 4)"));
        for(String id:new String[]{"fpvmodel","fpvmodela"}) {
            assertTrue(Files.exists(dir.resolve("generated/assets/fpv/items/"+id+".json")));
        }
        var rig=new com.fpv.rig.PlayerFPVRig(null,null,engine);
        var field=com.fpv.rig.PlayerFPVRig.class.getDeclaredField("displayedModel"); field.setAccessible(true);
        field.set(rig,"fpvmodela");
        assertEquals("fpvmodela:idle",rig.resolveAnimationId("idle"));
    }

    @Test void leftArmTracksCompileAndExplicitArmPresenceControlsMetadata(@TempDir Path dir) throws Exception {
        var engine = new AnimationEngine();
        var compiler = compiler(dir, engine, "");
        Path model = dir.resolve("models/test.fpvmc");
        Path shader = dir.resolve("generated/assets/minecraft/shaders/include/fpv_anims.glsl");
        String leftGroup = "{\"name\":\"left_arm\",\"origin\":[-6,-6,-4],\"rotation\":[90,0,0]},";
        String leftTrack = "\"tracks\":{\"left_arm\":{\"rotation\":[{\"t\":0,\"x\":0,\"y\":0,\"z\":0},{\"t\":0.5,\"x\":-20,\"y\":10,\"z\":5}]}}";

        // Explicit arms metadata plus a left_arm track: left arm matrix is emitted and bone 1 is accepted.
        String withLeft = MODEL.replace("\"length\":0", "\"length\":0.5")
                .replace("\"groups\":[", "\"arms\":{\"left\":true,\"right\":true},\"groups\":[" + leftGroup)
                .replace("\"tracks\":{}", leftTrack);
        Files.writeString(model, withLeft);
        assertEquals(1, compiler.compileAndDeploy());
        assertTrue(engine.modelHasLeftArm("test"));
        assertTrue(engine.modelHasRightArm("test"));
        String glsl = Files.readString(shader);
        assertTrue(glsl.contains("vec3 leftRot = vec3(0.0);"));
        assertTrue(glsl.contains("fpv_bb_rot(vec3(90.0000, 0.0000, 0.0000) + leftRot)"));
        assertTrue(glsl.contains("if (bone == 1) return mLeft;"));
        assertTrue(glsl.contains("if (bone == 2) return mArm;"));
        assertTrue(glsl.contains("if (bone == 4) return false;"));
        assertFalse(glsl.contains("if (bone == 1 || bone == 4) return false;"));
        assertTrue(glsl.contains("-20.0000"), "left arm keyframe value must be baked into its own matrix");

        // Empty left_arm group with explicit arms.left=false: no left arm shown even though the group exists.
        String noLeft = MODEL.replace("\"groups\":[", "\"arms\":{\"left\":false,\"right\":true},\"groups\":[" + leftGroup);
        Files.writeString(model, noLeft);
        assertEquals(1, compiler.compileAndDeploy());
        assertFalse(engine.modelHasLeftArm("test"));
        assertTrue(engine.modelHasRightArm("test"));

        // Contradictory file: left_arm animated while metadata says there is no left arm -> reject transactionally.
        String conflicting = noLeft.replace("\"length\":0", "\"length\":0.5").replace("\"tracks\":{}", leftTrack);
        Files.writeString(model, conflicting);
        String previous = Files.readString(shader);
        assertEquals(-1, compiler.compileAndDeploy());
        assertEquals(previous, Files.readString(shader));
        assertFalse(engine.modelHasLeftArm("test"));

        // Legacy files without arms metadata keep the old group-based fallback.
        String legacy = MODEL.replace("\"length\":0", "\"length\":0.5")
                .replace("\"groups\":[", "\"groups\":[" + leftGroup)
                .replace("\"tracks\":{}", leftTrack);
        Files.writeString(model, legacy);
        assertEquals(1, compiler.compileAndDeploy());
        assertTrue(engine.modelHasLeftArm("test"));

        // Malformed metadata is rejected instead of silently defaulting.
        Files.writeString(model, MODEL.replace("\"groups\":[", "\"arms\":{\"left\":\"yes\"},\"groups\":["));
        assertEquals(-1, compiler.compileAndDeploy());
    }

    @Test void normalizedFilenameCollisionStillFailsWithoutReplacingOutput(@TempDir Path dir) throws Exception {
        var engine=new AnimationEngine(); var compiler=compiler(dir,engine,"");
        Files.writeString(dir.resolve("models/test.fpvmc"),MODEL);
        assertEquals(1,compiler.compileAndDeploy());
        Path shader=dir.resolve("generated/assets/minecraft/shaders/include/fpv_anims.glsl");
        String saved=Files.readString(shader);
        Files.writeString(dir.resolve("models/a-b.fpvmc"),MODEL);
        Files.writeString(dir.resolve("models/a_b.fpvmc"),MODEL);
        assertEquals(-1,compiler.compileAndDeploy());
        assertEquals(saved,Files.readString(shader)); assertTrue(engine.hasModel("test"));
    }

    @Test
    @EnabledIfEnvironmentVariable(named="FPV_TEST_MODEL_A", matches=".+")
    void actualBothSourceFilesCompileTogetherWithoutEditingEither(@TempDir Path dir) throws Exception {
        Path source=Path.of(System.getenv("FPV_TEST_MODEL")), sourceA=Path.of(System.getenv("FPV_TEST_MODEL_A"));
        byte[] bytes=Files.readAllBytes(source),bytesA=Files.readAllBytes(sourceA);
        var engine=new AnimationEngine(); var compiler=compiler(dir,engine,"");
        Files.write(dir.resolve("models/FPVmodel.fpvmc"),bytes);
        Files.write(dir.resolve("models/FPVmodelA.fpvmc"),bytesA);
        assertEquals(2,compiler.compileAndDeploy());
        assertEquals(1,engine.getCustomGlslAnimId("fpvmodel:attack1"));
        assertEquals(2,engine.getCustomGlslAnimId("fpvmodel:attack2"));
        assertEquals(3,engine.getModelDefaultAnimId("fpvmodel"));
        assertEquals(4,engine.getCustomGlslAnimId("fpvmodela:attack1"));
        assertEquals(4,engine.getModelDefaultAnimId("fpvmodela"));
        for(String name:new String[]{"fpvmodel","fpvmodela"}) {
            var json=JsonParser.parseString(Files.readString(dir.resolve("generated/assets/fpv/models/item/"+name+".json"))).getAsJsonObject();
            assertFalse(json.getAsJsonArray("elements").isEmpty());
            for(var element:json.getAsJsonArray("elements")) for(var face:element.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                String key=face.getValue().getAsJsonObject().get("texture").getAsString().substring(1);
                String location=json.getAsJsonObject("textures").get(key).getAsString().substring("fpv:".length());
                assertTrue(Files.exists(dir.resolve("generated/assets/fpv/textures/"+location+".png")));
            }
        }
        assertArrayEquals(bytes,Files.readAllBytes(source)); assertArrayEquals(bytesA,Files.readAllBytes(sourceA));
    }
}
