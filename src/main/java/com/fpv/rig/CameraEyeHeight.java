package com.fpv.rig;

/** Per-rig estimate of Camera.tick's 26.3 eye-height filter (not animation state).
 * Client prediction, packet latency and render partial ticks cannot be reproduced here.
 */
final class CameraEyeHeight {
    private double height;

    void reset(double eyeHeight) {
        height = eyeHeight;
    }

    double tick(double targetEyeHeight) {
        height += (targetEyeHeight - height) * .5;
        return height;
    }
}
