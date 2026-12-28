#pragma once

#include <USBHID.h>
#include <converter.h>
#include <locks.h>
#include <pointer.h>

// Clavier et souris USB vus par l'ordinateur. Tout s'appelle depuis une seule tâche,
// sauf la réception des voyants, qui vient de la tâche USB.
class Keyboard : public USBHIDDevice {
 public:
  // « whileWaiting » est appelé pendant les attentes entre deux touches : la souris reste fluide.
  explicit Keyboard(void (*whileWaiting)());
  void begin();

  // Faux si l'ordinateur est en veille ou absent.
  bool available() const;

  // Envoie la frappe. Faux si l'ordinateur ne l'a pas prise en entier.
  // « held » : modificateurs maintenus. Ils s'ajoutent à une frappe « additive » et sont levés pour les autres.
  bool type(const dixit::Sequence& sequence, uint8_t delayMs, uint8_t held, bool additive);

  // Relâche les touches et n'enfonce que ces modificateurs. Faux si l'ordinateur ne l'a pas pris.
  bool rest(uint8_t modifiers);

  // À appeler quand il n'y a plus rien à taper et que l'ordinateur est disponible.
  void restoreLocks();

  // Faux si l'ordinateur ne l'a pas pris : à renvoyer.
  bool sendMouse(const dixit::MouseReport& report);

  uint16_t _onGetDescriptor(uint8_t* buffer) override;
  void _onOutput(uint8_t reportId, const uint8_t* buffer, uint16_t length) override;

 private:
  bool send(dixit::KeyStroke report);
  bool toggleLock(uint8_t key);
  void readLeds();
  void wait(uint32_t ms);
  void waitReady();

  USBHID hid_;
  void (*whileWaiting_)();
  dixit::Locks locks_;
  dixit::KeyStroke last_{0, 0};  // dernier rapport envoyé
  bool uncertain_ = false;       // l'ordinateur ne l'a peut-être pas lu
  volatile uint8_t leds_ = 0;
  volatile uint32_t ledsCount_ = 0;  // nombre de réceptions des voyants
  uint32_t ledsRead_ = 0;
};
