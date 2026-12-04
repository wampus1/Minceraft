package com.minceraft.boss;

import com.minceraft.registry.ModBlocks;
import com.minceraft.registry.ModItems;
import com.mojang.math.Transformation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Boss vaults. The first time a player walks into a trial chamber, a vault hall is dug in beside it (see
 * {@link VaultArena}) with a corridor from the chamber to a portcullis. A Boss Key in the lock (or on the bars) raises
 * the gate and lights the hall bulb by bulb; when someone steps in, a summoning ritual draws soul fire into the
 * circle, the gate slams down and the Wither bursts out of it. The hall stays sealed until the Wither dies (the gate
 * rises again) or every fighter is dead; then the hall restores itself and the gate waits for the next key.
 */
public final class VaultFights {
    public static final String BOSS_TAG = "minceraft.vault_boss";
    public static final String MINION_TAG = "minceraft.vault_minion";
    private static final Map<Integer, Fight> FIGHTS = new HashMap<>();
    private static final Map<String, Long> RETRY = new HashMap<>();
    private static final int MAX_BULLETS = 90, MAX_DEPTH = 24, GATE_OPEN = 40, GATE_SLAM = 6, RITUAL = 90, WAIT = 600, LINGER = 200;
    static final double BASE_HEALTH = 600, PER_PLAYER = 0.5;

    private VaultFights() {}

    // ---------------- where a chamber's vault goes ----------------

    /** Called every 40 ticks per player in the Overworld: give the trial chamber they're in a vault if it has none. */
    static void checkChamber(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.level();
        StructureStart start = level.structureManager().getStructureWithPieceAt(p.blockPosition(), h -> h.is(BuiltinStructures.TRIAL_CHAMBERS));
        if (start == null || !start.isValid() || start.getPieces().isEmpty()) return;
        VaultData data = VaultData.get(level.getServer());
        String key = Long.toString(start.getChunkPos().pack());
        VaultData.Entry old = data.get(key);
        if (old != null && old.built()) return;
        long now = level.getGameTime();
        if (now < RETRY.getOrDefault(key, 0L)) return;
        Plan plan = plan(level, start.getBoundingBox(), data);
        if (plan == null) { RETRY.put(key, now + 200); return; } // try again when more of it is loaded
        if (old != null && level.getBlockState(old.gatePos()).is(ModBlocks.BOSS_VAULT_GATE)) {
            level.setBlock(old.gatePos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL); // a gate from before vaults had halls
        }
        create(level, key, plan);
    }

    /** Where a hall goes: its centre floor block, which way its gate faces, and its corridor's length. */
    public record Plan(BlockPos origin, Direction toGate, int corridor) {}

    public static VaultData.Entry create(ServerLevel level, String key, Plan plan) {
        VaultArena.build(level, plan.origin(), plan.toGate());
        VaultArena.corridor(level, plan.origin(), plan.toGate(), plan.corridor());
        return VaultData.get(level.getServer()).add(key, plan.origin(), plan.toGate(), plan.corridor());
    }

    /**
     * Find the walkable spot nearest an edge of the chamber's bounds (the shortest corridor) where a hall fits just
     * outside that edge: loaded, under solid ground, clear of other vaults.
     */
    static Plan plan(ServerLevel level, BoundingBox box, VaultData data) {
        Plan best = null;
        int bestDepth = MAX_DEPTH + 1;
        for (Direction out : Direction.Plane.HORIZONTAL) {
            boolean xAxis = out.getAxis() == Direction.Axis.X;
            int edge = switch (out) { case EAST -> box.maxX(); case WEST -> box.minX(); case SOUTH -> box.maxZ(); default -> box.minZ(); };
            int latMin = xAxis ? box.minZ() : box.minX(), latMax = xAxis ? box.maxZ() : box.maxX();
            for (int lat = latMin + 2; lat <= latMax - 2; lat += 2) {
                for (int y = box.minY() + 1; y <= box.maxY() - 3; y++) {
                    for (int k = 0; k < bestDepth; k++) {
                        int a = edge - (xAxis ? out.getStepX() : out.getStepZ()) * k;
                        BlockPos s = xAxis ? new BlockPos(a, y, lat) : new BlockPos(lat, y, a);
                        if (!level.isLoaded(s)) break;
                        if (!level.getBlockState(s).isAir()) continue;
                        if (!level.getBlockState(s.above()).isAir() || !level.getBlockState(s.above(2)).isAir()
                                || !level.getBlockState(s.below()).isFaceSturdy(level, s.below(), Direction.UP)) continue;
                        Plan p = fit(level, s, out, k, data);
                        if (p != null) { best = p; bestDepth = k; }
                        break;
                    }
                }
            }
        }
        return best;
    }

