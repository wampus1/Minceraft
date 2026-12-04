package com.minceraft.duel;

import net.minecraft.world.SimpleContainer;

import java.util.UUID;

/** A duel, from request through countdown to the fight itself. */
public final class Duel {
    public enum Phase { REQUESTED, CHALLENGER_STAKING, TARGET_STAKING, COUNTDOWN, FIGHTING }

    public final UUID challenger;
    public final UUID target;
    public final int heartWager;
    public final boolean itemWager;
    public final SimpleContainer challengerStakes = new SimpleContainer(9);
    public final SimpleContainer targetStakes = new SimpleContainer(9);
    public Phase phase;
    /** Game time the current phase started. */
    public long phaseStart;

    public Duel(UUID challenger, UUID target, int heartWager, boolean itemWager, long now) {
        this.challenger = challenger;
        this.target = target;
        this.heartWager = heartWager;
        this.itemWager = itemWager;
        this.phase = itemWager ? Phase.CHALLENGER_STAKING : Phase.REQUESTED;
        this.phaseStart = now;
    }

    public boolean involves(UUID id) { return challenger.equals(id) || target.equals(id); }

    public UUID opponentOf(UUID id) { return challenger.equals(id) ? target : challenger; }

    public void setPhase(Phase phase, long now) {
        this.phase = phase;
        this.phaseStart = now;
    }
}
