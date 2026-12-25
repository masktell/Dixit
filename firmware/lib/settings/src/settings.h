#pragma once

#include <converter.h>

#include <cstddef>
#include <cstdint>

namespace dixit {

struct Settings {
  uint8_t layout = 1;
  System system = System::Windows;
  uint8_t delayMs = 30;  // durée d'une touche, appui et relâchement
};

constexpr uint8_t SETTINGS_VERSION = 1;
constexpr size_t SETTINGS_SIZE = 4;
constexpr uint8_t MIN_DELAY_MS = 5;
constexpr uint8_t MAX_DELAY_MS = 100;

void encodeSettings(const Settings& settings, uint8_t (&out)[SETTINGS_SIZE]);

// Faux, sans toucher à « settings », si une valeur est invalide.
bool decodeSettings(const uint8_t* data, size_t length, Settings& settings);

}  // namespace dixit
