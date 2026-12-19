package com.shuuchuu.app.domain.oslogic

import com.shuuchuu.app.domain.model.ShuuchuuMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keputusan integrasi OS M3: overlay per mode × whitelist/blacklist
 * (TC-PM), counter notifikasi (TC-PV-01), gate bypass (BR-14),
 * DND restore (BR-05), dan pemulihan boot (BR-10).
 */
class OsDecisionsTest {

    private val own = "com.shuuchuu.app"
    private val whitelist = setOf("com.android.dialer", "com.android.deskclock", "com.android.systemui")
    private val launchers = setOf("com.android.launcher3")
    private val rules = mapOf(
        "com.social.app" to AppRuleFlags(blockedInFocus = true, notifMuted = true),
        "com.chat.app" to AppRuleFlags(notifMuted = true),
        "com.bank.app" to AppRuleFlags(
            blockedInFocus = true,
            notifMuted = true,
            alwaysAllowed = true,
        ),
    )

    private fun overlay(
        mode: ShuuchuuMode,
        pkg: String?,
        callActive: Boolean = false,
        awaitingDecision: Boolean = false,
        dynamicIslandEnabled: Boolean = true,
        rewardGateWaiting: Boolean = false,
        ownActivityForeground: Boolean = pkg == own,
        promotedLiveUpdateActive: Boolean = false,
    ) = OverlayPolicy.decide(
        mode = mode,
        foregroundPackage = pkg,
        ownPackage = own,
        absoluteWhitelist = whitelist,
        launcherPackages = launchers,
        rules = rules,
        callActive = callActive,
        rewardGateWaiting = rewardGateWaiting,
        awaitingDecision = awaitingDecision,
        dynamicIslandEnabled = dynamicIslandEnabled,
        ownActivityForeground = ownActivityForeground,
        promotedLiveUpdateActive = promotedLiveUpdateActive,
    )

    @Test
    fun `TC-PM standby dan reward tidak pernah overlay`() {
        assertEquals(OverlayDecision.HIDE, overlay(ShuuchuuMode.STANDBY, "com.social.app"))
        assertEquals(OverlayDecision.SHOW_ISLAND_PILL, overlay(ShuuchuuMode.REWARD, "com.social.app"))
    }

    @Test
    fun `live updates aktif menyembunyikan pill tapi expanded tetap tampil`() {
        assertEquals(
            OverlayDecision.HIDE,
            overlay(
                ShuuchuuMode.FOCUS, "com.chat.app",
                promotedLiveUpdateActive = true,
            ),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_EXPANDED,
            overlay(
                ShuuchuuMode.FOCUS, "com.chat.app",
                awaitingDecision = true,
                promotedLiveUpdateActive = true,
            ),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_PILL,
            overlay(
                ShuuchuuMode.FOCUS, "com.chat.app",
                promotedLiveUpdateActive = false,
            ),
        )
    }

    @Test
    fun `TC-PM focus mengintersep hanya app terlarang`() {
        assertEquals(
            OverlayDecision.SHOW_FOCUS_INTERCEPT,
            overlay(ShuuchuuMode.FOCUS, "com.social.app"),
        )
        assertEquals(OverlayDecision.SHOW_ISLAND_PILL, overlay(ShuuchuuMode.FOCUS, "com.chat.app"))
        assertEquals(OverlayDecision.SHOW_ISLAND_PILL, overlay(ShuuchuuMode.FOCUS, "com.android.launcher3"))
        assertEquals(OverlayDecision.HIDE, overlay(ShuuchuuMode.FOCUS, "com.bank.app"))
    }

    @Test
    fun `TC-PM mode kunci menutup semua kecuali pengecualian mutlak`() {
        for (mode in listOf(
            ShuuchuuMode.OFFLINE_REST,
            ShuuchuuMode.COOLDOWN,
            ShuuchuuMode.PREPARE_SLEEP,
        )) {
            assertEquals(OverlayDecision.SHOW_LOCK, overlay(mode, "com.social.app"))
            assertEquals(OverlayDecision.SHOW_LOCK, overlay(mode, "com.android.launcher3"))
            assertEquals(OverlayDecision.HIDE, overlay(mode, "com.android.dialer"))
            assertEquals(OverlayDecision.HIDE, overlay(mode, "com.android.deskclock"))
            assertEquals(OverlayDecision.HIDE, overlay(mode, own))
            assertEquals(OverlayDecision.HIDE, overlay(mode, "com.bank.app"))
        }
    }

