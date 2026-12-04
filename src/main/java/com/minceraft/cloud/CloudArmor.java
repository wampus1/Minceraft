package com.minceraft.cloud;

import com.minceraft.Minceraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;

import java.util.Map;

public final class CloudArmor {
    public static final ResourceKey<EquipmentAsset> ASSET = ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "cloud"));
    /** Light boots (like leather), repaired with cloud blocks. */
    public static final ArmorMaterial MATERIAL = new ArmorMaterial(9,
            Map.of(ArmorType.BOOTS, 1, ArmorType.LEGGINGS, 2, ArmorType.CHESTPLATE, 3, ArmorType.HELMET, 1, ArmorType.BODY, 3),
            12, SoundEvents.ARMOR_EQUIP_LEATHER, 0f, 0f,
            TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "repairs_cloud_armor")), ASSET);

    private CloudArmor() {}
}
