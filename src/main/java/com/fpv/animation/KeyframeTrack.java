package com.fpv.animation;

import com.fpv.api.BoneTransform;

import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * Stores time-indexed BoneTransform keyframes and interpolates between them.
 */
public final class KeyframeTrack {

    private final NavigableMap<Float, BoneTransform> keyframes = new TreeMap<>();

    public void addKeyframe(float timeSeconds, BoneTransform transform) {
        keyframes.put(Math.max(0f, timeSeconds), transform);
    }

    public BoneTransform evaluate(float timeSeconds, BoneTransform fallback) {
        if (keyframes.isEmpty()) {
            return fallback;
        }
        Map.Entry<Float, BoneTransform> floor = keyframes.floorEntry(timeSeconds);
        Map.Entry<Float, BoneTransform> ceil = keyframes.ceilingEntry(timeSeconds);

        if (floor == null) {
            return ceil.getValue();
        }
        if (ceil == null || floor.getKey().equals(ceil.getKey())) {
            return floor.getValue();
        }

        float span = ceil.getKey() - floor.getKey();
        float alpha = span > 0f ? (timeSeconds - floor.getKey()) / span : 0f;
        return floor.getValue().lerp(ceil.getValue(), alpha);
    }
}
