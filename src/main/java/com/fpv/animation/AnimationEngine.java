package com.fpv.animation;

import com.fpv.api.BoneTransform;
import com.fpv.api.FPVPose;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GLSL animation registry. Java pose sampling is retained for legacy data consumers only;
 * PlayerFPVRig does not render evaluatePose() results.
 */
public final class AnimationEngine {

    private final Map<String, FPVAnimation> animations = new ConcurrentHashMap<>();
    private final Map<UUID, ProceduralMotion> motions = new ConcurrentHashMap<>();
    private final Map<String, Integer> customAnimIds = new ConcurrentHashMap<>();
    private final Map<String, Float> customAnimDurations = new ConcurrentHashMap<>();
    private final Map<String, Boolean> customAnimLoops = new ConcurrentHashMap<>();
    private final Map<String, Boolean> modelHasLeftArm = new ConcurrentHashMap<>();
    private final Map<String, Boolean> modelHasRightArm = new ConcurrentHashMap<>();
    private final Map<String, Integer> modelDefaultAnimId = new ConcurrentHashMap<>();

    public AnimationEngine() {
        registerDefaults();
    }

    public void registerAnimation(FPVAnimation animation) {
        animations.put(animation.getId().toLowerCase(), animation);
    }

    public void registerCustomGlslAnim(String id, int glslAnimId, float durationSeconds) {
        if (glslAnimId < 1 || glslAnimId > AnimationTransport.MAX_ANIMATION_ID) {
            throw new IllegalArgumentException("At most " + AnimationTransport.MAX_ANIMATION_ID + " custom GLSL animations fit in the transport");
        }
        if (!Float.isFinite(durationSeconds) || durationSeconds < 0f || durationSeconds > 1.2f) {
            throw new IllegalArgumentException("Custom GLSL duration must be between 0 and 1.2 seconds");
        }
        String key = id.toLowerCase();
        customAnimIds.put(key, glslAnimId);
        customAnimDurations.put(key, durationSeconds);
    }

    public int getCustomGlslAnimId(String id) {
        return customAnimIds.getOrDefault(id.toLowerCase(), 0);
    }

    public float getCustomAnimDuration(String id) {
        return customAnimDurations.getOrDefault(id.toLowerCase(), 0.75f);
    }

    public void setCustomAnimLoop(String id, boolean loop) {
        customAnimLoops.put(id.toLowerCase(Locale.ROOT), loop);
    }

    public boolean isCustomAnimLoop(String id) {
        return customAnimLoops.getOrDefault(id.toLowerCase(Locale.ROOT), false);
    }

    public void registerModelMetadata(String modelName, boolean hasLeftArm, boolean hasRightArm, int defaultAnimId, boolean isIdle) {
        String key = modelName.toLowerCase();
        modelHasLeftArm.put(key, hasLeftArm);
        modelHasRightArm.put(key, hasRightArm);
        if (isIdle) {
            modelDefaultAnimId.put(key, defaultAnimId);
        } else {
            modelDefaultAnimId.putIfAbsent(key, defaultAnimId);
        }
    }

    public boolean modelHasLeftArm(String modelName) {
        return modelHasLeftArm.getOrDefault(modelName.toLowerCase(), true);
    }

    public boolean modelHasRightArm(String modelName) {
        return modelHasRightArm.getOrDefault(modelName.toLowerCase(), true);
    }

    public int getModelDefaultAnimId(String modelName) {
        return modelDefaultAnimId.getOrDefault(modelName.toLowerCase(), 0);
    }

    public boolean hasModel(String name) {
        return modelHasLeftArm.containsKey(name.toLowerCase(Locale.ROOT));
    }

    public java.util.Set<String> getPlayableAnimationIds() {
        java.util.Set<String> ids = new java.util.TreeSet<>(customAnimIds.keySet());
        ids.addAll(java.util.Set.of("idle", "swing", "attack"));
        return java.util.Collections.unmodifiableSet(ids);
    }

