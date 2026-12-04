package com.minceraft.cave;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;

/** How much disturbance mining an ore causes. */
public final class Ores {
    private Ores() {}

    /** Base value: coal/copper/nether ores 1; iron/redstone/lapis 2; gold 3; emerald 5; diamond/debris 8. 0 = not an ore. */
    public static int baseValue(BlockState state) {
        String p = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (p.equals("ancient_debris")) return 8;
        if (!p.endsWith("_ore")) return 0;
        if (p.contains("diamond")) return 8;
        if (p.contains("emerald")) return 5;
        if (p.contains("nether_gold") || p.contains("quartz")) return 1;
        if (p.contains("gold")) return 3;
        if (p.contains("iron") || p.contains("redstone") || p.contains("lapis")) return 2;
        if (p.contains("coal") || p.contains("copper")) return 1;
        return 1;
    }

    /** Full disturbance for breaking this ore: value x depth x exposure x light. */
    public static double disturbance(Level level, BlockPos pos, BlockState state) {
        int base = baseValue(state);
        if (base == 0) return 0;
        double depth = 1.0 + Math.clamp(-pos.getY() / 64.0, 0.0, 1.0);
        boolean exposed = false;
        int light = 0;
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            BlockState ns = level.getBlockState(n);
            if (ns.isAir() || !ns.getFluidState().isEmpty()) {
                exposed = true;
                light = Math.max(light, level.getBrightness(LightLayer.BLOCK, n));
            }
        }
        double exposure = exposed ? 1.0 : 1.5;
        double lightFactor = 1.0 - 0.4 * light / 15.0;
        return base * depth * exposure * lightFactor;
    }
}
