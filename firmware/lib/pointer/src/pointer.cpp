#include "pointer.h"

namespace dixit {
namespace {

constexpr uint8_t MOVE = 1, HOLD = 2;
constexpr size_t MOVE_SIZE = 7, HOLD_SIZE = 3;

int16_t readInt16(const uint8_t* data) { return static_cast<int16_t>(data[0] | data[1] << 8); }

// Retire de « left » ce qui tient dans un rapport.
int8_t take(int32_t& left) {
  const int32_t part = left > 127 ? 127 : left < -127 ? -127 : left;
  left -= part;
  return static_cast<int8_t>(part);
}

}  // namespace

bool Pointer::receive(const uint8_t* data, size_t length, uint32_t now) {
  if (length == MOVE_SIZE && data[0] == MOVE) {
    Step& last = steps_[count_ - 1];
    last.x += readInt16(data + 1);
    last.y += readInt16(data + 3);
    last.wheel += static_cast<int8_t>(data[5]);
    last.pan += static_cast<int8_t>(data[6]);
    return true;
  }
  if (length == HOLD_SIZE && data[0] == HOLD) {
    expire(now);
    hold(data[1]);
    modifiers_ = data[2];
    heldAt_ = now;
    return true;
  }
  return false;
}

void Pointer::release() {
  steps_[0] = {};
  count_ = 1;
  modifiers_ = 0;
}

bool Pointer::next(MouseReport& report, uint32_t now) {
  expire(now);
  while (true) {
    Step& step = steps_[0];
    // Le bouton change d'abord, sur place ; le mouvement suit.
    if (step.buttons != sent_) {
      sent_ = step.buttons;
      report = {sent_, 0, 0, 0, 0};
      return true;
    }
    if (step.moves()) {
      report = {sent_, take(step.x), take(step.y), take(step.wheel), take(step.pan)};
      return true;
    }
    if (count_ == 1) return false;
    count_--;
    for (size_t i = 0; i < count_; i++) steps_[i] = steps_[i + 1];
  }
}

uint8_t Pointer::heldModifiers(uint32_t now) {
  expire(now);
  return modifiers_;
}

void Pointer::hold(uint8_t buttons) {
  if (steps_[count_ - 1].buttons == buttons) return;
  if (count_ < CAPACITY) steps_[count_++] = {};
  steps_[count_ - 1].buttons = buttons;  // file pleine : le dernier état remplace le précédent
}

void Pointer::expire(uint32_t now) {
  if (!steps_[count_ - 1].buttons && !modifiers_) return;
  if (now - heldAt_ < HOLD_MS) return;
  hold(0);
  modifiers_ = 0;
}

}  // namespace dixit
