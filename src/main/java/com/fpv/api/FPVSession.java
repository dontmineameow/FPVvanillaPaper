package com.fpv.api;

import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Public control interface for a single player's First-Person View session.
 */
public interface FPVSession {

    boolean isEnabled();

    void setEnabled(boolean enabled);

    /** Plays a compiled GLSL animation or idle/swing/attack; rejects unsupported Java animations. */
    void playAnimation(String animationId, boolean loop);

    void stopAnimation();

    void setItemModel(EquipmentSlot slot, @Nullable ItemStack item);

    void setArmVisible(boolean leftVisible, boolean rightVisible);
}
