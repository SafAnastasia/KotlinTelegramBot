package org.example.additional

import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/** Только JDBC к data.db. Класс DatabaseUserDictionary в этот файл не класть. */
class DictionaryDataSource(private val dbFilePath: String = DEFAULT_DB_FILE) {

    init {
        createTables()
    }

    fun updateDictionary(wordsFile: File): Int {
        if (!wordsFile.exists()) {
            println("Файл словаря не найден: ${wordsFile.path}")
            return 0
        }

        var inserted = 0
        connection().use { connection ->
            connection.prepareStatement(
                """
                INSERT OR IGNORE INTO words(text, translate)
                VALUES(?, ?)
                """.trimIndent()
            ).use { statement ->
                for (line in wordsFile.readLines()) {
                    if (line.isBlank()) continue
                    val parts = line.split(SEPARATOR)
                    if (parts.size < 2) continue

                    val original = SqlSafety.validateUserText("updateDictionary.original", parts[0])
                        ?: continue
                    val translate = SqlSafety.validateUserText("updateDictionary.translate", parts[1])
                        ?: continue

                    statement.setString(1, original)
                    statement.setString(2, translate)
                    inserted += statement.executeUpdate()
                }
            }
        }
        return inserted
    }

    fun ensureUser(chatId: Long, username: String? = null) {
        connection().use { connection ->
            connection.prepareStatement(
                "SELECT id FROM users WHERE chat_id = ?"
            ).use { select ->
                select.setLong(1, chatId)
                select.executeQuery().use { rs ->
                    if (rs.next()) return
                }
            }

            connection.prepareStatement(
                """
                INSERT INTO users(username, created_at, chat_id)
                VALUES(?, CURRENT_TIMESTAMP, ?)
                """.trimIndent()
            ).use { insert ->
                insert.setString(1, SqlSafety.validateUserText("ensureUser.username", username))
                insert.setLong(2, chatId)
                insert.executeUpdate()
            }
        }
    }

    fun getSize(): Int {
        connection().use { connection ->
            connection.prepareStatement("SELECT COUNT(*) FROM words").use { statement ->
                statement.executeQuery().use { rs ->
                    return if (rs.next()) rs.getInt(1) else 0
                }
            }
        }
    }

    fun getNumOfLearnedWords(chatId: Long, learningThreshold: Int): Int {
        connection().use { connection ->
            connection.prepareStatement(
                """
                SELECT COUNT(*)
                FROM words w
                LEFT JOIN user_answers ua
                    ON ua.word_id = w.id
                    AND ua.user_id = (SELECT id FROM users WHERE chat_id = ?)
                WHERE COALESCE(ua.correct_answer_count, 0) >= ?
                """.trimIndent()
            ).use { statement ->
                statement.setLong(1, chatId)
                statement.setInt(2, learningThreshold)
                statement.executeQuery().use { rs ->
                    return if (rs.next()) rs.getInt(1) else 0
                }
            }
        }
    }

    fun getLearnedWords(chatId: Long, learningThreshold: Int): List<Word> =
        getWordsByThreshold(chatId, learningThreshold, learned = true)

    fun getUnlearnedWords(chatId: Long, learningThreshold: Int): List<Word> =
        getWordsByThreshold(chatId, learningThreshold, learned = false)

    fun setCorrectAnswersCount(chatId: Long, word: String, correctAnswersCount: Int) {
        val original = SqlSafety.validateUserText("setCorrectAnswersCount.word", word) ?: return

        connection().use { connection ->
            val userId = getUserId(connection, chatId) ?: return
            val wordId = getWordId(connection, original) ?: return

            connection.prepareStatement(
                """
                INSERT INTO user_answers(user_id, word_id, correct_answer_count, updated_at)
                VALUES(?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT(user_id, word_id) DO UPDATE SET
                    correct_answer_count = excluded.correct_answer_count,
                    updated_at = CURRENT_TIMESTAMP
                """.trimIndent()
            ).use { statement ->
                statement.setLong(1, userId)
                statement.setLong(2, wordId)
                statement.setInt(3, correctAnswersCount.coerceAtLeast(0))
                statement.executeUpdate()
            }
        }
    }

    fun resetUserProgress(chatId: Long) {
        connection().use { connection ->
            val userId = getUserId(connection, chatId) ?: return
            connection.prepareStatement(
                """
                UPDATE user_answers
                SET correct_answer_count = 0, updated_at = CURRENT_TIMESTAMP
                WHERE user_id = ?
                """.trimIndent()
            ).use { statement ->
                statement.setLong(1, userId)
                statement.executeUpdate()
            }
        }
    }

