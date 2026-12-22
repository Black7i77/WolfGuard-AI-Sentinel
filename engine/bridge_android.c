#include <jni.h>
#include "_cgo_export.h"
JNIEXPORT jboolean JNICALL Java_studio_wolf_sentinel_Guard_attachTun(JNIEnv *env,jclass cls,jint fd,jstring rules){
 const char *r=(*env)->GetStringUTFChars(env,rules,NULL);
 if(!r) return JNI_FALSE;
 int ok=WGStart(fd,(char*)r);
 (*env)->ReleaseStringUTFChars(env,rules,r);
 return ok?JNI_TRUE:JNI_FALSE;
}
JNIEXPORT void JNICALL Java_studio_wolf_sentinel_Guard_detachTun(JNIEnv *env,jclass cls){WGStop();}
JNIEXPORT jstring JNICALL Java_studio_wolf_sentinel_Guard_snapshot(JNIEnv *env,jclass cls){
 char *text=WGStats();
 jstring j=(*env)->NewStringUTF(env,text);
 free(text);
 return j;
}
JNIEXPORT jstring JNICALL Java_studio_wolf_sentinel_Guard_inspect(JNIEnv *env,jclass cls,jstring command){
 const char *cmd=(*env)->GetStringUTFChars(env,command,NULL);
 if(!cmd)return NULL;
 char *s=WGInspect((char*)cmd);
 (*env)->ReleaseStringUTFChars(env,command,cmd);
 jstring result=(*env)->NewStringUTF(env,s);
 free(s);
 return result;
}
JNIEXPORT jboolean JNICALL Java_studio_wolf_sentinel_Guard_checkRules(JNIEnv *env,jclass cls,jstring rules){
 const char *r=(*env)->GetStringUTFChars(env,rules,NULL);
 if(!r)return JNI_FALSE;
 int ok=WGCheck((char*)r);
 (*env)->ReleaseStringUTFChars(env,rules,r);
 return ok?JNI_TRUE:JNI_FALSE;
}
