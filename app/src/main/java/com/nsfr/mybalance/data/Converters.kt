package com.nsfr.mybalance.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter fun accountType(value: String): AccountType = AccountType.valueOf(value)
    @TypeConverter fun accountType(value: AccountType): String = value.name
    @TypeConverter fun transactionType(value: String): TransactionType = TransactionType.valueOf(value)
    @TypeConverter fun transactionType(value: TransactionType): String = value.name
    @TypeConverter fun categoryType(value: String): CategoryType = CategoryType.valueOf(value)
    @TypeConverter fun categoryType(value: CategoryType): String = value.name
    @TypeConverter fun carryoverMode(value: String): CarryoverMode = CarryoverMode.valueOf(value)
    @TypeConverter fun carryoverMode(value: CarryoverMode): String = value.name
    @TypeConverter fun reminderType(value: String): ReminderType = ReminderType.valueOf(value)
    @TypeConverter fun reminderType(value: ReminderType): String = value.name
    @TypeConverter fun reminderFrequency(value: String): ReminderFrequency = ReminderFrequency.valueOf(value)
    @TypeConverter fun reminderFrequency(value: ReminderFrequency): String = value.name
}
