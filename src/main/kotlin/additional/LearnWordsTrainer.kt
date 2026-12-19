package org.example.additional

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

@Serializable
data class Response(
    val result: List<Update> = emptyList()
)

@Serializable
data class Update(
    @SerialName("update_id")
    val updateId: Long,
    val message: Message? = null,
    @SerialName("callback_query")
    val callbackQuery: CallbackQuery? = null
)

@Serializable
data class Message(
    @SerialName("message_id")
    val messageId: Long? = null,
    val chat: Chat,
    val text: String? = null,
    val document: Document? = null,
    val photo: List<PhotoSize>? = null,
)
@Serializable
data class PhotoSize(
    @SerialName("file_id")
    val fileId: String,
    @SerialName("file_unique_id")
    val fileUniqueId: String,
    val width: Int,
    val height: Int,
    @SerialName("file_size")
    val fileSize: Long? = null,
)
@Serializable
data class SendPhotoResponse(
    @SerialName("ok")
    val ok: Boolean,
    @SerialName("error_code")
    val errorCode: Int? = null,
    val description: String? = null,
    @SerialName("result")
    val result: Message? = null,
)

@Serializable
data class Document(
    @SerialName("file_id")
    val fileId: String,
    @SerialName("file_name")
    val fileName: String? = null,
    @SerialName("file_size")
    val fileSize: Long? = null,
)

@Serializable
data class Chat(
    val id: Long
)

@Serializable
data class CallbackQuery(
    val id: String,
    val from: From,
    val data: String? = null,
    val message: Message? = null
)

@Serializable
data class From(
    val id: Long
)

@Serializable
data class SendMessageRequest(
    @SerialName("chat_id")
    val chatId: Long,
    val text: String,
    @SerialName("reply_markup")
    val replyMarkup: ReplyMarkup? = null
)
@Serializable
data class SendMessageResponse(
    val ok: Boolean,
    @SerialName("error_code")
    val errorCode: Int? = null,
    val description: String? = null,
    val result: Message? = null,
)
@Serializable
data class EditMessageRequest(
    @SerialName("chat_id")
    val chatId: Long,
    @SerialName("message_id")
    val messageId: Long,
    val text: String,
    @SerialName("reply_markup")
    val replyMarkup: ReplyMarkup? = null
)

@Serializable
data class EditMessageResponse(
    val ok: Boolean,
    @SerialName("error_code")
    val errorCode: Int? = null,
    val description: String? = null,
    val result: Message? = null,
)

@Serializable
data class GetFileRequest(
    @SerialName("file_id")
    val fileId: String,
)

@Serializable
data class GetFileResponse(
    @SerialName("ok")
    val ok: Boolean,
    @SerialName("result")
    val result: TelegramFile? = null,
)

@Serializable
data class TelegramFile(
    @SerialName("file_id")
    val fileId: String,
    @SerialName("file_unique_id")
    val fileUniqueId: String,
    @SerialName("file_size")
    val fileSize: Long,
    @SerialName("file_path")
    val filePath: String,
)

@Serializable
data class ReplyMarkup(
    @SerialName("inline_keyboard")
    val inlineKeyboard: List<List<InlineKeyboardButton>>
)

@Serializable
data class InlineKeyboardButton(
    val text: String,
    @SerialName("callback_data")
    val callbackData: String
)

data class Word(
    val original: String,
    val translate: String,
    var correctAnswersCount: Int = 0
)

data class Question(
    val variants: List<Word>,
    val correctAnswer: Word
)

data class Statistics(
    val totalCount: Int,
    val learnedCount: Int,
    val percent: Int,
)

fun Question.asConsoleString(): String {
    val variants = this.variants
        .mapIndexed { index: Int, word -> "${index + 1} - ${word.translate}" }
        .joinToString(separator = "\n")
    return "${this.correctAnswer.original}\n$variants\n0 - выйти в меню"
}

class LearnWordsTrainer(private val fileName: String = "words.txt") {
    companion object {
        private const val SEPARATOR = "|"
        private const val PART = 3
        private const val ANSWER_OPTIONS = 4
        private const val CORRECT_ANSWERS = 3
    }

    var question: Question? = null
    private val dictionary = loadDictionary()

    fun getNextQuestion(): Question? {
        val notLearnedList = dictionary.filter { it.correctAnswersCount < CORRECT_ANSWERS }
        if (notLearnedList.isEmpty()) return null

        val questionWords = notLearnedList.shuffled()
            .take(minOf(ANSWER_OPTIONS, notLearnedList.size))
            .toMutableList()
        if (questionWords.size < ANSWER_OPTIONS) {
            val learnedList = dictionary.filter { it.correctAnswersCount >= CORRECT_ANSWERS }
            val need = ANSWER_OPTIONS - questionWords.size

            questionWords.addAll(
                learnedList.shuffled().take(minOf(need, learnedList.size))
            )
        }

        val correctAnswer = questionWords.random()
        question = Question(
            variants = questionWords,
            correctAnswer = correctAnswer,
        )
        return question
    }

    fun checkAnswer(userAnswerIndex: Int?): Boolean {
        return question?.let {
            val correctAnswerId = it.variants.indexOf(it.correctAnswer)
            if (correctAnswerId == userAnswerIndex) {
                it.correctAnswer.correctAnswersCount++
                saveDictionary(dictionary)
                true
            } else false
        } ?: false
    }

