#include "keyboard.h"

#include <Arduino.h>
#include <USB.h>
#include <tusb.h>

using dixit::KeyStroke;

namespace {

const uint8_t DESCRIPTOR[] = {TUD_HID_REPORT_DESC_KEYBOARD(HID_REPORT_ID(HID_REPORT_ID_KEYBOARD))};
constexpr int ATTEMPTS = 3;
constexpr uint32_t LOCK_TIMEOUT_MS = 200;
constexpr uint32_t READY_TIMEOUT_MS = 100;

}  // namespace

Keyboard::Keyboard() : hid_(HID_ITF_PROTOCOL_KEYBOARD) {
  static bool added = false;
  if (!added) added = USBHID::addDevice(this, sizeof DESCRIPTOR);
}

void Keyboard::begin() {
  hid_.begin();
  USB.manufacturerName("Dixit");
  USB.productName("Dixit");
  USB.begin();
}

bool Keyboard::available() const { return tud_mounted() && !tud_suspended(); }

bool Keyboard::type(const dixit::Sequence& sequence, uint8_t delayMs) {
  if (!releaseKeys()) return false;
  readLeds();
  // Deux verrous au plus à basculer.
  for (int i = 0; i < 2; i++) {
    const uint8_t key = locks_.beforeTyping(sequence.usesKeypad);
    if (!key) break;
    if (toggleLock(key)) continue;
    if (!available()) return false;
    locks_.giveUp();
  }
  for (size_t i = 0; i < sequence.count; i++) {
    if (!send(sequence.reports[i])) {
      send({0, 0});
      return false;
    }
    // Un appui et un relâchement font une touche.
    delay(max(1, delayMs / 2));
  }
  return true;
}

void Keyboard::restoreLocks() {
  readLeds();
  for (int i = 0; i < 2; i++) {
    const uint8_t key = locks_.afterTyping();
    if (!key) return;
    if (toggleLock(key)) continue;
    if (available()) locks_.giveUp();
    return;
  }
}

bool Keyboard::releaseKeys() { return !held_ || send({0, 0}); }

bool Keyboard::send(KeyStroke report) {
  const uint8_t data[8] = {report.modifiers, 0, report.usage};
  for (int i = 0; i < ATTEMPTS && available(); i++) {
    // Un envoi en retard occupe le port jusqu'à ce que l'ordinateur le lise.
    const uint32_t start = millis();
    while (!hid_.ready() && available() && millis() - start < READY_TIMEOUT_MS) delay(1);
    if (hid_.SendReport(HID_REPORT_ID_KEYBOARD, data, sizeof data)) {
      held_ = report.modifiers != 0 || report.usage != 0;
      return true;
    }
    held_ = true;  // l'ordinateur peut encore lire cet envoi
  }
  return false;
}

// Bascule un verrou et attend que l'ordinateur renvoie ses voyants.
bool Keyboard::toggleLock(uint8_t key) {
  const uint32_t before = ledsCount_;
  if (!send({0, key})) return false;
  delay(20);
  if (!send({0, 0})) return false;
  const uint32_t start = millis();
  while (ledsCount_ == before) {
    if (millis() - start > LOCK_TIMEOUT_MS) return false;
    delay(1);
  }
  readLeds();
  return true;
}

void Keyboard::readLeds() {
  const uint32_t count = ledsCount_;
  if (count == ledsRead_) return;
  ledsRead_ = count;
  locks_.setLeds(leds_);
}

uint16_t Keyboard::_onGetDescriptor(uint8_t* buffer) {
  memcpy(buffer, DESCRIPTOR, sizeof DESCRIPTOR);
  return sizeof DESCRIPTOR;
}

void Keyboard::_onOutput(uint8_t, const uint8_t* buffer, uint16_t length) {
  if (length == 0) return;
  leds_ = buffer[0];
  ledsCount_ = ledsCount_ + 1;
}
