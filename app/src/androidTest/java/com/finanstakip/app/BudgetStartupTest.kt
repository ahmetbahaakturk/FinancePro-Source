package com.finanstakip.app

import android.content.ContextWrapper
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.BudgetLoadState
import com.finanstakip.app.core.FinanceDatabase
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.ui.theme.FinanceProTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BudgetStartupTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun unreadableBudgetStaysBehindRetryUntilAnExistingRecordCanBeRead() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(target.cacheDir, "budget-startup-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated = object : ContextWrapper(target) {
            override fun getDatabasePath(name: String): File = File(folder, name)
        }
        val database = FinanceDatabase(isolated)
        try {
            database.writableDatabase.execSQL(
                "INSERT INTO records(type, id, data) VALUES ('name', 'saved', ?)", arrayOf("{"),
            )
            val repository = FinanceRepository(isolated, database)
            runBlocking { withTimeout(5_000) { repository.loadState.first { it == BudgetLoadState.FAILED } } }
            compose.setContent {
                FinanceProTheme {
                    BudgetStartup(repository) { Text("Opened budget") }
                }
            }
            compose.onNodeWithText(target.getString(R.string.startup_read_failed)).assertIsDisplayed()
            compose.onNodeWithText("Opened budget").assertDoesNotExist()
            // Repair only this test database, keeping the record to distinguish recovery from a reset.
            database.writableDatabase.execSQL(
                "UPDATE records SET data = ? WHERE id = 'saved'",
                arrayOf("""{"name":"Example","category":"category_other"}"""),
            )
            compose.onNodeWithText(target.getString(R.string.startup_retry)).performClick()
            compose.waitUntil(5_000) { repository.loadState.value == BudgetLoadState.READY }
            compose.onNodeWithText("Opened budget").assertIsDisplayed()
            assertEquals("Example", repository.state.value.names.single().name)
        } finally {
            database.close()
            folder.deleteRecursively()
        }
    }
}
