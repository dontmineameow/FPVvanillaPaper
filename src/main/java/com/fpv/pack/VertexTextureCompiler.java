package com.fpv.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Per-face sprites carrying stable local vertices, independent of the entity/camera pose.
 * Record: opaque RGB header (70,80,86+corner), xyz in Q16, UV deltas in Q8.
 * All numbers are biased signed 24-bit RGB; alpha is always 255 for data pixels.
 */
final class VertexTextureCompiler {
    static final int PAD = 16;
    static final int BIAS = 1 << 23;
    private VertexTextureCompiler() {}

    static int encode(double value, int scale) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Nonfinite vertex metadata");
        long fixed = Math.round(value * scale) + BIAS;
        if (fixed < 0 || fixed > 0xffffff) throw new IllegalArgumentException("Vertex metadata out of range");
        return 0xff000000 | (int)fixed;
    }

    static double decode(int pixel, int scale) { return ((pixel & 0xffffff) - BIAS) / (double)scale; }

    static int size(int sourceSize) {
        if (sourceSize <= 0 || sourceSize > 1024) throw new IllegalArgumentException("FPV vertex sprites require source textures <= 1024 pixels");
        int result = 64;
        while (result < sourceSize + PAD * 2) result *= 2;
        return result;
    }

    static int[] cornerPixel(int corner, int width, int height) {
        return new int[]{corner < 2 ? 4 : width - 5, corner == 0 || corner == 3 ? 4 : height - 5};
    }

    static int compile(Path textureDir, String modelName, Path originalTexture,
                       JsonArray elements, JsonObject textures) throws IOException {
        boolean hasFaces = false;
        for (JsonElement el : elements) {
            JsonObject obj = el.getAsJsonObject();
            hasFaces |= obj.has("faces") && !obj.getAsJsonObject("faces").isEmpty();
        }
        if (!hasFaces) return 0; // Empty/invisible fixture geometry needs no sprite.
        BufferedImage original = ImageIO.read(originalTexture.toFile());
        if (original == null) throw new IOException("Invalid embedded PNG: " + modelName);
        int width = size(original.getWidth()), height = size(original.getHeight());
        int faceCount = 0;
        Files.createDirectories(textureDir);
        for (JsonElement el : elements) {
            JsonObject element = el.getAsJsonObject();
            if (!element.has("faces")) continue;
            for (var entry : element.getAsJsonObject("faces").entrySet()) {
                JsonObject face = entry.getValue().getAsJsonObject();
                if (!face.has("texture") || !face.get("texture").getAsString().equals("#0")) {
                    throw new IllegalArgumentException("FPV vertex reconstruction requires faces using texture #0");
                }
                if ((long)(faceCount + 1) * width * height > 16_777_216L) {
                    throw new IllegalArgumentException("FPV vertex sprite budget exceeded (16M pixels per model)");
                }
                BufferedImage sprite = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
                int[] pixels = original.getRGB(0,0,original.getWidth(),original.getHeight(),null,0,original.getWidth());
                sprite.setRGB(PAD,PAD,original.getWidth(),original.getHeight(),pixels,0,original.getWidth());
                // UVs may be mirrored or rotated; do not derive vertices from original UV uniqueness.
                JsonArray oldUv = face.has("uv") ? face.getAsJsonArray("uv") : defaultUv(element,entry.getKey());
                if (oldUv.size() != 4) throw new IllegalArgumentException("Face UV must contain four coordinates");
                for (JsonElement coordinate : oldUv) {
                    double value = coordinate.getAsDouble();
                    if (!Double.isFinite(value) || value < 0 || value > 16) {
                        throw new IllegalArgumentException("FPV vertex reconstruction requires UV coordinates within 0..16");
                    }
                }
                int rotation = face.has("rotation") ? face.get("rotation").getAsInt() : 0;
                if (rotation < 0 || rotation > 270 || rotation % 90 != 0) throw new IllegalArgumentException("Invalid face UV rotation");
                double u0=oldUv.get(0).getAsDouble(), v0=oldUv.get(1).getAsDouble();
                double u1=oldUv.get(2).getAsDouble(), v1=oldUv.get(3).getAsDouble();
                for (int i=0;i<4;i++) {
                    Vector3f point = vertex(element,entry.getKey(),i);
                    int uvCorner = (i + rotation / 90) % 4;
                    double u = uvCorner < 2 ? u0 : u1;
                    double v = uvCorner == 0 || uvCorner == 3 ? v0 : v1;
                    int[] p = cornerPixel(i,width,height);
                    int step = i < 2 ? 1 : -1;
                    sprite.setRGB(p[0],p[1],0xff465056 + i);
                    double[] data={point.x,point.y,point.z,
                            PAD + u/16*original.getWidth() - (p[0]+.5),
                            PAD + v/16*original.getHeight() - (p[1]+.5)};
                    for (int j=0;j<5;j++) sprite.setRGB(p[0]+step*(j+1),p[1],encode(data[j],j<3?65536:256));
                }
                String key="vertex_"+faceCount++;
                String name=modelName+"_"+key;
                if (!ImageIO.write(sprite,"png",textureDir.resolve(name+".png").toFile())) throw new IOException("No PNG writer");
                textures.addProperty(key,"fpv:item/"+name);
                face.addProperty("texture","#"+key);
                JsonArray uv=new JsonArray();
                uv.add(4.5/width*16); uv.add(4.5/height*16);
                uv.add((width-4.5)/width*16); uv.add((height-4.5)/height*16);
                face.add("uv",uv);
                face.remove("rotation"); // Original rotation is baked into each record's UV delta.
            }
        }
        return faceCount;
    }

    // Minecraft 26.3 FaceInfo order; UV vertices are TL, BL, BR, TR.
    static Vector3f vertex(JsonObject element, String face, int corner) {
        int[][] choices = switch(face) {
            case "down" -> new int[][]{{0,0,1},{0,0,0},{1,0,0},{1,0,1}};
            case "up" -> new int[][]{{0,1,0},{0,1,1},{1,1,1},{1,1,0}};
            case "north" -> new int[][]{{1,1,0},{1,0,0},{0,0,0},{0,1,0}};
            case "south" -> new int[][]{{0,1,1},{0,0,1},{1,0,1},{1,1,1}};
            case "west" -> new int[][]{{0,1,0},{0,0,0},{0,0,1},{0,1,1}};
            case "east" -> new int[][]{{1,1,1},{1,0,1},{1,0,0},{1,1,0}};
            default -> throw new IllegalArgumentException("Unknown cube face: "+face);
        };
        float[] p=new float[3];
        for(int axis=0;axis<3;axis++) p[axis]=element.getAsJsonArray(choices[corner][axis]==0?"from":"to").get(axis).getAsFloat()/16f;
        Vector3f result=new Vector3f(p[0],p[1],p[2]);
        if(element.has("rotation")) {
            JsonObject rotation=element.getAsJsonObject("rotation");
            JsonArray origin=rotation.getAsJsonArray("origin");
            Vector3f pivot=new Vector3f(origin.get(0).getAsFloat(),origin.get(1).getAsFloat(),origin.get(2).getAsFloat()).div(16);
            float angle=(float)Math.toRadians(rotation.get("angle").getAsDouble());
            String axis=rotation.get("axis").getAsString();
            result.sub(pivot);
            switch(axis) {
                case "x" -> result.rotateX(angle);
                case "y" -> result.rotateY(angle);
                case "z" -> result.rotateZ(angle);
                default -> throw new IllegalArgumentException("Invalid cube rotation axis");
            }
            if(rotation.has("rescale") && rotation.get("rescale").getAsBoolean()) {
                float factor=(float)(1/Math.cos(angle));
                if(!Float.isFinite(factor) || factor<0 || factor>4) throw new IllegalArgumentException("Invalid cube rescale");
                result.mul(axis.equals("x")?1:factor,axis.equals("y")?1:factor,axis.equals("z")?1:factor);
            }
            result.add(pivot);
        }
        return result.sub(.5f,.5f,.5f); // NONE item transform centers the JSON cube at [8,8,8].
    }

    private static JsonArray defaultUv(JsonObject element,String face) {
        JsonArray f=element.getAsJsonArray("from"),t=element.getAsJsonArray("to");
        double x0=f.get(0).getAsDouble(),y0=f.get(1).getAsDouble(),z0=f.get(2).getAsDouble();
        double x1=t.get(0).getAsDouble(),y1=t.get(1).getAsDouble(),z1=t.get(2).getAsDouble();
        double[] uv=switch(face) {
            case "down" -> new double[]{x0,16-z1,x1,16-z0};
            case "up" -> new double[]{x0,z0,x1,z1};
            case "north" -> new double[]{16-x1,16-y1,16-x0,16-y0};
            case "south" -> new double[]{x0,16-y1,x1,16-y0};
            case "west" -> new double[]{z0,16-y1,z1,16-y0};
            case "east" -> new double[]{16-z1,16-y1,16-z0,16-y0};
            default -> throw new IllegalArgumentException("Unknown cube face");
        };
        JsonArray result=new JsonArray(); for(double value:uv) result.add(value); return result;
    }
}
