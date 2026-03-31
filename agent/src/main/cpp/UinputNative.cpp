#include <jni.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <android/log.h>
#include <fcntl.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <cerrno>
#include <cstring>
#include <mutex>

namespace {

constexpr const char* kTag = "AutoDroidX-UInput";
constexpr int kTouchSlot = 0;
constexpr int kTapHoldMicros = 6000;

struct UinputDeviceState {
    int fd = -1;
    int width = -1;
    int height = -1;
    int nextTrackingId = 1;
};

UinputDeviceState gDevice;
std::mutex gDeviceMutex;

void logError(const char* message) {
    __android_log_print(ANDROID_LOG_ERROR, kTag, "%s errno=%d (%s)", message, errno, strerror(errno));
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

bool configureAbsAxis(int fd, unsigned long code, int minimum, int maximum) {
    if (ioctl(fd, UI_SET_ABSBIT, code) < 0) {
        return false;
    }
    uinput_abs_setup setup{};
    setup.code = static_cast<__u16>(code);
    setup.absinfo.minimum = minimum;
    setup.absinfo.maximum = maximum;
    return ioctl(fd, UI_ABS_SETUP, &setup) == 0;
}

void destroyLocked() {
    if (gDevice.fd < 0) {
        return;
    }
    ioctl(gDevice.fd, UI_DEV_DESTROY);
    close(gDevice.fd);
    gDevice = UinputDeviceState{};
}

bool createLocked(int width, int height) {
    destroyLocked();

    const int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) {
        logError("open /dev/uinput failed");
        return false;
    }

    if (ioctl(fd, UI_SET_EVBIT, EV_KEY) < 0 ||
        ioctl(fd, UI_SET_KEYBIT, BTN_TOUCH) < 0 ||
        ioctl(fd, UI_SET_EVBIT, EV_ABS) < 0 ||
        ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT) < 0) {
        logError("uinput ioctl setup failed");
        close(fd);
        return false;
    }

    if (!configureAbsAxis(fd, ABS_X, 0, width - 1) ||
        !configureAbsAxis(fd, ABS_Y, 0, height - 1) ||
        !configureAbsAxis(fd, ABS_PRESSURE, 0, 1) ||
        !configureAbsAxis(fd, ABS_MT_SLOT, 0, 9) ||
        !configureAbsAxis(fd, ABS_MT_TOUCH_MAJOR, 0, 15) ||
        !configureAbsAxis(fd, ABS_MT_WIDTH_MAJOR, 0, 15) ||
        !configureAbsAxis(fd, ABS_MT_POSITION_X, 0, width - 1) ||
        !configureAbsAxis(fd, ABS_MT_POSITION_Y, 0, height - 1) ||
        !configureAbsAxis(fd, ABS_MT_TRACKING_ID, 0, 65535)) {
        logError("uinput abs axis setup failed");
        close(fd);
        return false;
    }

    uinput_setup setup{};
    setup.id.bustype = BUS_VIRTUAL;
    setup.id.vendor = 0x18D1;
    setup.id.product = 0xA0D0;
    setup.id.version = 1;
    std::strncpy(setup.name, "AutoDroidX Touch", UINPUT_MAX_NAME_SIZE - 1);

    if (ioctl(fd, UI_DEV_SETUP, &setup) < 0) {
        logError("UI_DEV_SETUP failed");
        close(fd);
        return false;
    }
    if (ioctl(fd, UI_DEV_CREATE) < 0) {
        logError("UI_DEV_CREATE failed");
        close(fd);
        return false;
    }

    usleep(30000);
    gDevice.fd = fd;
    gDevice.width = width;
    gDevice.height = height;
    gDevice.nextTrackingId = 1;
    return true;
}

bool ensureDeviceLocked(int width, int height) {
    if (width <= 0 || height <= 0) {
        return false;
    }
    if (gDevice.fd >= 0 && gDevice.width == width && gDevice.height == height) {
        return true;
    }
    return createLocked(width, height);
}

bool tapLocked(int x, int y, int width, int height) {
    if (!ensureDeviceLocked(width, height)) {
        return false;
    }

    const int fd = gDevice.fd;
    const int trackingId = gDevice.nextTrackingId++;
    const int clampedX = x < 0 ? 0 : (x >= width ? width - 1 : x);
    const int clampedY = y < 0 ? 0 : (y >= height ? height - 1 : y);

    const bool downOk =
        emitEvent(fd, EV_ABS, ABS_MT_SLOT, kTouchSlot) &&
        emitEvent(fd, EV_ABS, ABS_MT_TRACKING_ID, trackingId) &&
        emitEvent(fd, EV_ABS, ABS_MT_TOUCH_MAJOR, 5) &&
        emitEvent(fd, EV_ABS, ABS_MT_WIDTH_MAJOR, 5) &&
        emitEvent(fd, EV_ABS, ABS_MT_POSITION_X, clampedX) &&
        emitEvent(fd, EV_ABS, ABS_MT_POSITION_Y, clampedY) &&
        emitEvent(fd, EV_ABS, ABS_PRESSURE, 1) &&
        emitEvent(fd, EV_ABS, ABS_X, clampedX) &&
        emitEvent(fd, EV_ABS, ABS_Y, clampedY) &&
        emitEvent(fd, EV_KEY, BTN_TOUCH, 1) &&
        emitSync(fd);
    if (!downOk) {
        logError("uinput touch down failed");
        destroyLocked();
        return false;
    }

    usleep(kTapHoldMicros);

    const bool upOk =
        emitEvent(fd, EV_ABS, ABS_MT_SLOT, kTouchSlot) &&
        emitEvent(fd, EV_ABS, ABS_MT_TRACKING_ID, -1) &&
        emitEvent(fd, EV_ABS, ABS_MT_TOUCH_MAJOR, 0) &&
        emitEvent(fd, EV_ABS, ABS_MT_WIDTH_MAJOR, 0) &&
        emitEvent(fd, EV_ABS, ABS_PRESSURE, 0) &&
        emitEvent(fd, EV_KEY, BTN_TOUCH, 0) &&
        emitSync(fd);
    if (!upOk) {
        logError("uinput touch up failed");
        destroyLocked();
        return false;
    }
    return true;
}

}  // namespace

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_dazecake_autodroidx_loader_JNI_uinputPrepare(
        JNIEnv*,
        jobject,
        jint width,
        jint height) {
    std::lock_guard<std::mutex> guard(gDeviceMutex);
    return ensureDeviceLocked(width, height) ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_dazecake_autodroidx_loader_JNI_uinputTap(
        JNIEnv*,
        jobject,
        jint x,
        jint y,
        jint width,
        jint height) {
    std::lock_guard<std::mutex> guard(gDeviceMutex);
    return tapLocked(x, y, width, height) ? JNI_TRUE : JNI_FALSE;
}
