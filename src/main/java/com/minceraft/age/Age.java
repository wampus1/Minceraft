package com.minceraft.age;

/** The server's progression ages, in order. What each one unlocks is fixed; its costs are configurable. */
public enum Age {
    IRON, DIAMOND, REDSTONE, DIMENSIONAL, ENCHANTING, NETHERITE;

    public boolean atLeast(Age other) { return ordinal() >= other.ordinal(); }

    public Age next() { return this == NETHERITE ? NETHERITE : values()[ordinal() + 1]; }

    public boolean diamondCrafting() { return atLeast(DIAMOND); }
    public boolean redstone() { return atLeast(REDSTONE); }
    public boolean dimensions() { return atLeast(DIMENSIONAL); }
    public boolean enchanting() { return atLeast(ENCHANTING); }
    public boolean netheriteCrafting() { return atLeast(NETHERITE); }
}
