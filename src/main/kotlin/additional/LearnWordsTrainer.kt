package org.example.additional

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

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
data class CallbackQuery(
    val id: String,
    val from: From,
    val data: String? = null,
    val message: Message? = null,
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

class LearnWordsTrainer(
    private val userDictionary: IUserDictionary,
) {
    companion object {
        private const val SEPARATOR = "|"
        private const val ANSWER_OPTIONS = 4
        private const val CORRECT_ANSWERS = 3
    }

    var question: Question? = null

    fun getNextQuestion(): Question? {
        val notLearnedList = userDictionary.getUnlearnedWords()
        if (notLearnedList.isEmpty()) return null

        val questionWords = notLearnedList.shuffled()
            .take(minOf(ANSWER_OPTIONS, notLearnedList.size))
            .toMutableList()
        if (questionWords.size < ANSWER_OPTIONS) {
            val learnedList = userDictionary.getLearnedWords()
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
                userDictionary.setCorrectAnswersCount(
                    it.correctAnswer.original,
                    it.correctAnswer.correctAnswersCount,
                )
                true
            } else false
        } ?: false
    }

    fun getStatistics(): Statistics {
        val totalCount = userDictionary.getSize()
        val learnedCount = userDictionary.getNumOfLearnedWords()
        val percent = if (totalCount > 0) {
            (learnedCount.toDouble() / totalCount * 100).toInt()
        } else 0
        return Statistics(totalCount, learnedCount, percent)
    }

    fun resetProgress() {
        userDictionary.resetUserProgress()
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

                if (userDictionary.addWord(original, translate)) {
                    addedCount++
                }
            }
        } catch (e: IOException) {
            println("Ошибка при чтении файла импорта: ${e.message}")
        }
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
            result.add(ImageHint(word, path, fileId))
        }
        return result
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