    private static Plan fit(ServerLevel level, BlockPos s, Direction out, int depth, VaultData data) {
        BlockPos wall = s.relative(out, depth + 2);
        BlockPos origin = wall.relative(out, VaultArena.WALL).below();
        BoundingBox shell = VaultArena.shell(origin);
        if (shell.minY() < level.getMinY() + 3) return null;
        for (int cx = shell.minX() >> 4; cx <= shell.maxX() >> 4; cx++)
            for (int cz = shell.minZ() >> 4; cz <= shell.maxZ() >> 4; cz++) if (!level.hasChunk(cx, cz)) return null;
        int[][] probes = {{shell.minX(), shell.minZ()}, {shell.maxX(), shell.minZ()}, {shell.minX(), shell.maxZ()}, {shell.maxX(), shell.maxZ()}, {origin.getX(), origin.getZ()}};
        for (int[] q : probes) if (level.getHeight(Heightmap.Types.OCEAN_FLOOR, q[0], q[1]) < shell.maxY() + 4) return null;
        BoundingBox room = shell.inflatedBy(4);
        for (VaultData.Entry e : data.all()) if (e.built() && VaultArena.shell(e.originPos()).intersects(room)) return null;
        return new Plan(origin, out.getOpposite(), depth + 1);
    }

    // ---------------- the gate ----------------

    /** A Boss Key used on the lock or the bars of the vault at {@code pos}. */
    public static void useKey(ServerLevel level, BlockPos pos, ServerPlayer opener, ItemStack key) {
        VaultData.Entry e = VaultData.get(level.getServer()).at(pos);
        if (e == null) { com.minceraft.util.Fx.deny(opener, Vec3.atCenterOf(pos)); return; }
        if (FIGHTS.containsKey(e.arena())) { rattle(opener, pos); return; } // someone's inside: the gate holds
        if (!opener.isCreative()) key.shrink(1);
        Fight f = new Fight(level, e);
        FIGHTS.put(e.arena(), f);
        f.awaken();
    }

    /** Bare hands on the gate: it's locked. The chains rattle and the keyhole flares soul-blue, hinting what fits. */
    static void rattle(ServerPlayer p, BlockPos pos) {
        com.minceraft.util.Fx.locked(p, Vec3.atCenterOf(pos));
        VaultData.Entry e = VaultData.get(p.level().getServer()).at(pos);
        Vec3 lock = e == null ? Vec3.atCenterOf(pos) : Vec3.atCenterOf(e.gatePos()).add(Vec3.atLowerCornerOf(e.toGate().getUnitVec3i()).scale(0.6));
        com.minceraft.util.Fx.see(p, ParticleTypes.SOUL_FIRE_FLAME, lock, 8, 0.15, 0.02);
        com.minceraft.util.Fx.hear(p, SoundEvents.CHAIN_HIT, Vec3.atCenterOf(pos), 1f, 0.6f);
    }

    static boolean gateShut(ServerLevel level, VaultData.Entry e) {
        return level.getBlockState(VaultArena.gate(e.originPos(), e.toGate()).get(1)).is(ModBlocks.VAULT_PORTCULLIS);
    }

