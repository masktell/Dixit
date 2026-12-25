#include "protocol.h"

#include <unicode.h>

namespace dixit {
namespace {

// Fin d'un message numéroté dans la file. Cet octet n'existe jamais dans un texte UTF-8.
constexpr uint8_t END_OF_MESSAGE = 0xFF;

uint32_t readUint32(const uint8_t* data) {
  return data[0] | data[1] << 8 | data[2] << 16 | static_cast<uint32_t>(data[3]) << 24;
}

uint8_t* write(uint8_t* out, uint32_t value, size_t size) {
  for (size_t i = 0; i < size; i++) *out++ = static_cast<uint8_t>(value >> (8 * i));
  return out;
}

}  // namespace

void encodeStatus(const Status& status, uint8_t (&out)[STATUS_SIZE]) {
  uint8_t* p = write(out, PROTOCOL_VERSION, 1);
  p = write(p, static_cast<uint8_t>(status.state), 1);
  p = write(p, status.session, 4);
  p = write(p, status.lastReceived, 4);
  p = write(p, status.lastTyped, 4);
  p = write(p, status.freeBytes, 2);
  write(p, status.ignored, 2);
}

void Receiver::receiveNumbered(const uint8_t* data, size_t length) {
  if (!available_) return;
  const uint32_t session = length > HEADER_SIZE ? readUint32(data) : 0;
  const uint32_t number = length > HEADER_SIZE ? readUint32(data + 4) : 0;
  if (session == 0 || number == 0) {
    refusal_ = State::InvalidMessage;
    return;
  }
  const bool newSession = session != session_;
  const uint32_t expected = newSession ? 1 : received_ + 1;
  if (number != expected) {  // doublon ou message en avance
    refusal_ = State::Ready;
    return;
  }
  if (!accept(data + HEADER_SIZE, length - HEADER_SIZE, 1)) return;
  push(END_OF_MESSAGE);
  if (newSession) {
    previousMessages_ += received_ + 1 - nextTyped_;
    session_ = session;
    typed_ = 0;
    nextTyped_ = 1;
    ignored_ = 0;
  }
  received_ = number;
}

void Receiver::receivePlain(const uint8_t* data, size_t length) {
  if (available_) accept(data, length, 0);
}

// Met le texte en file s'il est valide et s'il reste « extra » octets de plus.
bool Receiver::accept(const uint8_t* text, size_t length, size_t extra) {
  if (length == 0 || !isValidUtf8(text, length)) {
    refusal_ = State::InvalidMessage;
    return false;
  }
  if (length + extra > CAPACITY - used_) {
    refusal_ = State::Full;
    return false;
  }
  for (size_t i = 0; i < length; i++) push(text[i]);
  refusal_ = State::Ready;
  return true;
}

bool Receiver::next(uint32_t& character) {
  while (used_ > 0) {
    if (buffer_[start_] == END_OF_MESSAGE) {
      pop();
      if (previousMessages_ > 0)
        previousMessages_--;
      else
        typed_ = nextTyped_++;
      continue;
    }
    for (size_t size = peek(character); size > 0; size--) pop();
    const bool endsLineBreak = character == '\n' && afterCarriageReturn_;
    afterCarriageReturn_ = character == '\r';
    if (endsLineBreak) continue;
    if (character == '\r') character = '\n';

    uint32_t accent;
    const size_t accentSize = peek(accent);
    const uint32_t composed = accentSize ? compose(character, accent) : 0;
    if (composed) {
      for (size_t i = 0; i < accentSize; i++) pop();
      character = composed;
    }
    typing_ = true;
    return true;
  }
  typing_ = false;
  if (refusal_ == State::Full) refusal_ = State::Ready;
  return false;
}

void Receiver::countIgnored() {
  if (ignored_ < UINT16_MAX) ignored_++;
}

// Les messages abandonnés ne sont jamais confirmés : lastTyped reste où il en est
// jusqu'à la frappe du message suivant.
void Receiver::clear() {
  start_ = used_ = 0;
  nextTyped_ = received_ + 1;
  previousMessages_ = 0;
  typing_ = false;
  afterCarriageReturn_ = false;
  refusal_ = State::Ready;
}

void Receiver::setComputerAvailable(bool available) {
  if (available_ && !available) clear();
  available_ = available;
}

Status Receiver::status() const {
  State state = State::Ready;
  if (!available_)
    state = State::ComputerUnavailable;
  else if (refusal_ != State::Ready)
    state = refusal_;
  else if (typing_ || used_ > 0)
    state = State::Typing;
  return {state, session_, received_, typed_, static_cast<uint16_t>(CAPACITY - used_), ignored_};
}

void Receiver::push(uint8_t byte) {
  buffer_[(start_ + used_) % CAPACITY] = byte;
  used_++;
}

uint8_t Receiver::pop() {
  const uint8_t byte = buffer_[start_];
  start_ = (start_ + 1) % CAPACITY;
  used_--;
  return byte;
}

// Lit le caractère en tête de file sans le retirer ; renvoie sa taille, ou 0.
size_t Receiver::peek(uint32_t& character) const {
  uint8_t bytes[4];
  size_t length = 0;
  for (; length < sizeof bytes && length < used_; length++) bytes[length] = buffer_[(start_ + length) % CAPACITY];
  return decodeUtf8(bytes, length, character);
}

}  // namespace dixit