    fun addWord(original: String, translate: String): Boolean {
        val text = SqlSafety.validateUserText("addWord.original", original) ?: return false
        val translation = SqlSafety.validateUserText("addWord.translate", translate) ?: return false

        connection().use { connection ->
            connection.prepareStatement(
                """
                INSERT OR IGNORE INTO words(text, translate)
                VALUES(?, ?)
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, text)
                statement.setString(2, translation)
                return statement.executeUpdate() > 0
            }
        }
    }

    private fun getWordsByThreshold(
        chatId: Long,
        learningThreshold: Int,
        learned: Boolean,
    ): List<Word> {
        val sql = if (learned) SQL_LEARNED_WORDS else SQL_UNLEARNED_WORDS

        connection().use { connection ->
            connection.prepareStatement(sql).use { statement ->
                statement.setLong(1, chatId)
                statement.setInt(2, learningThreshold)
                statement.executeQuery().use { rs ->
                    val result = mutableListOf<Word>()
                    while (rs.next()) {
                        result.add(
                            Word(
                                original = rs.getString("text"),
                                translate = rs.getString("translate"),
                                correctAnswersCount = rs.getInt("correct_answer_count"),
                            )
                        )
                    }
                    return result
                }
            }
        }
    }

    private fun createTables() {
        connection().use { connection ->
            connection.prepareStatement("PRAGMA foreign_keys = ON").use { statement ->
                statement.execute()
            }
            connection.prepareStatement(
                """
                CREATE TABLE IF NOT EXISTS "words" (
                    "id" integer PRIMARY KEY,
                    "text" varchar UNIQUE,
                    "translate" varchar
                );
                """.trimIndent()
            ).use { statement ->
                statement.executeUpdate()
            }
            connection.prepareStatement(
                """
                CREATE TABLE IF NOT EXISTS "users" (
                    "id" integer PRIMARY KEY,
                    "username" varchar,
                    "created_at" timestamp,
                    "chat_id" integer
                );
                """.trimIndent()
            ).use { statement ->
                statement.executeUpdate()
            }
            connection.prepareStatement(
                """
                CREATE TABLE IF NOT EXISTS "user_answers" (
                    "user_id" integer,
                    "word_id" integer,
                    "correct_answer_count" integer,
                    "updated_at" timestamp,
                    PRIMARY KEY ("user_id", "word_id"),
                    FOREIGN KEY ("user_id") REFERENCES "users" ("id"),
                    FOREIGN KEY ("word_id") REFERENCES "words" ("id")
                );
                """.trimIndent()
            ).use { statement ->
                statement.executeUpdate()
            }
        }
    }

    private fun getUserId(connection: Connection, chatId: Long): Long? {
        connection.prepareStatement("SELECT id FROM users WHERE chat_id = ?").use { statement ->
            statement.setLong(1, chatId)
            statement.executeQuery().use { rs ->
                if (rs.next()) return rs.getLong(1)
            }
        }
        return null
    }

    private fun getWordId(connection: Connection, word: String): Long? {
        connection.prepareStatement("SELECT id FROM words WHERE text = ?").use { statement ->
            statement.setString(1, word)
            statement.executeQuery().use { rs ->
                if (rs.next()) return rs.getLong(1)
            }
        }
        return null
    }

    private fun connection(): Connection = DriverManager.getConnection("jdbc:sqlite:$dbFilePath")

    companion object {
        const val DEFAULT_DB_FILE = "data.db"
        private const val SEPARATOR = "|"

        private const val SQL_LEARNED_WORDS = """
            SELECT w.text, w.translate, COALESCE(ua.correct_answer_count, 0) AS correct_answer_count
            FROM words w
            LEFT JOIN user_answers ua
                ON ua.word_id = w.id
                AND ua.user_id = (SELECT id FROM users WHERE chat_id = ?)
            WHERE COALESCE(ua.correct_answer_count, 0) >= ?
            ORDER BY w.id
        """

        private const val SQL_UNLEARNED_WORDS = """
            SELECT w.text, w.translate, COALESCE(ua.correct_answer_count, 0) AS correct_answer_count
            FROM words w
            LEFT JOIN user_answers ua
                ON ua.word_id = w.id
                AND ua.user_id = (SELECT id FROM users WHERE chat_id = ?)
            WHERE COALESCE(ua.correct_answer_count, 0) < ?
            ORDER BY w.id
        """
    }
}
