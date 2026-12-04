package com.minceraft.client;

import com.minceraft.cloud.CloudBoots;
import com.minceraft.registry.ModItems;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/**
 * Walking on air in Cloud Boots, done where the player's movement is decided: on their own client. Near a Cloud
 * Block, unless sneaking, a fall stops at the next whole block level and the player is treated as standing there
 * (walking speed, can jump). Sneak to drop down a level.
 */
public final class CloudWalk {
    private static long checkedAt = Long.MIN_VALUE;
    private static boolean near;

    private CloudWalk() {}

    public static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(CloudWalk::tick);
    }

    private static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused()) return;
        if (!p.getItemBySlot(EquipmentSlot.FEET).is(ModItems.CLOUD_BOOTS)) { near = false; return; }
        long now = mc.level.getGameTime();
        if (now - checkedAt >= 10 || now < checkedAt) {
            near = CloudBoots.nearCloud(mc.level, p.blockPosition());
            checkedAt = now;
        }
        if (!near || p.isShiftKeyDown() || p.getAbilities().flying || p.isFallFlying() || p.isInWater() || p.isInLava()
                || p.onClimbable() || p.isPassenger() || p.isSpectator()) return;
        hold(p);
    }

    /** Stop a fall at the whole block level at or just below the feet, and stand there. */
    static void hold(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement();
        if (p.onGround() || v.y > 0) return;
        double y = p.getY();
        double level = Math.floor(y + 1e-4);
        if (y + v.y > level) return; // still above the level this tick: let it come down to it
        p.setDeltaMovement(v.x, level - y, v.z);
        if (y - level < 1e-3) p.setOnGround(true);
        p.resetFallDistance();
    }
}