    @Test
    fun `BR-13 BR-18 panggilan aktif selalu menyingkirkan overlay`() {
        assertEquals(
            OverlayDecision.HIDE,
            overlay(ShuuchuuMode.OFFLINE_REST, "com.social.app", callActive = true),
        )
        assertEquals(
            OverlayDecision.HIDE,
            overlay(ShuuchuuMode.FOCUS, "com.social.app", callActive = true),
        )
    }

    @Test
    fun `degradasi tanpa usage access - kunci tetap tampil focus tidak`() {
        assertEquals(OverlayDecision.SHOW_LOCK, overlay(ShuuchuuMode.OFFLINE_REST, null))
        assertEquals(OverlayDecision.SHOW_ISLAND_PILL, overlay(ShuuchuuMode.FOCUS, null))
    }

    @Test
    fun `island tampil saat minimize walau detektor stale atau null`() {
        // Bug POCO 1.0.4: usage detector bisa stale menunjuk Shuuchuu
        // atau null setelah minimize; activity sendiri yang menentukan.
        assertEquals(
            OverlayDecision.SHOW_ISLAND_PILL,
            overlay(
                ShuuchuuMode.FOCUS, own,
                ownActivityForeground = false,
            ),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_PILL,
            overlay(
                ShuuchuuMode.FOCUS, null,
                ownActivityForeground = false,
            ),
        )
        assertEquals(
            OverlayDecision.HIDE,
            overlay(
                ShuuchuuMode.FOCUS, "com.chat.app",
                ownActivityForeground = true,
            ),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_EXPANDED,
            overlay(
                ShuuchuuMode.REWARD, own,
                awaitingDecision = true,
                ownActivityForeground = false,
            ),
        )
    }

    @Test
    fun `banner confirm tampil di fase non-kunci di atas app lain`() {
        assertEquals(
            OverlayDecision.SHOW_ISLAND_EXPANDED,
            overlay(ShuuchuuMode.FOCUS, "com.chat.app", awaitingDecision = true),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_EXPANDED,
            overlay(ShuuchuuMode.REWARD, "com.social.app", awaitingDecision = true),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_EXPANDED,
            overlay(ShuuchuuMode.REWARD, null, awaitingDecision = true),
        )
    }

    @Test
    fun `banner tidak dobel dengan kunci dan tidak menutupi panggilan`() {
        assertEquals(
            OverlayDecision.SHOW_LOCK,
            overlay(ShuuchuuMode.COOLDOWN, "com.social.app", awaitingDecision = true),
        )
        assertEquals(
            OverlayDecision.HIDE,
            overlay(ShuuchuuMode.REWARD, own, awaitingDecision = true),
        )
        assertEquals(
            OverlayDecision.HIDE,
            overlay(ShuuchuuMode.REWARD, "com.android.dialer", awaitingDecision = true),
        )
        assertEquals(
            OverlayDecision.HIDE,
            overlay(
                ShuuchuuMode.REWARD, "com.social.app",
                callActive = true, awaitingDecision = true,
            ),
        )
        // Gerbang Reward: Wellbeing/Pengaturan bebas agar Focus bisa dimatikan.
        assertEquals(
            OverlayDecision.HIDE,
            overlay(
                ShuuchuuMode.OFFLINE_REST, "com.android.settings",
                awaitingDecision = true, rewardGateWaiting = true,
            ),
        )
    }

    @Test
    fun `island pill bisa dimatikan tapi expanded confirm tetap tampil`() {
        assertEquals(
            OverlayDecision.HIDE,
            overlay(ShuuchuuMode.REWARD, "com.social.app", dynamicIslandEnabled = false),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_EXPANDED,
            overlay(
                ShuuchuuMode.REWARD, "com.social.app",
                awaitingDecision = true, dynamicIslandEnabled = false,
            ),
        )
        assertEquals(
            OverlayDecision.HIDE,
            overlay(ShuuchuuMode.FOCUS, own),
        )
        assertEquals(
            OverlayDecision.SHOW_LOCK,
            overlay(ShuuchuuMode.OFFLINE_REST, "com.social.app"),
        )
    }

    private fun notif(
        mode: ShuuchuuMode,
        pkg: String,
        ongoing: Boolean = false,
        category: String? = null,
    ) = NotificationPolicy.decide(
        mode = mode,
        packageName = pkg,
        ownPackage = own,
        absoluteWhitelist = whitelist,
        isOngoing = ongoing,
        category = category,
        rules = rules,
    )

