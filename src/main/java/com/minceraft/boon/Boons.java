package com.minceraft.boon;

import com.minceraft.Minceraft;
import com.minceraft.cave.Disturbance;
import com.minceraft.cave.Ores;
import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.mobs.EnhancedData;
import com.minceraft.shrine.ShrineBlockEntity;
import com.minceraft.util.Msg;
import com.mojang.math.Transformation;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Shrine boons: picks, the boon list, their effects, and the hooks other systems call. Boons only work while the
 * player is in their shrine's area ("active"; anywhere underground if unbound); outside it they're suspended, not
 * lost. Death, 10 s back under open sky, or the shrine running dry (or being broken) clears them.
 */
public final class Boons {
    private static final Map<UUID, Boolean> ACTIVE = new HashMap<>();
    private static final Map<UUID, Long> LAST_HURT = new HashMap<>();
    private static final Map<UUID, Integer> SKY_SECONDS = new HashMap<>();
    private static final Map<UUID, Light> LIGHTS = new HashMap<>();
    private static final Map<UUID, Set<Integer>> GLOWING = new HashMap<>();
    private static final Map<UUID, Map<BlockPos, Display.BlockDisplay>> PROSPECT = new HashMap<>();
    private static final int PROSPECT_LIMIT = 48;

    private record Light(ServerLevel level, BlockPos pos) {}

    private Boons() {}

