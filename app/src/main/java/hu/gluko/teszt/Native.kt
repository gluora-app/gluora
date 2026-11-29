package hu.gluko.teszt

/** Bridge to the native Libre 2 core (see src/main/cpp/gluko_jni.cpp). */
object Native {
    init {
        System.loadLibrary("gluko")
    }

    /** 0 = Libre 1, 1 = classic EU Libre 2, 2 = newer ("gen2") Libre 2 / 2 Plus, -1 = unknown. */
    @JvmStatic external fun generation(info: ByteArray): Int
    @JvmStatic external fun wearMinutes(info: ByteArray): Int
    /** Full serial like "E007-0M00ABCDEFG". */
    @JvmStatic external fun serial(uid: ByteArray, info: ByteArray): String

    @JvmStatic external fun scan(uid: ByteArray, info: ByteArray, fram: ByteArray, oldState: ByteArray?, now: Int): ByteArray?
    @JvmStatic external fun stream(uid: ByteArray, info: ByteArray, frame: ByteArray, oldState: ByteArray?, now: Int, plaintext: Boolean): ByteArray?

    @JvmStatic external fun enablePayload(uid: ByteArray, info: ByteArray, code: Int): ByteArray?
    @JvmStatic external fun unlockPayload(uid: ByteArray, info: ByteArray, code: Int, count: Int): ByteArray?

    @JvmStatic external fun g2Open(rootSlot: Int, uid: ByteArray): Int
    @JvmStatic external fun g2Close(session: Int)
    @JvmStatic external fun g2Accept(session: Int, kind: Int, response: ByteArray): Int
    @JvmStatic external fun g2NfcAuthRequest(session: Int, command: Byte, challenge: ByteArray): ByteArray?
    @JvmStatic external fun g2BleAuthRequest(session: Int, command: Byte, input: ByteArray): ByteArray?
    @JvmStatic external fun g2CommandReply(session: Int, response: ByteArray, length: Int): ByteArray?
    @JvmStatic external fun g2ExportMetadata(session: Int, length: Int): ByteArray?
    @JvmStatic external fun g2DecryptNfc(session: Int, first: Int, count: Int, encrypted: ByteArray): ByteArray?
    @JvmStatic external fun g2DecryptBle(session: Int, frame: ByteArray): ByteArray?

    /** Seconds since 2010-01-01 UTC, the epoch the sensor algorithm uses. */
    fun now(): Int = (System.currentTimeMillis() / 1000L - 1262304000L).toInt()
}
