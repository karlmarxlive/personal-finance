package com.nsfr.mybalance.io

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.BudgetAlertEntity
import com.nsfr.mybalance.data.BudgetEntity
import com.nsfr.mybalance.data.CarryoverMode
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.data.FinanceSnapshot
import com.nsfr.mybalance.data.ReminderEntity
import com.nsfr.mybalance.data.ReminderFrequency
import com.nsfr.mybalance.data.ReminderType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

object BackupService {
    const val FORMAT_VERSION = 1
    private val magic = "MYBALANCE1".toByteArray(StandardCharsets.US_ASCII)
    private const val saltSize = 16
    private const val ivSize = 12
    private const val iterations = 210_000
    private const val keyBits = 256

    fun encrypt(snapshot: FinanceSnapshot, password: CharArray): ByteArray {
        require(password.isNotEmpty()) { "Пароль не может быть пустым" }
        val salt = ByteArray(saltSize).also(SecureRandom()::nextBytes)
        val iv = ByteArray(ivSize).also(SecureRandom()::nextBytes)
        val key = deriveKey(password, salt)
        val plain = snapshot.toJson().toString().toByteArray(StandardCharsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(magic)
            magic + salt + iv + cipher.doFinal(plain)
        } finally {
            plain.fill(0)
            password.fill('\u0000')
        }
    }

