package com.fpv.animation;

/** Shared CPU contract for banked geometry markers plus the existing light payload.
 * Three custom slots per bank, 32 banks. Vanilla (id 0) is bank 0 only.
 */
public final class AnimationTransport {
    public static final int BANK_COUNT = 32;
    public static final int SLOTS_PER_BANK = 3;
    public static final int MAX_ANIMATION_ID = BANK_COUNT * SLOTS_PER_BANK;
    public static final float BANK_STRIDE = 16f;

    private AnimationTransport() {}

    public static int bank(int animationId) {
        validate(animationId);
        return animationId == 0 ? 0 : (animationId - 1) / SLOTS_PER_BANK;
    }

    public static int slot(int animationId) {
        validate(animationId);
        return animationId == 0 ? 0 : (animationId - 1) % SLOTS_PER_BANK + 1;
    }

    public static void validate(int animationId) {
        if (animationId < 0 || animationId > MAX_ANIMATION_ID) {
            throw new IllegalArgumentException("Animation ID must be 0.." + MAX_ANIMATION_ID);
        }
    }
}
