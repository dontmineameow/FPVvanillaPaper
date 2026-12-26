package com.fpv;

import com.fpv.animation.AnimationEngine;
import com.fpv.animation.FPVAnimation;
import com.fpv.api.FPVApi;
import com.fpv.api.FPVSession;
import com.fpv.command.FPVCommand;
import com.fpv.pack.FpvMcCompiler;
import com.fpv.rig.FPVRigManager;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Main entry point for the FPVvanilla Paper plugin.
 */
public final class FPVPlugin extends JavaPlugin implements FPVApi.Provider {

    private AnimationEngine animationEngine;
    private FPVRigManager rigManager;
    private FpvMcCompiler compiler;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.animationEngine = new AnimationEngine();
        this.compiler = new FpvMcCompiler(this, animationEngine);
        if (this.compiler.compileAndDeploy() < 0) {
            getLogger().warning("Model compilation failed; custom models are unavailable until a successful /fpv reload.");
        }

        this.rigManager = new FPVRigManager(this, animationEngine);

        FPVApi.setProvider(this);
        getServer().getPluginManager().registerEvents(rigManager, this);

        // 20 TPS tick loop (0.05s per tick)
        getServer().getScheduler().runTaskTimer(this, () -> rigManager.tickAll(0.05f), 1L, 1L);

        registerCommand("fpv", "Manage First-Person View system", new FPVCommand(this, rigManager, animationEngine));

        getLogger().info("FPVvanilla enabled! Ready for Minecraft 26.3 Core Shader FPV.");
    }

    @Override
    public void onDisable() {
        if (rigManager != null) {
            rigManager.shutdown();
        }
    }

    public FpvMcCompiler getCompiler() {
        return compiler;
    }

    @Override
    public FPVSession getSession(Player player) {
        return rigManager.getOrCreateRig(player);
    }

    @Override
    public void registerAnimation(FPVAnimation animation) {
        throw new UnsupportedOperationException("Java pose animations are no longer rendered; export a .fpvmc GLSL animation instead");
    }
}
