package com.fpv.rig;

import com.fpv.api.BoneTransform;
import com.fpv.animation.AnimationTransport;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * Wraps a single ItemDisplay entity representing one bone in the first-person rig.
 */
public final class DisplayBone {
    // Vertex-space transport marker, removed by the shader before projection/scaling.
    // Keep the entity itself at the owner and its explicit culling box unchanged.
    static final float TRANSPORT_ORIGIN = 4096f;

    private final ItemDisplay entity;
    private final Plugin plugin;
    private final Player owner;
    private final int skyLightTag;
    private int lastBlockLight = 15;
    private int lastAnimId = 0;
    private int transportBank = 0;
    private float lastSwayX = 0f;
    private float lastSwayY = 0f;
    private float cameraOriginY;
    private double lastMountHeight;
    private Transformation lastCameraTransform;
    private boolean customItemCoordinates;
    private boolean visible = true;

    public DisplayBone(Plugin plugin, Player owner, Location spawnLoc, ItemStack initialItem, ItemDisplay.ItemDisplayTransform displayTransform, int skyLightTag) {
        this.plugin = plugin;
        this.owner = owner;
        this.skyLightTag = skyLightTag;
        this.cameraOriginY = (float) (owner.getEyeHeight() - owner.getHeight());
        this.lastMountHeight = owner.getHeight();
        Location fixedLoc = spawnLoc.clone();
        fixedLoc.setYaw(0f);
        fixedLoc.setPitch(0f);
        this.entity = owner.getWorld().spawn(fixedLoc, ItemDisplay.class, display -> {
            display.setRotation(0f, 0f);
            display.setVisibleByDefault(false);
            display.setPersistent(false);
            display.setGravity(false);
            display.setBillboard(Display.Billboard.FIXED);
            display.setDisplayWidth(5.0f);
            display.setDisplayHeight(5.0f);
            display.setInterpolationDuration(0);
            display.setTeleportDuration(0);
            display.setItemDisplayTransform(displayTransform);
            display.setItemStack(initialItem);
            FpvBrightness.set(display, 15, encodeSkyLight(0, skyLightTag));
            display.setTransformation(transportTransformation(cameraTransformation(cameraOriginY, 0f, 0f, false)));
        });
        owner.showEntity(plugin, this.entity);
        owner.addPassenger(this.entity);
    }

    public void updateTransform(BoneTransform transform) {
        if (!entity.isValid()) {
            return;
        }
        Transformation t = new Transformation(
                transform.translation(),
                transform.rotation(),
                transform.scale(),
                new Quaternionf()
        );
        entity.setTransformation(transportTransformation(t, transportBank));
        lastCameraTransform = null;
    }

    /**
     * Keep custom vertices near the shader's transport-origin identity envelope.
     * The passenger is mounted at the player's top, not at the spawn eye location.
     * Cancel the mount-to-camera difference before the shader's identity check.
     * syncCameraOrigin updates the filtered height independently of custom animations.
     * Minecraft 26.3 ItemDisplayRenderer.submitInner adds a Y rotation of PI;
     * cancel it here, before the shader applies the Blockbench bone matrices.
     * Custom main-item geometry is now reconstructed from texture records, not Position;
     * these transforms keep identity gating stable rather than supplying the final pose.
     * This is for the main custom item only, not player-head arms or vanilla items.
     */
    public void useCustomItemCoordinates() {
        if (!entity.isValid()) return;
        customItemCoordinates = true;
        lastSwayX = 0f;
        lastSwayY = 0f;
        applyCameraTransform(0);
    }

    /** Cancel the mount against the estimated camera height, for every rendered bone.
     * Keep this independent of animation selection: missing SWIM/SNEAK tracks are valid.
     */
    public void syncCameraOrigin(double cameraEyeHeight) {
        syncFrame(cameraEyeHeight, lastSwayX, lastSwayY);
    }

    /** Commit one combined pose/sway target per tick, before animation early returns. */
    public void syncFrame(double cameraEyeHeight, float swayX, float swayY) {
        if (!entity.isValid()) return;
        double mountHeight = owner.getHeight();
        float originY = (float) (cameraEyeHeight - mountHeight);
        boolean originChanged = originY != cameraOriginY;
        boolean swayChanged = Math.abs(swayX - lastSwayX) >= 1e-4f || Math.abs(swayY - lastSwayY) >= 1e-4f;
        boolean mountChanged = mountHeight != lastMountHeight;
        int interpolationTicks = frameInterpolationTicks(lastMountHeight, mountHeight, originChanged);
        lastMountHeight = mountHeight;
        if (!originChanged && !swayChanged && !mountChanged) return;
        cameraOriginY = originY;
        lastSwayX = swayX;
        lastSwayY = swayY;
        applyCameraTransform(interpolationTicks);
    }