    fun decrypt(bytes: ByteArray, password: CharArray): FinanceSnapshot {
        require(password.isNotEmpty()) { "Пароль не может быть пустым" }
        return try {
            if (bytes.size <= magic.size + saltSize + ivSize) throw BackupException("Файл резервной копии повреждён")
            if (!bytes.copyOfRange(0, magic.size).contentEquals(magic)) {
                throw BackupException("Формат резервной копии не поддерживается")
            }
            val saltStart = magic.size
            val ivStart = saltStart + saltSize
            val encryptedStart = ivStart + ivSize
            val salt = bytes.copyOfRange(saltStart, ivStart)
            val iv = bytes.copyOfRange(ivStart, encryptedStart)
            val encrypted = bytes.copyOfRange(encryptedStart, bytes.size)
            val key = deriveKey(password, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(magic)
            val plain = cipher.doFinal(encrypted)
            try {
                JSONObject(String(plain, StandardCharsets.UTF_8)).toSnapshot()
            } finally {
                plain.fill(0)
            }
        } catch (error: AEADBadTagException) {
            throw BackupException("Неверный пароль или повреждённый файл", error)
        } catch (error: GeneralSecurityException) {
            throw BackupException("Не удалось расшифровать резервную копию", error)
        } catch (error: JSONException) {
            throw BackupException("Резервная копия содержит повреждённые данные", error)
        } finally {
            password.fill('\u0000')
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, keyBits)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES").also { bytes.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }

    private fun FinanceSnapshot.toJson(): JSONObject = JSONObject().apply {
        put("version", FORMAT_VERSION)
        put("exported_at", System.currentTimeMillis())
        put("accounts", JSONArray().also { array -> accounts.forEach { array.put(it.toJson()) } })
        put("categories", JSONArray().also { array -> categories.forEach { array.put(it.toJson()) } })
        put("transactions", JSONArray().also { array -> transactions.forEach { array.put(it.toJson()) } })
        put("budgets", JSONArray().also { array -> budgets.forEach { array.put(it.toJson()) } })
        put("alerts", JSONArray().also { array -> alerts.forEach { array.put(it.toJson()) } })
        put("reminders", JSONArray().also { array -> reminders.forEach { array.put(it.toJson()) } })
        put("settings", JSONObject().put("tile_prompted", tilePrompted))
    }

    private fun JSONObject.toSnapshot(): FinanceSnapshot {
        val version = getInt("version")
        if (version != FORMAT_VERSION) throw BackupException("Версия резервной копии $version не поддерживается")
        return FinanceSnapshot(
            accounts = getJSONArray("accounts").mapObjects { it.toAccount() },
            categories = getJSONArray("categories").mapObjects { it.toCategory() },
            transactions = getJSONArray("transactions").mapObjects { it.toTransaction() },
            budgets = getJSONArray("budgets").mapObjects { it.toBudget() },
            alerts = getJSONArray("alerts").mapObjects { it.toAlert() },
            reminders = getJSONArray("reminders").mapObjects { it.toReminder() },
            tilePrompted = optJSONObject("settings")?.optBoolean("tile_prompted", false) ?: false,
        )
    }

    private fun AccountEntity.toJson() = JSONObject()
        .put("id", id).put("name", name).put("type", type.name).put("icon", iconKey)
        .put("initial", initialBalanceMinor).put("primary", isPrimary).put("archived", isArchived)

    private fun CategoryEntity.toJson() = JSONObject()
        .put("id", id).put("name", name).put("type", type.name).put("icon", iconKey)
        .put("color", colorArgb).put("preset", isPreset).put("archived", isArchived)

    private fun TransactionEntity.toJson() = JSONObject()
        .put("id", id).put("type", type.name).put("amount", amountMinor).put("source", sourceAccountId)
        .putNullable("target", targetAccountId).putNullable("category", categoryId).put("occurred", occurredAt)
        .put("note", note).put("created", createdAt).put("updated", updatedAt)

    private fun BudgetEntity.toJson() = JSONObject()
        .put("category", categoryId).put("limit", monthlyLimitMinor).put("carry", carryoverMode.name)
        .put("created_month", createdMonth)

    private fun BudgetAlertEntity.toJson() = JSONObject()
        .put("category", categoryId).put("month", month).put("threshold", threshold).put("triggered", triggeredAt)

    private fun ReminderEntity.toJson() = JSONObject()
        .put("id", id).put("title", title).put("type", type.name).put("amount", amountMinor)
        .put("account", accountId).put("category", categoryId).put("frequency", frequency.name)
        .put("hour", hour).put("minute", minute).putNullable("day_week", dayOfWeek)
        .putNullable("day_month", dayOfMonth).put("enabled", enabled)

    private fun JSONObject.toAccount() = AccountEntity(
        id = getLong("id"), name = getString("name"), type = AccountType.valueOf(getString("type")),
        iconKey = getString("icon"), initialBalanceMinor = getLong("initial"),
        isPrimary = getBoolean("primary"), isArchived = getBoolean("archived"),
    )

    private fun JSONObject.toCategory() = CategoryEntity(
        id = getLong("id"), name = getString("name"), type = CategoryType.valueOf(getString("type")),
        iconKey = getString("icon"), colorArgb = getLong("color"), isPreset = getBoolean("preset"),
        isArchived = getBoolean("archived"),
    )

    private fun JSONObject.toTransaction() = TransactionEntity(
        id = getLong("id"), type = TransactionType.valueOf(getString("type")), amountMinor = getLong("amount"),
        sourceAccountId = getLong("source"), targetAccountId = nullableLong("target"),
        categoryId = nullableLong("category"), occurredAt = getLong("occurred"), note = getString("note"),
        createdAt = getLong("created"), updatedAt = getLong("updated"),
    )

    private fun JSONObject.toBudget() = BudgetEntity(
        categoryId = getLong("category"), monthlyLimitMinor = getLong("limit"),
        carryoverMode = CarryoverMode.valueOf(getString("carry")), createdMonth = getString("created_month"),
    )

    private fun JSONObject.toAlert() = BudgetAlertEntity(
        categoryId = getLong("category"), month = getString("month"), threshold = getInt("threshold"),
        triggeredAt = getLong("triggered"),
    )

    private fun JSONObject.toReminder() = ReminderEntity(
        id = getLong("id"), title = getString("title"), type = ReminderType.valueOf(getString("type")),
        amountMinor = getLong("amount"), accountId = getLong("account"), categoryId = getLong("category"),
        frequency = ReminderFrequency.valueOf(getString("frequency")), hour = getInt("hour"),
        minute = getInt("minute"), dayOfWeek = nullableInt("day_week"), dayOfMonth = nullableInt("day_month"),
        enabled = getBoolean("enabled"),
    )

    private fun JSONObject.putNullable(name: String, value: Any?): JSONObject = put(name, value ?: JSONObject.NULL)
    private fun JSONObject.nullableLong(name: String): Long? = if (isNull(name)) null else getLong(name)
    private fun JSONObject.nullableInt(name: String): Int? = if (isNull(name)) null else getInt(name)
    private inline fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> =
        List(length()) { index -> transform(getJSONObject(index)) }
}
