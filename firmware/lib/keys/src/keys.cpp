#include "keys.h"

namespace dixit {
namespace {

void press(Sequence& s, KeyStroke key) {
  s.reports[0] = key;
  s.reports[1] = {0, 0};
  s.count = 2;
}

}  // namespace

KeyReader::Result KeyReader::read(uint32_t character, uint8_t layout, System system, Sequence& sequence) {
  sequence.count = 0;
  sequence.usesKeypad = false;
  const uint8_t modifiers = modifiers_;
  modifiers_ = 0;

  if (character >= KEY_CODES && character <= KEY_CODES + 0xFFFF) {
    press(sequence, {static_cast<uint8_t>((character >> 8 & 0xFF) | modifiers), static_cast<uint8_t>(character & 0xFF)});
    return {Outcome::Typed, true};
  }
  if (character >= MODIFIER_PREFIXES && character <= MODIFIER_PREFIXES + 0xFF) {
    modifiers_ = static_cast<uint8_t>(character & 0xFF);
    return {Outcome::Skipped, true};
  }
  if (!modifiers) return {convert(character, layout, system, sequence), false};

  // Un raccourci est une seule touche : ni touche morte, ni code Alt.
  const LayoutEntry* entry = findCharacter(layout, character);
  if (!entry || entry->second.usage) return {Outcome::Unsupported, true};
  uint8_t own = entry->first.modifiers;
  if (character >= '0' && character <= '9') own &= ~MOD_SHIFT;  // le raccourci porte sur la touche du chiffre
  press(sequence, {static_cast<uint8_t>(own | modifiers), entry->first.usage});
  return {Outcome::Typed, true};
}

KeyStroke withHeld(KeyStroke report, uint8_t held, bool additive) {
  if (additive) report.modifiers |= held;
  return report;
}

}  // namespace dixit
