package com.fpv.rig;

import com.fpv.animation.AnimationEngine;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LeftArmVisibilityTest {
    private record Harness(PlayerFPVRig rig, List<String> calls) {}

    private static void set(PlayerFPVRig rig, String name, Object value) throws Exception {
        var field = PlayerFPVRig.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(rig, value);
    }

    private static Object get(PlayerFPVRig rig, String name) throws Exception {
        var field = PlayerFPVRig.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(rig);
    }

    private static Harness harness(AnimationEngine engine) {
        List<String> calls = new ArrayList<>();
        Map<ItemDisplay, String> names = new IdentityHashMap<>();
        ClassLoader loader = LeftArmVisibilityTest.class.getClassLoader();
        World world = (World) Proxy.newProxyInstance(loader, new Class[]{World.class}, (p, m, a) -> {
            if (!m.getName().equals("spawn")) return null;
            ItemDisplay display = (ItemDisplay) Proxy.newProxyInstance(loader, new Class[]{ItemDisplay.class}, (dp, dm, da) -> {
                if (dm.getName().equals("isValid")) return true;
                if (dm.getName().equals("equals")) return dp == da[0];
                if (dm.getName().equals("hashCode")) return System.identityHashCode(dp);
                return null;
            });
            names.put(display, "display" + names.size());
            @SuppressWarnings("unchecked") var configure = (java.util.function.Consumer<ItemDisplay>) a[2];
            configure.accept(display);
            return display;
        });
        Player owner = (Player) Proxy.newProxyInstance(loader, new Class[]{Player.class}, (p, m, a) -> switch (m.getName()) {
            case "getWorld" -> world;
            case "getEyeHeight" -> 1.62;
            case "getHeight" -> 1.8;
            case "addPassenger" -> true;
            case "showEntity" -> { calls.add("show:" + names.get(a[1])); yield null; }
            case "hideEntity" -> { calls.add("hide:" + names.get(a[1])); yield null; }
            default -> null;
        });
        Location loc = new Location(world, 0, 1.62, 0);
        DisplayBone left = new DisplayBone(null, owner, loc, null, ItemDisplay.ItemDisplayTransform.NONE, 11);
        DisplayBone right = new DisplayBone(null, owner, loc, null, ItemDisplay.ItemDisplayTransform.NONE, 12);
        var rig = new PlayerFPVRig(null, owner, engine);
        try {
            set(rig, "leftArm", left);
            set(rig, "rightArm", right);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        calls.clear(); // ignore constructor showEntity calls
        return new Harness(rig, calls);
    }

    @Test void modelWithoutLeftArmHidesLeftArmDisplayAndRestoresIt() throws Exception {
        var engine = new AnimationEngine();
        engine.registerCustomGlslAnim("noleft:idle", 1, 0f);
        engine.registerModelMetadata("noleft", false, true, 1, true);
        engine.registerCustomGlslAnim("withleft:idle", 2, 0f);
        engine.registerModelMetadata("withleft", true, true, 2, true);
        engine.registerCustomGlslAnim("armsonly:idle", 3, 0f);
        engine.registerModelMetadata("armsonly", false, false, 3, true);

        var h = harness(engine);
        var left = (DisplayBone) get(h.rig(), "leftArm");
        var right = (DisplayBone) get(h.rig(), "rightArm");

        h.rig().applyModelArmVisibility("noleft");
        assertFalse(left.isVisible());
        assertTrue(right.isVisible());
        assertFalse((boolean) get(h.rig(), "leftArmVisible"));
        assertTrue((boolean) get(h.rig(), "rightArmVisible"));
        assertTrue(h.calls().contains("hide:display0"));
        assertFalse(h.calls().contains("hide:display1"));

        h.calls().clear();
        h.rig().applyModelArmVisibility("withleft");
        assertTrue(left.isVisible());
        assertTrue(h.calls().contains("show:display0"));
        assertFalse(h.calls().contains("hide:display0"));

        h.rig().applyModelArmVisibility("armsonly");
        assertFalse(left.isVisible());
        assertFalse(right.isVisible());
        assertFalse((boolean) get(h.rig(), "leftArmVisible"));
        assertFalse((boolean) get(h.rig(), "rightArmVisible"));
    }

    @Test void reloadThatRemovesOrUpdatesModelRefreshesArmVisibility() throws Exception {
        var engine = new AnimationEngine();
        engine.registerCustomGlslAnim("noleft:idle", 1, 0f);
        engine.registerModelMetadata("noleft", false, true, 1, true);
        engine.registerCustomGlslAnim("withleft:idle", 2, 0f);
        engine.registerModelMetadata("withleft", true, true, 2, true);

        var h = harness(engine);
        var left = (DisplayBone) get(h.rig(), "leftArm");
        var right = (DisplayBone) get(h.rig(), "rightArm");
        set(h.rig(), "displayedModel", "withleft");
        h.rig().applyModelArmVisibility("withleft");
        assertTrue(left.isVisible());

        // Model stays available but its new export has no left arm.
        engine.registerModelMetadata("withleft", false, true, 2, true);
        h.rig().onModelsReloaded();
        assertFalse(left.isVisible());
        assertTrue(right.isVisible());
        assertEquals("withleft", get(h.rig(), "displayedModel"));

        // Model disappears entirely: both arms return for the vanilla fallback.
        engine.replaceCompiledAnimations(new AnimationEngine());
        h.rig().onModelsReloaded();
        assertNull(get(h.rig(), "displayedModel"));
        assertTrue(left.isVisible());
        assertTrue(right.isVisible());
    }
}