    fun getStatistics(): Statistics {
        val totalCount = dictionary.size
        val learnedCount = dictionary.count { it.correctAnswersCount >= CORRECT_ANSWERS }
        val percent = if (totalCount > 0) {
            (learnedCount.toDouble() / totalCount * 100).toInt()
        } else 0
        return Statistics(totalCount, learnedCount, percent)
    }

    private fun loadDictionary(): MutableList<Word> {
        val wordsFile = File(fileName)
        val dictionary = mutableListOf<Word>()

        try {
            if (!wordsFile.exists()) wordsFile.createNewFile()
            if (wordsFile.readText().isBlank()) {
                wordsFile.writeText("hello|привет|0\n")
                wordsFile.appendText("dog|собака|0\n")
                wordsFile.appendText("cat|кошка|0\n")
            }
            val lines: List<String> = wordsFile.readLines()

            for (line in lines) {
                if (line.isBlank()) continue
                val parts = line.split(SEPARATOR)
                if (parts.size < PART) continue

                val word = Word(
                    original = parts[0],
                    translate = parts[1],
                    correctAnswersCount = parts[2].toInt()
                )
                dictionary.add(word)
            }
        } catch (e: IOException) {
            println("Ошибка при работе с файлом: ${e.message}")
        }
        return dictionary
    }

    private fun saveDictionary(dictionary: List<Word>) {
        val wordsFile = File(fileName)

        try {
            val content = buildString {
                for (word in dictionary) {
                    append("${word.original}|${word.translate}|${word.correctAnswersCount}\n")
                }
            }
            wordsFile.writeText(content)
        } catch (e: IOException) {
            println("Ошибка при сохранении словаря: ${e.message}")
        }
    }

    fun resetProgress() {
        dictionary.forEach { it.correctAnswersCount = 0 }
        saveDictionary(dictionary)
        question = null
    }

    fun importWords(file: File): Int {
        var addedCount = 0
        try {
            for (line in file.readLines()) {
                val parts = line.split(SEPARATOR)
                if (parts.size < 2) continue

                val original = parts[0].trim()
                val translate = parts[1].trim()
                if (original.isEmpty() || translate.isEmpty()) continue

                val alreadyExists = dictionary.any { it.original.equals(original, ignoreCase = true) }
                if (alreadyExists) continue

                dictionary.add(Word(original = original, translate = translate))
                addedCount++
            }
        } catch (e: IOException) {
            println("Ошибка при чтении файла импорта: ${e.message}")
        }

        if (addedCount > 0) saveDictionary(dictionary)
        return addedCount
    }
}

data class ImageHint(
    val word: String,
    val path: String,
    var fileId: String? = null,
)

class ImageHints(private val fileName: String = "images.txt") {
    companion object {
        private const val SEPARATOR = "|"
    }

    private val hints = load()

    fun hintFor(word: String): ImageHint? {
        return hints.find { it.word.equals(word, ignoreCase = true) }
    }

    fun saveFileId(word: String, fileId: String?) {
        val hint = hintFor(word) ?: return
        val normalized = fileId?.takeIf { it.isNotBlank() }
        if (hint.fileId == normalized) return
        hint.fileId = normalized
        save()
    }

    private fun load(): MutableList<ImageHint> {
        val file = File(fileName)
        if (!file.exists()) {
            file.writeText(
                """
                hello|images/hello.jpg|
                dog|images/dog.jpg|
                cat|images/cat.jpg|
                house|images/house.jpg|
                """.trimIndent() + "\n"
            )
        }

        val result = mutableListOf<ImageHint>()
        for (line in file.readLines()) {
            if (line.isBlank()) continue
            val parts = line.split(SEPARATOR)
            if (parts.size < 2) continue

            val word = parts[0].trim()
            val path = parts[1].trim()
            if (word.isEmpty() || path.isEmpty()) continue

            val fileId = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
            val hint = ImageHint(word, path, fileId)
            ensureHintImage(hint.path, hint.word)
            result.add(hint)
        }
        return result
    }
    private fun ensureHintImage(path: String, word: String) {
        val file = File(path)
        if (file.exists()) return
        file.parentFile?.mkdirs()
        try {
            val width = 640
            val height = 480
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            val graphics = image.createGraphics()
            try {
                graphics.color = Color(255, 214, 102)
                graphics.fillRect(0, 0, width, height)
                graphics.color = Color.WHITE
                graphics.fillRect(80, 110, 480, 260)
                graphics.color = Color(20, 50, 110)
                graphics.font = Font("SansSerif", Font.BOLD, 72)
                val label = word.lowercase()
                val textWidth = graphics.fontMetrics.stringWidth(label)
                graphics.drawString(label, (width - textWidth) / 2, 270)
            } finally {
                graphics.dispose()
            }
            ImageIO.write(image, "jpg", file)
            println("Создана картинка-подсказка: ${file.path}")
        } catch (e: Exception) {
            println("Не удалось создать картинку $path: ${e.message}")
        }
    }

    private fun save() {
        val content = buildString {
            for (hint in hints) {
                append("${hint.word}|${hint.path}|${hint.fileId.orEmpty()}\n")
            }
        }
        File(fileName).writeText(content)
    }

}
