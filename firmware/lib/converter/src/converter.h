#pragma once

#include <layouts.h>

#include <cstddef>
#include <cstdint>

namespace dixit {

enum class System : uint8_t { Windows = 1, Other = 2 };

enum class Outcome : uint8_t {
  Typed,
  Skipped,      // caractère de commande ou invisible, sans effet
  Unsupported,  // aucune solution : à compter dans l'état
};

// Suite de rapports clavier. Chaque rapport remplace le précédent ; le dernier relâche tout.
struct Sequence {
  static constexpr size_t CAPACITY = 24;
  KeyStroke reports[CAPACITY];
  size_t count = 0;
  bool usesKeypad = false;  // demande Verr. Num.
};

Outcome convert(uint32_t character, uint8_t layout, System system, Sequence& sequence);

}  // namespace dixit
