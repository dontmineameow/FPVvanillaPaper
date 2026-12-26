package com.fpv.rig;

import com.fpv.animation.AnimationEngine;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages PlayerFPVRig lifecycles across player events.
 */
public final class FPVRigManager implements Listener {

    private final Plugin plugin;
    private final AnimationEngine animationEngine;
    private final Map<UUID, PlayerFPVRig> rigs = new ConcurrentHashMap<>();

    public FPVRigManager(Plugin plugin, AnimationEngine animationEngine) {
        this.plugin = plugin;
        this.animationEngine = animationEngine;
    }

    public PlayerFPVRig getOrCreateRig(Player player) {
        return rigs.computeIfAbsent(player.getUniqueId(), id -> new PlayerFPVRig(plugin, player, animationEngine));
    }

    public void tickAll(float deltaSeconds) {
        for (PlayerFPVRig rig : rigs.values()) {
            rig.tick(deltaSeconds);
        }
    }

    public void shutdown() {
        for (PlayerFPVRig rig : rigs.values()) {
            rig.destroyBones();
        }
        rigs.clear();
    }

    public void onModelsReloaded() {
        rigs.values().forEach(PlayerFPVRig::onModelsReloaded);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        PlayerFPVRig rig = rigs.remove(event.getPlayer().getUniqueId());
        if (rig != null) {
            rig.destroyBones();
        }
        animationEngine.clearPlayerState(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        PlayerFPVRig rig = rigs.get(event.getPlayer().getUniqueId());
        if (rig != null && rig.isEnabled()) {
            rig.setEnabled(false);
            rig.setEnabled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        PlayerFPVRig rig = rigs.get(event.getEntity().getUniqueId());
        if (rig != null) {
            rig.destroyBones();
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        PlayerFPVRig rig = rigs.get(event.getPlayer().getUniqueId());
        if (rig != null && rig.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                rig.setEnabled(false);
                rig.setEnabled(true);
            });
        }
    }

    @EventHandler
    public void onItemHeld(PlayerItemHeldEvent event) {
        PlayerFPVRig rig = rigs.get(event.getPlayer().getUniqueId());
        if (rig != null && rig.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, rig::syncHeldItems);
        }
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        PlayerFPVRig rig = rigs.get(event.getPlayer().getUniqueId());
        if (rig != null && rig.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, rig::syncHeldItems);
        }
    }

    @EventHandler
    public void onArmSwing(PlayerAnimationEvent event) {
        PlayerFPVRig rig = rigs.get(event.getPlayer().getUniqueId());
        if (rig != null && rig.isEnabled()) {
            boolean offHand = event.getAnimationType() == PlayerAnimationType.OFF_ARM_SWING;
            rig.triggerSwing(offHand);
        }
    }
}
