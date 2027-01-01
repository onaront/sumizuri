package com.sumizuri.app.data.learning

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okio.Path

// One independent file per Sumizuri profile. Import, replacement and profile changes are atomic.
class LearningStore(private val path: String) {
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    internal suspend fun <T> access(action: suspend SQLiteConnection.() -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            BundledSQLiteDriver().open(path).use { db ->
                db.execSQL("CREATE TABLE IF NOT EXISTS renshuu_words (cache TEXT PRIMARY KEY, body TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS preferences (id INTEGER PRIMARY KEY, body TEXT NOT NULL)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS books (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT UNIQUE, revision TEXT, total INTEGER)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS entries (book INTEGER, term TEXT, reading TEXT, kind TEXT, body TEXT)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS spelling ON entries(term,book)")
                db.execSQL("CREATE INDEX IF NOT EXISTS kana ON entries(reading,book)")
                db.execSQL("CREATE INDEX IF NOT EXISTS source ON entries(book)")
                db.execSQL("BEGIN IMMEDIATE")
                if (db.prepare("PRAGMA user_version").use {
                        it.step()
                        it.getLong(0)
                    } == 0L
                ) {
                    db.execSQL("ALTER TABLE entries ADD COLUMN formatting TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE entries ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
                    db.execSQL(
                        "CREATE TABLE info (book INTEGER PRIMARY KEY, origin TEXT, categories TEXT, attribution TEXT)",
                    )
                    db.execSQL("CREATE TABLE images (book INTEGER, name TEXT, content BLOB, PRIMARY KEY(book,name))")
                    db.execSQL("PRAGMA user_version=1")
                }
                val result = db.action()
                db.execSQL("COMMIT")
                result
            }
        }
    }

    private fun SQLiteConnection.preferences() = prepare("SELECT body FROM preferences WHERE id=1").use {
        if (it.step()) json.decodeFromString<LearningSettings>(it.getText(0)) else LearningSettings()
    }

    private fun SQLiteConnection.save(settings: LearningSettings) {
        prepare("INSERT OR REPLACE INTO preferences VALUES(1,?)").use {
            it.bindText(1, json.encodeToString(settings))
            it.step()
        }
    }

    private fun SQLiteConnection.snapshot(): LearningState {
        val settings = preferences()
        val books = prepare(
            "SELECT id,title,revision,total,coalesce(origin,''),coalesce(categories,''),coalesce(attribution,'') FROM books LEFT JOIN info ON info.book=books.id ORDER BY id",
        ).use {
            buildList {
                while (it.step()) {
                    add(
                        Dictionary(
                            it.getLong(0),
                            it.getText(1),
                            it.getText(2),
                            it.getLong(3),
                            it.getText(4),
                            it.getText(5),
                            it.getText(6),
                        ),
                    )
                }
            }
        }
        fun pragma(name: String) = prepare("PRAGMA $name").use {
            it.step()
            it.getLong(0)
        }
        val page = pragma("page_size")
        return LearningState(
            settings,
            books.sortedWith(orderFor(settings.profile)),
            page * pragma("page_count"),
            page * pragma("freelist_count"),
        )
    }

    private fun orderFor(profile: LearningProfile): Comparator<Dictionary> {
        val priority = profile.order.withIndex().associate { it.value to it.index }
        return compareBy({ priority[it.id] ?: Int.MAX_VALUE }, { it.id })
    }

    suspend fun load() = access { snapshot() }

    // Deleted pages are reusable without compaction. VACUUM is explicit because it
    // needs temporary disk space and may take a while on a large collection.
    suspend fun compact() = withContext(Dispatchers.IO) {
        lock.withLock {
            BundledSQLiteDriver().open(path).use { db ->
                db.execSQL("VACUUM")
                db.snapshot()
            }
        }
    }