    public static void init() {
        // a mined ore's outline goes the moment it breaks, not at the next scan
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> oreGone(pos));
        BoonHud.init();
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer sp) || !entity.entityTags().contains(BoonPillar.ORB_TAG)) return InteractionResult.PASS;
            BoonPillar.claim(sp, entity);
            return InteractionResult.SUCCESS;
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                entity.entityTags().contains(BoonPillar.TAG) ? InteractionResult.FAIL : InteractionResult.PASS);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(BoonPillar.TAG) && !BoonPillar.isLive(entity)) entity.discard();
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !(entity instanceof ServerPlayer p) || !secondWind(p));
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof ServerPlayer p && taken > 0) LAST_HURT.put(p.getUUID(), p.level().getGameTime());
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer p) {
                BoonState st = state(p);
                if (!st.isEmpty()) {
                    clearPlayer(p, st);
                }
            } else if (source.getEntity() instanceof ServerPlayer killer && entity instanceof Enemy) {
                seasoned(killer, entity);
            }
        });
    }

    // ---- state ----

    public static BoonState state(ServerPlayer p) { return MinceraftState.get(p.level().getServer()).player(p).boons; }

    private static void dirty(MinecraftServer server) { MinceraftState.get(server).setDirty(); }

    /** Level of an active boon (0 if missing or suspended). */
    public static int level(ServerPlayer p, Boon b) {
        if (!ACTIVE.getOrDefault(p.getUUID(), false)) return 0;
        return state(p).level(b);
    }

    public static boolean isActive(ServerPlayer p) { return ACTIVE.getOrDefault(p.getUUID(), false); }

    /** The level a boon would reach if {@code owner} took it now. */
    static int nextLevel(UUID owner, MinecraftServer server, Boon b) {
        PlayerRecord r = MinceraftState.get(server).player(owner);
        return Math.min(Boon.MAX_LEVEL, (r == null ? 0 : r.boons.level(b)) + 1);
    }

    // ---- picks ----

    /** The shrine burned a shard with {@code p} in its area. */
    public static void grantPick(ServerPlayer p, ShrineBlockEntity shrine) {
        BoonState st = state(p);
        if (st.total() + st.queued >= ModConfig.get().shrine.boonCap || rollOptions(p, st).isEmpty()) return;
        if (st.shrine.isEmpty()) {
            st.shrine = shrine.key();
            // Bound: the shrine's hum reaches down to you.
            com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.8f, 0.7f);
            com.minceraft.util.Fx.burst(p.level(), net.minecraft.core.particles.ParticleTypes.END_ROD, p.position().add(0, 1, 0), 12, 0.4, 0.05);
        }
        st.queued++;
        dirty(p.level().getServer());
        ACTIVE.put(p.getUUID(), true);
        offerNext(p);
    }

    /** Raise a pillar for the next queued pick, if there is one and none is standing. */
    static void offerNext(ServerPlayer p) {
        BoonState st = state(p);
        if (st.queued <= 0 || BoonPillar.has(p.getUUID()) || !p.isAlive()) return;
        if (st.options.isEmpty()) {
            List<Boon> rolled = rollOptions(p, st);
            if (rolled.isEmpty()) { st.queued = 0; dirty(p.level().getServer()); return; }
            for (Boon b : rolled) st.options.add(b.id());
            dirty(p.level().getServer());
        }
        List<Boon> options = new ArrayList<>();
        for (String id : st.options) { Boon b = Boon.byId(id); if (b != null) options.add(b); }
        if (options.isEmpty()) { st.options.clear(); return; }
        BoonPillar.raise(p, options, false); // no room yet: tried again next second, silently
    }

    /** Ops: raise a pillar right next to {@code p} with fresh options (adds a pick). */
    public static boolean spawnPillarNear(ServerPlayer p) {
        BoonState st = state(p);
        List<Boon> rolled = rollOptions(p, st);
        if (rolled.isEmpty()) return false;
        BoonPillar.remove(p.getUUID());
        st.options.clear();
        for (Boon b : rolled) st.options.add(b.id());
        st.queued = Math.max(1, st.queued);
        dirty(p.level().getServer());
        ACTIVE.put(p.getUUID(), true);
        return BoonPillar.raise(p, rolled, true);
    }

    private static List<Boon> rollOptions(ServerPlayer p, BoonState st) {
        List<Boon> pool = new ArrayList<>();
        for (Boon b : Boon.values()) if (st.level(b) < Boon.MAX_LEVEL) pool.add(b);
        Collections.shuffle(pool, new java.util.Random(p.getRandom().nextLong()));
        return pool.subList(0, Math.min(3, pool.size()));
    }

    /** {@code p} chose {@code b} at a pillar. */
    public static void take(ServerPlayer p, Boon b) {
        BoonState st = state(p);
        int lvl = Math.min(Boon.MAX_LEVEL, st.level(b) + 1);
        st.levels.put(b.id(), lvl);
        st.queued = Math.max(0, st.queued - 1);
        st.options.clear();
        dirty(p.level().getServer());
        tookFx(p, lvl);
        update(p);
    }

    /** Give a boon level directly (ops). Binds to {@code shrine} if the player is unbound. */
    public static boolean give(ServerPlayer p, Boon b, ShrineBlockEntity shrine) {
        BoonState st = state(p);
        if (st.shrine.isEmpty()) {
            if (shrine == null) return false;
            st.shrine = shrine.key();
        }
        st.levels.put(b.id(), Math.min(Boon.MAX_LEVEL, st.level(b) + 1));
        dirty(p.level().getServer());
        update(p);
        return true;
    }

    /** A shrine was broken or ran dry: everyone bound to it loses their boons, online or not. */
    public static void shrineGone(MinecraftServer server, String key, String messageKey) {
        MinceraftState data = MinceraftState.get(server);
        for (Map.Entry<String, PlayerRecord> e : data.allPlayers().entrySet()) {
            BoonState st = e.getValue().boons;
            if (!key.equals(st.shrine)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(e.getKey()));
            if (p != null) {
                clearPlayer(p, st);
                lostFx(p);
            } else {
                st.clear();
            }
            data.setDirty();
        }
    }

    public static void clearPlayer(ServerPlayer p, BoonState st) {
        st.clear();
        dirty(p.level().getServer());
        BoonPillar.remove(p.getUUID());
        ACTIVE.remove(p.getUUID());
        applyEffects(p, false);
        BoonHud.send(p);
    }

    public static void forget(ServerPlayer p) {
        BoonHud.forget(p.getUUID());
        BoonPillar.remove(p.getUUID());
        removeLight(p);
        clearProspect(p);
        GLOWING.remove(p.getUUID());
        ACTIVE.remove(p.getUUID());
        LAST_HURT.remove(p.getUUID());
        SKY_SECONDS.remove(p.getUUID());
    }

    public static void clearAll(MinecraftServer server) {
        BoonPillar.clear();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) removeLight(p);
        LIGHTS.clear();
        PROSPECT.clear();
        GLOWING.clear();
        ACTIVE.clear();
    }

    // ---- ticking ----

    public static void tick(MinecraftServer server) {
        BoonPillar.tick(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            long t = p.level().getGameTime() + (p.getUUID().hashCode() & 0xff);
            if (t % 20 == 0) update(p);
            boolean active = ACTIVE.getOrDefault(p.getUUID(), false);
            if (t % 4 == 0) {
                int boon = active ? (int) Boon.LANTERN_BEARER.value(state(p).level(Boon.LANTERN_BEARER)) : 0;
                light(p, Math.max(boon, com.minceraft.enchant.Enchants.lanternheart(p)));
            }
            if (!active) continue;
            BoonState st = state(p);
            if (t % 10 == 0) keenEars(p, st.level(Boon.KEEN_EARS));
            if (t % 40 == 0) prospect(p, st.level(Boon.PROSPECTOR));
        }
    }

    /** Once a second: work out whether boons are active, and refresh their effects. */
    static void update(ServerPlayer p) {
        BoonState st = state(p);
        boolean was = ACTIVE.getOrDefault(p.getUUID(), false);
        if (st.levels.isEmpty() && st.queued == 0) {
            if (was) { ACTIVE.remove(p.getUUID()); applyEffects(p, false); }
            BoonHud.send(p);
            return;
        }
        // Back in the daylight the run is over: the boons fade.
        if (p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && p.level().canSeeSky(p.blockPosition().above())) {
            int s = SKY_SECONDS.merge(p.getUUID(), 1, Integer::sum);
            if (s >= ModConfig.get().caving.surfaceResetSeconds) {
                SKY_SECONDS.remove(p.getUUID());
                clearPlayer(p, st);
                lostFx(p);
                return;
            }
        } else {
            SKY_SECONDS.remove(p.getUUID());
        }
        ShrineBlockEntity shrine = ShrineBlockEntity.byKey(st.shrine);
        // Unbound (picks from the ops command): they work anywhere underground.
        boolean active = st.shrine.isEmpty() ? Disturbance.isUnderground(p) : shrine != null && shrine.inArea(p);
        if (active != was) {
            ACTIVE.put(p.getUUID(), active);
            if (!st.levels.isEmpty()) {
                if (active) {
                    com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, 0.6f, 1.4f);
                    com.minceraft.util.Fx.see(p, net.minecraft.core.particles.ParticleTypes.ENCHANT, p.position().add(0, 1.2, 0), 25, 0.6, 0.5);
                } else {
                    com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.BEACON_DEACTIVATE, 0.5f, 1.3f);
                    com.minceraft.util.Fx.see(p, net.minecraft.core.particles.ParticleTypes.SOUL, p.position().add(0, 1.0, 0), 6, 0.4, 0.03);
                }
                BoonHud.send(p);
            }
        }
        applyEffects(p, active);
        BoonHud.send(p);
        if (!active) return;
        long now = p.level().getGameTime();
        int skin = st.level(Boon.STONESKIN);
        if (skin > 0 && now - LAST_HURT.getOrDefault(p.getUUID(), 0L) >= 600) {
            float v = (float) Boon.STONESKIN.value(skin);
            if (p.getAbsorptionAmount() < v) p.setAbsorptionAmount(v);
        }
        int lungs = st.level(Boon.DEEP_LUNGS);
        if (lungs > 0 && p.isUnderWater() && p.getAirSupply() < p.getMaxAirSupply()) {
            double extra = Boon.DEEP_LUNGS.value(lungs);
            p.setAirSupply(Math.min(p.getMaxAirSupply(), p.getAirSupply() + (int) Math.round(20 * extra / (15 + extra))));
        }
        if (st.queued > 0 && !BoonPillar.has(p.getUUID())) offerNext(p);
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "boon_" + path); }

    private static void applyEffects(ServerPlayer p, boolean active) {
        BoonState st = state(p);
        int bulwark = active ? st.level(Boon.BULWARK) : 0;
        modifier(p, Attributes.ARMOR, id("bulwark_armor"), bulwark, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.KNOCKBACK_RESISTANCE, id("bulwark_knockback"), bulwark * 0.1, AttributeModifier.Operation.ADD_VALUE);
        int fleet = active && Disturbance.isUnderground(p) ? st.level(Boon.FLEET) : 0;
        modifier(p, Attributes.MOVEMENT_SPEED, id("fleet"), Boon.FLEET.value(fleet), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        int grip = active ? st.level(Boon.SURE_GRIP) : 0;
        modifier(p, Attributes.BLOCK_BREAK_SPEED, id("sure_grip"), Boon.SURE_GRIP.value(grip), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        int skin = active ? st.level(Boon.STONESKIN) : 0;
        modifier(p, Attributes.MAX_ABSORPTION, id("stoneskin"), Boon.STONESKIN.value(skin), AttributeModifier.Operation.ADD_VALUE);
        if (skin == 0 && p.getAbsorptionAmount() > p.getMaxAbsorption()) p.setAbsorptionAmount(p.getMaxAbsorption());
        if (!active || st.level(Boon.PROSPECTOR) == 0) clearProspect(p);
        if (!active || st.level(Boon.KEEN_EARS) == 0) keenEars(p, 0);
    }

    private static void modifier(ServerPlayer p, Holder<Attribute> attr, Identifier id, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        if (amount == 0) inst.removeModifier(id);
        else inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
    }

    /** A boon taken: a resonant chime that climbs with its level, and enchanting glyphs swirling in. */
    private static void tookFx(ServerPlayer p, int lvl) {
        com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 0.9f + lvl * 0.15f);
        com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, 0.7f, 1.0f + lvl * 0.2f);
        com.minceraft.util.Fx.burst(p.level(), net.minecraft.core.particles.ParticleTypes.ENCHANT, p.position().add(0, 1.4, 0), 40, 0.8, 1.0);
        com.minceraft.util.Fx.burst(p.level(), net.minecraft.core.particles.ParticleTypes.END_ROD, p.position().add(0, 1.0, 0), 6 * lvl, 0.3, 0.06);
    }

    /** Boons torn away: the shrine's hum dies and souls drift off you. */
    private static void lostFx(ServerPlayer p) {
        com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.BEACON_DEACTIVATE, 1.0f, 0.6f);
        com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.SOUL_ESCAPE.value(), 1.0f, 0.8f);
        com.minceraft.util.Fx.burst(p.level(), net.minecraft.core.particles.ParticleTypes.SOUL, p.position().add(0, 1.0, 0), 16, 0.5, 0.04);
    }

    // ---- Second Wind ----

    private static boolean secondWind(ServerPlayer p) {
        int lvl = level(p, Boon.SECOND_WIND);
        BoonState st = state(p);
        if (lvl == 0 || st.secondWindUsed) return false;
        st.secondWindUsed = true;
        dirty(p.level().getServer());
        p.setHealth((float) Boon.SECOND_WIND.value(lvl) * 2f);
        p.level().broadcastEntityEvent(p, (byte) 35); // totem pop animation
        BoonHud.send(p);
        return true;
    }

    // ---- Seasoned ----

    private static void seasoned(ServerPlayer killer, LivingEntity mob) {
        int lvl = level(killer, Boon.SEASONED);
        if (lvl == 0 || !(mob.level() instanceof ServerLevel level)) return;
        BlockPos pos = mob.blockPosition();
        if (pos.getY() >= ModConfig.get().caving.undergroundBelowY || level.canSeeSky(pos.above())) return;
        int extra = (int) Math.round(mob.getExperienceReward(level, killer) * Boon.SEASONED.value(lvl));
        if (extra > 0) ExperienceOrb.award(level, mob.position(), extra);
    }

    // ---- Lantern-bearer and Lanternheart: a light block that follows the player ----

    private static void light(ServerPlayer p, int brightness) {
        if (brightness <= 0 || p.isSpectator() || !p.isAlive()) { removeLight(p); return; }
        ServerLevel level = (ServerLevel) p.level();
        Light was = LIGHTS.get(p.getUUID());
        BlockPos old = was != null && was.level() == level ? was.pos() : null;
        BlockPos target = null;
        for (BlockPos c : new BlockPos[]{BlockPos.containing(p.getEyePosition()), p.blockPosition()}) {
            if (c.equals(old) && isOurLight(level.getBlockState(c))) { target = c; break; }
            BlockState s = level.getBlockState(c);
            if (s.isAir() || (s.is(Blocks.WATER) && level.getFluidState(c).isSource())) { target = c; break; }
        }
        if (target == null) { removeLight(p); return; }
        BlockState now = level.getBlockState(target);
        if (target.equals(old) && now.is(Blocks.LIGHT) && now.getValue(LightBlock.LEVEL) == brightness) return;
        removeLight(p);
        boolean water = now.is(Blocks.WATER) || (now.is(Blocks.LIGHT) && now.getValue(LightBlock.WATERLOGGED));
        level.setBlock(target, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, brightness).setValue(LightBlock.WATERLOGGED, water), Block.UPDATE_CLIENTS);
        LIGHTS.put(p.getUUID(), new Light(level, target));
    }

    private static boolean isOurLight(BlockState s) { return s.is(Blocks.LIGHT); }

    static void removeLight(ServerPlayer p) {
        Light light = LIGHTS.remove(p.getUUID());
        if (light == null) return;
        ServerLevel level = light.level();
        BlockPos old = light.pos();
        BlockState s = level.getBlockState(old);
        if (s.is(Blocks.LIGHT)) {
            level.setBlock(old, s.getValue(LightBlock.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---- Keen Ears (enhanced mobs glow for this player) ----

    private static void keenEars(ServerPlayer p, int lvl) {
        Set<Integer> before = GLOWING.getOrDefault(p.getUUID(), Set.of());
        Set<Integer> now = new HashSet<>();
        if (lvl > 0) {
            double r = 4 + lvl * 4;
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r), m -> m.hasAttached(EnhancedData.TYPE) && m.isAlive())) {
                PrivateView.glow(p, m, true);
                now.add(m.getId());
            }
        }
        for (int id : before) {
            if (now.contains(id)) continue;
            Entity e = p.level().getEntity(id);
            if (e != null) PrivateView.glow(p, e, false);
        }
        if (now.isEmpty()) GLOWING.remove(p.getUUID());
        else GLOWING.put(p.getUUID(), now);
    }

    // ---- Prospector (exposed ore outlined, for this player only) ----

    private static void prospect(ServerPlayer p, int lvl) {
        if (lvl == 0) { clearProspect(p); return; }
        ServerLevel level = (ServerLevel) p.level();
        int r = (int) Boon.PROSPECTOR.value(lvl);
        List<BlockPos> found = com.minceraft.cave.OreScan.exposedOres(level, p.blockPosition(), r, PROSPECT_LIMIT);
        Map<BlockPos, Display.BlockDisplay> shown = PROSPECT.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Set<BlockPos> keep = new HashSet<>(found);
        List<Integer> gone = new ArrayList<>();
        Iterator<Map.Entry<BlockPos, Display.BlockDisplay>> it = shown.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Display.BlockDisplay> e = it.next();
            if (!keep.contains(e.getKey()) || e.getValue().level() != level) { gone.add(e.getValue().getId()); it.remove(); }
        }
        PrivateView.remove(p, gone.stream().mapToInt(Integer::intValue).toArray());
        for (BlockPos pos : found) {
            if (shown.containsKey(pos)) continue;
            Display.BlockDisplay d = EntityTypes.BLOCK_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
            if (d == null) continue;
            BlockState s = level.getBlockState(pos);
            d.setBlockState(s);
            d.setPos(pos.getX(), pos.getY(), pos.getZ());
            // a hair inside the ore, so the real block (and its mining cracks) draws over it; only the glow shows through
            d.setTransformation(new Transformation(new Vector3f(0.01f, 0.01f, 0.01f), null, new Vector3f(0.98f, 0.98f, 0.98f), null));
            d.setGlowingTag(true);
            d.setGlowColorOverride(s.getMapColor(level, pos).col);
            PrivateView.spawn(p, d);
            shown.put(pos, d);
        }
    }

    /** An outlined ore at {@code pos} was mined (or otherwise broken): drop its outline for everyone seeing it. */
    public static void oreGone(BlockPos pos) {
        for (Map.Entry<UUID, Map<BlockPos, Display.BlockDisplay>> e : PROSPECT.entrySet()) {
            Display.BlockDisplay d = e.getValue().remove(pos);
            if (d == null) continue;
            ServerPlayer p = d.level().getServer().getPlayerList().getPlayer(e.getKey());
            if (p != null) PrivateView.remove(p, new int[]{d.getId()});
        }
    }

    private static void clearProspect(ServerPlayer p) {
        Map<BlockPos, Display.BlockDisplay> shown = PROSPECT.remove(p.getUUID());
        if (shown == null || shown.isEmpty()) return;
        PrivateView.remove(p, shown.values().stream().mapToInt(Entity::getId).toArray());
    }

    // ---- hooks for other systems ----

    /** Multiplier on disturbance from mining ore (Steady Hands lowers it, Greed raises it). */
    public static double disturbanceMultiplier(ServerPlayer p) {
        double m = 1 - Boon.STEADY_HANDS.value(level(p, Boon.STEADY_HANDS));
        if (level(p, Boon.GREED) > 0) m *= 1.25;
        return m;
    }

    /** Deep Shards from clearing a wave, after Greed. */
    public static int waveShards(ServerPlayer p, int base) {
        int lvl = level(p, Boon.GREED);
        if (lvl == 0) return base;
        double v = base * Boon.GREED.value(lvl);
        int n = (int) v;
        if (p.getRandom().nextDouble() < v - n) n++;
        return n;
    }

    /** Extra ticks before a wave's first mob digs out (Keen Ears). */
    public static int waveWarningTicks(ServerPlayer p) { return (int) Boon.KEEN_EARS.value(level(p, Boon.KEEN_EARS)) * 20; }

    /** Damage multiplier for hits from enhanced mobs (Tough Hide). */
    public static float enhancedDamageMultiplier(ServerPlayer p) { return 1f - (float) Boon.TOUGH_HIDE.value(level(p, Boon.TOUGH_HIDE)); }

    /** Damage multiplier for cave-in blocks (Bracing). */
    public static float collapseDamageMultiplier(ServerPlayer p) { return 1f - (float) Boon.BRACING.value(level(p, Boon.BRACING)); }

    /** Extra crack time for cave-ins near this player (Bracing). */
    public static int crackBonusTicks(ServerPlayer p) { return level(p, Boon.BRACING) * 10; }

    /** Healing multiplier for food (Iron Stomach). */
    public static float foodMultiplier(ServerPlayer p) { return 1f + (float) Boon.IRON_STOMACH.value(level(p, Boon.IRON_STOMACH)); }

    /** For tests and commands. */
    public static void setActiveForTest(ServerPlayer p, boolean active) { ACTIVE.put(p.getUUID(), active); applyEffects(p, active); }
}
