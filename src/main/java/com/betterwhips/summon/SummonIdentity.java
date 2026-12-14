package com.betterwhips.summon;

import java.util.Objects;
import java.util.UUID;

public record SummonIdentity(UUID owner, UUID summon) {
    public SummonIdentity {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(summon, "summon");
    }
}
