package com.xingbaogu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.xingbaogu.ui.uimaterial3.DisplayPrefs
import com.xingbaogu.ui.uimaterial3.M3AppearancePrefs
import com.xingbaogu.ui.uimaterial3.M3Root
import com.xingbaogu.income.FundIncomeSyncEvents
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject internal lateinit var incomeSyncEvents: FundIncomeSyncEvents

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        migrateLauncher(this)
        DisplayPrefs.init(this)
        // CRT 界面已归档，曾切到它的设备升级后回到 Material 3。
        getSharedPreferences("interface", MODE_PRIVATE).edit().remove("crt").apply()
        M3AppearancePrefs.init(this)
        setContent { M3Root(incomeSyncEvents = incomeSyncEvents) }
    }
}
