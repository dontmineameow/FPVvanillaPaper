package com.fpv.command;

import com.fpv.FPVPlugin;
import com.fpv.animation.AnimationEngine;
import com.fpv.rig.FPVRigManager;
import com.fpv.rig.PlayerFPVRig;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;

/**
 * Handles /fpv <toggle|play|stop|reload> commands via Paper's BasicCommand API.
 */
public final class FPVCommand implements BasicCommand {

    private final FPVPlugin plugin;
    private final FPVRigManager rigManager;
    private final AnimationEngine animationEngine;

    public FPVCommand(FPVPlugin plugin, FPVRigManager rigManager, AnimationEngine animationEngine) {
        this.plugin = plugin;
        this.rigManager = rigManager;
        this.animationEngine = animationEngine;
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        CommandSender sender = stack.getSender();
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can use FPV commands.", NamedTextColor.RED));
            return;
        }

        if (args.length == 0) {
            player.sendMessage(Component.text("Usage: /fpv <toggle|display <model>|play <anim>|stop|reload>", NamedTextColor.YELLOW));
            return;
        }

        PlayerFPVRig rig = rigManager.getOrCreateRig(player);
        switch (args[0].toLowerCase()) {
            case "toggle" -> {
                boolean next = !rig.isEnabled();
                rig.setEnabled(next);
                player.sendMessage(Component.text("FPV mode " + (next ? "enabled" : "disabled") + ".", next ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            }
            case "display" -> {
                if (args.length < 2) {
                    player.sendMessage(Component.text("Usage: /fpv display <model>", NamedTextColor.YELLOW));
                    return;
                }
                try {
                    rig.displayModel(args[1]);
                } catch (IllegalArgumentException e) {
                    player.sendMessage(Component.text(e.getMessage(), NamedTextColor.RED));
                    return;
                }
                player.sendMessage(Component.text("Displaying FPV model: " + args[1] + " (idle loop)", NamedTextColor.GREEN));
            }
            case "play" -> {
                if (args.length < 2) {
                    player.sendMessage(Component.text("Usage: /fpv play <idle|attack|swing|model:animation>", NamedTextColor.YELLOW));
                    return;
                }
                String animId = args[1];
                if (!rig.canPlayAnimation(animId)) {
                    player.sendMessage(Component.text("Unsupported animation: " + animId + ". Export a GLSL animation first.", NamedTextColor.RED));
                    return;
                }
                if (!rig.isEnabled()) {
                    rig.setEnabled(true);
                }
                String resolvedId = rig.resolveAnimationId(animId);
                boolean loop = resolvedId.equals("idle") || animationEngine.isCustomAnimLoop(resolvedId);
                rig.playAnimation(animId, loop);
                player.sendMessage(Component.text("Playing FPV animation: " + animId, NamedTextColor.GREEN));
            }
            case "stop" -> {
                rig.stopAnimation();
                player.sendMessage(Component.text("Stopped FPV animation.", NamedTextColor.GRAY));
            }
            case "reload" -> {
                if (!player.hasPermission("fpv.admin")) {
                    player.sendMessage(Component.text("No permission.", NamedTextColor.RED));
                    return;
                }
                plugin.reloadConfig();
                int count = plugin.getCompiler().compileAndDeploy();
                if (count < 0) {
                    player.sendMessage(Component.text("Compilation failed. Previous compiled animations remain active; see server log.", NamedTextColor.RED));
                    return;
                }
                rigManager.onModelsReloaded();
                player.sendMessage(Component.text("FPVvanilla reloaded & compiled " + count + " .fpvmc file(s).", NamedTextColor.GREEN));
            }
            default -> player.sendMessage(Component.text("Unknown subcommand.", NamedTextColor.RED));
        }
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (args.length <= 1) {
            return List.of("toggle", "display", "play", "stop", "reload");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("display")) {
            return animationEngine.getPlayableAnimationIds().stream()
                    .filter(id -> id.contains(":"))
                    .map(id -> id.substring(0, id.indexOf(':')))
                    .distinct()
                    .sorted()
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("play")) {
            return animationEngine.getPlayableAnimationIds().stream().sorted().toList();
        }
        return List.of();
    }

    @Override
    public String permission() {
        return "fpv.use";
    }
}
