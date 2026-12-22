package com.finanstakip.app

import android.view.View
import android.widget.DatePicker
import android.widget.TimePicker
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.finanstakip.app.forms.rememberFormDatePicker
import com.finanstakip.app.forms.rememberFormTimePicker
import org.hamcrest.Matcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class NativeFormPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun pendingDayIsCommittedOnlyAfterConfirmingRestoredCalendar() {
        val start = LocalDate.of(2026, 11, 2)
        var confirmed: LocalDate? = null
        val restore = StateRestorationTester(compose)
        restore.setContent {
            val open = rememberFormDatePicker(start, start, start.plusDays(20)) { confirmed = it }
            Button(open) { Text("Calendar") }
        }
        compose.onNodeWithText("Calendar").performClick()
        changeWidget(DatePicker::class.java) { it.updateDate(2026, 10, 13) }
        restore.emulateSavedInstanceStateRestore()
        assertNull(confirmed)
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        compose.runOnIdle { assertEquals(start.withDayOfMonth(13), confirmed) }
    }

    @Test
    fun pendingTimeSurvivesRecreationAndCancellationDropsIt() {
        val start = LocalTime.of(18, 10)
        var confirmed: LocalTime? = null
        val restore = StateRestorationTester(compose)
        restore.setContent {
            val open = rememberFormTimePicker(start) { confirmed = it }
            Button(open) { Text("Clock") }
        }
        compose.onNodeWithText("Clock").performClick()
        changeWidget(TimePicker::class.java) { it.hour = 20; it.minute = 45 }
        restore.emulateSavedInstanceStateRestore()
        changeWidget(TimePicker::class.java) {
            assertEquals(20, it.hour)
            assertEquals(45, it.minute)
        }
        onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click())
        compose.runOnIdle { assertNull(confirmed) }
        compose.onNodeWithText("Clock").performClick()
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        compose.runOnIdle { assertEquals(start, confirmed) }
    }

    private fun <T : View> changeWidget(type: Class<T>, action: (T) -> Unit) {
        val matcher = isAssignableFrom(type)
        onView(matcher).inRoot(isDialog()).perform(object : ViewAction {
            override fun getConstraints(): Matcher<View> = matcher
            override fun getDescription() = "Interact with the platform ${type.simpleName}"
            override fun perform(controller: UiController, view: View) = action(type.cast(view)!!)
        })
    }
}
