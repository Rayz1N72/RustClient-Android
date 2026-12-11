//! Runtime HUD values.
//!
//! FPS is derived from real frame timestamps, CPS from real touch timestamps.
//! Ping, coordinates and reach are only reported when the caller supplies a sample;
//! otherwise the element reports `available: false` instead of inventing data.

use crate::model::{HudConfig, HudElement};
use serde::Serialize;
use std::collections::VecDeque;

const FPS_WINDOW_NANOS: u64 = 1_000_000_000;
const CPS_WINDOW_MILLIS: u64 = 1_000;
const PING_SAMPLE_CAPACITY: usize = 20;

/// Sliding-window frame-rate meter.
#[derive(Debug, Default)]
pub struct FpsMeter {
    frames: VecDeque<u64>,
    last: u32,
}

impl FpsMeter {
    /// Records a frame timestamp (monotonic nanos) and returns the current FPS.
    pub fn tick(&mut self, now_nanos: u64) -> u32 {
        if let Some(&previous) = self.frames.back() {
            if now_nanos <= previous {
                return self.last;
            }
        }
        self.frames.push_back(now_nanos);
        let cutoff = now_nanos.saturating_sub(FPS_WINDOW_NANOS);
        while self.frames.front().is_some_and(|&t| t < cutoff) {
            self.frames.pop_front();
        }
        let fps = if self.frames.len() >= 2 {
            let span = now_nanos.saturating_sub(*self.frames.front().unwrap());
            if span == 0 {
                self.last
            } else {
                let frames = (self.frames.len() - 1) as u64;
                ((frames * 1_000_000_000) / span).min(1_000) as u32
            }
        } else {
            0
        };
        self.last = fps;
        fps
    }

    pub fn last(&self) -> u32 {
        self.last
    }

    /// Stores a frame-rate sample produced by the game process (native FPS
    /// counter). Used when the core cannot observe frames directly.
    pub fn set_external(&mut self, fps: u32) {
        self.last = fps.min(1_000);
    }

    pub fn reset(&mut self) {
        self.frames.clear();
        self.last = 0;
    }
}

/// Sliding-window clicks-per-second meter.
#[derive(Debug, Default)]
pub struct CpsMeter {
    clicks: VecDeque<u64>,
    last: u32,
}

impl CpsMeter {
    pub fn register_click(&mut self, now_millis: u64) -> u32 {
        if self
            .clicks
            .back()
            .is_some_and(|&previous| now_millis < previous)
        {
            self.clicks.clear();
        }
        self.clicks.push_back(now_millis);
        self.last = self.recalculate(now_millis);
        self.last
    }

    pub fn sample(&mut self, now_millis: u64) -> u32 {
        self.last = self.recalculate(now_millis);
        self.last
    }

    fn recalculate(&mut self, now_millis: u64) -> u32 {
        let cutoff = now_millis.saturating_sub(CPS_WINDOW_MILLIS);
        while self.clicks.front().is_some_and(|&t| t <= cutoff) {
            self.clicks.pop_front();
        }
        self.clicks.len().min(30) as u32
    }

    pub fn reset(&mut self) {
        self.clicks.clear();
        self.last = 0;
    }
}

/// Rolling average of real ping samples supplied by the caller.
#[derive(Debug, Default)]
pub struct PingMeter {
    samples: VecDeque<u32>,
}

impl PingMeter {
    pub fn push(&mut self, millis: u32) {
        if self.samples.len() == PING_SAMPLE_CAPACITY {
            self.samples.pop_front();
        }
        self.samples.push_back(millis.min(60_000));
    }

    pub fn average(&self) -> Option<u32> {
        if self.samples.is_empty() {
            None
        } else {
            Some(
                (self.samples.iter().map(|&v| v as u64).sum::<u64>() / self.samples.len() as u64)
                    as u32,
            )
        }
    }

    pub fn clear(&mut self) {
        self.samples.clear();
    }
}

/// Player position supplied by a data source.
#[derive(Debug, Clone, PartialEq)]
pub struct Coordinates {
    pub x: f64,
    pub y: f64,
    pub z: f64,
}

impl Coordinates {
    pub fn format(&self) -> String {
        format!("X {:.1}  Y {:.1}  Z {:.1}", self.x, self.y, self.z)
    }
}

/// One rendered HUD line.
#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct HudValue {
    pub id: &'static str,
    pub label: &'static str,
    pub value: String,
    pub available: bool,
    pub enabled: bool,
    pub x: i32,
    pub y: i32,
    pub scale: f32,
    pub style: &'static str,
}

/// Snapshot handed to the Android HUD renderer.
#[derive(Debug, Default)]
pub struct HudRuntime {
    pub fps: FpsMeter,
    pub cps: CpsMeter,
    pub ping: PingMeter,
    pub coords: Option<Coordinates>,
    pub reach: Option<f32>,
}

