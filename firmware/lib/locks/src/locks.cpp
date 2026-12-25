#include "locks.h"

namespace dixit {

void Locks::setLeds(uint8_t leds) {
  leds_ = leds;
  known_ = true;
}

uint8_t Locks::beforeTyping(bool keypad) {
  if (!known_) return 0;
  if (leds_ & LED_CAPS) {
    restoreCaps_ = true;
    return KEY_CAPS_LOCK;
  }
  if (keypad && !(leds_ & LED_NUM)) {
    restoreNum_ = true;
    return KEY_NUM_LOCK;
  }
  return 0;
}

uint8_t Locks::afterTyping() {
  if (!known_) return 0;
  // Un verrou n'est oublié qu'une fois ses voyants rétablis.
  if (leds_ & LED_CAPS) restoreCaps_ = false;
  if (!(leds_ & LED_NUM)) restoreNum_ = false;
  if (restoreCaps_) return KEY_CAPS_LOCK;
  return restoreNum_ ? KEY_NUM_LOCK : 0;
}

void Locks::giveUp() {
  known_ = false;
  restoreCaps_ = restoreNum_ = false;
}

}  // namespace dixit
