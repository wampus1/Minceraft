package com.minceraft.cave;

import com.minceraft.config.ModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cave-ins at the top disturbance threshold. Natural ceiling blocks crack for 1.5 s, then fall; most shatter on
 * landing. Never ore, player-placed blocks, anything within 3 of a player-placed full block, or a 1-wide tunnel
 * a player is standing in. Blocks fall faster the longer the player stays.
 */
public final class Collapse {
    private static final int CRACK_TICKS = 30;
    private static final Map<UUID, long[]> STATES = new HashMap<>(); // [since, nextAt]
    private static final List<Crack> CRACKS = new ArrayList<>();
    private static final List<FallingBlockEntity> SHATTER = new ArrayList<>();
    private static int nextId = 0x4D430000;

    private record Crack(ServerLevel level, BlockPos pos, BlockState state, long start, int id, int duration) {}

    private Collapse() {}

    /**
     * Called every 10 ticks for a player at or above the collapse threshold: 1 crack every half second at first,
     * up to 4 after a minute, often in clusters.
     */
    static void tickPlayer(ServerPlayer p, long now) {
        if (!ModConfig.get().caving.collapseEnabled) return;
        long[] st = STATES.computeIfAbsent(p.getUUID(), k -> new long[]{now, now});
        int count = 1 + (int) Math.min(3, (now - st[0]) / 400);
        for (int i = 0; i < count; i++) tryCrack((ServerLevel) p.level(), p, p.getRandom());
    }

    static void stop(ServerPlayer p) { STATES.remove(p.getUUID()); }

    public static boolean isNatural(BlockState s) {
        return (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.CALCITE)
                || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.CLAY) || s.is(Blocks.COBBLED_DEEPSLATE))
                && Ores.baseValue(s) == 0;
    }

    /** Can this ceiling block (with air under it) collapse? */
    public static boolean canFall(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!isNatural(s) || PlacedBlocks.isPlaced(level, pos)) return false;
        if (!level.getBlockState(pos.below()).isAir()) return false;
        if (PlacedBlocks.anyPlacedNear(level, pos, 3)) return false;
        BlockPos air = pos.below();
        boolean narrowX = solid(level, air.east()) && solid(level, air.west());
        boolean narrowZ = solid(level, air.north()) && solid(level, air.south());
        if (narrowX || narrowZ) {
            for (ServerPlayer p : level.players()) {
                if (p.blockPosition().distManhattan(air) <= 4) return false;
            }
        }
        for (Crack c : CRACKS) if (c.pos.equals(pos)) return false;
        return true;
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    private static void tryCrack(ServerLevel level, ServerPlayer p, RandomSource r) {
        int radius = ModConfig.get().caving.collapseRadius;
        int extra = com.minceraft.boon.Boons.crackBonusTicks(p);
        for (int attempt = 0; attempt < 24; attempt++) {
            // nearer spots are likelier: the room the player is in, not rock 20 blocks into a wall
            double d = radius * Math.sqrt(r.nextDouble()) * (r.nextFloat() < 0.5f ? 0.5 : 1.0);
            double a = r.nextDouble() * Math.PI * 2;
            int x = p.getBlockX() + (int) Math.round(Math.cos(a) * d);
            int z = p.getBlockZ() + (int) Math.round(Math.sin(a) * d);
            BlockPos ceiling = findCeiling(level, new BlockPos(x, p.getBlockY(), z));
            if (ceiling == null || !canFall(level, ceiling)) continue;
            crack(level, ceiling, extra, 0);
            // rock rarely falls alone: neighbours of the crack go too, a little later
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos n = ceiling.relative(dir);
                if (r.nextFloat() < 0.35f && canFall(level, n)) crack(level, n, extra, 4 + r.nextInt(12));
            }
            return;
        }
    }

    private static void crack(ServerLevel level, BlockPos pos, int extra, int delay) {
        CRACKS.add(new Crack(level, pos, level.getBlockState(pos), level.getGameTime() + delay, nextId++, CRACK_TICKS + extra));
    }

    /**
     * A roof block over open floor in this column: an air cell with floor under it within a few blocks of the
     * player's height, then up through open air (at least 3 tall) to the first solid block.
     */
    public static BlockPos findCeiling(ServerLevel level, BlockPos start) {
        if (!level.isLoaded(start)) return null;
        int best = Integer.MAX_VALUE;
        BlockPos floorAir = null;
        for (int dy = -5; dy <= 5; dy++) {
            BlockPos air = start.above(dy);
            if (isOpen(level, air) && solid(level, air.below()) && Math.abs(dy) < best) { best = Math.abs(dy); floorAir = air; }
        }
        if (floorAir == null) return null;
        for (int h = 1; h <= 24; h++) {
            BlockPos up = floorAir.above(h);
            if (isOpen(level, up)) continue;
            return h >= 3 && solid(level, up) ? up : null;
        }
        return null;
    }

    private static boolean isOpen(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).isAir();
    }

    public static void tick(MinecraftServer server) {
        if (!CRACKS.isEmpty()) {
            Iterator<Crack> it = CRACKS.iterator();
            while (it.hasNext()) {
                Crack c = it.next();
                long age = c.level.getGameTime() - c.start;
                if (age < 0) continue;
                if (!c.level.getBlockState(c.pos).equals(c.state)) {
                    c.level.destroyBlockProgress(c.id, c.pos, -1);
                    it.remove();
                    continue;
                }
                if (age < c.duration) {
                    c.level.destroyBlockProgress(c.id, c.pos, (int) (age * 10 / c.duration));
                    if (age % 5 == 0) {
                        c.level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, c.state),
                                c.pos.getX() + 0.5, c.pos.getY() - 0.05, c.pos.getZ() + 0.5, 3, 0.3, 0, 0.3, 0);
                    }
                    if (age == 0) c.level.playSound(null, c.pos, c.state.getSoundType().getHitSound(), SoundSource.BLOCKS, 1f, 0.5f);
                } else {
                    c.level.destroyBlockProgress(c.id, c.pos, -1);
                    it.remove();
                    drop(c.level, c.pos, c.state);
                }
            }
        }
        if (!SHATTER.isEmpty()) {
            Iterator<FallingBlockEntity> it = SHATTER.iterator();
            while (it.hasNext()) {
                FallingBlockEntity f = it.next();
                if (!f.isRemoved()) continue;
                it.remove();
                ServerLevel level = (ServerLevel) f.level();
                BlockState s = f.getBlockState();
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), f.getX(), f.getY() + 0.3, f.getZ(), 30, 0.4, 0.3, 0.4, 0.1);
                level.playSound(null, f.blockPosition(), s.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.2f, 0.7f);
            }
        }
    }

    private static void drop(ServerLevel level, BlockPos pos, BlockState state) {
        FallingBlockEntity f = FallingBlockEntity.fall(level, pos, state);
        f.setHurtsEntities(1.5f, 4);
        f.dropItem = false;
        if (level.getRandom().nextFloat() < 0.8f) {
            f.disableDrop();
            SHATTER.add(f);
        }
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < 100) Disturbance.shake(p, 0.4f);
        }
    }

    public static void clear() {
        STATES.clear();
        CRACKS.clear();
        SHATTER.clear();
    }

    public static int crackCount() { return CRACKS.size(); }
}
