package com.minceraft.enchant;

import com.minceraft.Minceraft;
import com.minceraft.boon.PrivateView;
import com.minceraft.cave.OreScan;
import com.minceraft.cave.Ores;
import com.minceraft.cave.PlacedBlocks;
import com.minceraft.survival.Durability;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The enchantment overhaul. Stat enchantments are emptied by data overrides and stripped from items here;
 * the new enchantments' behaviour lives in this class (Stride and Bracing's knockback part are attributes in
 * their JSON).
 */
public final class Enchants {
    public static final ResourceKey<Enchantment> PARRY = key("parry"), LUNGE = key("lunge"), CLEAVE = key("cleave"),
            TIMBER = key("timber"), ECHO_SENSE = key("echo_sense"), STEADY = key("steady"), UNEARTH = key("unearth"),
            RICOCHET = key("ricochet"), TETHER = key("tether"), PINNING = key("pinning"), GRAPPLE = key("grapple"),
            LANTERNHEART = key("lanternheart"), BRACING = key("bracing"), STRIDE = key("stride"),
            WALLKICK = key("wallkick"), SURE_FOOT = key("sure_foot");
    public static final TagKey<Enchantment> REMOVED = TagKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "removed"));

    static final int PARRY_WINDOW = 6, PARRY_COOLDOWN = 60, LUNGE_COOLDOWN = 160, TIMBER_LIMIT = 128;
    private static final String BOUNCED = "minceraft.bounced";
    private static final Map<UUID, Long> PARRY_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> LUNGE_READY = new HashMap<>();
    private static final Map<UUID, Kick> KICKS = new HashMap<>();
    private static boolean cleaving;

    private record Kick(boolean jumpHeld, int used, long lastAt) {}

    private Enchants() {}

    private static ResourceKey<Enchantment> key(String name) {
        return ResourceKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, name));
    }

    /** Level of {@code key} on {@code stack} (0 when broken). Works on both sides. */
    public static int level(Level level, ItemStack stack, ResourceKey<Enchantment> key) {
        if (stack.isEmpty() || !stack.isEnchanted() || Durability.isBroken(stack)) return 0;
        var holder = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key);
        return holder.map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack)).orElse(0);
    }

    public static int level(LivingEntity e, EquipmentSlot slot, ResourceKey<Enchantment> key) {
        return level(e.level(), e.getItemBySlot(slot), key);
    }

    public static void init() {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(ItemTags.SWORDS) || level(level, stack, PARRY) == 0 || player.getCooldowns().isOnCooldown(stack)) return InteractionResult.PASS;
            if (player instanceof ServerPlayer sp) parry(sp, stack);
            return InteractionResult.SUCCESS;
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(Enchants::allowDamage);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (taken <= 0 || !(entity.level() instanceof ServerLevel level)) return;
            if (source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getWeaponItem() != null && level(level, arrow.getWeaponItem(), PINNING) > 0) pin(level, entity);
            if (!cleaving && source.getDirectEntity() instanceof ServerPlayer p && source.getEntity() == p && source.is(DamageTypes.PLAYER_ATTACK)
                    && level(p, EquipmentSlot.MAINHAND, CLEAVE) > 0) cleave(level, p, entity, taken);
        });
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
            if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp) || sp.isCreative()) return;
            ItemStack tool = sp.getMainHandItem();
            if (state.is(BlockTags.LOGS) && !sp.isShiftKeyDown() && level(sl, tool, TIMBER) > 0) timber(sl, sp, pos, state);
            if (state.is(BlockTags.BASE_STONE_OVERWORLD) && level(sl, tool, UNEARTH) > 0 && sl.getRandom().nextFloat() < 0.01f) unearth(sl, pos);
        });
    }

    // ---- per-tick: stripping removed enchantments, Echo-sense pings, Wallkick ----

    public static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            long t = p.level().getGameTime() + (p.getUUID().hashCode() & 0xff);
            if (t % 100 == 0) strip(p);
            if (t % 40 == 0 && level(p, EquipmentSlot.MAINHAND, ECHO_SENSE) > 0) echo(p);
            wallkick(p);
            reel(p);
        }
    }

    // ---- Reeling (Tether, Grapple): pulled to a point over a few ticks, on the ground or in the air ----

    private record Reel(Vec3 to, long until) {}
    private static final Map<UUID, Reel> REELS = new HashMap<>();
    static final int REEL_TICKS = 40;

    /** Start pulling {@code p} toward {@code to}. Each tick sets their velocity, so ground friction can't stall it. */
    static void startReel(ServerPlayer p, Vec3 to) {
        REELS.put(p.getUUID(), new Reel(to, p.level().getGameTime() + REEL_TICKS));
        reel(p);
    }

    private static void reel(ServerPlayer p) {
        Reel r = REELS.get(p.getUUID());
        if (r == null) return;
        Vec3 d = r.to().subtract(p.position());
        double dist = d.length();
        if (dist < 1.2 || p.level().getGameTime() > r.until() || p.isShiftKeyDown() || !p.isAlive() || p.isPassenger()) {
            REELS.remove(p.getUUID());
            return;
        }
        double speed = Math.min(1.4, 0.35 + dist * 0.15);
        Vec3 v = d.normalize().scale(speed);
        // a little lift so the pull clears the ground and steps, and cancels gravity on the way
        p.setDeltaMovement(v.x, v.y + (p.onGround() ? 0.3 : 0.08), v.z);
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
        p.resetFallDistance();
        if (p.level().getGameTime() % 3 == 0) ((ServerLevel) p.level()).sendParticles(ParticleTypes.CRIT, p.getX(), p.getY() + 0.5, p.getZ(), 2, 0.2, 0.2, 0.2, 0.02);
    }

    public static boolean reeling(ServerPlayer p) { return REELS.containsKey(p.getUUID()); }

    public static void forget(UUID id) {
        PARRY_UNTIL.remove(id);
        LUNGE_READY.remove(id);
        KICKS.remove(id);
        REELS.remove(id);
    }

    /** Remove stat enchantments from everything a player carries. Books left with nothing become plain books. */
    public static void strip(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            ItemStack fixed = stripped(s);
            if (fixed != s) inv.setItem(i, fixed);
        }
    }

    /** {@code stack} without removed enchantments, or the same instance if it had none. */
    public static ItemStack stripped(ItemStack stack) {
        if (stack.isEmpty()) return stack;
        boolean changed = false;
        for (var type : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) {
            ItemEnchantments e = stack.get(type);
            if (e == null || e.isEmpty()) continue;
            boolean any = false;
            for (Holder<Enchantment> h : e.keySet()) if (h.is(REMOVED)) { any = true; break; }
            if (!any) continue;
            ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(e);
            m.removeIf(h -> h.is(REMOVED));
            stack.set(type, m.toImmutable());
            changed = true;
        }
        if (!changed) return stack;
        if (stack.is(Items.ENCHANTED_BOOK)) {
            ItemEnchantments left = stack.get(DataComponents.STORED_ENCHANTMENTS);
            if (left == null || left.isEmpty()) return new ItemStack(Items.BOOK, stack.getCount());
        }
        return stack.copy();
    }

    // ---- Parry ----

    private static void parry(ServerPlayer p, ItemStack stack) {
        long now = p.level().getGameTime();
        PARRY_UNTIL.put(p.getUUID(), now + PARRY_WINDOW);
        p.getCooldowns().addCooldown(stack, PARRY_COOLDOWN);
        p.level().playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8f, 1.6f);
    }

    public static boolean isParrying(Player p) {
        Long until = PARRY_UNTIL.get(p.getUUID());
        return until != null && p.level().getGameTime() <= until;
    }

    private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
        if (victim instanceof ServerPlayer p) {
            // Parry: a melee hit during the stance does nothing and staggers the attacker.
            if (isParrying(p) && source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker && attacker != p) {
                PARRY_UNTIL.remove(p.getUUID());
                ServerLevel level = (ServerLevel) p.level();
                Vec3 push = attacker.position().subtract(p.position()).multiply(1, 0, 1).normalize();
                attacker.push(push.x * 0.9, 0.25, push.z * 0.9);
                attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 2));
                attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30, 0));
                if (attacker instanceof Mob m) m.getNavigation().stop();
                attacker.syncVelocity = true;
                level.playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1f, 1.3f);
                level.playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.3f, 2f);
                Vec3 mid = p.getEyePosition().add(attacker.getEyePosition()).scale(0.5);
                level.sendParticles(ParticleTypes.CRIT, mid.x, mid.y, mid.z, 12, 0.2, 0.2, 0.2, 0.3);
                return false;
            }
            // Sure-foot: no dripstone damage.
            if ((source.is(DamageTypes.STALAGMITE) || source.is(DamageTypes.FALLING_STALACTITE)) && level(p, EquipmentSlot.FEET, SURE_FOOT) > 0) return false;
        }
        return true;
    }

    // ---- Lunge (sneak + swing) ----

    /** The player swung their main hand (attack or punch at air). */
    public static void onSwing(ServerPlayer p) {
        if (!p.isShiftKeyDown() || !p.onGround() || level(p, EquipmentSlot.MAINHAND, LUNGE) == 0) return;
        long now = p.level().getGameTime();
        if (now < LUNGE_READY.getOrDefault(p.getUUID(), 0L)) return;
        LUNGE_READY.put(p.getUUID(), now + LUNGE_COOLDOWN);
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        p.setDeltaMovement(look.x * 1.35, 0.2, look.z * 1.35); // about 4 blocks
        p.syncVelocity = true;
        ServerLevel level = (ServerLevel) p.level();
        level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8f, 1.4f);
        level.playSound(null, p.blockPosition(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.6f, 1.2f);
        level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 6, 0.2, 0.05, 0.2, 0.02);
    }

    // ---- Cleave ----

    private static void cleave(ServerLevel level, ServerPlayer p, LivingEntity first, float damage) {
        boolean pvp = first instanceof Player;
        LivingEntity second = null;
        double best = 9;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, first.getBoundingBox().inflate(3),
                e -> e != p && e != first && e.isAlive() && (pvp ? e instanceof Player : e instanceof Enemy))) {
            double d = e.distanceToSqr(first);
            if (d < best) { best = d; second = e; }
        }
        if (second == null) return;
        cleaving = true;
        try {
            second.hurtServer(level, level.damageSources().playerAttack(p), damage * 0.6f);
        } finally {
            cleaving = false;
        }
        Vec3 a = first.position().add(0, first.getBbHeight() / 2, 0), b = second.position().add(0, second.getBbHeight() / 2, 0);
        for (int i = 0; i <= 4; i++) {
            Vec3 at = a.lerp(b, i / 4.0);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    // ---- Pinning ----

    private static void pin(ServerLevel level, LivingEntity target) {
        target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20, 9, false, false, true));
        if (target instanceof Mob m) m.getNavigation().stop();
        target.setDeltaMovement(0, Math.min(0, target.getDeltaMovement().y), 0);
        target.syncVelocity = true;
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), target.getY() + 0.2, target.getZ(), 10, 0.3, 0.1, 0.3, 0.05);
        level.playSound(null, target.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1f, 0.8f);
    }

    // ---- Ricochet and Tether (arrow hits a block) ----

    /** Returns true to cancel the arrow sticking (it bounced instead). */
    public static boolean arrowHitBlock(AbstractArrow arrow, BlockHitResult hit) {
        if (!(arrow.level() instanceof ServerLevel level) || arrow.getWeaponItem() == null) return false;
        ItemStack weapon = arrow.getWeaponItem();
        if (level(level, weapon, TETHER) > 0 && arrow.getOwner() instanceof ServerPlayer owner && owner.level() == level) {
            Vec3 to = hit.getLocation().subtract(owner.position());
            double dist = to.length();
            if (dist > 2 && dist < 48) {
                Direction f = hit.getDirection();
                // feet end up just off the struck face: on top of a floor, beside a wall with the arrow at chest height
                startReel(owner, hit.getLocation().add(f.getStepX() * 0.6, f == Direction.UP ? 0.05 : f == Direction.DOWN ? -1.9 : -1.0, f.getStepZ() * 0.6));
                level.playSound(null, owner.blockPosition(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1f, 0.6f);
            }
            return false;
        }
        if (level(level, weapon, RICOCHET) > 0 && !arrow.entityTags().contains(BOUNCED)) {
            Vec3 v = arrow.getDeltaMovement();
            Direction face = hit.getDirection();
            Vec3 reflected = switch (face.getAxis()) {
                case X -> new Vec3(-v.x, v.y, v.z);
                case Y -> new Vec3(v.x, -v.y, v.z);
                case Z -> new Vec3(v.x, v.y, -v.z);
            };
            Vec3 at = hit.getLocation().add(face.getStepX() * 0.1, face.getStepY() * 0.1, face.getStepZ() * 0.1);
            arrow.setPos(at.x, at.y, at.z);
            arrow.setDeltaMovement(reflected.scale(0.75));
            arrow.addTag(BOUNCED);
            arrow.syncVelocity = true;
            level.playSound(null, hit.getBlockPos(), SoundEvents.TRIDENT_HIT_GROUND, SoundSource.PLAYERS, 0.8f, 1.6f);
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.05, 0.05, 0.05, 0.1);
            return true;
        }
        return false;
    }

    // ---- Grapple ----

    /** Reeling in a hook stuck on a block pulls the owner toward it. */
    public static void grapple(FishingHook hook, ItemStack rod) {
        if (!(hook.level() instanceof ServerLevel level) || !(hook.getPlayerOwner() instanceof ServerPlayer owner)) return;
        if (hook.getHookedIn() != null || hook.isInWater() || level(level, rod, GRAPPLE) == 0) return;
        if (level.noCollision(hook, hook.getBoundingBox().inflate(0.1))) return; // not resting on a block
        Vec3 to = hook.position().subtract(owner.position());
        double dist = to.length();
        if (dist < 1.5) return;
        startReel(owner, hook.position());
        level.playSound(null, owner.blockPosition(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1f, 0.8f);
    }

    // ---- Timber ----

    private static void timber(ServerLevel level, ServerPlayer p, BlockPos start, BlockState state) {
        Block log = state.getBlock();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> logs = new ArrayList<>();
        queue.add(start);
        seen.add(start);
        int leaves = 0;
        while (!queue.isEmpty() && logs.size() < TIMBER_LIMIT) {
            BlockPos cur = queue.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = cur.offset(dx, dy, dz);
                if (!seen.add(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.is(log) && !PlacedBlocks.isPlaced(level, n)) { logs.add(n); queue.add(n); }
                else if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT)) leaves++;
            }
        }
        if (logs.isEmpty() || leaves < 4) return; // not a natural tree
        logs.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
        for (BlockPos pos : logs) level.destroyBlock(pos, true, p);
        level.playSound(null, start, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.2f, 0.6f);
    }

    // ---- Unearth ----

    private static void unearth(ServerLevel level, BlockPos pos) {
        RandomSource r = level.getRandom();
        int roll = r.nextInt(100);
        ItemStack loot;
        if (roll < 22) loot = new ItemStack(Items.IRON_NUGGET, 3 + r.nextInt(4));
        else if (roll < 38) loot = new ItemStack(Items.GOLD_NUGGET, 2 + r.nextInt(4));
        else if (roll < 52) loot = new ItemStack(Items.COAL, 1 + r.nextInt(3));
        else if (roll < 64) loot = new ItemStack(Items.RAW_COPPER, 1 + r.nextInt(2));
        else if (roll < 74) loot = new ItemStack(Items.FLINT, 1 + r.nextInt(2));
        else if (roll < 83) loot = new ItemStack(Items.BONE, 1 + r.nextInt(2));
        else if (roll < 91) loot = new ItemStack(Items.AMETHYST_SHARD, 1 + r.nextInt(2));
        else if (roll < 97) loot = new ItemStack(Items.LAPIS_LAZULI, 2 + r.nextInt(3));
        else loot = new ItemStack(Items.EMERALD);
        Block.popResource(level, pos, loot);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.4f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0);
    }

    // ---- Echo-sense ----

    private static void echo(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.level();
        List<BlockPos> ores = OreScan.exposedOres(level, p.blockPosition(), 16, 3);
        for (BlockPos o : ores) {
            int value = Ores.baseValue(level.getBlockState(o));
            float pitch = 0.6f + Math.min(8, value) * 0.15f; // rarer ore rings higher
            p.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_BELL, SoundSource.PLAYERS,
                    o.getX() + 0.5, o.getY() + 0.5, o.getZ() + 0.5, 0.9f, pitch, level.getRandom().nextLong()));
        }
    }

    // ---- Steady, Bracing, Lanternheart, Sure-foot (hooks) ----

    public static double steadyMultiplier(ServerPlayer p) { return level(p, EquipmentSlot.MAINHAND, STEADY) > 0 ? 0.8 : 1.0; }

    public static float collapseMultiplier(LivingEntity e) { return level(e, EquipmentSlot.CHEST, BRACING) > 0 ? 0.7f : 1f; }

    /** Light level the helmet gives (7 with Lanternheart). */
    public static int lanternheart(ServerPlayer p) { return level(p, EquipmentSlot.HEAD, LANTERNHEART) > 0 ? 7 : 0; }

    /** Block friction under an entity, with ice and slime made grippy by Sure-foot. Runs on both sides. */
    public static float friction(LivingEntity e, float friction) {
        return friction > 0.6f && e instanceof Player && level(e, EquipmentSlot.FEET, SURE_FOOT) > 0 ? 0.6f : friction;
    }

    // ---- Wallkick ----

    private static void wallkick(ServerPlayer p) {
        Kick k = KICKS.get(p.getUUID());
        boolean jump = p.getLastClientInput().jump();
        if (p.onGround() || p.isInWater()) {
            if (k != null && (k.used() != 0 || k.jumpHeld() != jump)) KICKS.put(p.getUUID(), new Kick(jump, 0, k.lastAt()));
            else if (k == null && jump) KICKS.put(p.getUUID(), new Kick(true, 0, 0));
            return;
        }
        if (k == null) k = new Kick(false, 0, 0);
        long now = p.level().getGameTime();
        if (jump && !k.jumpHeld() && k.used() < 3 && now - k.lastAt() > 5 && !p.isFallFlying()
                && level(p, EquipmentSlot.FEET, WALLKICK) > 0) {
            Direction wall = wallBeside(p);
            if (wall != null) {
                Vec3 away = new Vec3(-wall.getStepX(), 0, -wall.getStepZ());
                p.setDeltaMovement(away.x * 0.45, 0.62, away.z * 0.45);
                p.syncVelocity = true;
                p.fallDistance = 0;
                BlockPos wallPos = p.blockPosition().relative(wall);
                BlockState ws = p.level().getBlockState(wallPos);
                p.level().playSound(null, p.blockPosition(), ws.getSoundType().getStepSound(), SoundSource.PLAYERS, 0.9f, 1.2f);
                ((ServerLevel) p.level()).sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ws),
                        p.getX() + wall.getStepX() * 0.4, p.getY() + 0.5, p.getZ() + wall.getStepZ() * 0.4, 8, 0.1, 0.3, 0.1, 0.05);
                k = new Kick(true, k.used() + 1, now);
                KICKS.put(p.getUUID(), k);
                return;
            }
        }
        KICKS.put(p.getUUID(), new Kick(jump, k.used(), k.lastAt()));
    }

    private static Direction wallBeside(Player p) {
        AABB box = p.getBoundingBox();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!p.level().noCollision(p, box.move(d.getStepX() * 0.2, 0, d.getStepZ() * 0.2))) return d;
        }
        return null;
    }
}
