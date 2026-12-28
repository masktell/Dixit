#pragma once

#include <converter.h>

#include <cstdint>

namespace dixit {

// Touches et raccourcis, codés dans le texte par des caractères Unicode à usage privé.
constexpr uint32_t KEY_CODES = 0x100000;       // + modificateurs × 256 + touche
constexpr uint32_t MODIFIER_PREFIXES = 0xF0000;  // + modificateurs du caractère suivant

// Transforme les caractères de la file en frappes.
class KeyReader {
 public:
  struct Result {
    Outcome outcome;
    bool additive;  // la frappe s'ajoute aux modificateurs maintenus
  };
  Result read(uint32_t character, uint8_t layout, System system, Sequence& sequence);

  // Oublie un modificateur dont le caractère n'est pas arrivé.
  void reset() { modifiers_ = 0; }

 private:
  uint8_t modifiers_ = 0;
};

// Rapport à envoyer, compte tenu des modificateurs maintenus.
KeyStroke withHeld(KeyStroke report, uint8_t held, bool additive);

}  // namespace dixit
