package org.example.additional

import java.io.File
import kotlinx.serialization.json.Json

fun main(args: Array<String>) {
    if (args.isEmpty()) {
        println("Ошибка: передайте токен бота как аргумент!")
        return
    }

    val botToken = args[0]
    val telegramBotService = TelegramBotService(botToken)
    val dictionaryDataSource = DictionaryDataSource()
    val wordsFile = File("words.txt")
    if (wordsFile.exists()) {
        dictionaryDataSource.updateDictionary(wordsFile)
    }
    val trainers = mutableMapOf<Long, LearnWordsTrainer>()
    val imageHints = ImageHints()
    val json = Json { ignoreUnknownKeys = true }

    var offset: Long = 0L

    while (true) {
        Thread.sleep(2000)
        try {
            val updates = telegramBotService.getUpdates(offset)
            updates.forEach { update ->
                offset = update.updateId + 1
                handleUpdate(update, json, telegramBotService, trainers, imageHints, dictionaryDataSource)
            }
        } catch (e: Exception) {
            println("Ошибка сети: ${e.message}")
        }
    }
}


fun handleUpdate(
    update: Update,
    json: Json,
    telegramBotService: TelegramBotService,
    trainers: MutableMap<Long, LearnWordsTrainer>,
    imageHints: ImageHints,
    dictionaryDataSource: DictionaryDataSource,
) {
    val chatId = update.message?.chat?.id
    val messageText = update.message?.text
    val document = update.message?.document
    val callbackChatId = update.callbackQuery?.from?.id
    val callbackData = update.callbackQuery?.data

    val userId = chatId ?: callbackChatId ?: return

    val trainer = trainers.getOrPut(userId) {
        LearnWordsTrainer(
            DatabaseUserDictionary(
                dataSource = dictionaryDataSource,
                chatId = userId,
            )
        )
    }

    if (chatId != null && document != null) {
        val jsonResponse = telegramBotService.getFile(document.fileId, json)
        println(jsonResponse)
        val response: GetFileResponse = json.decodeFromString(jsonResponse)
        val telegramFile = response.result
        if (telegramFile == null) {
            telegramBotService.sendMessage(chatId, "Не удалось получить файл")
            return
        }

        telegramBotService.downloadFile(telegramFile.filePath, telegramFile.fileUniqueId)
        val downloadedFile = File(telegramFile.fileUniqueId)
        val addedCount = trainer.importWords(downloadedFile)
        downloadedFile.delete()

        if (addedCount > 0) {
            telegramBotService.sendMessage(chatId, "Добавлено новых слов: $addedCount")
        } else {
            telegramBotService.sendMessage(
                chatId,
                "Новых слов не найдено. Формат файла: одно слово на строку — слово|перевод"
            )
        }
        return
    }

    if (chatId != null) {
        when (messageText) {
            "/start" -> telegramBotService.sendMenu(chatId)
            "Hello" -> telegramBotService.sendMessage(chatId, "Hello")
        }
    }

    if (callbackChatId != null) {
        telegramBotService.rememberMessageId(
            callbackChatId,
            update.callbackQuery?.message?.messageId
        )
        when {
            callbackData == TelegramBotService.LEARN_WORDS_CLICKED -> {
                checkNextQuestionAndSend(
                    trainer,
                    telegramBotService,
                    callbackChatId,
                    imageHints,
                )
            }

            callbackData == TelegramBotService.STATISTICS_CLICKED -> {
                val statistics = trainer.getStatistics()
                val text =
                    "Выучено ${statistics.learnedCount} из ${statistics.totalCount} слов | ${statistics.percent}%"
                val lastMessageId = telegramBotService.lastMessageId(callbackChatId)
                val edited = lastMessageId != null &&
                        telegramBotService.editMessage(callbackChatId, lastMessageId, text)
                if (!edited) {
                    telegramBotService.sendMessage(callbackChatId, text)
                }
            }

            callbackData != null && callbackData.startsWith(TelegramBotService.CALLBACK_DATA_ANSWER_PREFIX) -> {
                val userAnswerIndex = callbackData
                    .substringAfter(TelegramBotService.CALLBACK_DATA_ANSWER_PREFIX)
                    .toInt()
                if (trainer.checkAnswer(userAnswerIndex)) {
                    telegramBotService.sendMessage(callbackChatId, "Правильно!")
                } else {
                    val correctAnswer = trainer.question?.correctAnswer
                    telegramBotService.sendMessage(
                        callbackChatId,
                        "Неправильно! ${correctAnswer?.original} - это ${correctAnswer?.translate}"
                    )
                }

                checkNextQuestionAndSend(
                    trainer,
                    telegramBotService,
                    callbackChatId,
                    imageHints,
                )
            }

            callbackData == TelegramBotService.RESET_CLICKED -> {
                trainer.resetProgress()
                telegramBotService.sendMessage(
                    callbackChatId,
                    "Прогресс сброшен! Начинаем сначала."
                )
            }
        }
    }
}

fun checkNextQuestionAndSend(
    trainer: LearnWordsTrainer,
    telegramBotService: TelegramBotService,
    chatId: Long,
    imageHints: ImageHints,
) {
    val question = trainer.getNextQuestion()
    val lastMessageId = telegramBotService.lastMessageId(chatId)
    if (question == null) {
        val text = "Вы выучили все слова в базе"
        val edited = lastMessageId != null &&
                telegramBotService.editMessage(chatId, lastMessageId, text)
        if (!edited) {
            telegramBotService.sendMessage(chatId, text)
        }
        return
    }

    val hint = imageHints.hintFor(question.correctAnswer.original)
    if (hint != null) {
        try {
            val fileId = telegramBotService.sendWordHint(chatId, hint.path, hint.fileId)
            if (fileId != hint.fileId) {
                imageHints.saveFileId(hint.word, fileId)
            }
        } catch (e: Exception) {
            println("Не удалось отправить подсказку: ${e.message}")
        }
    }

    val edited = lastMessageId != null &&
            telegramBotService.editQuestion(chatId, lastMessageId, question)
    if (!edited) {
        telegramBotService.sendQuestion(chatId, question)
    }
}