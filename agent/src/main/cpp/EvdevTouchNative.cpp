#include <jni.h>
#include <linux/input.h>
#include <android/log.h>
#include <fcntl.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <dirent.h>

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <mutex>
#include <optional>
#include <sstream>
#include <string>
#include <vector>

namespace {

constexpr const char* kTag = "AutoDroidX-Evdev";
constexpr int kTapHoldMicros = 8000;
constexpr int kTouchSlot = 0;

constexpr size_t kBitsPerLong = sizeof(unsigned long) * 8;
constexpr size_t kEventBitsLength = (EV_MAX / kBitsPerLong) + 1;
constexpr size_t kAbsBitsLength = (ABS_MAX / kBitsPerLong) + 1;
constexpr size_t kKeyBitsLength = (KEY_MAX / kBitsPerLong) + 1;
constexpr size_t kPropBitsLength = (INPUT_PROP_MAX / kBitsPerLong) + 1;

struct EvdevTouchDevice {
    std::string path;
    std::string name;
    int minX = 0;
    int maxX = 0;
    int minY = 0;
    int maxY = 0;
    bool hasMtSlot = false;
    bool hasTrackingId = false;
    bool hasBtnTouch = false;
    bool hasBtnToolFinger = false;
    bool hasAbsX = false;
    bool hasAbsY = false;
    bool hasPressure = false;
    bool hasTouchMajor = false;
    bool isDirect = false;
    int score = 0;
};

std::mutex gDeviceMutex;
std::optional<EvdevTouchDevice> gCachedDevice;

bool testBit(int bit, const unsigned long* bits, size_t length) {
    const size_t index = static_cast<size_t>(bit) / kBitsPerLong;
    if (index >= length) {
        return false;
    }
    return (bits[index] & (1UL << (static_cast<size_t>(bit) % kBitsPerLong))) != 0;
}

void logError(const char* message, const std::string& extra = "") {
    if (extra.empty()) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "%s errno=%d (%s)", message, errno, strerror(errno));
    } else {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "%s %s errno=%d (%s)", message, extra.c_str(), errno, strerror(errno));
    }
}

bool emitEvent(int fd, uint16_t type, uint16_t code, int32_t value) {
    input_event event{};
    event.type = type;
    event.code = code;
    event.value = value;
    return write(fd, &event, sizeof(event)) == sizeof(event);
}

bool emitSync(int fd) {
    return emitEvent(fd, EV_SYN, SYN_REPORT, 0);
}

std::string formatDevice(const EvdevTouchDevice& device) {
    std::ostringstream out;
    out
        << "path=" << device.path
        << ";name=" << device.name
        << ";rangeX=" << device.minX << ".." << device.maxX
        << ";rangeY=" << device.minY << ".." << device.maxY
        << ";direct=" << (device.isDirect ? "true" : "false")
        << ";slot=" << (device.hasMtSlot ? "true" : "false")
        << ";tracking=" << (device.hasTrackingId ? "true" : "false")
        << ";btnTouch=" << (device.hasBtnTouch ? "true" : "false")
        << ";btnToolFinger=" << (device.hasBtnToolFinger ? "true" : "false")
        << ";absXY=" << ((device.hasAbsX && device.hasAbsY) ? "true" : "false")
        << ";pressure=" << (device.hasPressure ? "true" : "false")
        << ";touchMajor=" << (device.hasTouchMajor ? "true" : "false")
        << ";score=" << device.score;
    return out.str();
}

