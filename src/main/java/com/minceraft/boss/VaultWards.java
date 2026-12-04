package com.minceraft.boss;

import com.mojang.math.Transformation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The wards on a boss vault's blocks. Strike one and runes (the enchanting table's alphabet) flare up glowing on the
 * struck face, ripple out over the blocks around it and fade, while glyphs stream into the face and the player is
 * pushed back. Also a tiny tick scheduler for the vault's timed effects.
 */
public final class VaultWards {
    private static final FontDescription RUNES = new FontDescription.Resource(Identifier.withDefaultNamespace("alt"));
    private static final int BRIGHT = 0x8FF4FF, DIM = 0x4C9FD0;
    private static final Map<UUID, Long> LAST = new HashMap<>();
    private record Task(long at, Runnable run) {}
    private static final List<Task> TASKS = new ArrayList<>();
    /** Short-lived effect entities (runes, the moving gate, the ritual). Any found on load is a leftover. */
    public static final String FX_TAG = "minceraft.vault_fx";
    private static final java.util.Set<UUID> FX = new java.util.HashSet<>();

    private VaultWards() {}

    /** Run {@code r} {@code ticks} from now (server thread). */
    public static void later(ServerLevel level, int ticks, Runnable r) { TASKS.add(new Task(level.getGameTime() + ticks, r)); }

    public static void tick(ServerLevel overworld) {
        long now = overworld.getGameTime();
        List<Task> due = new ArrayList<>();
        for (Iterator<Task> it = TASKS.iterator(); it.hasNext(); ) {
            Task t = it.next();
            if (t.at() <= now) { due.add(t); it.remove(); }
        }
        for (Task t : due) t.run().run();
    }

    public static void clear() { TASKS.clear(); LAST.clear(); FX.clear(); }

    /** Add a temporary effect entity, gone after {@code life} ticks. */
    public static void spawnFx(ServerLevel level, net.minecraft.world.entity.Entity e, int life) {
        e.addTag(FX_TAG);
        FX.add(e.getUUID()); // before adding: the load hook throws out unknown effect entities
        level.addFreshEntity(e);
        later(level, life, () -> { e.discard(); FX.remove(e.getUUID()); });
    }

    public static boolean isLiveFx(net.minecraft.world.entity.Entity e) { return FX.contains(e.getUUID()); }

    public static boolean isWarded(net.minecraft.world.level.block.state.BlockState s) { return s.getBlock() instanceof WardedBlock; }

    /** A player struck a warded block. */
    public static void repel(ServerLevel level, BlockPos pos, ServerPlayer p) {
        long now = level.getGameTime();
        Long last = LAST.get(p.getUUID());
        if (last != null && now - last < 6) return;
        LAST.put(p.getUUID(), now);
        Vec3 eye = p.getEyePosition();
        Direction face = Direction.getApproximateNearest(eye.subtract(Vec3.atCenterOf(pos)));
        Vec3 c = Vec3.atCenterOf(pos).add(face.getStepX() * 0.52, face.getStepY() * 0.52, face.getStepZ() * 0.52);
        flare(level, pos, face, 1.7f, BRIGHT, 0);
        // the ward ripples over the warded blocks around the struck one
        for (Direction d : Direction.values()) {
            if (d.getAxis() == face.getAxis()) continue;
            BlockPos n = pos.relative(d);
            if (!isWarded(level.getBlockState(n)) || !level.getBlockState(n.relative(face)).isAir()) continue;
            flare(level, n, face, 1.2f, DIM, 3);
            BlockPos n2 = n.relative(d);
            if (isWarded(level.getBlockState(n2)) && level.getBlockState(n2.relative(face)).isAir()) flare(level, n2, face, 0.8f, DIM, 6);
        }
        level.sendParticles(ParticleTypes.ENCHANT, c.x, c.y, c.z, 40, 0, 0, 0, 1.6);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 8, 0.25, 0.25, 0.25, 0.15);
        level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1f, 1.5f);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.8f, 0.6f);
        level.playSound(null, pos, SoundEvents.TRIAL_SPAWNER_HIT, SoundSource.BLOCKS, 0.6f, 0.5f);
        Vec3 away = eye.subtract(Vec3.atCenterOf(pos)).multiply(1, 0, 1);
        if (away.lengthSqr() > 1e-4) {
            away = away.normalize().scale(0.45);
            p.setDeltaMovement(p.getKnownMovement().add(away.x, 0.15, away.z));
            p.syncVelocity = true;
        }
    }

    /** Runes on {@code face} of {@code pos}: they swell in, hold, then shrink away. */
    static void flare(ServerLevel level, BlockPos pos, Direction face, float size, int color, int delay) {
        later(level, delay, () -> {
            Display.TextDisplay d = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
            if (d == null) return;
            Vec3 c = Vec3.atCenterOf(pos).add(face.getStepX() * 0.505, face.getStepY() * 0.505, face.getStepZ() * 0.505);
            d.setPos(c.x, c.y, c.z);
            if (face.getAxis().isHorizontal()) d.setYRot(face.toYRot());
            else d.setXRot(face == Direction.UP ? -90 : 90);
            d.setText(runes(level.getRandom()).withStyle(Style.EMPTY.withFont(RUNES).withColor(color)));
            d.setBackgroundColor(0);
            d.setBrightnessOverride(new Brightness(15, 15));
            d.setBillboardConstraints(Display.BillboardConstraints.FIXED);
            d.setTransformation(scale(0.2f));
            spawnFx(level, d, 22);
            later(level, 1, () -> { d.setTransformationInterpolationDelay(0); d.setTransformationInterpolationDuration(4); d.setTransformation(scale(size)); });
            later(level, 11, () -> { d.setTransformationInterpolationDelay(0); d.setTransformationInterpolationDuration(6); d.setTransformation(scale(size * 1.15f)); d.setTextOpacity((byte) 120); });
            later(level, 17, () -> { d.setTransformationInterpolationDelay(0); d.setTransformationInterpolationDuration(4); d.setTransformation(scale(0.01f)); });
        });
    }

    /** Two lines of three glyphs, centred on the entity (a line is about 0.225 blocks tall at scale 1). */
    private static Transformation scale(float s) {
        return new Transformation(new Vector3f(0, -0.225f * s, 0), null, new Vector3f(s, s, s), null);
    }

    private static net.minecraft.network.chat.MutableComponent runes(RandomSource r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) sb.append(i == 3 ? '\n' : (char) ('a' + r.nextInt(26)));
        return Component.literal(sb.toString());
    }
}
