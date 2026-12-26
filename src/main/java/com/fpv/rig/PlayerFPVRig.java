package com.fpv.rig;

import com.fpv.animation.AnimationEngine;
import com.fpv.api.FPVSession;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;

/**
 * Manages the arm and main-item displays. Animation poses are evaluated by GLSL.
 */
public final class PlayerFPVRig implements FPVSession {

    private final Plugin plugin;
    private final Player player;
    private final AnimationEngine animationEngine;
    private final CameraEyeHeight cameraEyeHeight = new CameraEyeHeight();

    private DisplayBone leftArm;
    private DisplayBone rightArm;
    private DisplayBone mainItem;

    private boolean enabled = false;
    private boolean leftArmVisible = true;
    private boolean rightArmVisible = true;

    private boolean loopAnimation;
    private boolean idleFrozen;

    private int rightSwingTick = 0;
    private int leftSwingTick = 0;
    private static final int SWING_DURATION_TICKS = 6;

    private String displayedModel = null;
    private int customAnimId = 0;
    private int customAnimStartPhase = 0;
    private int customAnimTick = 0;
    private int customAnimTotalTicks = 16;
    private boolean alternateAttackToggle = false;

    // Vanilla LocalPlayer xBob / yBob camera inertia
    private float yBob = 0f;
    private float xBob = 0f;
    private boolean bobInitialized = false;

