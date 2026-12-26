package com.fpv.rig;

import com.fpv.animation.AnimationEngine;
import com.fpv.animation.AnimationTransport;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class AnimationBankTest {
    // Independent port of the Shader's bounded bank, radius and canonical-light decoder.
    private int decode(Vector3f pos, int blockUv, int skyUv) {
        int bank=(int)Math.floor((pos.x-4096f+8f)/16f);
        if(bank<0||bank>=32) return -1;
        if(new Vector3f(pos).sub(4096f+bank*16f,4096f,4096f).length()>2.5f) return -1;
        if(blockUv<0||blockUv>240||skyUv<0||skyUv>240||(blockUv&15)!=0||(skyUv&15)!=0) return -1;
        int slot=3-(skyUv/16)/4;
        if(slot==0&&bank!=0) return -1;
        return slot==0?0:bank*3+slot;
    }

    @Test void all97IdsFourBonesAnd16PhasesRoundTripThrough26_3LightRepacking() {
        for(int id=0;id<=AnimationTransport.MAX_ANIMATION_ID;id++) {
            int bank=AnimationTransport.bank(id);
            var local=DisplayBone.cameraTransformation(-.18f,0,0,true);
            var tagged=DisplayBone.transportTransformation(local,bank);
            Vector3f vertex=new Vector3f(tagged.getTranslation()).add(.23f,-.31f,.15f);
            for(int tag=11;tag<=14;tag++) for(int phase=0;phase<16;phase++) {
                int packed=FpvBrightness.pack(phase,DisplayBone.encodeSkyLight(id,tag));
                int client=((packed>>>4&15)<<4)|((packed>>>20&15)<<20);
                assertEquals(packed,client);
                assertEquals(id,decode(vertex,client&65535,client>>>16));
                assertEquals(tag-10,((client>>>16)/16)%4+1);
                assertEquals(phase,(client&240)/16);
            }
            assertEquals(local.getLeftRotation(),tagged.getLeftRotation());
            assertEquals(local.getScale(),tagged.getScale());
            Vector3f restored=new Vector3f(tagged.getTranslation()).sub(4096f+16f*bank,4096f,4096f);
            assertTrue(restored.distance(local.getTranslation())<.001f);
        }
    }

    @Test void allBanksRejectOrdinaryGeometryInvalidSlotsAndMarkerGaps() {
        for(int bank=0;bank<32;bank++) {
            Vector3f pos=new Vector3f(4096+bank*16,4096,4096);
            assertEquals(bank*3+1,decode(pos,240,176)); // slot 1, main-item bone
            assertEquals(-1,decode(new Vector3f(pos).add(3,0,0),240,176));
            assertEquals(-1,decode(pos,241,176));
            if(bank!=0) assertEquals(-1,decode(pos,240,224)); // vanilla is not valid in another bank
        }
        assertEquals(-1,decode(new Vector3f(4080,4096,4096),240,176));
        assertEquals(-1,decode(new Vector3f(4608,4096,4096),240,176));
        for(int block=0;block<256;block++) for(int sky=0;sky<256;sky++) {
            assertEquals(-1,decode(new Vector3f(.8f,-.7f,-1.2f),block,sky));
        }
    }

    @Test void ids1Through3KeepExactlyThePreviousPayloadAndMarker() {
        for(int id=0;id<=3;id++) for(int tag=11;tag<=14;tag++) {
            assertEquals(0,AnimationTransport.bank(id));
            assertEquals((3-id)*4+tag-11,DisplayBone.encodeSkyLight(id,tag));
        }
        assertEquals(1,AnimationTransport.bank(4)); assertEquals(1,AnimationTransport.slot(4));
        assertEquals(31,AnimationTransport.bank(96)); assertEquals(3,AnimationTransport.slot(96));
    }

    @Test void registryAndTransportRejectOutOfBoundsIdsButAllowFourthAnd96th() {
        var engine=new AnimationEngine();
        engine.registerCustomGlslAnim("a:attack",4,.79f);
        engine.registerCustomGlslAnim("b:idle",96,0);
        assertEquals(4,engine.getCustomGlslAnimId("a:attack"));
        assertEquals(96,engine.getCustomGlslAnimId("b:idle"));
        assertThrows(IllegalArgumentException.class,()->engine.registerCustomGlslAnim("bad",97,0));
        assertThrows(IllegalArgumentException.class,()->AnimationTransport.bank(-1));
        assertThrows(IllegalArgumentException.class,()->AnimationTransport.slot(97));
        assertThrows(IllegalArgumentException.class,()->DisplayBone.transportTransformation(DisplayBone.cameraTransformation(0,0,0,true),32));
        assertThrows(IllegalArgumentException.class,()->DisplayBone.encodeSkyLight(97,13));
    }

    @Test void shaderAndDisplayAgreeOnBankSizeAndDiscreteBankSwitching() throws Exception {
        String shader=Files.readString(Path.of("src/main/resources/shaders/include/fpv_common.glsl"));
        assertEquals(shader,Files.readString(Path.of("resourcepack/assets/minecraft/shaders/include/fpv_common.glsl")));
        assertTrue(shader.contains("FPV_BANK_STRIDE = 16.0")); assertEquals(16f,AnimationTransport.BANK_STRIDE);
        assertTrue(shader.contains("FPV_BANK_COUNT = 32")); assertEquals(32,AnimationTransport.BANK_COUNT);
        assertTrue(shader.contains("animId = slot == 0 ? 0 : bank * 3 + slot"));
        String bone=Files.readString(Path.of("src/main/java/com/fpv/rig/DisplayBone.java"));
        String update=bone.substring(bone.indexOf("public void setAnimationState("),bone.indexOf("static int encodeSkyLight("));
        assertTrue(update.contains("if (nextBank != transportBank)"));
        assertTrue(update.contains("transportBank = nextBank;"));
        assertTrue(update.contains("applyCameraTransform(0);"));
        assertFalse(update.contains("applyCameraTransform(1)"));
        assertTrue(bone.contains("customItemCoordinates), transportBank)"));
        assertTrue(bone.contains("transportTransformation(t, transportBank)"));
    }

    @Test void liveSetterSwitchesBanksWithoutInterpolationAndKeepsBankOnCameraUpdates() {
        // Lightweight Bukkit interface doubles: no running server, no entities spawned in a world.
        var transforms=new java.util.ArrayList<org.bukkit.util.Transformation>();
        var durations=new java.util.ArrayList<Integer>();
        org.bukkit.entity.ItemDisplay display=(org.bukkit.entity.ItemDisplay)java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),new Class[]{org.bukkit.entity.ItemDisplay.class},(p,m,a)->switch(m.getName()) {
                    case "isValid" -> true;
                    case "setTransformation" -> {transforms.add((org.bukkit.util.Transformation)a[0]);yield null;}
                    case "setInterpolationDuration" -> {durations.add((Integer)a[0]);yield null;}
                    default -> null;
                });
        org.bukkit.World world=(org.bukkit.World)java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),new Class[]{org.bukkit.World.class},(p,m,a)-> {
                    if(m.getName().equals("spawn")) {
                        @SuppressWarnings("unchecked") var configure=(java.util.function.Consumer<org.bukkit.entity.ItemDisplay>)a[2];
                        configure.accept(display);return display;
                    }
                    return null;
                });
        org.bukkit.entity.Player owner=(org.bukkit.entity.Player)java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),new Class[]{org.bukkit.entity.Player.class},(p,m,a)->switch(m.getName()) {
                    case "getWorld" -> world;
                    case "getEyeHeight" -> 1.62;
                    case "getHeight" -> 1.8;
                    case "addPassenger" -> true;
                    default -> null;
                });
        var bone=new DisplayBone(null,owner,new org.bukkit.Location(world,0,0,0),null,
                org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE,13);
        for(int id:new int[]{1,4,96,3,4,0}) {
            bone.setAnimationState(id,7);
            assertEquals(0,durations.getLast());
            assertEquals(4096f+AnimationTransport.bank(id)*16f,transforms.getLast().getTranslation().x,.001f);
            bone.syncFrame(1.61f,0,0);
            assertEquals(4096f+AnimationTransport.bank(id)*16f,transforms.getLast().getTranslation().x,.001f);
        }
    }
}
