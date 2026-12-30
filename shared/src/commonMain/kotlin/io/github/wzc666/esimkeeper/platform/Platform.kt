package io.github.wzc666.esimkeeper.platform

import kotlinx.coroutines.CoroutineDispatcher

expect fun randomUuid(): String

expect val ioDispatcher: CoroutineDispatcher