std::optional<EvdevTouchDevice> probeEventDevice(const std::string& path) {
    const int fd = open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        return std::nullopt;
    }

    unsigned long eventBits[kEventBitsLength] = {};
    unsigned long absBits[kAbsBitsLength] = {};
    unsigned long keyBits[kKeyBitsLength] = {};
    unsigned long propBits[kPropBitsLength] = {};

    const bool eventOk = ioctl(fd, EVIOCGBIT(0, sizeof(eventBits)), eventBits) >= 0;
    const bool absOk = ioctl(fd, EVIOCGBIT(EV_ABS, sizeof(absBits)), absBits) >= 0;
    const bool keyOk = ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(keyBits)), keyBits) >= 0;
    const bool propOk = ioctl(fd, EVIOCGPROP(sizeof(propBits)), propBits) >= 0;

    if (!eventOk || !absOk || !keyOk) {
        close(fd);
        return std::nullopt;
    }

    if (!testBit(EV_ABS, eventBits, kEventBitsLength)) {
        close(fd);
        return std::nullopt;
    }

    const bool hasMtX = testBit(ABS_MT_POSITION_X, absBits, kAbsBitsLength);
    const bool hasMtY = testBit(ABS_MT_POSITION_Y, absBits, kAbsBitsLength);
    const bool hasSlot = testBit(ABS_MT_SLOT, absBits, kAbsBitsLength);
    const bool hasTrackingId = testBit(ABS_MT_TRACKING_ID, absBits, kAbsBitsLength);
    if (!hasMtX || !hasMtY || !hasSlot || !hasTrackingId) {
        close(fd);
        return std::nullopt;
    }

    input_absinfo absXInfo{};
    input_absinfo absYInfo{};
    if (ioctl(fd, EVIOCGABS(ABS_MT_POSITION_X), &absXInfo) < 0 ||
        ioctl(fd, EVIOCGABS(ABS_MT_POSITION_Y), &absYInfo) < 0) {
        close(fd);
        return std::nullopt;
    }

    char nameBuffer[256] = {};
    if (ioctl(fd, EVIOCGNAME(sizeof(nameBuffer)), nameBuffer) < 0) {
        std::strncpy(nameBuffer, "unknown", sizeof(nameBuffer) - 1);
    }

    EvdevTouchDevice device;
    device.path = path;
    device.name = nameBuffer;
    device.minX = absXInfo.minimum;
    device.maxX = absXInfo.maximum;
    device.minY = absYInfo.minimum;
    device.maxY = absYInfo.maximum;
    device.hasMtSlot = hasSlot;
    device.hasTrackingId = hasTrackingId;
    device.hasBtnTouch = testBit(BTN_TOUCH, keyBits, kKeyBitsLength);
    device.hasBtnToolFinger = testBit(BTN_TOOL_FINGER, keyBits, kKeyBitsLength);
    device.hasAbsX = testBit(ABS_X, absBits, kAbsBitsLength);
    device.hasAbsY = testBit(ABS_Y, absBits, kAbsBitsLength);
    device.hasPressure = testBit(ABS_PRESSURE, absBits, kAbsBitsLength);
    device.hasTouchMajor = testBit(ABS_MT_TOUCH_MAJOR, absBits, kAbsBitsLength);
    device.isDirect = propOk && testBit(INPUT_PROP_DIRECT, propBits, kPropBitsLength);

    int score = 0;
    if (device.isDirect) {
        score += 1000;
    }
    if (device.hasBtnTouch) {
        score += 200;
    }
    if (device.hasBtnToolFinger) {
        score += 80;
    }
    if (device.hasAbsX && device.hasAbsY) {
        score += 50;
    }
    if (device.hasPressure) {
        score += 20;
    }
    if (device.hasTouchMajor) {
        score += 10;
    }

    std::string loweredName = device.name;
    std::transform(loweredName.begin(), loweredName.end(), loweredName.begin(), ::tolower);
    if (loweredName.find("touch") != std::string::npos) {
        score += 80;
    }
    if (loweredName.find("screen") != std::string::npos) {
        score += 30;
    }
    if (loweredName.find("sec") != std::string::npos) {
        score += 10;
    }
    if (loweredName.find("fingerprint") != std::string::npos ||
        loweredName.find("stylus") != std::string::npos ||
        loweredName.find("pen") != std::string::npos) {
        score -= 200;
    }

    device.score = score;
    close(fd);
    return device;
}

std::optional<EvdevTouchDevice> discoverTouchDeviceLocked() {
    if (gCachedDevice.has_value()) {
        return gCachedDevice;
    }

    DIR* dir = opendir("/dev/input");
    if (dir == nullptr) {
        logError("open /dev/input failed");
        return std::nullopt;
    }

    std::vector<EvdevTouchDevice> candidates;
    while (dirent* entry = readdir(dir)) {
        if (std::strncmp(entry->d_name, "event", 5) != 0) {
            continue;
        }
        std::string path = std::string("/dev/input/") + entry->d_name;
        auto device = probeEventDevice(path);
        if (device.has_value()) {
            candidates.push_back(*device);
        }
    }
    closedir(dir);

    if (candidates.empty()) {
        return std::nullopt;
    }

    auto best = std::max_element(
        candidates.begin(),
        candidates.end(),
        [](const EvdevTouchDevice& left, const EvdevTouchDevice& right) {
            if (left.score != right.score) {
                return left.score < right.score;
            }
            return left.path > right.path;
        }
    );

    gCachedDevice = *best;
    return gCachedDevice;
}

