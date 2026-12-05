package app.snapmind.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Screenshot::class, OcrResult::class, SearchDoc::class, Tag::class, ScreenshotTag::class,
        ShotCollection::class, CollectionMember::class, Note::class, NoteItem::class, NoteScreenshot::class,
        Link::class, MediaTitle::class, Watchlist::class, WatchlistEntry::class, TitleScreenshot::class,
        Suggestion::class, Reminder::class, EditProject::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun shots(): ShotDao
    abstract fun organize(): OrganizeDao
    abstract fun notes(): NoteDao
    abstract fun links(): LinkDao
    abstract fun watch(): WatchDao
    abstract fun misc(): MiscDao

    companion object {
        // Schema changes must add a Migration here. Destructive fallback is deliberately not enabled.
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "snapmind.db").build()
    }
}