    public PlayerFPVRig(Plugin plugin, Player player, AnimationEngine animationEngine) {
        this.plugin = plugin;
        this.player = player;
        this.animationEngine = animationEngine;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }
        this.enabled = enabled;
        if (enabled) {
            spawnBones();
        } else {
            stopAnimation();
            idleFrozen = false;
            destroyBones();
        }
    }

    public void displayModel(String modelName) {
        String clean = modelName.toLowerCase(Locale.ROOT);
        if (!animationEngine.hasModel(clean)) {
            throw new IllegalArgumentException("Unknown compiled FPV model: " + modelName);
        }
        if (!enabled) {
            setEnabled(true);
        }
        this.displayedModel = clean;
        applyModelArmVisibility(clean);
        ItemStack customItem = new ItemStack(Material.STICK);
        ItemMeta meta = customItem.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("fpv", clean));
            customItem.setItemMeta(meta);
        }
        setItemModel(EquipmentSlot.HAND, customItem);
        leftArm.setSwayOffset(0f, 0f);
        rightArm.setSwayOffset(0f, 0f);
        mainItem.setSwayOffset(0f, 0f);
        mainItem.useCustomItemCoordinates();
        stopAnimation();
        idleFrozen = false;
    }

    @Override
    public void playAnimation(String animationId, boolean loop) {
        // Resolve custom GLSL animId (supports both "fpvmodel:attack1" and "attack1" when model is displayed)
        String lookupKey = resolveAnimationId(animationId);
        int glslId = animationEngine.getCustomGlslAnimId(lookupKey);
        if (glslId > 0) {
            if (lookupKey.contains(":")) {
                String modelName = lookupKey.substring(0, lookupKey.indexOf(':'));
                if (!modelName.equals(displayedModel)) {
                    displayModel(modelName);
                }
            }
            float durSec = animationEngine.getCustomAnimDuration(lookupKey);
            this.customAnimId = glslId;
            this.customAnimStartPhase = startPhase();
            this.customAnimTotalTicks = Math.max(1, (int) Math.ceil(durSec * 20f));
            this.customAnimTick = this.customAnimTotalTicks;
            this.loopAnimation = loop;
            this.idleFrozen = false;
            return;
        }

        if (animationId.equalsIgnoreCase("swing") || animationId.equalsIgnoreCase("attack")) {
            stopAnimation();
            idleFrozen = false;
            triggerSwing(false);
        } else if (animationId.equalsIgnoreCase("idle")) {
            stopAnimation();
            idleFrozen = false;
        } else {
            throw new IllegalArgumentException("Unsupported animation: " + animationId + ". Export a GLSL animation first.");
        }
    }

    public String resolveAnimationId(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (!key.contains(":") && displayedModel != null
                && animationEngine.getCustomGlslAnimId(displayedModel + ":" + key) > 0) {
            return displayedModel + ":" + key;
        }
        return key;
    }

    public boolean canPlayAnimation(String id) {
        String key = resolveAnimationId(id);
        return animationEngine.getCustomGlslAnimId(key) > 0
                || key.equals("idle") || key.equals("swing") || key.equals("attack");
    }

    private int startPhase() {
        // The client GameTime uniform wraps every Minecraft day.
        return (int) ((Math.floorMod(player.getWorld().getGameTime(), 24000L) / 2L) % 15L);
    }

    public void triggerSwing(boolean offHand) {
        if (!enabled) {
            return;
        }
        if (!offHand && displayedModel != null) {
            String alt1 = displayedModel + ":attack1";
            String alt2 = displayedModel + ":attack2";
            if (animationEngine.getCustomGlslAnimId(alt1) > 0) {
                String chosen = (alternateAttackToggle && animationEngine.getCustomGlslAnimId(alt2) > 0) ? alt2 : alt1;
                alternateAttackToggle = !alternateAttackToggle;
                playAnimation(chosen, false);
                return;
            }
        }
        if (offHand) {
            leftSwingTick = SWING_DURATION_TICKS;
        } else {
            rightSwingTick = SWING_DURATION_TICKS;
        }
    }

    @Override
    public void stopAnimation() {
        customAnimId = 0;
        customAnimTick = 0;
        rightSwingTick = 0;
        leftSwingTick = 0;
        loopAnimation = false;
        idleFrozen = true;
        if (leftArm != null && rightArm != null && mainItem != null) {
            int rest = displayedModel == null ? 0 : animationEngine.getModelDefaultAnimId(displayedModel);
            leftArm.setAnimationState(rest, 15);
            rightArm.setAnimationState(rest, 15);
            mainItem.setAnimationState(rest, 15);
        }
    }

    @Override
    public void setItemModel(EquipmentSlot slot, @Nullable ItemStack item) {
        if (!enabled) {
            return;
        }
        if (slot == EquipmentSlot.HAND && mainItem != null) {
            mainItem.setItem(item);
        }
    }

    @Override
    public void setArmVisible(boolean leftVisible, boolean rightVisible) {
        this.leftArmVisible = leftVisible;
        this.rightArmVisible = rightVisible;
        if (leftArm != null) leftArm.setVisible(leftVisible);
        if (rightArm != null) rightArm.setVisible(rightVisible);
    }

    /** A model exported without a left/right arm mesh must not show that arm. */
    void applyModelArmVisibility(String model) {
        setArmVisible(animationEngine.modelHasLeftArm(model), animationEngine.modelHasRightArm(model));
    }

    public void tick(float deltaSeconds) {
        if (!enabled || !player.isOnline() || player.isDead()) {
            return;
        }
        if (leftArm == null || rightArm == null || mainItem == null) {
            spawnBones();
        }
        // One shared estimate per rig/tick, not one filter per bone or animation.
        double renderEyeHeight = cameraEyeHeight.tick(player.getEyeHeight());
        float swayX = 0f;
        float swayY = 0f;
        if (displayedModel == null) {
            // Vanilla LocalPlayer.aiStep() arm sway inertia: bob += (rot - bob) * 0.5f
            float yaw = player.getLocation().getYaw();
            float pitch = player.getLocation().getPitch();
            if (!bobInitialized) {
                yBob = yaw;
                xBob = pitch;
                bobInitialized = true;
            }
            float dYaw = wrapDegrees(yaw - yBob);
            float dPitch = pitch - xBob;
            yBob += dYaw * 0.35f;
            xBob += dPitch * 0.35f;

            swayX = clamp(-dYaw * 0.010f, -0.18f, 0.18f);
            swayY = clamp(dPitch * 0.010f, -0.18f, 0.18f);
        }
        // One transformation write per bone: no origin snap followed by a sway restart.
        leftArm.syncFrame(renderEyeHeight, swayX, swayY);
        rightArm.syncFrame(renderEyeHeight, swayX, swayY);
        mainItem.syncFrame(renderEyeHeight, swayX, swayY);

        if (customAnimId > 0 && customAnimTick == 0 && loopAnimation) {
            customAnimStartPhase = startPhase();
            customAnimTick = customAnimTotalTicks;
        }
        if (customAnimTick > 0 && customAnimId > 0) {
            // Keep startPhase fixed during playback; the client interpolates GameTime between ticks.
            leftArm.setAnimationState(customAnimId, customAnimStartPhase);
            rightArm.setAnimationState(customAnimId, customAnimStartPhase);
            mainItem.setAnimationState(customAnimId, customAnimStartPhase);
            customAnimTick--;
            if (customAnimTick == 0 && !loopAnimation) {
                customAnimId = 0;
            }
            return;
        }

        if (displayedModel != null) {
            String restKey = animationEngine.getModelDefaultAnimation(displayedModel);
            if (!idleFrozen && restKey != null && animationEngine.isCustomAnimLoop(restKey)
                    && animationEngine.getCustomAnimDuration(restKey) > 0f) {
                playAnimation(restKey, true);
                leftArm.setAnimationState(customAnimId, customAnimStartPhase);
                rightArm.setAnimationState(customAnimId, customAnimStartPhase);
                mainItem.setAnimationState(customAnimId, customAnimStartPhase);
                customAnimTick--;
                return;
            }
            int restAnimId = animationEngine.getModelDefaultAnimId(displayedModel);
            leftArm.setAnimationState(restAnimId, 15);
            rightArm.setAnimationState(restAnimId, 15);
            mainItem.setAnimationState(restAnimId, 15);
            return;
        }

        if (rightSwingTick > 0) {
            int elapsed = SWING_DURATION_TICKS - rightSwingTick;
            int blockLight = 14 - elapsed; // 14, 13, 12, 11, 10, 9
            rightArm.setAnimationFrame(blockLight);
            mainItem.setAnimationFrame(blockLight);
            rightSwingTick--;
        } else {
            rightArm.setAnimationFrame(15);
            mainItem.setAnimationFrame(15);
        }

        if (leftSwingTick > 0) {
            int elapsed = SWING_DURATION_TICKS - leftSwingTick;
            int blockLight = 14 - elapsed; // 14, 13, 12, 11, 10, 9
            leftArm.setAnimationFrame(blockLight);
            leftSwingTick--;
        } else {
            leftArm.setAnimationFrame(15);
        }
    }

    public void syncHeldItems() {
        if (!enabled) {
            return;
        }
        if (mainItem != null && displayedModel == null) {
            mainItem.setItem(player.getInventory().getItemInMainHand());
        }
    }

    private void spawnBones() {
        destroyBones();
        Location eye = player.getEyeLocation();
        cameraEyeHeight.reset(player.getEyeHeight());

        ItemStack leftHead = createPlayerArmHead(1001);
        ItemStack rightHead = createPlayerArmHead(1002);

        this.leftArm = new DisplayBone(plugin, player, eye, leftHead, ItemDisplay.ItemDisplayTransform.NONE, 11);
        this.rightArm = new DisplayBone(plugin, player, eye, rightHead, ItemDisplay.ItemDisplayTransform.NONE, 12);
        this.mainItem = new DisplayBone(plugin, player, eye, player.getInventory().getItemInMainHand(), ItemDisplay.ItemDisplayTransform.NONE, 13);

        if (displayedModel != null && animationEngine.hasModel(displayedModel)) {
            ItemStack item = new ItemStack(Material.STICK);
            ItemMeta meta = item.getItemMeta();
            meta.setItemModel(new NamespacedKey("fpv", displayedModel));
            item.setItemMeta(meta);
            mainItem.setItem(item);
            mainItem.useCustomItemCoordinates();
        }
        bobInitialized = false;

        this.leftArm.setVisible(leftArmVisible);
        this.rightArm.setVisible(rightArmVisible);
    }

    public void onModelsReloaded() {
        stopAnimation();
        if (displayedModel != null && !animationEngine.hasModel(displayedModel)) {
            displayedModel = null;
            setArmVisible(true, true);
        } else if (displayedModel != null) {
            applyModelArmVisibility(displayedModel);
        }
        if (enabled) spawnBones();
        idleFrozen = false;
    }

    private ItemStack createPlayerArmHead(int customModelData) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            meta.setPlayerProfile(player.getPlayerProfile());
            meta.setCustomModelData(customModelData);
            head.setItemMeta(meta);
        }
        return head;
    }

    private static float wrapDegrees(float deg) {
        float w = deg % 360f;
        if (w >= 180f) w -= 360f;
        if (w < -180f) w += 360f;
        return w;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    public void destroyBones() {
        if (leftArm != null) {
            leftArm.destroy();
            leftArm = null;
        }
        if (rightArm != null) {
            rightArm.destroy();
            rightArm = null;
        }
        if (mainItem != null) {
            mainItem.destroy();
            mainItem = null;
        }
    }
}
