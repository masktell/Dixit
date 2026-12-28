#include "bluetooth.h"

#include <atomic>

namespace {

const char SERVICE[] = "14b90001-571d-4194-90c6-4b40536dadf3";
const char NUMBERED_TEXT[] = "14b90002-571d-4194-90c6-4b40536dadf3";
const char PLAIN_TEXT[] = "14b90003-571d-4194-90c6-4b40536dadf3";
const char SETTINGS[] = "14b90004-571d-4194-90c6-4b40536dadf3";
const char COMMAND[] = "14b90005-571d-4194-90c6-4b40536dadf3";
const char STATE[] = "14b90006-571d-4194-90c6-4b40536dadf3";
const char POINTER[] = "14b90007-571d-4194-90c6-4b40536dadf3";

constexpr uint16_t MTU = 247;
constexpr uint32_t PAIRING_MS = 60000;
// Temps laissé à un appareil pour chiffrer la liaison, question du téléphone comprise.
constexpr uint32_t AUTHENTICATION_MS = 30000;

std::atomic<bool> pairingOpen{false};
std::atomic<uint32_t> pairingSince{0};
std::atomic<bool> pairingAccepted{false};  // l'appareil connecté vient de demander l'appairage

// Une association sans code ne peut pas être « authentifiée » : exiger une clé complète et mémorisée.
bool isAuthorized(const NimBLEConnInfo& info) {
  return info.isEncrypted() && info.isBonded() && info.getSecKeySize() == 16;
}

}  // namespace

// NimBLE compte les appareils connus au tout début de chaque demande d'appairage, et seulement là.
// Renvoyer une erreur refuse la demande sans toucher aux appareils déjà autorisés.
extern "C" int __real_ble_store_util_count(int type, int* count);
extern "C" int __wrap_ble_store_util_count(int type, int* count) {
  if (!pairingOpen) return BLE_HS_EREJECT;
  pairingAccepted = true;
  return __real_ble_store_util_count(type, count);
}

void Bluetooth::begin(BluetoothHandler& handler) {
  handler_ = &handler;
  NimBLEDevice::init("Dixit");
  NimBLEDevice::setMTU(MTU);
  NimBLEDevice::setSecurityAuth(true, false, true);  // appareils mémorisés, LE Secure Connections
  NimBLEDevice::setSecurityIOCap(BLE_HS_IO_NO_INPUT_OUTPUT);
  // Liste pleine : refuser, au lieu d'oublier l'appareil le plus ancien.
  ble_hs_cfg.store_status_cb = [](ble_store_status_event*, void*) -> int { return BLE_HS_ESTORE_CAP; };

  server_ = NimBLEDevice::createServer();
  server_->setCallbacks(this, false);
  server_->advertiseOnDisconnect(true);

  NimBLEService* service = server_->createService(SERVICE);
  constexpr uint32_t WRITE = NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_ENC;
  constexpr uint32_t READ = NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::READ_ENC;
  numbered_ = service->createCharacteristic(NUMBERED_TEXT, WRITE);
  plain_ = service->createCharacteristic(PLAIN_TEXT, WRITE);
  settings_ = service->createCharacteristic(SETTINGS, READ | WRITE);
  command_ = service->createCharacteristic(COMMAND, WRITE);
  status_ = service->createCharacteristic(STATE, READ | NIMBLE_PROPERTY::NOTIFY);
  pointer_ = service->createCharacteristic(POINTER, WRITE | NIMBLE_PROPERTY::WRITE_NR);
  for (NimBLECharacteristic* c : {numbered_, plain_, settings_, command_, status_, pointer_}) c->setCallbacks(this);
  server_->start();

  NimBLEAdvertising* advertising = NimBLEDevice::getAdvertising();
  advertising->addServiceUUID(SERVICE);
  advertising->setName("Dixit");
  advertising->start();
}

void Bluetooth::update() {
  if (pairingOpen && millis() - pairingSince >= PAIRING_MS) pairingOpen = false;
  const uint16_t connection = connection_;
  if (connection != NO_CONNECTION && !authorized_ && millis() - connectedAt_ >= AUTHENTICATION_MS) {
    connectedAt_ = millis();
    server_->disconnect(connection);
  }
}

void Bluetooth::openPairing() {
  pairingSince = millis();
  pairingOpen = true;
}

bool Bluetooth::isPairingOpen() const { return pairingOpen; }

bool Bluetooth::forgetAll() {
  pairingOpen = false;
  authorized_ = false;
  // NimBLE refuse d'effacer un appareil tant que la carte s'annonce.
  server_->advertiseOnDisconnect(false);
  if (connection_ != NO_CONNECTION) server_->disconnect(connection_);
  NimBLEDevice::stopAdvertising();
  const bool erased = NimBLEDevice::deleteAllBonds();
  server_->advertiseOnDisconnect(true);
  if (connection_ == NO_CONNECTION) NimBLEDevice::startAdvertising();
  return erased;
}

void Bluetooth::notifyStatus(const dixit::Status& status) {
  if (!authorized_) return;
  uint8_t data[dixit::STATUS_SIZE];
  dixit::encodeStatus(status, data);
  status_->notify(data, sizeof data);
}

void Bluetooth::onConnect(NimBLEServer*, NimBLEConnInfo& info) {
  authorized_ = false;
  pairingAccepted = false;
  connectedAt_ = millis();
  connection_ = info.getConnHandle();
  NimBLEDevice::startSecurity(info.getConnHandle());
}

void Bluetooth::onDisconnect(NimBLEServer*, NimBLEConnInfo&, int) {
  authorized_ = false;
  connection_ = NO_CONNECTION;
  handler_->onDisconnected();
}

void Bluetooth::onAuthenticationComplete(NimBLEConnInfo& info) {
  if (!isAuthorized(info)) {
    server_->disconnect(info);
    return;
  }
  authorized_ = true;
  // La reconnexion d'un appareil connu laisse l'appairage ouvert pour un autre.
  if (pairingAccepted) pairingOpen = false;
}

void Bluetooth::onRead(NimBLECharacteristic* characteristic, NimBLEConnInfo& info) {
  if (!isAuthorized(info)) return;
  if (characteristic == status_) {
    uint8_t data[dixit::STATUS_SIZE];
    dixit::encodeStatus(handler_->currentStatus(), data);
    status_->setValue(data, sizeof data);
  } else if (characteristic == settings_) {
    uint8_t data[dixit::SETTINGS_SIZE];
    dixit::encodeSettings(handler_->currentSettings(), data);
    settings_->setValue(data, sizeof data);
  }
}

void Bluetooth::onWrite(NimBLECharacteristic* characteristic, NimBLEConnInfo& info) {
  if (!isAuthorized(info)) return;
  const NimBLEAttValue value = characteristic->getValue();
  if (characteristic == pointer_) {
    handler_->onPointer(value.data(), value.size());
  } else if (characteristic == numbered_) {
    handler_->onNumberedText(value.data(), value.size());
  } else if (characteristic == plain_) {
    handler_->onPlainText(value.data(), value.size());
  } else if (characteristic == command_) {
    if (value.size() == 1) handler_->onCommand(value.data()[0]);
  } else if (characteristic == settings_) {
    dixit::Settings settings;
    if (dixit::decodeSettings(value.data(), value.size(), settings)) handler_->onSettings(settings);
  }
  // Ne rien garder du texte dicté dans la caractéristique.
  if (characteristic == numbered_ || characteristic == plain_) characteristic->setValue(nullptr, 0);
}
