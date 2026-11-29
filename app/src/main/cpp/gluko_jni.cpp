// Glükó – JNI wrapper around Juggluco's independent Libre 2 implementation.
//
// The sensor core in ./libre2 is copied unchanged from Juggluco
// (https://github.com/j-kaltes/Juggluco, Common/src/main/cpp/libre2_imp),
// Copyright (C) 2021- Jaap Korthals Altes, licensed under GPL-3.0-or-later.
// This file is likewise GPL-3.0-or-later.
//
// Time values passed in ("now", "start") are seconds since 2010-01-01 UTC,
// the epoch the Abbott algorithm uses.

#include <jni.h>
#include <array>
#include <cerrno>
#include <cstdint>
#include <cstring>
#include <fcntl.h>
#include <memory>
#include <mutex>
#include <span>
#include <string>
#include <unistd.h>
#include <vector>

#include "libre2/processing/activation.hpp"
#include "libre2/processing/ble_processing.hpp"
#include "libre2/gen2/legacy.hpp"

namespace ar = libre2_processing;

namespace {

using Bytes = std::vector<std::uint8_t>;

Bytes read(JNIEnv *env, jbyteArray a) {
    Bytes out;
    if (!a) return out;
    const jsize n = env->GetArrayLength(a);
    out.resize(size_t(n));
    if (n) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte *>(out.data()));
    return out;
}

jbyteArray make(JNIEnv *env, const std::uint8_t *data, size_t n) {
    jbyteArray out = env->NewByteArray(jsize(n));
    if (out && n) env->SetByteArrayRegion(out, 0, jsize(n), reinterpret_cast<const jbyte *>(data));
    return out;
}

template <size_t N>
jbyteArray make(JNIEnv *env, const std::array<std::uint8_t, N> &a) {
    return make(env, a.data(), N);
}

void put32(Bytes &b, std::int32_t v) {
    const auto u = std::uint32_t(v);
    b.push_back(std::uint8_t(u));
    b.push_back(std::uint8_t(u >> 8));
    b.push_back(std::uint8_t(u >> 16));
    b.push_back(std::uint8_t(u >> 24));
}

bool state_ok(std::span<const std::uint8_t> state, unsigned wear) {
    if (state.size() != ar::state_size || !ar::valid_state(state)) return false;
    const auto *config = state.data() + ar::state_header_size;
    return ar::read_state_u32(config) != 0 && ar::read_state_u16(config + 0x14) == wear;
}

// Result layout (little endian int32 each), followed by history and the state:
//  0 ok(1)            1 glucose mg/dL      2 quality (0 = good)   3 sensor minute
//  4 trend (0..5)     5 rate*100 mg/dL/min 6 rate quality         7 range category
//  8 phase (NFC only, else -1)             9 sensor age minutes (NFC only, else -1)
// 10 activation start (s since 2010)       11 history count n
// then n * {minute, glucose, quality},
// then the minute-by-minute trend: reference minute, count m, m * {minute, glucose mg/dL},
// then the 15 minute history of this read: count k, k * {minute, glucose mg/dL},
// then state_size bytes of state.
jbyteArray pack(JNIEnv *env, const ar::PersistentState &state, int phase, int age, const ar::NumericResult *numeric) {
    const auto r = ar::read_persisted_result(std::span<const std::uint8_t, ar::state_size>(state));
    const unsigned n = std::min<unsigned>(r.history_count, r.history.size());
    Bytes b;
    b.reserve(48 + 12 * n + state.size());
    put32(b, 1);
    put32(b, r.glucose);
    put32(b, r.quality);
    put32(b, r.minute);
    put32(b, std::int32_t(r.trend));
    put32(b, r.rate_hundredths);
    put32(b, r.rate_quality);
    put32(b, std::int32_t(r.range_category));
    put32(b, phase);
    put32(b, age);
    put32(b, std::int32_t(ar::read_state_u32(state.data() + ar::state_header_size)));
    put32(b, std::int32_t(n));
    for (unsigned i = 0; i < n; ++i) {
        put32(b, r.history[i].minute);
        put32(b, r.history[i].glucose);
        put32(b, r.history[i].quality);
    }
    // Last 16 minutes, one value per minute where the sensor sent a raw record.
    const unsigned minute = ar::read_state_u16(state.data() + ar::state_header_size + 0x10);
    put32(b, std::int32_t(minute));
    std::vector<std::pair<int, int>> trend;
    if (numeric) {
        const unsigned count = std::min(minute, 16u);
        const int first = minute < 16 ? 1 : int(minute) - 15;
        for (unsigned i = 0; i < count; ++i) {
            const float g = numeric->trend_glucose[i];
            if (numeric->trend_raw[5 * i + 4] == 0 && g >= 39.f && g <= 501.f) trend.emplace_back(first + int(i), int(g + 0.5f));
        }
    }
    put32(b, std::int32_t(trend.size()));
    for (auto [m, g] : trend) { put32(b, m); put32(b, g); }
    // Full 15 minute history of this read (up to 8 hours on NFC), smoothed and corrected like the
    // reported history. The persisted history above only grows with the values processed so far.
    std::vector<std::pair<int, int>> full;
    if (numeric) {
        const int first = std::max(1, int(minute / 15) - 31);
        for (int i = 0; i < 32; ++i) {
            const auto &f = numeric->filtered_history[i];
            const float g = f.glucose + numeric->history_correction[i];
            if (f.status == 0 && f.glucose > 0.f && g >= 39.f && g <= 501.f) full.emplace_back((first + i) * 15, int(g + 0.5f));
        }
    }
    put32(b, std::int32_t(full.size()));
    for (auto [m, g] : full) { put32(b, m); put32(b, g); }
    b.insert(b.end(), state.begin(), state.end());
    return make(env, b.data(), b.size());
}

