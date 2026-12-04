package com.minceraft.age;

import com.minceraft.config.ModConfig;
import com.minceraft.config.ModConfig.AgeDef;
import com.minceraft.config.ModConfig.Payout;
import com.minceraft.config.ModConfig.Requirement;
import com.minceraft.data.MinceraftState;
import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Tracks the server's age, contributions toward the next one, and payouts when it arrives. */
public final class AgeManager {
    /** Cached for cheap checks from mixins. Defaults to "no restrictions" until a server loads its state. */
    private static volatile Age current = Age.NETHERITE;

    private AgeManager() {}

    public static Age current() { return current; }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> current = Age.values()[Math.min(state(server).ages().age, Age.values().length - 1)]);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> current = Age.NETHERITE);
        ServerPlayerEvents.JOIN.register(player -> {
            MinceraftState st = state(player.level().getServer());
            if (st.ages().activeThisAge.add(player.getUUID().toString())) st.setDirty();
            deliverClaims(player);
        });
    }

    private static MinceraftState state(MinecraftServer server) { return MinceraftState.get(server); }

    public static AgeDef def(Age age) {
        List<AgeDef> list = ModConfig.get().ages.ages;
        return age.ordinal() < list.size() ? list.get(age.ordinal()) : null;
    }

    public static Component name(Age age) {
        AgeDef d = def(age);
        return Component.literal(d != null && d.name != null ? d.name : age.name());
    }

    public static List<Requirement> requirements() {
        AgeDef d = def(current);
        return d == null || current == Age.NETHERITE ? List.of() : d.toAdvance;
    }

    // ---- matching ----

    public static boolean matches(Requirement req, ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (req.tag != null && !req.tag.isEmpty() && stack.is(TagKey.create(Registries.ITEM, Identifier.parse(req.tag)))) return true;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return req.items.contains(id);
    }

    public static Item iconOf(Requirement req) {
        Item item = req.icon == null ? null : BuiltInRegistries.ITEM.getValue(Identifier.parse(req.icon));
        return item == null || item == Items.AIR ? Items.BARRIER : item;
    }

    // ---- shares and caps ----

    /** Fraction of a grind requirement one player may contribute. */
    public static double maxShare(MinecraftServer server) {
        ModConfig.Ages cfg = ModConfig.get().ages;
        int active = Math.max(1, state(server).ages().activeThisAge.size());
        return active < cfg.fullCapPlayers ? Math.max(cfg.maxShare, 1.0 / active) : cfg.maxShare;
    }

    public static int personalLimit(MinecraftServer server, Requirement req) {
        if (req.adventure) return Integer.MAX_VALUE;
        return (int) Math.ceil(req.count * maxShare(server));
    }

    /** A player's overall share: the average of their share of each grind requirement. */
    public static double share(MinecraftServer server, String player) {
        AgeData data = state(server).ages();
        double sum = 0;
        int lines = 0;
        for (Requirement r : requirements()) {
            if (r.adventure) continue;
            lines++;
            sum += Math.min(1.0, data.contributed(player, r.id) / (double) r.count);
        }
        return lines == 0 ? 0 : sum / lines;
    }

    public static boolean complete(MinecraftServer server) {
        List<Requirement> reqs = requirements();
        if (reqs.isEmpty()) return false;
        AgeData data = state(server).ages();
        for (Requirement r : reqs) if (data.totals.getOrDefault(r.id, 0) < r.count) return false;
        return true;
    }

    // ---- contributing ----

    /** Moves matching items from the player's inventory into a requirement. Returns how many were taken. */
    public static int contribute(ServerPlayer player, Requirement req) {
        MinecraftServer server = player.level().getServer();
        MinceraftState st = state(server);
        AgeData data = st.ages();
        String pid = player.getUUID().toString();
        int remaining = req.count - data.totals.getOrDefault(req.id, 0);
        int personal = req.adventure ? Integer.MAX_VALUE : personalLimit(server, req) - data.contributed(pid, req.id);
        int room = Math.min(remaining, personal);
        if (room <= 0) return 0;

        int taken = 0;
        var inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize() && taken < room; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (!matches(req, stack)) continue;
            int take = Math.min(stack.getCount(), room - taken);
            if (req.maxPerItem > 0) {
                String key = req.id + "|" + BuiltInRegistries.ITEM.getKey(stack.getItem());
                int itemRoom = req.maxPerItem - data.perItem.getOrDefault(key, 0);
                take = Math.min(take, itemRoom);
                if (take <= 0) continue;
                data.perItem.merge(key, take, Integer::sum);
            }
            stack.shrink(take);
            taken += take;
        }
        if (taken > 0) {
            data.totals.merge(req.id, taken, Integer::sum);
            data.contributions.computeIfAbsent(pid, k -> new HashMap<>()).merge(req.id, taken, Integer::sum);
            st.setDirty();
            if (complete(server)) advance(server);
        }
        return taken;
    }

    // ---- advancing ----

    /** Ends the current age: pays out contributors and moves the server to the next age. */
    public static void advance(MinecraftServer server) {
        if (current == Age.NETHERITE) return;
        MinceraftState st = state(server);
        AgeDef finished = def(current);
        Age next = current.next();
        payOut(server, finished);
        setAge(server, next);
        announce(server, next);
    }

    /** Sets the age directly (operator command). Clears contribution progress without paying out. */
    public static void setAge(MinecraftServer server, Age age) {
        MinceraftState st = state(server);
        st.ages().age = age.ordinal();
        st.ages().resetProgress();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) st.ages().activeThisAge.add(p.getUUID().toString());
        st.setDirty();
        current = age;
    }

    private static void payOut(MinecraftServer server, AgeDef finished) {
        if (finished == null) return;
        MinceraftState st = state(server);
        double min = ModConfig.get().ages.minShareForPayout;
        List<String> eligible = new ArrayList<>();
        Map<String, Double> shares = new HashMap<>();
        for (String pid : st.ages().contributions.keySet()) {
            double s = share(server, pid);
            shares.put(pid, s);
            if (s >= min) eligible.add(pid);
        }
        eligible.sort(Comparator.comparingDouble((String p) -> shares.get(p)).reversed());

        Map<String, List<ItemStack>> parcels = new HashMap<>();
        for (Payout p : finished.payout) {
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(p.item));
            if (item == null || item == Items.AIR) continue;
            if (p.perPlayer) {
                for (String pid : st.allPlayers().keySet()) addParcel(parcels, pid, item, p.count);
            } else if (!eligible.isEmpty()) {
                int each = p.count / eligible.size();
                int extra = p.count % eligible.size();
                for (int i = 0; i < eligible.size(); i++) addParcel(parcels, eligible.get(i), item, each + (i < extra ? 1 : 0));
            }
        }
        parcels.forEach((pid, stacks) -> {
            UUID id = UUID.fromString(pid);
            for (ItemStack s : stacks) st.addClaim(id, s);
            ServerPlayer online = server.getPlayerList().getPlayer(id);
            if (online != null) deliverClaims(online);
        });
    }

    private static void addParcel(Map<String, List<ItemStack>> parcels, String pid, Item item, int count) {
        List<ItemStack> list = parcels.computeIfAbsent(pid, k -> new ArrayList<>());
        int max = new ItemStack(item).getMaxStackSize();
        while (count > 0) {
            int n = Math.min(max, count);
            list.add(new ItemStack(item, n));
            count -= n;
        }
    }

    /** Gives a player everything waiting for them (age payouts, returned duel stakes). */
    public static void deliverClaims(ServerPlayer player) {
        List<ItemStack> items = state(player.level().getServer()).takeClaims(player.getUUID());
        if (items.isEmpty()) return;
        for (ItemStack s : items) Msg.give(player, s);
        Msg.good(player, "claim.delivered", items.size());
        player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1.0f);
    }

    private static void announce(MinecraftServer server, Age age) {
        Component title = name(age).copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        server.getPlayerList().broadcastSystemMessage(Msg.tr("age.began", name(age)).withStyle(ChatFormatting.GOLD), false);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
            p.connection.send(new ClientboundSetTitleTextPacket(title));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Msg.tr("age.subtitle")));
            p.level().playSound(null, p.blockPosition(), SoundEvents.END_PORTAL_SPAWN, SoundSource.MASTER, 0.6f, 1.0f);
        }
    }
}
