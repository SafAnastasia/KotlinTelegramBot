package org.example.additional

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SendMessageResponse(
    @SerialName("ok")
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
    val replyMarkup: ReplyMarkup? = null,
)

@Serializable
data class EditMessageResponse(
    @SerialName("ok")
    val ok: Boolean,
    @SerialName("error_code")
    val errorCode: Int? = null,
    val description: String? = null,
    val result: Message? = null,
)