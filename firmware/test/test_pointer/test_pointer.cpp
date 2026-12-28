#include <pointer.h>
#include <unity.h>

#include <vector>

using namespace dixit;

void setUp() {}
void tearDown() {}

static bool move(Pointer& p, int x, int y, int wheel = 0, int pan = 0, uint32_t now = 0) {
  const uint8_t data[] = {1, (uint8_t)x, (uint8_t)(x >> 8), (uint8_t)y, (uint8_t)(y >> 8), (uint8_t)wheel, (uint8_t)pan};
  return p.receive(data, sizeof data, now);
}

static bool hold(Pointer& p, uint8_t buttons, uint8_t modifiers, uint32_t now) {
  const uint8_t data[] = {2, buttons, modifiers};
  return p.receive(data, sizeof data, now);
}

static std::vector<MouseReport> all(Pointer& p, uint32_t now = 0) {
  std::vector<MouseReport> reports;
  MouseReport r;
  while (reports.size() < 1000 && p.next(r, now)) reports.push_back(r);
  return reports;
}

void test_long_move_is_split() {
  Pointer p;
  TEST_ASSERT_TRUE(move(p, 300, -5));
  int x = 0, y = 0;
  const auto reports = all(p);
  TEST_ASSERT_EQUAL(3, reports.size());
  for (const MouseReport& r : reports) {
    TEST_ASSERT_TRUE(r.x >= -127 && r.y >= -127);
    x += r.x;
    y += r.y;
  }
  TEST_ASSERT_EQUAL(300, x);
  TEST_ASSERT_EQUAL(-5, y);
}

void test_waiting_moves_are_added() {
  Pointer p;
  move(p, 10, 1, 1, -1);
  move(p, 20, 2, 1, -1);
  const auto reports = all(p);
  TEST_ASSERT_EQUAL(1, reports.size());
  TEST_ASSERT_EQUAL(30, reports[0].x);
  TEST_ASSERT_EQUAL(3, reports[0].y);
  TEST_ASSERT_EQUAL(2, reports[0].wheel);
  TEST_ASSERT_EQUAL(-2, reports[0].pan);
}

void test_order_of_moves_and_buttons() {
  Pointer p;
  move(p, 10, 0);
  hold(p, 1, 0, 0);
  move(p, 5, 0);
  hold(p, 0, 0, 0);
  const auto reports = all(p);
  TEST_ASSERT_EQUAL(4, reports.size());
  const int expected[][2] = {{0, 10}, {1, 0}, {1, 5}, {0, 0}};
  for (int i = 0; i < 4; i++) {
    TEST_ASSERT_EQUAL(expected[i][0], reports[i].buttons);
    TEST_ASSERT_EQUAL(expected[i][1], reports[i].x);
  }
}

void test_click_between_two_reads_is_kept() {
  Pointer p;
  hold(p, 1, 0, 0);
  hold(p, 0, 0, 0);
  hold(p, 1, 0, 0);
  hold(p, 0, 0, 0);
  const auto reports = all(p);
  TEST_ASSERT_EQUAL(4, reports.size());
  for (int i = 0; i < 4; i++) TEST_ASSERT_EQUAL(i % 2 == 0, reports[i].buttons);
}

void test_released_without_news() {
  Pointer p;
  hold(p, 1, 0x01, 1000);
  TEST_ASSERT_EQUAL(1, all(p, 1000).size());
  TEST_ASSERT_EQUAL_HEX8(0x01, p.heldModifiers(2999));
  TEST_ASSERT_EQUAL(0, all(p, 2999).size());
  const auto reports = all(p, 3000);
  TEST_ASSERT_EQUAL(1, reports.size());
  TEST_ASSERT_EQUAL(0, reports[0].buttons);
  TEST_ASSERT_EQUAL_HEX8(0, p.heldModifiers(3000));
}

void test_repeated_hold_stays() {
  Pointer p;
  for (uint32_t now = 0; now <= 10000; now += 500) hold(p, 1, 0x04, now);
  const auto reports = all(p, 10500);
  TEST_ASSERT_EQUAL(1, reports.size());
  TEST_ASSERT_EQUAL(1, reports[0].buttons);
  TEST_ASSERT_EQUAL_HEX8(0x04, p.heldModifiers(11999));
}

// Le compteur de millisecondes repart de zéro après 49 jours.
void test_clock_wraps() {
  Pointer p;
  hold(p, 1, 0, 0xFFFFFF00u);
  all(p, 0xFFFFFF00u);
  TEST_ASSERT_EQUAL(0, all(p, 0x00000100u).size());
  TEST_ASSERT_EQUAL(1, all(p, 0x00000800u).size());
}

void test_release_forgets_moves() {
  Pointer p;
  hold(p, 1, 0x01, 0);
  all(p);
  move(p, 500, 500);
  p.release();
  const auto reports = all(p);
  TEST_ASSERT_EQUAL(1, reports.size());
  TEST_ASSERT_EQUAL(0, reports[0].buttons);
  TEST_ASSERT_EQUAL(0, reports[0].x);
  TEST_ASSERT_EQUAL_HEX8(0, p.heldModifiers(0));
}

void test_release_is_never_lost() {
  Pointer p;
  for (int i = 0; i < 100; i++) {
    hold(p, 1, 0, 0);
    move(p, 1, 0);
    hold(p, 0, 0, 0);
    move(p, 1, 0);
  }
  const auto reports = all(p);
  int x = 0;
  for (const MouseReport& r : reports) x += r.x;
  TEST_ASSERT_EQUAL(0, reports.back().buttons);
  TEST_ASSERT_EQUAL(200, x);
}

void test_invalid_messages() {
  Pointer p;
  hold(p, 1, 0x01, 0);
  all(p);
  const uint8_t unknown[] = {3, 0, 0};
  const uint8_t shortMove[] = {1, 5, 0};
  const uint8_t longHold[] = {2, 0, 0, 0};
  TEST_ASSERT_FALSE(p.receive(unknown, sizeof unknown, 0));
  TEST_ASSERT_FALSE(p.receive(shortMove, sizeof shortMove, 0));
  TEST_ASSERT_FALSE(p.receive(longHold, sizeof longHold, 0));
  TEST_ASSERT_FALSE(p.receive(nullptr, 0, 0));
  TEST_ASSERT_EQUAL(0, all(p).size());
  TEST_ASSERT_EQUAL_HEX8(0x01, p.heldModifiers(0));
}

int main() {
  UNITY_BEGIN();
  RUN_TEST(test_long_move_is_split);
  RUN_TEST(test_waiting_moves_are_added);
  RUN_TEST(test_order_of_moves_and_buttons);
  RUN_TEST(test_click_between_two_reads_is_kept);
  RUN_TEST(test_released_without_news);
  RUN_TEST(test_repeated_hold_stays);
  RUN_TEST(test_clock_wraps);
  RUN_TEST(test_release_forgets_moves);
  RUN_TEST(test_release_is_never_lost);
  RUN_TEST(test_invalid_messages);
  return UNITY_END();
}
