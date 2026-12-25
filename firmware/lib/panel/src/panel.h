#pragma once

#include <cstdint>

namespace dixit {

// Reconnaît les appuis sur un bouton, rebonds compris.
class Button {
 public:
  enum class Event : uint8_t { None, Short, Long };

  static constexpr uint32_t DEBOUNCE_MS = 30;
  static constexpr uint32_t SHORT_MS = 1500;   // au-delà, ce n'est plus un appui bref
  static constexpr uint32_t LONG_MS = 10000;

  // À appeler souvent. « Long » est signalé dès 10 secondes, sans attendre le relâchement.
  Event update(bool pressed, uint32_t now);

 private:
  bool down_ = false;
  bool longSent_ = false;
  uint32_t since_ = 0;
};

enum class Light : uint8_t { Waiting, Connected, Pairing, Erased };

constexpr uint32_t ERASED_MS = 1200;  // durée des trois éclats

// Le voyant est-il allumé, « elapsed » millisecondes après le début de ce mode ?
bool isLit(Light mode, uint32_t elapsed);

}  // namespace dixit
