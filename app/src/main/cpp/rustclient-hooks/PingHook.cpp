/**
 * @file PingHook.cpp
 * @brief Hooks RakNet connected ping/pong packets to measure real RTT.
 * 
 * RakNet packet IDs:
 * - 0x00: ID_CONNECTED_PING
 * - 0x03: ID_CONNECTED_PONG
 */

#include <jni.h>
#include <stdint.h>
#include <time.h>
#include <mutex>
#include <deque>
#include <android/log.h>

#define LOG_TAG "RustClientHooks"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace ping_hook {

static std::mutex mtx;
static std::deque<std::pair<uint64_t, uint64_t>> ping_times; // send_time, recv_time
static constexpr size_t MAX_SAMPLES = 20;

static uint64_t get_time_nanos() {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<uint64_t>(ts.tv_sec) * 1000000000ULL + ts.tv_nsec;
}

/**
 * Hook: RakNet::RakPeer::Send
 * Captures send time when ID_CONNECTED_PING (0x00) is sent.
 */
extern "C" int RakNet_RakPeer_Send_hook(
    void* rakPeer,
    const uint8_t* data,
    int length,
    int priority,
    int reliability,
    char orderingChannel,
    const void* systemAddress,
    bool broadcast
) {
    if (length > 0 && data[0] == 0x00) { // ID_CONNECTED_PING
        std::lock_guard<std::mutex> lock(mtx);
        uint64_t now = get_time_nanos();
        ping_times.emplace_back(now, 0);
        
        // Keep only recent samples
        while (ping_times.size() > MAX_SAMPLES) {
            ping_times.pop_front();
        }
    }
    
    // Call original
    using OriginalFunc = int(*)(void*, const uint8_t*, int, int, int, char, const void*, bool);
    OriginalFunc original = nullptr;
    // TODO: Store original function pointer during hook installation
    
    return original ? original(rakPeer, data, length, priority, reliability, orderingChannel, systemAddress, broadcast) : 0;
}

/**
 * Hook: RakNet::RakPeer::Receive
 * Captures recv time when ID_CONNECTED_PONG (0x03) is received.
 */
extern "C" void* RakNet_RakPeer_Receive_hook(void* rakPeer) {
    void* packet = nullptr;
    
    // Call original
    using OriginalFunc = void*(*)(void*);
    OriginalFunc original = nullptr;
    // TODO: Store original function pointer during hook installation
    
    if (original) {
        packet = original(rakPeer);
    }
    
    if (packet) {
        // Extract packet ID (first byte)
        uint8_t packetId = *reinterpret_cast<uint8_t*>(packet);
        if (packetId == 0x03) { // ID_CONNECTED_PONG
            std::lock_guard<std::mutex> lock(mtx);
            uint64_t now = get_time_nanos();
            
            if (!ping_times.empty()) {
                auto& last_ping = ping_times.back();
                if (last_ping.second == 0) {
                    last_ping.second = now;
                    
                    // Calculate RTT
                    uint64_t rtt_nanos = now - last_ping.first;
                    uint32_t rtt_ms = static_cast<uint32_t>(rtt_nanos / 1000000ULL);
                    
                    LOGI("Ping RTT: %u ms", rtt_ms);
                    
                    // TODO: Call RustCore::pushPing(rtt_ms) via JNI
                }
            }
        }
    }
    
    return packet;
}

/**
 * Get current ping value (rolling average).
 */
uint32_t get_ping_ms() {
    std::lock_guard<std::mutex> lock(mtx);
    
    if (ping_times.empty()) {
        return 0;
    }
    
    uint64_t sum = 0;
    size_t count = 0;
    
    for (const auto& [send_time, recv_time] : ping_times) {
        if (recv_time > send_time) {
            sum += (recv_time - send_time) / 1000000ULL; // Convert to ms
            count++;
        }
    }
    
    return count > 0 ? static_cast<uint32_t>(sum / count) : 0;
}

} // namespace ping_hook
