package com.massvoid.massbim.domain.scanner

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Menjamin hanya satu proses pemindaian/audit yang berjalan pada satu waktu.
 */
class ScanMutex {

    private val mutex = Mutex()
    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    suspend fun <T> withScanLock(block: suspend () -> T): T? {
        if (!mutex.tryLock()) {
            return null
        }
        _isLocked.value = true
        return try {
            block()
        } finally {
            _isLocked.value = false
            mutex.unlock()
        }
    }
}