    /** The portcullis grinds up into the wall over {@code ticks}, its chains clanking. */
    static void openGate(ServerLevel level, VaultData.Entry e, int ticks) {
        List<BlockPos> gate = VaultArena.gate(e.originPos(), e.toGate());
        BlockState bars = VaultArena.portcullis(e.toGate());
        for (BlockPos p : gate) {
            if (!level.getBlockState(p).is(ModBlocks.VAULT_PORTCULLIS)) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            slide(level, p, bars, 0, VaultArena.GATE_H + 0.2f, ticks);
        }
        BlockPos mid = gate.get(1);
        level.playSound(null, mid, SoundEvents.VAULT_OPEN_SHUTTER, SoundSource.BLOCKS, 2f, 0.6f);
        level.playSound(null, mid, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.5f, 0.5f);
        for (int t = 0; t < ticks; t += 6) {
            VaultWards.later(level, t, () -> {
                level.playSound(null, mid.above(VaultArena.GATE_H), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.2f, 0.5f + level.getRandom().nextFloat() * 0.2f);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.TUFF_BRICKS.defaultBlockState()),
                        mid.getX() + 0.5, mid.getY() + VaultArena.GATE_H - 0.6, mid.getZ() + 0.5, 6, 0.9, 0.1, 0.9, 0.05);
            });
        }
        level.sendParticles(ParticleTypes.DUST_PLUME, mid.getX() + 0.5, mid.getY() - 0.4, mid.getZ() + 0.5, 12, 0.9, 0.05, 0.9, 0.02);
    }

    /** The portcullis drops: slowly, or slammed down in {@link #GATE_SLAM} ticks with a crash that shakes the hall. */
    static void closeGate(ServerLevel level, VaultData.Entry e, int ticks) {
        List<BlockPos> gate = VaultArena.gate(e.originPos(), e.toGate());
        BlockState bars = VaultArena.portcullis(e.toGate());
        for (BlockPos p : gate) slide(level, p, bars, VaultArena.GATE_H + 0.2f, 0, ticks);
        BlockPos mid = gate.get(1);
        if (ticks > GATE_SLAM) level.playSound(null, mid, SoundEvents.VAULT_CLOSE_SHUTTER, SoundSource.BLOCKS, 2f, 0.6f);
        VaultWards.later(level, ticks, () -> {
            Vec3 in = Vec3.atLowerCornerOf(e.toGate().getOpposite().getUnitVec3i());
            for (ServerPlayer pl : level.players()) { // anyone under the bars is shoved clear, into the hall
                for (BlockPos p : gate) if (pl.getBoundingBox().intersects(new AABB(p))) {
                    Vec3 to = Vec3.atBottomCenterOf(gate.get(1)).add(in.scale(1.6));
                    pl.teleportTo(to.x, pl.getY(), to.z);
                    break;
                }
            }
            for (BlockPos p : gate) level.setBlock(p, bars, Block.UPDATE_ALL);
            level.playSound(null, mid, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, ticks <= GATE_SLAM ? 1.6f : 0.7f, 0.5f);
            level.playSound(null, mid, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.5f, 0.5f);
            level.sendParticles(ParticleTypes.DUST_PLUME, mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5, 30, 1.1, 0.1, 1.1, 0.04);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.TUFF_BRICKS.defaultBlockState()),
                    mid.getX() + 0.5, mid.getY() + 0.2, mid.getZ() + 0.5, 30, 1.2, 0.2, 1.2, 0.1);
            if (ticks <= GATE_SLAM) for (ServerPlayer pl : level.players()) {
                if (pl.blockPosition().closerThan(mid, 24)) com.minceraft.cave.Disturbance.shake(pl, 0.6f);
            }
        });
    }

    /** A block display of {@code state} at {@code p}, sliding from {@code fromY} to {@code toY} over {@code ticks}. */
    private static void slide(ServerLevel level, BlockPos p, BlockState state, float fromY, float toY, int ticks) {
        Display.BlockDisplay d = EntityTypes.BLOCK_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        if (d == null) return;
        d.setBlockState(state);
        d.setPos(p.getX(), p.getY(), p.getZ());
        d.setTransformation(new Transformation(new Vector3f(0, fromY, 0), null, null, null));
        VaultWards.spawnFx(level, d, ticks + 2);
        VaultWards.later(level, 1, () -> {
            d.setTransformationInterpolationDelay(0);
            d.setTransformationInterpolationDuration(ticks - 1);
            d.setTransformation(new Transformation(new Vector3f(0, toY, 0), null, null, null));
        });
    }

    /** Light (or douse) the hall's bulbs in a wave rolling away from the gate. */
    static void lamps(ServerLevel level, VaultData.Entry e, boolean on) {
        BlockPos g = e.originPos().relative(e.toGate(), VaultArena.WALL);
        int i = 0;
        for (BlockPos p : VaultArena.lamps(e.originPos(), e.toGate())) {
            int delay = (int) (Math.sqrt(p.distSqr(g)) * (on ? 1.3 : 0.8));
            boolean sound = i++ % 3 == 0;
            VaultWards.later(level, delay, () -> {
                BlockState s = level.getBlockState(p);
                if (!s.is(ModBlocks.VAULT_LAMP) || s.getValue(VaultLampBlock.LIT) == on) return;
                level.setBlock(p, s.setValue(VaultLampBlock.LIT, on), Block.UPDATE_ALL);
                if (sound) level.playSound(null, p, on ? SoundEvents.COPPER_BULB_TURN_ON : SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.BLOCKS, 0.8f, 0.8f);
                if (on) level.sendParticles(ParticleTypes.WAX_OFF, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 4, 0.4, 0.4, 0.4, 0.02);
            });
        }
    }

    // ---------------- running ----------------

    public static Fight fight(int arena) { return FIGHTS.get(arena); }

    /** The fight whose hall holds {@code pos}, if any. */
    public static Fight fightAt(ServerLevel level, BlockPos pos) {
        for (Fight f : FIGHTS.values()) if (f.level == level && VaultArena.shell(f.origin).inflatedBy(2).isInside(pos)) return f;
        return null;
    }

    /** Start a fight straight away (no gate or ritual): for tests and ops. */
    public static Fight startNow(ServerLevel level, VaultData.Entry e, List<ServerPlayer> party) {
        VaultArena.build(level, e.originPos(), e.toGate());
        Fight f = new Fight(level, e);
        FIGHTS.put(e.arena(), f);
        for (ServerPlayer p : party) f.players.add(p.getUUID());
        f.stage = Stage.BATTLE;
        f.spawnBoss();
        return f;
    }

    public static void tick(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        VaultWards.tick(overworld);
        for (ServerPlayer p : overworld.players()) {
            if ((overworld.getGameTime() + p.getId()) % 40 == 0) checkChamber(p);
        }
        if (overworld.getGameTime() % 40 == 0) unstick(overworld);
        Iterator<Fight> it = FIGHTS.values().iterator();
        while (it.hasNext()) {
            Fight f = it.next();
            if (!f.tick()) { f.cleanup(); it.remove(); }
        }
    }

    /** Someone is shut in a vault with no fight going on (a restart mid-fight): raise the gate for them. */
    private static void unstick(ServerLevel level) {
        for (VaultData.Entry e : VaultData.get(level.getServer()).all()) {
            if (!e.built() || FIGHTS.containsKey(e.arena()) || !level.isLoaded(e.originPos())) continue;
            boolean someone = false;
            for (ServerPlayer p : level.players()) if (VaultArena.inside(p.blockPosition(), e.originPos())) someone = true;
            if (!someone || !gateShut(level, e)) continue;
            Fight f = new Fight(level, e);
            f.stage = Stage.AFTER;
            f.stageAt = level.getGameTime();
            FIGHTS.put(e.arena(), f);
            openGate(level, e, GATE_OPEN);
            lamps(level, e, true);
        }
    }

    public static void clear() {
        for (Fight f : FIGHTS.values()) f.cleanup();
        FIGHTS.clear();
        RETRY.clear();
        VaultWards.clear();
    }

    // ---------------- the fight ----------------

    enum Stage { AWAKE, RITUAL, BATTLE, AFTER }

    private record Bullet(Display.ItemDisplay entity, Vec3[] motion, boolean homing, long born) {}

    public static final class Fight {
        final ServerLevel level;
        final int arena;
        final VaultData.Entry entry;
        final BlockPos origin;
        final Direction toGate;
        Stage stage = Stage.AWAKE;
        long stageAt;
        private final List<Display> ritual = new ArrayList<>();
        final Set<UUID> players = new HashSet<>();
        final List<Bullet> bullets = new ArrayList<>();
        final List<Entity> minions = new ArrayList<>();
        final ServerBossEvent bar;
        WitherBoss boss;
        long nextPattern, nextSummon, nextShrink;
        int phase = 1, roseRing = VaultArena.HALF;
        double spin;

        Fight(ServerLevel level, VaultData.Entry entry) {
            this.level = level;
            this.entry = entry;
            this.arena = entry.arena();
            this.origin = entry.originPos();
            this.toGate = entry.toGate();
            this.stageAt = level.getGameTime();
            this.bar = new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.minecraft.wither"), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
        }

        List<ServerPlayer> fighters() {
            List<ServerPlayer> out = new ArrayList<>();
            for (UUID id : players) {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
                if (p != null && p.level() == level && p.isAlive() && VaultArena.inside(p.blockPosition(), origin)) out.add(p);
            }
            return out;
        }

        public WitherBoss boss() { return boss; }
        public int phase() { return phase; }
        public int bulletCount() { return bullets.size(); }

        List<ServerPlayer> inside() {
            List<ServerPlayer> out = new ArrayList<>();
            for (ServerPlayer p : level.players()) if (p.isAlive() && !p.isSpectator() && VaultArena.inside(p.blockPosition(), origin)) out.add(p);
            return out;
        }

        /** The key turns: the gate rises, the bulbs light up, anything lurking in the dark is burnt away. */
        void awaken() {
            BlockPos lock = entry.gatePos();
            level.playSound(null, lock, SoundEvents.VAULT_INSERT_ITEM, SoundSource.BLOCKS, 1.5f, 0.8f);
            level.playSound(null, lock, SoundEvents.VAULT_ACTIVATE, SoundSource.BLOCKS, 1.5f, 0.7f);
            Vec3 c = Vec3.atCenterOf(lock);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 25, 0.4, 0.4, 0.4, 0.04);
            level.sendParticles(ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER_OMINOUS, c.x, c.y, c.z, 15, 0.5, 0.5, 0.5, 0.0);
            VaultWards.later(level, 10, () -> { openGate(level, entry, GATE_OPEN); lamps(level, entry, true); });
            for (Monster m : level.getEntitiesOfClass(Monster.class, AABB.of(VaultArena.shell(origin)))) {
                level.sendParticles(ParticleTypes.SOUL, m.getX(), m.getY() + 0.8, m.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
                m.discard();
            }
        }

        /** False once the fight is over and cleaned up. */
        boolean tick() {
            long now = level.getGameTime();
            long t = now - stageAt;
            switch (stage) {
                case AWAKE -> {
                    if (t > GATE_OPEN + 10 && !inside().isEmpty()) { stage = Stage.RITUAL; stageAt = now; ritualStart(); }
                    else if (t > WAIT) { closeGate(level, entry, GATE_OPEN); lamps(level, entry, false); return false; } // nobody came: the key is spent
                    return true;
                }
                case RITUAL -> {
                    ritualTick((int) t);
                    if (t == RITUAL - GATE_SLAM - 4) closeGate(level, entry, GATE_SLAM);
                    if (t >= RITUAL) {
                        for (ServerPlayer p : inside()) players.add(p.getUUID());
                        stage = Stage.BATTLE;
                        stageAt = now;
                        spawnBoss();
                    }
                    return true;
                }
                case AFTER -> {
                    if (!inside().isEmpty()) stageAt = now;
                    else if (t > LINGER) { reset(true); return false; }
                    return true;
                }
                default -> {}
            }
            List<ServerPlayer> fighters = fighters();
            for (ServerPlayer p : inside()) if (players.add(p.getUUID())) fighters.add(p);
            BossUtil.syncBar(bar, fighters);
            if (fighters.isEmpty()) { reset(false); return false; } // everyone fell: the vault resets
            if (boss == null || boss.isRemoved() || !boss.isAlive()) { win(fighters); return true; }
            float ratio = boss.getHealth() / boss.getMaxHealth();
            bar.setProgress(ratio);
            if (phase == 1 && ratio <= 0.5f) enterPhase(2, fighters);
            if (phase == 2 && ratio <= 0.2f) enterPhase(3, fighters);
            hover(now, fighters);
            tickBullets(now, fighters);
            if (now >= nextPattern) {
                pattern(fighters);
                if (phase == 3) pattern(fighters); // patterns overlap
                int base = phase == 1 ? 70 : phase == 2 ? 50 : 40;
                nextPattern = now + base + level.getRandom().nextInt(20);
            }
            if (phase >= 2 && now >= nextSummon) {
                minions.removeIf(e -> !e.isAlive());
                if (minions.size() < 4) summon(phase == 2 && nextSummon == 0 ? 3 : 1);
                nextSummon = now + 600;
            }
            if (phase == 3 && now >= nextShrink && roseRing > 6) {
                VaultArena.shrink(level, origin, roseRing, roseRing - 3);
                roseRing -= 3;
                nextShrink = now + 200;
                level.playSound(null, origin, SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 2f, 0.6f);
            }
            return true;
        }

        private void enterPhase(int p, List<ServerPlayer> fighters) {
            phase = p;
            level.playSound(null, boss.blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 3f, 0.5f);
            // A new phase: the Wither bursts with soul fire and the arena shakes.
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, boss.getX(), boss.getY() + 1.5, boss.getZ(), 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, boss.getX(), boss.getY() + 1.5, boss.getZ(), 60, 1.5, 1.5, 1.5, 0.15);
            for (ServerPlayer pl : fighters) com.minceraft.cave.Disturbance.shake(pl, 0.7f);
            if (p == 2) { nextSummon = 0; }
            if (p == 3) nextShrink = level.getGameTime();
        }

        /** Hover above the centre, circling slowly; drops into melee reach once its shield is up (phase 2+). */
        private void hover(long now, List<ServerPlayer> fighters) {
            spin += 0.01;
            double height = phase == 1 ? 7 : 3.2;
            Vec3 want = new Vec3(origin.getX() + 0.5 + Math.cos(spin) * 4, origin.getY() + height, origin.getZ() + 0.5 + Math.sin(spin) * 4);
            Vec3 cur = boss.position();
            Vec3 step = want.subtract(cur).scale(0.08);
            boss.setPos(cur.add(step));
            ServerPlayer near = nearest(cur, fighters);
            if (near != null) {
                Vec3 d = near.position().subtract(cur);
                float yaw = (float) (Math.atan2(d.z, d.x) * 180 / Math.PI) - 90f;
                boss.setYRot(yaw);
                boss.setYHeadRot(yaw);
                boss.setYBodyRot(yaw);
            }
        }

        // ---------------- patterns ----------------

        private void pattern(List<ServerPlayer> fighters) {
            int roll = level.getRandom().nextInt(phase == 1 ? 3 : 4);
            double speed = phase == 1 ? 0.32 : phase == 2 ? 0.38 : 0.42;
            Vec3 emit = new Vec3(boss.getX(), origin.getY() + 1.3, boss.getZ());
            level.playSound(null, boss.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 2f, 0.8f);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, emit.x, emit.y, emit.z, 15, 0.4, 0.2, 0.4, 0.02);
            switch (roll) {
                case 0 -> { // spiral: 3 rotating arms, fired over 2 s
                    for (int step = 0; step < 12; step++) {
                        final int s = step;
                        scheduled.add(new long[]{level.getGameTime() + s * 3L, s});
                    }
                    spiralSpeed = speed;
                }
                case 1 -> { // fan: 7 skulls at each player
                    for (ServerPlayer p : fighters) {
                        Vec3 to = p.position().add(0, 1.2, 0).subtract(emit);
                        double base = Math.atan2(to.z, to.x);
                        for (int i = -3; i <= 3; i++) shoot(emit, base + i * Math.toRadians(10), speed, false);
                    }
                }
                case 2 -> { // ring with a gap
                    int n = 28, gap = level.getRandom().nextInt(n);
                    for (int i = 0; i < n; i++) {
                        int d = Math.floorMod(i - gap, n);
                        if (d < 3) continue;
                        shoot(emit, Math.PI * 2 * i / n, speed * 0.9, false);
                    }
                }
                default -> { // 2 homing blue skulls
                    shoot(emit.add(0, 0.5, 0), level.getRandom().nextDouble() * Math.PI * 2, 0.22, true);
                    shoot(emit.add(0, 0.5, 0), level.getRandom().nextDouble() * Math.PI * 2, 0.22, true);
                }
            }
        }

        private final List<long[]> scheduled = new ArrayList<>();
        private double spiralSpeed = 0.32;

        private void shoot(Vec3 from, double angle, double speed, boolean homing) {
            if (bullets.size() >= MAX_BULLETS) return;
            Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
            if (d == null) return;
            d.setItemStack(new ItemStack(Items.WITHER_SKELETON_SKULL));
            d.setItemTransform(ItemDisplayContext.HEAD);
            d.setTransformation(new Transformation(null, null, new Vector3f(0.55f, 0.55f, 0.55f), null));
            d.setPosRotInterpolationDuration(2);
            d.setPos(from);
            d.addTag(BOSS_TAG);
            if (homing) {
                d.setGlowingTag(true);
                d.setGlowColorOverride(0x3F6BFF);
            }
            level.addFreshEntity(d);
            Vec3 v = new Vec3(Math.cos(angle) * speed, 0, Math.sin(angle) * speed);
            bullets.add(new Bullet(d, new Vec3[]{v}, homing, level.getGameTime()));
        }

        private void tickBullets(long now, List<ServerPlayer> fighters) {
            Iterator<long[]> sit = scheduled.iterator();
            while (sit.hasNext()) {
                long[] s = sit.next();
                if (now < s[0]) continue;
                sit.remove();
                Vec3 emit = new Vec3(boss.getX(), origin.getY() + 1.3, boss.getZ());
                for (int arm = 0; arm < 3; arm++) shoot(emit, Math.PI * 2 * arm / 3 + s[1] * 0.25, spiralSpeed, false);
            }
            Iterator<Bullet> it = bullets.iterator();
            while (it.hasNext()) {
                Bullet b = it.next();
                Display.ItemDisplay e = b.entity();
                if (e.isRemoved() || now - b.born() > 140) { e.discard(); it.remove(); continue; }
                Vec3 v = b.motion()[0];
                if (b.homing() && now % 2 == 0) {
                    ServerPlayer t = nearest(e.position(), fighters);
                    if (t != null) {
                        Vec3 want = t.position().add(0, 1, 0).subtract(e.position()).normalize().scale(v.length());
                        v = v.scale(0.85).add(want.scale(0.15)).normalize().scale(0.22);
                        b.motion()[0] = v;
                    }
                }
                Vec3 next = e.position().add(v);
                BlockPos bp = BlockPos.containing(next);
                BlockState s = level.getBlockState(bp);
                if (!s.getCollisionShape(level, bp).isEmpty()) {
                    if (s.is(ModBlocks.VAULT_COVER)) {
                        if (level.getRandom().nextInt(4) == 0) level.destroyBlock(bp, false); // cover wears away
                    }
                    level.sendParticles(ParticleTypes.SMOKE, next.x, next.y, next.z, 4, 0.1, 0.1, 0.1, 0.01);
                    e.discard();
                    it.remove();
                    continue;
                }
                e.setPos(next);
                if (now % 4 == 0) level.sendParticles(b.homing() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.SMOKE, next.x, next.y + 0.25, next.z, 1, 0, 0, 0, 0);
                boolean gone = false;
                for (ServerPlayer p : fighters) {
                    if (p.getBoundingBox().inflate(0.2).contains(next.add(0, 0.25, 0))) {
                        p.hurtServer(level, level.damageSources().witherSkull(null, boss), b.homing() ? 4f : 3f);
                        if (b.homing()) p.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0));
                        gone = true;
                        break;
                    }
                }
                if (!gone && b.homing()) { // arrows can shoot down homing skulls
                    for (AbstractArrow a : level.getEntitiesOfClass(AbstractArrow.class, new AABB(next, next).inflate(0.7))) {
                        a.discard();
                        level.sendParticles(ParticleTypes.SOUL, next.x, next.y, next.z, 8, 0.2, 0.2, 0.2, 0.02);
                        level.playSound(null, BlockPos.containing(next), SoundEvents.WITHER_SKELETON_HURT, SoundSource.HOSTILE, 1f, 1.6f);
                        gone = true;
                        break;
                    }
                }
                if (gone) { e.discard(); it.remove(); }
            }
        }

        private void summon(int count) {
            for (int i = 0; i < count; i++) {
                WitherSkeleton s = EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.MOB_SUMMONED);
                if (s == null) continue;
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                s.setPos(origin.getX() + 0.5 + Math.cos(a) * 6, origin.getY() + 1, origin.getZ() + 0.5 + Math.sin(a) * 6);
                s.addTag(MINION_TAG);
                s.addTag(com.minceraft.mobs.EnhancedData.NO_ENHANCE);
                s.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
                level.addFreshEntity(s);
                minions.add(s);
                level.sendParticles(ParticleTypes.SOUL, s.getX(), s.getY() + 1, s.getZ(), 20, 0.3, 0.6, 0.3, 0.02);
            }
        }

        private void win(List<ServerPlayer> fighters) {
            stage = Stage.AFTER;
            stageAt = level.getGameTime() + 80;
            VaultWards.later(level, 80, () -> openGate(level, entry, GATE_OPEN));
            bar.removeAllPlayers();
            clearProjectiles();
            Vec3 c = Vec3.atCenterOf(origin.above());
            List<ItemStack> loot = List.of(new ItemStack(ModItems.BOSS_CORE), new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.EXPERIENCE_BOTTLE, 16), new ItemStack(Items.GOLD_INGOT, 8));
            for (ItemStack s : loot) {
                ItemEntity item = new ItemEntity(level, c.x, c.y + 0.5, c.z, s);
                item.setDeltaMovement(level.getRandom().nextGaussian() * 0.05, 0.25, level.getRandom().nextGaussian() * 0.05);
                level.addFreshEntity(item);
            }
            level.playSound(null, origin, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
            // Victory: fireworks and totem sparks over the loot.
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.x, c.y + 1, c.z, 120, 1.5, 1.5, 1.5, 0.5);
            level.sendParticles(ParticleTypes.FIREWORK, c.x, c.y + 4, c.z, 80, 2.5, 1.5, 2.5, 0.15);
            level.playSound(null, origin, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 2f, 1f);
            level.playSound(null, origin, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 2f, 1f);
        }

        // ---------------- the ritual ----------------

        /** Soul sand rises out of the circle in the Wither's T, and three skulls sink from the ceiling onto it. */
        private void ritualStart() {
            level.playSound(null, origin, SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, SoundSource.HOSTILE, 2f, 0.6f);
            level.playSound(null, origin, SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 1.5f, 0.4f);
            Direction side = toGate.getClockWise();
            BlockPos c = origin.above();
            int[][] sand = {{0, 0}, {0, 1}, {-1, 1}, {1, 1}};
            for (int i = 0; i < sand.length; i++) {
                BlockPos p = c.relative(side, sand[i][0]).above(sand[i][1]);
                int delay = 10 + i * 6;
                VaultWards.later(level, delay, () -> {
                    Display.BlockDisplay d = EntityTypes.BLOCK_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
                    if (d == null) return;
                    d.setBlockState(Blocks.SOUL_SAND.defaultBlockState());
                    d.setPos(p.getX(), p.getY(), p.getZ());
                    d.setTransformation(new Transformation(new Vector3f(0, -2.2f, 0), null, null, null));
                    d.setGlowingTag(true);
                    d.setGlowColorOverride(0x3FC8E0);
                    VaultWards.spawnFx(level, d, RITUAL - delay + 2);
                    ritual.add(d);
                    VaultWards.later(level, 1, () -> {
                        d.setTransformationInterpolationDelay(0);
                        d.setTransformationInterpolationDuration(24);
                        d.setTransformation(new Transformation(new Vector3f(0, 0, 0), null, null, null));
                    });
                    level.playSound(null, p, SoundEvents.SOUL_SAND_PLACE, SoundSource.HOSTILE, 1.2f, 0.6f);
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SOUL_SAND.defaultBlockState()),
                            p.getX() + 0.5, origin.getY() + 1.05, p.getZ() + 0.5, 20, 0.35, 0.05, 0.35, 0.1);
                });
            }
            for (int l = -1; l <= 1; l++) {
                Vec3 at = Vec3.atBottomCenterOf(c.relative(side, l).above(2)).add(0, 0.5, 0);
                int delay = 45 + (l + 1) * 5;
                VaultWards.later(level, delay, () -> {
                    Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
                    if (d == null) return;
                    d.setItemStack(new ItemStack(Items.WITHER_SKELETON_SKULL));
                    d.setItemTransform(ItemDisplayContext.HEAD);
                    d.setPos(at.x, at.y, at.z);
                    d.setYRot(toGate.toYRot() + 180);
                    float drop = VaultArena.HEIGHT - 4;
                    d.setTransformation(new Transformation(new Vector3f(0, drop, 0), new Quaternionf().rotateY(1.5f), new Vector3f(1.6f), null));
                    VaultWards.spawnFx(level, d, RITUAL - delay + 2);
                    ritual.add(d);
                    VaultWards.later(level, 1, () -> {
                        d.setTransformationInterpolationDelay(0);
                        d.setTransformationInterpolationDuration(22);
                        d.setTransformation(new Transformation(new Vector3f(0, 0, 0), null, new Vector3f(1.6f), null));
                    });
                    level.playSound(null, BlockPos.containing(at), SoundEvents.WITHER_SKELETON_AMBIENT, SoundSource.HOSTILE, 1.5f, 0.5f);
                });
            }
        }

        /** Soul fire spirals in from the walls and copper sparks run down the floor's cross toward the circle. */
        private void ritualTick(int t) {
            double f = (double) t / RITUAL;
            Vec3 c = Vec3.atBottomCenterOf(origin.above());
            if (t % 2 == 0) {
                double r = (1 - f) * (VaultArena.HALF - 1) + 0.8;
                for (int arm = 0; arm < 4; arm++) {
                    double a = t * 0.17 + arm * Math.PI / 2;
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x + Math.cos(a) * r, c.y + 0.3 + f * 2.5, c.z + Math.sin(a) * r, 2, 0.05, 0.05, 0.05, 0.005);
                }
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    Vec3 p = c.add(Vec3.atLowerCornerOf(d.getUnitVec3i()).scale(r));
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, c.y + 0.05, p.z, 2, 0.1, 0.02, 0.1, 0.02);
                }
            }
            if (t % 8 == 0) {
                level.sendParticles(ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER_OMINOUS, c.x, c.y + 0.2, c.z, 10, 1.6, 0.1, 1.6, 0.01);
                level.playSound(null, origin, SoundEvents.TRIAL_SPAWNER_AMBIENT_OMINOUS, SoundSource.HOSTILE, 1.5f, 0.5f + (float) f);
            }
            if (t == RITUAL - 14) {
                level.sendParticles(ParticleTypes.SOUL, c.x, c.y + 2, c.z, 60, 2.5, 1.5, 2.5, -0.15);
                level.playSound(null, origin, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2f, 0.5f);
            }
        }

        /** The ritual ends in a flash: the soul sand and skulls are gone and the Wither hangs over the circle. */
        void spawnBoss() {
            for (Display d : ritual) d.discard();
            ritual.clear();
            Vec3 c = Vec3.atBottomCenterOf(origin.above(2));
            level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFE8F8FF), c.x, c.y + 1, c.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 1, c.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y + 1, c.z, 120, 0.5, 0.5, 0.5, 0.35);
            level.sendParticles(ParticleTypes.SCULK_SOUL, c.x, c.y + 1, c.z, 40, 1.5, 1, 1.5, 0.05);
            for (ServerPlayer p : inside()) com.minceraft.cave.Disturbance.shake(p, 0.8f);
            WitherBoss w = EntityTypes.WITHER.create(level, EntitySpawnReason.TRIGGERED);
            if (w == null) return;
            w.addTag(BOSS_TAG);
            w.setNoAi(true);
            w.setNoGravity(true);
            w.setPersistenceRequired();
            w.setPos(c.x, c.y, c.z);
            int n = Math.max(1, Math.max(players.size(), inside().size()));
            BossUtil.scaleHealth(w, BASE_HEALTH, PER_PLAYER, n);
            w.setHealth(w.getMaxHealth());
            boss = w; // before spawning, so the load hook knows this Wither belongs to a fight
            level.addFreshEntity(w);
            nextPattern = level.getGameTime() + 60;
            level.playSound(null, w.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2f, 1f);
        }

        /** Restore the hall. After a win the gate is open: it drops slowly; after a loss it's already shut. */
        private void reset(boolean gateOpen) {
            lamps(level, entry, false);
            VaultWards.later(level, 30, () -> {
                VaultArena.build(level, origin, toGate);
                if (gateOpen) {
                    for (BlockPos p : VaultArena.gate(origin, toGate)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    closeGate(level, entry, 30);
                }
            });
        }

        private void clearProjectiles() {
            for (Bullet b : bullets) b.entity().discard();
            bullets.clear();
            scheduled.clear();
            for (Entity m : minions) m.discard();
            minions.clear();
        }

        void cleanup() {
            clearProjectiles();
            bar.removeAllPlayers();
            if (boss != null && boss.isAlive()) boss.discard();
            // stray bullets from before a restart
            BlockPos o = origin;
            for (Display d : ritual) d.discard();
            ritual.clear();
            for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(o).inflate(VaultArena.HALF + 2, 20, VaultArena.HALF + 2),
                    e -> e.entityTags().contains(BOSS_TAG) || e.entityTags().contains(MINION_TAG))) e.discard();
        }

        private static ServerPlayer nearest(Vec3 from, List<ServerPlayer> ps) {
            ServerPlayer best = null;
            double bd = Double.MAX_VALUE;
            for (ServerPlayer p : ps) {
                double d = p.position().distanceToSqr(from);
                if (d < bd) { bd = d; best = p; }
            }
            return best;
        }
    }
}