    static int frameInterpolationTicks(double previousMount, double mount, boolean originChanged) {
        // Mount dimensions jump immediately. Do NOT interpolate away their cancellation.
        if (previousMount != mount) return 0;
        // Smooth 20 TPS eye-height targets between packets; keep existing sway-only duration.
        return originChanged ? 1 : 2;
    }

    private void applyCameraTransform(int interpolationTicks) {
        Transformation target = transportTransformation(cameraTransformation(cameraOriginY, lastSwayX, lastSwayY, customItemCoordinates), transportBank);
        // Tiny filter tails can round to the exact same transported float position.
        // Do not restart interpolation for an unchanged target. A mount snap is an exception.
        if (interpolationTicks != 0 && target.equals(lastCameraTransform)) return;
        entity.setInterpolationDelay(0);
        entity.setInterpolationDuration(interpolationTicks);
        entity.setTransformation(target);
        lastCameraTransform = target;
    }

    static Transformation transportTransformation(Transformation local) {
        return transportTransformation(local, 0);
    }

    static Transformation transportTransformation(Transformation local, int bank) {
        if (bank < 0 || bank >= AnimationTransport.BANK_COUNT) throw new IllegalArgumentException("Invalid animation bank");
        return new Transformation(
                new org.joml.Vector3f(local.getTranslation()).add(TRANSPORT_ORIGIN + bank * AnimationTransport.BANK_STRIDE, TRANSPORT_ORIGIN, TRANSPORT_ORIGIN),
                new Quaternionf(local.getLeftRotation()), new org.joml.Vector3f(local.getScale()),
                new Quaternionf(local.getRightRotation()));
    }

    static Transformation customItemTransformation(double mountHeight, double eyeHeight) {
        return cameraTransformation((float) (eyeHeight - mountHeight), 0f, 0f, true);
    }

    static Transformation cameraTransformation(float originY, float swayX, float swayY, boolean customItem) {
        return new Transformation(
                new org.joml.Vector3f(swayX, originY + swayY, 0f),
                customItem ? new Quaternionf().rotationY((float) Math.PI) : new Quaternionf(),
                new org.joml.Vector3f(0.5f),
                new Quaternionf()
        );
    }

    public void setSwayOffset(float swayX, float swayY) {
        if (!visible || !entity.isValid()) {
            return;
        }
        if (Math.abs(swayX - lastSwayX) < 1e-4f && Math.abs(swayY - lastSwayY) < 1e-4f) {
            return;
        }
        lastSwayX = swayX;
        lastSwayY = swayY;
        applyCameraTransform(2);
    }

    public void setAnimationFrame(int blockLight) {
        setAnimationState(0, blockLight);
    }

    public void setAnimationState(int animId, int blockLight) {
        int clampedBlock = Math.max(0, Math.min(15, blockLight));
        int clampedSky = encodeSkyLight(animId, skyLightTag);
        if (clampedBlock == lastBlockLight && animId == lastAnimId) {
            return;
        }
        if (!entity.isValid()) {
            return;
        }
        FpvBrightness.set(entity, clampedBlock, clampedSky);
        int nextBank = AnimationTransport.bank(animId);
        if (nextBank != transportBank) {
            transportBank = nextBank;
            // Bank is discrete data, NEVER interpolate through other banks.
            // The light payload and transformation are submitted in this same server update.
            applyCameraTransform(0);
        }
        lastBlockLight = clampedBlock;
        lastAnimId = animId;
    }

    static int encodeSkyLight(int animId, int skyLightTag) {
        if (skyLightTag < 11 || skyLightTag > 14) {
            throw new IllegalArgumentException("Brightness supports bone tags 11..14");
        }
        return (3 - AnimationTransport.slot(animId)) * 4 + skyLightTag - 11;
    }

    public void setItem(@Nullable ItemStack item) {
        if (entity.isValid()) {
            entity.setItemStack(item);
        }
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
        if (!entity.isValid()) {
            return;
        }
        if (visible) {
            owner.showEntity(plugin, entity);
        } else {
            owner.hideEntity(plugin, entity);
        }
    }

    public boolean isVisible() {
        return visible;
    }

    public void destroy() {
        if (entity.isValid()) {
            entity.remove();
        }
    }
}
