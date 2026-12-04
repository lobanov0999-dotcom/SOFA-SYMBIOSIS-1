package com.sofa.symbiosis.runtime
import java.security.MessageDigest
sealed class ModelArtifactVerification{object Valid:ModelArtifactVerification();data class Invalid(val reason:String):ModelArtifactVerification()}
object LocalModelArtifactVerifier{
 fun verify(artifact:LocalModelArtifact):ModelArtifactVerification{
  val f=artifact.file
  if(!f.exists()||!f.isFile||!f.canRead()||f.length()<=0)return ModelArtifactVerification.Invalid("Model file missing or unreadable")
  return try{val md=MessageDigest.getInstance("SHA-256");f.inputStream().buffered(65536).use{input->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;md.update(b,0,n)}}
   val actual=md.digest().joinToString(""){"%02x".format(it)}
   if(actual.equals(artifact.expectedSha256,true))ModelArtifactVerification.Valid else ModelArtifactVerification.Invalid("SHA-256 mismatch")
  }catch(_:Exception){ModelArtifactVerification.Invalid("Unable to verify model file")}
 }
}
