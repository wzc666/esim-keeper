package io.github.wzc666.esimkeeper.platform

import androidx.compose.runtime.Composable

@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

@Composable
expect fun OnResumeEffect(onResume: () -> Unit)
