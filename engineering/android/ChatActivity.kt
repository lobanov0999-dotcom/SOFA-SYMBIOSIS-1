package com.sofa.symbiosis
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.*
import android.speech.tts.TextToSpeech
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import com.sofa.symbiosis.runtime.*
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/** Offline GGUF chat. No cloud fallback and no model-driven tool execution. */
class ChatActivity:Activity(){
 private lateinit var store:LocalStore;private lateinit var transcript:TextView;private lateinit var input:EditText
 private lateinit var status:TextView;private lateinit var send:Button;private lateinit var progress:ProgressBar
 private var tts:TextToSpeech?=null;private var recognizer:SpeechRecognizer?=null
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private val runtime by lazy{LlamaCppLocalModelRuntime.get(applicationContext)}
 private val model by lazy{File(File(filesDir,"models"),"selected.gguf")}
 private val picker=4201;private val audio=4202;private val ink=Color.rgb(235,240,250);private val muted=Color.rgb(164,177,201)
 override fun onCreate(saved:Bundle?){super.onCreate(saved);store=LocalStore(this);tts=TextToSpeech(this){if(it==TextToSpeech.SUCCESS)tts?.language=Locale("ru","RU")};buildUi();refreshStatus()}
 private fun buildUi(){
  val root=LinearLayout(this).apply{orientation=1;setPadding(16,16,16,12);setBackgroundColor(Color.rgb(16,21,34))}
  root.addView(TextView(this).apply{text="Софа · SOFA SYMBIOSIS";textSize=24f;setTextColor(ink)})
  status=TextView(this).apply{textSize=12f;setTextColor(Color.rgb(126,157,255));setPadding(0,6,0,8)};root.addView(status)
  val modelRow=LinearLayout(this).apply{orientation=0}
  modelRow.addView(btn("Выбрать GGUF"){chooseModel()},LinearLayout.LayoutParams(0,-2,1f))
  modelRow.addView(btn("Загрузить"){loadModel()},LinearLayout.LayoutParams(0,-2,1f))
  modelRow.addView(btn("Выгрузить"){unloadModel()},LinearLayout.LayoutParams(0,-2,1f));root.addView(modelRow)
  progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{visibility=android.view.View.GONE};root.addView(progress)
  val scroll=ScrollView(this);transcript=TextView(this).apply{text=store.loadChatMessages(80).joinToString("\n\n"){(r,c)->(if(r=="user")"Ты" else "Софа")+": "+c}.ifBlank{"Выбери GGUF-модель, затем нажми «Загрузить». Без модели доступны только локальные команды."};textSize=15f;setTextColor(ink);setPadding(12,12,12,12)};scroll.addView(transcript);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  input=EditText(this).apply{hint="Напиши сообщение…";setTextColor(ink);setHintTextColor(muted);minLines=2;gravity=Gravity.TOP};root.addView(input)
  val actions=LinearLayout(this).apply{orientation=0};actions.addView(btn("🎙 Голос"){startSpeech()},LinearLayout.LayoutParams(0,-2,1f));send=btn("Отправить"){sendMessage()};actions.addView(send,LinearLayout.LayoutParams(0,-2,1f))
  actions.addView(btn("🔊"){store.loadChatMessages(1).lastOrNull()?.takeIf{it.first=="assistant"}?.let{tts?.speak(it.second,TextToSpeech.QUEUE_FLUSH,null,"sofa-reply")}},LinearLayout.LayoutParams(0,-2,0.6f));root.addView(actions)
  root.addView(btn("Очистить историю"){android.app.AlertDialog.Builder(this).setTitle("Очистить историю?").setMessage("Удалятся только сообщения. Модель и журнал CORE сохранятся.").setNegativeButton("Отмена",null).setPositiveButton("Очистить"){_,_->store.clearChatMessages();transcript.text="История очищена."}.show()})
  setContentView(root)
 }
 private fun btn(label:String,action:()->Unit)=Button(this).apply{text=label;setOnClickListener{action()}}
 private fun chooseModel(){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/octet-stream","application/x-gguf"))},picker)}
 @Deprecated("Document picker result") override fun onActivityResult(req:Int,res:Int,data:Intent?){super.onActivityResult(req,res,data);if(req==picker&&res==RESULT_OK)data?.data?.let(::importModel)}
 private fun importModel(uri:Uri){scope.launch{busy(true,"Импортирую GGUF в приватное хранилище…");try{
  val hash=withContext(Dispatchers.IO){
   val dir=model.parentFile!!;if(!dir.exists()&&!dir.mkdirs())error("Не удалось создать папку модели")
   val size=contentResolver.openAssetFileDescriptor(uri,"r")?.use{it.length}?:-1L
   if(size>0&&dir.usableSpace<size+256L*1024L*1024L)error("Недостаточно свободного места")
   val tmp=File(dir,"selected.gguf.part");val md=MessageDigest.getInstance("SHA-256")
   try{contentResolver.openInputStream(uri)?.use{src->FileOutputStream(tmp).use{dst->
    val magic=ByteArray(4);require(src.read(magic)==4&&magic.contentEquals(byteArrayOf(0x47,0x47,0x55,0x46))){"Выбранный файл не GGUF"}
    dst.write(magic);md.update(magic);val b=ByteArray(1024*1024);while(true){val n=src.read(b);if(n<0)break;dst.write(b,0,n);md.update(b,0,n)};dst.fd.sync()
   }}?:error("Не удалось открыть файл")
   if(model.exists()&&!model.delete())error("Не удалось заменить прежнюю модель")
   if(!tmp.renameTo(model))error("Не удалось сохранить модель")
   md.digest().joinToString(""){"%02x".format(it)}
   }catch(t:Throwable){tmp.delete();throw t}
  }
  store.putValue("model_sha256",hash);refreshStatus();line("Система","Модель импортирована. SHA-256: $hash")
 }catch(e:Exception){line("Система","Импорт не выполнен: ${e.message}")}finally{busy(false)}}}
 private fun artifact()=LocalModelArtifact(model,"user-selected-gguf","imported",store.getValue("model_sha256",""),"user-supplied; license not independently verified",2048)
 private fun loadModel(){if(!model.isFile){chooseModel();return};scope.launch{busy(true,"Проверяю модель и свободную RAM…");try{withContext(Dispatchers.IO){runtime.load(artifact())};line("Система","Локальная нейросеть готова. Облачного резервного режима нет.");refreshStatus()}catch(e:Exception){line("Система","Загрузка не выполнена: ${e.message}");status.text="Модель не загружена"}finally{busy(false)}}}
 private fun unloadModel(){scope.launch{busy(true,"Выгружаю модель…");try{withContext(Dispatchers.IO){runtime.unload()};refreshStatus()}catch(e:Exception){line("Система","Выгрузка: ${e.message}")}finally{busy(false)}}}
 private fun refreshStatus(){status.text=when{runtime.state()==LocalRuntimeState.READY->"Модель загружена · LOCAL";model.isFile->"GGUF: ${model.length()/(1024*1024)} МБ · нажми «Загрузить»";else->"Модель не выбрана · интернет не используется"}}
 private fun sendMessage(){val prompt=input.text.toString().trim();if(prompt.isBlank())return;input.setText("");store.saveChatMessage("user",prompt);line("Ты",prompt)
  if(runtime.state()!=LocalRuntimeState.READY){val reply=localCommand(prompt);store.saveChatMessage("assistant",reply);line("Софа · локальные команды",reply);return}
  scope.launch{send.isEnabled=false;try{val result=withContext(Dispatchers.IO){runtime.generate(LocalGenerationRequest(prompt,384))};val reply=result.text.trim().ifBlank{"Модель не вернула текст."};store.saveChatMessage("assistant",reply);line("Софа · локальная модель",reply);status.text="LOCAL · ${result.elapsedMillis} мс · ${result.generatedTokens} токен-фрагментов"}catch(e:Exception){line("Система","Ошибка генерации: ${e.message}")}finally{send.isEnabled=true}}
 }
 private fun localCommand(p:String)=when{
  p.equals("статус",true)->"CORE-10: ${store.getValue("core_state","0")}\nEMA: ${store.getValue("ema","-1.0")}\nСтратегия: ${store.getValue("strategy","EVENTS")}\nГенеративная модель не загружена."
  p.startsWith("сохранить:",true)->p.substringAfter(":").trim().let{if(it.isBlank())"Добавь текст после двоеточия." else{store.saveNote(it);"Заметка сохранена в локальный журнал."}}
  p.contains("CORE-10",true)||p.contains("ядро",true)->"CORE-10: десять позиций 0–9; переход 0→1→…→9→0; фазовая проекция 3/6/9. Ядро отдельно от генеративной модели."
  else->"Модель не загружена. Я не буду имитировать генеративный ответ. Доступны «статус» и «сохранить: текст»."
 }
 private fun line(who:String,body:String){transcript.append("\n\n$who: $body")}
 private fun busy(v:Boolean,message:String=""){progress.visibility=if(v)android.view.View.VISIBLE else android.view.View.GONE;progress.isIndeterminate=v;send.isEnabled=!v;if(message.isNotBlank())status.text=message}
 private fun startSpeech(){
  if(Build.VERSION.SDK_INT<Build.VERSION_CODES.S||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){Toast.makeText(this,"Локальное распознавание недоступно.",Toast.LENGTH_LONG).show();return}
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),audio);return}
  recognizer?.destroy();recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this).also{r->r.setRecognitionListener(object:RecognitionListener{
   override fun onReadyForSpeech(p:Bundle?){};override fun onBeginningOfSpeech(){};override fun onRmsChanged(v:Float){};override fun onBufferReceived(b:ByteArray?){};override fun onEndOfSpeech(){}
   override fun onError(e:Int){Toast.makeText(this@ChatActivity,"Ошибка локального распознавания: $e",Toast.LENGTH_SHORT).show()}
   override fun onResults(b:Bundle?){val s=b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty();if(s.isNotBlank())input.setText(s)}
   override fun onPartialResults(b:Bundle?){};override fun onEvent(t:Int,b:Bundle?){}
  });r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU");putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)})}
 }
 override fun onRequestPermissionsResult(r:Int,p:Array<out String>,g:IntArray){super.onRequestPermissionsResult(r,p,g);if(r==audio&&g.firstOrNull()==PackageManager.PERMISSION_GRANTED)startSpeech()}
 override fun onDestroy(){recognizer?.cancel();recognizer?.destroy();tts?.shutdown();scope.cancel();store.close();super.onDestroy()}
}
