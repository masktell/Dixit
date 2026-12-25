#pragma once

#include <cstddef>
#include <cstdint>

namespace dixit {

enum class State : uint8_t {
  Ready = 1,
  Typing = 2,
  Full = 3,
  ComputerUnavailable = 4,
  InvalidMessage = 5,
};

struct Status {
  State state;
  uint32_t session;       // 0 : aucune
  uint32_t lastReceived;
  uint32_t lastTyped;
  uint16_t freeBytes;
  uint16_t ignored;       // caractères sans solution depuis le début de la session
};

constexpr uint8_t PROTOCOL_VERSION = 1;
constexpr size_t STATUS_SIZE = 18;
void encodeStatus(const Status& status, uint8_t (&out)[STATUS_SIZE]);

// Reçoit les messages, écarte les doublons et garde le texte en attente.
// N'est pas protégé contre les accès simultanés : l'appelant s'en charge.
class Receiver {
 public:
  static constexpr size_t CAPACITY = 8192;
  static constexpr size_t HEADER_SIZE = 8;

  void receiveNumbered(const uint8_t* data, size_t length);
  void receivePlain(const uint8_t* data, size_t length);

  // Caractère suivant à taper. À appeler une fois le précédent tapé :
  // c'est ce qui confirme la frappe d'un message.
  bool next(uint32_t& character);

  void countIgnored();
  void clear();
  void setComputerAvailable(bool available);
  Status status() const;

 private:
  bool accept(const uint8_t* text, size_t length, size_t extra);
  void push(uint8_t byte);
  uint8_t pop();
  size_t peek(uint32_t& character) const;

  uint8_t buffer_[CAPACITY];
  size_t start_ = 0;
  size_t used_ = 0;
  uint32_t session_ = 0;
  uint32_t received_ = 0;
  uint32_t typed_ = 0;
  uint32_t nextTyped_ = 1;       // numéro du prochain message à confirmer
  uint32_t previousMessages_ = 0;  // messages de sessions précédentes encore en attente
  uint16_t ignored_ = 0;
  bool typing_ = false;
  bool afterCarriageReturn_ = false;
  bool available_ = true;
  State refusal_ = State::Ready;  // Full ou InvalidMessage après un refus
};

}  // namespace dixit
