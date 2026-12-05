package ro.denis.scanner.data.seed

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Provides the debug-only fake document seeder. */
@Module
@InstallIn(SingletonComponent::class)
abstract class DebugSeedModule {
    @Binds
    @Singleton
    abstract fun bindDebugSeeder(impl: DebugDocumentSeederImpl): DebugSeeder
}
