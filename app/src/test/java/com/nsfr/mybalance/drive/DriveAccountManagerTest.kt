package com.nsfr.mybalance.drive

import com.nsfr.mybalance.data.DriveSettings
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveAccountManagerTest {
    private val store = FakeAccountStore()
    private val grants = FakeGrants()
    private val lookup = FakeLookup()
    private val scheduler = FakeScheduler()
    private val manager = DriveAccountManager(store, grants, lookup, scheduler)

    private val connectedWithAuto = DriveSettings(
        autoEnabled = true,
        accountEmail = "old@example.com",
        connected = true,
        lastExportedPeriodEnd = LocalDate.of(2026, 12, 15),
        lastAttemptAt = 1_000L,
        lastError = "старая ошибка",
    )

    @Test
    fun `disconnect stops the background work before anything else`() = runTest {
        store.settings = connectedWithAuto
        grants.token = "token-1"

        manager.disconnect()

        assertEquals(listOf("cancelAll"), scheduler.calls)
    }

    @Test
    fun `disconnect clears the cached token and revokes the stored account`() = runTest {
        store.settings = connectedWithAuto
        grants.token = "token-1"

        manager.disconnect()

        assertEquals(listOf("clearToken:token-1", "revoke:old@example.com"), grants.calls)
    }

    @Test
    fun `disconnect removes the account and the export marker and turns auto export off`() = runTest {
        store.settings = connectedWithAuto

        manager.disconnect()

        val settings = store.settings
        assertNull(settings.accountEmail)
        assertFalse(settings.connected)
        assertFalse(settings.needsSignIn)
        assertNull("отметка догонки относилась к старому аккаунту", settings.lastExportedPeriodEnd)
        assertNull(settings.lastAttemptAt)
        assertNull(settings.lastError)
        assertFalse("выгружать больше некуда, автовыгрузку выключаем", settings.autoEnabled)
    }

    @Test
    fun `switch clears the old account but keeps auto export on for the next one`() = runTest {
        store.settings = connectedWithAuto
        grants.token = "token-1"

        manager.switchAccount()

        assertEquals(listOf("clearToken:token-1", "revoke:old@example.com"), grants.calls)
        assertEquals(listOf("cancelAll"), scheduler.calls)
        assertNull(store.settings.accountEmail)
        assertFalse(store.settings.connected)
        assertTrue("смена аккаунта не выключает автовыгрузку", store.settings.autoEnabled)
    }

    @Test
    fun `without a silent token only the stored account is revoked`() = runTest {
        store.settings = connectedWithAuto
        grants.token = null

        manager.switchAccount()

        assertEquals(listOf("revoke:old@example.com"), grants.calls)
    }

    @Test
    fun `when the stored email is missing the account is read from drive before revoking`() = runTest {
        store.settings = connectedWithAuto.copy(accountEmail = null)
        grants.token = "token-1"
        lookup.emails["token-1"] = "legacy@example.com"

        manager.disconnect()

        assertEquals(listOf("clearToken:token-1", "revoke:legacy@example.com"), grants.calls)
    }

    @Test
    fun `a failing revoke does not stop the cleanup of the local state`() = runTest {
        store.settings = connectedWithAuto
        grants.token = "token-1"
        grants.revokeFailure = IllegalStateException("Play services unavailable")

        manager.switchAccount()

        assertNull(store.settings.accountEmail)
        assertFalse(store.settings.connected)
        assertEquals(listOf("cancelAll"), scheduler.calls)
    }

    @Test
    fun `a failing token clear does not stop the revoke or the cleanup`() = runTest {
        store.settings = connectedWithAuto
        grants.token = "token-1"
        grants.clearFailure = IllegalStateException("clear failed")

        manager.disconnect()

        assertEquals(listOf("clearToken:token-1", "revoke:old@example.com"), grants.calls)
        assertNull(store.settings.accountEmail)
    }

    @Test
    fun `a new sign in saves the email and schedules auto export again with a catch up`() = runTest {
        store.settings = DriveSettings(autoEnabled = true)
        lookup.emails["token-2"] = "new@example.com"

        manager.onAuthorized("token-2")

        assertEquals("new@example.com", store.settings.accountEmail)
        assertTrue(store.settings.connected)
        assertEquals(listOf("setAutoEnabled:true", "runCatchUp"), scheduler.calls)
    }

    @Test
    fun `a sign in without auto export saves the account and schedules nothing`() = runTest {
        store.settings = DriveSettings(autoEnabled = false)
        lookup.emails["token-2"] = "new@example.com"

        manager.onAuthorized("token-2")

        assertTrue(store.settings.connected)
        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun `a sign in whose email cannot be read is still connected and shows no email`() = runTest {
        store.settings = DriveSettings(autoEnabled = false)
        lookup.failure = java.io.IOException("unreachable")

        manager.onAuthorized("token-2")

        assertTrue(store.settings.connected)
        assertNull(store.settings.accountEmail)
    }

    @Test
    fun `after a switch the new sign in brings the scheduled export back`() = runTest {
        store.settings = connectedWithAuto
        grants.token = "token-1"
        lookup.emails["token-2"] = "new@example.com"

        manager.switchAccount()
        scheduler.calls.clear()
        manager.onAuthorized("token-2")

        assertEquals(listOf("setAutoEnabled:true", "runCatchUp"), scheduler.calls)
        assertEquals("new@example.com", store.settings.accountEmail)
    }

    private class FakeAccountStore : DriveAccountStore {
        var settings = DriveSettings()

        override suspend fun readDriveSettings(): DriveSettings = settings

        override suspend fun saveDriveAccount(email: String?) {
            settings = settings.copy(accountEmail = email, connected = true, needsSignIn = false, lastError = null)
        }

        override suspend fun clearDriveAccount() {
            settings = settings.copy(
                accountEmail = null,
                connected = false,
                needsSignIn = false,
                lastExportedPeriodEnd = null,
                lastAttemptAt = null,
                lastPeriod = null,
                lastError = null,
            )
        }

        override suspend fun setDriveAutoEnabled(value: Boolean) {
            settings = settings.copy(autoEnabled = value)
        }
    }

    private class FakeGrants : DriveGrants {
        val calls = mutableListOf<String>()
        var token: String? = "token"
        var clearFailure: Exception? = null
        var revokeFailure: Exception? = null

        override suspend fun silentToken(): String? = token

        override suspend fun clearToken(token: String) {
            calls += "clearToken:$token"
            clearFailure?.let { throw it }
        }

        override suspend fun revokeAccess(accountEmail: String) {
            calls += "revoke:$accountEmail"
            revokeFailure?.let { throw it }
        }
    }

    private class FakeLookup : DriveAccountLookup {
        val emails = mutableMapOf<String, String?>()
        var failure: Exception? = null

        override fun fetchAccountEmail(accessToken: String): String? {
            failure?.let { throw it }
            return emails[accessToken]
        }
    }

    private class FakeScheduler : DriveAutoExportScheduler {
        val calls = mutableListOf<String>()

        override fun setAutoEnabled(enabled: Boolean) {
            calls += "setAutoEnabled:$enabled"
        }

        override fun cancelAll() {
            calls += "cancelAll"
        }

        override fun runCatchUp() {
            calls += "runCatchUp"
        }
    }
}