// Gen2 (newer sensors) protocol singleton, as in Juggluco's gen2_jni.cpp.
bool secure_random(void *, uint8_t out[L2G2_RANDOM_BYTES]) {
    int fd;
    do { fd = open("/dev/urandom", O_RDONLY | O_CLOEXEC); } while (fd < 0 && errno == EINTR);
    if (fd < 0) return false;
    size_t off = 0;
    while (off < L2G2_RANDOM_BYTES) {
        const auto c = ::read(fd, out + off, L2G2_RANDOM_BYTES - off);
        if (c < 0 && errno == EINTR) continue;
        if (c <= 0) { close(fd); return false; }
        off += size_t(c);
    }
    close(fd);
    return true;
}
std::mutex g2_mutex;
libre2_gen2::LegacyProtocol &g2() {
    static libre2_gen2::LegacyProtocol p(secure_random);
    return p;
}
jint g2_control(JNIEnv *env, libre2_gen2::P1Operation op, jint arg, jbyteArray a, jbyteArray b) {
    try {
        auto x = read(env, a), y = read(env, b);
        std::lock_guard lock(g2_mutex);
        return g2().control(op, arg, x, y);
    } catch (...) { return L2G2_AUTHENTICATION_FAILED; }
}
jbyteArray g2_result(JNIEnv *env, libre2_gen2::P2Operation op, jint arg, const Bytes &a, const Bytes &b) {
    try {
        Bytes out(std::max<size_t>({352, a.size(), b.size()}));
        size_t n;
        {
            std::lock_guard lock(g2_mutex);
            n = g2().write_result(op, arg, a, b, out);
        }
        if (!n) return nullptr;
        return make(env, out.data(), n);
    } catch (...) { return nullptr; }
}

}  // namespace

#define FN(ret, name) extern "C" JNIEXPORT ret JNICALL Java_hu_gluko_teszt_Native_##name

FN(jint, generation)(JNIEnv *env, jclass, jbyteArray info) {
    auto p = read(env, info);
    return p.size() == 6 ? ar::libre_security_generation(p[2]) : -1;
}

FN(jint, wearMinutes)(JNIEnv *env, jclass, jbyteArray info) {
    auto p = read(env, info);
    if (p.size() != 6) return 0;
    return jint(ar::patch_metadata(std::span<const std::uint8_t, 6>(p.data(), 6)).wear_minutes);
}

FN(jstring, serial)(JNIEnv *env, jclass, jbyteArray juid, jbyteArray info) {
    static constexpr char sel[] = "0123456789ACDEFGHJKLMNPQRTUVWXYZ";
    static constexpr char hex[] = "0123456789ABCDEF";
    auto b = read(env, juid);
    auto p = read(env, info);
    if (b.size() != 8 || p.size() != 6) return env->NewStringUTF("");
    const unsigned fam = ar::patch_metadata(std::span<const std::uint8_t, 6>(p.data(), 6)).family;
    const char s[] = {
        hex[b[7] >> 4], hex[b[7] & 15], hex[b[6] >> 4], hex[b[6] & 15], '-',
        sel[fam & 31],
        sel[(b[5] >> 3)],
        sel[((b[4] >> 6) | ((b[5] & 7) << 2))],
        sel[((b[4] >> 1) & 31)],
        sel[(((b[4] & 1) << 4) | (b[3] >> 4))],
        sel[(((b[3] & 15) << 1) | (b[2] >> 7))],
        sel[((b[2] >> 2) & 31)],
        sel[(((b[2] & 3) << 3) | (b[1] >> 5))],
        sel[(b[1] & 31)],
        sel[(b[0] >> 3)],
        sel[((b[0] << 2) & 31)],
        0};
    return env->NewStringUTF(s);
}

