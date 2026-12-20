package org.example.additional

import java.io.File
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SqlInjectionTest {

    @BeforeTest
    fun clearSuspiciousLog() {
        synchronized(SqlSafety.suspiciousEvents) {
            SqlSafety.suspiciousEvents.clear()
        }
    }

    @Test
    fun `getWordsByThreshold does not concatenate comparison operator`() {
        val source = File("src/main/kotlin/additional/DictionaryDataSource.kt").readText()
        assertFalse(source.contains("\$comparison"))
        assertFalse(source.contains("WHERE COALESCE(ua.correct_answer_count, 0) \$"))
        assertTrue(source.contains("enum class SqlComparison"))
        assertTrue(source.contains("GREATER_OR_EQUAL"))
        assertTrue(source.contains("SqlComparison.LESS"))
        assertTrue(source.contains("WHERE COALESCE(ua.correct_answer_count, 0) >= ?"))
        assertTrue(source.contains("WHERE COALESCE(ua.correct_answer_count, 0) < ?"))
    }

    @Test
    fun `addWord rejects quote or 1 equals 1 payload`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        dataSource.addWord("hello", "привет")

        assertFalse(dataSource.addWord("' OR '1'='1", "hack"))
        assertFalse(dataSource.addWord("hello", "x' OR '1'='1"))
        assertEquals(1, dataSource.getSize())
        assertTablesExist(dbFile)
        assertLogged("addWord")
    }

    @Test
    fun `addWord rejects drop table payload and keeps schema`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        dataSource.addWord("hello", "привет")

        assertFalse(dataSource.addWord("'; DROP TABLE words; --", "x"))
        assertFalse(dataSource.addWord("word", "'; DROP TABLE users; --"))

        assertEquals(1, dataSource.getSize())
        assertTablesExist(dbFile)
        assertLogged("DROP TABLE")
    }

    @Test
    fun `updateDictionary skips injected lines`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        val wordsFile = File(dbFile.parentFile, "words.txt")
        wordsFile.writeText(
            """
            hello|привет
            ' OR 1=1 --|взлом
            dog|собака
            union select|x
            """.trimIndent() + "\n"
        )

        val inserted = dataSource.updateDictionary(wordsFile)
        assertEquals(2, inserted)
        assertEquals(2, dataSource.getSize())
        assertEquals("привет", translateOf(dbFile, "hello"))
        assertEquals("собака", translateOf(dbFile, "dog"))
        assertTablesExist(dbFile)
        assertLogged("updateDictionary")
    }

    @Test
    fun `setCorrectAnswersCount with injection does not change other words`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        dataSource.updateDictionary(
            File(dbFile.parentFile, "words.txt").apply {
                writeText("hello|привет\ndog|собака\n")
            }
        )
        val user = DatabaseUserDictionary(dataSource, chatId = 111L, username = "nastya")
        user.setCorrectAnswersCount("hello", 2)

        user.setCorrectAnswersCount("hello'; DELETE FROM user_answers; --", 9)
        user.setCorrectAnswersCount("' OR 1=1 --", 9)

        val hello = user.getUnlearnedWords().single { it.original == "hello" }
        assertEquals(2, hello.correctAnswersCount)
        val dog = user.getUnlearnedWords().single { it.original == "dog" }
        assertEquals(0, dog.correctAnswersCount)
        assertTablesExist(dbFile)
        assertLogged("setCorrectAnswersCount")
    }

    @Test
    fun `username injection does not drop users table`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        dataSource.addWord("hello", "привет")

        DatabaseUserDictionary(
            dataSource,
            chatId = 333L,
            username = "admin'; DROP TABLE users; --",
        )

        val user = DatabaseUserDictionary(dataSource, chatId = 333L, username = "ok")
        assertEquals(1, user.getUnlearnedWords().size)
        assertTablesExist(dbFile)
        assertLogged("ensureUser")
    }

    @Test
    fun `addWord accepts or as a normal word`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        assertTrue(dataSource.addWord("or", "или"))
        assertEquals(1, dataSource.getSize())
        assertEquals("или", translateOf(dbFile, "or"))
        assertTrue(SqlSafety.suspiciousEvents.isEmpty())
    }

    @Test
    fun `setCorrectAnswersCount accepts and as a normal word`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        assertTrue(dataSource.addWord("and", "и"))
        val user = DatabaseUserDictionary(dataSource, chatId = 111L, username = "nastya")
        user.setCorrectAnswersCount("and", 3)
        assertEquals(1, user.getNumOfLearnedWords())
        assertEquals(listOf("and"), user.getLearnedWords().map { it.original })
        assertEquals(3, user.getLearnedWords().single().correctAnswersCount)
        assertTrue(SqlSafety.suspiciousEvents.isEmpty())
    }

    @Test
    fun `union select payload is rejected`() {
        val dbFile = tempDb()
        val dataSource = DictionaryDataSource(dbFile.absolutePath)
        assertFalse(dataSource.addWord("1 UNION SELECT username FROM users", "x"))
        assertFalse(dataSource.addWord("\" OR 1=1 --", "x"))
        assertEquals(0, dataSource.getSize())
        assertTablesExist(dbFile)
        assertTrue(SqlSafety.suspiciousEvents.size >= 2)
    }

    private fun assertLogged(fragment: String) {
        assertTrue(
            SqlSafety.suspiciousEvents.any { it.contains(fragment, ignoreCase = true) },
            "ожидал лог с '$fragment', было: ${SqlSafety.suspiciousEvents}",
        )
    }

    private fun assertTablesExist(dbFile: File) {
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { connection ->
            val tables = mutableSetOf<String>()
            connection.createStatement().use { statement ->
                statement.executeQuery(
                    "SELECT name FROM sqlite_master WHERE type = 'table'"
                ).use { rs ->
                    while (rs.next()) tables.add(rs.getString(1))
                }
            }
            assertTrue(tables.containsAll(listOf("words", "users", "user_answers")))
        }
    }

    private fun tempDb(): File {
        val folder = createTempDirectory("sql-inject").toFile()
        folder.deleteOnExit()
        val dbFile = File(folder, "data.db")
        dbFile.deleteOnExit()
        return dbFile
    }

    private fun translateOf(dbFile: File, text: String): String {
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { connection ->
            connection.prepareStatement("SELECT translate FROM words WHERE text = ?").use { statement ->
                statement.setString(1, text)
                statement.executeQuery().use { rs ->
                    assertTrue(rs.next())
                    return rs.getString(1)
                }
            }
        }
    }
}
