#include "panel.h"

namespace dixit {

Button::Event Button::update(bool pressed, uint32_t now) {
  if (pressed) {
    if (!down_) {
      down_ = true;
      longSent_ = false;
      since_ = now;
    } else if (!longSent_ && now - since_ >= LONG_MS) {
      longSent_ = true;
      return Event::Long;
    }
    return Event::None;
  }
  if (!down_) return Event::None;
  down_ = false;
  const uint32_t duration = now - since_;
  return duration >= DEBOUNCE_MS && duration <= SHORT_MS ? Event::Short : Event::None;
}

bool isLit(Light mode, uint32_t elapsed) {
  switch (mode) {
    case Light::Connected:
      return true;
    case Light::Waiting:
      return elapsed % 2000 < 1000;
    case Light::Pairing:
      return elapsed % 200 < 100;
    case Light::Erased:
      return elapsed < ERASED_MS && elapsed % 400 < 200;
  }
  return false;
}

}  // namespace dixit
