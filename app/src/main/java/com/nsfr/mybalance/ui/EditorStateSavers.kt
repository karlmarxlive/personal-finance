package com.nsfr.mybalance.ui

import androidx.compose.runtime.saveable.listSaver
import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType

// Store the editor's original snapshot as well as its visibility. A restored sheet
// must not briefly become a new operation while database flows are loading.
internal val EditingAccountSaver = listSaver<AccountEntity?, Any>(
    save = { a -> if (a == null) emptyList() else listOf(a.id, a.name, a.type.name, a.iconKey, a.initialBalanceMinor, a.isPrimary, a.isArchived) },
    restore = { a -> if (a.isEmpty()) null else AccountEntity(a[0] as Long, a[1] as String, AccountType.valueOf(a[2] as String), a[3] as String, a[4] as Long, a[5] as Boolean, a[6] as Boolean) },
)
internal val EditingTransactionSaver = listSaver<TransactionEntity?, Any>(
    save = { t -> if (t == null) emptyList() else listOf(t.id, t.type.name, t.amountMinor, t.sourceAccountId, t.targetAccountId ?: 0L, t.categoryId ?: 0L, t.occurredAt, t.note, t.createdAt, t.updatedAt) },
    restore = { t -> if (t.isEmpty()) null else TransactionEntity(t[0] as Long, TransactionType.valueOf(t[1] as String), t[2] as Long, t[3] as Long, (t[4] as Long).takeIf { it != 0L }, (t[5] as Long).takeIf { it != 0L }, t[6] as Long, t[7] as String, t[8] as Long, t[9] as Long) },
)
internal val TransactionPrefillSaver = listSaver<TransactionPrefill?, Any>(
    save = { p -> if (p == null) emptyList() else listOf(p.type.name, p.amountMinor, p.accountId, p.categoryId) },
    restore = { p -> if (p.isEmpty()) null else TransactionPrefill(TransactionType.valueOf(p[0] as String), p[1] as Long, p[2] as Long, p[3] as Long) },
)
