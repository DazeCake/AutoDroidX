#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cassert>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <fstream>
#include <limits>
#include <memory>
#include <mutex>
#include <sstream>
#include <stdexcept>
#include <string>
#include <thread>
#include <unordered_map>
#include <utility>
#include <vector>

#include <ScriptX/ScriptX.h>
#include "android/log.h"
#include "jenny_fusion_proxies.h"

namespace {

constexpr char kLogTag[] = "AutoDroidX-Script";
constexpr char kBridgeClassName[] = "com/dazecake/autodroidx/script/ScriptHostJvmBridge";
constexpr char kLifecycleComplete[] = "complete";
constexpr char kLifecycleCancel[] = "cancel";
constexpr char kLifecycleFail[] = "fail";
constexpr char kControlExitPrefix[] = "__adx_control_exit__:";
constexpr char kControlCancelPrefix[] = "__adx_control_cancel__:";

struct FacadeExport {
  std::string namespace_name;
  std::string export_name;
  std::string command;
};

struct LuaRuntimeRecord {
  jlong handle = 0;
  std::string script_id;
  std::string entry_path;
  std::string source_code;
  std::string facade_manifest;
  std::vector<FacadeExport> exports;
  bool loaded = false;
  bool running = false;
  bool cancel_requested = false;
  bool exit_requested = false;
  bool cancel_from_script = false;
  std::string finish_detail;
  std::thread worker;
  std::mutex mutex;
  std::condition_variable condition;
};

struct RuntimeExecutionState {
  std::shared_ptr<LuaRuntimeRecord> runtime;
  std::vector<std::unique_ptr<script::Global<script::Function>>> dispose_callbacks;
};

enum class RuntimeOutcome {
  kCompleted,
  kCancelled,
  kFailed,
};

std::atomic<jlong> g_next_runtime_handle{1};
std::mutex g_runtime_mutex;
std::unordered_map<jlong, std::shared_ptr<LuaRuntimeRecord>> g_runtimes;
JavaVM* g_java_vm = nullptr;
jclass g_bridge_class = nullptr;

void logInfo(const std::string& message) {
  __android_log_write(ANDROID_LOG_INFO, kLogTag, message.c_str());
}

void logError(const std::string& message) {
  __android_log_write(ANDROID_LOG_ERROR, kLogTag, message.c_str());
}

class ScopedEnv {
 public:
  ScopedEnv() {
    if (g_java_vm == nullptr) {
      throw std::runtime_error("JavaVM is unavailable");
    }
    if (g_java_vm->GetEnv(reinterpret_cast<void**>(&env_), JNI_VERSION_1_6) == JNI_OK) {
      return;
    }
    if (g_java_vm->AttachCurrentThread(&env_, nullptr) != JNI_OK) {
      throw std::runtime_error("Failed to attach JNI thread");
    }
    detach_ = true;
  }

  ~ScopedEnv() {
    if (detach_) {
      g_java_vm->DetachCurrentThread();
    }
  }

  JNIEnv* get() const {
    return env_;
  }

