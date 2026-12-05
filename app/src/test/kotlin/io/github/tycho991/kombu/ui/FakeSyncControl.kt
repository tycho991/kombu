package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.CopyOnWriteArrayList

/** A [SyncControl] that records the calls, from any thread, and whose running state the test sets. */
class FakeSyncControl : SyncControl {
    override val running = MutableStateFlow(false)
    val calls: MutableList<String> = CopyOnWriteArrayList()

    override fun start() {
        calls += "start"
    }

    override fun afterLocalChange() {
        calls += "afterLocalChange"
    }

    override fun syncNow() {
        calls += "syncNow"
    }

    override fun syncAfterServerChange() {
        calls += "syncAfterServerChange"
    }

    override fun cancelAll() {
        calls += "cancelAll"
    }
}
