package com.fpv.animation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GlslRegistryTest {
    @Test void rejectsUnrepresentableProtocolValues() {
        var engine = new AnimationEngine();
        assertThrows(IllegalArgumentException.class, () -> engine.registerCustomGlslAnim("m:a", AnimationTransport.MAX_ANIMATION_ID + 1, .5f));
        assertThrows(IllegalArgumentException.class, () -> engine.registerCustomGlslAnim("m:a", 1, 1.21f));
        assertThrows(IllegalArgumentException.class, () -> engine.registerCustomGlslAnim("m:a", 1, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> engine.registerCustomGlslAnim("m:a", 1, -.1f));
        engine.registerCustomGlslAnim("m:a", 3, 1.2f);
        assertEquals(3, engine.getCustomGlslAnimId("m:a"));
    }

    @Test void replacementDropsOldIdsDurationsLoopsAndModels() {
        var active = new AnimationEngine();
        active.registerCustomGlslAnim("old:idle", 1, .5f);
        active.setCustomAnimLoop("old:idle", true);
        active.registerModelMetadata("old", false, true, 1, true);
        var replacement = new AnimationEngine();
        replacement.registerCustomGlslAnim("new:idle", 1, 0);
        replacement.registerModelMetadata("new", true, false, 1, true);
        active.replaceCompiledAnimations(replacement);
        assertEquals(0, active.getCustomGlslAnimId("old:idle"));
        assertFalse(active.hasModel("old"));
        assertFalse(active.isCustomAnimLoop("old:idle"));
        assertEquals(1, active.getCustomGlslAnimId("new:idle"));
        assertEquals("new:idle", active.getModelDefaultAnimation("new"));
        assertTrue(active.modelHasLeftArm("new"));
        assertFalse(active.modelHasRightArm("new"));
        assertTrue(active.modelHasRightArm("old"), "old metadata must not leak after replacement");
        assertFalse(active.getPlayableAnimationIds().contains("inspect"));
    }
}
