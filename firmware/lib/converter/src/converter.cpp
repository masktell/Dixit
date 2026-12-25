#include "converter.h"

#include <unicode.h>

namespace dixit {
namespace {

constexpr uint8_t KEY_ENTER = 0x28, KEY_TAB = 0x2B, KEYPAD_1 = 0x59, KEYPAD_0 = 0x62;

struct Replacement {
  uint16_t character;
  const char* text;
};

const Replacement REPLACEMENTS[] = {
    // Espaces
    {0x00A0, " "}, {0x2002, " "}, {0x2003, " "}, {0x2009, " "}, {0x202F, " "},
    // Apostrophes, guillemets, tirets, points
    {0x2018, "'"}, {0x2019, "'"}, {0x201A, "'"}, {0x2032, "'"}, {0x2039, "'"}, {0x203A, "'"},
    {0x00AB, "\""}, {0x00BB, "\""}, {0x201C, "\""}, {0x201D, "\""}, {0x201E, "\""}, {0x2033, "\""},
    {0x2010, "-"}, {0x2011, "-"}, {0x2012, "-"}, {0x2013, "-"}, {0x2014, "-"}, {0x2212, "-"}, {0x2022, "-"},
    {0x00B7, "."}, {0x2026, "..."},
    // Lettres
    {0x0153, "oe"}, {0x0152, "OE"}, {0x00E6, "ae"}, {0x00C6, "AE"}, {0x00DF, "ss"}, {0x00F8, "o"}, {0x00D8, "O"},
    // Signes et unités
    {0x20AC, "EUR"}, {0x00A3, "GBP"}, {0x00B0, "deg"}, {0x00B5, "u"}, {0x03BC, "u"},
    {0x00B9, "1"}, {0x00B2, "2"}, {0x00B3, "3"}, {0x00BC, "1/4"}, {0x00BD, "1/2"}, {0x00BE, "3/4"},
    {0x00D7, "x"}, {0x00F7, "/"}, {0x00B1, "+/-"}, {0x2264, "<="}, {0x2265, ">="}, {0x2260, "!="}, {0x2248, "~"},
    {0x2192, "->"}, {0x2190, "<-"}, {0x00A9, "(c)"}, {0x00AE, "(R)"}, {0x2122, "(TM)"},
};

bool isSkipped(uint32_t c) {
  return c < 0x20 || (c >= 0x7F && c < 0xA0) || c == 0xAD || (c >= 0x200B && c <= 0x200F) || c == 0x2060 ||
         (c >= 0xFE00 && c <= 0xFE0F) || c == 0xFEFF;
}

void add(Sequence& s, KeyStroke report) {
  if (s.count < Sequence::CAPACITY) s.reports[s.count++] = report;
}

void press(Sequence& s, KeyStroke key) {
  add(s, key);
  add(s, {0, 0});
}

bool typeWithKeys(uint32_t character, uint8_t layout, Sequence& s) {
  const LayoutEntry* entry = findCharacter(layout, character);
  if (!entry) return false;
  press(s, entry->first);
  if (entry->second.usage) press(s, entry->second);
  return true;
}

// Alt reste enfoncé pendant que 0 puis le code décimal sont tapés au pavé numérique.
bool typeWithAltCode(uint32_t character, Sequence& s) {
  const uint8_t code = toWindows1252(character);
  if (!code) return false;
  const uint8_t digits[] = {0, static_cast<uint8_t>(code / 100), static_cast<uint8_t>(code / 10 % 10),
                            static_cast<uint8_t>(code % 10)};
  add(s, {MOD_ALT, 0});
  for (uint8_t digit : digits) {
    add(s, {MOD_ALT, digit ? static_cast<uint8_t>(KEYPAD_1 + digit - 1) : KEYPAD_0});
    add(s, {MOD_ALT, 0});
  }
  add(s, {0, 0});
  s.usesKeypad = true;
  return true;
}

bool typeReplacement(uint32_t character, uint8_t layout, Sequence& s) {
  if (const uint32_t letter = withoutAccent(character)) return typeWithKeys(letter, layout, s);
  for (const Replacement& r : REPLACEMENTS) {
    if (r.character != character) continue;
    for (const char* c = r.text; *c; c++)
      if (!typeWithKeys(static_cast<uint8_t>(*c), layout, s)) return false;
    return true;
  }
  return false;
}

}  // namespace

Outcome convert(uint32_t character, uint8_t layout, System system, Sequence& sequence) {
  sequence.count = 0;
  sequence.usesKeypad = false;
  if (character == '\n' || character == '\t') {
    press(sequence, {0, character == '\n' ? KEY_ENTER : KEY_TAB});
    return Outcome::Typed;
  }
  if (isSkipped(character)) return Outcome::Skipped;
  if (typeWithKeys(character, layout, sequence)) return Outcome::Typed;
  if (system == System::Windows && typeWithAltCode(character, sequence)) return Outcome::Typed;
  if (typeReplacement(character, layout, sequence)) return Outcome::Typed;
  sequence.count = 0;
  return Outcome::Unsupported;
}

}  // namespace dixit
