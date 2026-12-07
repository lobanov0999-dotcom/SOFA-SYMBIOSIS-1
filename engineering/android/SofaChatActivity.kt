package com.sofa.symbiosis

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.sofa.symbiosis.gateway.SofaQueueWorker
import com.sofa.symbiosis.gateway.SofaQueueScheduler
import com.sofa.symbiosis.gateway.SofaTaskQueue
import com.sofa.symbiosis.gateway.SofaLinkEnvelope
import com.sofa.symbiosis.gateway.SofaLinkKind
import com.sofa.symbiosis.gateway.SofaLinkPrivacy
import com.sofa.symbiosis.gateway.SofaRelayTransport
import java.io.ByteArrayOutputStream
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/** User-mediated communication surface; local history, explicit outbound consent. */
class SofaChatActivity : Activity() {
    private lateinit var store: SofaChatStore
    private lateinit var transcript: TextView
    private lateinit var scroll: ScrollView
    private lateinit var composer: EditText

    private val bg = Color.rgb(16, 21, 34)
    private val panel = Color.rgb(27, 35, 53)
    private val ink = Color.rgb(235, 240, 250)
    private val muted = Color.rgb(164, 177, 201)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SofaChatStore(this)
        buildUi()
        acceptSharedText(intent)
        refreshTranscript()
    }

    override fun onResume() {
        super.onResume()
        if (::store.isInitialized && ::transcript.isInitialized) refreshTranscript()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 18, 16, 14)
            setBackgroundColor(bg)
        }
        root.addView(TextView(this).apply {
            text = "SOFA · COMMUNICATION"
            textSize = 20f
            setTextColor(ink)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Локальная история • обмен только по твоему подтверждению"
            textSize = 12f
            setTextColor(muted)
            setPadding(0, 4, 0, 12)
        })

        scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = ScrollView.OVER_SCROLL_IF_CONTENT_SCROLLS
            descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        transcript = TextView(this).apply {
            textSize = 14f
            setTextColor(ink)
            setPadding(14, 14, 14, 14)
            setBackgroundColor(panel)
            textIsSelectable = true
            layoutParams = ScrollView.LayoutParams(-1, -2)
        }
        scroll.addView(transcript)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Keep the message composer and send control pinned below the transcript.
        val composerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, 10, 0, 0)
        }
        composer = EditText(this).apply {
            hint = "Напиши сообщение…"
            setHintTextColor(muted)
            setTextColor(ink)
            setBackgroundColor(panel)
            setPadding(12, 10, 12, 10)
            minLines = 1
            maxLines = 4
            gravity = Gravity.TOP
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        }
        composerRow.addView(composer, LinearLayout.LayoutParams(0, -2, 1f))
        composerRow.addView(actionButton("Отправить") { sendLocalMessage() },
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 8 })
        root.addView(composerRow)

        root.addView(actionButton("Ещё действия  ⋯") { showMoreActions() })
        setContentView(root)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        root.isFocusableInTouchMode = true
    }

    private fun showMoreActions() {
        val actions = arrayOf(
            "Передать контекст через HTTPS-релей",
            "Передать через меню Android",
            "Импортировать текстовый файл / ответ",
            "← Назад"
        )
        AlertDialog.Builder(this)
            .setTitle("Дополнительные действия")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> configureRelayAndSend()
                    1 -> confirmShareConversation()
                    2 -> openTextFile()
                    3 -> finish()
                }
            }
            .show()
    }

    private fun sendLocalMessage() {
        val body = composer.text.toString().trim()
        if (body.isEmpty()) return
        runCatching {
            val queue = SofaTaskQueue(this)
            try {
                val taskId = queue.enqueue(
                    SofaQueueWorker.TASK_CHAT_APPEND,
                    SofaQueueWorker.payload("user", body)
                )
                SofaQueueScheduler.schedule(this)
                taskId
            } finally {
                queue.close()
            }
        }
            .onSuccess { composer.setText(""); refreshTranscript(); Toast.makeText(this, "Сообщение поставлено в локальную очередь", Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(this, it.message ?: "Не удалось сохранить", Toast.LENGTH_LONG).show() }
    }

    private fun confirmShareConversation() {
        val context = store.exportRecent()
        if (context.isBlank()) {
            Toast.makeText(this, "История пока пуста", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Передать историю наружу?")
            .setMessage("Будут переданы последние " + store.recent().size + " сообщений. Проверь начало текста:\\n\\n" + context.take(800) + (if (context.length > 800) "…" else "") + "\\n\\nПередача начнётся только после выбора приложения в системном меню Android.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Разрешить") { _, _ ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "SOFA SYMBIOSIS — conversation context")
                    putExtra(Intent.EXTRA_TEXT, context)
                }
                startActivity(Intent.createChooser(intent, "Выбери внешнюю модель"))
            }
            .show()
    }


    /**
     * Endpoint and token are entered for this send only and are never persisted.
     * Pressing "Передать" is the per-message consent action.
     */
    private fun configureRelayAndSend() {
        val context = store.exportRecent()
        if (context.isBlank()) {
            Toast.makeText(this, "История пока пуста", Toast.LENGTH_SHORT).show()
            return
        }
        val endpoint = EditText(this).apply {
            hint = "https://твой-сервер/v1/messages"
            setSingleLine(true)
        }
        val token = EditText(this).apply {
            hint = "Bearer token (только на время отправки)"
            inputType = 129
            setSingleLine(true)
        }
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 8, 28, 0)
            addView(endpoint)
            addView(token, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 })
        }
        AlertDialog.Builder(this)
            .setTitle("Настроить HTTPS-релей")
            .setMessage("Будут переданы последние " + store.recent().size + " сообщений (" + context.length + " символов). Ниже — начало передаваемого текста:\\n\\n" + context.take(800) + (if (context.length > 800) "…" else "") + "\\n\\nУкажи адрес своего совместимого SOFA-LINK сервера и временный токен. Значения не сохраняются. Нажатие «Передать» разрешает эту отправку.")
            .setView(fields)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Передать") { _, _ ->
                sendThroughRelay(endpoint.text.toString().trim(), token.text.toString(), context)
            }
            .show()
    }

    private fun sendThroughRelay(endpoint: String, token: String, context: String) {
        val approval = SofaRelayTransport.newApprovalReference()
        val created = OffsetDateTime.now(ZoneOffset.UTC)
        val envelope = SofaLinkEnvelope(
            protocol = "SOFA-LINK/1.0",
            messageId = UUID.randomUUID().toString(),
            conversationId = UUID.randomUUID().toString(),
            correlationId = null,
            from = SofaRelayTransport.LOCAL_PEER,
            to = SofaRelayTransport.CLOUD_PEER,
            kind = SofaLinkKind.CHAT_REQUEST,
            createdAt = created.toString(),
            expiresAt = created.plusMinutes(10).toString(),
            privacy = SofaLinkPrivacy.CLOUD_ALLOWED,
            approvalRef = approval,
            payload = mapOf("content_type" to "text/plain", "text" to context)
        )
        runCatching { SofaRelayTransport.validateEndpoint(endpoint) }
            .onFailure {
                Toast.makeText(this, it.message ?: "Неверный адрес релея", Toast.LENGTH_LONG).show()
                return
            }
        Toast.makeText(this, "Отправляю только подтверждённый контекст…", Toast.LENGTH_SHORT).show()
        Thread {
            val result = runCatching {
                SofaRelayTransport().send(endpoint, token, envelope)
            }
            runOnUiThread {
                result.onSuccess { reply ->
                    if (reply.httpStatus in 200..299) {
                        val responseText = reply.responseEnvelope?.payload?.get("text").orEmpty()
                        if (responseText.isNotBlank()) {
                            runCatching { store.add("external", responseText) }
                        }
                        refreshTranscript()
                        Toast.makeText(this, "Релей ответил: HTTP " + reply.httpStatus, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, "Релей отклонил запрос: HTTP " + reply.httpStatus, Toast.LENGTH_LONG).show()
                    }
                }.onFailure {
                    Toast.makeText(this, it.message ?: "Не удалось связаться с релеем", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun openTextFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/*"
        }
        startActivityForResult(intent, REQUEST_OPEN_TEXT)
    }

    @Deprecated("Uses the compatible activity result callback for minSdk 26")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_OPEN_TEXT || resultCode != RESULT_OK) return
        data?.data?.let { importText(it) }
    }

    private fun importText(uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri) ?: error("Файл недоступен")
            val output = ByteArrayOutputStream()
            input.use { stream ->
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_IMPORT_BYTES) { "Файл больше 1 МБ" }
                    output.write(buffer, 0, count)
                }
            }
            val body = output.toString(Charsets.UTF_8.name()).trim()
            require(body.isNotEmpty()) { "Файл пустой" }
            store.add("external", body)
            refreshTranscript()
            Toast.makeText(this, "Ответ импортирован в локальный чат", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, error.message ?: "Не удалось импортировать файл", Toast.LENGTH_LONG).show()
        }
    }

    private fun acceptSharedText(source: Intent?) {
        if (source?.action != Intent.ACTION_SEND) return
        val shared = source.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
        if (!shared.isNullOrEmpty()) {
            runCatching { store.add("external", shared) }
                .onFailure { Toast.makeText(this, "Входящее сообщение слишком большое", Toast.LENGTH_LONG).show() }
        }
    }

    private fun refreshTranscript() {
        val messages = store.recent()
        transcript.text = if (messages.isEmpty()) {
            "Пока пусто. Напиши первое сообщение ниже.\n\nЛокальный чат не вызывает модель автоматически: для обмена с ChatGPT используй передачу контекста, а ответ можно вернуть через импорт файла или системную отправку текста в SOFA."
        } else {
            messages.joinToString("\n\n────────────────\n\n") { item ->
                val (label, marker) = when (item.role) {
                    "user" -> "ТЫ" to "›"
                    "external" -> "ВНЕШНЯЯ МОДЕЛЬ" to "↳"
                    "file" -> "ФАЙЛ" to "▤"
                    else -> "SOFA" to "●"
                }
                "$marker $label\n${item.body}"
            }
        }
        scroll.post {
            scroll.fullScroll(ScrollView.FOCUS_DOWN)
            scroll.requestLayout()
        }
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setTextColor(ink)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(49, 65, 101)))
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 6 }
    }

    companion object {
        private const val REQUEST_OPEN_TEXT = 7101
        private const val MAX_IMPORT_BYTES = 1_048_576
    }
}