    @Test
    fun `TC-PV standby reward dan pengecualian tidak ditahan`() {
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.STANDBY, "com.social.app"),
        )
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.REWARD, "com.social.app"),
        )
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.OFFLINE_REST, own),
        )
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.OFFLINE_REST, "com.android.dialer"),
        )
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.OFFLINE_REST, "com.bank.app"),
        )
    }

    @Test
    fun `TC-PV kategori panggilan alarm dan ongoing tidak ditahan`() {
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.OFFLINE_REST, "com.social.app", category = "call"),
        )
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.PREPARE_SLEEP, "com.social.app", category = "alarm"),
        )
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.OFFLINE_REST, "com.social.app", ongoing = true),
        )
    }

    @Test
    fun `TC-PV focus hanya muted mode kunci semua non pengecualian`() {
        assertEquals(
            NotificationDecision.CANCEL_AND_COUNT,
            notif(ShuuchuuMode.FOCUS, "com.chat.app"),
        )
        assertEquals(
            NotificationDecision.IGNORE,
            notif(ShuuchuuMode.FOCUS, "com.other.app"),
        )
        assertEquals(
            NotificationDecision.CANCEL_AND_COUNT,
            notif(ShuuchuuMode.OFFLINE_REST, "com.other.app"),
        )
        assertEquals(
            NotificationDecision.CANCEL_AND_COUNT,
            notif(ShuuchuuMode.COOLDOWN, "com.other.app"),
        )
        assertEquals(
            NotificationDecision.CANCEL_AND_COUNT,
            notif(ShuuchuuMode.PREPARE_SLEEP, "com.other.app"),
        )
    }

    @Test
    fun `gerbang keras Focus dan DND sebelum mulai`() {
        fun gate(
            focus: Boolean = false,
            api: Int = 34,
            available: Boolean = true,
            suspended: Boolean = false,
            dnd: Boolean = false,
            dndAccess: Boolean = false,
        ) = StartGatePolicy.decide(focus, api, available, suspended, dnd, dndAccess)

        // Toggle mati semua: boleh mulai.
        assertTrue(gate().canStart)
        // Focus aktif di OS: boleh mulai.
        assertTrue(gate(focus = true, suspended = true).canStart)
        // Focus belum ON: terblokir, tanpa jalur bypass.
        assertEquals(
            listOf(StartGateBlocker.FOCUS_NOT_ACTIVE),
            gate(focus = true).blockers,
        )
        // Perangkat tanpa Focus Mode / API lama: jujur tidak didukung.
        assertEquals(
            listOf(StartGateBlocker.FOCUS_UNSUPPORTED),
            gate(focus = true, available = false, suspended = true).blockers,
        )
        assertEquals(
            listOf(StartGateBlocker.FOCUS_UNSUPPORTED),
            gate(focus = true, api = 27, suspended = true).blockers,
        )
        // DND tanpa akses: terblokir; dengan akses: siap (app menyalakan).
        assertEquals(
            listOf(StartGateBlocker.DND_ACCESS_MISSING),
            gate(dnd = true).blockers,
        )
        assertTrue(gate(dnd = true, dndAccess = true).canStart)
        // Keduanya belum siap: urutan Focus dulu, lalu DND.
        assertEquals(
            listOf(
                StartGateBlocker.FOCUS_NOT_ACTIVE,
                StartGateBlocker.DND_ACCESS_MISSING,
            ),
            gate(focus = true, dnd = true).blockers,
        )
        // Focus sudah ON, DND belum: tinggal DND.
        assertEquals(
            listOf(StartGateBlocker.DND_ACCESS_MISSING),
            gate(focus = true, suspended = true, dnd = true).blockers,
        )
    }

    @Test
    fun `BR-05 DND disimpan sebelum kunci dan dipulihkan persis`() {
        assertEquals(
            DndAction.APPLY_LOCK_FILTER,
            DndPolicy.decide(true, true, ShuuchuuMode.OFFLINE_REST, DndPolicy.NO_SAVED_FILTER),
        )
        // Sudah tersimpan: jangan timpa filter asli user.
        assertEquals(
            DndAction.NONE,
            DndPolicy.decide(true, true, ShuuchuuMode.OFFLINE_REST, savedFilter = 1),
        )
        assertEquals(
            DndAction.RESTORE_SAVED_FILTER,
            DndPolicy.decide(true, true, ShuuchuuMode.REWARD, savedFilter = 1),
        )
        assertEquals(
            DndAction.RESTORE_SAVED_FILTER,
            DndPolicy.decide(false, true, ShuuchuuMode.STANDBY, savedFilter = 2),
        )
        // Tanpa akses kebijakan: tidak mengubah apa pun.
        assertEquals(
            DndAction.NONE,
            DndPolicy.decide(true, false, ShuuchuuMode.OFFLINE_REST, DndPolicy.NO_SAVED_FILTER),
        )
        // Gerbang keras 2026-12-18: DND menyala sejak FOCUS dimulai.
        assertEquals(
            DndAction.APPLY_LOCK_FILTER,
            DndPolicy.decide(true, true, ShuuchuuMode.FOCUS, DndPolicy.NO_SAVED_FILTER),
        )
    }

    @Test
    fun `BR-10 keputusan pemulihan boot`() {
        assertEquals(
            BootRecoveryDecision.NO_SESSION,
            BootRecoveryPolicy.decide(ShuuchuuMode.STANDBY, 1_000L, 500L),
        )
        assertEquals(
            BootRecoveryDecision.RESUME_SESSION,
            BootRecoveryPolicy.decide(ShuuchuuMode.OFFLINE_REST, 1_000L, 500L),
        )
        assertEquals(
            BootRecoveryDecision.CLOSE_EXPIRED_SESSION,
            BootRecoveryPolicy.decide(ShuuchuuMode.OFFLINE_REST, 1_000L, 1_000L),
        )
        assertEquals(
            BootRecoveryDecision.CLOSE_EXPIRED_SESSION,
            BootRecoveryPolicy.decide(ShuuchuuMode.PREPARE_SLEEP, 1_000L, 9_999L),
        )
    }

    @Test
    fun `BR-12 status izin inti dan degradasi`() {
        val empty = PermissionStatus()
        assertFalse(empty.coreComplete)
        assertEquals(3, empty.missingCore.size)

        val core = PermissionStatus(
            granted = mapOf(
                PermissionKind.USAGE_ACCESS to true,
                PermissionKind.OVERLAY to true,
                PermissionKind.NOTIFICATION_ACCESS to true,
            ),
        )
        assertTrue(core.coreComplete)
        assertTrue(core.missingCore.isEmpty())
        assertFalse(core.isGranted(PermissionKind.DND_ACCESS))
    }

    @Test
    fun `hint Restricted Setting hanya usage dan notifikasi`() {
        // Temuan uji perangkat 2026-12-18: sideload membuat toggle
        // dua izin ini abu-abu "Controlled by Restricted Setting".
        assertTrue(PermissionKind.USAGE_ACCESS.needsRestrictedSettingsHint)
        assertTrue(
            PermissionKind.NOTIFICATION_ACCESS.needsRestrictedSettingsHint,
        )
        PermissionKind.entries
            .filter {
                it != PermissionKind.USAGE_ACCESS &&
                    it != PermissionKind.NOTIFICATION_ACCESS
            }
            .forEach { kind ->
                assertFalse(
                    "$kind tidak kena Restricted Setting",
                    kind.needsRestrictedSettingsHint,
                )
            }
    }

    @Test
    fun `stabilizer osilasi pill hide tidak flicker`() {
        // Bug 1.0.5: detektor bolak-balik membuat pill muncul-hilang.
        val stabilizer = OverlayStabilizer()
        val sequence = listOf(
            OverlayDecision.SHOW_ISLAND_PILL,
            OverlayDecision.HIDE,
            OverlayDecision.SHOW_ISLAND_PILL,
            OverlayDecision.HIDE,
            OverlayDecision.HIDE,
            OverlayDecision.SHOW_ISLAND_PILL,
            OverlayDecision.HIDE,
            OverlayDecision.HIDE,
            OverlayDecision.HIDE,
            OverlayDecision.SHOW_ISLAND_PILL,
        )
        val outputs = sequence.map { stabilizer.next(it) }
        assertTrue(outputs.all { it == OverlayDecision.SHOW_ISLAND_PILL })
    }

    @Test
    fun `stabilizer hide stabil empat tick baru melepas pill`() {
        val stabilizer = OverlayStabilizer()
        assertEquals(
            OverlayDecision.SHOW_ISLAND_PILL,
            stabilizer.next(OverlayDecision.SHOW_ISLAND_PILL),
        )
        repeat(3) {
            assertEquals(
                OverlayDecision.SHOW_ISLAND_PILL,
                stabilizer.next(OverlayDecision.HIDE),
            )
        }
        assertEquals(
            OverlayDecision.HIDE,
            stabilizer.next(OverlayDecision.HIDE),
        )
    }

    @Test
    fun `stabilizer panggilan hide seketika dan expanded seketika`() {
        val stabilizer = OverlayStabilizer()
        stabilizer.next(OverlayDecision.SHOW_ISLAND_PILL)
        assertEquals(
            OverlayDecision.HIDE,
            stabilizer.next(OverlayDecision.HIDE, immediateHide = true),
        )
        assertEquals(
            OverlayDecision.SHOW_ISLAND_EXPANDED,
            stabilizer.next(OverlayDecision.SHOW_ISLAND_EXPANDED),
        )
    }
}
