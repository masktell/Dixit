#pragma once

#include <cstdint>

namespace dixit {

constexpr uint8_t KEY_CAPS_LOCK = 0x39;
constexpr uint8_t KEY_NUM_LOCK = 0x53;

// Décide quand basculer Verr. Maj. et Verr. Num., d'après les voyants envoyés par l'ordinateur.
// Tant que l'ordinateur n'a rien envoyé, aucune touche n'est basculée.
class Locks {
 public:
  static constexpr uint8_t LED_NUM = 0x01;
  static constexpr uint8_t LED_CAPS = 0x02;

  void setLeds(uint8_t leds);

  // Touche à basculer avant de taper, ou 0. « keypad » : la frappe utilise le pavé numérique.
  uint8_t beforeTyping(bool keypad);

  // Touche à basculer pour rétablir l'état de départ, ou 0. À rappeler jusqu'à obtenir 0.
  uint8_t afterTyping();

  // L'ordinateur n'a pas réagi : ne plus rien basculer avant ses prochains voyants.
  void giveUp();

 private:
  bool known_ = false;
  uint8_t leds_ = 0;
  bool restoreCaps_ = false;
  bool restoreNum_ = false;
};

}  // namespace dixit
