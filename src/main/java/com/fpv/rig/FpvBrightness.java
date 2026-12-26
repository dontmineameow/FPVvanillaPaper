package com.fpv.rig;

import org.bukkit.entity.Display;

/** Brightness carries payload only. Identity is carried by Display geometry translation.
 * 26.3 DisplayRenderer strips all non-payload brightness bits before submitting vertices.
 */
public final class FpvBrightness {
    private FpvBrightness() {}

    static int pack(int phase, int sky) {
        if (phase < 0 || phase > 15 || sky < 0 || sky > 15) {
            throw new IllegalArgumentException("FPV brightness payload must be 0..15 per channel");
        }
        return (phase << 4) | (sky << 20);
    }

    static void set(Display display, int phase, int sky) {
        pack(phase, sky); // Validate before indexing the cache.
        display.setBrightness(new Display.Brightness(phase, sky));
    }
}
