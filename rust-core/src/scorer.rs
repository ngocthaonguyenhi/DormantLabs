/// Computes a deterministic 0..=100 Hibernate Priority Score indicating how strongly
/// an app benefits from background hibernation (similar to Greenify's background impact analyzer).
///
/// Android `ApplicationInfo.category` constants:
/// -1 = UNDEFINED, 0 = GAME, 1 = AUDIO, 2 = VIDEO, 3 = IMAGE, 4 = SOCIAL, 5 = NEWS, 6 = MAPS, 7 = PRODUCTIVITY
pub fn compute_hibernate_score(
    is_awake: bool,
    is_user_targeted: bool,
    is_system_app: bool,
    category: i32,
    minutes_since_last_used: i64,
    has_background_services_declared: bool,
) -> i32 {
    if !is_awake {
        return if is_user_targeted { 15 } else { 0 };
    }

    let mut score: i32 = 35;

    if is_user_targeted {
        score += 25;
    }

    if !is_system_app {
        score += 10;
    } else {
        score -= 20;
    }

    // Category impact weight
    score += match category {
        4 => 18, // SOCIAL (high push/background wakeup frequency)
        0 => 16, // GAME (heavy RAM footprint if left alive)
        2 => 14, // VIDEO
        5 => 10, // NEWS
        3 => 8,  // IMAGE
        1 => -8, // AUDIO (often legitimate background media)
        _ => 8,
    };

    // Stale awake heuristic: App is STILL awake (`FLAG_STOPPED == 0`) despite not being used recently!
    if minutes_since_last_used > 720 {
        // > 12 hours idle yet still awake in background
        score += 18;
    } else if minutes_since_last_used > 180 {
        // > 3 hours idle yet still awake
        score += 12;
    } else if minutes_since_last_used > 30 {
        score += 6;
    } else if minutes_since_last_used >= 0 && minutes_since_last_used <= 3 {
        // Used in the last 3 minutes
        score -= 10;
    }

    if has_background_services_declared {
        score += 8;
    }

    score.clamp(0, 100)
}
