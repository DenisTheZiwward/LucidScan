package ro.denis.scanner.data.seed

import javax.inject.Inject
import javax.inject.Singleton

/** No-op seeder for release builds. */
@Singleton
class ReleaseNoOpSeederImpl @Inject constructor() : DebugSeeder {
    override suspend fun seedIfNeeded() = Unit
}