 private:
  JNIEnv* env_ = nullptr;
  bool detach_ = false;
};

std::shared_ptr<LuaRuntimeRecord> requireRuntime(jlong handle) {
  std::lock_guard<std::mutex> lock(g_runtime_mutex);
  auto it = g_runtimes.find(handle);
  if (it == g_runtimes.end()) {
    throw std::runtime_error("Unknown Lua runtime handle");
  }
  return it->second;
}

std::string jstringToStdString(JNIEnv* env, jstring value) {
  if (value == nullptr) {
    return "";
  }
  const char* chars = env->GetStringUTFChars(value, nullptr);
  std::string result = chars != nullptr ? chars : "";
  if (chars != nullptr) {
    env->ReleaseStringUTFChars(value, chars);
  }
  return result;
}

bool hasControlPrefix(const std::string& value, const char* prefix) {
  return value.rfind(prefix, 0) == 0;
}

std::string stripControlPrefix(const std::string& value, const char* prefix) {
  return hasControlPrefix(value, prefix) ? value.substr(std::char_traits<char>::length(prefix)) : value;
}

std::vector<std::string> split(const std::string& value, char separator) {
  std::vector<std::string> parts;
  std::stringstream stream(value);
  std::string item;
  while (std::getline(stream, item, separator)) {
    parts.push_back(item);
  }
  return parts;
}

std::string trimTrailingNewlines(std::string value) {
  while (!value.empty() && (value.back() == '\n' || value.back() == '\r')) {
    value.pop_back();
  }
  return value;
}

std::string readTextFile(const std::string& path) {
  std::ifstream input(path, std::ios::in | std::ios::binary);
  if (!input) {
    throw std::runtime_error("Failed to open script entry: " + path);
  }
  std::ostringstream buffer;
  buffer << input.rdbuf();
  return buffer.str();
}

std::string parentDirectory(const std::string& path) {
  const auto slash = path.find_last_of('/');
  if (slash == std::string::npos) {
    return ".";
  }
  if (slash == 0) {
    return "/";
  }
  return path.substr(0, slash);
}

std::vector<FacadeExport> parseFacadeManifest(const std::string& manifest) {
  std::vector<FacadeExport> exports;
  std::stringstream stream(manifest);
  std::string line;
  while (std::getline(stream, line)) {
    line = trimTrailingNewlines(line);
    if (line.empty() || line.rfind("version\t", 0) == 0) {
      continue;
    }
    const auto fields = split(line, '\t');
    if (fields.size() < 3) {
      continue;
    }
    exports.push_back(FacadeExport{
        .namespace_name = fields[0],
        .export_name = fields[1],
        .command = fields[2],
    });
  }
  return exports;
}

std::string scriptValueSummary(const script::Local<script::Value>& value) {
  if (value.isNull()) {
    return "";
  }
  if (value.isString()) {
    return value.asString().toString();
  }
  if (value.isBoolean()) {
    return value.asBoolean().value() ? "true" : "false";
  }
  if (value.isNumber()) {
    const double number = value.asNumber().toDouble();
    std::ostringstream stream;
    if (std::floor(number) == number &&
        number <= static_cast<double>(std::numeric_limits<int64_t>::max()) &&
        number >= static_cast<double>(std::numeric_limits<int64_t>::min())) {
      stream << static_cast<int64_t>(number);
    } else {
      stream << number;
    }
    return stream.str();
  }
  return "[value]";
}

jobject boxBoolean(JNIEnv* env, bool value) {
  jclass boolean_class = env->FindClass("java/lang/Boolean");
  jmethodID value_of = env->GetStaticMethodID(boolean_class, "valueOf", "(Z)Ljava/lang/Boolean;");
  jobject boxed = env->CallStaticObjectMethod(boolean_class, value_of, static_cast<jboolean>(value));
  env->DeleteLocalRef(boolean_class);
  return boxed;
}

jobject boxLong(JNIEnv* env, int64_t value) {
  jclass long_class = env->FindClass("java/lang/Long");
  jmethodID value_of = env->GetStaticMethodID(long_class, "valueOf", "(J)Ljava/lang/Long;");
  jobject boxed = env->CallStaticObjectMethod(long_class, value_of, static_cast<jlong>(value));
  env->DeleteLocalRef(long_class);
  return boxed;
}

jobject boxDouble(JNIEnv* env, double value) {
  jclass double_class = env->FindClass("java/lang/Double");
  jmethodID value_of = env->GetStaticMethodID(double_class, "valueOf", "(D)Ljava/lang/Double;");
  jobject boxed = env->CallStaticObjectMethod(double_class, value_of, static_cast<jdouble>(value));
  env->DeleteLocalRef(double_class);
  return boxed;
}

bool isNumericKeysSequential(const std::vector<std::string>& keys) {
  if (keys.empty()) {
    return false;
  }
  std::vector<int> indexes;
  indexes.reserve(keys.size());
  for (const auto& key : keys) {
    try {
      indexes.push_back(std::stoi(key));
    } catch (const std::exception&) {
      return false;
    }
  }
  std::sort(indexes.begin(), indexes.end());
  for (size_t i = 0; i < indexes.size(); ++i) {
    if (indexes[i] != static_cast<int>(i + 1)) {
      return false;
    }
  }
  return true;
}

jobject scriptValueToJava(JNIEnv* env, const script::Local<script::Value>& value);

jobject scriptObjectToJavaMap(JNIEnv* env, const script::Local<script::Object>& object) {
  jclass map_class = env->FindClass("java/util/LinkedHashMap");
  jmethodID ctor = env->GetMethodID(map_class, "<init>", "()V");
  jmethodID put = env->GetMethodID(
      map_class,
      "put",
      "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;");
  jobject map = env->NewObject(map_class, ctor);
  for (const auto& key : object.getKeyNames()) {
    jstring java_key = env->NewStringUTF(key.c_str());
    jobject java_value = scriptValueToJava(env, object.get(key));
    env->CallObjectMethod(map, put, java_key, java_value);
    if (java_value != nullptr) {
      env->DeleteLocalRef(java_value);
    }
    env->DeleteLocalRef(java_key);
  }
  env->DeleteLocalRef(map_class);
  return map;
}

jobject scriptArrayToJavaList(JNIEnv* env, const script::Local<script::Array>& array) {
  jclass list_class = env->FindClass("java/util/ArrayList");
  jmethodID ctor = env->GetMethodID(list_class, "<init>", "()V");
  jmethodID add = env->GetMethodID(list_class, "add", "(Ljava/lang/Object;)Z");
  jobject list = env->NewObject(list_class, ctor);
  for (size_t index = 0; index < array.size(); ++index) {
    jobject element = scriptValueToJava(env, array.get(index));
    env->CallBooleanMethod(list, add, element);
    if (element != nullptr) {
      env->DeleteLocalRef(element);
    }
  }
  env->DeleteLocalRef(list_class);
  return list;
}

jobject scriptValueToJava(JNIEnv* env, const script::Local<script::Value>& value) {
  if (value.isNull()) {
    return nullptr;
  }
  if (value.isString()) {
    const auto text = value.asString().toString();
    return env->NewStringUTF(text.c_str());
  }
  if (value.isBoolean()) {
    return boxBoolean(env, value.asBoolean().value());
  }
  if (value.isNumber()) {
    const double number = value.asNumber().toDouble();
    if (std::floor(number) == number &&
        number <= static_cast<double>(std::numeric_limits<int64_t>::max()) &&
        number >= static_cast<double>(std::numeric_limits<int64_t>::min())) {
      return boxLong(env, static_cast<int64_t>(number));
    }
    return boxDouble(env, number);
  }
  if (value.isFunction()) {
    throw std::runtime_error("Script bridge does not support function payloads");
  }
  if (value.isObject()) {
    const auto object = value.asObject();
    const auto keys = object.getKeyNames();
    if (isNumericKeysSequential(keys)) {
      return scriptArrayToJavaList(env, value.asArray());
    }
    return scriptObjectToJavaMap(env, object);
  }
  return nullptr;
}

script::Local<script::Value> javaValueToScript(
    JNIEnv* env,
    script::ScriptEngine* engine,
    jobject value);

script::Local<script::Value> javaMapToScriptObject(
    JNIEnv* env,
    script::ScriptEngine* engine,
    jobject map_value) {
  auto object = script::Object::newObject();
  jclass map_class = env->FindClass("java/util/Map");
  jmethodID entry_set = env->GetMethodID(map_class, "entrySet", "()Ljava/util/Set;");
  jobject entries = env->CallObjectMethod(map_value, entry_set);
  jclass set_class = env->FindClass("java/util/Set");
  jmethodID iterator = env->GetMethodID(set_class, "iterator", "()Ljava/util/Iterator;");
  jobject iterator_value = env->CallObjectMethod(entries, iterator);
  jclass iterator_class = env->FindClass("java/util/Iterator");
  jmethodID has_next = env->GetMethodID(iterator_class, "hasNext", "()Z");
  jmethodID next = env->GetMethodID(iterator_class, "next", "()Ljava/lang/Object;");
  jclass entry_class = env->FindClass("java/util/Map$Entry");
  jmethodID get_key = env->GetMethodID(entry_class, "getKey", "()Ljava/lang/Object;");
  jmethodID get_value = env->GetMethodID(entry_class, "getValue", "()Ljava/lang/Object;");
  while (env->CallBooleanMethod(iterator_value, has_next) == JNI_TRUE) {
    jobject entry = env->CallObjectMethod(iterator_value, next);
    jobject key_object = env->CallObjectMethod(entry, get_key);
    jobject entry_value = env->CallObjectMethod(entry, get_value);
    auto key = jstringToStdString(env, static_cast<jstring>(key_object));
    object.set(key, javaValueToScript(env, engine, entry_value));
    if (entry_value != nullptr) {
      env->DeleteLocalRef(entry_value);
    }
    if (key_object != nullptr) {
      env->DeleteLocalRef(key_object);
    }
    env->DeleteLocalRef(entry);
  }
  env->DeleteLocalRef(entry_class);
  env->DeleteLocalRef(iterator_class);
  env->DeleteLocalRef(iterator_value);
  env->DeleteLocalRef(set_class);
  env->DeleteLocalRef(entries);
  env->DeleteLocalRef(map_class);
  return object;
}

script::Local<script::Value> javaListToScriptArray(
    JNIEnv* env,
    script::ScriptEngine* engine,
    jobject list_value) {
  jclass list_class = env->FindClass("java/util/List");
  jmethodID size_method = env->GetMethodID(list_class, "size", "()I");
  jmethodID get_method = env->GetMethodID(list_class, "get", "(I)Ljava/lang/Object;");
  const jint size = env->CallIntMethod(list_value, size_method);
  auto array = script::Array::newArray(static_cast<size_t>(size));
  for (jint index = 0; index < size; ++index) {
    jobject entry = env->CallObjectMethod(list_value, get_method, index);
    array.set(static_cast<size_t>(index), javaValueToScript(env, engine, entry));
    if (entry != nullptr) {
      env->DeleteLocalRef(entry);
    }
  }
  env->DeleteLocalRef(list_class);
  return array;
}

script::Local<script::Value> javaValueToScript(
    JNIEnv* env,
    script::ScriptEngine* engine,
    jobject value) {
  if (value == nullptr) {
    return {};
  }
  jclass string_class = env->FindClass("java/lang/String");
  jclass boolean_class = env->FindClass("java/lang/Boolean");
  jclass number_class = env->FindClass("java/lang/Number");
  jclass map_class = env->FindClass("java/util/Map");
  jclass list_class = env->FindClass("java/util/List");
  if (env->IsInstanceOf(value, string_class) == JNI_TRUE) {
    auto result = script::String::newString(jstringToStdString(env, static_cast<jstring>(value)));
    env->DeleteLocalRef(list_class);
    env->DeleteLocalRef(map_class);
    env->DeleteLocalRef(number_class);
    env->DeleteLocalRef(boolean_class);
    env->DeleteLocalRef(string_class);
    return result;
  }
  if (env->IsInstanceOf(value, boolean_class) == JNI_TRUE) {
    jmethodID boolean_value = env->GetMethodID(boolean_class, "booleanValue", "()Z");
    auto result = script::Boolean::newBoolean(env->CallBooleanMethod(value, boolean_value) == JNI_TRUE);
    env->DeleteLocalRef(list_class);
    env->DeleteLocalRef(map_class);
    env->DeleteLocalRef(number_class);
    env->DeleteLocalRef(boolean_class);
    env->DeleteLocalRef(string_class);
    return result;
  }
  if (env->IsInstanceOf(value, number_class) == JNI_TRUE) {
    jmethodID double_value = env->GetMethodID(number_class, "doubleValue", "()D");
    auto result = script::Number::newNumber(env->CallDoubleMethod(value, double_value));
    env->DeleteLocalRef(list_class);
    env->DeleteLocalRef(map_class);
    env->DeleteLocalRef(number_class);
    env->DeleteLocalRef(boolean_class);
    env->DeleteLocalRef(string_class);
    return result;
  }
  if (env->IsInstanceOf(value, map_class) == JNI_TRUE) {
    auto result = javaMapToScriptObject(env, engine, value);
    env->DeleteLocalRef(list_class);
    env->DeleteLocalRef(map_class);
    env->DeleteLocalRef(number_class);
    env->DeleteLocalRef(boolean_class);
    env->DeleteLocalRef(string_class);
    return result;
  }
  if (env->IsInstanceOf(value, list_class) == JNI_TRUE) {
    auto result = javaListToScriptArray(env, engine, value);
    env->DeleteLocalRef(list_class);
    env->DeleteLocalRef(map_class);
    env->DeleteLocalRef(number_class);
    env->DeleteLocalRef(boolean_class);
    env->DeleteLocalRef(string_class);
    return result;
  }
  auto result = script::String::newString("[unsupported]");
  env->DeleteLocalRef(list_class);
  env->DeleteLocalRef(map_class);
  env->DeleteLocalRef(number_class);
  env->DeleteLocalRef(boolean_class);
  env->DeleteLocalRef(string_class);
  return result;
}

script::Local<script::Value> invokeHostValue(
    jlong handle,
    const std::string& namespace_name,
    const std::string& method_name,
    const script::Local<script::Value>& payload,
    script::ScriptEngine* engine) {
  ScopedEnv scoped_env;
  JNIEnv* env = scoped_env.get();
  if (g_bridge_class == nullptr) {
    throw std::runtime_error("Failed to find ScriptHostJvmBridge");
  }
  jmethodID invoke_method = env->GetStaticMethodID(
      g_bridge_class,
      "invokeValue",
      "(JLjava/lang/String;Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/Object;");
  if (invoke_method == nullptr) {
    throw std::runtime_error("Failed to find ScriptHostJvmBridge.invokeValue");
  }
  jstring namespace_value = env->NewStringUTF(namespace_name.c_str());
  jstring method_value = env->NewStringUTF(method_name.c_str());
  jobject payload_value = scriptValueToJava(env, payload);
  jobject result = env->CallStaticObjectMethod(
      g_bridge_class,
      invoke_method,
      handle,
      namespace_value,
      method_value,
      payload_value);
  if (env->ExceptionCheck()) {
    env->ExceptionDescribe();
    env->ExceptionClear();
    if (payload_value != nullptr) {
      env->DeleteLocalRef(payload_value);
    }
    env->DeleteLocalRef(method_value);
    env->DeleteLocalRef(namespace_value);
    throw std::runtime_error("ScriptHostJvmBridge.invokeValue threw");
  }
  auto script_result = javaValueToScript(env, engine, result);
  if (result != nullptr) {
    env->DeleteLocalRef(result);
  }
  if (payload_value != nullptr) {
    env->DeleteLocalRef(payload_value);
  }
  env->DeleteLocalRef(method_value);
  env->DeleteLocalRef(namespace_value);
  return script_result;
}

void notifyLifecycle(jlong handle, const char* method_name, const std::string& detail) {
  try {
    ScopedEnv scoped_env;
    JNIEnv* env = scoped_env.get();
    if (g_bridge_class == nullptr) {
      throw std::runtime_error("Failed to find ScriptHostJvmBridge");
    }
    jmethodID notify_method = env->GetStaticMethodID(
        g_bridge_class,
        method_name,
        "(JLjava/lang/String;)V");
    if (notify_method == nullptr) {
      throw std::runtime_error("Failed to find lifecycle bridge method");
    }
    jstring detail_value = env->NewStringUTF(detail.c_str());
    env->CallStaticVoidMethod(g_bridge_class, notify_method, handle, detail_value);
    if (env->ExceptionCheck()) {
      env->ExceptionDescribe();
      env->ExceptionClear();
      env->DeleteLocalRef(detail_value);
      throw std::runtime_error("Script lifecycle bridge callback threw");
    }
    env->DeleteLocalRef(detail_value);
  } catch (const std::exception& error) {
    logError(error.what());
  }
}

int64_t elapsedRealtimeMs() {
  ScopedEnv scoped_env;
  JNIEnv* env = scoped_env.get();
  jclass system_clock_class = env->FindClass("android/os/SystemClock");
  if (system_clock_class == nullptr) {
    throw std::runtime_error("Failed to find android.os.SystemClock");
  }
  jmethodID elapsed_realtime_method = env->GetStaticMethodID(system_clock_class, "elapsedRealtime", "()J");
  if (elapsed_realtime_method == nullptr) {
    env->DeleteLocalRef(system_clock_class);
    throw std::runtime_error("Failed to find SystemClock.elapsedRealtime");
  }
  const auto value = static_cast<int64_t>(
      env->CallStaticLongMethod(system_clock_class, elapsed_realtime_method));
  if (env->ExceptionCheck()) {
    env->ExceptionDescribe();
    env->ExceptionClear();
    env->DeleteLocalRef(system_clock_class);
    throw std::runtime_error("SystemClock.elapsedRealtime threw");
  }
  env->DeleteLocalRef(system_clock_class);
  return value;
}

script::Local<script::Object> ensureNamespace(
    script::ScriptEngine* engine,
    const std::string& namespace_name) {
  const auto parts = split(namespace_name, '.');
  auto root_value = engine->get(parts.front());
  script::Local<script::Object> cursor =
      (root_value.isNull() || !root_value.isObject()) ? script::Object::newObject()
                                                      : root_value.asObject();
  if (root_value.isNull() || !root_value.isObject()) {
    engine->set(parts.front(), cursor);
  }
  for (size_t index = 1; index < parts.size(); ++index) {
    const auto& part = parts[index];
    auto existing = cursor.get(part);
    if (existing.isNull() || !existing.isObject()) {
      auto created = script::Object::newObject();
      cursor.set(part, created);
      cursor = created;
    } else {
      cursor = existing.asObject();
    }
  }
  return cursor;
}

void installEntrySearchPath(script::ScriptEngine* engine, const std::string& entry_path) {
  engine->set("__adx_entry_dir", parentDirectory(entry_path));
  engine->eval(
      "package.path = __adx_entry_dir .. '/?.lua;' .. __adx_entry_dir .. '/?/init.lua;' .. package.path");
}

void runDisposeCallbacks(
    const std::shared_ptr<RuntimeExecutionState>& state,
    script::ScriptEngine* engine) {
  for (const auto& callback : state->dispose_callbacks) {
    try {
      callback->get().call();
    } catch (const script::Exception& error) {
      logError(std::string("dispose callback failed: ") + error.message());
    }
  }
}

void runAndReleaseDisposeCallbacks(
    const std::shared_ptr<RuntimeExecutionState>& state,
    script::ScriptEngine* engine) {
  runDisposeCallbacks(state, engine);
  state->dispose_callbacks.clear();
}

void installScriptApi(
    const std::shared_ptr<RuntimeExecutionState>& execution,
    script::ScriptEngine* engine) {
  auto script_namespace = ensureNamespace(engine, "adx.script");

  script_namespace.set("id", script::Function::newFunction([execution](const script::Arguments&) {
    return script::String::newString(execution->runtime->script_id);
  }));

  script_namespace.set("metadata", script::Function::newFunction([execution](const script::Arguments&) {
    auto metadata = script::Object::newObject();
    metadata.set("id", execution->runtime->script_id);
    metadata.set("entryPath", execution->runtime->entry_path);
    metadata.set("engine", "scriptx-lua");
    metadata.set("backend", "lua");
    return metadata;
  }));

  script_namespace.set("describe", script::Function::newFunction([execution](const script::Arguments& args) {
    return invokeHostValue(execution->runtime->handle, "adx.script", "describe", {}, args.engine());
  }));

  script_namespace.set("state", script::Function::newFunction([execution](const script::Arguments& args) {
    return invokeHostValue(execution->runtime->handle, "adx.script", "state", {}, args.engine());
  }));

  script_namespace.set("log", script::Function::newFunction([execution](const script::Arguments& args) {
    auto payload = script::Object::newObject();
    payload.set("level", args.size() > 0 ? scriptValueSummary(args[0]) : "info");
    payload.set("message", args.size() > 1 ? scriptValueSummary(args[1]) : "");
    return invokeHostValue(execution->runtime->handle, "adx.script", "log", payload, args.engine());
  }));

  script_namespace.set("now_ms", script::Function::newFunction([](const script::Arguments&) {
    return script::Number::newNumber(elapsedRealtimeMs());
  }));

  script_namespace.set("is_cancelled", script::Function::newFunction([execution](const script::Arguments&) {
    std::lock_guard<std::mutex> lock(execution->runtime->mutex);
    return script::Boolean::newBoolean(execution->runtime->cancel_requested);
  }));

  script_namespace.set("sleep", script::Function::newFunction([execution](const script::Arguments& args) {
    const int64_t duration_ms =
        args.size() > 0 && !args[0].isNull() ? args[0].asNumber().toInt64() : 0;
    std::unique_lock<std::mutex> lock(execution->runtime->mutex);
    execution->runtime->condition.wait_for(
        lock,
        std::chrono::milliseconds(std::max<int64_t>(0, duration_ms)),
        [&execution] {
          return execution->runtime->cancel_requested || execution->runtime->exit_requested;
        });
    if (execution->runtime->cancel_requested) {
      throw script::Exception(std::string(kControlCancelPrefix) + "cancelled_during_sleep");
    }
    return script::Boolean::newBoolean(true);
  }));

  script_namespace.set("on_dispose", script::Function::newFunction([execution](const script::Arguments& args) {
    if (args.size() == 0 || args[0].isNull() || !args[0].isFunction()) {
      throw script::Exception("adx.script.on_dispose requires a function");
    }
    execution->dispose_callbacks.push_back(
        std::make_unique<script::Global<script::Function>>(args[0].asFunction()));
    return script::Boolean::newBoolean(true);
  }));

  script_namespace.set("exit", script::Function::newFunction([execution](const script::Arguments& args) -> script::Local<script::Value> {
    const auto detail = args.size() > 0 ? scriptValueSummary(args[0]) : "completed_by_script";
    {
      std::lock_guard<std::mutex> lock(execution->runtime->mutex);
      execution->runtime->exit_requested = true;
      execution->runtime->finish_detail = detail;
    }
    execution->runtime->condition.notify_all();
    throw script::Exception(std::string(kControlExitPrefix) + detail);
  }));

  script_namespace.set("cancel", script::Function::newFunction([execution](const script::Arguments& args) -> script::Local<script::Value> {
    const auto detail = args.size() > 0 ? scriptValueSummary(args[0]) : "cancelled_by_script";
    {
      std::lock_guard<std::mutex> lock(execution->runtime->mutex);
      execution->runtime->cancel_requested = true;
      execution->runtime->cancel_from_script = true;
      execution->runtime->exit_requested = true;
      execution->runtime->finish_detail = detail;
    }
    execution->runtime->condition.notify_all();
    throw script::Exception(std::string(kControlCancelPrefix) + detail);
  }));
}

void installFacadeExports(
    const std::shared_ptr<RuntimeExecutionState>& execution,
    script::ScriptEngine* engine) {
  for (const auto& export_item : execution->runtime->exports) {
    auto namespace_object = ensureNamespace(engine, export_item.namespace_name);
    namespace_object.set(
        export_item.export_name,
        script::Function::newFunction(
            [execution, export_item](const script::Arguments& args) -> script::Local<script::Value> {
              auto payload = args.size() > 0 ? args[0] : script::Local<script::Value>();
              return invokeHostValue(
                  execution->runtime->handle,
                  export_item.namespace_name,
                  export_item.export_name,
                  payload,
                  args.engine());
            }));
  }
}

RuntimeOutcome finalizeOutcomeForReturn(const std::shared_ptr<LuaRuntimeRecord>& runtime, std::string* detail) {
  std::lock_guard<std::mutex> lock(runtime->mutex);
  if (runtime->cancel_requested) {
    if (detail->empty()) {
      *detail = runtime->cancel_from_script ? "cancelled_by_script" : "cancelled_by_host";
    }
    return RuntimeOutcome::kCancelled;
  }
  if (runtime->exit_requested && detail->empty()) {
    *detail = runtime->finish_detail.empty() ? "completed_by_script" : runtime->finish_detail;
  }
  if (detail->empty()) {
    *detail = "completed";
  }
  return RuntimeOutcome::kCompleted;
}

void runLuaRuntime(const std::shared_ptr<LuaRuntimeRecord>& runtime) {
  RuntimeOutcome outcome = RuntimeOutcome::kCompleted;
  std::string detail;
  auto execution = std::make_shared<RuntimeExecutionState>();
  execution->runtime = runtime;

  try {
    auto engine = std::shared_ptr<script::ScriptEngine>{
        new script::ScriptEngineImpl(),
        script::ScriptEngine::Deleter()};
    {
      script::EngineScope scope(engine.get());
      try {
        installEntrySearchPath(engine.get(), runtime->entry_path);
        installScriptApi(execution, engine.get());
        installFacadeExports(execution, engine.get());
        engine->eval(runtime->source_code, runtime->entry_path);
        auto main_value = engine->get("main");
        if (!main_value.isNull() && main_value.isFunction()) {
          main_value.asFunction().call();
        }
        runAndReleaseDisposeCallbacks(execution, engine.get());
        outcome = finalizeOutcomeForReturn(runtime, &detail);
      } catch (const script::Exception& error) {
        detail = error.message();
        if (hasControlPrefix(detail, kControlExitPrefix)) {
          detail = stripControlPrefix(detail, kControlExitPrefix);
          runAndReleaseDisposeCallbacks(execution, engine.get());
          outcome = RuntimeOutcome::kCompleted;
        } else if (hasControlPrefix(detail, kControlCancelPrefix)) {
          detail = stripControlPrefix(detail, kControlCancelPrefix);
          runAndReleaseDisposeCallbacks(execution, engine.get());
          outcome = RuntimeOutcome::kCancelled;
        } else {
          runAndReleaseDisposeCallbacks(execution, engine.get());
          outcome = RuntimeOutcome::kFailed;
        }
      } catch (const std::exception& error) {
        detail = error.what();
        runAndReleaseDisposeCallbacks(execution, engine.get());
        outcome = RuntimeOutcome::kFailed;
      }
      execution->dispose_callbacks.clear();
      engine.reset();
    }
  } catch (const std::exception& error) {
    detail = error.what();
    outcome = RuntimeOutcome::kFailed;
  }

  {
    std::lock_guard<std::mutex> lock(runtime->mutex);
    runtime->running = false;
    if (!detail.empty()) {
      runtime->finish_detail = detail;
    }
  }
  runtime->condition.notify_all();

  switch (outcome) {
    case RuntimeOutcome::kCompleted:
      notifyLifecycle(runtime->handle, kLifecycleComplete, detail.empty() ? "completed" : detail);
      break;
    case RuntimeOutcome::kCancelled:
      notifyLifecycle(runtime->handle, kLifecycleCancel, detail.empty() ? "cancelled" : detail);
      break;
    case RuntimeOutcome::kFailed:
      notifyLifecycle(runtime->handle, kLifecycleFail, detail.empty() ? "runtime_failed" : detail);
      break;
  }
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_dazecake_autodroidx_loader_JNI_bootstrap(JNIEnv* env, jobject /* thiz */) {
  std::string summary = "script-loader ready:scriptx-lua";
  return env->NewStringUTF(summary.c_str());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_dazecake_autodroidx_loader_JNI_scriptCreateLuaRuntime(
    JNIEnv* env,
    jobject /* thiz */,
    jstring script_id,
    jstring entry_path) {
  auto runtime = std::make_shared<LuaRuntimeRecord>();
  runtime->handle = g_next_runtime_handle.fetch_add(1);
  runtime->script_id = jstringToStdString(env, script_id);
  runtime->entry_path = jstringToStdString(env, entry_path);
  {
    std::lock_guard<std::mutex> lock(g_runtime_mutex);
    g_runtimes.emplace(runtime->handle, runtime);
  }
  return runtime->handle;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dazecake_autodroidx_loader_JNI_scriptLoadRuntime(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle) {
  try {
    auto runtime = requireRuntime(handle);
    const auto source = readTextFile(runtime->entry_path);
    {
      std::lock_guard<std::mutex> lock(runtime->mutex);
      runtime->source_code = source;
      runtime->loaded = true;
      runtime->finish_detail.clear();
    }
    const auto summary = "lua_runtime_loaded:" + runtime->entry_path;
    return env->NewStringUTF(summary.c_str());
  } catch (const std::exception& error) {
    logError(error.what());
    return nullptr;
  }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dazecake_autodroidx_loader_JNI_scriptInstallFacade(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jstring snapshot_json) {
  try {
    auto runtime = requireRuntime(handle);
    const auto manifest = jstringToStdString(env, snapshot_json);
    const auto exports = parseFacadeManifest(manifest);
    {
      std::lock_guard<std::mutex> lock(runtime->mutex);
      runtime->facade_manifest = manifest;
      runtime->exports = exports;
    }
    const auto summary =
        "lua_facade_installed:" + runtime->script_id + ":" + std::to_string(exports.size());
    return env->NewStringUTF(summary.c_str());
  } catch (const std::exception& error) {
    logError(error.what());
    return nullptr;
  }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dazecake_autodroidx_loader_JNI_scriptStartRuntime(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle) {
  try {
    auto runtime = requireRuntime(handle);
    std::lock_guard<std::mutex> lock(runtime->mutex);
    if (!runtime->loaded) {
      throw std::runtime_error("Lua runtime not loaded");
    }
    if (runtime->running) {
      throw std::runtime_error("Lua runtime already running");
    }
    if (runtime->worker.joinable()) {
      runtime->worker.join();
    }
    runtime->running = true;
    runtime->cancel_requested = false;
    runtime->cancel_from_script = false;
    runtime->exit_requested = false;
    runtime->finish_detail.clear();
    runtime->worker = std::thread([runtime] { runLuaRuntime(runtime); });
    const auto summary = "lua_runtime_started:" + runtime->script_id;
    return env->NewStringUTF(summary.c_str());
  } catch (const std::exception& error) {
    logError(error.what());
    return nullptr;
  }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dazecake_autodroidx_loader_JNI_scriptCancelRuntime(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle) {
  try {
    auto runtime = requireRuntime(handle);
    {
      std::lock_guard<std::mutex> lock(runtime->mutex);
      runtime->cancel_requested = true;
      runtime->finish_detail = "cancelled_by_host";
    }
    runtime->condition.notify_all();
    return JNI_TRUE;
  } catch (const std::exception& error) {
    logError(error.what());
    return JNI_FALSE;
  }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dazecake_autodroidx_loader_JNI_scriptDisposeRuntime(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle) {
  std::shared_ptr<LuaRuntimeRecord> runtime;
  {
    std::lock_guard<std::mutex> lock(g_runtime_mutex);
    auto it = g_runtimes.find(handle);
    if (it == g_runtimes.end()) {
      return JNI_FALSE;
    }
    runtime = it->second;
    g_runtimes.erase(it);
  }
  {
    std::lock_guard<std::mutex> lock(runtime->mutex);
    runtime->cancel_requested = true;
    runtime->exit_requested = true;
  }
  runtime->condition.notify_all();
  if (runtime->worker.joinable()) {
    runtime->worker.join();
  }
  return JNI_TRUE;
}

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void* /* reserved */) {
  JNIEnv* env = nullptr;
  if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
    return -1;
  }
  g_java_vm = vm;
  jclass local_bridge_class = env->FindClass(kBridgeClassName);
  if (local_bridge_class == nullptr) {
    return -1;
  }
  g_bridge_class = static_cast<jclass>(env->NewGlobalRef(local_bridge_class));
  env->DeleteLocalRef(local_bridge_class);
  if (g_bridge_class == nullptr) {
    return -1;
  }
  ::jenny::Env::attachJvm(vm);
  auto ok = jenny::initAllProxies(env);
  assert(ok);
  return JNI_VERSION_1_6;
}

void jennySampleErrorLog(JNIEnv* /* env */, const char* error) {
  __android_log_write(ANDROID_LOG_ERROR, "AutoDroidX-C", error);
}
