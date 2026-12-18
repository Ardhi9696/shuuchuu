package com.shuuchuu.app.domain.model

/**
 * Preset siklus: susunan durasi satu blok belajar–jeda–reward–transisi.
 *
 * Batas durasi sah (BR-06): FOCUS 10–90 mnt, OFFLINE_REST 3–15 mnt,
 * REWARD 5–20 mnt, COOLDOWN 2–5 mnt. Durasi PREPARE_SLEEP (30–90 mnt
 * sebelum jam tidur) bukan bagian preset; divalidasi terpisah lewat
 * [validatePrepareSleepMinutes].
 */
data class Preset(
    val id: Long = 0L,
    val name: String,
    val focusMin: Int,
    val restMin: Int,
    val rewardMin: Int,
    val cooldownMin: Int,
    val cyclesPerBlock: Int = 1,
    val isBuiltIn: Boolean = false,
    val sortOrder: Int = 0,
) {
    /** Total menit satu blok penuh, termasuk pengulangan siklus. */
    val totalBlockMinutes: Int
        get() = cyclesPerBlock * (focusMin + restMin) + rewardMin + cooldownMin

    /** Total menit belajar bersih satu blok. */
    val totalFocusMinutes: Int
        get() = cyclesPerBlock * focusMin

    /**
     * Daftar pelanggaran BR-06; kosong berarti sah. Pesan berbahasa
     * Indonesia siap ditampilkan inline di form kustomisasi (TC-TM-01).
     */
    fun validationErrors(): List<String> = buildList {
        if (name.isBlank()) add("Nama preset tidak boleh kosong")
        if (focusMin !in FOCUS_RANGE) {
            add("Durasi belajar harus ${FOCUS_RANGE.first}–${FOCUS_RANGE.last} menit")
        }
        if (restMin !in REST_RANGE) {
            add("Durasi istirahat No HP harus ${REST_RANGE.first}–${REST_RANGE.last} menit")
        }
        if (rewardMin !in REWARD_RANGE) {
            add("Durasi reward harus ${REWARD_RANGE.first}–${REWARD_RANGE.last} menit")
        }
        if (cooldownMin !in COOLDOWN_RANGE) {
            add("Durasi transisi harus ${COOLDOWN_RANGE.first}–${COOLDOWN_RANGE.last} menit")
        }
        if (cyclesPerBlock < 1) {
            add("Jumlah siklus per blok minimal 1")
        }
    }

    val isValid: Boolean
        get() = validationErrors().isEmpty()

    /** Lempar [IllegalArgumentException] berisi seluruh pelanggaran bila tidak sah. */
    fun requireValid(): Preset {
        val errors = validationErrors()
        require(errors.isEmpty()) { errors.joinToString(separator = "; ") }
        return this
    }

    companion object {
        val FOCUS_RANGE = 10..90
        val REST_RANGE = 3..15
        val REWARD_RANGE = 5..20
        val COOLDOWN_RANGE = 2..5
        val PREPARE_SLEEP_RANGE = 30..90

        /** Tiga preset bawaan; harus selalu sinkron dengan seed SQLDelight. */
        val BUILT_INS: List<Preset> = listOf(
            Preset(
                name = "Anti-Mager",
                focusMin = 10,
                restMin = 3,
                rewardMin = 5,
                cooldownMin = 2,
                cyclesPerBlock = 1,
                isBuiltIn = true,
                sortOrder = 1,
            ),
            Preset(
                name = "Harian",
                focusMin = 30,
                restMin = 5,
                rewardMin = 10,
                cooldownMin = 2,
                cyclesPerBlock = 1,
                isBuiltIn = true,
                sortOrder = 2,
            ),
            Preset(
                name = "Blok",
                focusMin = 30,
                restMin = 7,
                rewardMin = 15,
                cooldownMin = 3,
                cyclesPerBlock = 2,
                isBuiltIn = true,
                sortOrder = 3,
            ),
        )
    }
}

/** Validasi durasi kunci pre-sleep (BR-06): 30–90 menit sebelum jam tidur. */
fun validatePrepareSleepMinutes(minutes: Int): String? =
    if (minutes in Preset.PREPARE_SLEEP_RANGE) {
        null
    } else {
        "Durasi kunci sebelum tidur harus " +
            "${Preset.PREPARE_SLEEP_RANGE.first}–${Preset.PREPARE_SLEEP_RANGE.last} menit"
    }
