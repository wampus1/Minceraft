package com.minceraft.boon;

import com.minceraft.config.ModConfig;
import com.minceraft.util.Fx;
import com.minceraft.util.Msg;
import com.mojang.math.Transformation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A boon pick shown in the world: a deepslate pillar that rises out of the floor near its owner, topped by three
 * orbs. The owner looks at an orb to read it and right-clicks to take it. Built from display and interaction
 * entities tagged {@link #TAG}; they are never saved for long (orphans are discarded on load) because the options
 * live in the owner's {@link BoonState}.
 */
public final class BoonPillar {
    public static final String TAG = "minceraft.boon_pillar";
    public static final String ORB_TAG = "minceraft.boon_orb";
    static final int RISE_TICKS = 30, CHIME_TICKS = 160;
    private static final float HEIGHT = 2.2f;
    /** The models' floor is 1.5 blocks below their centre; SUNK is how far the pillar starts under the floor. */
    private static final float BASE_LIFT = 1.5f, SUNK = 2.6f;
    private static final Map<UUID, Pillar> PILLARS = new HashMap<>();

    static final class Pillar {
        final UUID owner;
        final ServerLevel level;
        final BlockPos base;
        final List<Boon> options;
        final List<Entity> parts = new ArrayList<>();
        final Map<UUID, Boon> orbs = new HashMap<>();
        final List<Vec3> orbSpots = new ArrayList<>();
        final long born;
        Display.ItemDisplay column;
        boolean topped;
        Boon looking;
        final List<Display.TextDisplay> labels = new ArrayList<>();
        final List<Display.ItemDisplay> icons = new ArrayList<>();
        final List<Display.ItemDisplay> arms = new ArrayList<>();

        Pillar(UUID owner, ServerLevel level, BlockPos base, List<Boon> options, long born) {
            this.owner = owner; this.level = level; this.base = base; this.options = options; this.born = born;
        }

        Vec3 center() { return new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5); }

        void discard() { for (Entity e : parts) e.discard(); parts.clear(); }
    }

    private BoonPillar() {}

    public static boolean has(UUID owner) { return PILLARS.containsKey(owner); }

    public static BlockPos position(UUID owner) {
        Pillar p = PILLARS.get(owner);
        return p == null ? null : p.base;
    }

    /**
     * Raise a pillar near {@code p} with the given options. Returns false (silently) if there's no room for one
     * nearby yet; the caller tries again later. {@code adjacent} puts it 2-4 blocks away (ops command).
     */
    static boolean raise(ServerPlayer p, List<Boon> options, boolean adjacent) {
        remove(p.getUUID());
        ServerLevel level = (ServerLevel) p.level();
        BlockPos spot = adjacent ? findSpot(level, p.blockPosition(), level.getRandom(), 2, 4, 2)
                : findSpot(level, p.blockPosition(), level.getRandom(), ModConfig.get().shrine.pillarMinDistance, ModConfig.get().shrine.pillarMaxDistance, 3);
        if (spot == null) return false;
        Pillar pillar = new Pillar(p.getUUID(), level, spot, options, level.getGameTime());
        // registered before anything spawns: the load hook discards pillar entities it doesn't know about
        PILLARS.put(p.getUUID(), pillar);
        Display.ItemDisplay column = model(level, "boon_pillar");
        if (column == null) { PILLARS.remove(p.getUUID()); return false; }
        column.setPos(pillar.center());
        // starts sunk into the floor, then rises (interpolated on the client)
        column.setTransformation(new Transformation(new Vector3f(0, BASE_LIFT - SUNK, 0), null, null, null));
        pillar.column = column;
        spawn(pillar, column);
        level.playSound(null, spot, SoundEvents.WARDEN_EMERGE, SoundSource.BLOCKS, 0.5f, 1.6f);
        return true;
    }

    /** An item display showing one of the pillar's models (assets/minceraft/items/{@code name}). */
    private static Display.ItemDisplay model(ServerLevel level, String name) {
        Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        if (d == null) return null;
        ItemStack stack = new ItemStack(net.minecraft.world.item.Items.DEEPSLATE);
        stack.set(net.minecraft.core.component.DataComponents.ITEM_MODEL, net.minecraft.resources.Identifier.fromNamespaceAndPath(com.minceraft.Minceraft.MOD_ID, name));
        d.setItemStack(stack);
        d.setItemTransform(ItemDisplayContext.FIXED);
        d.setViewRange(2f);
        d.setBrightnessOverride(new net.minecraft.util.Brightness(9, 0));
        return d;
    }

    /** Yaw that turns an arm model (which renders pointing to +z) toward the orb at angle {@code a}. */
    static Quaternionf armYaw(double a) { return new Quaternionf().rotationY((float) (Math.PI / 2 - a)); }

    private static void spawn(Pillar pillar, Entity e) {
        e.addTag(TAG);
        pillar.parts.add(e);
        pillar.level.addFreshEntity(e);
    }

    private static void chime(ServerPlayer p, Pillar pillar) {
        Vec3 c = pillar.center();
        p.connection.send(new ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.AMETHYST_BLOCK_RESONATE), SoundSource.PLAYERS, c.x, c.y + 1.5, c.z, 2.5f, 1.2f, 0));
        p.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_CHIME, SoundSource.PLAYERS, c.x, c.y + 1.5, c.z, 2.5f, 1.4f, 0));
    }

    /** Finish the rise: animate the column up, then add the orbs, their labels and hitboxes. */
    private static void top(Pillar pillar) {
        pillar.topped = true;
        ServerLevel level = pillar.level;
        Vec3 c = pillar.center();
        for (int i = 0; i < pillar.options.size(); i++) {
            Boon b = pillar.options.get(i);
            double a = Math.PI * 2 * i / pillar.options.size() + Math.PI / 2;
            Vec3 spot = new Vec3(c.x + Math.cos(a) * 0.75, c.y + HEIGHT + 0.45, c.z + Math.sin(a) * 0.75);
            pillar.orbSpots.add(spot);
            Display.ItemDisplay arm = model(level, "boon_pillar_arm");
            if (arm != null) {
                arm.setPos(c);
                arm.setTransformation(new Transformation(new Vector3f(0, BASE_LIFT, 0), armYaw(a), new Vector3f(0.2f, 0.2f, 0.2f), null));
                spawn(pillar, arm);
                pillar.arms.add(arm);
            }
            Display.ItemDisplay icon = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
            if (icon != null) {
                icon.setItemStack(new ItemStack(b.icon));
                icon.setItemTransform(ItemDisplayContext.GROUND);
                icon.setBillboardConstraints(Display.BillboardConstraints.VERTICAL);
                icon.setTransformation(new Transformation(null, null, new Vector3f(0.9f, 0.9f, 0.9f), null));
                icon.setPos(spot);
                icon.setBrightnessOverride(new net.minecraft.util.Brightness(15, 15));
                spawn(pillar, icon);
                pillar.icons.add(icon);
            }
            Display.TextDisplay label = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
            if (label != null) {
                label.setText(name(b, Boons.nextLevel(pillar.owner, level.getServer(), b)));
                label.setBillboardConstraints(Display.BillboardConstraints.CENTER);
                label.setTransformation(new Transformation(null, null, new Vector3f(0.5f, 0.5f, 0.5f), null));
                label.setPos(spot.add(0, 0.45, 0));
                label.setViewRange(0.5f);
                spawn(pillar, label);
                pillar.labels.add(label);
            }
            Interaction hit = EntityTypes.INTERACTION.create(level, EntitySpawnReason.TRIGGERED);
            if (hit != null) {
                hit.setWidth(0.6f);
                hit.setHeight(0.6f);
                hit.setResponse(true);
                hit.setPos(spot.add(0, -0.3, 0));
                hit.addTag(ORB_TAG);
                pillar.orbs.put(hit.getUUID(), b);
                spawn(pillar, hit);
            }
        }
        level.playSound(null, pillar.base, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.2f, 1.0f);
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(pillar.owner);
        if (owner != null) chime(owner, pillar);
    }

    static Component name(Boon b, int level) {
        return Component.translatable("boon.minceraft." + b.id()).append(" " + Boon.roman(level)).withStyle(ChatFormatting.AQUA);
    }

    static Component description(Boon b, int level) {
        double v = b.value(level);
        String shown = switch (b) {
            case GREED -> String.format("%.1f", v);
            case STEADY_HANDS, TOUGH_HIDE, FLEET, SURE_GRIP, IRON_STOMACH, SEASONED, BRACING -> String.valueOf(Math.round(v * 100));
            case STONESKIN -> String.valueOf((int) v / 2);
            default -> String.valueOf((int) v);
        };
        String extra = b == BULWARK ? String.valueOf(level * 10) : b == KEEN_EARS ? String.valueOf(4 + level * 4) : "";
        return Component.translatable("boon.minceraft." + b.id() + ".desc", shown, extra).withStyle(ChatFormatting.GRAY);
    }

    private static final Boon BULWARK = Boon.BULWARK, KEEN_EARS = Boon.KEEN_EARS;

    public static void tick(MinecraftServer server) {
        if (PILLARS.isEmpty()) return;
        ModConfig.Shrine cfg = ModConfig.get().shrine;
        Iterator<Map.Entry<UUID, Pillar>> it = PILLARS.entrySet().iterator();
        List<UUID> rerise = new ArrayList<>();
        while (it.hasNext()) {
            Pillar pillar = it.next().getValue();
            ServerPlayer owner = server.getPlayerList().getPlayer(pillar.owner);
            long age = pillar.level.getGameTime() - pillar.born;
            if (owner == null || pillar.column == null || pillar.column.isRemoved()) {
                pillar.discard();
                it.remove();
                continue;
            }
            Vec3 c = pillar.center();
            if (owner.level() != pillar.level || owner.position().distanceToSqr(c) > (double) cfg.pillarFollowDistance * cfg.pillarFollowDistance) {
                pillar.discard();
                it.remove();
                rerise.add(pillar.owner);
                continue;
            }
            if (age == 2) {
                pillar.column.setTransformationInterpolationDelay(0);
                pillar.column.setTransformationInterpolationDuration(RISE_TICKS);
                pillar.column.setTransformation(new Transformation(new Vector3f(0, BASE_LIFT, 0), null, null, null));
            }
            if (pillar.topped && age == RISE_TICKS + 4) {
                // the arms unfold out of the capital
                for (int i = 0; i < pillar.arms.size(); i++) {
                    Display.ItemDisplay arm = pillar.arms.get(i);
                    double a = Math.PI * 2 * i / pillar.options.size() + Math.PI / 2;
                    arm.setTransformationInterpolationDelay(0);
                    arm.setTransformationInterpolationDuration(8);
                    arm.setTransformation(new Transformation(new Vector3f(0, BASE_LIFT, 0), armYaw(a), null, null));
                }
            }
            if (age > 2 && age < RISE_TICKS + 2 && age % 4 == 0) {
                pillar.level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState()),
                        c.x, c.y + 0.1, c.z, 8, 0.4, 0.05, 0.4, 0.05);
            }
            if (!pillar.topped && age >= RISE_TICKS + 2) top(pillar);
            if (!pillar.topped) continue;
            if (age % 6 == 0) {
                for (Vec3 s : pillar.orbSpots) pillar.level.sendParticles(ParticleTypes.END_ROD, s.x, s.y, s.z, 1, 0.15, 0.15, 0.15, 0.005);
            }
            if (age > RISE_TICKS + 2 && (age - RISE_TICKS - 2) % CHIME_TICKS == 0) chime(owner, pillar);
            if (age % 20 == 0) {
                boolean near = owner.position().distanceToSqr(c) <= (double) cfg.pillarGlowRange * cfg.pillarGlowRange;
                PrivateView.glow(owner, pillar.column, near);
            }
            if (age % 4 == 0) look(owner, pillar);
        }
        for (UUID id : rerise) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) Boons.offerNext(p);
        }
    }

    /**
     * The orb you look at swells and its label unfolds to say what it does; the others shrink back
     * to just their names.
     */
    private static void focus(ServerPlayer owner, Pillar pillar, Boon focused) {
        for (int i = 0; i < pillar.options.size(); i++) {
            Boon b = pillar.options.get(i);
            boolean on = b == focused;
            int lvl = Boons.nextLevel(pillar.owner, owner.level().getServer(), b);
            if (i < pillar.labels.size()) {
                Display.TextDisplay label = pillar.labels.get(i);
                label.setText(on ? name(b, lvl).copy().append("\n").append(description(b, lvl)) : name(b, lvl));
                label.setTransformation(new Transformation(new Vector3f(0, on ? 0.15f : 0, 0), null, new Vector3f(on ? 0.55f : 0.5f, on ? 0.55f : 0.5f, 0.5f), null));
            }
            if (i < pillar.icons.size()) {
                Display.ItemDisplay icon = pillar.icons.get(i);
                icon.setTransformationInterpolationDelay(0);
                icon.setTransformationInterpolationDuration(4);
                float sc = on ? 1.15f : 0.9f;
                icon.setTransformation(new Transformation(null, null, new Vector3f(sc, sc, sc), null));
            }
        }
        if (focused != null) {
            Vec3 c = pillar.orbSpots.get(pillar.options.indexOf(focused));
            Fx.hear(owner, SoundEvents.AMETHYST_BLOCK_STEP, c, 0.6f, 1.6f);
        }
    }

    /** Track which orb the owner is looking at. */
    private static void look(ServerPlayer owner, Pillar pillar) {
        Vec3 eye = owner.getEyePosition();
        Vec3 dir = owner.getViewVector(1f);
        Boon best = null;
        double bestScore = 0.985;
        for (int i = 0; i < pillar.orbSpots.size(); i++) {
            Vec3 to = pillar.orbSpots.get(i).subtract(eye);
            double dist = to.length();
            if (dist > 8) continue;
            double dot = to.normalize().dot(dir);
            if (dot > bestScore) { bestScore = dot; best = pillar.options.get(i); }
        }
        if (best != pillar.looking) focus(owner, pillar, best);
        pillar.looking = best;
    }

    /** Right-click on an orb's hitbox. Returns true if the entity belonged to a pillar. */
    static boolean claim(ServerPlayer p, Entity hit) {
        for (Pillar pillar : PILLARS.values()) {
            Boon b = pillar.orbs.get(hit.getUUID());
            if (b == null) continue;
            if (!pillar.owner.equals(p.getUUID())) {
                // Someone else's pillar: the orb won't budge.
                Fx.deny(p, hit.position().add(0, 0.3, 0));
                return true;
            }
            Vec3 c = pillar.center();
            pillar.level.sendParticles(ParticleTypes.SCULK_SOUL, c.x, c.y + HEIGHT, c.z, 25, 0.4, 0.5, 0.4, 0.05);
            pillar.level.playSound(null, pillar.base, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8f, 1.6f);
            pillar.level.playSound(null, pillar.base, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
            remove(pillar.owner);
            Boons.take(p, b);
            return true;
        }
        return false;
    }

    public static void remove(UUID owner) {
        Pillar old = PILLARS.remove(owner);
        if (old != null) old.discard();
    }

    public static void clear() {
        for (Pillar p : PILLARS.values()) p.discard();
        PILLARS.clear();
    }

    /** Is this entity part of a pillar that's still standing? */
    public static boolean isLive(Entity e) {
        for (Pillar p : PILLARS.values()) if (p.parts.contains(e)) return true;
        return false;
    }

    // ---- placement ----

    /**
     * A floor spot {@code minD}-{@code maxD} blocks away that can be walked to, preferring dark ones; falls back to the
     * farthest spot at least {@code fallbackMin} away. Null if there's no room at all.
     */
    static BlockPos findSpot(ServerLevel level, BlockPos start, RandomSource r, int minD, int maxD, int fallbackMin) {
        BlockPos origin = groundAt(level, start);
        if (origin == null) return null;
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(origin);
        seen.add(origin);
        BlockPos best = null, fallback = null;
        double bestScore = Double.MAX_VALUE;
        int fallbackDist = -1;
        while (!queue.isEmpty() && seen.size() < 4000) {
            BlockPos cur = queue.poll();
            int dx = cur.getX() - origin.getX(), dz = cur.getZ() - origin.getZ();
            int d2 = dx * dx + dz * dz;
            if (d2 >= minD * minD && fits(level, cur)) {
                double score = level.getMaxLocalRawBrightness(cur) + r.nextDouble() * 2;
                if (score < bestScore) { bestScore = score; best = cur; }
            } else if (d2 >= fallbackMin * fallbackMin && d2 > fallbackDist && fits(level, cur)) {
                fallback = cur;
                fallbackDist = d2;
            }
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos n = cur.relative(dir).above(dy);
                    int nx = n.getX() - origin.getX(), nz = n.getZ() - origin.getZ();
                    if (nx * nx + nz * nz > maxD * maxD || seen.contains(n)) continue;
                    if (walkable(level, n)) { seen.add(n); queue.add(n); }
                }
            }
        }
        return best != null ? best : fallback;
    }

    private static BlockPos groundAt(ServerLevel level, BlockPos p) {
        for (int dy = 1; dy >= -3; dy--) if (walkable(level, p.above(dy))) return p.above(dy);
        return null;
    }

    private static boolean walkable(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p)) return false;
        return !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()
                && level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty();
    }

    /** Room for the pillar: walkable plus a third block of headroom and a sturdy floor. */
    private static boolean fits(ServerLevel level, BlockPos p) {
        return walkable(level, p) && level.getBlockState(p.above(2)).getCollisionShape(level, p.above(2)).isEmpty()
                && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                && level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(p), e -> e instanceof ServerPlayer).isEmpty();
    }
}
