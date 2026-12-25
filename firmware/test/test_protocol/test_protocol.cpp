#include <protocol.h>
#include <unity.h>

#include <string>

using namespace dixit;

static Receiver* receiver;

void setUp() { receiver = new Receiver(); }
void tearDown() { delete receiver; }

static void send(uint32_t session, uint32_t number, const std::string& text) {
  std::string message;
  for (uint32_t value : {session, number})
    for (int shift = 0; shift < 32; shift += 8) message += static_cast<char>(value >> shift & 0xFF);
  message += text;
  receiver->receiveNumbered(reinterpret_cast<const uint8_t*>(message.data()), message.size());
}

static void sendPlain(const std::string& text) {
  receiver->receivePlain(reinterpret_cast<const uint8_t*>(text.data()), text.size());
}

// Tape tout ce qui attend.
static std::u32string typeAll() {
  std::u32string typed;
  uint32_t character;
  while (receiver->next(character)) typed += static_cast<char32_t>(character);
  return typed;
}

static void expectTyped(const std::u32string& expected) { TEST_ASSERT_TRUE(expected == typeAll()); }

static void expectState(State expected) {
  TEST_ASSERT_EQUAL_UINT8(static_cast<uint8_t>(expected), static_cast<uint8_t>(receiver->status().state));
}

static void expectNumbers(uint32_t session, uint32_t received, uint32_t typed) {
  const Status s = receiver->status();
  TEST_ASSERT_EQUAL_UINT32_MESSAGE(session, s.session, "session");
  TEST_ASSERT_EQUAL_UINT32_MESSAGE(received, s.lastReceived, "reçu");
  TEST_ASSERT_EQUAL_UINT32_MESSAGE(typed, s.lastTyped, "tapé");
}

void test_starts_ready_and_empty() {
  expectState(State::Ready);
  expectNumbers(0, 0, 0);
  TEST_ASSERT_EQUAL(Receiver::CAPACITY, receiver->status().freeBytes);
}

void test_messages_are_typed_in_order() {
  send(7, 1, "d\xC3\xA9j");
  send(7, 2, "\xC3\xA0 vu");
  expectNumbers(7, 2, 0);
  expectState(State::Typing);
  expectTyped(U"déjà vu");
  expectNumbers(7, 2, 2);
  expectState(State::Ready);
  TEST_ASSERT_EQUAL(Receiver::CAPACITY, receiver->status().freeBytes);
}

void test_message_is_confirmed_only_once_its_last_character_is_typed() {
  uint32_t c;
  send(7, 1, "a");
  send(7, 2, "b");
  TEST_ASSERT_TRUE(receiver->next(c));
  expectNumbers(7, 2, 0);
  TEST_ASSERT_TRUE(receiver->next(c));
  expectNumbers(7, 2, 1);
  expectState(State::Typing);  // « b » est en cours de frappe
  TEST_ASSERT_FALSE(receiver->next(c));
  expectNumbers(7, 2, 2);
}

void test_duplicate_is_ignored() {
  send(7, 1, "a");
  send(7, 1, "a");
  expectTyped(U"a");
  send(7, 1, "a");
  expectTyped(U"");
  expectNumbers(7, 1, 1);
}

void test_message_ahead_is_refused() {
  send(7, 1, "a");
  send(7, 3, "c");
  expectNumbers(7, 1, 0);
  send(7, 2, "b");
  send(7, 3, "c");
  expectTyped(U"abc");
}

void test_resumes_after_disconnection() {
  send(7, 1, "un ");
  send(7, 2, "deux ");  // reçu, mais l'accusé s'est perdu
  const uint32_t last = receiver->status().lastReceived;
  TEST_ASSERT_EQUAL(2, last);
  send(7, 2, "deux ");
  send(7, last + 1, "trois");
  expectTyped(U"un deux trois");
  expectNumbers(7, 3, 3);
}

void test_new_session_keeps_waiting_text() {
  send(7, 1, "a");
  send(7, 2, "b");
  send(8, 1, "c");
  expectNumbers(8, 1, 0);
  uint32_t c;
  receiver->next(c);
  receiver->next(c);
  receiver->next(c);  // l'ancienne session est entièrement tapée
  TEST_ASSERT_EQUAL_HEX32('c', c);
  expectNumbers(8, 1, 0);
  expectTyped(U"");
  expectNumbers(8, 1, 1);
}

void test_unknown_session_must_start_at_one() {
  // Carte débranchée puis rebranchée : elle a tout oublié.
  send(7, 57, "suite");
  expectNumbers(0, 0, 0);
  expectTyped(U"");
}

void test_full_queue_refuses_then_recovers() {
  const std::string block(200, 'x');
  uint32_t number = 1;
  while (receiver->status().state != State::Full) {
    send(7, number++, block);
    TEST_ASSERT_TRUE(number < 100);
  }
  const uint32_t accepted = receiver->status().lastReceived;
  TEST_ASSERT_EQUAL(number - 2, accepted);
  TEST_ASSERT_EQUAL(accepted * 200, typeAll().size());
  expectState(State::Ready);
  send(7, accepted + 1, block);
  expectNumbers(7, accepted + 1, accepted);
  expectState(State::Typing);
  TEST_ASSERT_EQUAL(200, typeAll().size());
}

