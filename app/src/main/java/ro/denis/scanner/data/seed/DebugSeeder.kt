package ro.denis.scanner.data.seed

/** Optional database seeder (populates sample documents only in debug builds). */
interface DebugSeeder {
    suspend fun seedIfNeeded()
}
