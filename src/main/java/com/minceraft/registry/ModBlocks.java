package com.minceraft.registry;

import com.minceraft.Minceraft;
import com.minceraft.statue.StatueBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.function.Function;

public final class ModBlocks {
    /** Unbreakable in survival; placed by operators at spawn. */
    public static final Block STATUE = register("statue", StatueBlock::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.STONE).strength(-1.0f, 3600000.0f).sound(SoundType.STONE).noOcclusion().lightLevel(s -> 6));

    /** Fluffy block crafted from wool and phantom membrane. Lets Cloud Boots walk on air nearby. */
    public static final Block CLOUD_BLOCK = register("cloud_block", Block::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.SNOW).strength(0.4f).sound(SoundType.WOOL));
    /** Temporary step made by Cloud Boots. */
    public static final Block CLOUD_PUFF = register("cloud_puff", com.minceraft.cloud.CloudPuffBlock::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.SNOW).strength(0.1f).sound(SoundType.WOOL).noOcclusion().noLootTable().replaceable());
    public static final Block COOKING_POT = register("cooking_pot", com.minceraft.meal.CookingPotBlock::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(2.0f).sound(SoundType.LANTERN).noOcclusion().lightLevel(s -> 8));
    public static final Block MEAL = register("meal", com.minceraft.meal.MealBlock::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.STONE).strength(0.5f).sound(SoundType.STONE).noOcclusion().noLootTable());
    public static final BlockEntityType<com.minceraft.meal.MealBlockEntity> MEAL_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "meal"),
            new BlockEntityType<>(com.minceraft.meal.MealBlockEntity::new, java.util.Set.of(MEAL)));

    /** Delver's Shrine: burns Deep Shards to give boons to players in the caves below. */
    public static final Block SHRINE = register("delvers_shrine", com.minceraft.shrine.ShrineBlock::new, BlockBehaviour.Properties.of()
            .mapColor(MapColor.DEEPSLATE).strength(5.0f, 1200f).sound(SoundType.DEEPSLATE_BRICKS).requiresCorrectToolForDrops().noOcclusion()
            .lightLevel(s -> s.getValue(com.minceraft.shrine.ShrineBlock.LIT) ? 10 : 3));
    public static final BlockEntityType<com.minceraft.shrine.ShrineBlockEntity> SHRINE_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "delvers_shrine"),
            new BlockEntityType<>(com.minceraft.shrine.ShrineBlockEntity::new, java.util.Set.of(SHRINE)));

    /** Boss vault building blocks: trial-chamber blocks with wards on them (unbreakable, unmovable, blast-proof). */
    private static BlockBehaviour.Properties warded(MapColor color, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(-1.0f, 3600000.0f).sound(sound).noLootTable()
                .pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE).isValidSpawn((s, l, p, e) -> false);
    }
    private static Block warded(String name, MapColor color, SoundType sound) {
        return register(name, com.minceraft.boss.WardedBlock::new, warded(color, sound));
    }
    public static final Block VAULT_WALL = warded("vault_wall", MapColor.TERRACOTTA_GRAY, SoundType.TUFF_BRICKS);
    public static final Block VAULT_FLOOR = warded("vault_floor", MapColor.TERRACOTTA_GRAY, SoundType.POLISHED_TUFF);
    public static final Block VAULT_CHISELED_TUFF = warded("vault_chiseled_tuff", MapColor.TERRACOTTA_GRAY, SoundType.TUFF);
    public static final Block VAULT_CHISELED_TUFF_BRICKS = warded("vault_chiseled_tuff_bricks", MapColor.TERRACOTTA_GRAY, SoundType.TUFF_BRICKS);
    public static final Block VAULT_CUT_COPPER = warded("vault_cut_copper", MapColor.WARPED_NYLIUM, SoundType.COPPER);
    public static final Block VAULT_CHISELED_COPPER = warded("vault_chiseled_copper", MapColor.WARPED_NYLIUM, SoundType.COPPER);
    /** The pillars the Wither's skulls wear away (players still can't mine them). */
    public static final Block VAULT_COVER = warded("vault_cover", MapColor.TERRACOTTA_GRAY, SoundType.TUFF_BRICKS);
    public static final Block VAULT_GRATE = register("vault_grate", com.minceraft.boss.WardedBlock::new, warded(MapColor.WARPED_NYLIUM, SoundType.COPPER_GRATE)
            .noOcclusion().isViewBlocking((s, l, p, b) -> false).isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false));
    public static final Block VAULT_LAMP = register("vault_lamp", com.minceraft.boss.VaultLampBlock::new, warded(MapColor.WARPED_NYLIUM, SoundType.COPPER_BULB)
            .lightLevel(s -> s.getValue(com.minceraft.boss.VaultLampBlock.LIT) ? 15 : 0));
    public static final Block VAULT_PORTCULLIS = register("vault_portcullis", com.minceraft.boss.VaultPortcullisBlock::new, warded(MapColor.WARPED_NYLIUM, SoundType.HEAVY_CORE)
            .noOcclusion().isViewBlocking((s, l, p, b) -> false).isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false));
    /** The lock above a vault's portcullis. */
    public static final Block BOSS_VAULT_GATE = register("boss_vault_gate", com.minceraft.boss.VaultGateBlock::new, warded(MapColor.TERRACOTTA_GRAY, SoundType.VAULT)
            .lightLevel(s -> 8).noOcclusion());

    private ModBlocks() {}

    private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, name));
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
    }

    public static void init() {}
}
