package io.github.wzc666.esimkeeper.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.util.UUID

actual fun randomUuid(): String = UUID.randomUUID().toString()

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
