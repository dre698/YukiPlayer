package com.dre698.yuki.player

import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.WindowRecomposerFactory
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import com.dre698.yuki.player.data.LowRam
import com.dre698.yuki.player.ui.YukiRoot
import com.dre698.yuki.player.ui.theme.YukiTheme

@OptIn(InternalComposeUiApi::class)
class MainActivity : ComponentActivity() {
    private val motionScale = AppMotionScale { yuki.settings.animationSpeed.flow.value }

    override fun onResume() {
        super.onResume()
        // Replacing Compose's own scale drops the system setting, so it is read here and multiplied in.
        motionScale.system = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowRecomposerPolicy.setFactory(WindowRecomposerFactory { view -> view.createLifecycleAwareWindowRecomposer(motionScale) })
        setContent {
            YukiTheme {
                YukiRoot()
            }
        }
    }
}

/** Stretches or shrinks the time of every Compose animation by the chosen speed. */
private class AppMotionScale(private val speed: () -> Int) : MotionDurationScale {
    var system = 1f
    /** 0 turns animations off: Compose then jumps straight to the end of each one. */
    override val scaleFactor: Float
        get() {
            val percent = speed().coerceIn(0, 200)
            return if (percent == 0 || LowRam.on) 0f else system * 100f / percent
        }
}