// Process a 344 byte FRAM read over NFC. oldState may be null for a sensor
// this app sees for the first time (already started by another app).
FN(jbyteArray, scan)(JNIEnv *env, jclass, jbyteArray juid, jbyteArray jinfo, jbyteArray jfram,
                     jbyteArray jold, jint now) {
    auto uidv = read(env, juid), infov = read(env, jinfo), framv = read(env, jfram), oldv = read(env, jold);
    if (uidv.size() != 8 || infov.size() != 6 || framv.size() != 344) return nullptr;
    const std::span<const std::uint8_t, 8> u(uidv.data(), 8);
    const std::span<const std::uint8_t, 6> p(infov.data(), 6);
    const auto type = p[2];
    const auto format = ar::libre_security_generation(type) == 0 ? ar::NfcRecordFormat::libre1
                                                                 : ar::NfcRecordFormat::libre2;
    ar::Fram plain{};
    std::copy(framv.begin(), framv.end(), plain.begin());
    if (ar::classic_payload_cipher(type)) plain = ar::crypt_nfc(u, p, std::span<const std::uint8_t, 344>(framv.data(), 344));
    else if (ar::encrypted_scan_only(type))
        plain = ar::crypt_nfc(u, p, std::span<const std::uint8_t, 344>(framv.data(), 344), ar::NfcCipher::libre_us14day);
    const std::span<const std::uint8_t, 344> fram(plain);
    const auto decoded = ar::decode_nfc_payload(fram, format);
    if (!decoded.checksums_valid || !decoded.pointers_valid) return nullptr;
    const int phase = decoded.phase, age = decoded.fram_age;
    ar::ActivationOptions options{};
    options.wear_minutes = std::uint16_t(ar::patch_metadata(p).wear_minutes);
    if (!decoded.readable()) {
        // Not active (warming up is 2; 1 = not started, 5+ = ended). Report phase only.
        Bytes b;
        put32(b, 0);
        for (int i = 0; i < 7; ++i) put32(b, 0);
        put32(b, phase);
        put32(b, age);
        put32(b, 0);
        put32(b, 0);
        return make(env, b.data(), b.size());
    }
    ar::PersistentState active{};
    if (state_ok(oldv, options.wear_minutes)) {
        std::copy(oldv.begin(), oldv.end(), active.begin());
    } else {
        const auto initial = ar::make_initial_state_eu(fram, options);
        if (!initial.accepted) return nullptr;
        const auto start = ar::estimate_activation_start_eu(fram, std::uint32_t(now));
        const auto done = ar::activation_complete_eu(initial.state, ar::activation_day_from_start(start), start);
        if (!done.accepted) return nullptr;
        active = done.state;
    }
    const auto processed = ar::process_active_nfc(fram, active, std::uint32_t(now), format);
    if (!processed.accepted) return nullptr;
    return pack(env, processed.state, phase, age, &processed.numeric);
}

// Process one 46 byte BLE frame. plaintext=true for gen2 frames already
// decrypted with g2DecryptBle.
FN(jbyteArray, stream)(JNIEnv *env, jclass, jbyteArray juid, jbyteArray jinfo, jbyteArray jframe,
                       jbyteArray jold, jint now, jboolean plaintext) {
    auto uidv = read(env, juid), infov = read(env, jinfo), framev = read(env, jframe), oldv = read(env, jold);
    if (uidv.size() != 8 || infov.size() != 6 || framev.size() != 46) return nullptr;
    const std::span<const std::uint8_t, 6> p(infov.data(), 6);
    if (!state_ok(oldv, ar::patch_metadata(p).wear_minutes)) return nullptr;
    const std::span<const std::uint8_t, 46> frame(framev.data(), 46);
    const std::span<const std::uint8_t, ar::state_size> state(oldv.data(), ar::state_size);
    const bool classic = ar::classic_payload_cipher(p[2]) &&
        (ar::libre_security_generation(p[2]) == 1 ||
         ar::state_crc(frame.subspan<2, 42>()) != ar::read_state_u16(frame.data() + 44));
    const auto processed = (!plaintext && classic)
        ? ar::process_active_ble_eu(std::span<const std::uint8_t, 8>(uidv.data(), 8), p, frame, state, std::uint32_t(now))
        : ar::process_active_ble_plain(frame, state, std::uint32_t(now));
    if (!processed.accepted) return nullptr;
    return pack(env, processed.state, -1, -1, &processed.numeric);
}

