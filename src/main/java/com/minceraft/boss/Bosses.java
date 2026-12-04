package com.minceraft.boss;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.warden.Warden;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Attaches the reworked boss AI to Elder Guardians and Wardens, and runs the boss vaults. */
public final class Bosses {
    /** Something that drives a boss each tick. */
    public interface Controller {
        /** False when the boss is gone and the controller should be dropped. */
        boolean tick(ServerLevel level, long now);
        void discard();
    }

    public static final String BOSS_TAG = "minceraft.boss";
    private record Live(Entity entity, Controller controller) {}
    private static final Map<UUID, Live> ACTIVE = new HashMap<>();

    private Bosses() {}

    public static void init() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ElderGuardian g) {
                if (!g.entityTags().contains(BOSS_TAG)) {
                    if (ElderBoss.isWingElder(level, g)) { g.discard(); return; } // one elder per monument
                    g.addTag(BOSS_TAG);
                }
                ACTIVE.computeIfAbsent(g.getUUID(), u -> new Live(g, new ElderBoss(g)));
            } else if (entity instanceof Warden w) {
                if (!w.entityTags().contains(BOSS_TAG)) {
                    for (Warden other : level.getEntitiesOfClass(Warden.class, w.getBoundingBox().inflate(160), o -> o != w && o.isAlive() && o.entityTags().contains(BOSS_TAG))) {
                        w.discard(); // only one Warden at a time per area
                        return;
                    }
                    w.addTag(BOSS_TAG);
                }
                ACTIVE.computeIfAbsent(w.getUUID(), u -> new Live(w, new WardenBoss(w)));
            } else if (entity instanceof WitherBoss wb && wb.entityTags().contains(VaultFights.BOSS_TAG)) {
                VaultFights.Fight f = VaultFights.fight(VaultArena.arenaAt(wb.getX()));
                if (f == null || f.boss() != wb) wb.discard(); // left over from a fight that ended (restart)
            } else if ((entity.entityTags().contains(VaultFights.BOSS_TAG) || entity.entityTags().contains(VaultFights.MINION_TAG))
                    && VaultFights.fight(VaultArena.arenaAt(entity.getX())) == null) {
                entity.discard();
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            Live l = ACTIVE.get(entity.getUUID());
            if (l != null && l.entity() == entity) { ACTIVE.remove(entity.getUUID()); l.controller().discard(); }
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof Warden && ACTIVE.get(entity.getUUID()) instanceof Live l && l.controller() instanceof WardenBoss wb) {
                return !(WardenBoss.immune(source) || wb.burrowing());
            }
            return true;
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> VaultFights.onJoin(handler.player));
    }

    public static Controller controller(Entity e) { Live l = ACTIVE.get(e.getUUID()); return l == null ? null : l.controller(); }

    public static void tick(MinecraftServer server) {
        Iterator<Live> it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Live l = it.next();
            if (!(l.entity().level() instanceof ServerLevel sl) || !l.controller().tick(sl, sl.getGameTime())) {
                l.controller().discard();
                it.remove();
            }
        }
        VaultFights.tick(server);
    }

    public static void clear() {
        ACTIVE.values().forEach(l -> l.controller().discard());
        ACTIVE.clear();
        VaultFights.clear();
    }
}