    suspend fun change(edit: (LearningSettings) -> LearningSettings) = access {
        val before = preferences()
        val next = edit(before)
        val active = next.profiles.mapNotNull { it.renshuu?.cache }.toSet()
        for (key in before.profiles.mapNotNull { it.renshuu?.cache }) {
            if (key.isNotEmpty() && key !in active) {
                prepare("DELETE FROM renshuu_words WHERE cache=?").use {
                    it.bindText(1, key)
                    it.step()
                }
            }
        }
        save(next)
        snapshot()
    }

    // A cancelled or partial refresh never replaces a working offline copy.
    internal suspend fun saveRenshuu(account: RenshuuAccount, words: Map<String, Int>) = access {
        val settings = preferences()
        check(settings.profile.renshuu == account)
        val key = account.cache.ifEmpty {
            kotlin.uuid.Uuid
                .random()
                .toString()
        }
        prepare("INSERT OR REPLACE INTO renshuu_words VALUES(?,?)").use {
            it.bindText(1, key)
            it.bindText(2, json.encodeToString(words))
            it.step()
        }
        save(settings.edit { it.copy(renshuu = account.copy(cache = key, count = words.size)) })
        snapshot()
    }

    // Measure storage after commit because SQLite may reclaim deleted pages at commit time.
    private suspend fun modify(action: suspend SQLiteConnection.() -> Unit): LearningState {
        access(action)
        return load()
    }

    suspend fun remove(id: Long) = modify {
        execSQL("DELETE FROM entries WHERE book=$id")
        execSQL("DELETE FROM info WHERE book=$id")
        execSQL("DELETE FROM images WHERE book=$id")
        execSQL("DELETE FROM books WHERE id=$id")
        val settings = preferences()
        save(
            settings.copy(
                profiles = settings.profiles.map { it.copy(order = it.order - id, disabled = it.disabled - id) },
            ),
        )
    }

    suspend fun image(book: Long, name: String): ByteArray? = access {
        prepare("SELECT content FROM images WHERE book=? AND name=?").use {
            it.bindLong(1, book)
            it.bindText(2, name)
            if (it.step()) it.getBlob(0) else null
        }
    }

    suspend fun importDictionary(path: Path, source: Catalog? = null, progress: (Int) -> Unit = {}) = modify {
        val archive = Yomitan(path)
        // The upstream JMdict variants share a dated title. Catalog names must remain
        // distinct across variants and stable across revisions.
        val title = source?.let { "${it.label} (English)" } ?: archive.title
        prepare(
            "INSERT INTO books(title,revision,total) VALUES(?,?,0) ON CONFLICT(title) DO UPDATE SET revision=excluded.revision",
        ).use {
            it.bindText(1, title)
            it.bindText(2, archive.revision)
            it.step()
        }
        val id = prepare("SELECT id FROM books WHERE title=?").use {
            it.bindText(1, title)
            check(it.step())
            it.getLong(0)
        }
        execSQL("DELETE FROM entries WHERE book=$id")
        execSQL("DELETE FROM info WHERE book=$id")
        execSQL("DELETE FROM images WHERE book=$id")
        var count = 0L
        val categories = mutableSetOf<String>()
        prepare("INSERT INTO images VALUES(?,?,?)").use { picture ->
            prepare("INSERT INTO entries VALUES(?,?,?,?,?,?,?)").use { insert ->
                archive.read(progress, { name, bytes ->
                    picture.bindLong(1, id)
                    picture.bindText(2, name)
                    picture.bindBlob(3, bytes)
                    picture.step()
                    picture.reset()
                }) {
                    categories.add(it.kind)
                    insert.bindLong(1, id)
                    insert.bindText(2, it.term)
                    insert.bindText(3, it.reading)
                    insert.bindText(4, it.kind)
                    insert.bindText(5, it.body)
                    insert.bindText(6, it.formatting)
                    insert.bindText(7, it.tags)
                    insert.step()
                    insert.reset()
                    count++
                }
            }
        }
        require(count > 0)
        prepare("INSERT INTO info VALUES(?,?,?,?)").use {
            it.bindLong(1, id)
            it.bindText(2, source?.file.orEmpty())
            it.bindText(3, categories.joinToString(","))
            it.bindText(4, archive.attribution)
            it.step()
        }
        progress(100)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        execSQL("UPDATE books SET total=$count WHERE id=$id")
    }

