package ro.denis.scanner.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import ro.denis.scanner.data.local.dao.DocumentDao
import ro.denis.scanner.data.local.dao.PageDao
import ro.denis.scanner.data.local.entity.DocumentEntity
import ro.denis.scanner.data.local.entity.PageEntity

/** Room database storing document and page metadata locally. */
@Database(
    entities = [
        DocumentEntity::class,
        PageEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class ScannerDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao

    abstract fun pageDao(): PageDao
}
