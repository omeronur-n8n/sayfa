package com.omeronur.sayfa.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Kitaplıktaki bir kitap. Dosya uygulamanın kendi klasörüne kopyalanır. */
@Entity(tableName = "books", indices = [Index("key", unique = true)])
data class Book(
    @PrimaryKey val id: String,
    /** Cihazlar arası eşleştirme anahtarı: dosya boyutu + ilk 1 MB'ın özeti. */
    val key: String,
    val title: String,
    val author: String = "",
    /** epub | pdf | txt | md | html | fb2 | docx | cbz */
    val format: String,
    val path: String,
    val size: Long = 0,
    val coverPath: String? = null,
    /** Kapaktan çıkarılan ana renk (ARGB). */
    val color: Int = 0xFF6E5A8A.toInt(),
    val language: String = "",
    /** okunuyor | okunacak | bitti */
    val shelf: String = "okunacak",
    val tags: String = "",
    val series: String = "",
    val rating: Int = 0,
    val review: String = "",
    val hidden: Boolean = false,
    val favorite: Boolean = false,
    /** Konum: bölüm sırası + bölüm içi oran (EPUB/metin) ya da sayfa (PDF). */
    val chapter: Int = 0,
    val offset: Float = 0f,
    val progress: Float = 0f,
    val totalUnits: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val openedAt: Long = 0,
    val finishedAt: Long = 0,
    /** Kaynak: local | drive:<dosyaId> */
    val source: String = "local",
)

@Entity(tableName = "highlights", indices = [Index("bookId")])
data class Highlight(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapter: Int,
    val text: String,
    val note: String = "",
    /** yellow | green | blue | pink | purple */
    val color: String = "yellow",
    val tags: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "bookmarks", indices = [Index("bookId")])
data class Bookmark(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapter: Int,
    val offset: Float,
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Okuma oturumu: istatistik ve seri için. */
@Entity(tableName = "sessions", indices = [Index("day")])
data class ReadSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    /** yyyy-MM-dd */
    val day: String,
    val seconds: Int,
    val pages: Int = 0,
)

/** Kitap başına okuma ayarı profili (boşsa genel ayar). */
@Entity(tableName = "profiles")
data class ReadProfile(
    @PrimaryKey val bookId: String,
    val json: String,
)

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY CASE WHEN openedAt = 0 THEN addedAt ELSE openedAt END DESC")
    fun all(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: String): Book?

    @Query("SELECT * FROM books WHERE id = :id")
    fun observe(id: String): Flow<Book?>

    @Query("SELECT * FROM books WHERE `key` = :key LIMIT 1")
    suspend fun byKey(key: String): Book?

    @Query("SELECT * FROM books")
    suspend fun list(): List<Book>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(b: Book)

    @Update
    suspend fun update(b: Book)

    @Query("UPDATE books SET chapter = :chapter, `offset` = :offset, progress = :progress, openedAt = :at, shelf = CASE WHEN shelf = 'okunacak' THEN 'okunuyor' ELSE shelf END WHERE id = :id")
    suspend fun setPosition(id: String, chapter: Int, offset: Float, progress: Float, at: Long = System.currentTimeMillis())

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface HighlightDao {
    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapter, createdAt")
    fun forBook(bookId: String): Flow<List<Highlight>>

    @Query("SELECT * FROM highlights ORDER BY createdAt DESC")
    fun all(): Flow<List<Highlight>>

    @Query("SELECT * FROM highlights")
    suspend fun list(): List<Highlight>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(h: Highlight)

    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM highlights WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY chapter, `offset`")
    fun forBook(bookId: String): Flow<List<Bookmark>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(b: Bookmark)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(s: ReadSession)

    @Query("SELECT * FROM sessions WHERE day >= :from ORDER BY day")
    fun since(from: String): Flow<List<ReadSession>>

    @Query("SELECT * FROM sessions")
    suspend fun list(): List<ReadSession>
}

@Dao
interface ProfileDao {
    @Query("SELECT json FROM profiles WHERE bookId = :bookId")
    suspend fun get(bookId: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(p: ReadProfile)

    @Query("DELETE FROM profiles WHERE bookId = :bookId")
    suspend fun clear(bookId: String)
}

@Database(entities = [Book::class, Highlight::class, Bookmark::class, ReadSession::class, ReadProfile::class], version = 1, exportSchema = false)
abstract class SayfaDb : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun highlights(): HighlightDao
    abstract fun bookmarks(): BookmarkDao
    abstract fun sessions(): SessionDao
    abstract fun profiles(): ProfileDao

    companion object {
        @Volatile private var instance: SayfaDb? = null
        fun get(ctx: Context): SayfaDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, SayfaDb::class.java, "sayfa.db").build().also { instance = it }
        }
    }
}
