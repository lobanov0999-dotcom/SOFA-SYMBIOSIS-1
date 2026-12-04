package com.sofa.symbiosis.runtime
import java.io.File
data class LocalModelArtifact(val file:File,val modelId:String,val version:String,val expectedSha256:String,val licenseId:String,val contextLength:Int){
 init{require(modelId.isNotBlank());require(version.isNotBlank());require(expectedSha256.matches(Regex("^[a-fA-F0-9]{64}$")));require(licenseId.isNotBlank());require(contextLength in 512..32768)}
}
enum class LocalRuntimeState{UNLOADED,LOADING,READY,GENERATING,ERROR}
data class LocalGenerationRequest(val prompt:String,val maxNewTokens:Int=256,val temperature:Float=0.7f,val topP:Float=0.9f){
 init{require(prompt.isNotBlank()&&prompt.length<=32000);require(maxNewTokens in 1..2048);require(temperature.isFinite()&&temperature in 0f..2f);require(topP.isFinite()&&topP>0f&&topP<=1f)}
}
data class LocalGenerationResult(val text:String,val generatedTokens:Int,val elapsedMillis:Long,val modelId:String)
interface LocalModelRuntime{fun state():LocalRuntimeState;fun load(artifact:LocalModelArtifact);fun generate(request:LocalGenerationRequest):LocalGenerationResult;fun unload()}