    public String getModelDefaultAnimation(String model) {
        int id = getModelDefaultAnimId(model);
        return customAnimIds.entrySet().stream()
                .filter(e -> e.getValue() == id && e.getKey().startsWith(model + ":"))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    public void replaceCompiledAnimations(AnimationEngine compiled) {
        animations.keySet().removeAll(customAnimIds.keySet());
        customAnimIds.clear();
        customAnimDurations.clear();
        customAnimLoops.clear();
        modelHasLeftArm.clear();
        modelHasRightArm.clear();
        modelDefaultAnimId.clear();
        customAnimIds.putAll(compiled.customAnimIds);
        customAnimDurations.putAll(compiled.customAnimDurations);
        customAnimLoops.putAll(compiled.customAnimLoops);
        modelHasLeftArm.putAll(compiled.modelHasLeftArm);
        modelHasRightArm.putAll(compiled.modelHasRightArm);
        modelDefaultAnimId.putAll(compiled.modelDefaultAnimId);
    }

    public boolean hasAnimation(String id) {
        return animations.containsKey(id.toLowerCase());
    }

    public java.util.Set<String> getAnimationIds() {
        return java.util.Collections.unmodifiableSet(animations.keySet());
    }

    public void clearPlayerState(UUID playerId) {
        motions.remove(playerId);
    }

    public FPVPose evaluatePose(Player player, String animationId, float timeSeconds, boolean loop, float deltaSeconds) {
        FPVAnimation anim = animations.get(animationId.toLowerCase());
        FPVPose basePose = anim != null ? anim.sample(timeSeconds, loop) : FPVPose.DEFAULT_IDLE;

        ProceduralMotion motion = motions.computeIfAbsent(player.getUniqueId(), id -> new ProceduralMotion());
        double vx = player.getVelocity().getX();
        double vz = player.getVelocity().getZ();
        float horizontalSpeed = (float) Math.sqrt(vx * vx + vz * vz);

        BoneTransform proceduralOffset = motion.update(
                player.getLocation().getYaw(),
                player.getLocation().getPitch(),
                horizontalSpeed,
                deltaSeconds
        );
        return basePose.addOffset(proceduralOffset);
    }

    private void registerDefaults() {
        FPVAnimation idle = new FPVAnimation("idle", 2.0f);
        idle.leftArm().addKeyframe(0f, FPVPose.DEFAULT_IDLE.leftArm());
        idle.rightArm().addKeyframe(0f, FPVPose.DEFAULT_IDLE.rightArm());
        idle.mainItem().addKeyframe(0f, FPVPose.DEFAULT_IDLE.mainItem());
        idle.offItem().addKeyframe(0f, FPVPose.DEFAULT_IDLE.offItem());
        registerAnimation(idle);

        FPVAnimation swing = new FPVAnimation("swing", 0.35f);
        swing.rightArm().addKeyframe(0.0f, FPVPose.DEFAULT_IDLE.rightArm());
        swing.rightArm().addKeyframe(0.12f, BoneTransform.of(0.18f, -0.26f, -0.62f, 45f, -35f, 20f, 0.25f, 0.75f, 0.25f));
        swing.rightArm().addKeyframe(0.35f, FPVPose.DEFAULT_IDLE.rightArm());
        swing.mainItem().addKeyframe(0.0f, FPVPose.DEFAULT_IDLE.mainItem());
        swing.mainItem().addKeyframe(0.12f, BoneTransform.of(0.18f, -0.18f, -0.78f, 65f, -25f, 15f, 0.45f, 0.45f, 0.45f));
        swing.mainItem().addKeyframe(0.35f, FPVPose.DEFAULT_IDLE.mainItem());
        registerAnimation(swing);

        FPVAnimation inspect = new FPVAnimation("inspect", 1.8f);
        inspect.rightArm().addKeyframe(0.0f, FPVPose.DEFAULT_IDLE.rightArm());
        inspect.rightArm().addKeyframe(0.5f, BoneTransform.of(0.12f, -0.28f, -0.58f, -25f, 35f, -20f, 0.25f, 0.75f, 0.25f));
        inspect.rightArm().addKeyframe(1.3f, BoneTransform.of(0.12f, -0.28f, -0.58f, -25f, 35f, -20f, 0.25f, 0.75f, 0.25f));
        inspect.rightArm().addKeyframe(1.8f, FPVPose.DEFAULT_IDLE.rightArm());
        inspect.mainItem().addKeyframe(0.0f, FPVPose.DEFAULT_IDLE.mainItem());
        inspect.mainItem().addKeyframe(0.5f, BoneTransform.of(0.08f, -0.18f, -0.62f, -10f, 55f, -25f, 0.45f, 0.45f, 0.45f));
        inspect.mainItem().addKeyframe(1.3f, BoneTransform.of(0.08f, -0.18f, -0.62f, -10f, 55f, -25f, 0.45f, 0.45f, 0.45f));
        inspect.mainItem().addKeyframe(1.8f, FPVPose.DEFAULT_IDLE.mainItem());
        registerAnimation(inspect);
    }
}
