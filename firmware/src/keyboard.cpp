#include "keyboard.h"

#include <Arduino.h>
#include <USB.h>
#include <keys.h>
#include <tusb.h>

using dixit::KeyStroke;

namespace {

const uint8_t DESCRIPTOR[] = {TUD_HID_REPORT_DESC_KEYBOARD(HID_REPORT_ID(HID_REPORT_ID_KEYBOARD)),
                              TUD_HID_REPORT_DESC_MOUSE(HID_REPORT_ID(HID_REPORT_ID_MOUSE))};
constexpr uint8_t MOD_CTRL = 0x01, MOD_WINDOWS = 0x08;
constexpr int ATTEMPTS = 3;
constexpr uint32_t LOCK_TIMEOUT_MS = 200;
constexpr uint32_t READY_TIMEOUT_MS = 100;

}  // namespace

Keyboard::Keyboard(void (*whileWaiting)()) : hid_(HID_ITF_PROTOCOL_KEYBOARD), whileWaiting_(whileWaiting) {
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

bool Keyboard::type(const dixit::Sequence& sequence, uint8_t delayMs, uint8_t held, bool additive) {
  // Alt ou Windows levés seuls ouvriraient un menu : Ctrl l'évite.
  if (!additive && last_.modifiers & (dixit::MOD_ALT | MOD_WINDOWS))
    send({static_cast<uint8_t>(last_.modifiers | MOD_CTRL), 0});
  if (!rest(additive ? held : 0)) return false;
  readLeds();
  // Deux verrous au plus à basculer.
  for (int i = 0; i < 2 && !additive; i++) {
    const uint8_t key = locks_.beforeTyping(sequence.usesKeypad);
    if (!key) break;
    if (toggleLock(key)) continue;
    if (!available()) return false;
    locks_.giveUp();
  }
  for (size_t i = 0; i < sequence.count; i++) {
    if (!send(dixit::withHeld(sequence.reports[i], held, additive))) {
      send({0, 0});
      return false;
    }
    // Un appui et un relâchement font une touche.
    wait(max(1, delayMs / 2));
  }
  return true;
}

void Keyboard::restoreLocks() {
  readLeds();
  for (int i = 0; i < 2; i++) {
    const uint8_t key = locks_.afterTyping();
    if (!key || !rest(0)) return;
    if (toggleLock(key)) continue;
    if (available()) locks_.giveUp();
    return;
  }
}

bool Keyboard::rest(uint8_t modifiers) {
  if (!uncertain_ && last_.usage == 0 && last_.modifiers == modifiers) return true;
  return send({modifiers, 0});
}

bool Keyboard::sendMouse(const dixit::MouseReport& report) {
  // Un BIOS ne connaît que le clavier : il prendrait ce rapport pour des touches.
  if (tud_hid_get_protocol() == HID_PROTOCOL_BOOT) return true;
  const uint8_t data[5] = {report.buttons, static_cast<uint8_t>(report.x), static_cast<uint8_t>(report.y),
                           static_cast<uint8_t>(report.wheel), static_cast<uint8_t>(report.pan)};
  waitReady();
  return hid_.SendReport(HID_REPORT_ID_MOUSE, data, sizeof data);
}

void Keyboard::wait(uint32_t ms) {
  const uint32_t start = millis();
  do {
    whileWaiting_();
    delay(1);
  } while (millis() - start < ms);
}

// Un envoi en retard occupe le port jusqu'à ce que l'ordinateur le lise.
void Keyboard::waitReady() {
  const uint32_t start = millis();
  while (!hid_.ready() && available() && millis() - start < READY_TIMEOUT_MS) delay(1);
}

bool Keyboard::send(KeyStroke report) {
  const uint8_t data[8] = {report.modifiers, 0, report.usage};
  for (int i = 0; i < ATTEMPTS && available(); i++) {
    waitReady();
    last_ = report;
    if (hid_.SendReport(HID_REPORT_ID_KEYBOARD, data, sizeof data)) {
      uncertain_ = false;
      return true;
    }
    uncertain_ = true;  // l'ordinateur peut encore lire cet envoi
  }
  return false;
}

// Bascule un verrou et attend que l'ordinateur renvoie ses voyants.
bool Keyboard::toggleLock(uint8_t key) {
  const uint32_t before = ledsCount_;
  if (!send({0, key})) return false;
  wait(20);
  if (!send({0, 0})) return false;
  const uint32_t start = millis();
  while (ledsCount_ == before) {
    if (millis() - start > LOCK_TIMEOUT_MS) return false;
    wait(1);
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
