package ro.denis.scanner.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ro.denis.scanner.data.local.dao.DocumentDao
import ro.denis.scanner.data.local.dao.PageDao
import ro.denis.scanner.data.local.entity.DocumentEntity
import ro.denis.scanner.data.local.entity.PageEntity

/** Room database storing document, page, and OCR text metadata locally. */
@Database(
    entities = [
        DocumentEntity::class,
        PageEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class ScannerDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao

    abstract fun pageDao(): PageDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN ocrText TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN croppedPath TEXT")
            }
        }
    }
}
