package ro.denis.scanner.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import ro.denis.scanner.data.local.dao.DocumentDao
import ro.denis.scanner.data.local.entity.DocumentEntity

/** Room database storing document metadata locally. */
@Database(
    entities = [DocumentEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class ScannerDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
}
