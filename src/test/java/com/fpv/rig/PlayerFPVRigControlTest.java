package com.fpv.rig;

import com.fpv.animation.AnimationEngine;
import com.fpv.api.FPVApi;
import com.fpv.animation.FPVAnimation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlayerFPVRigControlTest {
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

    @Test void resolvesDisplayedModelWithoutHardcodedName() throws Exception {
        var engine = new AnimationEngine();
        engine.registerCustomGlslAnim("another:attack1", 1, .5f);
        var rig = new PlayerFPVRig(null, null, engine);
        set(rig, "displayedModel", "another");
        assertEquals("another:attack1", rig.resolveAnimationId("attack1"));
        assertTrue(rig.canPlayAnimation("attack1"));
        assertFalse(rig.canPlayAnimation("inspect"));
        assertThrows(IllegalArgumentException.class, () -> rig.playAnimation("inspect", false));
        assertThrows(IllegalArgumentException.class, () -> rig.displayModel("missing"));
        assertFalse(rig.isEnabled());
    }

    @Test void stopClearsEveryPlaybackCounterAndLoop() throws Exception {
        var rig = new PlayerFPVRig(null, null, new AnimationEngine());
        set(rig,"customAnimId",2);
        set(rig,"customAnimTick",10);
        set(rig,"rightSwingTick",5);
        set(rig,"leftSwingTick",4);
        set(rig,"loopAnimation",true);
        rig.stopAnimation();
        for (String field : new String[]{"customAnimId","customAnimTick","rightSwingTick","leftSwingTick"}) assertEquals(0,get(rig,field));
        assertEquals(false,get(rig,"loopAnimation"));
        assertEquals(true,get(rig,"idleFrozen"));
    }

    @Test void legacyJavaRegistrationDoesNotSilentlySucceed() {
        assertThrows(UnsupportedOperationException.class, () -> FPVApi.registerAnimation(new FPVAnimation("inspect",1)));
    }
}
