#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <bcrypt.h>
#include <wincrypt.h>
#include <jni.h>
#include <jvmti.h>
#include <array>
#include <vector>
#include <mutex>
#include <fstream>
#include <stdexcept>
#include <cstring>
#include <string>
#include <filesystem>
#pragma comment(lib,"bcrypt.lib")
#pragma comment(lib,"crypt32.lib")
static JavaVM* transcenVM=nullptr;
static jvmtiEnv* transcenTI=nullptr;
static jclass transcenWeaver=nullptr;
static jmethodID transcenWeaveMethod=nullptr;
static thread_local bool transcenWeaving=false;
static thread_local jvmtiError transcenLastTransform=JVMTI_ERROR_NONE;
static std::mutex transcenMutex;
static std::array<unsigned char,32> transcenKey{};
static bool transcenReady=false;
static BCRYPT_ALG_HANDLE transcenProvider=nullptr;
static BCRYPT_KEY_HANDLE transcenCipherKey=nullptr;
static std::vector<unsigned char> transcenKeyObject;
struct TranscenCell { jweak entity; std::vector<unsigned char> cipher; bool client; ULONGLONG nextAllowed=0; bool activated=false; };
static std::vector<TranscenCell> transcenCells;
static void transcenCheck(NTSTATUS status){if(status<0)throw std::runtime_error("Windows AES-GCM operation failed");}
static void transcenRandom(unsigned char* out,ULONG size){transcenCheck(BCryptGenRandom(nullptr,out,size,BCRYPT_USE_SYSTEM_PREFERRED_RNG));}
static std::vector<unsigned char> transcenCrypt(const std::vector<unsigned char>& input,bool encrypt){
    if(!transcenReady)throw std::runtime_error("Native health key is not initialized");
    if(!transcenCipherKey){
    transcenCheck(BCryptOpenAlgorithmProvider(&transcenProvider,BCRYPT_AES_ALGORITHM,nullptr,0));
    transcenCheck(BCryptSetProperty(transcenProvider,BCRYPT_CHAINING_MODE,(PUCHAR)BCRYPT_CHAIN_MODE_GCM,sizeof(BCRYPT_CHAIN_MODE_GCM),0));
    ULONG objectSize=0,copied=0;transcenCheck(BCryptGetProperty(transcenProvider,BCRYPT_OBJECT_LENGTH,(PUCHAR)&objectSize,sizeof(objectSize),&copied,0));
    transcenKeyObject.resize(objectSize);
    auto plainKey=transcenKey;
    if(!CryptUnprotectMemory(plainKey.data(),32,CRYPTPROTECTMEMORY_SAME_PROCESS))throw std::runtime_error("Native memory key authentication failed");
    transcenCheck(BCryptGenerateSymmetricKey(transcenProvider,&transcenCipherKey,transcenKeyObject.data(),objectSize,plainKey.data(),32,0));
    SecureZeroMemory(plainKey.data(),plainKey.size());
    }
    BCRYPT_AUTHENTICATED_CIPHER_MODE_INFO auth; BCRYPT_INIT_AUTH_MODE_INFO(auth);
    std::array<unsigned char,12> nonce{};std::array<unsigned char,16> tag{};
    if(encrypt)transcenRandom(nonce.data(),nonce.size());
    else {if(input.size()<28)throw std::runtime_error("Invalid native health snapshot");std::memcpy(nonce.data(),input.data(),12);std::memcpy(tag.data(),input.data()+12,16);}
    auth.pbNonce=nonce.data();auth.cbNonce=12;auth.pbTag=tag.data();auth.cbTag=16;
    const unsigned char* source=encrypt?input.data():input.data()+28;
    ULONG size=encrypt?(ULONG)input.size():(ULONG)input.size()-28,used=0;
    std::vector<unsigned char> result(size+(encrypt?28:0));
    NTSTATUS status=encrypt?BCryptEncrypt(transcenCipherKey,(PUCHAR)source,size,&auth,nullptr,0,result.data()+28,size,&used,0):BCryptDecrypt(transcenCipherKey,(PUCHAR)source,size,&auth,nullptr,0,result.data(),size,&used,0);
    transcenCheck(status);
    if(encrypt){std::memcpy(result.data(),nonce.data(),12);std::memcpy(result.data()+12,tag.data(),16);}return result;
}
static TranscenCell* transcenFind(JNIEnv* env,jobject entity){for(auto& cell:transcenCells)if(env->IsSameObject(cell.entity,entity))return &cell;return nullptr;}
static int transcenReadCell(TranscenCell* cell){auto bytes=transcenCrypt(cell->cipher,false);int health=0;if(bytes.size()!=4)throw std::runtime_error("Corrupt native health cell");std::memcpy(&health,bytes.data(),4);SecureZeroMemory(bytes.data(),bytes.size());if(health<0||health>300)throw std::runtime_error("Invalid native health range");return health;}
static void transcenWriteCell(TranscenCell* cell,int health){std::vector<unsigned char> value(4);std::memcpy(value.data(),&health,4);cell->cipher=transcenCrypt(value,true);SecureZeroMemory(value.data(),value.size());}
static void transcenFail(JNIEnv* env,const std::exception& error){env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),error.what());}
extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm,void*){transcenVM=vm;vm->GetEnv((void**)&transcenTI,JVMTI_VERSION_1_2);return JNI_VERSION_1_8;}
extern "C" JNIEXPORT void JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_boot(JNIEnv* env,jclass,jstring file){try{
    std::lock_guard<std::mutex> guard(transcenMutex);if(transcenReady)return;
    const jchar* wide=env->GetStringChars(file,nullptr);std::wstring filename((const wchar_t*)wide,env->GetStringLength(file));env->ReleaseStringChars(file,wide);
    std::ifstream input(std::filesystem::path(filename),std::ios::binary);
    if(input){std::vector<unsigned char> protectedKey((std::istreambuf_iterator<char>(input)),{});DATA_BLOB in{(DWORD)protectedKey.size(),protectedKey.data()},out{};
        if(!CryptUnprotectData(&in,nullptr,nullptr,nullptr,nullptr,CRYPTPROTECT_UI_FORBIDDEN,&out)||out.cbData!=32)throw std::runtime_error("Cannot authenticate saved native key");
        std::memcpy(transcenKey.data(),out.pbData,32);SecureZeroMemory(out.pbData,out.cbData);LocalFree(out.pbData);
    }else{transcenRandom(transcenKey.data(),32);DATA_BLOB in{32,transcenKey.data()},out{};
        if(!CryptProtectData(&in,L"LessierTranscen native health",nullptr,nullptr,nullptr,CRYPTPROTECT_UI_FORBIDDEN,&out))throw std::runtime_error("Cannot seal native health key");
        std::ofstream output(std::filesystem::path(filename),std::ios::binary);output.write((char*)out.pbData,out.cbData);LocalFree(out.pbData);if(!output)throw std::runtime_error("Cannot save native health key");
    }
    if(!CryptProtectMemory(transcenKey.data(),32,CRYPTPROTECTMEMORY_SAME_PROCESS))throw std::runtime_error("Cannot protect native memory key");transcenReady=true;
}catch(const std::exception& error){transcenFail(env,error);}}
extern "C" JNIEXPORT void JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_create(JNIEnv* env,jclass,jobject entity,jboolean client){try{std::lock_guard<std::mutex> guard(transcenMutex);if(transcenFind(env,entity))return;
    for(auto i=transcenCells.begin();i!=transcenCells.end();)if(env->IsSameObject(i->entity,nullptr)){env->DeleteWeakGlobalRef(i->entity);i=transcenCells.erase(i);}else++i;
    transcenCells.push_back({env->NewWeakGlobalRef(entity),{},client!=0});transcenWriteCell(&transcenCells.back(),300);
}catch(const std::exception& error){transcenFail(env,error);}}
extern "C" JNIEXPORT jint JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_read(JNIEnv* env,jclass,jobject entity){try{std::lock_guard<std::mutex> guard(transcenMutex);auto* cell=transcenFind(env,entity);return cell?transcenReadCell(cell):300;}catch(const std::exception& error){transcenFail(env,error);return 0;}}
extern "C" JNIEXPORT jboolean JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_consume(JNIEnv* env,jclass,jobject entity,jfloat amount){try{std::lock_guard<std::mutex> guard(transcenMutex);auto* cell=transcenFind(env,entity);if(!cell||cell->client||!(amount>=1)||GetTickCount64()<cell->nextAllowed)return false;int value=transcenReadCell(cell);if(value<=0)return false;transcenWriteCell(cell,value-1);cell->nextAllowed=GetTickCount64()+250;return true;}catch(const std::exception& error){transcenFail(env,error);return false;}}
extern "C" JNIEXPORT void JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_mirror(JNIEnv* env,jclass,jobject entity,jint value){try{std::lock_guard<std::mutex> guard(transcenMutex);auto* cell=transcenFind(env,entity);if(cell&&cell->client)transcenWriteCell(cell,value<0?0:value>300?300:value);}catch(const std::exception& error){transcenFail(env,error);}}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_save(JNIEnv* env,jclass,jobject entity,jlong most,jlong least){try{std::lock_guard<std::mutex> guard(transcenMutex);auto* cell=transcenFind(env,entity);if(!cell)return nullptr;std::vector<unsigned char> plain(24);int hp=transcenReadCell(cell),magic=0x4c545631;std::memcpy(plain.data(),&most,8);std::memcpy(plain.data()+8,&least,8);std::memcpy(plain.data()+16,&hp,4);std::memcpy(plain.data()+20,&magic,4);auto cipher=transcenCrypt(plain,true);SecureZeroMemory(plain.data(),plain.size());jbyteArray out=env->NewByteArray(cipher.size());env->SetByteArrayRegion(out,0,cipher.size(),(jbyte*)cipher.data());return out;}catch(const std::exception& error){transcenFail(env,error);return nullptr;}}
extern "C" JNIEXPORT jboolean JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_restore(JNIEnv* env,jclass,jobject entity,jbyteArray snapshot,jlong most,jlong least){std::lock_guard<std::mutex> guard(transcenMutex);auto* cell=transcenFind(env,entity);if(!cell||cell->client||cell->activated)return false;try{std::vector<unsigned char> cipher(env->GetArrayLength(snapshot));env->GetByteArrayRegion(snapshot,0,cipher.size(),(jbyte*)cipher.data());auto plain=transcenCrypt(cipher,false);int hp=0,magic=0;if(plain.size()!=24)throw std::runtime_error("Bad snapshot");std::memcpy(&hp,plain.data()+16,4);std::memcpy(&magic,plain.data()+20,4);if(std::memcmp(plain.data(),&most,8)||std::memcmp(plain.data()+8,&least,8)||magic!=0x4c545631||hp<0||hp>300)throw std::runtime_error("Snapshot identity mismatch");transcenWriteCell(cell,hp);SecureZeroMemory(plain.data(),plain.size());return true;}catch(...){try{transcenWriteCell(cell,0);}catch(...){}return false;}}
static void JNICALL transcenClassHook(jvmtiEnv* ti,JNIEnv* env,jclass type,jobject loader,const char* name,jobject,jint size,const unsigned char* bytes,jint* outSize,unsigned char** out){
    if(transcenWeaving||!transcenWeaver||!name)return;
    if(!std::strncmp(name,"java/",5)||!std::strncmp(name,"jdk/",4)||!std::strncmp(name,"sun/",4)||!std::strncmp(name,"org/objectweb/",14)||!std::strncmp(name,"org/spongepowered/",17)||!std::strncmp(name,"cpw/",4)||!std::strncmp(name,"net/minecraftforge/",19)||!std::strncmp(name,"com/mojang/",11))return;
    if(!std::strncmp(name,"com/example/lessiertranscen/nativecore/",38))return;
    transcenWeaving=true;
    jbyteArray data=env->NewByteArray(size);if(data){env->SetByteArrayRegion(data,0,size,(jbyte*)bytes);auto result=(jbyteArray)env->CallStaticObjectMethod(transcenWeaver,transcenWeaveMethod,loader,type,data);
        if(env->ExceptionCheck()){env->ExceptionDescribe();env->ExceptionClear();}
        else if(result){jsize length=env->GetArrayLength(result);unsigned char* memory=nullptr;if(ti->Allocate(length,&memory)==JVMTI_ERROR_NONE){env->GetByteArrayRegion(result,0,length,(jbyte*)memory);*outSize=length;*out=memory;}env->DeleteLocalRef(result);}env->DeleteLocalRef(data);
    }transcenWeaving=false;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_install(JNIEnv* env,jclass,jclass weaver){
    if(!transcenTI)return false;jvmtiCapabilities caps{},potential{};transcenTI->GetPotentialCapabilities(&potential);if(!potential.can_retransform_classes)return false;caps.can_retransform_classes=1;caps.can_retransform_any_class=potential.can_retransform_any_class;caps.can_generate_all_class_hook_events=potential.can_generate_all_class_hook_events;caps.can_redefine_classes=potential.can_redefine_classes;
    if(transcenTI->AddCapabilities(&caps)!=JVMTI_ERROR_NONE)return false;
    transcenWeaver=(jclass)env->NewGlobalRef(weaver);transcenWeaveMethod=env->GetStaticMethodID(weaver,"transcenWeave","(Ljava/lang/ClassLoader;Ljava/lang/Class;[B)[B");if(!transcenWeaveMethod)return false;
    jvmtiEventCallbacks callbacks{};callbacks.ClassFileLoadHook=transcenClassHook;
    return transcenTI->SetEventCallbacks(&callbacks,sizeof(callbacks))==JVMTI_ERROR_NONE&&transcenTI->SetEventNotificationMode(JVMTI_ENABLE,JVMTI_EVENT_CLASS_FILE_LOAD_HOOK,nullptr)==JVMTI_ERROR_NONE;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_retransform(JNIEnv*,jclass,jclass type){
    if(!transcenTI){transcenLastTransform=JVMTI_ERROR_WRONG_PHASE;return false;}
    jboolean allowed=false;transcenLastTransform=transcenTI->IsModifiableClass(type,&allowed);
    if(transcenLastTransform!=JVMTI_ERROR_NONE)return false;
    if(!allowed){transcenLastTransform=JVMTI_ERROR_UNMODIFIABLE_CLASS;return false;}
    transcenLastTransform=transcenTI->RetransformClasses(1,&type);return transcenLastTransform==JVMTI_ERROR_NONE;
}
extern "C" JNIEXPORT jstring JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_retransformFailure(JNIEnv* env,jclass){
    char* name=nullptr;std::string message="JVMTI code "+std::to_string((int)transcenLastTransform);
    if(transcenTI&&transcenTI->GetErrorName(transcenLastTransform,&name)==JVMTI_ERROR_NONE&&name){message+=" (";message+=name;message+=")";transcenTI->Deallocate((unsigned char*)name);}
    return env->NewStringUTF(message.c_str());
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_retransformBatch(JNIEnv* env,jclass,jobjectArray input){
    if(!transcenTI||!input)return false;
    std::vector<jclass> classes;
    for(jsize i=0;i<env->GetArrayLength(input);i++){
        auto type=(jclass)env->GetObjectArrayElement(input,i);jboolean allowed=false;
        if(type&&transcenTI->IsModifiableClass(type,&allowed)==JVMTI_ERROR_NONE&&allowed)classes.push_back(type);
        else if(type)env->DeleteLocalRef(type);
    }
    transcenLastTransform=classes.empty()?JVMTI_ERROR_NONE:transcenTI->RetransformClasses((jint)classes.size(),classes.data());
    bool result=transcenLastTransform==JVMTI_ERROR_NONE;
    for(auto type:classes)env->DeleteLocalRef(type);
    return result;
}
extern "C" JNIEXPORT jobjectArray JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_loadedClasses(JNIEnv* env,jclass){
    if(!transcenTI)return nullptr;jint count=0;jclass* classes=nullptr;
    if(transcenTI->GetLoadedClasses(&count,&classes)!=JVMTI_ERROR_NONE)return nullptr;
    auto result=env->NewObjectArray(count,env->FindClass("java/lang/Class"),nullptr);
    for(int i=0;i<count;i++){if(result)env->SetObjectArrayElement(result,i,classes[i]);env->DeleteLocalRef(classes[i]);}
    transcenTI->Deallocate((unsigned char*)classes);return result;
}

extern "C" JNIEXPORT void JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_activate(JNIEnv* env,jclass,jobject entity){std::lock_guard<std::mutex> guard(transcenMutex);auto* cell=transcenFind(env,entity);if(cell)cell->activated=true;}

extern "C" JNIEXPORT jboolean JNICALL Java_com_example_lessiertranscen_nativecore_TranscenNative_redefine(JNIEnv* env,jclass,jclass type,jbyteArray bytes){if(!transcenTI)return false;std::vector<unsigned char> data(env->GetArrayLength(bytes));env->GetByteArrayRegion(bytes,0,data.size(),(jbyte*)data.data());jvmtiClassDefinition definition{type,(jint)data.size(),data.data()};return transcenTI->RedefineClasses(1,&definition)==JVMTI_ERROR_NONE;}
