package com.minceraft.mobs;

import com.minceraft.Minceraft;
import com.minceraft.age.AgeManager;
import com.minceraft.cave.Disturbance;
import com.minceraft.data.MinceraftState;
import com.minceraft.registry.ModItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Deeper monsters are tougher, and some become "enhanced": bigger, with a faint aura and 1-3 abilities, each
 * with its own warning sign. Killing one (with players doing at least half the damage) pays one reward roll per
 * ability, plus a 10% chance of a Deep Shard.
 */
public final class EnhancedMobs {
    public static final Holder<MobEffect> MALNOURISHED = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "malnourished"), new MalnourishedEffect());

    private static final Identifier DEPTH_ID = Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "depth");
    private static final Identifier SCALE_ID = Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "enhanced_scale");
    private static final Identifier SPLIT_ID = Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "split");
    private static final DustParticleOptions AURA = new DustParticleOptions(0x9B5DE5, 1.1f);
    private static final DustParticleOptions RECRUIT_BEAM = new DustParticleOptions(0xC060FF, 0.9f);
    private static final DustParticleOptions WOBBLE = new DustParticleOptions(0xF08CB0, 0.8f);

    private static final List<Pending> QUEUE = new ArrayList<>();
    private static final List<Delayed> DELAYED = new ArrayList<>();
    private static final Map<Mob, State> STATES = new WeakHashMap<>();

    private record Pending(Mob mob, EntitySpawnReason reason) {}
    private record Delayed(ServerLevel level, Vec3 pos, long at, Runnable action) {}

    static final class State {
        long dashAt, dashFire, leapAt, rideAt, recruitAt, snuffAt, lastHurt, clingUntil;
        Player clingTo;
        int sneakTicks, recruitHits;
        Mob recruitTarget;
        long channelStart;
        float playerDamage, totalDamage;
    }

    private EnhancedMobs() {}

    public static void init() {
        Snuffer.init();
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(EnhancedMobs::allowDamage);
        ServerLivingEntityEvents.AFTER_DAMAGE.register(EnhancedMobs::afterDamage);
        ServerLivingEntityEvents.AFTER_DEATH.register(EnhancedMobs::afterDeath);
    }

    public static EnhancedData data(Entity e) { return e.getAttached(EnhancedData.TYPE); }

    private static State state(Mob mob) { return STATES.computeIfAbsent(mob, k -> new State()); }

    // ------------------------------------------------------------------ spawning

    /** Called from Mob.finalizeSpawn; the mob is handled on the next server tick, once its equipment is set. */
    public static void onSpawn(Mob mob, EntitySpawnReason reason) {
        if (mob.level().isClientSide()) return;
        if (reason == EntitySpawnReason.SPAWNER || reason == EntitySpawnReason.TRIAL_SPAWNER) {
            mob.addTag(EnhancedData.NO_ENHANCE);
            return;
        }
        // Spawn eggs, dispensers and /summon roll like natural spawns, so what players test matches what they meet.
        if (reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.EVENT || reason == EntitySpawnReason.REINFORCEMENT
                || reason == EntitySpawnReason.SPAWN_ITEM_USE || reason == EntitySpawnReason.DISPENSER || reason == EntitySpawnReason.COMMAND) {
            QUEUE.add(new Pending(mob, reason));
        }
    }

    public static void tickServer(MinecraftServer server) {
        if (!QUEUE.isEmpty()) {
            List<Pending> todo = new ArrayList<>(QUEUE);
            QUEUE.clear();
            for (Pending p : todo) {
                if (p.mob.isAlive() && p.mob.level() instanceof ServerLevel level) rollSpawn(level, p.mob);
            }
        }
        if (!DELAYED.isEmpty()) {
            long now = server.overworld().getGameTime();
            List<Delayed> due = new ArrayList<>();
            DELAYED.removeIf(d -> { if (d.level.getGameTime() >= d.at) { due.add(d); return true; } return false; });
            due.forEach(d -> d.action.run());
        }
        Snuffer.tick(server);
    }

    /** 0 at Y >= 0 up to 1 at Y -64. */
    public static double depthFactor(double y) { return Math.clamp(-y / 64.0, 0.0, 1.0); }

    static void rollSpawn(ServerLevel level, Mob mob) {
        if (!(mob instanceof Enemy) || level.dimension() != Level.OVERWORLD) return;
        double f = depthFactor(mob.getY());
        if (f > 0) applyDepth(mob, f);
        if (mob.entityTags().contains(EnhancedData.NO_ENHANCE) || mob instanceof Silverfish || mob instanceof Endermite || data(mob) != null) return;
        ServerPlayer near = level.getNearestPlayer(mob, 48) instanceof ServerPlayer sp ? sp : null;
        double dist = near == null ? 0 : MinceraftState.get(level.getServer()).player(near).disturbance;
        boolean wave = mob.entityTags().contains(com.minceraft.cave.Waves.TAG);
        double chance = wave ? waveChance(mob.getY(), dist) : enhanceChance(mob.getY(), dist, countLights(level, mob.blockPosition(), 12));
        if (level.getRandom().nextDouble() >= chance) return;
        int max = mob.getY() > -16 ? 1 : mob.getY() > -40 ? 2 : 3;
        if (dist >= 70) max = Math.min(3, max + 1);
        int count = 1 + level.getRandom().nextInt(max);
        enhance(level, mob, count, true, null);
    }

    /** Natural spawns: up to 10% from depth and 10% from disturbance, less 2% per placed light nearby, at most 20%. */
    public static double enhanceChance(double y, double disturbance, int lights) {
        double c = 0.10 * depthFactor(y) + 0.10 * Math.clamp(disturbance / 180.0, 0.0, 1.0) - 0.02 * lights;
        return Math.clamp(c, 0.0, 0.20);
    }

    /** Wave mobs dig in angrier: 15%, plus up to 10% from depth and 10% from disturbance. Lights don't help. */
    public static double waveChance(double y, double disturbance) {
        return 0.15 + 0.10 * depthFactor(y) + 0.10 * Math.clamp(disturbance / 180.0, 0.0, 1.0);
    }

    /** Lights players place (torches, lanterns, campfires, lamps...), not the cave's own lava, lichen or crystals. */
    static boolean placedLight(net.minecraft.world.level.block.state.BlockState s) {
        var b = s.getBlock();
        if (b instanceof net.minecraft.world.level.block.TorchBlock || b instanceof net.minecraft.world.level.block.LanternBlock
                || b instanceof net.minecraft.world.level.block.CampfireBlock || b instanceof net.minecraft.world.level.block.CandleBlock
                || b instanceof net.minecraft.world.level.block.EndRodBlock || b instanceof net.minecraft.world.level.block.CopperBulbBlock
                || b instanceof net.minecraft.world.level.block.RedstoneLampBlock) return s.getLightEmission() > 0;
        return s.is(net.minecraft.world.level.block.Blocks.GLOWSTONE) || s.is(net.minecraft.world.level.block.Blocks.SEA_LANTERN)
                || s.is(net.minecraft.world.level.block.Blocks.JACK_O_LANTERN) || s.is(net.minecraft.world.level.block.Blocks.SHROOMLIGHT)
                || s.is(net.minecraft.world.level.block.Blocks.BEACON) || s.is(net.minecraft.world.level.block.Blocks.OCHRE_FROGLIGHT)
                || s.is(net.minecraft.world.level.block.Blocks.VERDANT_FROGLIGHT) || s.is(net.minecraft.world.level.block.Blocks.PEARLESCENT_FROGLIGHT);
    }

    private static void applyDepth(Mob mob, double f) {
        addModifier(mob, Attributes.MAX_HEALTH, DEPTH_ID, 0.25 * f);
        addModifier(mob, Attributes.ATTACK_DAMAGE, DEPTH_ID, 0.15 * f);
        addModifier(mob, Attributes.MOVEMENT_SPEED, DEPTH_ID, 0.10 * f);
        mob.setHealth(mob.getMaxHealth());
    }

    private static void addModifier(LivingEntity e, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, Identifier id, double amount) {
        AttributeInstance inst = e.getAttribute(attr);
        if (inst != null) inst.addOrReplacePermanentModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    /** Placed light sources within {@code r}, up to 10. Skips chunk sections whose palette holds no light source. */
    static int countLights(ServerLevel level, BlockPos c, int r) {
        int n = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int sx = (c.getX() - r) >> 4; sx <= (c.getX() + r) >> 4; sx++)
            for (int sz = (c.getZ() - r) >> 4; sz <= (c.getZ() + r) >> 4; sz++) {
                var chunk = level.getChunkSource().getChunkNow(sx, sz);
                if (chunk == null) continue;
                for (int sy = (c.getY() - r) >> 4; sy <= (c.getY() + r) >> 4; sy++) {
                    int idx = chunk.getSectionIndexFromSectionY(sy);
                    if (idx < 0 || idx >= chunk.getSectionsCount()) continue;
                    var section = chunk.getSection(idx);
                    if (section.hasOnlyAir() || !section.maybeHas(s -> s.getLightEmission() > 0)) continue;
                    int x0 = Math.max(sx << 4, c.getX() - r), x1 = Math.min((sx << 4) + 15, c.getX() + r);
                    int y0 = Math.max(sy << 4, c.getY() - r), y1 = Math.min((sy << 4) + 15, c.getY() + r);
                    int z0 = Math.max(sz << 4, c.getZ() - r), z1 = Math.min((sz << 4) + 15, c.getZ() + r);
                    for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                        if (placedLight(section.getBlockState(x & 15, y & 15, z & 15)) && ++n >= 10) return n;
                    }
                }
            }
        return n;
    }

    /** Makes {@code mob} enhanced with {@code count} random abilities (or {@code fixed}). */
    public static EnhancedData enhance(ServerLevel level, Mob mob, int count, boolean reward, List<Ability> fixed) {
        List<Ability> abilities = new ArrayList<>();
        if (fixed != null) abilities.addAll(fixed);
        else {
            List<Ability> pool = new ArrayList<>();
            for (Ability a : Ability.values()) if (a.allowedFor(mob)) pool.add(a);
            Collections.shuffle(pool, new java.util.Random(level.getRandom().nextLong()));
            abilities.addAll(pool.subList(0, Math.min(count, pool.size())));
        }
        EnhancedData data = new EnhancedData(abilities, reward, 0);
        mob.setAttached(EnhancedData.TYPE, data);
        addModifier(mob, Attributes.SCALE, SCALE_ID, 0.25);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 24,
                mob.getBbWidth() * 0.5, mob.getBbHeight() * 0.4, mob.getBbWidth() * 0.5, 0.02);
        mob.setPersistenceRequired();
        if (data.has(Ability.BUDDIES)) spawnBuddies(level, mob);
        if (data.has(Ability.PREPARED)) equipArmor(mob, level.getRandom());
        State st = state(mob);
        long now = level.getGameTime();
        st.dashAt = now + 60; st.leapAt = now + 60; st.rideAt = now + 100; st.recruitAt = now + 200; st.snuffAt = now + 100;
        return data;
    }

    private static void spawnBuddies(ServerLevel level, Mob leader) {
        int n = 1 + level.getRandom().nextInt(2);
        List<EntityType<? extends Mob>> types = List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.SPIDER, EntityTypes.SLIME);
        for (int i = 0; i < n; i++) {
            Mob b = types.get(level.getRandom().nextInt(types.size())).create(level, EntitySpawnReason.MOB_SUMMONED);
            if (b == null) continue;
            b.addTag(EnhancedData.NO_ENHANCE);
            b.snapTo(leader.getX() + level.getRandom().nextGaussian() * 0.8, leader.getY(), leader.getZ() + level.getRandom().nextGaussian() * 0.8, 0, 0);
            b.finalizeSpawn(level, level.getCurrentDifficultyAt(leader.blockPosition()), EntitySpawnReason.MOB_SUMMONED, null);
            if (b instanceof Slime slime) slime.setSize(1, true);
            if (leader.entityTags().contains(com.minceraft.cave.Waves.TAG)) b.addTag("minceraft.buddy");
            level.addFreshEntity(b);
        }
    }

    private static void equipArmor(Mob mob, RandomSource r) {
        boolean deep = mob.getY() < -40;
        Item[][] sets = {
                {Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS},
                {Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS},
                {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS},
                {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS},
                {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS}};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            Item[] set = sets[r.nextInt(deep ? 5 : 4)];
            mob.setItemSlot(slots[i], new ItemStack(set[i]));
            mob.setDropChance(slots[i], 0f);
        }
    }

    // ------------------------------------------------------------------ ticking

    /** Called every tick for each mob on the server (from Mob.aiStep). Cheap unless the mob is enhanced. */
    public static void tick(Mob mob) {
        EnhancedData data = data(mob);
        if (data == null || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) return;
        State st = state(mob);
        long now = level.getGameTime();
        RandomSource r = mob.getRandom();
        LivingEntity target = mob.getTarget();

        if (st.clingTo != null) tickCling(mob, st, now);

        if ((now + mob.getId()) % 5 == 0) {
            level.sendParticles(AURA, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 3,
                    mob.getBbWidth() * 0.45, mob.getBbHeight() * 0.35, mob.getBbWidth() * 0.45, 0);

            if (data.has(Ability.POISON)) level.sendParticles(ParticleTypes.ITEM_SLIME, mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ(), 1, 0.2, 0.2, 0.2, 0);
            if (data.has(Ability.SPLITTER)) level.sendParticles(WOBBLE, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 1, 0.3, 0.3, 0.3, 0);
        }
        if ((now + mob.getId()) % 5 != 0 && st.dashFire == 0) return;

        double dist = target == null ? -1 : mob.distanceTo(target);

        if (data.has(Ability.DASH) && target != null) {
            if (st.dashFire > 0 && now >= st.dashFire) {
                st.dashFire = 0;
                Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
                if (mob.getHealth() < mob.getMaxHealth() * 0.3f) dir = dir.reverse();
                mob.setDeltaMovement(dir.x * 1.1, 0.25, dir.z * 1.1);
                mob.syncVelocity = true;
                level.sendParticles(ParticleTypes.GUST, mob.getX(), mob.getY() + 0.3, mob.getZ(), 1, 0, 0, 0, 0);
            } else if (st.dashFire == 0 && now >= st.dashAt && dist >= 4 && dist <= 12) {
                st.dashFire = now + 10; // 0.5 s crouch / wind-up
                st.dashAt = now + 120 + r.nextInt(81);
                level.playSound(null, mob.blockPosition(), SoundEvents.BREEZE_CHARGE, SoundSource.HOSTILE, 1f, 1.2f);
                level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 0.1, mob.getZ(), 6, 0.3, 0.05, 0.3, 0.01);
            }
        }
        if (data.has(Ability.LEAPER) && target != null && now >= st.leapAt && mob.onGround()
                && (target.getY() - mob.getY() > 1.5 || (dist > 5 && dist < 10))) {
            st.leapAt = now + 100;
            Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
            mob.setDeltaMovement(dir.x * 0.6, 0.75, dir.z * 0.6);
            mob.syncVelocity = true;
            mob.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false));
            level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY(), mob.getZ(), 8, 0.3, 0.05, 0.3, 0.02);
            level.playSound(null, mob.blockPosition(), SoundEvents.GOAT_LONG_JUMP, SoundSource.HOSTILE, 0.8f, 1f);
        }
        if (data.has(Ability.RIDE) && now >= st.rideAt && !mob.isPassenger() && st.clingTo == null) {
            st.rideAt = now + 300;
            if (target instanceof Player p && dist <= 2.5 && !(mob instanceof Creeper) && !p.isCreative()) {
                st.clingTo = p;
                st.clingUntil = now + 80;
                st.sneakTicks = 0;
                level.playSound(null, mob.blockPosition(), SoundEvents.HOGLIN_ANGRY, SoundSource.HOSTILE, 1f, 1.3f);
            } else {
                for (Mob other : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(6),
                        o -> o != mob && o instanceof Enemy && !o.isVehicle() && !o.isPassenger() && o.getBbWidth() >= mob.getBbWidth() * 0.6)) {
                    if (mob.startRiding(other, true, true)) {
                        level.playSound(null, mob.blockPosition(), SoundEvents.HOGLIN_ANGRY, SoundSource.HOSTILE, 1f, 1.3f);
                        break;
                    }
                }
            }
        }
        if (data.has(Ability.RECRUITER)) tickRecruiter(level, mob, data, st, now);
        if (data.has(Ability.REGENERATIVE) && now % 40 < 5 && now - st.lastHurt >= 60 && mob.getHealth() < mob.getMaxHealth()) {
            mob.heal(1f);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, mob.getX(), mob.getY() + mob.getBbHeight(), mob.getZ(), 2, 0.3, 0.2, 0.3, 0);
        }
        if (data.has(Ability.LIGHTSNUFFER) && now >= st.snuffAt) {
            st.snuffAt = now + 240;
            if (countLights(level, mob.blockPosition(), 6) > 0) {
                level.playSound(null, mob.blockPosition(), SoundEvents.BREEZE_INHALE, SoundSource.HOSTILE, 1f, 0.7f);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY() + mob.getBbHeight(), mob.getZ(), 10, 0.4, 0.3, 0.4, 0.01);
                Snuffer.snuff(level, mob.blockPosition(), 6, 240);
            }
        }
        if (data.has(Ability.CLIMBER) && mob.horizontalCollision && now % 20 < 5) {
            level.playSound(null, mob.blockPosition(), SoundEvents.SPIDER_STEP, SoundSource.HOSTILE, 0.5f, 0.6f);
        }
    }

    private static void tickCling(Mob mob, State st, long now) {
        Player p = st.clingTo;
        if (p.isShiftKeyDown()) st.sneakTicks++; else st.sneakTicks = 0;
        if (!p.isAlive() || p.isSpectator() || now >= st.clingUntil || st.sneakTicks >= 20 || mob.distanceToSqr(p) > 16) {
            st.clingTo = null;
            return;
        }
        mob.snapTo(p.getX(), p.getY() + p.getBbHeight() * 0.85, p.getZ(), mob.getYRot(), mob.getXRot());
        mob.setDeltaMovement(Vec3.ZERO);
        mob.syncVelocity = true;
    }

    private static void tickRecruiter(ServerLevel level, Mob mob, EnhancedData data, State st, long now) {
        if (st.recruitTarget == null) {
            if (now < st.recruitAt || data.recruits >= 2) return;
            st.recruitAt = now + 400;
            for (Mob o : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(12),
                    o -> o != mob && o instanceof Enemy && o.isAlive() && data(o) == null && !o.entityTags().contains(EnhancedData.NO_ENHANCE))) {
                st.recruitTarget = o;
                st.channelStart = 0;
                st.recruitHits = 0;
                break;
            }
            return;
        }
        Mob t = st.recruitTarget;
        if (!t.isAlive() || data(t) != null || mob.distanceToSqr(t) > 24 * 24) { st.recruitTarget = null; return; }
        if (mob.distanceToSqr(t) > 9) {
            mob.getNavigation().moveTo(t, 1.1);
            st.channelStart = 0;
            return;
        }
        mob.getNavigation().stop();
        if (st.channelStart == 0) {
            st.channelStart = now;
            t.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0, false, false));
            level.playSound(null, mob.blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 1f, 1.2f);
        }
        Vec3 a = mob.getEyePosition(), b = t.position().add(0, t.getBbHeight() * 0.5, 0);
        for (int i = 0; i <= 6; i++) {
            Vec3 p = a.lerp(b, i / 6.0);
            level.sendParticles(RECRUIT_BEAM, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0);
        }
        if (now - st.channelStart >= 120) {
            List<Ability> pool = new ArrayList<>();
            for (Ability ab : Ability.values()) if (ab != Ability.RECRUITER && ab.allowedFor(t)) pool.add(ab);
            enhance(level, t, 1, false, List.of(pool.get(level.getRandom().nextInt(pool.size()))));
            data.recruits++;
            mob.setAttached(EnhancedData.TYPE, data);
            st.recruitTarget = null;
            level.playSound(null, t.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1f, 1f);
        }
    }

    /** Climber: mobs with it climb walls like spiders. */
    public static boolean climbs(LivingEntity e) {
        if (!(e instanceof Mob) || !e.horizontalCollision) return false;
        EnhancedData d = data(e);
        return d != null && d.has(Ability.CLIMBER);
    }

    // ------------------------------------------------------------------ damage & death

    private static boolean allowDamage(LivingEntity target, DamageSource source, float amount) {
        EnhancedData d = data(target);
        if (d != null && d.has(Ability.SHELL) && source.is(DamageTypeTags.IS_PROJECTILE) && target.level() instanceof ServerLevel level) {
            level.playSound(null, target.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 1f, 1.4f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()),
                    target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 8, 0.2, 0.2, 0.2, 0.1);
            return false;
        }
        return true;
    }

    private static void afterDamage(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
        if (!(victim.level() instanceof ServerLevel level)) return;
        Entity attacker = source.getEntity();
        // abilities of the attacker
        if (attacker instanceof Mob m && taken > 0) {
            EnhancedData ad = data(m);
            if (ad != null) {
                if (ad.has(Ability.POISON)) victim.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0));
                if (ad.has(Ability.EFFECTIVE)) {
                    victim.addEffect(randomEffect(m.getRandom()));
                    level.sendParticles(ParticleTypes.WITCH, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 6, 0.3, 0.3, 0.3, 0.05);
                }
            }
        }
        // bookkeeping on an enhanced victim
        if (victim instanceof Mob vm && data(vm) != null) {
            State st = state(vm);
            st.lastHurt = level.getGameTime();
            st.totalDamage += taken;
            if (attacker instanceof Player p) {
                st.playerDamage += taken;
                if (st.clingTo == p) st.clingTo = null;
                if (st.channelStart > 0 && ++st.recruitHits >= 2) {
                    if (st.recruitTarget != null) st.recruitTarget.removeEffect(MobEffects.GLOWING);
                    st.recruitTarget = null;
                    st.channelStart = 0;
                }
            }
        }
    }

    private static MobEffectInstance randomEffect(RandomSource r) {
        return switch (r.nextInt(6)) {
            case 0 -> new MobEffectInstance(MobEffects.SLOWNESS, 120, 0);
            case 1 -> new MobEffectInstance(MobEffects.WEAKNESS, 120, 0);
            case 2 -> new MobEffectInstance(MobEffects.MINING_FATIGUE, 200, 0);
            case 3 -> new MobEffectInstance(MobEffects.BLINDNESS, 60, 0);
            case 4 -> new MobEffectInstance(MobEffects.LEVITATION, 30, 0);
            default -> new MobEffectInstance(MALNOURISHED, 200, 0);
        };
    }

    private static void afterDeath(LivingEntity entity, DamageSource source) {
        if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        EnhancedData d = data(mob);
        if (d == null) return;
        State st = STATES.remove(mob);
        Vec3 pos = mob.position();
        boolean pays = d.reward && st != null && st.totalDamage > 0 && st.playerDamage >= st.totalDamage * 0.5f;
        List<ItemStack> loot = pays ? rollRewards(level, d) : List.of();
        if (d.has(Ability.SPLITTER)) split(level, mob);
        if (d.has(Ability.EXPLODY)) {
            level.playSound(null, mob.blockPosition(), SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, 1f, 0.8f);
            level.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y + 0.5, pos.z, 15, 0.3, 0.3, 0.3, 0.02);
            DELAYED.add(new Delayed(level, pos, level.getGameTime() + 20, () -> {
                level.explode(null, pos.x, pos.y + 0.5, pos.z, 2f, Level.ExplosionInteraction.NONE);
                dropAll(level, pos, loot);
            }));
        } else {
            dropAll(level, pos, loot);
        }
    }

    private static void dropAll(ServerLevel level, Vec3 pos, List<ItemStack> loot) {
        for (ItemStack s : loot) {
            var item = new net.minecraft.world.entity.item.ItemEntity(level, pos.x, pos.y + 0.5, pos.z, s);
            item.setDefaultPickUpDelay();
            level.addFreshEntity(item);
        }
    }

    public static List<ItemStack> rollRewards(ServerLevel level, EnhancedData d) {
        RandomSource r = level.getRandom();
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < d.abilities.size(); i++) out.add(rollOne(level, r));
        if (r.nextFloat() < 0.10f) out.add(new ItemStack(ModItems.DEEP_SHARD));
        return out;
    }

    private static ItemStack rollOne(ServerLevel level, RandomSource r) {
        while (true) {
            int roll = r.nextInt(100);
            if (roll < 25) return new ItemStack(Items.EXPERIENCE_BOTTLE, 8 + r.nextInt(9));
            if (roll < 45) return new ItemStack(Items.BREAD, 4 + r.nextInt(5));
            if (roll < 60) return new ItemStack(Items.COOKED_BEEF, 2 + r.nextInt(3));
            if (roll < 75) return new ItemStack(Items.COPPER_INGOT, 4 + r.nextInt(13));
            if (roll < 85) return new ItemStack(Items.IRON_INGOT, 4 + r.nextInt(5));
            if (roll < 93) return new ItemStack(Items.GOLD_INGOT, 4 + r.nextInt(5));
            if (roll < 96) return new ItemStack(Items.GOLDEN_APPLE);
            if (roll < 99) return new ItemStack(Items.DIAMOND, 1 + r.nextInt(3));
            if (!AgeManager.current().enchanting()) continue; // books wait for the Enchanting Age
            var enchants = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getTagOrEmpty(EnchantmentTags.ON_RANDOM_LOOT);
            List<Holder<net.minecraft.world.item.enchantment.Enchantment>> list = new ArrayList<>();
            enchants.forEach(list::add);
            return EnchantmentHelper.enchantItem(r, new ItemStack(Items.BOOK), 5 + r.nextInt(6), list.stream());
        }
    }

    private static void split(ServerLevel level, Mob mob) {
        for (int i = 0; i < 2; i++) {
            Entity created = mob.getType().create(level, EntitySpawnReason.MOB_SUMMONED);
            if (!(created instanceof Mob copy)) continue;
            copy.addTag(EnhancedData.NO_ENHANCE);
            copy.snapTo(mob.getX() + (i == 0 ? 0.4 : -0.4), mob.getY(), mob.getZ(), mob.getYRot(), 0);
            addModifier(copy, Attributes.SCALE, SPLIT_ID, -0.4);
            AttributeInstance hp = copy.getAttribute(Attributes.MAX_HEALTH);
            if (hp != null) hp.addOrReplacePermanentModifier(new AttributeModifier(SPLIT_ID, -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            copy.setHealth(copy.getMaxHealth());
            if (mob.getTarget() != null) copy.setTarget(mob.getTarget());
            level.addFreshEntity(copy);
        }
        level.sendParticles(WOBBLE, mob.getX(), mob.getY() + 0.5, mob.getZ(), 20, 0.4, 0.4, 0.4, 0);
        level.playSound(null, mob.blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1f, 0.8f);
    }

    public static void clear() {
        QUEUE.clear();
        DELAYED.clear();
        STATES.clear();
        Snuffer.restoreAll();
    }
}
