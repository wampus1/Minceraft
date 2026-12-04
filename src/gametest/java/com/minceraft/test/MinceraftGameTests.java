package com.minceraft.test;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.hearts.HeartManager;
import com.minceraft.hearts.HeartTokenItem;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class MinceraftGameTests {
    private final java.util.Map<GameTestHelper, List<ServerPlayer>> spawned = new java.util.concurrent.ConcurrentHashMap<>();

    private ServerPlayer player(GameTestHelper h, String name) {
        ServerLevel level = h.getLevel();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        ServerPlayer p = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        try { // a real client tells the server it finished loading; mock players never do
            var m = p.connection.getClass().getDeclaredMethod("markClientLoaded");
            m.setAccessible(true);
            m.invoke(p.connection);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        p.teleportTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(1, 2, 1)).x, h.absoluteVec(new net.minecraft.world.phys.Vec3(1, 2, 1)).y, h.absoluteVec(new net.minecraft.world.phys.Vec3(1, 2, 1)).z);
        spawned.computeIfAbsent(h, k -> new ArrayList<>()).add(p);
        return p;
    }

    private void cleanup(GameTestHelper h) {
        List<ServerPlayer> mine = spawned.remove(h);
        if (mine != null) for (ServerPlayer p : mine) h.getLevel().getServer().getPlayerList().remove(p);
    }

    private static int hearts(ServerPlayer p) { return HeartManager.hearts(p); }

    /** Run {@code then} once {@code cond} holds, or after {@code maxTicks} whichever comes first (for lagging light). */
    private static void waitFor(GameTestHelper h, int maxTicks, java.util.function.BooleanSupplier cond, Runnable then) {
        h.runAfterDelay(1, () -> { if (cond.getAsBoolean() || maxTicks <= 1) then.run(); else waitFor(h, maxTicks - 1, cond, then); });
    }

    private static void kill(GameTestHelper h, ServerPlayer victim, ServerPlayer killer) {
        var src = killer == null ? h.getLevel().damageSources().generic() : h.getLevel().damageSources().playerAttack(killer);
        victim.hurtServer(h.getLevel(), src, 10000f);
    }

    private void check(GameTestHelper h, boolean ok, String msg) {
        if (!ok) { cleanup(h); h.fail(msg); }
    }

    @GameTest(maxTicks = 200)
    public void deathCostsOneHeart(GameTestHelper h) {
        ServerPlayer p = player(h, "dier");
        h.runAfterDelay(70, () -> {
            check(h, hearts(p) == 10, "should start at 10 hearts, was " + hearts(p));
            kill(h, p, null);
            check(h, hearts(p) == 9, "death should cost a heart, had " + hearts(p) + " dead=" + p.isDeadOrDying() + " hp=" + p.getHealth()
                    + " invuln=" + p.isInvulnerableTo(h.getLevel(), h.getLevel().damageSources().generic()) + " mode=" + p.gameMode() + " loaded=" + p.connection.hasClientLoaded() + " removed=" + p.isRemoved());
            check(h, p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH) == 18.0, "max health attribute should be 18");
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void pvpKillCostsBothPlayers(GameTestHelper h) {
        ServerPlayer killer = player(h, "killer");
        ServerPlayer victim = player(h, "victim");
        h.runAfterDelay(70, () -> {
            kill(h, victim, killer);
            check(h, hearts(victim) == 9, "victim should have 9, had " + hearts(victim));
            check(h, hearts(killer) == 9, "killer should have 9, had " + hearts(killer));
            check(h, killer.hasEffect(MobEffects.RESISTANCE), "killer should get resistance");
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void heartFloorIsRespected(GameTestHelper h) {
        ServerPlayer p = player(h, "floor");
        HeartManager.setHearts(h.getLevel().getServer(), p.getUUID(), 3);
        h.runAfterDelay(70, () -> {
            kill(h, p, null);
            check(h, hearts(p) == 3, "should stay at the floor of 3, had " + hearts(p));
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void floorSelfDefenseIsFree(GameTestHelper h) {
        ServerPlayer defender = player(h, "defender");
        ServerPlayer griefer = player(h, "griefer");
        HeartManager.setHearts(h.getLevel().getServer(), griefer.getUUID(), 3);
        h.runAfterDelay(70, () -> {
            defender.hurtServer(h.getLevel(), h.getLevel().damageSources().playerAttack(griefer), 1f); // griefer strikes first
            kill(h, griefer, defender);
            check(h, hearts(defender) == 10, "self-defense against a floor player should be free, had " + hearts(defender));
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void killingFloorPlayerUnprovokedCosts(GameTestHelper h) {
        ServerPlayer bully = player(h, "bully");
        ServerPlayer target = player(h, "target");
        HeartManager.setHearts(h.getLevel().getServer(), target.getUUID(), 3);
        h.runAfterDelay(70, () -> {
            kill(h, target, bully);
            check(h, hearts(bully) == 9, "unprovoked kill should cost the killer, had " + hearts(bully));
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest
    public void heartGiftWorksAndCantBeSelfUsed(GameTestHelper h) {
        ServerPlayer maker = player(h, "maker");
        ServerPlayer friend = player(h, "friend");
        HeartManager.setHearts(h.getLevel().getServer(), friend.getUUID(), 7);
        MinceraftState state = MinceraftState.get(h.getLevel().getServer());
        PlayerRecord r = state.player(maker);
        r.giftSerial++;
        r.activeDaysSinceGift = 0;
        ItemStack token = HeartTokenItem.create(maker, r.giftSerial);

        maker.setItemInHand(InteractionHand.MAIN_HAND, token.copy());
        maker.getMainHandItem().use(h.getLevel(), maker, InteractionHand.MAIN_HAND);
        check(h, hearts(maker) == 10 && !maker.getMainHandItem().isEmpty(), "maker must not be able to use their own gift");

        friend.setItemInHand(InteractionHand.MAIN_HAND, token.copy());
        friend.getMainHandItem().use(h.getLevel(), friend, InteractionHand.MAIN_HAND);
        check(h, hearts(friend) == 9, "friend should gain 2 hearts, had " + hearts(friend));
        check(h, friend.getMainHandItem().isEmpty(), "token should be used up");
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void heartGiftExpiresWhenNextIsReady(GameTestHelper h) {
        ServerPlayer maker = player(h, "maker2");
        ServerPlayer friend = player(h, "friend2");
        HeartManager.setHearts(h.getLevel().getServer(), friend.getUUID(), 5);
        PlayerRecord r = MinceraftState.get(h.getLevel().getServer()).player(maker);
        r.giftSerial++;
        r.activeDaysSinceGift = 0;
        ItemStack token = HeartTokenItem.create(maker, r.giftSerial);
        r.activeDaysSinceGift = 3; // maker's next gift is now available
        friend.setItemInHand(InteractionHand.MAIN_HAND, token);
        friend.getMainHandItem().use(h.getLevel(), friend, InteractionHand.MAIN_HAND);
        check(h, hearts(friend) == 5, "expired gift should give nothing, had " + hearts(friend));
        check(h, friend.getMainHandItem().isEmpty(), "expired gift should crumble");
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void heartsNeverExceedCap(GameTestHelper h) {
        ServerPlayer p = player(h, "capped");
        int gained = HeartManager.changeHearts(h.getLevel().getServer(), p.getUUID(), 5);
        check(h, gained == 0 && hearts(p) == 10, "hearts should be capped at 10");
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void savedStateRoundTrips(GameTestHelper h) {
        MinceraftState state = MinceraftState.get(h.getLevel().getServer());
        UUID id = UUID.randomUUID();
        state.addClaim(id, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 5));
        var ops = h.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Tag tag = MinceraftState.CODEC.encodeStart(ops, state).getOrThrow();
        MinceraftState back = MinceraftState.CODEC.parse(ops, tag).getOrThrow();
        List<ItemStack> claims = back.claims(id);
        check(h, claims.size() == 1 && claims.get(0).getCount() == 5, "claims should survive a save/load");
        state.takeClaims(id);
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void duelLoserDoesNotDieAndCappedWagerReturns(GameTestHelper h) {
        ServerPlayer a = player(h, "duelA");
        ServerPlayer b = player(h, "duelB");
        com.minceraft.duel.DuelManager.challenge(a, b, 2, false);
        com.minceraft.duel.DuelManager.accept(b);
        h.runAfterDelay(100, () -> { // countdown is 3 seconds
            kill(h, b, a);
            check(h, !b.isDeadOrDying(), "duel loser should not actually die");
            check(h, hearts(b) == 10, "winner is at the cap, so the wager returns to the loser; had " + hearts(b));
            check(h, hearts(a) == 10, "winner is capped at 10 and gives back the excess, had " + hearts(a));
            check(h, !com.minceraft.duel.DuelManager.areDueling(a, b), "duel should be over");
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void duelWagerMovesHearts(GameTestHelper h) {
        ServerPlayer a = player(h, "duelC");
        ServerPlayer b = player(h, "duelD");
        HeartManager.setHearts(h.getLevel().getServer(), a.getUUID(), 6);
        com.minceraft.duel.DuelManager.challenge(a, b, 2, false);
        com.minceraft.duel.DuelManager.accept(b);
        h.runAfterDelay(100, () -> {
            kill(h, b, a);
            check(h, hearts(a) == 8 && hearts(b) == 8, "wager should move 2 hearts: a=" + hearts(a) + " b=" + hearts(b));
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void ageProgressionFlow(GameTestHelper h) {
        var server = h.getLevel().getServer();
        ServerPlayer p = player(h, "builder");
        com.minceraft.age.AgeManager.setAge(server, com.minceraft.age.Age.IRON);
        var reqs = com.minceraft.age.AgeManager.requirements();
        var rawIron = reqs.stream().filter(r -> r.id.equals("raw_iron")).findFirst().orElseThrow();

        // Locked crafting
        check(h, com.minceraft.age.AgeRules.isLockedResult(new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE)), "diamond pickaxe should be locked in the Iron Age");
        check(h, !com.minceraft.age.AgeRules.isLockedResult(new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE)), "iron pickaxe is fine");
        check(h, !com.minceraft.age.AgeRules.isLockedResult(new ItemStack(net.minecraft.world.item.Items.DIAMOND_BLOCK)), "diamond blocks are not gear");
        check(h, !p.canUsePortal(false), "portals are sealed in the Iron Age");
        {
            var menu = new net.minecraft.world.inventory.CraftingMenu(99, p.getInventory(),
                    net.minecraft.world.inventory.ContainerLevelAccess.create(h.getLevel(), h.absolutePos(new BlockPos(1, 1, 1))));
            int[] chest = {1, 3, 4, 5, 6, 7, 8, 9};
            for (int i : chest) menu.getSlot(i).set(new ItemStack(net.minecraft.world.item.Items.DIAMOND));
            menu.slotsChanged(menu.getSlot(1).container);
            check(h, menu.getSlot(0).getItem().isEmpty(), "crafting table made " + menu.getSlot(0).getItem() + " in the Iron Age");
            for (int i = 1; i <= 9; i++) menu.getSlot(i).set(ItemStack.EMPTY);
        }

        // Personal cap
        int limit = com.minceraft.age.AgeManager.personalLimit(server, rawIron);
        p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 64));
        p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 64));
        p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 64));
        int taken = com.minceraft.age.AgeManager.contribute(p, rawIron);
        check(h, taken == Math.min(128, limit), "should take up to the personal limit " + limit + ", took " + taken);

        // Fill every other requirement except one diamond, then finish it to trigger the advance.
        var data = MinceraftState.get(server).ages();
        for (var r : reqs) {
            if (!r.id.equals("raw_iron")) data.totals.put(r.id, r.count);
            data.contributions.computeIfAbsent(p.getUUID().toString(), k -> new java.util.HashMap<>()).put(r.id, r.adventure ? 0 : r.count / 5);
        }
        data.totals.put("raw_iron", rawIron.count - 1);
        data.contributions.get(p.getUUID().toString()).put("raw_iron", 0);
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.RAW_IRON, 1));
        com.minceraft.age.AgeManager.contribute(p, rawIron);

        check(h, com.minceraft.age.AgeManager.current() == com.minceraft.age.Age.DIAMOND, "server should now be in the Diamond Age, was " + com.minceraft.age.AgeManager.current());
        int diamonds = p.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND);
        check(h, diamonds > 0, "contributor should be paid diamonds");
        check(h, !com.minceraft.age.AgeRules.isLockedResult(new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE)), "diamond gear craftable in the Diamond Age");

        com.minceraft.age.AgeManager.setAge(server, com.minceraft.age.Age.IRON);
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void allMixinsApply(GameTestHelper h) {
        for (String c : List.of("net.minecraft.world.inventory.CraftingMenu", "net.minecraft.world.inventory.AnvilMenu",
                "net.minecraft.world.inventory.SmithingMenu", "net.minecraft.world.inventory.ItemCombinerMenu",
                "net.minecraft.world.entity.npc.villager.Villager", "net.minecraft.world.entity.animal.golem.IronGolem",
                "net.minecraft.world.item.trading.MerchantOffer", "net.minecraft.world.entity.LivingEntity",
                "net.minecraft.world.item.ItemStack", "net.minecraft.world.food.FoodData", "net.minecraft.world.food.FoodProperties",
                "net.minecraft.world.item.MaceItem", "net.minecraft.world.item.FireworkRocketItem", "net.minecraft.world.item.Item",
                "net.minecraft.world.item.BlockItem", "net.minecraft.world.level.ServerExplosion", "net.minecraft.world.entity.Mob",
                "net.minecraft.world.entity.projectile.FishingHook", "net.minecraft.world.entity.projectile.arrow.AbstractArrow",
                "net.minecraft.server.network.ServerGamePacketListenerImpl", "net.minecraft.world.entity.Entity")) {
            try { Class.forName(c, true, getClass().getClassLoader()); }
            catch (Throwable t) { h.fail("mixin target failed to load: " + c + ": " + t); return; }
        }
        h.succeed();
    }

    // ------------------------------------------------------------ villagers

    @GameTest
    public void ageLockedTradesAreGrayedAndUnusable(GameTestHelper h) {
        var server = h.getLevel().getServer();
        com.minceraft.age.Age before = com.minceraft.age.AgeManager.current();
        try {
            com.minceraft.age.AgeManager.setAge(server, com.minceraft.age.Age.IRON);
            var diamond = new net.minecraft.world.item.trading.MerchantOffer(
                    new net.minecraft.world.item.trading.ItemCost(net.minecraft.world.item.Items.EMERALD, 10),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE), 3, 10, 0.2f);
            var iron = new net.minecraft.world.item.trading.MerchantOffer(
                    new net.minecraft.world.item.trading.ItemCost(net.minecraft.world.item.Items.EMERALD, 2),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE), 3, 10, 0.2f);
            var book = new net.minecraft.world.item.trading.MerchantOffer(
                    new net.minecraft.world.item.trading.ItemCost(net.minecraft.world.item.Items.EMERALD, 2),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENCHANTED_BOOK), 3, 10, 0.2f);
            check(h, diamond.isOutOfStock(), "diamond trade usable in Iron Age");
            check(h, !iron.isOutOfStock() && !book.isOutOfStock(), "iron/book trade locked");
            var offers = new net.minecraft.world.item.trading.MerchantOffers();
            offers.add(diamond); offers.add(iron);
            var shown = com.minceraft.villager.TradeDisplay.forClient(offers);
            check(h, shown.get(0).getUses() == shown.get(0).getMaxUses(), "locked trade not shown sold out");
            check(h, !shown.get(0).getResult().getOrDefault(net.minecraft.core.component.DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY).lines().isEmpty(), "locked trade has no unlock line");
            check(h, diamond.getUses() == 0 && diamond.getResult().getOrDefault(net.minecraft.core.component.DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY).lines().isEmpty(), "server offer was modified");
            check(h, shown.get(1) == iron, "unlocked trade was copied");
            com.minceraft.age.AgeManager.setAge(server, com.minceraft.age.Age.DIAMOND);
            check(h, !diamond.isOutOfStock(), "diamond trade still locked in Diamond Age");
            check(h, com.minceraft.villager.TradeDisplay.forClient(offers) == offers, "nothing locked but list copied");
        } finally {
            com.minceraft.age.AgeManager.setAge(server, before);
        }
        h.succeed();
    }

    @GameTest
    public void tradeOverridesUseMaterialsAndNoEnchants(GameTestHelper h) {
        var access = h.getLevel().getServer().registryAccess();
        var trades = access.lookupOrThrow(net.minecraft.core.registries.Registries.VILLAGER_TRADE);
        var trade = trades.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("toolsmith/5/emerald_enchanted_diamond_pickaxe"));
        check(h, trade != null, "trade missing");
        String json = net.minecraft.world.item.trading.VillagerTrade.CODEC
                .encodeStart(access.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), trade).getOrThrow().toString();
        check(h, json.contains("minecraft:diamond\"") && !json.contains("enchant_with_levels"), "override not applied: " + json);
        h.succeed();
    }

    @GameTest(maxTicks = 100)
    public void curingGivesOneBundleAndNoDiscount(GameTestHelper h) {
        ServerPlayer p = player(h, "Curer");
        var v = h.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, new BlockPos(2, 2, 2));
        v.onReputationEventFrom(net.minecraft.world.entity.ai.village.ReputationEventType.ZOMBIE_VILLAGER_CURED, p);
        v.onReputationEventFrom(net.minecraft.world.entity.ai.village.ReputationEventType.ZOMBIE_VILLAGER_CURED, p);
        int bundles = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (p.getInventory().getItem(i).is(net.minecraft.world.item.Items.BUNDLE)) bundles += p.getInventory().getItem(i).getCount();
        check(h, bundles == 1, "expected 1 bundle, got " + bundles);
        check(h, v.getPlayerReputation(p) == 0, "cure gave reputation " + v.getPlayerReputation(p));
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 100)
    public void boxedVillagerIsCrampedAndRefuses(GameTestHelper h) {
        ServerPlayer p = player(h, "Trader");
        BlockPos at = new BlockPos(3, 2, 3);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 2; dy++)
            if (dx != 0 || dz != 0 || dy == -1 || dy == 2) h.setBlock(at.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.STONE);
        var v = h.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, at);
        com.minceraft.villager.VillagerLife.updateContentment(v, h.getLevel());
        check(h, com.minceraft.villager.VillagerLife.isCramped(v), "boxed villager not cramped");
        com.minceraft.villager.VillagerLife.refuse(v, p);
        check(h, v.getPassengers().size() >= 2, "no thought bubble: " + v.getPassengers().size());
        com.minceraft.villager.VillagerLife.clearBubbles();
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 60)
    public void golemsAreTougherAndVillagersResistMonsters(GameTestHelper h) {
        var g = h.spawn(net.minecraft.world.entity.EntityTypes.IRON_GOLEM, new BlockPos(2, 2, 2));
        check(h, g.getMaxHealth() == 150f && g.getHealth() == 150f, "golem health " + g.getHealth() + "/" + g.getMaxHealth());
        var v = h.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, new BlockPos(5, 2, 5));
        var z = h.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(6, 2, 6));
        float hp = v.getHealth();
        v.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(z), 10f);
        check(h, Math.abs((hp - v.getHealth()) - 7f) < 0.01f, "villager took " + (hp - v.getHealth()));
        h.succeed();
    }

    // ------------------------------------------------------------ survival

    @GameTest(maxTicks = 100)
    public void deathsWearGearWithGraceWindow(GameTestHelper h) {
        ServerPlayer p = player(h, "Wearer");
        var pick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
        var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WOODEN_SWORD);
        p.getInventory().setItem(0, pick);
        p.getInventory().setItem(1, sword);
        com.minceraft.data.MinceraftState.get(h.getLevel().getServer()).player(p).lastWearDeath = 0;
        com.minceraft.survival.Durability.onDeath(p);
        check(h, com.minceraft.survival.Durability.pointsLeft(p.getInventory().getItem(0)) == 3, "pickaxe points " + com.minceraft.survival.Durability.pointsLeft(p.getInventory().getItem(0)));
        check(h, com.minceraft.survival.Durability.isBroken(p.getInventory().getItem(1)), "wooden sword not broken");
        check(h, !p.getInventory().getItem(1).isEmpty(), "broken item was destroyed");
        com.minceraft.survival.Durability.onDeath(p);
        check(h, com.minceraft.survival.Durability.pointsLeft(p.getInventory().getItem(0)) == 3, "grace window ignored");
        com.minceraft.data.MinceraftState.get(h.getLevel().getServer()).player(p).lastWearDeath -= com.minceraft.survival.Durability.GRACE_TICKS;
        com.minceraft.survival.Durability.onDeath(p);
        check(h, com.minceraft.survival.Durability.pointsLeft(p.getInventory().getItem(0)) == 2, "second wear missing");
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 100)
    public void noWearFromUseAndBrokenGearIsUseless(GameTestHelper h) {
        ServerPlayer p = player(h, "User");
        var pick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
        pick.hurtAndBreak(10, h.getLevel(), p, i -> {});
        check(h, pick.getDamageValue() == 0, "use wore the item");
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        check(h, pick.getDestroySpeed(stone) > 1f, "working pickaxe is slow");
        com.minceraft.survival.Durability.setPointsLeft(pick, 0);
        check(h, com.minceraft.survival.Durability.isBroken(pick), "not broken at 0 points");
        check(h, pick.getDestroySpeed(stone) == 1f && !pick.isCorrectToolForDrops(stone), "broken pickaxe still mines");
        var fixed = com.minceraft.survival.Durability.repaired(pick, new net.minecraft.world.item.ItemStack(com.minceraft.survival.Durability.Tier.DIAMOND.kit()));
        check(h, !fixed.isEmpty() && fixed.getDamageValue() == 0, "diamond kit didn't repair");
        check(h, com.minceraft.survival.Durability.repaired(pick, new net.minecraft.world.item.ItemStack(com.minceraft.survival.Durability.Tier.IRON.kit())).isEmpty(), "wrong kit repaired");
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 100)
    public void foodHealsWithoutHunger(GameTestHelper h) {
        ServerPlayer p = player(h, "Eater");
        h.runAfterDelay(5, () -> {
            p.getFoodData().tick(p);
            check(h, p.getFoodData().getFoodLevel() == com.minceraft.survival.FoodRules.PINNED_FOOD, "food level not pinned: " + p.getFoodData().getFoodLevel());
            p.setHealth(6f);
            var steak = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_BEEF);
            com.minceraft.survival.FoodRules.onEat(p, steak, steak.get(net.minecraft.core.component.DataComponents.FOOD));
            check(h, Math.abs(p.getHealth() - 12.4f) < 0.01f, "steak healed to " + p.getHealth());
            check(h, com.minceraft.survival.FoodRules.eatTicks(steak) == 72, "steak eat ticks " + com.minceraft.survival.FoodRules.eatTicks(steak));
            var berries = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SWEET_BERRIES);
            com.minceraft.survival.FoodRules.onEat(p, berries, berries.get(net.minecraft.core.component.DataComponents.FOOD));
            var regen = p.getEffect(net.minecraft.world.effect.MobEffects.REGENERATION);
            check(h, regen != null && regen.getAmplifier() == 1, "berries gave no Regen II");
            int t = com.minceraft.survival.FoodRules.eatTicks(berries);
            check(h, t >= 10 && t <= 40, "berry eat ticks " + t);
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void mealPlacedAndBittenPerFood(GameTestHelper h) {
        ServerPlayer p = player(h, "Diner");
        BlockPos rel = new BlockPos(2, 1, 2);
        BlockPos abs = h.absolutePos(rel);
        var level = h.getLevel();
        level.setBlockAndUpdate(abs, com.minceraft.registry.ModBlocks.MEAL.defaultBlockState());
        var stack = com.minceraft.meal.Meals.create(List.of(net.minecraft.world.item.Items.COOKED_BEEF,
                net.minecraft.world.item.Items.COOKED_CHICKEN, net.minecraft.world.item.Items.BREAD));
        com.minceraft.registry.ModBlocks.MEAL.setPlacedBy(level, abs, level.getBlockState(abs), p, stack);
        var be = (com.minceraft.meal.MealBlockEntity) level.getBlockEntity(abs);
        check(h, be != null && be.remaining().size() == 3, "meal foods not stored");
        int displays = level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(abs).inflate(0.2)).size();
        check(h, displays == 3, "displays " + displays);
        // bite the chicken (index 1)
        var spot = be.spot(1).add(abs.getX(), abs.getY(), abs.getZ());
        var hit = new net.minecraft.world.phys.BlockHitResult(spot, net.minecraft.core.Direction.UP, abs, false);
        level.getBlockState(abs).useWithoutItem(level, p, hit);
        check(h, p.hasEffect(net.minecraft.world.effect.MobEffects.SPEED), "chicken bite gave no Speed");
        check(h, !p.hasEffect(net.minecraft.world.effect.MobEffects.STRENGTH), "bit the wrong food");
        check(h, be.remaining().size() == 2, "food not eaten");
        level.getBlockState(abs).useWithoutItem(level, p, hit);
        level.getBlockState(abs).useWithoutItem(level, p, hit);
        check(h, level.getBlockState(abs).isAir(), "empty meal still there");
        int left = level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(abs).inflate(0.2)).size();
        check(h, left == 0, "displays left " + left);
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void cookingPotTakesRawFoodAndSaysWhyNot(GameTestHelper h) {
        ServerPlayer p = player(h, "Cook");
        var menu = new com.minceraft.meal.CookingMenu(1, p.getInventory(), p, h.absolutePos(new BlockPos(1, 1, 1)));
        var box = menu.box();
        box.setItem(0, new ItemStack(net.minecraft.world.item.Items.BEEF));
        box.setItem(1, new ItemStack(net.minecraft.world.item.Items.CHICKEN));
        box.setItem(2, new ItemStack(net.minecraft.world.item.Items.MUTTON));
        box.setItem(com.minceraft.meal.CookingMenu.SEASON[0], new ItemStack(net.minecraft.world.item.Items.SUGAR, 3));
        check(h, "platter".equals(menu.problem(new java.util.ArrayList<>())), "missing platter not named: " + menu.problem(new java.util.ArrayList<>()));
        box.setItem(com.minceraft.meal.CookingMenu.PLATTER, new ItemStack(com.minceraft.registry.ModItems.PLATTER));
        var foods = new java.util.ArrayList<net.minecraft.world.item.Item>();
        check(h, menu.problem(foods) == null, "raw meats, 3 sugar and a platter refused: " + menu.problem(new java.util.ArrayList<>()));
        check(h, foods.contains(net.minecraft.world.item.Items.COOKED_BEEF), "raw beef not cooked: " + foods);
        box.setItem(3, new ItemStack(net.minecraft.world.item.Items.COOKED_BEEF));
        check(h, "twice".equals(menu.problem(new java.util.ArrayList<>())), "raw and cooked beef counted as different foods");
        box.setItem(3, ItemStack.EMPTY);
        check(h, !com.minceraft.meal.CookingMenu.fits(com.minceraft.meal.CookingMenu.FOOD[0], new ItemStack(net.minecraft.world.item.Items.STONE)), "the board takes stone");
        check(h, !com.minceraft.meal.CookingMenu.fits(com.minceraft.meal.CookingMenu.PLATTER, new ItemStack(net.minecraft.world.item.Items.SUGAR)), "the platter slot takes sugar");
        check(h, menu.clickMenuButton(p, com.minceraft.meal.CookingMenu.COOK), "cook button refused");
        boolean meal = false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) meal |= p.getInventory().getItem(i).is(com.minceraft.registry.ModItems.MEAL);
        check(h, meal, "no meal given");
        check(h, box.getItem(0).isEmpty() && box.getItem(com.minceraft.meal.CookingMenu.PLATTER).isEmpty(), "cooking didn't use the inputs");
        check(h, "empty".equals(menu.problem(new java.util.ArrayList<>())), "empty pot not named: " + menu.problem(new java.util.ArrayList<>()));
        box.setItem(com.minceraft.meal.CookingMenu.SEASON[1], new ItemStack(net.minecraft.world.item.Items.COCOA_BEANS, 2));
        menu.removed(p);
        boolean back = false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) back |= p.getInventory().getItem(i).is(net.minecraft.world.item.Items.COCOA_BEANS);
        check(h, back && box.getItem(com.minceraft.meal.CookingMenu.SEASON[1]).isEmpty(), "inputs not handed back on close");
        p.closeContainer();
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void oldConfigsMoveToNewShrineTimings(GameTestHelper h) {
        var old = new com.minceraft.config.ModConfig();
        old.shrine.intervalMinutes = 10; old.shrine.glowstoneIntervalMinutes = 5; old.shrine.redstoneIntervalMinutes = 15;
        com.minceraft.config.ModConfig.migrate(old, false);
        check(h, old.shrine.intervalMinutes == 5 && old.shrine.glowstoneIntervalMinutes == 3 && old.shrine.redstoneIntervalMinutes == 8, "old defaults kept");
        var custom = new com.minceraft.config.ModConfig();
        custom.shrine.intervalMinutes = 12;
        com.minceraft.config.ModConfig.migrate(custom, false);
        check(h, custom.shrine.intervalMinutes == 12, "a changed interval was overwritten");
        h.succeed();
    }

    @GameTest
    public void combatComponentTweaks(GameTestHelper h) {
        check(h, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.POTION).getMaxStackSize() == 6, "potions don't stack to 6");
        var cd = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WIND_CHARGE).get(net.minecraft.core.component.DataComponents.USE_COOLDOWN);
        check(h, cd != null && cd.seconds() == 5f, "wind charge cooldown " + cd);
        h.succeed();
    }

    @GameTest
    public void campfiresLiftGliders(GameTestHelper h) {
        BlockPos fire = h.absolutePos(new BlockPos(1, 1, 1));
        h.getLevel().setBlockAndUpdate(fire, net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState());
        check(h, com.minceraft.survival.Gliding.liftAt(h.getLevel(), fire.above(5)) > 0, "no lift at 5");
        check(h, com.minceraft.survival.Gliding.plumeAt(h.getLevel(), fire.above(5).east()) > 0, "plume is not 3 wide");
        var camp = net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState();
        var soul = net.minecraft.world.level.block.Blocks.SOUL_CAMPFIRE.defaultBlockState();
        check(h, com.minceraft.survival.Gliding.heat(camp, 20) > 0 && com.minceraft.survival.Gliding.heat(camp, 21) == 0, "campfire range");
        check(h, com.minceraft.survival.Gliding.heat(soul, 30) > 0 && com.minceraft.survival.Gliding.heat(soul, 31) == 0, "soul campfire range");
        check(h, com.minceraft.survival.Gliding.heat(camp.setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false), 2) == 0, "unlit campfire lifts");
        h.getLevel().setBlockAndUpdate(fire, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    // ------------------------------------------------------------ disturbance

    @GameTest
    public void oreValuesScaleWithDepthExposureAndLight(GameTestHelper h) {
        var level = h.getLevel();
        var diamond = net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState();
        check(h, com.minceraft.cave.Ores.baseValue(diamond) == 8, "diamond value");
        check(h, com.minceraft.cave.Ores.baseValue(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()) == 0, "stone counted as ore");
        check(h, com.minceraft.cave.Ores.baseValue(net.minecraft.world.level.block.Blocks.COAL_ORE.defaultBlockState()) == 1, "coal value");
        // exposed (air around) in the test area, which is above Y 0: 8 x 1.0 x 1.0 x light
        BlockPos at = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(at, diamond);
        double exposed = com.minceraft.cave.Ores.disturbance(level, at, diamond);
        check(h, exposed > 4.7 && exposed <= 8.0, "exposed diamond " + exposed);
        level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    @GameTest
    public void placedBlocksAreTracked(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(3, 2, 3));
        check(h, !com.minceraft.cave.PlacedBlocks.isPlaced(level, at), "fresh pos marked");
        level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        com.minceraft.cave.PlacedBlocks.mark(level, at);
        check(h, com.minceraft.cave.PlacedBlocks.isPlaced(level, at), "not marked");
        check(h, com.minceraft.cave.PlacedBlocks.anyPlacedNear(level, at.above(2), 3), "nearby placed not found");
        check(h, !com.minceraft.cave.PlacedBlocks.anyPlacedNear(level, at.above(5), 3), "far placed found");
        // a natural ceiling next to a placed block can't fall
        BlockPos ceiling = at.above(3);
        level.setBlockAndUpdate(ceiling, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        check(h, !com.minceraft.cave.Collapse.canFall(level, ceiling), "ceiling near build can fall");
        com.minceraft.cave.PlacedBlocks.forget(level, at);
        check(h, !com.minceraft.cave.PlacedBlocks.isPlaced(level, at), "not forgotten");
        level.setBlockAndUpdate(ceiling, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    @GameTest(maxTicks = 100)
    public void wavesTriggerOncePerTripAndReset(GameTestHelper h) {
        ServerPlayer p = player(h, "Delver");
        var rec = com.minceraft.data.MinceraftState.get(h.getLevel().getServer()).player(p);
        rec.disturbance = 0; rec.wavesFired = 0;
        int before = com.minceraft.cave.Waves.active().size();
        com.minceraft.cave.Disturbance.add(p, 35);
        check(h, (rec.wavesFired & 1) == 1, "first wave not fired");
        check(h, com.minceraft.cave.Waves.active().size() == before + 1, "wave not started");
        var wave = com.minceraft.cave.Waves.active().get(com.minceraft.cave.Waves.active().size() - 1);
        check(h, wave.stage == 1, "stage " + wave.stage);
        com.minceraft.cave.Disturbance.add(p, 5);
        check(h, com.minceraft.cave.Waves.active().size() == before + 1, "first wave fired twice");
        check(h, com.minceraft.cave.Waves.waveSize(1, 1) == 14 && com.minceraft.cave.Waves.waveSize(3, 2) == 28, "wave sizes");
        com.minceraft.cave.Disturbance.set(p, 0);
        check(h, rec.wavesFired == 0 && rec.disturbance == 0, "reset failed");
        com.minceraft.cave.Waves.active().remove(wave);
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 120)
    public void waveMobsActuallyDigOut(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(0, 0, 0)).offset(0, 50, 0);
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) level.setBlockAndUpdate(base.offset(x, -1, z), stone);
        ServerPlayer p = player(h, "WaveBait");
        p.teleportTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        var wave = com.minceraft.cave.Waves.start(level, p, 1);
        check(h, wave.pendingCount() > 0, "no spots picked");
        h.runAfterDelay(60, () -> {
            // the first mobs are out, alive, and still counted by the wave (the load hook must not eat them)
            long alive = wave.mobs.stream().map(level::getEntity).filter(e -> e != null && e.isAlive()).count();
            check(h, alive > 0 && alive == wave.mobs.size(), "wave mobs alive " + alive + " of " + wave.mobs.size());
            com.minceraft.cave.Waves.active().remove(wave);
            wave.mobs.stream().map(level::getEntity).filter(java.util.Objects::nonNull).forEach(net.minecraft.world.entity.Entity::discard);
            for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) level.setBlockAndUpdate(base.offset(x, -1, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            cleanup(h);
            h.succeed();
        });
    }

    @GameTest
    public void wavesCapSkeletonsAndWitches(GameTestHelper h) {
        var level = h.getLevel();
        ServerPlayer p = player(h, "CapBait");
        var wave = com.minceraft.cave.Waves.start(level, p, 3);
        var rand = net.minecraft.util.RandomSource.create(7);
        int skeletons = 0, witches = 0;
        for (int i = 0; i < 300; i++) {
            var t = com.minceraft.cave.Waves.pickType(wave, rand, 3, -40);
            if (t == net.minecraft.world.entity.EntityTypes.SKELETON || t == net.minecraft.world.entity.EntityTypes.STRAY) skeletons++;
            if (t == net.minecraft.world.entity.EntityTypes.WITCH) witches++;
        }
        var c = com.minceraft.config.ModConfig.get().caving;
        check(h, skeletons <= c.waveMaxSkeletons && witches <= c.waveMaxWitches, "skeletons " + skeletons + ", witches " + witches);
        com.minceraft.cave.Waves.active().remove(wave);
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void waveMobsRiseOutOfTheFloor(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(0, 0, 0)).offset(0, 50, 0);
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) level.setBlockAndUpdate(base.offset(x, -1, z), stone);
        ServerPlayer p = player(h, "RiseBait");
        p.teleportTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        // spots close in, so the floor stays small and doesn't shade other tests' sky
        var cfg = com.minceraft.config.ModConfig.get().caving;
        int minD = cfg.waveMinDistance, maxD = cfg.waveMaxDistance;
        cfg.waveMinDistance = 2; cfg.waveMaxDistance = 5;
        var wave = com.minceraft.cave.Waves.start(level, p, 1);
        cfg.waveMinDistance = minD; cfg.waveMaxDistance = maxD;
        java.util.function.Supplier<net.minecraft.world.entity.Mob> risingMob = () -> wave.mobs.stream().map(level::getEntity)
                .filter(e -> e instanceof net.minecraft.world.entity.Mob && com.minceraft.cave.Waves.rising(e)).map(e -> (net.minecraft.world.entity.Mob) e).findFirst().orElse(null);
        Runnable done = () -> {
            com.minceraft.cave.Waves.active().remove(wave);
            wave.mobs.stream().map(level::getEntity).filter(java.util.Objects::nonNull).forEach(net.minecraft.world.entity.Entity::discard);
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) level.setBlockAndUpdate(base.offset(x, -1, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            cleanup(h);
        };
        waitFor(h, 200, () -> risingMob.get() != null, () -> {
            net.minecraft.world.entity.Mob m = risingMob.get();
            if (m == null) { done.run(); h.fail("no mob ever rose"); return; }
            check(h, m.getY() < base.getY() - 0.3, "rising mob not buried: y " + m.getY() + " floor " + base.getY());
            check(h, m.isNoAi(), "rising mob already moving");
            check(h, !m.hurtServer(level, level.damageSources().generic(), 4f), "rising mob could be hurt");
            waitFor(h, 80, () -> !com.minceraft.cave.Waves.rising(m), () -> {
                check(h, !com.minceraft.cave.Waves.rising(m) && !m.isNoAi(), "mob never finished rising");
                check(h, Math.abs(m.getY() - base.getY()) < 0.6, "risen mob not on the floor: y " + m.getY());
                done.run();
                h.succeed();
            });
        });
    }

    @GameTest
    public void collapsePicksRoofOverOpenFloor(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 0, 2)).offset(0, 30, 0);
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        level.setBlockAndUpdate(base.below(), stone);
        level.setBlockAndUpdate(base.above(4), stone);           // a room 4 tall
        check(h, base.above(4).equals(com.minceraft.cave.Collapse.findCeiling(level, base.above(1))), "roof of a 4-tall room not found");
        level.setBlockAndUpdate(base.above(4), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(base.above(2), stone);           // a 2-tall crawlspace: not a roof that caves in
        check(h, com.minceraft.cave.Collapse.findCeiling(level, base) == null, "crawlspace picked");
        for (int y = -1; y <= 4; y++) level.setBlockAndUpdate(base.above(y), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    @GameTest(maxTicks = 520)
    public void unboundBoonsWorkUndergroundAndFadeAtTheSurface(GameTestHelper h) {
        var level = h.getLevel();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int x = 0; x <= 2; x++) for (int z = 0; z <= 2; z++) h.setBlock(new BlockPos(x, 5, z), stone);
        ServerPlayer p = player(h, "Spelunker");
        waitFor(h, 100, () -> com.minceraft.cave.Disturbance.isUnderground(p), () -> { // sky light under the new roof settles first
            check(h, com.minceraft.cave.Disturbance.isUnderground(p), "roofed player not underground at " + p.blockPosition());
            com.minceraft.boon.Boons.take(p, com.minceraft.boon.Boon.SURE_GRIP);
            h.runAfterDelay(45, () -> {
                check(h, com.minceraft.boon.Boons.level(p, com.minceraft.boon.Boon.SURE_GRIP) == 1, "unbound boon inactive underground");
                for (int x = 0; x <= 2; x++) for (int z = 0; z <= 2; z++) h.setBlock(new BlockPos(x, 5, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                h.runAfterDelay(330, () -> {
                    check(h, com.minceraft.boon.Boons.state(p).isEmpty(), "boons kept at the surface: sky " + level.canSeeSky(p.blockPosition().above()) + " pos " + p.blockPosition() + " levels " + com.minceraft.boon.Boons.state(p).levels + " alive " + p.isAlive());
                    cleanup(h);
                    h.succeed();
                });
            });
        });
    }

    @GameTest
    public void waveSpotsAreSpreadOut(GameTestHelper h) {
        var level = h.getLevel();
        // build a flat 40x40 stone floor in a scratch area far from the test grid
        BlockPos base = h.absolutePos(new BlockPos(0, 0, 0)).offset(0, 40, 0);
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) level.setBlockAndUpdate(base.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        java.util.List<BlockPos> picked;
        try {
            var m = com.minceraft.cave.Waves.class.getDeclaredMethod("pickSpots", net.minecraft.server.level.ServerLevel.class, BlockPos.class, int.class, net.minecraft.util.RandomSource.class);
            m.setAccessible(true);
            @SuppressWarnings("unchecked") var r = (java.util.List<BlockPos>) m.invoke(null, level, base, 10, net.minecraft.util.RandomSource.create(1));
            picked = r;
        } catch (ReflectiveOperationException e) { h.fail(e.toString()); return; }
        check(h, picked.size() >= 6, "only " + picked.size() + " spots");
        for (BlockPos a : picked) {
            double d = Math.sqrt(a.distSqr(base));
            check(h, d >= 11 && d <= 41, "spot distance " + d);
            for (BlockPos b : picked) if (a != b) check(h, a.distSqr(b) >= 36, "spots too close");
        }
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) level.setBlockAndUpdate(base.offset(x, -1, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    // ------------------------------------------------------------ enhanced mobs

    @GameTest
    public void enhanceChanceFollowsDepthDisturbanceAndLight(GameTestHelper h) {
        check(h, com.minceraft.mobs.EnhancedMobs.enhanceChance(10, 0, 0) == 0, "chance above Y 0");
        check(h, Math.abs(com.minceraft.mobs.EnhancedMobs.enhanceChance(-64, 0, 0) - 0.10) < 1e-9, "base at -64");
        check(h, Math.abs(com.minceraft.mobs.EnhancedMobs.enhanceChance(-64, 180, 0) - 0.20) < 1e-9, "cap");
        check(h, Math.abs(com.minceraft.mobs.EnhancedMobs.enhanceChance(-64, 180, 3) - 0.14) < 1e-9, "light reduction");
        check(h, com.minceraft.mobs.EnhancedMobs.enhanceChance(-64, 1000, 0) <= 0.20, "over cap");
        check(h, com.minceraft.mobs.EnhancedMobs.waveChance(-48, 0) > 0.2, "wave mobs not likelier");
        // the cave's own lights don't count against enhancement, only placed ones
        BlockPos c = h.absolutePos(new BlockPos(2, 2, 2));
        h.getLevel().setBlockAndUpdate(c, net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState());
        h.getLevel().setBlockAndUpdate(c.east(), net.minecraft.world.level.block.Blocks.GLOW_LICHEN.defaultBlockState()
                .setValue(net.minecraft.world.level.block.GlowLichenBlock.getFaceProperty(net.minecraft.core.Direction.DOWN), true));
        h.getLevel().setBlockAndUpdate(c.west(), net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState());
        int lights;
        try {
            var m = com.minceraft.mobs.EnhancedMobs.class.getDeclaredMethod("countLights", ServerLevel.class, BlockPos.class, int.class);
            m.setAccessible(true);
            lights = (int) m.invoke(null, h.getLevel(), c, 4);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        check(h, lights == 1, "counted lights: " + lights);
        for (BlockPos p : List.of(c, c.east(), c.west())) h.getLevel().setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    @GameTest(maxTicks = 20)
    public void spawnEggMobsRollLikeNaturalSpawns(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos deep = new BlockPos(h.absolutePos(BlockPos.ZERO).getX(), -50, h.absolutePos(BlockPos.ZERO).getZ());
        var zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.spawn(level, deep, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE);
        check(h, zombie != null, "zombie spawned");
        h.runAfterDelay(2, () -> {
            check(h, zombie.getMaxHealth() > 20.0f, "a spawn-egg zombie at Y -50 got the depth bonus, so it rolled: " + zombie.getMaxHealth());
            zombie.discard();
            h.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public void enhancedMobAbilitiesWork(GameTestHelper h) {
        var level = h.getLevel();
        var zombie = h.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(3, 2, 3));
        var data = com.minceraft.mobs.EnhancedMobs.enhance(level, zombie, 0, true,
                List.of(com.minceraft.mobs.Ability.SHELL, com.minceraft.mobs.Ability.PREPARED));
        check(h, zombie.getScale() > 1.1f, "not scaled: " + zombie.getScale());
        check(h, !zombie.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty(), "Prepared gave no armor");
        var arrowType = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getOrThrow(net.minecraft.world.damagesource.DamageTypes.ARROW);
        float hp = zombie.getHealth();
        zombie.hurtServer(level, new net.minecraft.world.damagesource.DamageSource(arrowType), 5f);
        check(h, zombie.getHealth() == hp, "Shell took arrow damage");
        check(h, com.minceraft.mobs.EnhancedMobs.rollRewards(level, data).size() >= 2, "rewards per ability");
        zombie.discard();
        h.succeed();
    }

    @GameTest(maxTicks = 60)
    public void splitterSplitsIntoSmallCopies(GameTestHelper h) {
        var level = h.getLevel();
        var zombie = h.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(4, 2, 4));
        com.minceraft.mobs.EnhancedMobs.enhance(level, zombie, 0, true, List.of(com.minceraft.mobs.Ability.SPLITTER));
        zombie.hurtServer(level, level.damageSources().generic(), 1000f);
        var copies = level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
                new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(4, 2, 4))).inflate(3),
                z -> z.isAlive() && z.entityTags().contains(com.minceraft.mobs.EnhancedData.NO_ENHANCE));
        check(h, copies.size() == 2, "copies " + copies.size());
        for (var c : copies) {
            check(h, Math.abs(c.getScale() - 0.6f) < 0.01f, "copy scale " + c.getScale());
            check(h, com.minceraft.mobs.EnhancedMobs.data(c) == null, "copy is enhanced");
            c.discard();
        }
        h.succeed();
    }

    @GameTest
    public void lightsnufferRelightsTorches(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(floor, net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState());
        BlockPos camp = floor.east(2);
        level.setBlockAndUpdate(camp, net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState());
        int n = com.minceraft.mobs.Snuffer.snuff(level, floor, 4, 100);
        check(h, n == 2, "snuffed " + n);
        check(h, level.getBlockState(floor).getLightEmission() == 0, "torch still lit");
        check(h, !level.getBlockState(camp).getValue(net.minecraft.world.level.block.CampfireBlock.LIT), "campfire still lit");
        com.minceraft.mobs.Snuffer.restoreAll();
        check(h, level.getBlockState(floor).is(net.minecraft.world.level.block.Blocks.TORCH), "torch not restored");
        check(h, level.getBlockState(camp).getValue(net.minecraft.world.level.block.CampfireBlock.LIT), "campfire not relit");
        level.setBlockAndUpdate(floor, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(camp, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    // ---- Delver's Shrine and boons ----

    private static com.minceraft.shrine.ShrineBlockEntity shrine(GameTestHelper h, BlockPos rel) {
        BlockPos pos = h.absolutePos(rel);
        h.getLevel().setBlockAndUpdate(pos, com.minceraft.registry.ModBlocks.SHRINE.defaultBlockState());
        return (com.minceraft.shrine.ShrineBlockEntity) h.getLevel().getBlockEntity(pos);
    }

    @GameTest
    public void shrineAcceptsOnlyShardsAndModifiers(GameTestHelper h) {
        var s = shrine(h, new BlockPos(1, 1, 1));
        var shard = new net.minecraft.world.item.ItemStack(com.minceraft.registry.ModItems.DEEP_SHARD);
        check(h, s.canPlaceItem(0, shard) && s.canPlaceItem(15, shard), "shard slots refuse shards");
        check(h, !s.canPlaceItem(com.minceraft.shrine.ShrineBlockEntity.MODIFIER_SLOT, shard), "catalyst slot accepts shards");
        check(h, !s.canPlaceItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND)), "shard slot accepts diamond");
        check(h, s.intervalTicks() == 5 * 1200, "default interval " + s.intervalTicks());
        s.setItem(com.minceraft.shrine.ShrineBlockEntity.MODIFIER_SLOT, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLOWSTONE_DUST));
        check(h, s.intervalTicks() == 3 * 1200, "glowstone interval " + s.intervalTicks());
        s.setItem(com.minceraft.shrine.ShrineBlockEntity.MODIFIER_SLOT, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REDSTONE));
        check(h, s.intervalTicks() == 8 * 1200, "redstone interval " + s.intervalTicks());
        s.setItem(0, shard.copy());
        s.setItem(9, shard.copy());
        check(h, s.shards() == 2, "shards " + s.shards());
        h.getLevel().setBlockAndUpdate(s.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    @GameTest(maxTicks = 100)
    public void boonPickRaisesPillarAndLevelsUp(GameTestHelper h) {
        var s = shrine(h, new BlockPos(0, 1, 0));
        ServerPlayer p = player(h, "delver");
        var st = com.minceraft.boon.Boons.state(p);
        com.minceraft.boon.Boons.grantPick(p, s);
        check(h, st.queued == 1 && st.options.size() == 3, "queued " + st.queued + " options " + st.options);
        check(h, st.shrine.equals(s.key()), "not bound");
        check(h, com.minceraft.boon.BoonPillar.has(p.getUUID()), "no pillar");
        var b = com.minceraft.boon.Boon.byId(st.options.get(0));
        com.minceraft.boon.BoonPillar.remove(p.getUUID());
        com.minceraft.boon.Boons.take(p, b);
        com.minceraft.boon.Boons.take(p, b);
        com.minceraft.boon.Boons.take(p, b);
        com.minceraft.boon.Boons.take(p, b);
        check(h, st.level(b) == 3, "level " + st.level(b));
        check(h, st.queued == 0 && st.options.isEmpty(), "pick not consumed");
        com.minceraft.boon.Boons.clearPlayer(p, st);
        h.getLevel().setBlockAndUpdate(s.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void boonEffectsApplyOnlyWhileActive(GameTestHelper h) {
        var s = shrine(h, new BlockPos(0, 1, 0));
        ServerPlayer p = player(h, "booned");
        for (int i = 0; i < 3; i++) {
            com.minceraft.boon.Boons.give(p, com.minceraft.boon.Boon.STEADY_HANDS, s);
            com.minceraft.boon.Boons.give(p, com.minceraft.boon.Boon.BULWARK, s);
        }
        com.minceraft.boon.Boons.give(p, com.minceraft.boon.Boon.IRON_STOMACH, s);
        com.minceraft.boon.Boons.setActiveForTest(p, true);
        check(h, Math.abs(com.minceraft.boon.Boons.disturbanceMultiplier(p) - 0.65) < 1e-6, "steady hands " + com.minceraft.boon.Boons.disturbanceMultiplier(p));
        check(h, Math.abs(com.minceraft.boon.Boons.foodMultiplier(p) - 1.15f) < 1e-5, "iron stomach");
        double armor = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
        check(h, armor >= 3, "bulwark armor " + armor);
        com.minceraft.boon.Boons.setActiveForTest(p, false);
        check(h, com.minceraft.boon.Boons.disturbanceMultiplier(p) == 1.0, "suspended boon still works");
        check(h, p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR) == armor - 3, "armor not removed");
        com.minceraft.boon.Boons.clearPlayer(p, com.minceraft.boon.Boons.state(p));
        h.getLevel().setBlockAndUpdate(s.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void greedMultipliesWaveShards(GameTestHelper h) {
        var s = shrine(h, new BlockPos(0, 1, 0));
        ServerPlayer p = player(h, "greedy");
        com.minceraft.boon.Boons.give(p, com.minceraft.boon.Boon.GREED, s);
        com.minceraft.boon.Boons.give(p, com.minceraft.boon.Boon.GREED, s);
        com.minceraft.boon.Boons.setActiveForTest(p, true);
        check(h, com.minceraft.boon.Boons.waveShards(p, 3) == 6, "greed II on 3 shards");
        check(h, Math.abs(com.minceraft.boon.Boons.disturbanceMultiplier(p) - 1.25) < 1e-6, "greed disturbance");
        com.minceraft.boon.Boons.clearPlayer(p, com.minceraft.boon.Boons.state(p));
        h.getLevel().setBlockAndUpdate(s.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void secondWindSavesOnce(GameTestHelper h) {
        var s = shrine(h, new BlockPos(0, 1, 0));
        ServerPlayer p = player(h, "lucky");
        for (int i = 0; i < 3; i++) com.minceraft.boon.Boons.give(p, com.minceraft.boon.Boon.SECOND_WIND, s);
        com.minceraft.boon.Boons.setActiveForTest(p, true);
        p.hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 1000f);
        check(h, p.isAlive() && p.getHealth() == 8f, "second wind did not save: " + p.getHealth());
        check(h, com.minceraft.boon.Boons.state(p).secondWindUsed, "not marked used");
        com.minceraft.boon.Boons.clearPlayer(p, com.minceraft.boon.Boons.state(p));
        h.getLevel().setBlockAndUpdate(s.getBlockPos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void brokenShrineClearsBoons(GameTestHelper h) {
        var s = shrine(h, new BlockPos(0, 1, 0));
        ServerPlayer p = player(h, "bound");
        com.minceraft.boon.Boons.give(p, com.minceraft.boon.Boon.FLEET, s);
        check(h, com.minceraft.boon.Boons.state(p).total() == 1, "boon not given");
        h.getLevel().destroyBlock(s.getBlockPos(), false);
        var st = com.minceraft.boon.Boons.state(p);
        check(h, st.total() == 0 && st.shrine.isEmpty(), "boons not cleared: " + st.levels);
        cleanup(h);
        h.succeed();
    }

    // ---- Enchantments ----

    private static net.minecraft.world.item.ItemStack enchanted(GameTestHelper h, net.minecraft.world.item.Item item,
            net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key) {
        var reg = h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var s = new net.minecraft.world.item.ItemStack(item);
        s.enchant(reg.getOrThrow(key), 1);
        return s;
    }

    @GameTest
    public void statEnchantmentsAreStripped(GameTestHelper h) {
        var sword = enchanted(h, net.minecraft.world.item.Items.IRON_SWORD, net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        var reg = h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        sword.enchant(reg.getOrThrow(com.minceraft.enchant.Enchants.PARRY), 1);
        var out = com.minceraft.enchant.Enchants.stripped(sword);
        check(h, net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(reg.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), out) == 0, "sharpness kept");
        check(h, com.minceraft.enchant.Enchants.level(h.getLevel(), out, com.minceraft.enchant.Enchants.PARRY) == 1, "parry lost");
        var book = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENCHANTED_BOOK);
        book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        var m = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        m.set(reg.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 4);
        book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, m.toImmutable());
        check(h, com.minceraft.enchant.Enchants.stripped(book).is(net.minecraft.world.item.Items.BOOK), "empty book not turned plain");
        var keep = enchanted(h, net.minecraft.world.item.Items.IRON_PICKAXE, net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH);
        check(h, com.minceraft.enchant.Enchants.stripped(keep) == keep, "silk touch stripped");
        h.succeed();
    }

    @GameTest
    public void enchantingTableOffersOnlyNewEnchantments(GameTestHelper h) {
        var reg = h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var tag = reg.getOrThrow(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE);
        boolean sharp = false, parry = false, silk = false;
        for (var e : tag) {
            if (e.is(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS)) sharp = true;
            if (e.is(com.minceraft.enchant.Enchants.PARRY)) parry = true;
            if (e.is(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH)) silk = true;
        }
        check(h, !sharp && parry && silk, "table: sharpness=" + sharp + " parry=" + parry + " silk=" + silk);
        var sharpness = reg.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        check(h, !sharpness.value().canEnchant(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD)), "sharpness still applies");
        h.succeed();
    }

    /** A bare table (no bookshelves) rolls costs 1-8: every kind of gear must still find a new enchantment there. */
    @GameTest
    public void lowLevelTableFindsNewEnchantments(GameTestHelper h) {
        var reg = h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var tag = reg.getOrThrow(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE);
        for (var item : new net.minecraft.world.item.Item[] {net.minecraft.world.item.Items.IRON_PICKAXE, net.minecraft.world.item.Items.IRON_SWORD,
                net.minecraft.world.item.Items.IRON_AXE, net.minecraft.world.item.Items.IRON_HELMET, net.minecraft.world.item.Items.IRON_CHESTPLATE,
                net.minecraft.world.item.Items.IRON_LEGGINGS, net.minecraft.world.item.Items.IRON_BOOTS, net.minecraft.world.item.Items.BOW,
                net.minecraft.world.item.Items.CROSSBOW, net.minecraft.world.item.Items.FISHING_ROD, net.minecraft.world.item.Items.BOOK}) {
            var found = net.minecraft.world.item.enchantment.EnchantmentHelper.getAvailableEnchantmentResults(5,
                    new net.minecraft.world.item.ItemStack(item), tag.stream());
            check(h, found.stream().anyMatch(e -> e.enchantment().unwrapKey().map(k -> k.identifier().getNamespace().equals("minceraft")).orElse(false)),
                    "nothing new at cost 5 for " + item);
        }
        h.succeed();
    }

    @GameTest
    public void parryBlocksMeleeHit(GameTestHelper h) {
        ServerPlayer p = player(h, "parrier");
        var sword = enchanted(h, net.minecraft.world.item.Items.IRON_SWORD, com.minceraft.enchant.Enchants.PARRY);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword);
        p.gameMode.useItem(p, h.getLevel(), sword, net.minecraft.world.InteractionHand.MAIN_HAND);
        check(h, com.minceraft.enchant.Enchants.isParrying(p), "no parry stance");
        var zombie = h.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(2, 1, 1));
        p.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(zombie), 6f);
        check(h, p.getHealth() == p.getMaxHealth(), "parried hit did damage: " + p.getHealth());
        check(h, zombie.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "attacker not staggered");
        check(h, p.getCooldowns().isOnCooldown(sword), "no cooldown");
        zombie.discard();
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void timberFellsNaturalTree(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(3, 1, 3));
        for (int y = 0; y < 4; y++) level.setBlockAndUpdate(base.above(y), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            level.setBlock(base.offset(dx, 3, dz), net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState(), 2);
        }
        ServerPlayer p = player(h, "lumberjack");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, enchanted(h, net.minecraft.world.item.Items.IRON_AXE, com.minceraft.enchant.Enchants.TIMBER));
        p.gameMode.destroyBlock(base);
        boolean gone = true;
        for (int y = 0; y < 4; y++) gone &= !level.getBlockState(base.above(y)).is(net.minecraft.world.level.block.Blocks.OAK_LOG);
        check(h, gone, "tree not felled");
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.setBlock(base.offset(dx, 3, dz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void sureFootGripsIce(GameTestHelper h) {
        ServerPlayer p = player(h, "skater");
        check(h, com.minceraft.enchant.Enchants.friction(p, 0.98f) == 0.98f, "ice changed without boots");
        p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, enchanted(h, net.minecraft.world.item.Items.IRON_BOOTS, com.minceraft.enchant.Enchants.SURE_FOOT));
        check(h, com.minceraft.enchant.Enchants.friction(p, 0.98f) == 0.6f, "ice still slippery");
        check(h, com.minceraft.enchant.Enchants.friction(p, 0.6f) == 0.6f, "normal block changed");
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 60)
    public void ricochetArrowBouncesOnce(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos wall = h.absolutePos(new BlockPos(5, 2, 2));
        level.setBlockAndUpdate(wall, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        var bow = enchanted(h, net.minecraft.world.item.Items.BOW, com.minceraft.enchant.Enchants.RICOCHET);
        var start = h.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2.5, 2.5));
        var arrow = new net.minecraft.world.entity.projectile.arrow.Arrow(level, start.x, start.y, start.z,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), bow);
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(1.0, 0, 0);
        level.addFreshEntity(arrow);
        h.runAfterDelay(20, () -> {
            boolean bounced = arrow.entityTags().contains("minceraft.bounced");
            boolean back = arrow.getX() < wall.getX();
            arrow.discard();
            level.setBlockAndUpdate(wall, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            check(h, bounced && back, "bounced=" + bounced + " x=" + arrow.getX() + " wall=" + wall.getX());
            h.succeed();
        });
    }

    @GameTest
    public void wardenIgnoresEnvironmentalDamage(GameTestHelper h) {
        var w = h.spawn(net.minecraft.world.entity.EntityTypes.WARDEN, new BlockPos(2, 1, 2));
        check(h, com.minceraft.boss.Bosses.controller(w) instanceof com.minceraft.boss.WardenBoss, "no warden controller");
        float before = w.getHealth();
        w.hurtServer(h.getLevel(), h.getLevel().damageSources().fallingStalactite(w), 20f);
        w.hurtServer(h.getLevel(), h.getLevel().damageSources().lava(), 20f);
        check(h, w.getHealth() == before, "took environmental damage: " + w.getHealth());
        w.hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 5f);
        check(h, w.getHealth() < before, "generic damage ignored");
        check(h, w.getMaxHealth() >= 500, "health not boss-scaled: " + w.getMaxHealth());
        w.discard();
        h.succeed();
    }

    @GameTest
    public void prismLaserBouncesOffWalls(GameTestHelper h) {
        var level = h.getLevel();
        for (int y = 1; y <= 3; y++) for (int z = 0; z <= 6; z++) {
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(0, y, z)), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(6, y, z)), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        }
        var start = h.absoluteVec(new net.minecraft.world.phys.Vec3(3, 2.5, 1));
        var path = com.minceraft.boss.ElderBoss.prismPath(level, start, new net.minecraft.world.phys.Vec3(1, 0, 0.3).normalize());
        check(h, path.size() >= 4, "too few bounces: " + path.size());
        check(h, path.get(2).x < path.get(1).x, "didn't reflect");
        for (int y = 1; y <= 3; y++) for (int z = 0; z <= 6; z++) {
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(0, y, z)), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(h.absolutePos(new BlockPos(6, y, z)), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        h.succeed();
    }

    private static com.minceraft.boss.VaultData.Entry testVault(GameTestHelper h, int up, String key) {
        BlockPos o = h.absolutePos(new BlockPos(1, up, 1));
        var plan = new com.minceraft.boss.VaultFights.Plan(o, net.minecraft.core.Direction.NORTH, 4);
        return com.minceraft.boss.VaultFights.create(h.getLevel(), key + ":" + o.asLong(), plan);
    }

    private static void clearVault(GameTestHelper h, com.minceraft.boss.VaultData.Entry e) {
        var box = com.minceraft.boss.VaultArena.shell(e.originPos());
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ() - 6, box.maxX(), box.maxY(), box.maxZ()))
            h.getLevel().setBlock(p, Blocks.AIR.defaultBlockState(), 2);
    }

    @GameTest(maxTicks = 80)
    public void vaultHallIsATrialChamberRoomWithAGate(GameTestHelper h) {
        var level = h.getLevel();
        var e = testVault(h, 60, "hall");
        BlockPos o = e.originPos();
        var dir = e.toGate();
        if (Boolean.getBoolean("minceraft.dumpVault")) // for tools/vault_preview.py: one line per block
            for (var p : BlockPos.betweenClosed(o.offset(-16, -1, -16 - 6), o.offset(16, com.minceraft.boss.VaultArena.HEIGHT + 1, 16))) {
                var st = level.getBlockState(p);
                if (!st.isAir()) System.out.println("VAULTBLOCK " + (p.getX() - o.getX()) + " " + (p.getY() - o.getY()) + " " + (p.getZ() - o.getZ()) + " " + st);
            }
        check(h, level.getBlockState(o).is(com.minceraft.registry.ModBlocks.VAULT_CHISELED_COPPER), "no summoning circle");
        check(h, level.getBlockState(e.gatePos()).is(com.minceraft.registry.ModBlocks.BOSS_VAULT_GATE), "no lock over the gate");
        check(h, level.getBlockState(e.gatePos()).getValue(com.minceraft.boss.VaultGateBlock.FACING) == dir, "lock faces the wrong way");
        for (BlockPos g : com.minceraft.boss.VaultArena.gate(o, dir))
            check(h, level.getBlockState(g).is(com.minceraft.registry.ModBlocks.VAULT_PORTCULLIS), "gate not shut at " + g);
        // the corridor leads away from the gate, lit and open
        BlockPos hall = o.relative(dir, com.minceraft.boss.VaultArena.WALL + 2).above(2);
        check(h, level.getBlockState(hall).isAir(), "corridor not open");
        check(h, level.getBlockState(hall.below(2)).is(com.minceraft.registry.ModBlocks.VAULT_CUT_COPPER), "corridor has no floor");
        int lamps = com.minceraft.boss.VaultArena.lamps(o, dir).size();
        check(h, lamps >= 30, "too few bulbs: " + lamps);
        check(h, com.minceraft.boss.VaultArena.HALF * 2 + 1 < 41, "hall not smaller than the old arena");
        // the inside is open, with cover
        check(h, level.getBlockState(o.above(6)).isAir(), "hall not hollow");
        int cover = 0;
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-12, 1, -12), o.offset(12, 1, 12))) if (level.getBlockState(p).is(com.minceraft.registry.ModBlocks.VAULT_COVER)) cover++;
        check(h, cover == 32, "cover pillars: " + cover);
        // warded: no mining, no blasting, no pushing
        var wall = level.getBlockState(o.relative(dir.getOpposite(), com.minceraft.boss.VaultArena.WALL).above(3));
        check(h, wall.getBlock() instanceof com.minceraft.boss.WardedBlock, "wall not warded: " + wall);
        check(h, wall.getDestroySpeed(level, o) < 0 && wall.getBlock().getExplosionResistance() > 1000, "wall can be broken");
        check(h, wall.getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.IMMOVEABLE, "wall can be pushed");
        // a fight with nobody in it ends at once, and the Wither goes with it
        var f = com.minceraft.boss.VaultFights.startNow(level, e, List.of());
        check(h, f.boss() != null && f.boss().isAlive() && f.boss().getMaxHealth() >= 600, "no wither");
        var boss = f.boss();
        h.runAfterDelay(5, () -> {
            check(h, com.minceraft.boss.VaultFights.fight(e.arena()) == null, "empty fight not ended");
            check(h, boss.isRemoved(), "wither not cleaned up");
            h.runAfterDelay(40, () -> { clearVault(h, e); h.succeed(); });
        });
    }

    @GameTest(maxTicks = 200)
    public void strikingAWardedBlockFlaresRunes(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos b = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(b, com.minceraft.registry.ModBlocks.VAULT_WALL.defaultBlockState());
        ServerPlayer p = player(h, "Miner");
        p.teleportTo(b.getX() + 0.5, b.getY() - 1, b.getZ() - 1.5);
        level.getBlockState(b).attack(level, b, p);
        h.runAfterDelay(8, () -> {
            var runes = level.getEntitiesOfClass(net.minecraft.world.entity.Display.TextDisplay.class, new net.minecraft.world.phys.AABB(b).inflate(3));
            check(h, !runes.isEmpty(), "no runes");
            check(h, runes.get(0).entityTags().contains(com.minceraft.boss.VaultWards.FX_TAG), "runes not tracked");
            check(h, level.getBlockState(b).is(com.minceraft.registry.ModBlocks.VAULT_WALL), "block gone");
            h.runAfterDelay(30, () -> {
                check(h, level.getEntitiesOfClass(net.minecraft.world.entity.Display.TextDisplay.class, new net.minecraft.world.phys.AABB(b).inflate(3)).isEmpty(), "runes stay");
                level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
                cleanup(h);
                h.succeed();
            });
        });
    }

    @GameTest(maxTicks = 400)
    public void bossKeyRaisesGateAndRitualSummonsWither(GameTestHelper h) {
        var level = h.getLevel();
        var e = testVault(h, 100, "key");
        BlockPos o = e.originPos();
        ServerPlayer p = player(h, "Keybearer");
        BlockPos outside = o.relative(e.toGate(), com.minceraft.boss.VaultArena.WALL + 2).above();
        p.teleportTo(outside.getX() + 0.5, outside.getY(), outside.getZ() + 0.5);
        var key = new net.minecraft.world.item.ItemStack(com.minceraft.registry.ModItems.BOSS_KEY);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, key);
        com.minceraft.boss.VaultFights.useKey(level, e.gatePos(), p, key);
        check(h, key.isEmpty(), "key not used up");
        h.runAfterDelay(60, () -> {
            for (BlockPos g : com.minceraft.boss.VaultArena.gate(o, e.toGate())) check(h, level.getBlockState(g).isAir(), "gate didn't rise at " + g);
            var lamp = com.minceraft.boss.VaultArena.lamps(o, e.toGate()).get(0);
            check(h, level.getBlockState(lamp).getValue(com.minceraft.boss.VaultLampBlock.LIT), "bulbs not lit");
            check(h, com.minceraft.boss.VaultFights.fight(e.arena()) != null && com.minceraft.boss.VaultFights.fight(e.arena()).boss() == null, "wither came before anyone entered");
            BlockPos in = o.relative(e.toGate(), 6).above();
            p.teleportTo(in.getX() + 0.5, in.getY(), in.getZ() + 0.5);
            h.runAfterDelay(110, () -> {
                var f = com.minceraft.boss.VaultFights.fight(e.arena());
                check(h, f != null && f.boss() != null && f.boss().isAlive(), "ritual didn't summon the wither");
                for (BlockPos g : com.minceraft.boss.VaultArena.gate(o, e.toGate()))
                    check(h, level.getBlockState(g).is(com.minceraft.registry.ModBlocks.VAULT_PORTCULLIS), "gate didn't slam shut");
                cleanup(h);
                h.runAfterDelay(60, () -> { clearVault(h, e); h.succeed(); });
            });
        });
    }

    private static void fillBox(net.minecraft.server.level.ServerLevel level, BlockPos a, BlockPos b, net.minecraft.world.level.block.state.BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(a, b)) level.setBlock(p, s, 2 | 16);
    }

    @GameTest(maxTicks = 400)
    public void caveShapesCarveRock(GameTestHelper h) {
        var level = h.getLevel();
        com.minceraft.worldgen.Gen.ignoreSurface = true;
        var gen = level.getChunkSource().getGenerator();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        StringBuilder bad = new StringBuilder();
        try {
            int i = 0;
            for (var shape : com.minceraft.worldgen.CaveShapeFeature.Shape.values()) {
                BlockPos o = new BlockPos(4_000_008 + i++ * 64, 40, 8);
                fillBox(level, o.offset(-30, -36, -30), o.offset(30, 26, 30), air);
                fillBox(level, o.offset(-22, -34, -22), o.offset(22, 20, 22), stone);
                boolean placed = new com.minceraft.worldgen.CaveShapeFeature(shape).place(level, gen, net.minecraft.util.RandomSource.create(i), o);
                int open = 0;
                for (BlockPos p : BlockPos.betweenClosed(o.offset(-22, -34, -22), o.offset(22, 20, 22))) if (!level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.STONE)) open++;
                if (!placed || open < 60) bad.append(shape).append('=').append(open).append(' ');
                String leak = com.minceraft.worldgen.Pools.leakIn(level, net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(o.offset(-30, -36, -30), o.offset(30, 26, 30)));
                if (leak != null) bad.append(shape).append(" leaks at ").append(leak).append(' ');
                fillBox(level, o.offset(-30, -36, -30), o.offset(30, 26, 30), air);
            }
        } finally {
            com.minceraft.worldgen.Gen.ignoreSurface = false;
        }
        check(h, bad.isEmpty(), "bad shapes: " + bad);
        h.succeed();
    }

    @GameTest
    public void buriedOreIsThinnedAndExposedOreRaisedAFifth(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos o = new BlockPos(4_200_000, 40, 0);
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        fillBox(level, o, o.offset(15, 15, 15), stone);
        // a cave through the middle
        fillBox(level, o.offset(1, 6, 1), o.offset(14, 9, 14), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        var iron = net.minecraft.world.level.block.Blocks.IRON_ORE.defaultBlockState();
        int buried = 0;
        for (int x = 2; x < 14; x += 2) for (int z = 2; z < 14; z += 2) { level.setBlock(o.offset(x, 2, z), iron, 2); buried++; }
        int exposed = 0;
        for (int x = 2; x < 14; x++) for (int z = 2; z < 14; z += 3) { level.setBlock(o.offset(x, 5, z), iron, 2); exposed++; } // cave floor
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(o, o.offset(15, 15, 15));
        int[] r = com.minceraft.worldgen.CavePass.redistributeOres(level, net.minecraft.util.RandomSource.create(7), box, (x, z) -> Integer.MAX_VALUE);
        check(h, r[0] > buried * 0.3 && r[0] < buried * 0.9, "removed " + r[0] + " of " + buried);
        check(h, r[1] >= exposed * 0.15 && r[1] <= exposed * 0.25, "added " + r[1] + " to " + exposed + " exposed (want ~20%)");
        fillBox(level, o, o.offset(15, 15, 15), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    @GameTest
    public void crystalZoneDecoratesCave(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos o = new BlockPos(4_400_000, -30, 0);
        fillBox(level, o, o.offset(15, 10, 15), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        fillBox(level, o.offset(2, 2, 2), o.offset(13, 8, 13), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(o, o.offset(15, 10, 15));
        int n = com.minceraft.worldgen.CavePass.decorateZones(level, net.minecraft.util.RandomSource.create(3), box, (x, z) -> Integer.MAX_VALUE,
                com.minceraft.worldgen.CavePass.Zone.CRYSTAL_CAVERNS);
        int crystal = 0;
        for (BlockPos p : BlockPos.betweenClosed(o, o.offset(15, 10, 15))) {
            var s = level.getBlockState(p);
            if (s.is(net.minecraft.world.level.block.Blocks.CALCITE) || s.is(net.minecraft.world.level.block.Blocks.AMETHYST_BLOCK)) crystal++;
        }
        check(h, n > 20 && crystal > 20, "changed " + n + ", crystal blocks " + crystal);
        fillBox(level, o, o.offset(15, 10, 15), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    @GameTest
    public void caveFeatureJsonDecodes(GameTestHelper h) {
        var reg = h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE);
        for (String s : com.minceraft.worldgen.WorldGen.SHAPES)
            check(h, reg.get(net.minecraft.resources.Identifier.fromNamespaceAndPath("minceraft", s)).isPresent(), "missing placed feature " + s);
        check(h, reg.get(net.minecraft.resources.Identifier.fromNamespaceAndPath("minceraft", "cave_pass")).isPresent(), "missing cave_pass");
        h.succeed();
    }

    @GameTest(maxTicks = 120)
    public void boonPillarCommandRaisesStandingPillar(GameTestHelper h) {
        var level = h.getLevel();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) level.setBlockAndUpdate(h.absolutePos(new BlockPos(x, 0, z)), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        ServerPlayer p = player(h, "pillarop");
        p.teleportTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 1, 4.5)).x, h.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 1, 4.5)).y, h.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 1, 4.5)).z);
        check(h, com.minceraft.boon.Boons.spawnPillarNear(p), "no pillar raised");
        var base = com.minceraft.boon.BoonPillar.position(p.getUUID());
        check(h, base != null && base.distSqr(p.blockPosition()) <= 25, "pillar not adjacent: " + base);
        h.runAfterDelay(50, () -> {
            check(h, com.minceraft.boon.BoonPillar.has(p.getUUID()), "pillar vanished");
            var parts = level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(base).inflate(3),
                    e -> e.entityTags().contains(com.minceraft.boon.BoonPillar.ORB_TAG) && !e.isRemoved());
            check(h, parts.size() == 3, "orbs: " + parts.size());
            // the column and three arms are drawn with the pillar's own models, whose files ship with the mod
            var models = level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(base).inflate(3), e -> !e.isRemoved())
                    .stream().map(e -> e.getItemStack().get(net.minecraft.core.component.DataComponents.ITEM_MODEL)).filter(java.util.Objects::nonNull)
                    .map(id -> id.getPath()).toList();
            check(h, models.stream().filter("boon_pillar"::equals).count() == 1 && models.stream().filter("boon_pillar_arm"::equals).count() == 3, "pillar models: " + models);
            for (String f : new String[] {"items/boon_pillar.json", "items/boon_pillar_arm.json", "models/display/boon_pillar.json",
                    "models/display/boon_pillar_arm.json", "textures/block/boon_pillar_runes.png", "textures/block/boon_pillar_brass.png"})
                check(h, MinceraftGameTests.class.getResource("/assets/minceraft/" + f) != null, "missing asset " + f);
            com.minceraft.boon.BoonPillar.remove(p.getUUID());
            com.minceraft.boon.Boons.clearPlayer(p, com.minceraft.boon.Boons.state(p));
            cleanup(h);
            h.succeed();
        });
    }

    /** Every item has an item definition whose model and textures exist; every block has a blockstate. */
    @GameTest
    public void everyAssetIsPresent(GameTestHelper h) {
        StringBuilder missing = new StringBuilder();
        java.util.function.Predicate<String> has = path -> getClass().getResource("/assets/minceraft/" + path) != null;
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals("minceraft")) continue;
            if (!has.test("items/" + id.getPath() + ".json")) { missing.append("items/").append(id.getPath()).append(' '); continue; }
            try (var in = getClass().getResourceAsStream("/assets/minceraft/items/" + id.getPath() + ".json")) {
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).toString();
                var m = java.util.regex.Pattern.compile("\"minceraft:([a-z0-9_/]+)\"").matcher(json);
                while (m.find()) {
                    String model = m.group(1);
                    if (!has.test("models/" + model + ".json")) { missing.append("models/").append(model).append(' '); continue; }
                    try (var min = getClass().getResourceAsStream("/assets/minceraft/models/" + model + ".json")) {
                        var mj = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(min)).toString();
                        var t = java.util.regex.Pattern.compile("\"minceraft:((?:item|block)/[a-z0-9_/]+)\"").matcher(mj);
                        while (t.find()) if (!has.test("textures/" + t.group(1) + ".png") && !has.test("models/" + t.group(1) + ".json")) missing.append("textures/").append(t.group(1)).append(' ');
                    }
                }
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }
        for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
            if (id.getNamespace().equals("minceraft") && !has.test("blockstates/" + id.getPath() + ".json")) missing.append("blockstates/").append(id.getPath()).append(' ');
        }
        check(h, missing.isEmpty(), "missing assets: " + missing);
        h.succeed();
    }

    @GameTest
    public void shrineMenuSocketsAcceptOnlyTheirItems(GameTestHelper h) {
        ServerPlayer p = player(h, "shrinekeeper");
        var shrine = new com.minceraft.shrine.ShrineBlockEntity(h.absolutePos(new BlockPos(1, 1, 1)), com.minceraft.registry.ModBlocks.SHRINE.defaultBlockState());
        var menu = new com.minceraft.shrine.ShrineMenu(5, p.getInventory(), shrine, shrine.data());
        p.getInventory().add(new ItemStack(com.minceraft.registry.ModItems.DEEP_SHARD, 20));
        int invSlot = -1;
        for (int i = com.minceraft.shrine.ShrineBlockEntity.SIZE; i < menu.slots.size(); i++) if (menu.getSlot(i).getItem().is(com.minceraft.registry.ModItems.DEEP_SHARD)) invSlot = i;
        menu.quickMoveStack(p, invSlot);
        check(h, shrine.shards() == 16, "shift-click filled " + shrine.shards() + " sockets");
        check(h, !menu.getSlot(com.minceraft.shrine.ShrineBlockEntity.MODIFIER_SLOT).mayPlace(new ItemStack(com.minceraft.registry.ModItems.DEEP_SHARD)), "shard fits the catalyst socket");
        check(h, menu.getSlot(com.minceraft.shrine.ShrineBlockEntity.MODIFIER_SLOT).mayPlace(new ItemStack(net.minecraft.world.item.Items.GLOWSTONE_DUST)), "glowstone refused");
        check(h, shrine.data().get(com.minceraft.shrine.ShrineBlockEntity.DATA_STATE) == com.minceraft.shrine.ShrineBlockEntity.STATE_WAITING, "state not waiting");
        cleanup(h);
        h.succeed();
    }

    @GameTest
    public void elderArenaGrowsThePenthouse(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(1, 30, 1));
        var room = new net.minecraft.world.level.levelgen.structure.BoundingBox(base.getX(), base.getY(), base.getZ(), base.getX() + 13, base.getY() + 4, base.getZ() + 13);
        BlockPos oldFloor = new BlockPos(room.minX() + 6, room.minY() - 1, room.minZ() + 6);
        level.setBlockAndUpdate(oldFloor, Blocks.STONE.defaultBlockState());
        var hall = com.minceraft.boss.ElderArena.hall(room, Integer.MAX_VALUE);
        com.minceraft.boss.ElderArena.build(level, room, Integer.MAX_VALUE);
        check(h, hall.getXSpan() >= room.getXSpan() + 10 && hall.getYSpan() > room.getYSpan(), "hall not bigger: " + hall);
        check(h, com.minceraft.boss.ElderArena.hall(room, room.maxY() + 2).maxY() == room.maxY() + 2, "hall ignores the sea cap");
        check(h, level.getBlockState(new BlockPos(hall.minX() + 1, hall.maxY(), hall.minZ() + 1)).is(Blocks.WATER), "hall corner not water");
        check(h, level.getBlockState(new BlockPos(room.minX() + 6, room.minY() + 2, room.minZ() + 6)).is(Blocks.WATER), "old room not flooded");
        check(h, level.getBlockState(oldFloor).is(Blocks.STONE), "penthouse floor replaced");
        var wall = level.getBlockState(new BlockPos(hall.minX() - 1, hall.minY() + 1, hall.minZ() + 5));
        check(h, wall.is(Blocks.PRISMARINE_BRICKS) || wall.is(Blocks.DARK_PRISMARINE) || wall.is(Blocks.SEA_LANTERN), "no wall: " + wall);
        check(h, !level.getBlockState(new BlockPos(hall.minX(), hall.maxY() + 1, hall.minZ())).isAir(), "no ceiling");
        check(h, !level.getBlockState(new BlockPos(hall.minX(), hall.minY() - 1, hall.minZ())).isAir(), "no new floor");
        for (BlockPos p : BlockPos.betweenClosed(hall.minX() - 1, hall.minY() - 1, hall.minZ() - 1, hall.maxX() + 1, hall.maxY() + 1, hall.maxZ() + 1))
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        h.succeed();
    }

    @GameTest
    public void wardenSlamFollowsTheGround(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(floor.above(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(floor.above(2), Blocks.STONE.defaultBlockState()); // a step 3 up
        double from = floor.getY() - 0.0;
        int y = com.minceraft.boss.WardenBoss.slamGround(level, floor.getX() + 0.5, floor.getZ() + 0.5, from);
        check(h, y == floor.getY() + 3, "wave doesn't climb the step: " + y + " vs " + (floor.getY() + 3));
        level.setBlockAndUpdate(floor.above(2), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());
        y = com.minceraft.boss.WardenBoss.slamGround(level, floor.getX() + 0.5, floor.getZ() + 0.5, floor.getY() + 2);
        check(h, y == floor.getY() + 1, "wave doesn't drop into a dip: " + y + " floor " + floor.getY());
        h.succeed();
    }

    @GameTest(maxTicks = 120)
    public void statueBuildsStoneFigureHoldingHeart(GameTestHelper h) {
        var level = h.getLevel();
        var heart = h.absolutePos(new BlockPos(4, 5, 4));
        com.minceraft.statue.StatueBuilder.build(level, heart, net.minecraft.core.Direction.NORTH);
        check(h, level.getBlockState(heart).is(com.minceraft.registry.ModBlocks.STATUE), "no heart block");
        // Base centre: HEART_FORWARD behind (south of) the heart and HEART_UP below.
        var origin = heart.south(com.minceraft.statue.StatueBuilder.HEART_FORWARD).below(com.minceraft.statue.StatueBuilder.HEART_UP);
        int half = com.minceraft.statue.StatueBuilder.BASE_HALF, top = com.minceraft.statue.StatueBuilder.HEIGHT;
        check(h, level.getBlockState(origin.offset(half, 0, half)).is(net.minecraft.world.level.block.Blocks.CHISELED_STONE_BRICKS), "no base corner");
        check(h, level.getBlockState(origin.above(top - 3)).is(net.minecraft.world.level.block.Blocks.SMOOTH_SANDSTONE), "no conical cap");
        check(h, level.getBlockState(origin.above(14).north(2)).is(net.minecraft.world.level.block.Blocks.CUT_SANDSTONE), "no beard");
        check(h, level.getBlockState(heart.below()).is(net.minecraft.world.level.block.Blocks.CUT_SANDSTONE_SLAB), "no palms under heart");
        check(h, level.getBlockState(heart.east()).is(net.minecraft.world.level.block.Blocks.SMOOTH_SANDSTONE_SLAB)
                && level.getBlockState(heart.west()).is(net.minecraft.world.level.block.Blocks.SMOOTH_SANDSTONE_SLAB), "no fingers beside heart");
        check(h, com.minceraft.statue.StatueBuilder.isPartOfStatue(level, origin.above(5)), "robe not part of statue");
        check(h, com.minceraft.statue.StatueBuilder.isPartOfStatue(level, origin.above(top - 1)), "cap not part of statue");
        int solid = 0;
        StringBuilder front = new StringBuilder();
        for (int y = top; y >= 0; y--) {
            front.append('\n');
            for (int x = -half; x <= half; x++) {
                char c = ' ';
                for (int z = -half - 1; z <= half + 1 && c == ' '; z++) { // looking from the north, nearest block wins
                    var st = level.getBlockState(origin.offset(x, y, z));
                    if (!st.isAir()) c = st.is(com.minceraft.registry.ModBlocks.STATUE) ? 'H' : st.getBlock().getName().getString().charAt(0);
                }
                front.append(c);
            }
        }
        for (var p : BlockPos.betweenClosed(origin.offset(-half, 0, -half), origin.offset(half, top, half))) if (!level.getBlockState(p).isAir()) solid++;
        check(h, solid >= 250 && solid <= 700, "statue size " + solid + front);
        if (Boolean.getBoolean("minceraft.dumpStatue")) // for tools/preview: one line per block
            for (var p : BlockPos.betweenClosed(origin.offset(-half - 1, 0, -half - 1), origin.offset(half + 1, top, half + 1))) {
                var st = level.getBlockState(p);
                if (!st.isAir()) System.out.println("STATUEBLOCK " + (p.getX() - origin.getX()) + " " + (p.getY() - origin.getY()) + " " + (p.getZ() - origin.getZ()) + " " + st);
            }
        h.runAfterDelay(40, () -> {
            var hearts = level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(heart).inflate(1),
                    d -> d.entityTags().contains(com.minceraft.statue.StatueBuilder.HEART_TAG));
            check(h, hearts.size() == 1, "floating hearts: " + hearts.size());
            check(h, hearts.get(0).getItemStack().is(com.minceraft.registry.ModItems.HEART_TOKEN), "heart shows wrong item");
            level.setBlockAndUpdate(heart, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            check(h, hearts.get(0).isRemoved(), "heart display left behind");
            for (var p : BlockPos.betweenClosed(origin.offset(-half - 1, 0, -half - 1), origin.offset(half + 1, top, half + 1)))
                level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            h.succeed();
        });
    }

    @GameTest
    public void statueScreenMakesGiftsAndListsNearbyPlayers(GameTestHelper h) {
        var level = h.getLevel();
        var heart = h.absolutePos(new BlockPos(1, 3, 1));
        level.setBlockAndUpdate(heart, com.minceraft.registry.ModBlocks.STATUE.defaultBlockState());
        ServerPlayer p = player(h, "pilgrim");
        ServerPlayer friend = player(h, "friend");
        var rec = com.minceraft.data.MinceraftState.get(level.getServer()).player(p);
        rec.activeDaysSinceGift = 1000;
        com.minceraft.statue.StatueMenu.open(p, heart);
        check(h, p.containerMenu instanceof com.minceraft.statue.StatueMenu, "statue screen not open: " + p.containerMenu);
        var menu = (com.minceraft.statue.StatueMenu) p.containerMenu;
        check(h, menu.opening().nearby().size() == 1 && menu.opening().nearby().get(0).name().equals("friend"), "nearby: " + menu.opening().nearby());
        check(h, menu.giftReady() && menu.hearts() == rec.maxHearts, "live data not synced");
        menu.clickMenuButton(p, com.minceraft.statue.StatueMenu.GIFT);
        boolean token = false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) token |= p.getInventory().getItem(i).is(com.minceraft.registry.ModItems.HEART_TOKEN);
        check(h, token, "no heart gift made");
        check(h, !menu.giftReady(), "gift still ready after making it");
        check(h, !menu.clickMenuButton(p, com.minceraft.statue.StatueMenu.GIVE_ONE + 5), "giving to a missing row accepted");
        menu.clickMenuButton(p, com.minceraft.statue.StatueMenu.AGES);
        check(h, p.containerMenu instanceof com.minceraft.age.AgeMenu, "ages screen not open: " + p.containerMenu);
        var ages = (com.minceraft.age.AgeMenu) p.containerMenu;
        check(h, ages.opening().rows().size() == Math.min(com.minceraft.age.AgeMenu.MAX_ROWS, com.minceraft.age.AgeManager.requirements().size()), "age rows " + ages.opening().rows().size());
        check(h, !ages.clickMenuButton(p, com.minceraft.age.AgeMenu.GIVE + 9), "giving to a missing requirement accepted");
        ages.clickMenuButton(p, com.minceraft.age.AgeMenu.BACK);
        check(h, p.containerMenu instanceof com.minceraft.statue.StatueMenu, "back didn't return to the statue");
        p.closeContainer();
        level.setBlockAndUpdate(heart, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        cleanup(h);
        h.succeed();
    }

    @GameTest(maxTicks = 120)
    public void heartOfferFloatsOverGiverAndTransfersOnAccept(GameTestHelper h) {
        var level = h.getLevel();
        var heart = h.absolutePos(new BlockPos(4, 5, 4));
        com.minceraft.statue.StatueBuilder.build(level, heart, net.minecraft.core.Direction.NORTH);
        ServerPlayer giver = player(h, "giver");
        ServerPlayer taker = player(h, "taker");
        var spot = heart.below(4).north();
        giver.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() - 1.5);
        taker.teleportTo(spot.getX() + 2.5, spot.getY(), spot.getZ() - 1.5);
        HeartManager.setHearts(level.getServer(), giver.getUUID(), 10);
        HeartManager.setHearts(level.getServer(), taker.getUUID(), 5);
        com.minceraft.hearts.HeartTransfers.offer(giver, taker, 1);
        var offers = level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, giver.getBoundingBox().inflate(3),
                d -> d.entityTags().contains(com.minceraft.hearts.HeartTransfers.OFFER_TAG));
        check(h, offers.size() == 1, "offered hearts: " + offers.size());
        check(h, offers.get(0).getY() > giver.getY() + 1.8
                && Math.abs(offers.get(0).getX() - giver.getX()) < 0.01, "heart not floating over the giver");
        check(h, hearts(giver) == 10 && hearts(taker) == 5, "hearts moved before accepting");
        com.minceraft.hearts.HeartTransfers.accept(taker);
        check(h, hearts(giver) == 9 && hearts(taker) == 6, "after accept " + hearts(giver) + "/" + hearts(taker));
        check(h, offers.get(0).isRemoved(), "offered heart left floating");
        // A second offer that's turned down just fades.
        com.minceraft.hearts.HeartTransfers.offer(giver, taker, 1);
        com.minceraft.hearts.HeartTransfers.deny(taker);
        check(h, hearts(giver) == 9 && hearts(taker) == 6, "deny moved hearts");
        check(h, level.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, giver.getBoundingBox().inflate(3),
                d -> d.entityTags().contains(com.minceraft.hearts.HeartTransfers.OFFER_TAG) && !d.isRemoved()).isEmpty(), "denied heart still floating");
        level.setBlockAndUpdate(heart, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        var origin = heart.south(2).below(4);
        for (var p : BlockPos.betweenClosed(origin.offset(-2, 0, -2), origin.offset(2, 8, 2)))
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        h.succeed();
    }

    @GameTest
    public void featuresSendNoChat(GameTestHelper h) {
        // Show, don't tell: the old chat helpers are gone, so nothing can quietly fall back to text.
        for (String m : new String[]{"info", "good", "bad"}) {
            for (var method : com.minceraft.util.Msg.class.getDeclaredMethods())
                check(h, !method.getName().equals(m), "Msg." + m + " is back");
        }
        h.succeed();
    }

    @GameTest(maxTicks = 40)
    public void settleClearsFloatingDebrisOnly(GameTestHelper h) {
        var level = h.getLevel();
        var B = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.CAVE_AIR.defaultBlockState();
        BlockPos o = h.absolutePos(new BlockPos(1, 1, 1));
        // A hollow 11x9x11 stone box.
        for (var p : BlockPos.betweenClosed(o, o.offset(10, 8, 10))) {
            boolean shell = p.getX() == o.getX() || p.getX() == o.getX() + 10 || p.getY() == o.getY() || p.getY() == o.getY() + 8
                    || p.getZ() == o.getZ() || p.getZ() == o.getZ() + 10;
            level.setBlock(p, shell ? B : air, 2);
        }
        BlockPos floater = o.offset(3, 4, 3), mushroom = o.offset(6, 3, 6), wallBlock = o.offset(1, 4, 5), root = o.offset(5, 7, 2), wet = o.offset(8, 3, 8);
        level.setBlock(floater, B, 2);
        level.setBlock(floater.above(), net.minecraft.world.level.block.Blocks.ANDESITE.defaultBlockState(), 2);
        level.setBlock(mushroom, net.minecraft.world.level.block.Blocks.BROWN_MUSHROOM_BLOCK.defaultBlockState(), 2);
        level.setBlock(wallBlock, net.minecraft.world.level.block.Blocks.ROOTED_DIRT.defaultBlockState(), 2);
        level.setBlock(root, net.minecraft.world.level.block.Blocks.MANGROVE_ROOTS.defaultBlockState(), 2);
        level.setBlock(root.below(), net.minecraft.world.level.block.Blocks.MANGROVE_ROOTS.defaultBlockState(), 2);
        level.setBlock(wet, B, 2);
        level.setBlock(wet.below(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        var settle = new com.minceraft.worldgen.Settle(level, new net.minecraft.world.level.levelgen.structure.BoundingBox(
                o.getX() - 2, o.getY() - 2, o.getZ() - 2, o.getX() + 12, o.getY() + 10, o.getZ() + 12));
        for (var p : BlockPos.betweenClosed(o.offset(1, 1, 1), o.offset(9, 7, 9))) settle.check(p);
        check(h, level.getBlockState(floater).isAir() && level.getBlockState(floater.above()).isAir(), "floating rock left behind");
        check(h, level.getBlockState(mushroom).isAir(), "floating mushroom block left behind");
        check(h, level.getBlockState(wallBlock).is(net.minecraft.world.level.block.Blocks.ROOTED_DIRT), "wall decoration removed");
        check(h, level.getBlockState(root.below()).is(net.minecraft.world.level.block.Blocks.MANGROVE_ROOTS), "hanging roots removed");
        check(h, level.getBlockState(wet).is(net.minecraft.world.level.block.Blocks.STONE), "block touching water removed");
        check(h, settle.removed() == 3, "removed " + settle.removed());
        for (var p : BlockPos.betweenClosed(o, o.offset(10, 8, 10))) level.setBlock(p, air, 2);
        h.succeed();
    }

    @GameTest(maxTicks = 200)
    public void greatCavernSpansChunksSeamlessly(GameTestHelper h) {
        var level = h.getLevel();
        com.minceraft.worldgen.Gen.ignoreSurface = true;
        try {
            var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            BlockPos c = new BlockPos(4_600_032, 20, 32);
            var room = new com.minceraft.worldgen.GreatCavern.Room(c.getX(), c.getY(), c.getZ(), 26, 12, 24);
            fillBox(level, c.offset(-40, -18, -40), c.offset(40, 18, 40), stone);
            int total = 0;
            for (int cx = -3; cx <= 2; cx++) for (int cz = -3; cz <= 2; cz++)
                total += com.minceraft.worldgen.GreatCavern.carve(level, net.minecraft.util.RandomSource.create(cx * 31 + cz), c.offset(cx * 16, 0, cz * 16), room);
            check(h, total > 20000, "great cavern too small: " + total);
            // walk across the middle: open nearly the whole way, no chunk-edge seams
            // walk the inner span (walls may pull in up to 30%): open nearly all the way, pillars aside
            int open = 0;
            for (int x = -16; x <= 16; x++) if (level.getBlockState(c.offset(x, 0, 0)).isAir()) open++;
            StringBuilder line = new StringBuilder();
            for (int x = -30; x <= 30; x++) line.append(level.getBlockState(c.offset(x, 0, 0)).isAir() ? '.' : '#');
            StringBuilder line2 = new StringBuilder();
            for (int x = -30; x <= 30; x++) line2.append(level.getBlockState(c.offset(x, 0, 7)).isAir() ? '.' : '#');
            check(h, open >= 26, "middle line mostly rock: " + open + "/33 " + line + " | " + line2);
            fillBox(level, c.offset(-40, -18, -40), c.offset(40, 18, 40), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        } finally {
            com.minceraft.worldgen.Gen.ignoreSurface = false;
        }
        h.succeed();
    }

    @GameTest(maxTicks = 200)
    public void caveLinkJoinsSeparateCaves(GameTestHelper h) {
        var level = h.getLevel();
        com.minceraft.worldgen.Gen.ignoreSurface = true;
        try {
            var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            BlockPos o = new BlockPos(4_800_008, 20, 8);
            while (!com.minceraft.worldgen.Links.allowed(level.getSeed(), o, o.east(20))) o = o.offset(112, 0, 0);
            fillBox(level, o.offset(-24, -12, -24), o.offset(24, 12, 24), stone);
            fillBox(level, o.offset(-3, -2, -3), o.offset(3, 2, 3), air);          // cave A around the origin
            fillBox(level, o.offset(18, -2, -3), o.offset(23, 2, 3), air);         // cave B 20 blocks east
            boolean linked = false;
            for (int seed = 0; seed < 8 && !linked; seed++) linked = new com.minceraft.worldgen.CaveLink().place(level, level.getChunkSource().getGenerator(), net.minecraft.util.RandomSource.create(seed), o);
            check(h, linked, "no link dug");
            // a path of air now runs from A to B
            java.util.Set<Long> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>(java.util.List.of(o));
            seen.add(o.asLong());
            boolean reached = false;
            while (!q.isEmpty() && seen.size() < 20000) {
                BlockPos p = q.poll();
                if (p.getX() >= o.getX() + 18) { reached = true; break; }
                for (var d : net.minecraft.core.Direction.values()) {
                    BlockPos n = p.relative(d);
                    if (Math.abs(n.getX() - o.getX()) > 24 || Math.abs(n.getZ() - o.getZ()) > 24 || Math.abs(n.getY() - o.getY()) > 12) continue;
                    if (level.getBlockState(n).isAir() && seen.add(n.asLong())) q.add(n);
                }
            }
            check(h, reached, "caves still separate");
            fillBox(level, o.offset(-24, -12, -24), o.offset(24, 12, 24), air);
        } finally {
            com.minceraft.worldgen.Gen.ignoreSurface = false;
        }
        h.succeed();
    }

    @GameTest
    public void carvingNeverBreachesWater(GameTestHelper h) {
        var level = h.getLevel();
        com.minceraft.worldgen.Gen.ignoreSurface = true;
        try {
            var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            BlockPos o = new BlockPos(5_000_008, 20, 8);
            fillBox(level, o.offset(-10, -6, -10), o.offset(10, 6, 10), stone);
            fillBox(level, o.offset(-6, -2, -2), o.offset(-3, -1, 2), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState()); // a pool to the west
            var g = new com.minceraft.worldgen.Gen(level, net.minecraft.util.RandomSource.create(1), o);
            g.warp = 0;
            g.ellipsoid(o.getX() + 0.5, o.getY() - 1, o.getZ() + 0.5, 6, 3, 6); // overlaps the pool's east wall
            String leak = com.minceraft.worldgen.Pools.leakIn(level, net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(o.offset(-10, -6, -10), o.offset(10, 6, 10)));
            check(h, leak == null, "carving opened the pool: " + leak);
            fillBox(level, o.offset(-10, -6, -10), o.offset(10, 6, 10), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        } finally {
            com.minceraft.worldgen.Gen.ignoreSurface = false;
        }
        h.succeed();
    }
}
