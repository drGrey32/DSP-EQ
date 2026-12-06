# AIDL stubs and the parcelable are called by name from the head-unit service.
-keep class com.syu.ipc.** { *; }
# JNI entry points
-keep class com.soundstage.dsp.chip.I2cNative { native <methods>; }
