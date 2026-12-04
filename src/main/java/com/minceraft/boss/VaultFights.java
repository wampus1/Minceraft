package com.minceraft.boss;

import com.minceraft.Minceraft;
import com.minceraft.registry.ModBlocks;
import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import com.mojang.math.Transformation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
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
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
 * Boss vaults. Every trial chamber gets a sealed gate (placed the first time a player walks in). A Boss Key opens it:
 * everyone within 8 blocks is taken into a closed arena in the vault dimension to fight a bullet-hell Wither. The
 * room stays sealed until the Wither dies (then everyone is sent back after 15 s) or every fighter is dead or gone.
 */
public final class VaultFights {
    public static final ResourceKey<Level> VAULT = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "boss_vault"));
    public static final String BOSS_TAG = "minceraft.vault_boss";
    public static final String MINION_TAG = "minceraft.vault_minion";
    private static final Map<Integer, Fight> FIGHTS = new HashMap<>();
    private static final int MAX_BULLETS = 90;
    static final double BASE_HEALTH = 600, PER_PLAYER = 0.5;

    private VaultFights() {}

    // ---------------- gate placement ----------------

    /** Called every 40 ticks per player in the Overworld: give the trial chamber they're in a gate if it has none. */
    static void checkChamber(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.level();
        StructureStart start = level.structureManager().getStructureWithPieceAt(p.blockPosition(), h -> h.is(BuiltinStructures.TRIAL_CHAMBERS));
        if (start == null || !start.isValid() || start.getPieces().isEmpty()) return;
        VaultData data = VaultData.get(level.getServer());
        String key = Long.toString(start.getChunkPos().pack());
        if (data.has(key)) return;
        BlockPos gate = findGateSpot(level, start.getPieces().get(0).getBoundingBox());
        if (gate == null) return;
        level.setBlock(gate, ModBlocks.BOSS_VAULT_GATE.defaultBlockState(), Block.UPDATE_ALL);
        data.add(key, gate);
    }

    private static BlockPos findGateSpot(ServerLevel level, BoundingBox box) {
        BlockPos c = box.getCenter();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int x = box.minX() + 1; x < box.maxX(); x++) {
            for (int z = box.minZ() + 1; z < box.maxZ(); z++) {
                for (int y = box.minY() + 1; y < box.maxY() - 1; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!level.isLoaded(p)) return null; // try again once it's all loaded
                    if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
                    BlockState below = level.getBlockState(p.below());
                    if (!below.isFaceSturdy(level, p.below(), Direction.UP)) continue;
                    double d = p.distSqr(c);
                    if (d < bestD) { bestD = d; best = p; }
                }
            }
        }
        return best;
    }

    // ---------------- opening ----------------

    static void open(ServerLevel level, BlockPos gate, ServerPlayer opener, ItemStack key) {
        MinecraftServer server = level.getServer();
        ServerLevel vault = server.getLevel(VAULT);
        if (vault == null) { com.minceraft.util.Fx.deny(opener, Vec3.atCenterOf(gate)); return; }
        VaultData data = VaultData.get(server);
        VaultData.Entry entry = data.byGate(gate);
        if (entry == null) entry = data.addLoose(gate);
        if (FIGHTS.containsKey(entry.arena())) {
            // Someone's already inside: the gate rattles but holds.
            com.minceraft.util.Fx.locked(opener, Vec3.atCenterOf(gate));
            return;
        }
        List<ServerPlayer> party = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.isAlive() && !p.isSpectator() && p.distanceToSqr(Vec3.atCenterOf(gate)) <= 64) party.add(p);
        }
        if (!party.contains(opener)) party.add(opener);
        if (!opener.isCreative()) key.shrink(1);
        start(vault, entry.arena(), gate, party);
    }

    public static Fight start(ServerLevel vault, int arena, BlockPos gate, List<ServerPlayer> party) {
        VaultArena.build(vault, arena);
        BlockPos o = VaultArena.origin(arena);
        Fight f = new Fight(vault, arena, gate);
        for (int i = 0; i < party.size(); i++) {
            ServerPlayer p = party.get(i);
            double x = o.getX() + 0.5 + (i % 5 - 2) * 2, z = o.getZ() + 0.5 + 16 - (i / 5) * 2;
            p.teleportTo(vault, x, o.getY() + 1, z, Set.of(), 180f, 0f, true);
            f.players.add(p.getUUID());
            // Pulled through: darkness closes in for a moment.
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 60, 0, false, false));
            com.minceraft.util.Fx.hear(p, SoundEvents.PORTAL_TRAVEL, 0.3f, 1.4f);
        }
        WitherBoss w = EntityTypes.WITHER.create(vault, EntitySpawnReason.TRIGGERED);
        if (w == null) { FIGHTS.put(arena, f); return f; }
        w.addTag(BOSS_TAG);
        w.setNoAi(true);
        w.setNoGravity(true);
        w.setPersistenceRequired();
        w.setPos(o.getX() + 0.5, o.getY() + 7, o.getZ() + 0.5);
        BossUtil.scaleHealth(w, BASE_HEALTH, PER_PLAYER, party.size());
        w.setHealth(w.getMaxHealth());
        f.boss = w;
        FIGHTS.put(arena, f); // before spawning, so the load hook knows this Wither belongs to a fight
        vault.addFreshEntity(w);
        f.nextPattern = vault.getGameTime() + 60;
        vault.playSound(null, w.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2f, 1f);
        return f;
    }

    public static Fight fight(int arena) { return FIGHTS.get(arena); }

    // ---------------- ticking ----------------

    public static void tick(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        for (ServerPlayer p : overworld.players()) {
            if ((overworld.getGameTime() + p.getId()) % 40 == 0) checkChamber(p);
        }
        Iterator<Fight> it = FIGHTS.values().iterator();
        while (it.hasNext()) {
            Fight f = it.next();
            if (!f.tick()) { f.cleanup(); it.remove(); }
        }
    }

    public static void clear() {
        for (Fight f : FIGHTS.values()) f.cleanup();
        FIGHTS.clear();
    }

    /** A player logged in inside the vault dimension with no fight going on: send them back out. */
    public static void onJoin(ServerPlayer p) {
        if (p.level().dimension() != VAULT) return;
        int arena = VaultArena.arenaAt(p.getX());
        Fight f = FIGHTS.get(arena);
        if (f != null && f.players.contains(p.getUUID()) && f.endAt < 0) return;
        sendHome(p, arena);
    }

    static void sendHome(ServerPlayer p, int arena) {
        MinecraftServer server = p.level().getServer();
        VaultData.Entry e = VaultData.get(server).byArena(arena);
        ServerLevel ow = server.overworld();
        BlockPos to = e != null ? e.gatePos().above() : ow.getRespawnData().pos();
        p.teleportTo(ow, to.getX() + 0.5, to.getY(), to.getZ() + 0.5, Set.of(), p.getYRot(), p.getXRot(), true);
    }

    // ---------------- the fight ----------------

    private record Bullet(Display.ItemDisplay entity, Vec3[] motion, boolean homing, long born) {}

    public static final class Fight {
        final ServerLevel level;
        final int arena;
        final BlockPos gate, origin;
        final Set<UUID> players = new HashSet<>();
        final List<Bullet> bullets = new ArrayList<>();
        final List<Entity> minions = new ArrayList<>();
        final ServerBossEvent bar;
        WitherBoss boss;
        long nextPattern, nextSummon, nextShrink, endAt = -1;
        int phase = 1, roseRing = VaultArena.HALF;
        double spin;

        Fight(ServerLevel level, int arena, BlockPos gate) {
            this.level = level;
            this.arena = arena;
            this.gate = gate;
            this.origin = VaultArena.origin(arena);
            this.bar = new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.minecraft.wither"), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
        }

        List<ServerPlayer> fighters() {
            List<ServerPlayer> out = new ArrayList<>();
            for (UUID id : players) {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
                if (p != null && p.level() == level && p.isAlive() && VaultArena.inside(p.blockPosition(), arena)) out.add(p);
            }
            return out;
        }

        public WitherBoss boss() { return boss; }
        public int phase() { return phase; }
        public int bulletCount() { return bullets.size(); }

        /** False once the fight is over and cleaned up. */
        boolean tick() {
            long now = level.getGameTime();
            List<ServerPlayer> fighters = fighters();
            BossUtil.syncBar(bar, fighters);
            if (endAt >= 0) {
                long left = endAt - now;
                // The way home opens: portal motes swirl in thicker until you're pulled out.
                if (left % 10 == 0 && left > 0) for (ServerPlayer p : fighters) {
                    int n = (int) Math.max(4, 40 - left / 10);
                    com.minceraft.util.Fx.see(p, ParticleTypes.REVERSE_PORTAL, p.position().add(0, 1, 0), n, 0.8, 0.05);
                    if (left % 100 == 0) com.minceraft.util.Fx.hear(p, SoundEvents.PORTAL_AMBIENT, 0.5f, 1.2f + (200 - Math.min(200, left)) / 400f);
                }
                if (left <= 0) {
                    for (ServerPlayer p : fighters) sendHome(p, arena);
                    return false;
                }
                return true;
            }
            if (fighters.isEmpty()) return false; // everyone died or left: the vault resets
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
            if (phase == 3 && now >= nextShrink && roseRing > 8) {
                VaultArena.shrink(level, arena, roseRing, roseRing - 3);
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
                    if (s.is(Blocks.TUFF_BRICKS) || s.is(Blocks.CHISELED_TUFF_BRICKS)) {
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
            endAt = level.getGameTime() + 300;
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
