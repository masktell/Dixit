#include "unicode.h"

namespace dixit {
namespace {

struct Accented {
  uint16_t character;
  uint8_t letter;
  uint16_t accent;
};

constexpr uint16_t GRAVE = 0x300, ACUTE = 0x301, CIRCUMFLEX = 0x302, TILDE = 0x303, DIAERESIS = 0x308,
                   RING = 0x30A, CARON = 0x30C, CEDILLA = 0x327;

const Accented ACCENTED[] = {
    {0xC0, 'A', GRAVE},      {0xC1, 'A', ACUTE},      {0xC2, 'A', CIRCUMFLEX}, {0xC3, 'A', TILDE},
    {0xC4, 'A', DIAERESIS},  {0xC5, 'A', RING},       {0xC7, 'C', CEDILLA},    {0xC8, 'E', GRAVE},
    {0xC9, 'E', ACUTE},      {0xCA, 'E', CIRCUMFLEX}, {0xCB, 'E', DIAERESIS},  {0xCC, 'I', GRAVE},
    {0xCD, 'I', ACUTE},      {0xCE, 'I', CIRCUMFLEX}, {0xCF, 'I', DIAERESIS},  {0xD1, 'N', TILDE},
    {0xD2, 'O', GRAVE},      {0xD3, 'O', ACUTE},      {0xD4, 'O', CIRCUMFLEX}, {0xD5, 'O', TILDE},
    {0xD6, 'O', DIAERESIS},  {0xD9, 'U', GRAVE},      {0xDA, 'U', ACUTE},      {0xDB, 'U', CIRCUMFLEX},
    {0xDC, 'U', DIAERESIS},  {0xDD, 'Y', ACUTE},      {0x178, 'Y', DIAERESIS}, {0x160, 'S', CARON},
    {0x17D, 'Z', CARON},     {0xE0, 'a', GRAVE},      {0xE1, 'a', ACUTE},      {0xE2, 'a', CIRCUMFLEX},
    {0xE3, 'a', TILDE},      {0xE4, 'a', DIAERESIS},  {0xE5, 'a', RING},       {0xE7, 'c', CEDILLA},
    {0xE8, 'e', GRAVE},      {0xE9, 'e', ACUTE},      {0xEA, 'e', CIRCUMFLEX}, {0xEB, 'e', DIAERESIS},
    {0xEC, 'i', GRAVE},      {0xED, 'i', ACUTE},      {0xEE, 'i', CIRCUMFLEX}, {0xEF, 'i', DIAERESIS},
    {0xF1, 'n', TILDE},      {0xF2, 'o', GRAVE},      {0xF3, 'o', ACUTE},      {0xF4, 'o', CIRCUMFLEX},
    {0xF5, 'o', TILDE},      {0xF6, 'o', DIAERESIS},  {0xF9, 'u', GRAVE},      {0xFA, 'u', ACUTE},
    {0xFB, 'u', CIRCUMFLEX}, {0xFC, 'u', DIAERESIS},  {0xFD, 'y', ACUTE},      {0xFF, 'y', DIAERESIS},
    {0x161, 's', CARON},     {0x17E, 'z', CARON},
};

// Codes 0x80 à 0x9F de la page 1252 ; 0 : inutilisé.
const uint16_t WINDOWS_1252[32] = {
    0x20AC, 0,      0x201A, 0x0192, 0x201E, 0x2026, 0x2020, 0x2021, 0x02C6, 0x2030, 0x0160,
    0x2039, 0x0152, 0,      0x017D, 0,      0,      0x2018, 0x2019, 0x201C, 0x201D, 0x2022,
    0x2013, 0x2014, 0x02DC, 0x2122, 0x0161, 0x203A, 0x0153, 0,      0x017E, 0x0178,
};

}  // namespace

size_t decodeUtf8(const uint8_t* data, size_t length, uint32_t& character) {
  if (length == 0) return 0;
  const uint8_t lead = data[0];
  size_t size;
  uint32_t value, minimum;
  if (lead < 0x80) {
    character = lead;
    return 1;
  } else if ((lead & 0xE0) == 0xC0) {
    size = 2, value = lead & 0x1F, minimum = 0x80;
  } else if ((lead & 0xF0) == 0xE0) {
    size = 3, value = lead & 0x0F, minimum = 0x800;
  } else if ((lead & 0xF8) == 0xF0) {
    size = 4, value = lead & 0x07, minimum = 0x10000;
  } else {
    return 0;
  }
  if (length < size) return 0;
  for (size_t i = 1; i < size; i++) {
    if ((data[i] & 0xC0) != 0x80) return 0;
    value = value << 6 | (data[i] & 0x3F);
  }
  if (value < minimum || value > 0x10FFFF || (value >= 0xD800 && value <= 0xDFFF)) return 0;
  character = value;
  return size;
}

bool isValidUtf8(const uint8_t* data, size_t length) {
  uint32_t character;
  while (length > 0) {
    const size_t size = decodeUtf8(data, length, character);
    if (size == 0) return false;
    data += size;
    length -= size;
  }
  return true;
}

uint32_t compose(uint32_t letter, uint32_t accent) {
  for (const Accented& a : ACCENTED)
    if (a.letter == letter && a.accent == accent) return a.character;
  return 0;
}

uint32_t withoutAccent(uint32_t character) {
  for (const Accented& a : ACCENTED)
    if (a.character == character) return a.letter;
  return 0;
}

uint8_t toWindows1252(uint32_t character) {
  if (character >= 0xA0 && character <= 0xFF) return static_cast<uint8_t>(character);
  if (character < 0x80) return 0;
  for (uint8_t i = 0; i < 32; i++)
    if (WINDOWS_1252[i] == character) return 0x80 + i;
  return 0;
}

}  // namespace dixit
