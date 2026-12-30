package io.github.wzc666.esimkeeper.ui

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.wzc666.esimkeeper.AppContainer
import io.github.wzc666.esimkeeper.platform.PlatformUi

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer not provided")
}

val LocalPlatformUi = staticCompositionLocalOf<PlatformUi> {
    error("PlatformUi not provided")
}