// Gen1 (classic EU Libre 2): NFC payload that switches on Bluetooth with "code".
FN(jbyteArray, enablePayload)(JNIEnv *env, jclass, jbyteArray juid, jbyteArray jinfo, jint code) {
    auto u = read(env, juid), p = read(env, jinfo);
    if (u.size() != 8 || p.size() != 6) return nullptr;
    const std::span<const std::uint8_t, 6> ps(p.data(), 6);
    if (!ar::classic_ble_patch(ps)) return nullptr;
    return make(env, ar::enable_streaming_payload_eu(std::span<const std::uint8_t, 8>(u.data(), 8), ps, std::uint32_t(code)));
}

// Gen1: BLE login key for connection number "count".
FN(jbyteArray, unlockPayload)(JNIEnv *env, jclass, jbyteArray juid, jbyteArray jinfo, jint code, jint count) {
    auto u = read(env, juid), p = read(env, jinfo);
    if (u.size() != 8 || p.size() != 6) return nullptr;
    const std::span<const std::uint8_t, 6> ps(p.data(), 6);
    if (!ar::classic_ble_patch(ps)) return nullptr;
    return make(env, ar::streaming_unlock_payload_eu(std::span<const std::uint8_t, 8>(u.data(), 8), ps,
                                                     std::uint32_t(code), std::uint32_t(count)));
}

// ---- Gen2 ----
FN(jint, g2Open)(JNIEnv *env, jclass, jint rootSlot, jbyteArray uid) {
    return g2_control(env, libre2_gen2::P1Operation::open_session, rootSlot, uid, nullptr);
}
FN(void, g2Close)(JNIEnv *env, jclass, jint session) {
    g2_control(env, libre2_gen2::P1Operation::close_session, session, nullptr, nullptr);
}
// kind: 0 = NFC, 1 = BLE
FN(jint, g2Accept)(JNIEnv *env, jclass, jint session, jint kind, jbyteArray response) {
    try {
        Bytes k{std::uint8_t(kind)};
        auto r = read(env, response);
        std::lock_guard lock(g2_mutex);
        return g2().control(libre2_gen2::P1Operation::accept_authentication, session, k, r);
    } catch (...) { return L2G2_AUTHENTICATION_FAILED; }
}
FN(jbyteArray, g2NfcAuthRequest)(JNIEnv *env, jclass, jint session, jbyte command, jbyteArray challenge) {
    return g2_result(env, libre2_gen2::P2Operation::build_nfc_auth_request, session,
                     Bytes{0, std::uint8_t(command)}, read(env, challenge));
}
// input = first 10 provisioning bytes + 14 byte BLE challenge
FN(jbyteArray, g2BleAuthRequest)(JNIEnv *env, jclass, jint session, jbyte command, jbyteArray input) {
    return g2_result(env, libre2_gen2::P2Operation::build_ble_auth_request, session,
                     Bytes{1, std::uint8_t(command)}, read(env, input));
}
FN(jbyteArray, g2CommandReply)(JNIEnv *env, jclass, jint session, jbyteArray response, jint length) {
    return g2_result(env, libre2_gen2::P2Operation::read_command_reply, session,
                     Bytes{0, std::uint8_t(length)}, read(env, response));
}
FN(jbyteArray, g2ExportMetadata)(JNIEnv *env, jclass, jint session, jint length) {
    return g2_result(env, libre2_gen2::P2Operation::export_metadata, session, Bytes{std::uint8_t(length)}, Bytes{});
}
FN(jbyteArray, g2DecryptNfc)(JNIEnv *env, jclass, jint session, jint first, jint count, jbyteArray enc) {
    return g2_result(env, libre2_gen2::P2Operation::decrypt_nfc_blocks, session,
                     Bytes{std::uint8_t(first), std::uint8_t(count)}, read(env, enc));
}
FN(jbyteArray, g2DecryptBle)(JNIEnv *env, jclass, jint session, jbyteArray frame) {
    return g2_result(env, libre2_gen2::P2Operation::decrypt_ble_frame, session, read(env, frame), Bytes{});
}
