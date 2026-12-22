package yokai.core.migration

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

object Migrator {
    private var result: Deferred<Boolean>? = null
    val scope = CoroutineScope(Dispatchers.IO + Job())

    /** Migrations that go by the same version number. [old] is 0 on a new install, which only runs ones for every update. */
    class Stage(val old: Int, val new: Int, val migrations: List<Migration>, val onComplete: () -> Unit)

    /** Runs each stage once the one before it is done. */
    fun initialize(stages: List<Stage>, dryRun: Boolean = false) {
        val migrationJobFactory = MigrationJobFactory(MigrationContext(dryRun), scope)
        result = scope.async(start = CoroutineStart.UNDISPATCHED) {
            stages.map { stage ->
                MigrationStrategyFactory(migrationJobFactory, stage.onComplete)
                    .create(stage.old, stage.new)(stage.migrations)
                    .await()
            }.any { it }
        }
    }

    suspend fun await(): Boolean {
        val result = result ?: CompletableDeferred(false)
        return result.await()
    }

    fun release() {
        result = null
    }

    fun awaitAndRelease(): Boolean = runBlocking {
        await().also { release() }
    }
}
