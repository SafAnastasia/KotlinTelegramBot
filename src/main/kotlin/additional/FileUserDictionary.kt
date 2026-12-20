package org.example.additional

import java.io.File
import java.io.IOException

class FileUserDictionary(
    private val fileName: String = "words.txt",
    private val learningThreshold: Int = 3,
) : IUserDictionary {

    companion object {
        private const val SEPARATOR = "|"
        private const val PART = 3
    }

    private val dictionary = loadDictionary()

    override fun getNumOfLearnedWords(): Int =
        dictionary.count { it.correctAnswersCount >= learningThreshold }

    override fun getSize(): Int = dictionary.size

    override fun getLearnedWords(): List<Word> =
        dictionary.filter { it.correctAnswersCount >= learningThreshold }

    override fun getUnlearnedWords(): List<Word> =
        dictionary.filter { it.correctAnswersCount < learningThreshold }

    override fun setCorrectAnswersCount(word: String, correctAnswersCount: Int) {
        val original = SqlSafety.validateUserText("FileUserDictionary.setCorrectAnswersCount", word)
            ?: return
        dictionary.find { it.original == original }?.let {
            it.correctAnswersCount = correctAnswersCount.coerceAtLeast(0)
            saveDictionary()
        }
    }

    override fun resetUserProgress() {
        dictionary.forEach { it.correctAnswersCount = 0 }
        saveDictionary()
    }

    override fun addWord(original: String, translate: String): Boolean {
        val text = SqlSafety.validateUserText("FileUserDictionary.addWord.original", original)
            ?: return false
        val translation = SqlSafety.validateUserText("FileUserDictionary.addWord.translate", translate)
            ?: return false

        val alreadyExists = dictionary.any { it.original.equals(text, ignoreCase = true) }
        if (alreadyExists) return false

        dictionary.add(Word(original = text, translate = translation))
        saveDictionary()
        return true
    }

    private fun loadDictionary(): MutableList<Word> {
        val wordsFile = File(fileName)
        val loaded = mutableListOf<Word>()

        try {
            if (!wordsFile.exists()) wordsFile.createNewFile()
            if (wordsFile.readText().isBlank()) {
                wordsFile.writeText("hello|привет|0\n")
                wordsFile.appendText("dog|собака|0\n")
                wordsFile.appendText("cat|кошка|0\n")
            }

            for (line in wordsFile.readLines()) {
                if (line.isBlank()) continue
                val parts = line.split(SEPARATOR)
                if (parts.size < PART) continue

                loaded.add(
                    Word(
                        original = parts[0],
                        translate = parts[1],
                        correctAnswersCount = parts[2].toIntOrNull() ?: 0,
                    )
                )
            }
        } catch (e: IOException) {
            println("Ошибка при работе с файлом: ${e.message}")
        }
        return loaded
    }

    private fun saveDictionary() {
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
}
