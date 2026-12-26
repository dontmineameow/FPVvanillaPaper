package com.fpv.api;

import com.fpv.animation.FPVAnimation;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Public entry point for external plugins to interact with FPVvanilla.
 */
public final class FPVApi {

    private static Provider provider;

    private FPVApi() {
    }

    public static void setProvider(Provider apiProvider) {
        provider = Objects.requireNonNull(apiProvider, "apiProvider");
    }

    public static @Nullable FPVSession getSession(Player player) {
        return provider != null ? provider.getSession(player) : null;
    }

    /** @deprecated Java pose animations are not rendered by the GLSL rig. Export a .fpvmc instead. */
    @Deprecated
    public static void registerAnimation(FPVAnimation animation) {
        throw new UnsupportedOperationException("Java pose animations are no longer rendered; export a .fpvmc GLSL animation instead");
    }

    public interface Provider {
        @Nullable FPVSession getSession(Player player);

        void registerAnimation(FPVAnimation animation);
    }
}
