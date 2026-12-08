package com.betterwhips.summon;

import java.util.Objects;
import java.util.UUID;

/** Stable identity shared by a summon and all of its derived attacks, including virtual summons. */
public record SummonIdentity(UUID owner, UUID summon) {
    public SummonIdentity {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(summon, "summon");
    }
}
