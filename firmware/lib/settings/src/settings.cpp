#include "settings.h"

namespace dixit {

void encodeSettings(const Settings& settings, uint8_t (&out)[SETTINGS_SIZE]) {
  out[0] = SETTINGS_VERSION;
  out[1] = settings.layout;
  out[2] = static_cast<uint8_t>(settings.system);
  out[3] = settings.delayMs;
}

bool decodeSettings(const uint8_t* data, size_t length, Settings& settings) {
  if (length != SETTINGS_SIZE || data[0] != SETTINGS_VERSION) return false;
  const bool knownSystem =
      data[2] == static_cast<uint8_t>(System::Windows) || data[2] == static_cast<uint8_t>(System::Other);
  if (!isKnownLayout(data[1]) || !knownSystem || data[3] < MIN_DELAY_MS || data[3] > MAX_DELAY_MS) return false;
  settings.layout = data[1];
  settings.system = static_cast<System>(data[2]);
  settings.delayMs = data[3];
  return true;
}

}  // namespace dixit
