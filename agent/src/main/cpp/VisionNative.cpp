#include <jni.h>
#include <cstdlib>
#include <cstdint>

static inline int readColorComponent(const uint8_t* base, int rowStride, int pixelStride, int x, int y, int index) {
    const int offset = y * rowStride + x * pixelStride + index;
    return static_cast<int>(base[offset]);
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_dazecake_autodroidx_loader_JNI_samplePixelRgbaDirect(
        JNIEnv* env,
        jobject /* thiz */,
        jobject buffer,
        jint rowStride,
        jint pixelStride,
        jint x,
        jint y) {
    auto* base = static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
    if (base == nullptr) {
        return -1;
    }
    const int red = readColorComponent(base, rowStride, pixelStride, x, y, 0);
    const int green = readColorComponent(base, rowStride, pixelStride, x, y, 1);
    const int blue = readColorComponent(base, rowStride, pixelStride, x, y, 2);
    return (red << 16) | (green << 8) | blue;
}

extern "C"
JNIEXPORT jlongArray JNICALL
Java_com_dazecake_autodroidx_loader_JNI_findColorRgbaDirect(
        JNIEnv* env,
        jobject /* thiz */,
        jobject buffer,
        jint width,
        jint height,
        jint rowStride,
        jint pixelStride,
        jint left,
        jint top,
        jint right,
        jint bottom,
        jint targetRed,
        jint targetGreen,
        jint targetBlue,
        jint tolerance,
        jint stepX,
        jint stepY) {
    auto* base = static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
    if (base == nullptr) {
        return nullptr;
    }
    const int clampedLeft = left < 0 ? 0 : left;
    const int clampedTop = top < 0 ? 0 : top;
    const int clampedRight = right >= width ? width - 1 : right;
    const int clampedBottom = bottom >= height ? height - 1 : bottom;
    const int strideX = stepX <= 0 ? 1 : stepX;
    const int strideY = stepY <= 0 ? 1 : stepY;
    for (int py = clampedTop; py <= clampedBottom; py += strideY) {
        for (int px = clampedLeft; px <= clampedRight; px += strideX) {
            const int red = readColorComponent(base, rowStride, pixelStride, px, py, 0);
            const int green = readColorComponent(base, rowStride, pixelStride, px, py, 1);
            const int blue = readColorComponent(base, rowStride, pixelStride, px, py, 2);
            if (abs(red - targetRed) <= tolerance &&
                abs(green - targetGreen) <= tolerance &&
                abs(blue - targetBlue) <= tolerance) {
                jlong packed[3];
                packed[0] = static_cast<jlong>(px);
                packed[1] = static_cast<jlong>(py);
                packed[2] = static_cast<jlong>((red << 16) | (green << 8) | blue);
                jlongArray result = env->NewLongArray(3);
                env->SetLongArrayRegion(result, 0, 3, packed);
                return result;
            }
        }
    }
    return nullptr;
}
