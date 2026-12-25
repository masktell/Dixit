#pragma once

#include <cstdint>

namespace dixit {

// Modificateurs et touches, tels que dans un rapport clavier USB HID.
constexpr uint8_t MOD_SHIFT = 0x02;
constexpr uint8_t MOD_ALT = 0x04;
constexpr uint8_t MOD_ALTGR = 0x40;

struct KeyStroke {
  uint8_t modifiers;
  uint8_t usage;  // 0 : aucune touche
};

struct LayoutEntry {
  uint16_t character;
  KeyStroke first;
  KeyStroke second;  // après une touche morte, sinon vide
};

constexpr uint8_t FIRST_LAYOUT = 1;
constexpr uint8_t LAST_LAYOUT = 5;

bool isKnownLayout(uint8_t layout);

// Frappe qui produit ce caractère, ou nullptr si le clavier ne l'a pas.
const LayoutEntry* findCharacter(uint8_t layout, uint32_t character);

}  // namespace dixit