impl HudRuntime {
    pub fn snapshot(&self, config: &HudConfig) -> Vec<HudValue> {
        let mut values = Vec::with_capacity(HudElement::ALL.len());
        for element in HudElement::ALL {
            let element_config = config.element(element);
            let (value, available) = match element {
                HudElement::Fps => (format!("{} FPS", self.fps.last()), self.fps.last() > 0),
                HudElement::Cps => (format!("{} CPS", self.cps.last), true),
                HudElement::Ping => match self.ping.average() {
                    Some(ms) => (format!("{} ms", ms), true),
                    None => ("-- ms".to_string(), false),
                },
                HudElement::Coords => match &self.coords {
                    Some(coords) => (coords.format(), true),
                    None => ("X --  Y --  Z --".to_string(), false),
                },
                HudElement::Reach => match self.reach {
                    Some(blocks) => (format!("{blocks:.1} blocks"), true),
                    None => ("-- blocks".to_string(), false),
                },
            };
            values.push(HudValue {
                id: element.id(),
                label: element.label(),
                value,
                available,
                enabled: element_config.enabled,
                x: element_config.x,
                y: element_config.y,
                scale: element_config.scale,
                style: element_config.style.id(),
            });
        }
        values
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::HudConfig;

    #[test]
    fn fps_is_computed_from_frame_timestamps() {
        let mut meter = FpsMeter::default();
        // 60 frames over exactly one second -> 60 FPS (allowing rounding).
        for frame in 0..=60 {
            meter.tick(frame * 16_666_667);
        }
        let fps = meter.last();
        assert!((59..=60).contains(&fps), "unexpected fps {fps}");
    }

    #[test]
    fn fps_ignores_non_monotonic_timestamps() {
        let mut meter = FpsMeter::default();
        meter.tick(1_000_000_000);
        meter.tick(1_016_000_000);
        let before = meter.last();
        assert_eq!(meter.tick(500_000_000), before);
    }

    #[test]
    fn fps_drops_after_frames_stop() {
        let mut meter = FpsMeter::default();
        for i in 0..=10 {
            meter.tick(i * 16_000_000);
        }
        assert!(meter.last() > 0);
        meter.tick(2_500_000_000);
        assert_eq!(meter.last(), 0);
    }

    #[test]
    fn external_fps_sample_is_reported() {
        let mut runtime = HudRuntime::default();
        runtime.fps.set_external(144);
        let snapshot = runtime.snapshot(&crate::model::HudConfig::default());
        let fps = snapshot.iter().find(|v| v.id == "fps").unwrap();
        assert_eq!(fps.value, "144 FPS");
        assert!(fps.available);
    }

    #[test]
    fn cps_counts_clicks_inside_one_second_window() {
        let mut meter = CpsMeter::default();
        for click in 0..5 {
            meter.register_click(1_000 + click * 100);
        }
        assert_eq!(meter.last, 5);
        assert_eq!(meter.sample(1_400), 5);
        assert_eq!(meter.sample(2_600), 0);
    }

    #[test]
    fn cps_is_capped_and_clock_reset_is_safe() {
        let mut meter = CpsMeter::default();
        for click in 0..50 {
            meter.register_click(10_000 + click);
        }
        assert_eq!(meter.last, 30);
        meter.register_click(5);
        assert_eq!(meter.last, 1);
    }

    #[test]
    fn ping_average_uses_real_samples_only() {
        let mut meter = PingMeter::default();
        assert_eq!(meter.average(), None);
        meter.push(40);
        meter.push(60);
        assert_eq!(meter.average(), Some(50));
        for sample in 0..30 {
            meter.push(sample);
        }
        assert_eq!(meter.samples.len(), PING_SAMPLE_CAPACITY);
    }

    #[test]
    fn coordinates_format_with_one_decimal() {
        let coords = Coordinates {
            x: 12.345,
            y: 64.0,
            z: -8.26,
        };
        assert_eq!(coords.format(), "X 12.3  Y 64.0  Z -8.3");
    }

    #[test]
    fn reach_reports_only_real_samples() {
        let config = HudConfig::default();
        let mut runtime = HudRuntime::default();
        let snapshot = runtime.snapshot(&config);
        let reach = snapshot.iter().find(|v| v.id == "reach").unwrap();
        assert!(!reach.available);
        runtime.reach = Some(3.0);
        let snapshot = runtime.snapshot(&config);
        let reach = snapshot.iter().find(|v| v.id == "reach").unwrap();
        assert_eq!(reach.value, "3.0 blocks");
        assert!(reach.available);
    }

    #[test]
    fn snapshot_reports_unavailable_values_honestly() {
        let config = HudConfig::default();
        let runtime = HudRuntime::default();
        let snapshot = runtime.snapshot(&config);
        let ping = snapshot.iter().find(|v| v.id == "ping").unwrap();
        assert!(!ping.available);
        assert_eq!(ping.value, "-- ms");
        let coords = snapshot.iter().find(|v| v.id == "coords").unwrap();
        assert!(!coords.available);
    }

    #[test]
    fn snapshot_contains_all_elements() {
        let snapshot = HudRuntime::default().snapshot(&HudConfig::default());
        assert_eq!(snapshot.len(), HudElement::ALL.len());
        assert_eq!(snapshot[0].label, "FPS");
    }
}
