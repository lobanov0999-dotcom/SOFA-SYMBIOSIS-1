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
import androidx.work.WorkManager
import com.sofa.symbiosis.gateway.SofaQueueWorker
import com.sofa.symbiosis.gateway.SofaTaskQueue
import java.io.ByteArrayOutputStream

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
        WorkManager.getInstance(applicationContext)
            .getWorkInfosForUniqueWorkLiveData(SofaQueueWorker.UNIQUE_WORK_NAME)
            .observe(this) { infos ->
                if (infos.any { it.state.isFinished }) refreshTranscript()
            }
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
        root.addView(actionButton("Передать контекст внешней модели") { confirmShareConversation() })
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
            .setMessage("Будут переданы последние сообщения локального чата. Передача начнётся только после выбора приложения в системном меню Android.")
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
