#pragma once

#include <USBHID.h>
#include <converter.h>
#include <locks.h>

// Clavier USB vu par l'ordinateur. Tout s'appelle depuis une seule tâche,
// sauf la réception des voyants, qui vient de la tâche USB.
class Keyboard : public USBHIDDevice {
 public:
  Keyboard();
  void begin();

  // Faux si l'ordinateur est en veille ou absent.
  bool available() const;

  // Envoie la frappe. Faux si l'ordinateur ne l'a pas prise en entier.
  bool type(const dixit::Sequence& sequence, uint8_t delayMs);

  // Relâche une touche restée enfoncée après un envoi interrompu. Faux s'il en reste une.
  bool releaseKeys();

  // À appeler quand il n'y a plus rien à taper et que l'ordinateur est disponible.
  void restoreLocks();

  uint16_t _onGetDescriptor(uint8_t* buffer) override;
  void _onOutput(uint8_t reportId, const uint8_t* buffer, uint16_t length) override;

 private:
  bool send(dixit::KeyStroke report);
  bool toggleLock(uint8_t key);
  void readLeds();

  USBHID hid_;
  dixit::Locks locks_;
  bool held_ = false;  // une touche est peut-être enfoncée pour l'ordinateur
  volatile uint8_t leds_ = 0;
  volatile uint32_t ledsCount_ = 0;  // nombre de réceptions des voyants
  uint32_t ledsRead_ = 0;
};
