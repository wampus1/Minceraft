package com.minceraft.mixin;

import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.DataSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AnvilMenu.class)
public interface AnvilMenuAccessor {
    @Accessor("cost") DataSlot minceraft$cost();
    @Accessor("repairItemCountCost") void minceraft$setRepairItemCountCost(int count);
}
