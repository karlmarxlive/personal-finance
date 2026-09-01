package com.nsfr.mybalance

import android.app.Application
import com.nsfr.mybalance.data.AppDatabase
import com.nsfr.mybalance.data.FinanceRepository
import com.nsfr.mybalance.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MyBalanceApplication : Application() {
    val database by lazy { AppDatabase.get(this) }
    val financeRepository by lazy { FinanceRepository(database) }
    val settingsRepository by lazy { SettingsRepository(this) }
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch { financeRepository.seedCategories() }
    }
}
