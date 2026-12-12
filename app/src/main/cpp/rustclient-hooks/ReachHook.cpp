/**
 * @file ReachHook.cpp
 * @brief Hooks GameMode::attack and HitResult to measure real reach distance.
 * 
 * Reach is the distance between the player's eye position and the target entity/block
 * when a successful attack/interact occurs.
 */

#include <jni.h>
#include <stdint.h>
#include <mutex>
#include <cmath>
#include <android/log.h>

#define LOG_TAG "RustClientHooks"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace reach_hook {

static std::mutex mtx;
static float last_reach = 0.0f;
static bool has_reach = false;

struct Vec3 {
    float x, y, z;
};

/**
 * Calculate distance between two points.
 */
static float distance(const Vec3& a, const Vec3& b) {
    float dx = a.x - b.x;
    float dy = a.y - b.y;
    float dz = a.z - b.z;
    return std::sqrt(dx*dx + dy*dy + dz*dz);
}

/**
 * Hook: GameMode::attack
 * Captures reach distance when an entity is attacked.
 * 
 * Parameters:
 * - gameMode: GameMode instance
 * - player: Player entity
 * - target: Target entity
 * - hitResult: Hit result containing positions
 */
extern "C" bool GameMode_attack_hook(
    void* gameMode,
    void* player,
    void* target,
    void* hitResult
) {
    bool result = false;
    
    // Call original
    using OriginalFunc = bool(*)(void*, void*, void*, void*);
    OriginalFunc original = nullptr;
    // TODO: Store original function pointer during hook installation
    
    if (original) {
        result = original(gameMode, player, target, hitResult);
    }
    
    if (result && hitResult) {
        // Extract positions from hitResult
        struct HitResult {
            Vec3 attackerPos;      // Eye position of attacker
            Vec3 targetPos;        // Position of target
            Vec3 hitPos;           // Actual hit point
            // ... other fields
        };
        
        auto* hr = reinterpret_cast<HitResult*>(hitResult);
        
        // Calculate reach distance (attacker eye to target position)
        float reach = distance(hr->attackerPos, hr->targetPos);
        
        // Validate reach (typical range: 0-10 blocks)
        if (reach > 0.0f && reach < 20.0f) {
            std::lock_guard<std::mutex> lock(mtx);
            last_reach = reach;
            has_reach = true;
            
            // LOGI("Reach: %.2f blocks", reach);
            
            // TODO: Call RustCore::setReach(reach) via JNI
        }
    }
    
    return result;
}

/**
 * Hook: Player::attack (alternative hook point)
 * Captures reach distance from player attack action.
 */
extern "C" bool Player_attack_hook(void* player, void* target) {
    bool result = false;
    
    // Call original
    using OriginalFunc = bool(*)(void*, void*);
    OriginalFunc original = nullptr;
    // TODO: Store original function pointer during hook installation
    
    if (original) {
        result = original(player, target);
    }
    
    if (result && player && target) {
        // Extract positions from player and target entities
        struct Entity {
            // ... many fields
            Vec3 position;
            float eyeHeight;
            // ...
        };
        
        auto* p = reinterpret_cast<Entity*>(player);
        auto* t = reinterpret_cast<Entity*>(target);
        
        // Calculate eye position
        Vec3 eyePos = {
            p->position.x,
            p->position.y + p->eyeHeight,
            p->position.z
        };
        
        float reach = distance(eyePos, t->position);
        
        if (reach > 0.0f && reach < 20.0f) {
            std::lock_guard<std::mutex> lock(mtx);
            last_reach = reach;
            has_reach = true;
            
            // TODO: Call RustCore::setReach(reach) via JNI
        }
    }
    
    return result;
}

/**
 * Get current reach distance.
 */
float get_reach() {
    std::lock_guard<std::mutex> lock(mtx);
    return has_reach ? last_reach : 0.0f;
}

/**
 * Clear reach (e.g., on disconnect).
 */
void clear_reach() {
    std::lock_guard<std::mutex> lock(mtx);
    has_reach = false;
}

} // namespace reach_hook
