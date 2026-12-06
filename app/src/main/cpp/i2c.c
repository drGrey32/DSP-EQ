/* Direct access to the C32107 on /dev/i2c-4, slave 0x40 (docs/C32107_DSP.md §1).
 * Write: S addr regHi regLo data... P.  Read: write [0xD0, 0x00, regHi, regLo] (READBACK), STOP, then read len bytes.
 * Every call opens nothing: the fd comes from open(); the caller serialises calls (one thread, see ChipAccess). */
#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#include <errno.h>
#include <string.h>
#include <sys/ioctl.h>
#include <linux/i2c-dev.h>
#include <android/log.h>

#define TAG "SoundstageI2c"

JNIEXPORT jint JNICALL
Java_com_soundstage_dsp_chip_I2cNative_open(JNIEnv *env, jclass cls, jstring jpath, jint addr7) {
    const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
    int fd = open(path, O_RDWR | O_CLOEXEC);
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    if (fd < 0) return -errno;
    if (ioctl(fd, I2C_SLAVE, addr7) < 0) { int e = errno; close(fd); return -e; }
    return fd;
}

JNIEXPORT void JNICALL
Java_com_soundstage_dsp_chip_I2cNative_close(JNIEnv *env, jclass cls, jint fd) {
    if (fd >= 0) close(fd);
}

/* Writes reg (2 bytes, big-endian) followed by data. Returns 0 or -errno. */
JNIEXPORT jint JNICALL
Java_com_soundstage_dsp_chip_I2cNative_write(JNIEnv *env, jclass cls, jint fd, jint reg, jbyteArray jdata) {
    jsize n = jdata ? (*env)->GetArrayLength(env, jdata) : 0;
    if (n > 64) return -EINVAL;
    unsigned char buf[66];
    buf[0] = (unsigned char)((reg >> 8) & 0xFF);
    buf[1] = (unsigned char)(reg & 0xFF);
    if (n > 0) (*env)->GetByteArrayRegion(env, jdata, 0, n, (jbyte *)(buf + 2));
    ssize_t w = write(fd, buf, (size_t)(n + 2));
    if (w != n + 2) { int e = errno ? errno : EIO; __android_log_print(ANDROID_LOG_WARN, TAG, "write 0x%04x: %s", reg, strerror(e)); return -e; }
    return 0;
}

/* READBACK of len bytes at reg. Returns the bytes, or null on failure. */
JNIEXPORT jbyteArray JNICALL
Java_com_soundstage_dsp_chip_I2cNative_read(JNIEnv *env, jclass cls, jint fd, jint reg, jint len) {
    if (len <= 0 || len > 64) return NULL;
    unsigned char cmd[4] = { 0xD0, 0x00, (unsigned char)((reg >> 8) & 0xFF), (unsigned char)(reg & 0xFF) };
    if (write(fd, cmd, 4) != 4) return NULL;
    unsigned char buf[64];
    if (read(fd, buf, (size_t)len) != len) return NULL;
    jbyteArray out = (*env)->NewByteArray(env, len);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, len, (const jbyte *)buf);
    return out;
}
