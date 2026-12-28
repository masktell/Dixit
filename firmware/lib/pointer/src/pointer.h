#pragma once

#include <cstddef>
#include <cstdint>

namespace dixit {

struct MouseReport {
  uint8_t buttons;
  int8_t x, y, wheel, pan;
};

// Souris et touches maintenues par le téléphone.
// N'est pas protégé contre les accès simultanés : l'appelant s'en charge.
class Pointer {
 public:
  static constexpr uint32_t HOLD_MS = 2000;  // sans nouvelle du téléphone, tout est relâché

  // Faux si le message est invalide : il est alors ignoré.
  bool receive(const uint8_t* data, size_t length, uint32_t now);

  // Relâche tout et oublie les mouvements en attente : téléphone parti ou ordinateur en veille.
  void release();

  // Rapport suivant pour l'ordinateur. Faux s'il n'y en a pas.
  bool next(MouseReport& report, uint32_t now);

  uint8_t heldModifiers(uint32_t now);

 private:
  // Déplacement à faire avec ces boutons enfoncés.
  struct Step {
    uint8_t buttons;
    int32_t x, y, wheel, pan;
    bool moves() const { return x || y || wheel || pan; }
  };
  static constexpr size_t CAPACITY = 16;

  void hold(uint8_t buttons);
  void expire(uint32_t now);

  Step steps_[CAPACITY] = {};
  size_t count_ = 1;  // le dernier pas reçoit les mouvements
  uint8_t sent_ = 0;  // boutons vus par l'ordinateur
  uint8_t modifiers_ = 0;
  uint32_t heldAt_ = 0;
};

}  // namespace dixit
