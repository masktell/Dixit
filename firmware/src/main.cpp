#include <Arduino.h>
#include <Preferences.h>
#include <keys.h>
#include <pointer.h>
#include <panel.h>
#include <protocol.h>
#include <settings.h>

#include <mutex>

#include "bluetooth.h"
#include "keyboard.h"

namespace {

const char TEST_PHRASE[] = "Dixit : aàâ eéèêë iîï oô uùû ç, 0123456789, @ # € ( ) ? ! É È Ç œ « »";
constexpr uint8_t BUTTON = 0;  // bouton BOOT
constexpr uint8_t COMMAND_TEST = 1;
constexpr uint8_t COMMAND_CLEAR = 2;

// État partagé entre la tâche Bluetooth, qui reçoit, et la boucle principale, qui tape.
class Card : public BluetoothHandler {
 public:
  void onNumberedText(const uint8_t* data, size_t length) override {
    std::lock_guard<std::mutex> lock(mutex_);
    receiver_.receiveNumbered(data, length);
    statusRequested_ = true;
  }

  void onPlainText(const uint8_t* data, size_t length) override {
    std::lock_guard<std::mutex> lock(mutex_);
    receiver_.receivePlain(data, length);
    statusRequested_ = true;
  }

  void onCommand(uint8_t command) override {
    std::lock_guard<std::mutex> lock(mutex_);
    if (command == COMMAND_TEST)
      receiver_.receivePlain(reinterpret_cast<const uint8_t*>(TEST_PHRASE), sizeof TEST_PHRASE - 1);
    else if (command == COMMAND_CLEAR)
      receiver_.clear();
    statusRequested_ = true;
  }

  void onPointer(const uint8_t* data, size_t length) override {
    std::lock_guard<std::mutex> lock(mutex_);
    pointer_.receive(data, length, millis());
  }

  void onDisconnected() override {
    std::lock_guard<std::mutex> lock(mutex_);
    pointer_.release();
  }

  void onSettings(const dixit::Settings& settings) override {
    std::lock_guard<std::mutex> lock(mutex_);
    settings_ = settings;
    settingsChanged_ = true;
  }

  dixit::Settings currentSettings() override {
    std::lock_guard<std::mutex> lock(mutex_);
    return settings_;
  }

  dixit::Status currentStatus() override {
    std::lock_guard<std::mutex> lock(mutex_);
    return receiver_.status();
  }

  void loadSettings() {
    uint8_t data[dixit::SETTINGS_SIZE];
    preferences_.begin("dixit");
    if (preferences_.getBytes("settings", data, sizeof data) == sizeof data)
      dixit::decodeSettings(data, sizeof data, settings_);
  }

  void saveSettings() {
    uint8_t data[dixit::SETTINGS_SIZE];
    {
      std::lock_guard<std::mutex> lock(mutex_);
      if (!settingsChanged_) return;
      settingsChanged_ = false;
      dixit::encodeSettings(settings_, data);
    }
    preferences_.putBytes("settings", data, sizeof data);
  }

  void setComputerAvailable(bool available) {
    std::lock_guard<std::mutex> lock(mutex_);
    receiver_.setComputerAvailable(available);
    if (!available) pointer_.release();
  }

  bool next(uint32_t& character) {
    std::lock_guard<std::mutex> lock(mutex_);
    return receiver_.next(character);
  }

  bool nextMouse(dixit::MouseReport& report) {
    std::lock_guard<std::mutex> lock(mutex_);
    return pointer_.next(report, millis());
  }

  uint8_t heldModifiers() {
    std::lock_guard<std::mutex> lock(mutex_);
    return pointer_.heldModifiers(millis());
  }

  void countIgnored() {
    std::lock_guard<std::mutex> lock(mutex_);
    receiver_.countIgnored();
  }

  // Vrai si le téléphone doit être prévenu : après chaque message reçu et à chaque changement utile.
  bool takeStatus(dixit::Status& status) {
    std::lock_guard<std::mutex> lock(mutex_);
    status = receiver_.status();
    const bool changed = statusRequested_ || status.state != sent_.state || status.session != sent_.session ||
                         status.lastTyped != sent_.lastTyped || status.ignored != sent_.ignored;
    statusRequested_ = false;
    sent_ = status;
    return changed;
  }

 private:
  std::mutex mutex_;
  dixit::Receiver receiver_;
  dixit::Pointer pointer_;
  dixit::Settings settings_;
  dixit::Status sent_{};
  bool statusRequested_ = false;
  bool settingsChanged_ = false;
  Preferences preferences_;
};

void moveMouse();

Card card;
Keyboard keyboard(moveMouse);
Bluetooth bluetooth;
dixit::Button button;
dixit::KeyReader reader;
bool erased = false;
uint32_t erasedAt = 0;

void moveMouse() {
  static dixit::MouseReport report;
  static bool waiting = false;  // pas encore pris par l'ordinateur
  while (keyboard.available() && (waiting || card.nextMouse(report))) {
    waiting = !keyboard.sendMouse(report);
    if (waiting) return;
  }
}

void updatePanel() {
  const uint32_t now = millis();
  switch (button.update(digitalRead(BUTTON) == LOW, now)) {
    case dixit::Button::Event::Short:
      bluetooth.openPairing();
      break;
    case dixit::Button::Event::Long:
      erased = bluetooth.forgetAll();
      erasedAt = now;
      break;
    case dixit::Button::Event::None:
      break;
  }
  if (erased && now - erasedAt >= dixit::ERASED_MS) erased = false;

  bool lit;
  if (erased)
    lit = dixit::isLit(dixit::Light::Erased, now - erasedAt);
  else if (bluetooth.isPairingOpen())
    lit = dixit::isLit(dixit::Light::Pairing, now);
  else
    lit = dixit::isLit(bluetooth.isConnected() ? dixit::Light::Connected : dixit::Light::Waiting, now);
  digitalWrite(LED_BUILTIN, lit ? LOW : HIGH);
}

void updateLink() {
  bluetooth.update();
  dixit::Status status;
  if (card.takeStatus(status)) bluetooth.notifyStatus(status);
}

}  // namespace

void setup() {
  pinMode(BUTTON, INPUT_PULLUP);
  pinMode(LED_BUILTIN, OUTPUT);
  card.loadSettings();
  keyboard.begin();
  bluetooth.begin(card);
}

void loop() {
  card.setComputerAvailable(keyboard.available());

  uint32_t character;
  while (card.next(character)) {
    const dixit::Settings settings = card.currentSettings();
    dixit::Sequence sequence;
    const dixit::KeyReader::Result key = reader.read(character, settings.layout, settings.system, sequence);
    if (key.outcome == dixit::Outcome::Unsupported) card.countIgnored();
    if (!keyboard.type(sequence, settings.delayMs, card.heldModifiers(), key.additive)) card.setComputerAvailable(false);
    card.saveSettings();
    updatePanel();
    updateLink();
  }
  reader.reset();  // file vide ou vidée
  moveMouse();
  if (keyboard.available()) {
    keyboard.restoreLocks();
    keyboard.rest(card.heldModifiers());
  }

  card.saveSettings();
  updatePanel();
  updateLink();
  delay(1);
}
