#pragma once

#include <cstddef>
#include <cstdint>

namespace dixit {

// Lit un caractère UTF-8. Renvoie sa longueur en octets, ou 0 s'il est invalide ou incomplet.
size_t decodeUtf8(const uint8_t* data, size_t length, uint32_t& character);

bool isValidUtf8(const uint8_t* data, size_t length);

// Lettre accentuée formée par une lettre et un accent combinant, ou 0.
uint32_t compose(uint32_t letter, uint32_t accent);

// Lettre sans son accent, ou 0 si le caractère n'est pas une lettre accentuée connue.
uint32_t withoutAccent(uint32_t character);

// Code du caractère dans la page de codes Windows 1252, ou 0 s'il n'y est pas (à partir de 0x80).
uint8_t toWindows1252(uint32_t character);

}  // namespace dixit
