package org.example.additional

import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Random


class TelegramBotService(private val botToken: String) {
    private val baseUrl = "https://api.telegram.org/bot$botToken"
    private val client: HttpClient = HttpClient.newBuilder().build()

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        const val STATISTICS_CLICKED = "statistics"
        const val LEARN_WORDS_CLICKED = "learn_words"
        const val CALLBACK_DATA_ANSWER_PREFIX = "answer_"
        const val RESET_CLICKED = "reset_progress"

        const val BOT_URL = "https://api.telegram.org/bot"
        const val BOT_FILE_URL = "https://api.telegram.org/file/bot"
    }

    fun getUpdates(offset: Long): List<Update> {
        val url = "$baseUrl/getUpdates?offset=$offset"
        val request: HttpRequest = HttpRequest.newBuilder().uri(URI.create(url)).build()
        val response: HttpResponse<String> = client.send(request, HttpResponse.BodyHandlers.ofString())
        val telegramResponse = json.decodeFromString<Response>(response.body())
        return telegramResponse.result
    }

    private fun sendRequest(requestBody: String) {
        val request: HttpRequest = HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/sendMessage"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(requestBody))
            .build()
        val response: HttpResponse<String> =
            client.send(request, HttpResponse.BodyHandlers.ofString())
        println("Ответ: ${response.body()}")
    }

    fun sendMessage(chatId: Long, text: String) {
        val requestBody = json.encodeToString(
            SendMessageRequest(
                chatId = chatId,
                text = text
            )
        )
        sendRequest(requestBody)
    }

    fun sendQuestion(chatId: Long, question: Question) {
        val keyboard = question.variants.mapIndexed { index, word ->
            listOf(
                InlineKeyboardButton(
                    text = word.translate,
                    callbackData = "$CALLBACK_DATA_ANSWER_PREFIX$index"
                )
            )
        }

        val requestBody = json.encodeToString(
            SendMessageRequest(
                chatId = chatId,
                text = question.correctAnswer.original,
                replyMarkup = ReplyMarkup(inlineKeyboard = keyboard)
            )
        )

        sendRequest(requestBody)
    }

    fun sendMenu(chatId: Long) {
        val requestBody = json.encodeToString(
            SendMessageRequest(
                chatId = chatId,
                text = "Основное меню",
                replyMarkup = ReplyMarkup(
                    inlineKeyboard = listOf(
                        listOf(
                            InlineKeyboardButton(
                                text = "Учить слова",
                                callbackData = LEARN_WORDS_CLICKED
                            )
                        ),
                        listOf(
                            InlineKeyboardButton(
                                text = "Статистика",
                                callbackData = STATISTICS_CLICKED
                            )
                        ),
                        listOf(
                            InlineKeyboardButton(
                                text = "Сбросить прогресс",
                                callbackData = RESET_CLICKED
                            )
                        )
                    )
                )
            )
        )
        sendRequest(requestBody)
    }

    fun getFile(fileId: String, json: Json): String {
        val urlGetFile = "$BOT_URL$botToken/getFile"
        val requestBody = GetFileRequest(fileId = fileId)
        val requestBodyString = json.encodeToString(requestBody)
        val client: HttpClient = HttpClient.newBuilder().build()
        val request: HttpRequest = HttpRequest.newBuilder()
            .uri(URI.create(urlGetFile))
            .header("Content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(requestBodyString))
            .build()
        val response: HttpResponse<String> = client.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        )
        return response.body()
    }

    fun downloadFile(filePath: String, fileName: String) {
        val urlGetFile = "$BOT_FILE_URL$botToken/$filePath"
        val request = HttpRequest
            .newBuilder()
            .uri(URI.create(urlGetFile))
            .GET()
            .build()

        val response: HttpResponse<InputStream> = HttpClient
            .newHttpClient()
            .send(request, HttpResponse.BodyHandlers.ofInputStream())

        println("status code: " + response.statusCode())
        response.body().use { body ->
            File(fileName).outputStream().use { output ->
                body.copyTo(output, 16 * 1024)
            }
        }
    }

    fun sendPhoto(file: File, chatId: Long, hasSpoiler: Boolean = false): String {
        val data: MutableMap<String, Any> = LinkedHashMap()
        data["chat_id"] = chatId.toString()
        data["photo"] = file
        data["has_spoiler"] = hasSpoiler
        val boundary: String = BigInteger(35, Random()).toString()

        val request = HttpRequest.newBuilder()
            .uri(URI.create("$BOT_URL$botToken/sendPhoto"))
            .postMultipartFormData(boundary, data)
            .build()
        val client: HttpClient = HttpClient.newBuilder().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        return response.body()
    }

    fun sendPhotoByFileId(fileId: String, chatId: Long, hasSpoiler: Boolean = false): String {
        val data: MutableMap<String, Any> = LinkedHashMap()
        data["chat_id"] = chatId.toString()
        data["photo"] = fileId
        data["has_spoiler"] = hasSpoiler
        val boundary: String = BigInteger(35, Random()).toString()

        val request = HttpRequest.newBuilder()
            .uri(URI.create("$BOT_URL$botToken/sendPhoto"))
            .postMultipartFormData(boundary, data)
            .build()
        val client: HttpClient = HttpClient.newBuilder().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        return response.body()
    }

    fun sendWordHint(chatId: Long, imagePath: String, fileId: String?): String? {
        if (!fileId.isNullOrBlank()) {
            try {

                val byIdResponse = decodeSendPhotoResponse(

                    sendPhotoByFileId(fileId, chatId, hasSpoiler = true)

                )

                if (byIdResponse.ok) {

                    return photoFileId(byIdResponse) ?: fileId

                }

                if (!isInvalidFileIdError(byIdResponse)) {

                    println("Не удалось отправить подсказку по file_id: ${byIdResponse.description}")

                    return fileId

                }

                println("Недействительный file_id, загружаю файл заново: ${byIdResponse.description}")

            } catch (e: Exception) {

                println("Не удалось отправить подсказку по file_id: ${e.message}")

                return fileId

            }

        }

        return try {

            sendLocalHintPhoto(chatId, imagePath)

        } catch (e: Exception) {

            println("Не удалось отправить подсказку: ${e.message}")

            null

        }

    }

    private fun sendLocalHintPhoto(chatId: Long, imagePath: String): String? {
        val file = File(imagePath)
        if (!file.exists()) {
            println("Картинка не найдена: $imagePath")
            return null
        }

        val response = decodeSendPhotoResponse(sendPhoto(file, chatId, hasSpoiler = true))
        if (!response.ok) {
            println("Не удалось загрузить подсказку: ${response.description}")
            return null
        }
        return photoFileId(response)
    }


    private fun decodeSendPhotoResponse(body: String): SendPhotoResponse {
        return json.decodeFromString(body)
    }

    private fun photoFileId(response: SendPhotoResponse): String? {
        return response.result?.photo?.lastOrNull()?.fileId
    }

    private fun isInvalidFileIdError(response: SendPhotoResponse): Boolean {
        val description = response.description ?: return false
        return description.contains("file identifier", ignoreCase = true) ||
                description.contains("file_id", ignoreCase = true) ||
                description.contains("file id", ignoreCase = true)

    }
}