void test_announced_free_space_can_be_used() {
  send(7, 1, std::string(Receiver::CAPACITY - 100, 'x'));
  send(7, 2, std::string(receiver->status().freeBytes, 'y'));
  // La place annoncée couvre le texte et sa marque de fin.
  expectState(State::Full);
  send(7, 2, std::string(receiver->status().freeBytes - 1, 'y'));
  expectNumbers(7, 2, 0);
  TEST_ASSERT_EQUAL(0, receiver->status().freeBytes);
}

void test_queue_wraps_around() {
  std::string text;
  std::u32string expected;
  for (int i = 0; i < 60; i++) text += "\xC3\xA9t\xE2\x82\xAC", expected += U"ét€";
  for (uint32_t number = 1; number <= 100; number++) {
    send(7, number, text);
    expectTyped(expected);
  }
}

void test_invalid_messages_are_refused() {
  const uint8_t tooShort[] = {7, 0, 0, 0, 1, 0, 0};
  receiver->receiveNumbered(tooShort, sizeof tooShort);
  expectState(State::InvalidMessage);
  send(7, 1, "");
  expectState(State::InvalidMessage);
  send(0, 1, "a");
  expectState(State::InvalidMessage);
  send(7, 0, "a");
  expectState(State::InvalidMessage);
  send(7, 1, "caf\xC3");
  expectState(State::InvalidMessage);
  expectNumbers(0, 0, 0);
  expectTyped(U"");
  send(7, 1, "caf\xC3\xA9");
  expectState(State::Typing);
  expectTyped(U"café");
}

void test_plain_text() {
  sendPlain("a");
  sendPlain("a");
  expectNumbers(0, 0, 0);
  expectTyped(U"aa");
  sendPlain("\xFF");
  expectState(State::InvalidMessage);
  expectTyped(U"");
}

void test_plain_text_does_not_confirm_numbered_messages() {
  send(7, 1, "a");
  sendPlain("b");
  expectTyped(U"ab");
  expectNumbers(7, 1, 1);
}

void test_line_breaks() {
  sendPlain("a\r\nb\rc\nd\n\ne\r\r\nf");
  expectTyped(U"a\nb\nc\nd\n\ne\n\nf");
}

void test_line_break_split_between_messages() {
  send(7, 1, "a\r");
  send(7, 2, "\nb");
  expectTyped(U"a\nb");
  expectNumbers(7, 2, 2);
}

void test_combining_accents_are_composed() {
  sendPlain("e\xCC\x81t\xC3\xA9 b\xCC\x81");
  expectTyped(U"été b\u0301");
}

void test_ignored_characters_are_counted_per_session() {
  send(7, 1, "a");
  receiver->countIgnored();
  receiver->countIgnored();
  TEST_ASSERT_EQUAL(2, receiver->status().ignored);
  for (int i = 0; i < 70000; i++) receiver->countIgnored();
  TEST_ASSERT_EQUAL(65535, receiver->status().ignored);
  send(8, 1, "a");
  TEST_ASSERT_EQUAL(0, receiver->status().ignored);
}

void test_clear_leaves_dropped_text_unconfirmed() {
  uint32_t c;
  send(7, 1, "a");
  send(7, 2, "b");
  receiver->next(c);
  receiver->next(c);
  receiver->clear();
  expectTyped(U"");
  expectState(State::Ready);
  expectNumbers(7, 2, 1);
  TEST_ASSERT_EQUAL(Receiver::CAPACITY, receiver->status().freeBytes);
  send(7, 3, "c");
  expectTyped(U"c");
  expectNumbers(7, 3, 3);
}

void test_sleeping_computer_drops_and_refuses_text() {
  send(7, 1, "a");
  receiver->setComputerAvailable(false);
  expectState(State::ComputerUnavailable);
  send(7, 2, "b");
  sendPlain("c");
  expectNumbers(7, 1, 0);
  receiver->setComputerAvailable(true);
  expectState(State::Ready);
  expectTyped(U"");
  send(7, 2, "b");
  expectTyped(U"b");
}

void test_status_encoding() {
  uint8_t out[STATUS_SIZE];
  encodeStatus({State::Typing, 0x04030201, 0x08070605, 0x0C0B0A09, 0x0E0D, 0x100F}, out);
  const uint8_t expected[STATUS_SIZE] = {1, 2, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
  TEST_ASSERT_EQUAL_HEX8_ARRAY(expected, out, STATUS_SIZE);
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_starts_ready_and_empty);
  RUN_TEST(test_messages_are_typed_in_order);
  RUN_TEST(test_message_is_confirmed_only_once_its_last_character_is_typed);
  RUN_TEST(test_duplicate_is_ignored);
  RUN_TEST(test_message_ahead_is_refused);
  RUN_TEST(test_resumes_after_disconnection);
  RUN_TEST(test_new_session_keeps_waiting_text);
  RUN_TEST(test_unknown_session_must_start_at_one);
  RUN_TEST(test_full_queue_refuses_then_recovers);
  RUN_TEST(test_announced_free_space_can_be_used);
  RUN_TEST(test_queue_wraps_around);
  RUN_TEST(test_invalid_messages_are_refused);
  RUN_TEST(test_plain_text);
  RUN_TEST(test_plain_text_does_not_confirm_numbered_messages);
  RUN_TEST(test_line_breaks);
  RUN_TEST(test_line_break_split_between_messages);
  RUN_TEST(test_combining_accents_are_composed);
  RUN_TEST(test_ignored_characters_are_counted_per_session);
  RUN_TEST(test_clear_leaves_dropped_text_unconfirmed);
  RUN_TEST(test_sleeping_computer_drops_and_refuses_text);
  RUN_TEST(test_status_encoding);
  return UNITY_END();
}