int mapAxis(int value, int displayMax, int rawMin, int rawMax) {
    if (displayMax <= 1) {
        return rawMin;
    }
    const long long clamped = std::max(0, std::min(value, displayMax - 1));
    const long long rawRange = static_cast<long long>(rawMax) - rawMin;
    return static_cast<int>(rawMin + (clamped * rawRange) / (displayMax - 1));
}

bool tapDeviceLocked(
    const EvdevTouchDevice& device,
    int x,
    int y,
    int displayWidth,
    int displayHeight
) {
    const int fd = open(device.path.c_str(), O_RDWR | O_CLOEXEC);
    if (fd < 0) {
        logError("open touch device failed", device.path);
        return false;
    }

    const int rawX = mapAxis(x, displayWidth, device.minX, device.maxX);
    const int rawY = mapAxis(y, displayHeight, device.minY, device.maxY);
    const int trackingId = static_cast<int>((getpid() & 0x7fff) + (x & 0xff) + ((y & 0xff) << 8));

    const bool downOk =
        emitEvent(fd, EV_ABS, ABS_MT_SLOT, kTouchSlot) &&
        emitEvent(fd, EV_ABS, ABS_MT_TRACKING_ID, trackingId) &&
        emitEvent(fd, EV_ABS, ABS_MT_POSITION_X, rawX) &&
        emitEvent(fd, EV_ABS, ABS_MT_POSITION_Y, rawY) &&
        (!device.hasTouchMajor || emitEvent(fd, EV_ABS, ABS_MT_TOUCH_MAJOR, 5)) &&
        (!device.hasPressure || emitEvent(fd, EV_ABS, ABS_PRESSURE, 1)) &&
        (!device.hasAbsX || emitEvent(fd, EV_ABS, ABS_X, rawX)) &&
        (!device.hasAbsY || emitEvent(fd, EV_ABS, ABS_Y, rawY)) &&
        (!device.hasBtnTouch || emitEvent(fd, EV_KEY, BTN_TOUCH, 1)) &&
        (!device.hasBtnToolFinger || emitEvent(fd, EV_KEY, BTN_TOOL_FINGER, 1)) &&
        emitSync(fd);

    if (!downOk) {
        logError("evdev touch down failed", device.path);
        close(fd);
        return false;
    }

    usleep(kTapHoldMicros);

    const bool upOk =
        emitEvent(fd, EV_ABS, ABS_MT_SLOT, kTouchSlot) &&
        emitEvent(fd, EV_ABS, ABS_MT_TRACKING_ID, -1) &&
        (!device.hasTouchMajor || emitEvent(fd, EV_ABS, ABS_MT_TOUCH_MAJOR, 0)) &&
        (!device.hasPressure || emitEvent(fd, EV_ABS, ABS_PRESSURE, 0)) &&
        (!device.hasBtnTouch || emitEvent(fd, EV_KEY, BTN_TOUCH, 0)) &&
        (!device.hasBtnToolFinger || emitEvent(fd, EV_KEY, BTN_TOOL_FINGER, 0)) &&
        emitSync(fd);

    if (!upOk) {
        logError("evdev touch up failed", device.path);
        close(fd);
        return false;
    }

    close(fd);
    return true;
}

jstring newNullableString(JNIEnv* env, const std::optional<std::string>& value) {
    if (!value.has_value()) {
        return nullptr;
    }
    return env->NewStringUTF(value->c_str());
}

}  // namespace

extern "C"
JNIEXPORT jstring JNICALL
Java_com_dazecake_autodroidx_loader_JNI_evdevDescribeTouchDevice(
    JNIEnv* env,
    jobject
) {
    std::lock_guard<std::mutex> guard(gDeviceMutex);
    auto device = discoverTouchDeviceLocked();
    if (!device.has_value()) {
        return nullptr;
    }
    return env->NewStringUTF(formatDevice(*device).c_str());
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_dazecake_autodroidx_loader_JNI_evdevTap(
    JNIEnv* env,
    jobject,
    jint x,
    jint y,
    jint displayWidth,
    jint displayHeight
) {
    std::lock_guard<std::mutex> guard(gDeviceMutex);
    auto device = discoverTouchDeviceLocked();
    if (!device.has_value()) {
        return nullptr;
    }
    if (displayWidth <= 0 || displayHeight <= 0) {
        return nullptr;
    }
    if (!tapDeviceLocked(*device, x, y, displayWidth, displayHeight)) {
        return nullptr;
    }

    std::ostringstream detail;
    detail
        << formatDevice(*device)
        << ";screen=" << x << "," << y
        << ";display=" << displayWidth << "x" << displayHeight;
    return env->NewStringUTF(detail.str().c_str());
}
