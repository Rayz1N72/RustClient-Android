/**
 * @file CoordsHook.cpp
 * @brief Hooks MovePlayer and StartGame packets to extract player coordinates.
 * 
 * Minecraft Bedrock packet IDs (version-dependent, requires signature scanning):
 * - StartGamePacket: Initial player position
 * - MovePlayerPacket: Position updates during gameplay
 */

#include <jni.h>
#include <stdint.h>
#include <mutex>
#include <android/log.h>

#define LOG_TAG "RustClientHooks"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace coords_hook {

static std::mutex mtx;
static double last_x = 0.0;
static double last_y = 0.0;
static double last_z = 0.0;
static bool has_coords = false;

/**
 * Hook: Packet::MovePlayer::read
 * Extracts position from MovePlayer packet.
 * 
 * Packet structure (simplified):
 * - EntityRuntimeID (varint64)
 * - Position (vec3<float>): x, y, z
 * - Rotation (vec3<float>): pitch, yaw, head_yaw
 * - ...
 */
extern "C" bool MovePlayerPacket_read_hook(void* packet, void* stream) {
    bool result = false;
    
    // Call original
    using OriginalFunc = bool(*)(void*, void*);
    OriginalFunc original = nullptr;
    // TODO: Store original function pointer during hook installation
    
    if (original) {
        result = original(packet, stream);
    }
    
    if (result) {
        // Extract position from packet
        // Offset depends on packet version - use signature scanning
        struct MovePlayerPacket {
            uint64_t entityRuntimeId;
            float position[3];
            // ... other fields
        };
        
        auto* mp = reinterpret_cast<MovePlayerPacket*>(packet);
        
        std::lock_guard<std::mutex> lock(mtx);
        last_x = static_cast<double>(mp->position[0]);
        last_y = static_cast<double>(mp->position[1]);
        last_z = static_cast<double>(mp->position[2]);
        has_coords = true;
        
        // LOGI("Coords: X=%.1f Y=%.1f Z=%.1f", last_x, last_y, last_z);
        
        // TODO: Call RustCore::setCoordinates(x, y, z) via JNI
    }
    
    return result;
}

/**
 * Hook: StartGamePacket::read
 * Extracts initial player position from StartGame packet.
 */
extern "C" bool StartGamePacket_read_hook(void* packet, void* stream) {
    bool result = false;
    
    // Call original
    using OriginalFunc = bool(*)(void*, void*);
    OriginalFunc original = nullptr;
    // TODO: Store original function pointer during hook installation
    
    if (original) {
        result = original(packet, stream);
    }
    
    if (result) {
        // Extract spawn position from packet
        // Offset depends on packet version - use signature scanning
        struct StartGamePacket {
            // ... many fields before player position
            uint64_t playerEntityId;
            uint64_t playerRuntimeId;
            // Game mode
            int32_t playerGameType;
            // Position
            float position[3];
            // ...
        };
        
        auto* sg = reinterpret_cast<StartGamePacket*>(packet);
        
        std::lock_guard<std::mutex> lock(mtx);
        last_x = static_cast<double>(sg->position[0]);
        last_y = static_cast<double>(sg->position[1]);
        last_z = static_cast<double>(sg->position[2]);
        has_coords = true;
        
        LOGI("StartGame coords: X=%.1f Y=%.1f Z=%.1f", last_x, last_y, last_z);
        
        // TODO: Call RustCore::setCoordinates(x, y, z) via JNI
    }
    
    return result;
}

/**
 * Get current coordinates.
 */
bool get_coordinates(double& x, double& y, double& z) {
    std::lock_guard<std::mutex> lock(mtx);
    if (has_coords) {
        x = last_x;
        y = last_y;
        z = last_z;
        return true;
    }
    return false;
}

/**
 * Clear coordinates (e.g., on disconnect).
 */
void clear_coordinates() {
    std::lock_guard<std::mutex> lock(mtx);
    has_coords = false;
}

} // namespace coords_hook
