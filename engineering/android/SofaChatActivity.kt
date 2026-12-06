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
import com.sofa.symbiosis.gateway.SofaMailboxClient
import com.sofa.symbiosis.gateway.SofaMailboxCredentialStore
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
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
    private var mailboxEndpoint: String? = null
    private var mailboxToken: String? = null
    private var mailboxExecutor: ScheduledExecutorService? = null
    @Volatile private var mailboxPolling = false

    private val bg = Color.rgb(16, 21, 34)
    private val panel = Color.rgb(27, 35, 53)
    private val ink = Color.rgb(235, 240, 250)
    private val muted = Color.rgb(164, 177, 201)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SofaChatStore(this)
        SofaMailboxCredentialStore.load(this)?.let { credentials ->
            mailboxEndpoint = credentials.endpoint
            mailboxToken = credentials.token
        }
        buildUi()
        acceptSharedText(intent)
        refreshTranscript()
    }

    override fun onResume() {
        super.onResume()
        if (::store.isInitialized && ::transcript.isInitialized) { refreshTranscript(); startMailboxPolling() }
    }

    override fun onPause() {
        stopMailboxPolling()
        super.onPause()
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

        scroll = ScrollView(this)
        transcript = TextView(this).apply {
            textSize = 14f
            setTextColor(ink)
            setPadding(14, 14, 14, 14)
            setBackgroundColor(panel)
        }
        scroll.addView(transcript)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        composer = EditText(this).apply {
            hint = "Напиши сообщение…"
            setHintTextColor(muted)
            setTextColor(ink)
            setBackgroundColor(panel)
            setPadding(12, 10, 12, 10)
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP
        }
        root.addView(composer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 })
        root.addView(actionButton("Отправить в локальный чат") { sendLocalMessage() })
        root.addView(actionButton("Включить автообмен с ChatGPT (пока чат открыт)") { configureMailbox() })
        root.addView(actionButton("Отправить ответ Софы через мост") { sendMailboxReply() })
        root.addView(actionButton("Передать контекст через HTTPS-релей") { configureRelayAndSend() })
        root.addView(actionButton("Передать через меню Android") { confirmShareConversation() })
        root.addView(actionButton("Импортировать текстовый файл / ответ") { openTextFile() })
        root.addView(actionButton("← Назад") { finish() })
        setContentView(root)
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


    /**
     * Mobile mailbox mode: poll only while this chat screen is visible.
     * The phone token is persisted encrypted by Android Keystore; polling stops when this screen pauses.
     */
    private fun configureMailbox() {
        val endpoint = EditText(this).apply {
            hint = "https://your-worker.workers.dev"
            setSingleLine(true)
        }
        val token = EditText(this).apply {
            hint = "PHONE_TOKEN"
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
            .setTitle("Автоматический мобильный мост")
            .setMessage("Вставь HTTPS-адрес Cloudflare Worker и отдельный PHONE_TOKEN. Пока открыт этот чат, SOFA будет проверять входящие сообщения каждые 5 секунд. Токен сохраняется в зашифрованном виде через Android Keystore.")
            .setView(fields)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Подключить") { _, _ ->
                runCatching {
                    mailboxEndpoint = SofaMailboxClient.validateBaseUrl(endpoint.text.toString())
                    mailboxToken = token.text.toString().trim().also { require(it.isNotBlank()) { "Нужен PHONE_TOKEN" } }
                    SofaMailboxCredentialStore.save(this, mailboxEndpoint!!, mailboxToken!!)
                    startMailboxPolling()
                }.onFailure {
                    mailboxEndpoint = null
                    mailboxToken = null
                    Toast.makeText(this, it.message ?: "Не удалось настроить мост", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun startMailboxPolling() {
        val endpoint = mailboxEndpoint ?: return
        val token = mailboxToken ?: return
        if (mailboxPolling || isFinishing) return
        mailboxPolling = true
        val executor = Executors.newSingleThreadScheduledExecutor()
        mailboxExecutor = executor
        executor.scheduleWithFixedDelay({
            try {
                val prefs = getSharedPreferences("sofa_mailbox_cursor", MODE_PRIVATE)
                var cursor = prefs.getLong("inbox_after_id", 0L)
                val messages = SofaMailboxClient.poll(endpoint, token, cursor)
                if (messages.isNotEmpty()) {
                    messages.forEach { message ->
                        store.add("external", "ChatGPT → Софа:\\n" + message.text)
                        if (message.id > cursor) cursor = message.id
                    }
                    prefs.edit().putLong("inbox_after_id", cursor).apply()
                    runOnUiThread {
                        refreshTranscript()
                        Toast.makeText(this, "Получено сообщений: " + messages.size, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (error: Exception) {
                // Avoid repeated noisy notifications; the next polling cycle retries.
            }
        }, 0, 5, TimeUnit.SECONDS)
    }

    private fun stopMailboxPolling() {
        mailboxPolling = false
        mailboxExecutor?.shutdownNow()
        mailboxExecutor = null
    }

    private fun sendMailboxReply() {
        val endpoint = mailboxEndpoint
        val token = mailboxToken
        val body = composer.text.toString().trim()
        if (endpoint == null || token == null) {
            Toast.makeText(this, "Сначала включи автообмен", Toast.LENGTH_SHORT).show()
            return
        }
        if (body.isBlank()) {
            Toast.makeText(this, "Напиши ответ Софы в поле сообщения", Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            val result = runCatching { SofaMailboxClient.postReply(endpoint, token, body) }
            runOnUiThread {
                result.onSuccess {
                    runCatching { store.add("sofa", body) }
                    composer.setText("")
                    refreshTranscript()
                    Toast.makeText(this, "Ответ отправлен в ChatGPT", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(this, it.message ?: "Не удалось отправить ответ", Toast.LENGTH_LONG).show()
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
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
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
