use std::fs;

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct MemorySnapshot {
    pub total_mb: i64,
    pub used_mb: i64,
    pub available_mb: i64,
    pub swap_used_mb: i64,
    pub pressure_percent: i64,
}

impl MemorySnapshot {
    pub fn to_array(self) -> [i64; 5] {
        [
            self.total_mb,
            self.used_mb,
            self.available_mb,
            self.swap_used_mb,
            self.pressure_percent,
        ]
    }
}

/// Reads Linux `/proc/meminfo` directly in native Rust with zero heap overhead per line.
pub fn read_system_memory() -> MemorySnapshot {
    match fs::read_to_string("/proc/meminfo") {
        Ok(contents) => parse_meminfo(&contents),
        Err(_) => MemorySnapshot::default(),
    }
}

pub fn parse_meminfo(contents: &str) -> MemorySnapshot {
    let mut mem_total_kb: i64 = 0;
    let mut mem_free_kb: i64 = 0;
    let mut mem_available_kb: i64 = 0;
    let mut buffers_kb: i64 = 0;
    let mut cached_kb: i64 = 0;
    let mut swap_total_kb: i64 = 0;
    let mut swap_free_kb: i64 = 0;

    for line in contents.lines() {
        if let Some((key, rest)) = line.split_once(':') {
            let value_kb = rest
                .trim_start()
                .split_ascii_whitespace()
                .next()
                .and_then(|num| num.parse::<i64>().ok())
                .unwrap_or(0);

            match key {
                "MemTotal" => mem_total_kb = value_kb,
                "MemFree" => mem_free_kb = value_kb,
                "MemAvailable" => mem_available_kb = value_kb,
                "Buffers" => buffers_kb = value_kb,
                "Cached" => cached_kb = value_kb,
                "SwapTotal" => swap_total_kb = value_kb,
                "SwapFree" => swap_free_kb = value_kb,
                _ => {}
            }
        }
    }

    if mem_total_kb <= 0 {
        return MemorySnapshot::default();
    }

    let effective_avail_kb = if mem_available_kb > 0 {
        mem_available_kb
    } else {
        mem_free_kb + buffers_kb + cached_kb
    };

    let used_kb = (mem_total_kb - effective_avail_kb).max(0);
    let swap_used_kb = (swap_total_kb - swap_free_kb).max(0);
    let pressure_percent = ((used_kb * 100) / mem_total_kb).clamp(0, 100);

    MemorySnapshot {
        total_mb: mem_total_kb / 1024,
        used_mb: used_kb / 1024,
        available_mb: effective_avail_kb / 1024,
        swap_used_mb: swap_used_kb / 1024,
        pressure_percent,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_android_meminfo_accurately() {
        let sample = "\
MemTotal:        7864320 kB
MemFree:          312400 kB
MemAvailable:    3145728 kB
Buffers:           42000 kB
Cached:          2600000 kB
SwapTotal:       4194304 kB
SwapFree:        3145728 kB
";
        let snap = parse_meminfo(sample);
        assert_eq!(snap.total_mb, 7680);
        assert_eq!(snap.available_mb, 3072);
        assert_eq!(snap.used_mb, 4608);
        assert_eq!(snap.swap_used_mb, 1024);
        assert_eq!(snap.pressure_percent, 60);
    }
}
