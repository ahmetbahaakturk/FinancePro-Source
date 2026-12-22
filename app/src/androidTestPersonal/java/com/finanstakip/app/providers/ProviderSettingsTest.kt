package com.finanstakip.app.providers

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.finanstakip.app.R
import com.finanstakip.app.rehearsal.ServiceFailure
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProviderSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val sol = Choice("gpt-6.2-sol", "GPT-6.2 Sol")
    private val luna = Choice("gpt-6-luna", "GPT-6 Luna")
    private val haiku = Choice("claude-haiku-5-5", "Haiku")
    private val catalog = listOf(
        Provider(Choice("openai", "OpenAI"), listOf(sol, luna)),
        Provider(Choice("anthropic", "Anthropic"), listOf(haiku)),
    )

    private fun label(id: Int) = compose.onNodeWithText(compose.activity.getString(id))
    private fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private val input get() = compose.onNode(hasSetTextAction())

    @Test fun changingModelReusesMaskedConnectionAndKeepsOldModelOnFailure() {
        var attempts = 0
        val saved = Connection("openai", sol.id, 1)
        compose.setContent {
            ProviderSettingsSheet(load = { ProviderOptions(catalog, saved, true) },
                activate = { provider, model, key, revision ->
                    assertEquals("openai", provider)
                    assertEquals(luna.id, model)
                    assertEquals("", key)
                    assertEquals(1L, revision)
                    if (++attempts == 1) throw ServiceFailure(429)
                    Connection(provider, model, revision + 1)
                }, onClose = {})
        }
        label(R.string.ai_saved_title).assertExists()
        input.assertDoesNotExist()
        label(R.string.ai_change_model).performScrollTo().performClick()
        input.assertDoesNotExist()
        val locale = compose.activity.resources.configuration.locales[0]
        for (model in listOf(sol, luna)) {
            val price = estimatedModelPrice(model.id, locale)
            compose.onNodeWithText(compose.activity.getString(R.string.ai_price_100, price)).assertExists()
        }
        click(luna.name)
        label(R.string.ai_connect_limit).assertExists()
        compose.onNodeWithText(sol.name).assertIsSelected()
        click(luna.name)
        label(R.string.ai_connect_success).assertExists()
        compose.onNodeWithText(luna.name).assertExists()
        input.assertDoesNotExist()
    }

    @Test fun setupReturnsToSavedCardAndReopeningKeepsTheKeyHidden() {
        var saved = ProviderOptions(catalog, Connection("openai", sol.id, 0), false)
        val visible = mutableStateOf(true)
        compose.setContent {
            if (visible.value) ProviderSettingsSheet(load = { saved }, activate = { provider, model, key, revision ->
                assertEquals("anthropic", provider)
                assertEquals(haiku.id, model)
                assertEquals("synthetic", key)
                val active = Connection(provider, model, revision + 1)
                saved = saved.copy(active = active, hasKey = true)
                active
            }, onClose = { visible.value = false })
        }
        click("Anthropic")
        label(R.string.ai_connect_test).assertIsNotEnabled()
        input.performScrollTo().performTextInput("synthetic")
        label(R.string.ai_connect_test).performScrollTo().performClick()
        label(R.string.ai_connect_success).assertExists()
        input.assertDoesNotExist()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.dashboard_close)).performClick()
        compose.runOnIdle { visible.value = true }
        label(R.string.ai_saved_title).assertExists()
        compose.onNodeWithText(haiku.name).assertExists()
        input.assertDoesNotExist()
        label(R.string.ai_change_provider).performScrollTo().performClick()
        click("OpenAI")
        label(R.string.ai_connect_test).assertIsNotEnabled()
        input.assertExists()
    }
}
