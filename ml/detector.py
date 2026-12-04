from dataclasses import dataclass


@dataclass(frozen=True)
class DetectorConfig:
    min_irradiation: float = .05
    min_expected_normalized: float = .10
    high_loss: float = .25
    recovery_loss: float = .15
    alert_samples: int = 3
    recovery_samples: int = 2


class Detector:
    def __init__(self, config):
        self.config = config
        self.alert = False
        self.high = 0
        self.low = 0

    def step(self, eligible, high, low, gap=False):
        if not eligible or gap:
            self.alert, self.high, self.low = False, 0, 0
        if not eligible:
            return False
        if self.alert:
            self.low = self.low + 1 if low else 0
            if self.low == self.config.recovery_samples:
                self.alert, self.high, self.low = False, 0, 0
        else:
            self.high = self.high + 1 if high else 0
            self.alert = self.high >= self.config.alert_samples
        return self.alert
