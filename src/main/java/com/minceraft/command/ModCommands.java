package com.minceraft.command;

import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.duel.DuelManager;
import com.minceraft.hearts.HeartManager;
import com.minceraft.hearts.HeartTransfers;
import com.minceraft.registry.ModBlocks;
import com.minceraft.util.Msg;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class ModCommands {
    private ModCommands() {}

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, selection) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(literal("hearts")
                .executes(c -> showHearts(c.getSource(), c.getSource().getPlayerOrException()))
                .then(literal("accept").executes(c -> { HeartTransfers.accept(c.getSource().getPlayerOrException()); return 1; }))
                .then(literal("deny").executes(c -> { HeartTransfers.deny(c.getSource().getPlayerOrException()); return 1; }))
                .then(argument("player", EntityArgument.player()).executes(c -> showHearts(c.getSource(), EntityArgument.getPlayer(c, "player")))));

        d.register(literal("duel")
                .then(literal("accept").executes(c -> { DuelManager.accept(c.getSource().getPlayerOrException()); return 1; }))
                .then(literal("deny").executes(c -> { DuelManager.deny(c.getSource().getPlayerOrException()); return 1; }))
                .then(literal("forfeit").executes(c -> { DuelManager.forfeit(c.getSource().getPlayerOrException()); return 1; }))
                .then(argument("player", EntityArgument.player())
                        .executes(c -> challenge(c.getSource(), EntityArgument.getPlayer(c, "player"), 0, false))
                        .then(literal("items").executes(c -> challenge(c.getSource(), EntityArgument.getPlayer(c, "player"), 0, true)))
                        .then(argument("hearts", IntegerArgumentType.integer(0, 9))
                                .executes(c -> challenge(c.getSource(), EntityArgument.getPlayer(c, "player"), IntegerArgumentType.getInteger(c, "hearts"), false))
                                .then(literal("items").executes(c -> challenge(c.getSource(), EntityArgument.getPlayer(c, "player"), IntegerArgumentType.getInteger(c, "hearts"), true))))));

        d.register(literal("minceraft")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(literal("reload").executes(c -> {
                    ModConfig.load();
                    c.getSource().sendSuccess(() -> Msg.tr("admin.reloaded"), true);
                    return 1;
                }))
                .then(literal("statue").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    // The figure stands in front of you, facing you, holding its heart out at you.
                    Direction facing = p.getDirection().getOpposite();
                    BlockPos pos = com.minceraft.statue.StatueBuilder.heartFor(p.blockPosition().relative(p.getDirection(), com.minceraft.statue.StatueBuilder.BASE_HALF + 2), facing);
                    com.minceraft.statue.StatueBuilder.build(p.level(), pos, facing);
                    c.getSource().sendSuccess(() -> Msg.tr("admin.statue_placed", pos.toShortString()), true);
                    return 1;
                }))
                .then(literal("hearts").then(argument("player", EntityArgument.player())
                        .then(argument("amount", IntegerArgumentType.integer(1, 100)).executes(c -> {
                            ServerPlayer target = EntityArgument.getPlayer(c, "player");
                            HeartManager.setHearts(c.getSource().getServer(), target.getUUID(), IntegerArgumentType.getInteger(c, "amount"));
                            c.getSource().sendSuccess(() -> Msg.tr("admin.hearts_set", target.getDisplayName(), HeartManager.hearts(target)), true);
                            return 1;
                        }))))
                .then(literal("age")
                        .executes(c -> {
                            var age = com.minceraft.age.AgeManager.current();
                            c.getSource().sendSuccess(() -> Msg.tr("admin.age_is", com.minceraft.age.AgeManager.name(age)), false);
                            return age.ordinal();
                        })
                        .then(literal("advance").executes(c -> {
                            com.minceraft.age.AgeManager.advance(c.getSource().getServer());
                            return 1;
                        }))
                        .then(literal("set").then(argument("age", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(com.minceraft.age.Age.values()).map(a -> a.name().toLowerCase(java.util.Locale.ROOT)), b))
                                .executes(c -> {
                                    String name = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "age");
                                    com.minceraft.age.Age age;
                                    try { age = com.minceraft.age.Age.valueOf(name.toUpperCase(java.util.Locale.ROOT)); }
                                    catch (IllegalArgumentException e) { c.getSource().sendFailure(Msg.tr("admin.unknown_age", name)); return 0; }
                                    com.minceraft.age.AgeManager.setAge(c.getSource().getServer(), age);
                                    c.getSource().sendSuccess(() -> Msg.tr("admin.age_set", com.minceraft.age.AgeManager.name(age)), true);
                                    return 1;
                                }))))
                .then(literal("resetgift").then(argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer target = EntityArgument.getPlayer(c, "player");
                    MinceraftState state = MinceraftState.get(c.getSource().getServer());
                    state.player(target).activeDaysSinceGift = -1;
                    state.setDirty();
                    c.getSource().sendSuccess(() -> Msg.tr("admin.gift_reset", target.getDisplayName()), true);
                    return 1;
                })))
                .then(literal("disturbance").then(argument("player", EntityArgument.player())
                        .executes(c -> {
                            ServerPlayer target = EntityArgument.getPlayer(c, "player");
                            c.getSource().sendSuccess(() -> Msg.tr("disturbance.show", target.getDisplayName(),
                                    String.format("%.1f", com.minceraft.cave.Disturbance.get(target))), false);
                            return 1;
                        })
                        .then(argument("value", IntegerArgumentType.integer(0, 1000)).executes(c -> {
                            ServerPlayer target = EntityArgument.getPlayer(c, "player");
                            com.minceraft.cave.Disturbance.set(target, IntegerArgumentType.getInteger(c, "value"));
                            c.getSource().sendSuccess(() -> Msg.tr("disturbance.show", target.getDisplayName(),
                                    String.format("%.1f", com.minceraft.cave.Disturbance.get(target))), true);
                            return 1;
                        }))))
                .then(literal("boonpillar")
                        .executes(c -> boonPillar(c.getSource(), c.getSource().getPlayerOrException()))
                        .then(argument("player", EntityArgument.player()).executes(c -> boonPillar(c.getSource(), EntityArgument.getPlayer(c, "player")))))
                .then(literal("boons").then(argument("player", EntityArgument.player())
                        .executes(c -> showBoons(c.getSource(), EntityArgument.getPlayer(c, "player")))
                        .then(literal("clear").executes(c -> {
                            ServerPlayer target = EntityArgument.getPlayer(c, "player");
                            com.minceraft.boon.Boons.clearPlayer(target, com.minceraft.boon.Boons.state(target));
                            return showBoons(c.getSource(), target);
                        }))
                        .then(literal("give").then(argument("boon", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(com.minceraft.boon.Boon.values()).map(com.minceraft.boon.Boon::id), b))
                                .executes(c -> {
                                    ServerPlayer target = EntityArgument.getPlayer(c, "player");
                                    com.minceraft.boon.Boon boon = com.minceraft.boon.Boon.byId(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "boon"));
                                    if (boon == null) { c.getSource().sendFailure(Msg.tr("boon.unknown")); return 0; }
                                    com.minceraft.shrine.ShrineBlockEntity nearest = null;
                                    for (var s : com.minceraft.shrine.ShrineBlockEntity.loaded()) {
                                        if (s.getLevel() == target.level() && (nearest == null || s.distSqr(target) < nearest.distSqr(target))) nearest = s;
                                    }
                                    if (!com.minceraft.boon.Boons.give(target, boon, nearest)) { c.getSource().sendFailure(Msg.tr("boon.no_shrine")); return 0; }
                                    return showBoons(c.getSource(), target);
                                }))))));
    }

    private static int boonPillar(CommandSourceStack src, ServerPlayer target) {
        if (!com.minceraft.boon.Boons.spawnPillarNear(target)) { src.sendFailure(Msg.tr("boon.no_room")); return 0; }
        src.sendSuccess(() -> Msg.tr("boon.pillar_spawned", target.getDisplayName()), true);
        return 1;
    }

    private static int showBoons(CommandSourceStack src, ServerPlayer target) {
        com.minceraft.boon.BoonState st = com.minceraft.boon.Boons.state(target);
        net.minecraft.network.chat.MutableComponent list = net.minecraft.network.chat.Component.empty();
        for (com.minceraft.boon.Boon b : com.minceraft.boon.Boon.values()) {
            int lvl = st.level(b);
            if (lvl > 0) list.append(net.minecraft.network.chat.Component.translatable("boon.minceraft." + b.id())).append(" " + com.minceraft.boon.Boon.roman(lvl) + "  ");
        }
        src.sendSuccess(() -> Msg.tr("boon.show", target.getDisplayName(), st.total(), st.queued,
                com.minceraft.boon.Boons.isActive(target) ? "active" : "suspended").append("\n").append(list), false);
        return 1;
    }

    private static int challenge(CommandSourceStack src, ServerPlayer target, int hearts, boolean items) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        DuelManager.challenge(src.getPlayerOrException(), target, hearts, items);
        return 1;
    }

    private static int showHearts(CommandSourceStack src, ServerPlayer target) {
        PlayerRecord r = MinceraftState.get(src.getServer()).player(target);
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        src.sendSuccess(() -> Msg.tr("hearts.show", target.getDisplayName(), r.maxHearts, cfg.maxHearts).withStyle(ChatFormatting.RED), false);
        if (src.getPlayer() == target) {
            Component gift = r.giftReady() ? Msg.tr("hearts.show.gift_ready") : Msg.tr("hearts.show.gift_wait", r.giftDaysRemaining());
            src.sendSuccess(() -> gift.copy().withStyle(ChatFormatting.GRAY), false);
        }
        return r.maxHearts;
    }
}
