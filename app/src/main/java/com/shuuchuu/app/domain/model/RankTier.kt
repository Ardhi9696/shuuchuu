package com.shuuchuu.app.domain.model

/**
 * Tangga 10 rank permanen (BR-22). Ambang dalam total EXP all-time;
 * tidak ada mekanisme demotion — rank tidak pernah turun.
 */
enum class RankTier(val thresholdExp: Long, val displayName: String) {
    WARRIOR(0L, "Warrior"),
    ELITE(1_500L, "Elite"),
    MASTER(6_000L, "Master"),
    GRANDMASTER(18_000L, "Grandmaster"),
    EPIC(40_000L, "Epic"),
    LEGEND(85_000L, "Legend"),
    MYTHIC(160_000L, "Mythic"),
    MYTHICAL_HONOR(270_000L, "Mythical Honor"),
    MYTHICAL_GLORY(420_000L, "Mythical Glory"),
    MYTHICAL_IMMORTAL(650_000L, "Mythical Immortal"),
    ;

    /** Tier berikutnya, atau null bila sudah di puncak. */
    val next: RankTier?
        get() = entries.getOrNull(ordinal + 1)

    companion object {
        /** Rank tertinggi yang ambangnya sudah tercapai oleh [allTimeExp]. */
        fun forExp(allTimeExp: Long): RankTier =
            entries.lastOrNull { allTimeExp >= it.thresholdExp } ?: WARRIOR
    }
}