    suspend fun lookup(input: String): List<Word> = search(input, false).second

    // A press in unsegmented text supplies a run beginning at the selected character.
    // Prefer the longest matching word without changing exact, typed searches.
    suspend fun search(
        input: String,
        prefix: Boolean,
        titleId: Long? = null,
        kind: Int? = null,
        remember: Boolean = true,
    ): Pair<String, List<Word>> = access {
        val (base, books) = snapshot()
        val settings = base.forTitle(titleId, kind)
        val profile = settings.profile
        val query = input.trim()
        if (!settings.enabled || query.isEmpty() || query.length > 128) return@access query to emptyList()
        val active = books.filterNot { it.id in profile.disabled }.sortedWith(orderFor(profile))
        val metadataBooks = active.filter {
            it.categories.isEmpty() || "freq" in it.categories ||
                "pitch" in it.categories
        }
        val result = mutableListOf<Word>()
        val seen = mutableSetOf<Entry>()
        var matched = query
        val minimum = if (prefix) 1 else query.length
        for (length in query.length downTo minimum) {
            matched = query.take(length)
            for (candidate in candidates(matched, profile)) {
                if (result.size >= profile.limit) break
                for (book in active) {
                    if (result.size >= profile.limit) break
                    prepare(
                        """
                    SELECT term,reading,kind,body,formatting,tags FROM entries
                    WHERE rowid IN (
                        SELECT rowid FROM entries WHERE term=?1 AND book=?3
                        UNION SELECT rowid FROM entries WHERE reading=?2 AND book=?3
                    ) AND kind IN ('term','kanji') LIMIT ?4
                        """.trimIndent(),
                    ).use {
                        it.bindLong(3, book.id)
                        it.bindText(1, candidate)
                        it.bindText(2, candidate)
                        it.bindLong(4, profile.limit.toLong())
                        while (result.size < profile.limit && it.step()) {
                            val row = Entry(it.getText(0), it.getText(1), it.getText(2), it.getText(3))
                            if (!seen.add(row)) continue
                            val freq = mutableListOf<String>()
                            val pitch = mutableListOf<String>()
                            if (metadataBooks.isNotEmpty() && (profile.frequency || profile.pitch)) {
                                metadata(row, metadataBooks, profile, freq, pitch)
                            }
                            result.add(
                                Word(
                                    row.term, row.reading, row.body, book.title, freq, pitch,
                                    it.getText(
                                        4,
                                    ),
                                    book.id, it.getText(5),
                                ),
                            )
                        }
                    }
                }
            }
            if (result.isNotEmpty()) break
        }
        if (remember && profile.remember && result.isNotEmpty()) {
            save(
                settings
                    .edit {
                        it.copy(history = (listOf(matched) + (it.history - matched)).take(50))
                    }.copy(active = base.active, enabled = base.enabled),
            )
        }
        (if (result.isEmpty()) query else matched) to result
    }

    private fun SQLiteConnection.metadata(
        row: Entry,
        books: List<Dictionary>,
        profile: LearningProfile,
        freq: MutableList<String>,
        pitch: MutableList<String>,
    ) {
        prepare(
            "SELECT kind,body FROM entries INDEXED BY spelling WHERE term=? AND book=? AND (reading='' OR reading=?) AND kind IN ('freq','pitch') LIMIT 20",
        ).use {
            for (book in books) {
                it.bindText(1, row.term)
                it.bindLong(2, book.id)
                it.bindText(3, row.reading.ifBlank { row.term })
                while (it.step()) {
                    val label = "${book.title} · ${it.getText(1)}"
                    when (it.getText(0)) {
                        "freq" -> if (profile.frequency) freq.add(label)
                        "pitch" -> if (profile.pitch) pitch.add(label)
                    }
                }
                it.reset()
            }
        }
    }
}