val file = File(imagePath)
if (!file.exists()) {
    println("Картинка не найдена: $imagePath")
    return null
}

val body = sendPhoto(file, chatId, hasSpoiler = true)
return try {
    val response = json.decodeFromString<SendPhotoResponse>(body)
    response.result?.photo?.lastOrNull()?.fileId
} catch (e: Exception) {
    println("Не удалось прочитать file_id: ${e.message}")
    null
}
}

}
private fun HttpRequest.Builder.postMultipartFormData(
    boundary: String,
    data: Map<String, Any>,
): HttpRequest.Builder {
    val byteArrays = ArrayList<ByteArray>()
    val separator = "--$boundary\r\nContent-Disposition: form-data; name=".toByteArray(StandardCharsets.UTF_8)

    for (entry in data.entries) {
        byteArrays.add(separator)
        when (entry.value) {
            is File -> {
                val file = entry.value as File
                val path = Path.of(file.toURI())
                val mimeType = Files.probeContentType(path)
                byteArrays.add(
                    "\"${entry.key}\"; filename=\"${path.fileName}\"\r\nContent-Type: $mimeType\r\n\r\n".toByteArray(
                        StandardCharsets.UTF_8
                    )
                )
                byteArrays.add(Files.readAllBytes(path))
                byteArrays.add("\r\n".toByteArray(StandardCharsets.UTF_8))
            }

            else -> byteArrays.add("\"${entry.key}\"\r\n\r\n${entry.value}\r\n".toByteArray(StandardCharsets.UTF_8))
        }
    }
    byteArrays.add("--$boundary--".toByteArray(StandardCharsets.UTF_8))

    this.header("Content-Type", "multipart/form-data;boundary=$boundary")
        .POST(HttpRequest.BodyPublishers.ofByteArrays(byteArrays))
    return this
}

