package com.finanstakip.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelProvider
import com.finanstakip.app.demo.PreviewBudgetModel
import com.finanstakip.app.core.FinanceRepository

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.finanstakip.app.backup.BackupManager.resume(applicationContext)
        setContent {
            EditionAccess(this) {
                val repository = remember { FinanceRepository.get(this) }
                val preview = remember { ViewModelProvider(this)[PreviewBudgetModel::class.java] }
                FinanceApp(repository, preview)
            }
        }
    }
}
