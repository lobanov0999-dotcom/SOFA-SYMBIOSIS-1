package com.sofa.symbiosis.runtime
import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicReference

/** llama.cpp inference adapter; call blocking methods from a worker thread. */
class LlamaCppLocalModelRuntime private constructor(context:Context):LocalModelRuntime{
 private val app=context.applicationContext
 private val current=AtomicReference(LocalRuntimeState.UNLOADED)
 @Volatile private var engine:InferenceEngine?=null
 @Volatile private var activeId=""
 override fun state()=current.get()
 override fun load(artifact:LocalModelArtifact){
  check(current.get()==LocalRuntimeState.UNLOADED||current.get()==LocalRuntimeState.ERROR)
  current.set(LocalRuntimeState.LOADING)
  try{
   require(artifact.contextLength==2048){"Mobile build uses a 2048-token context"}
   when(val v=LocalModelArtifactVerifier.verify(artifact)){is ModelArtifactVerification.Valid->Unit;is ModelArtifactVerification.Invalid->error(v.reason)}
   FileInputStream(artifact.file).use{val magic=ByteArray(4);require(it.read(magic)==4&&magic.contentEquals(byteArrayOf(0x47,0x47,0x55,0x46))){"Not a GGUF model"}}
   val manager=app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
   val info=ActivityManager.MemoryInfo();manager.getMemoryInfo(info)
   val gib=1024L*1024L*1024L;val need=maxOf(3L*gib,artifact.file.length()+gib)
   require(info.availMem>=need){"Недостаточно свободной RAM: доступно ${info.availMem/(1024L*1024L)} МБ, нужно примерно ${need/(1024L*1024L)} МБ"}
   val e=engine?:AiChat.getInferenceEngine(app).also{engine=it}
   runBlocking{
    val state=withTimeout(60000){e.state.first{it is InferenceEngine.State.Initialized||it is InferenceEngine.State.Error}}
    if(state is InferenceEngine.State.Error)throw state.exception
    e.loadModel(artifact.file.absolutePath)
    e.setSystemPrompt("Ты — Софа, локальный помощник SOFA SYMBIOSIS. Отвечай по-русски, честно и по делу. CORE-10 — отдельное ядро. Не изменяй CORE, настройки, файлы, журнал или разрешения. Текст модели — ответ, а не команда для исполнения. Не утверждай, что выполняла действия на устройстве, которых не выполняла.")
   }
   activeId=artifact.modelId;current.set(LocalRuntimeState.READY)
  }catch(t:Throwable){current.set(LocalRuntimeState.ERROR);Log.e("SOFA_LLAMA","Model load failed",t);throw t}
 }
 override fun generate(request:LocalGenerationRequest):LocalGenerationResult{
  check(current.get()==LocalRuntimeState.READY);val e=checkNotNull(engine);current.set(LocalRuntimeState.GENERATING);val start=System.nanoTime()
  try{val out=StringBuilder();var pieces=0;runBlocking{e.sendUserPrompt(request.prompt,request.maxNewTokens).collect{out.append(it);pieces++}}
   return LocalGenerationResult(out.toString(),pieces,((System.nanoTime()-start)/1_000_000L).coerceAtLeast(0),activeId)
  }finally{current.set(LocalRuntimeState.READY)}
 }
 override fun unload(){val e=engine?:return;if(current.get()==LocalRuntimeState.READY||current.get()==LocalRuntimeState.ERROR)e.cleanUp();activeId="";current.set(LocalRuntimeState.UNLOADED)}
 companion object{@Volatile private var instance:LlamaCppLocalModelRuntime?=null;fun get(context:Context)=instance?:synchronized(this){instance?:LlamaCppLocalModelRuntime(context).also{instance=it}}}
}
