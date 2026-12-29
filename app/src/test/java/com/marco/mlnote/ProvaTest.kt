package com.marco.mlnote

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w411dp-h891dp-xhdpi")
class ProvaTest {
    @get:Rule val rule = createEmptyComposeRule()
    private fun go(c: @Composable () -> Unit) {
        androidx.test.espresso.IdlingPolicies.setMasterPolicyTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        ActivityScenario.launch(MainActivity::class.java).onActivity { it.setContent { MaterialTheme { c() } } }
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
    }
    @Test fun nome() = go { NameDialog("a", "b", {}, {}) }
    @Test fun incolla() = go { PasteDialog("a", {}, {}) }
    @Test fun stile() = go { StyleDialog("a", NoteList(name = "b"), {}, {}) }
    @Test fun campoScorrevole() = go { AlertDialog({}, {}, text = { Column(Modifier.verticalScroll(rememberScrollState())) { OutlinedTextField("a", {}, singleLine = true) } }) }
    @Test fun campoSolo() = go { AlertDialog({}, {}, text = { OutlinedTextField("a", {}, singleLine = true) }) }
}
